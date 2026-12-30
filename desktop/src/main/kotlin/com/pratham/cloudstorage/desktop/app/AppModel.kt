package com.pratham.cloudstorage.desktop.app

import androidx.compose.ui.graphics.vector.ImageVector
import com.pratham.cloudstorage.ActivityEvent
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DeviceName
import com.pratham.cloudstorage.EasyPassword
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.desktop.host.RecordNotDeleted
import com.pratham.cloudstorage.OtherCloudProblem
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.StorageRefusal
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.UploadRefused
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import com.pratham.cloudstorage.desktop.drives.DriveHosting
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.drives.DriveNotHostable
import com.pratham.cloudstorage.desktop.drives.DriveState
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.host.CheckIns
import com.pratham.cloudstorage.desktop.host.ComputerNode
import com.pratham.cloudstorage.desktop.host.InDownloads
import com.pratham.cloudstorage.desktop.host.NodeState
import com.pratham.cloudstorage.desktop.host.Service
import com.pratham.cloudstorage.desktop.host.Updates
import com.pratham.cloudstorage.desktop.secrets.AlreadyRunning
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.KeyUnavailable
import com.pratham.cloudstorage.desktop.secrets.OwnerAnswer
import com.pratham.cloudstorage.desktop.secrets.StoreDamaged
import com.pratham.cloudstorage.ui_v2.copy.deviceRows
import com.pratham.cloudstorage.ui_v2.copy.historyRows
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.security.SecureRandom

/** What the window itself does for the model: it has the system's file window and clipboard. */
interface WindowSide {
    /** Only where something of the app stays to be seen and to quit it with. */
    val canHide: Boolean
    fun pickFiles(done: (List<Path>) -> Unit)
    fun pickFolder(done: (Path?) -> Unit)
    fun copy(text: String)
    /** The person is looking at the window right now. */
    val inFront: Boolean
    /** The window is on the screen, also behind others. */
    val onScreen: Boolean get() = true
    /** What a window of the system belongs in front of. */
    val asParent: java.awt.Window? get() = null
    /** A message of the system, for when they aren't. */
    fun tell(title: String, line: String)
    fun hide()
    fun end()
}

/**
 * The app behind the window: it turns the cloud on and off, watches the drive, and keeps [view] true. Everything that
 * may wait runs off the window's thread; [view] is written on it. Every failure ends in the log and in something on the
 * screen that can be reported.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class AppModel(
    private val mode: AppMode,
    private val window: WindowSide,
    ui: CoroutineDispatcher = Dispatchers.Main,
    private val network: () -> Boolean = ThisComputer::hasNetwork,
    /** The least time each step of waking up stays readable, and "Your cloud is on!" before Home arrives. */
    private val readMs: Long = 450, private val awakeMs: Long = 1_150, /** How long turning on waits for the internet before it goes on without. */ private val aloneMs: Long = 15_000, times: TellTimes = TellTimes(),
    /** How often it looks whether a check-in is due, and by which clock. */
    private val checkMs: Long = 60_000, private val watchMs: Long = 10_000, private val version: String = Reports.VERSION, private val clock: () -> Long = System::currentTimeMillis,
) : Acts {
    val view = View().apply { mac = ThisComputer.mac }
    private val scope = CoroutineScope(SupervisorJob() + ui)
    private val reports = Reports(mode.folder.resolve(ComputerData.REPORTS), mode.reportsTo)
    private val lastCrash = LastCrash(mode.folder.resolve(ComputerData.LAST_RUN))

    private var data: ComputerData? = null
    private var node: ComputerNode? = null
    private var cloud: LocalCloud? = null
    private val wifi = mode.radio()?.let { SameWifi(it, OtherDevice.Kind.COMPUTER, { data!!.signer }) { data?.traffic } }
    private val far = OtherDevices(view, scope, mode.relay, mode.downloads, { data!! }, say = ::say, wifi = wifi)
    private var checkIns: CheckIns? = null
    private var updates: Updates? = null
    private val service = MutableStateFlow(Service.OPEN)
    private val settings: KeyValueStore? get() = data?.settings
    /** What was answered about who the cloud is for. Kept on this computer, never logged. */
    private val agreement: SetupAgreement? get() = settings?.let { SetupAgreement(it, clock) }

    /** The person wants it on. Stays true while something it needs is missing, so that it goes on by itself. */
    private var wanted = false
    private var waking: Job? = null
    private var turningOff: Job? = null
    private var trouble: Trouble? = null
    private var waitingForInternet = false
    private var justSetUp = false
    private var eject: EjectResult? = null
    private val connected = MutableStateFlow(true)
    private var looking: Job? = null

    // ---- Opening ----

    fun open(atLogin: Boolean = false) {
        view.phase = Phase.OPENING
        // Started with the computer, without its window: whoever opens it later has nothing to wait for.
        if (atLogin) view.welcomed = true
        scope.launch {
            try {
                val opened = withContext(Dispatchers.IO) {
                    // Fonts that a PDF doesn't bring along are looked up once, and the list of them is kept with Enablit's own data.
                    if (System.getProperty("pdfbox.fontcache") == null) System.setProperty("pdfbox.fontcache", mode.folder.toString())
                    // One place for everything that can be damaged or taken: the data, the accounts, the chosen drive.
                    val data = this@AppModel.data ?: ComputerData.open(mode.folder, mode.devicesKey, mode.key).also { this@AppModel.data = it }
                    data.accounts; data.settings
                    val node = node ?: ComputerNode(data, scope, mode.relay) { choice, folder, drives, files ->
                        DriveHosting(choice, folder, drives, files, mode.drives, mode.ejector)
                    }.also { this@AppModel.node = it }
                    if (cloud == null) cloud = LocalCloud(data, node)
                    if (checkIns == null) checkIns = CheckIns(data, mode.control, version, clock = clock) { node.state.value.power == NodeState.Power.ON }
                    if (updates == null) updates = Updates(data.settings, mode.control, version, clock = clock)
                    // What was known last time, before the cloud can go on.
                    service.value = checkIns!!.service(); node.allowInternet(service.value != Service.PAUSED)
                    Triple(NodeSecurity.canServe(data.accounts), node.drive.value != null, NodeSecurity.getStoredUsername(data.accounts))
                }
                view.look = settings!!.getString(LOOK, null)?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } } ?: ThemeMode.SYSTEM
                view.atLogin = settings!!.getBoolean(LOGIN, false)
                view.stayAwake = settings!!.getBoolean(AWAKE, false); view.tells = settings!!.getBoolean(TELLS, true)
                view.order = ListOrder.of(settings!!.getString(ORDER, null)); view.asPictures = settings!!.getBoolean(PICTURES, false)
                view.owner = opened.third.orEmpty(); view.deviceName = DeviceName.of(data!!.accounts)
                view.forgotten = checkIns!!.forgotten; showAgreement()
                showUpdate()
                view.findable = wifi != null && settings!!.getBoolean(SameWifi.SETTING, false); wifi?.allow(view.findable)
                far.begin()
                showReports()
                watch()
                askAboutCrash()
                if (opened.first && opened.second) {
                    view.phase = Phase.OFF
                    // Set up before the question was asked, or left in the middle of it. The cloud doesn't wait for the answer.
                    if (agreement!!.state.let { it == SetupAgreement.State.UNANSWERED || it == SetupAgreement.State.NEEDS_PARENT }) askAge()
                    if (atLogin && agreement!!.mayRunCloud) { wanted = true; turnOn() } else rest()
                } else {
                    view.step = if (!opened.second) SetupStep.WELCOME else if (agreement!!.open) SetupStep.AGE else SetupStep.ACCOUNT
                    view.phase = Phase.SETUP
                    watchDrivesForSetup()
                }
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { broken(failure) }
        }
    }

    private fun broken(failure: Exception) {
        DebugEventLogger.failure("APP_OPEN", failure)
        view.brokenText = when (failure) {
            is AlreadyRunning -> "Enablit is already open" to "Look for its window, or for the small cloud in the menu bar."
            is StoreDamaged -> "Enablit can’t read its settings" to "Your files on the drive are fine. Restart your computer and try again. If it stays like this, send us a report."
            else -> "Enablit couldn’t open" to "Your files on the drive are fine. Try again, and send us a report if it doesn’t help."
        }
        view.broken = problem("Enablit couldn't open", "APP_OPEN ${failure::class.simpleName}")
        view.phase = Phase.BROKEN
    }
    override fun retryOpening() = open()

    /** Follows the cloud, the drive and the internet for as long as the app runs. */
    private fun watch() {
        if (looking != null) return
        val node = node!!
        looking = scope.launch {
            launch {
                while (isActive) { connected.value = withContext(Dispatchers.IO) { network() }; delay(NETWORK_MS) }
            }
            launch { connected.collectLatest { if (it && wanted && waitingForInternet) turnOn() else settle() } }
            launch {
                node.drive.flatMapLatest { hosting -> hosting?.let { h -> combine(h.state, h.looked) { state, looks -> Triple(h, state, looks) } } ?: flowOf(null) }
                    .collect { seen -> if (seen != null) driveSeen(seen.first, seen.second, seen.third) }
            }
            launch {
                combine(node.state, connected, movingNow, node.drive.flatMapLatest { it?.state ?: flowOf(null) }, service) { state, net, moving, drive, service ->
                    faceOf(drive, eject, net, state.tunnel == TunnelStatus.Connected, moving, service)
                }.collectLatest { raw ->
                    val hold = faceHoldMs(view.face, raw); if (hold > 0) delay(hold)
                    view.face = raw; tellFace()
                }
            }
            launch { checkIns!!.state.collect { _ -> service.value = checkIns!!.service(); view.note = checkIns!!.note() } }
            launch { service.collect { node.allowInternet(it != Service.PAUSED) } }
            launch { while (isActive) {
                delay(checkMs)
                service.value = checkIns!!.service(); view.note = checkIns!!.note() // What nobody confirms any more lapses.
                if (connected.value && agreement!!.deletePending) { checkingIn { deleteIfDue() }; showAgreement() }
                if (view.phase == Phase.ON && connected.value) checkingIn { checkInIfDue() }
            } }
            launch { while (isActive) {
                try { updates!!.lookIfDue(); showUpdate() } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("UPDATE_LOOK", failure) }
                delay(checkMs)
            } }
            launch { TransferManager.snapshot.sample(300).collect { show(it.items) } }
            // Without news for a while the speed and the time left are no longer true.
            launch { while (isActive) { delay(1000); if (movingNow.value) show(TransferManager.snapshot.value.items) } }
            launch { far.watch(watchMs) { window.onScreen } }
            wifi?.let { wifi ->
                launch { node.state.map { now -> now.localPort.takeIf { now.power == NodeState.Power.ON } }.distinctUntilChanged().collect(wifi::cloud) }
                launch { wifi.door.collect { view.door = it } }
                launch { far.watchWifi { window.onScreen && view.inside } }
            }
            launch { node.activity.events.collect { happened(it) } }
            launch { AuditLogger.history.sample(300).collect { showHistory() } }
            launch { node.filesChanged.sample(400).collect { if (view.phase == Phase.ON) refreshFiles() } }
            launch {
                // Search and the numbers of files follow soon after a change, but reading a large drive again takes a
                // small part of the time at most.
                var took = 0L
                node.filesChanged.collectLatest { change ->
                    if (change == 0L) return@collectLatest
                    delay((took * 10).coerceIn(2_000, 5 * 60_000L))
                    val from = now(); node.drive.value?.search?.buildIndex(); took = now() - from
                }
            }
            launch { node.drive.flatMapLatest { it?.search?.builtAt ?: flowOf(0L) }.collect { countsChanged(); if (view.kind != Kind.ALL && view.files is Loaded.Loading) loadFiles() } }
            // Something the owner did in Finder: the pages look again now and then while they are open.
            launch { while (isActive) { delay(LOOK_AGAIN_MS); if (view.phase == Phase.ON && view.driveHere) refreshFiles(quietly = true) } }
            launch(Dispatchers.IO) { while (isActive) { runCatching { if (reports.sendWaiting()) showReports() }.onFailure { DebugEventLogger.failure("REPORT_WAITING", it) }; delay(15 * 60_000L) } }
        }
    }

    private fun showUpdate() {
        val updates = updates!!; val ready = updates.ready()
        view.update = updates.toSay()
        view.about = About(version, ready, if (ready != null) false else if (updates.heard) true else null)
        // The screen that asks for it has its own way there; a question from before would lie over it.
        if (view.update?.needed == true && view.ask is Ask.About) view.ask = null
    }
    override fun getUpdate() {
        val asked = view.ask
        scope.launch {
            try { withContext(Dispatchers.IO) { ThisComputer.browse(DOWNLOAD) }; if (view.ask === asked) view.ask = Ask.Updating }
            catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("The download page didn’t open. It is enablit.pages.dev/download", "DOWNLOAD_PAGE", failure) }
        }
    }
    override fun laterUpdate() {
        scope.launch {
            try { updates!!.later(); showUpdate() }
            catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("This couldn’t be saved", "UPDATE_LATER", failure) }
        }
    }

    /** Never in the way of anything: whatever goes wrong with it is only written down. */
    private suspend fun checkingIn(work: suspend CheckIns.() -> Unit) {
        try { checkIns?.work() } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("CONTROL_CHECKIN", failure) }
    }

    private val movingNow = MutableStateFlow(false)

    private fun driveSeen(hosting: DriveHosting, state: DriveState, looks: Int) {
        val here = state == DriveState.ONLINE
        val was = view.driveHere
        if (state == DriveState.ONLINE) eject = null
        view.ejecting = state == DriveState.EJECTING
        view.driveHere = here
        val seen = hosting.lastSeen
        view.drive = DriveCard(hosting.choice.name.ifEmpty { seen?.name ?: "Your drive" }, view.drive.free, view.drive.total, seen?.external == true, seen?.maxFileBytes != null, hosting.choice.folder.isNotEmpty())
        if (here && !was) { measure(hosting); if (view.phase == Phase.ON) refreshFiles(); if (wanted && view.phase == Phase.OFF && waking == null) turnOn() }
        if (!here && view.phase == Phase.ON) { view.files = Loaded.Loading; if (view.far.open == null) choosing(false); val ask = view.ask; if (ask is Ask.FileMenu || ask is Ask.ShareFile || ask is Ask.Rename || ask is Ask.NewFolder || ask is Ask.Move || ask is Ask.ToBin || ask is Ask.Show && ask.device == null) view.ask = null }
        // Nothing is known about the drive before the first look.
        if (looks > 0) settle()
    }

    private fun measure(hosting: DriveHosting? = node?.drive?.value) {
        hosting ?: return
        scope.launch {
            val space = withContext(Dispatchers.IO) { runCatching { hosting.storage.availableBytes() to hosting.storage.totalBytes() }.onFailure { DebugEventLogger.failure("DRIVE_SPACE", it) }.getOrNull() } ?: return@launch
            if (space.first != null) view.drive = view.drive.copy(free = space.first, total = space.second)
        }
    }

    // ---- On and off ----

    /** The start screen says how things are, unless the cloud is on or waking up. */
    private fun settle() { if (view.phase == Phase.OFF && waking?.isActive != true) rest() }
    private fun rest() {
        val hosting = node?.drive?.value
        val state = hosting?.state?.value.takeIf { (hosting?.looked?.value ?: 0) > 0 }
        view.stage = restingStage(state, eject, trouble, waitingForInternet, justSetUp)
    }

    override fun turnOn() {
        val node = node ?: return
        if (waking?.isActive == true || view.phase != Phase.OFF) return
        // A parent or guardian took their agreement back. Whoever wants the cloud again answers the question first.
        if (agreement?.mayRunCloud == false) { wanted = false; turnOnThen = true; view.ask = null; askAge(); return }
        wanted = true; trouble = null; waitingForInternet = false
        view.restSettings = false
        // Going on by itself, it doesn't take away what somebody is typing while they look around.
        if (!view.looking) view.ask = null
        // At once, before anything is asked of the system: the person pressed a button.
        view.stage = Stage.Waking(0)
        waking = scope.launch {
            try { wakeUp(node) } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
                DebugEventLogger.failure("TURN_ON", failure); giveUp(Trouble.FAILED)
            }
        }
    }

    private suspend fun wakeUp(node: ComputerNode) {
        turningOff?.join()
        val hosting = node.drive.value ?: return setUpAgain()
        val since = now()
        // Only right after the start of the app: it has not looked for the drive yet.
        withTimeoutOrNull(FIRST_LOOK_MS) { hosting.looked.first { it > 0 } }
        if (hosting.state.value != DriveState.ONLINE) { waking = null; rest(); return }
        connected.value = withContext(Dispatchers.IO) { network() }
        if (!connected.value) { waking = null; waitingForInternet = true; return rest() }
        node.start()
        val state = node.state.value
        if (state.power != NodeState.Power.ON) {
            val why = state.failure
            return when {
                why is KeyUnavailable -> giveUp(if (why.reason == KeyUnavailable.Reason.REFUSED) Trouble.KEY else Trouble.KEY_GONE)
                why is com.pratham.cloudstorage.desktop.host.SetupUnfinished -> setUpAgain()
                else -> giveUp(Trouble.FAILED)
            }
        }
        readable(since); view.stage = Stage.Waking(1)
        val connecting = now()
        val slow = scope.launch { delay(SLOW_MS); (view.stage as? Stage.Waking)?.let { view.stage = it.copy(slow = true) } }
        val reached = try {
            val answer = withTimeoutOrNull(aloneMs) {
                combine(node.state, connected, hosting.state, service) { now, net, drive, service ->
                    // During a pause it goes on as well: files open here, and the rest comes back by itself.
                    when { drive != DriveState.ONLINE -> "drive"; now.tunnel == TunnelStatus.Connected || service == Service.PAUSED -> "on"; !net -> "network"; else -> null }
                }.first { it != null }
            }
            // Without internet it stays on: files open here and on the same Wi-Fi, and the tunnel goes on trying. Home says so.
            if (answer == null) DebugEventLogger.log("TURN_ON_WITHOUT_INTERNET")
            else if (answer != "on") {
                node.stop()
                waking = null
                if (answer == "network") waitingForInternet = true
                return rest()
            }
            answer != null
        } finally { slow.cancel() }
        readable(connecting); view.stage = Stage.Waking(2)
        val linking = now()
        view.link = withContext(Dispatchers.IO) { node.link() }
        // What Home shows is read now, so that it arrives complete.
        loadPeople(); loadHome()
        readable(linking)
        // Else Home says what is going on. Whoever is in the app already sees it there, and stays on their page.
        val inside = view.looking
        if (reached && service.value == Service.OPEN && !inside) { view.stage = Stage.Awake; delay(awakeMs) }
        if (!inside) { view.page = Page.HOME; view.folder = "" }
        view.showMissions = justSetUp || settings?.getBoolean(MISSIONS, false) == true
        if (justSetUp) save { putBoolean(MISSIONS, true) }
        loadMissions()
        justSetUp = false
        view.phase = Phase.ON; view.looking = false; tellFace()
        waking = null
        if (inside) { if (view.page == Page.FILES && view.far.open == null) { view.files = Loaded.Loading; loadFavorites() }; refreshFiles() }
        keepAwake()
        scope.launch { checkingIn { checkInAtStart() } }
    }

    private suspend fun readable(since: Long) { val left = readMs - (now() - since); if (left > 0) delay(left) }
    private fun now() = System.nanoTime() / 1_000_000

    private fun giveUp(why: Trouble) {
        trouble = why; wanted = false; waking = null; rest(); tell("Your cloud didn’t turn on", "Open Enablit to see why.")
        // Home and the start screen say it themselves.
        if (view.looking && view.page != Page.HOME) view.toast = Toast("Your cloud didn’t turn on", view.stage.problem, "See why" to { go(Page.HOME) })
    }

    private val tells = Tells(scope, ::now, times, ::tell)
    private fun tell(title: String, line: String) {
        if (!view.tells || window.inFront) return
        // The words name a file or the drive, so only what kind it was goes into the log.
        DebugEventLogger.log("TELL"); try { window.tell(title, line) } catch (failure: Exception) { DebugEventLogger.failure("TELL", failure) }
    }
    private fun tellFace() = tells.face(view.face.takeIf { view.phase == Phase.ON }, view.drive.name, wifi = view.onWifi)
    private fun setUpAgain() { view.looking = false; view.askAge = false; wanted = false; waking = null; view.step = SetupStep.WELCOME; view.phase = Phase.SETUP; watchDrivesForSetup() }

    override fun turnOff(sure: Boolean) {
        val node = node ?: return
        if (view.phase == Phase.ON && !sure && view.ownMoving.isNotEmpty()) { view.ask = Ask.TurnOffMoving; return }
        wanted = false; waitingForInternet = false; trouble = null
        waking?.cancel(); waking = null
        view.ask = null; view.restSettings = false
        rest()
        // The connections to other devices don't need this cloud. While one is in use, they stay in sight.
        if (view.phase == Phase.ON) view.looking = staysInside(view.page == Page.FILES && view.far.open != null, view.moving)
        view.phase = Phase.OFF; tellFace()
        turningOff = scope.launch {
            try { node.stop() } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("Your cloud didn’t turn off properly", "TURN_OFF", failure) }
            keepAwake()
        }
    }

    override fun lookAround() {
        val node = node ?: return
        if (view.phase != Phase.OFF || view.looking) return
        view.restSettings = false; view.ask = null
        view.showMissions = justSetUp || settings?.getBoolean(MISSIONS, false) == true
        loadMissions(); loadPeople(); showHistory()
        view.looking = true
        go(Page.HOME)
        if (view.link == null) scope.launch {
            try { view.link = withContext(Dispatchers.IO) { node.link() } }
            catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("LINK_WHILE_OFF", failure) } // Asked again, and said, when the cloud is turned on.
        }
    }

    // ---- The drive ----

    override fun removeDrive() {
        val node = node ?: return
        val hosting = node.drive.value ?: return
        if (view.ejecting) return
        view.ask = null; view.ejecting = true
        scope.launch {
            try {
                val result = hosting.eject()
                DebugEventLogger.log("DRIVE_EJECT result=$result")
                when (result) {
                    EjectResult.SAFE_TO_UNPLUG, EjectResult.RELEASED -> { eject = result; view.face = faceOf(DriveState.EJECTED, result, true, true, false); view.restSettings = false; settle() }
                    EjectResult.IN_USE -> view.ask = Ask.DriveBusy(ours = false)
                    EjectResult.STILL_WORKING -> view.ask = Ask.DriveBusy(ours = true)
                    EjectResult.NOT_EJECTABLE -> settle() // It left by itself meanwhile, and the screen says so.
                }
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("Your drive couldn’t be removed safely", "DRIVE_EJECT", failure) }
            finally { view.ejecting = false }
        }
    }

    override fun allowInSystem() = system("PRIVACY_SETTINGS", "Your system settings didn’t open") { ThisComputer.openPrivacySettings() }

    // ---- Setup, and another drive later ----

    private var finding: Job? = null
    private fun watchDrivesForSetup() {
        finding?.cancel()
        finding = scope.launch {
            var seen: String? = null
            while (isActive) {
                try {
                    withContext(Dispatchers.IO) { val now = mode.drives.fingerprint(); if (now == seen) null else { seen = now; mode.drives.look().drives } }?.let { drives ->
                        val current = node?.drive?.value?.choice?.takeIf { view.phase != Phase.SETUP && it.folder.isEmpty() }?.driveId
                        view.found = drives.filter { it.external && it.recognisable && it.id != current }
                        if (view.found.none { it.id == view.pickedDrive }) view.pickedDrive = view.found.firstOrNull()?.id
                    }
                } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("LOOK_FOR_DRIVES", failure) }
                delay(1_500)
            }
        }
    }

    private var turnOnThen = false
    private fun showAgreement() { val now = agreement ?: return; view.agreement = now.state; view.recordLeft = now.deletePending; view.mayLeaveAge = !now.mayRunCloud }
    private fun askAge() { showAgreement(); view.step = if (view.agreement == SetupAgreement.State.NEEDS_PARENT) SetupStep.PARENT else SetupStep.AGE; view.askAge = true }
    override fun leaveAge() { view.askAge = false; turnOnThen = false }
    override fun begin() = step(if (agreement?.open != false) SetupStep.AGE else SetupStep.DRIVE)

    /** Writes an answer down, and then does what follows from it. An answer that can't be written is none: the same page stays. */
    private fun answered(then: () -> Unit, answer: suspend SetupAgreement.() -> Unit) {
        if (view.working) return
        view.working = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { agreement!!.answer() }
                showAgreement(); then(); followAgreement()
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
                // Only what kind it was: where it happened would say which answer it was.
                DebugEventLogger.log("SETUP_SAVE ${reason(failure)}"); view.toast = Toast("That couldn’t be saved. Try again", problem("That couldn't be saved. Try again", "SETUP_SAVE ${reason(failure)}"))
            }
            finally { view.working = false }
        }
    }
    private fun followAgreement() { scope.launch {
        var gone = false
        checkingIn { gone = agreementChanged() }
        showAgreement()
        if (!gone && view.recordLeft) say("The record of this computer wasn’t deleted yet. Enablit tries again by itself", "SERVICE_FORGET", RecordNotDeleted(), NOT_DELETED.replace("’", "'"))
    } }
    private fun agreed() {
        view.askAge = false
        if (view.phase == Phase.SETUP) { step(if (node?.drive?.value != null) SetupStep.ACCOUNT else SetupStep.DRIVE); return }
        if (turnOnThen) { turnOnThen = false; turnOn() }
    }
    override fun answerAge(under18: Boolean) = answered({ if (under18) step(SetupStep.PARENT) else agreed() }) {
        if (under18) answerUnder18(checkIns!!.recordMayExist())
        else {
            // What was counted while the cloud was for someone under 18 is not for the service.
            if (state != SetupAgreement.State.UNANSWERED) data!!.traffic.forget()
            answerAdult()
        }
    }
    override fun parentAgrees() = answered(::agreed) { parentAgrees() }
    /** The cloud goes off first, whatever the service answers. The files stay on the drive. */
    override fun withdraw() = answered({ view.ask = null; turnOff(sure = true) }) { withdraw(checkIns!!.recordMayExist()) }
    override fun deleteRecordLeft() = carryOut("SERVICE_FORGET", NOT_DELETED, "Deleted") {
        if (!checkIns!!.deletePending()) throw RecordNotDeleted()
        showAgreement()
    }

    override fun step(step: SetupStep) { view.setupProblem = null; view.step = step }
    override fun pick(driveId: String) { view.pickedDrive = driveId }

    override fun useDrive() {
        val drive = view.found.firstOrNull { it.id == view.pickedDrive } ?: return
        use { DriveChoice.of(drive) }
    }

    override fun pickFolder() = window.pickFolder { folder ->
        if (folder != null) use {
            val real = folder.toRealPath()
            val on = mode.drives.look().drives.filter { real.startsWith(java.nio.file.Paths.get(it.mountPoint).toRealPath()) }.maxByOrNull { it.mountPoint.length }
                ?: throw DriveNotHostable(DriveNotHostable.Reason.NOT_ON_DRIVE)
            DriveChoice.of(on, real)
        }
    }

    private fun use(choice: () -> DriveChoice) {
        val node = node ?: return
        if (view.working) return
        view.working = true; view.setupProblem = null
        scope.launch {
            try {
                node.choose(withContext(Dispatchers.IO) { choice() })
                eject = null; trouble = null
                view.drive = DriveCard(node.drive.value!!.choice.name); view.homeFolders = Loaded.Loading
                if (view.phase == Phase.SETUP) { finding?.cancel(); view.step = SetupStep.ACCOUNT; if (NodeSecurity.canServe(data!!.accounts)) setUpDone() }
                else { finding?.cancel(); view.ask = null; view.folder = ""; if (view.phase == Phase.ON) refreshFiles() else settle() }
            } catch (stopped: CancellationException) { throw stopped } catch (refused: DriveNotHostable) {
                DebugEventLogger.log("DRIVE_REFUSED ${refused.reason}")
                view.setupProblem = Wrong(when (refused.reason) {
                    DriveNotHostable.Reason.NO_IDENTITY -> "Enablit can’t tell this drive from others, so it can’t keep it online safely. Try another drive."
                    DriveNotHostable.Reason.WHOLE_SYSTEM_DISK -> "That’s your whole computer. Pick one folder in it."
                    DriveNotHostable.Reason.SYSTEM_FOLDER -> "Your computer needs that folder for itself. Pick another one."
                    DriveNotHostable.Reason.NOT_ON_DRIVE -> "That folder can’t go online. Pick another one."
                }, problem("A drive or folder can't be used", "DRIVE_REFUSED ${refused.reason}"))
            } catch (failure: Exception) { say("That drive couldn’t be used", "DRIVE_CHOOSE", failure) } finally { view.working = false }
        }
    }

    override fun setUp(name: String, password: String) {
        val data = data ?: return
        if (view.working) return
        view.working = true; view.setupProblem = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { NodeSecurity.establishLocalOwner(data.accounts, name.trim(), password) }
                view.owner = NodeSecurity.getStoredUsername(data.accounts).orEmpty()
                setUpDone()
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("Your name and password couldn’t be saved", "SETUP_ACCOUNT", failure) }
            finally { view.working = false }
        }
    }
    private fun setUpDone() { justSetUp = true; view.phase = Phase.OFF; rest() }

    // ---- Pages ----

    override fun go(page: Page) {
        val was = view.page
        view.ask = null; view.page = page; choosing(false)
        when (page) {
            Page.HOME -> { loadHomeNow(); far.look() }
            // Coming back from another page, the device that was open still is. A second click leads home.
            Page.FILES -> if (view.far.open != null && was != Page.FILES) far.comeBack() else { openFolder(""); loadFavorites(); far.look() }
            Page.BIN -> loadBin()
            Page.SHARING -> { loadPeople(); loadShared() }
            Page.ACTIVITY, Page.MORE -> Unit
        }
    }
    override fun openSettings(open: Boolean) { view.ask = null; view.restSettings = open }
    override fun ask(what: Ask?) {
        view.askProblem = null
        if (what == Ask.PickDrive) { view.setupProblem = null; view.found = emptyList(); watchDrivesForSetup() } else if (view.ask == Ask.PickDrive) finding?.cancel()
        val was = view.ask
        if (was is Ask.Crashed) dismissed(was.problem)
        if (what is Ask.Report) { DebugEventLogger.log("REPORT_ASKED code=${what.problem.code}"); dismissed(what.problem) }
        view.ask = what
        if (what == FarAsk.Add) far.lookAround()
    }

    private fun refreshFiles(quietly: Boolean = false) {
        measure()
        when (view.page) {
            Page.HOME -> loadHomeNow()
            Page.FILES -> loadFiles(quietly = true)
            Page.BIN -> loadBin()
            Page.SHARING -> if (!quietly) loadShared()
            else -> Unit
        }
    }

    private fun loadHomeNow() { scope.launch { loadHome() } }
    private suspend fun loadHome() {
        val cloud = cloud ?: return
        if (!view.driveHere) return
        view.homeFolders = loaded("HOME_FILES", view.homeFolders) { cloud.files("", PAGE).files.filter { it.isFolder && !it.name.startsWith(".") }.map { HomeFolder(it.name, null) } }
        countsChanged()
    }
    private fun countsChanged() {
        val search = node?.drive?.value?.search
        view.counts = { path -> search?.filesIn(path) }
    }

    private var listing: Job? = null
    private var limit = PAGE
    override fun openFolder(path: String) { far.choose(null); view.page = Page.FILES; view.folder = path; view.words = ""; view.kind = Kind.ALL; choosing(false); limit = PAGE; view.files = Loaded.Loading; loadFiles() }
    override fun search(words: String) { view.words = words; limit = PAGE; loadFiles(quietly = true, after = 200) }
    override fun filter(kind: Kind) { choosing(false); view.kind = kind; limit = PAGE; view.files = Loaded.Loading; loadFiles() }
    override fun more() { limit = (limit + PAGE).coerceAtMost(MOST); loadFiles(quietly = true) }
    override fun sortBy(order: ListOrder) { view.ask = null; if (order == view.order) return; view.order = order; save { putString(ORDER, order.name) }; if (view.far.open == null) { limit = PAGE; view.files = Loaded.Loading; loadFiles() } }
    override fun showPictures(on: Boolean) { view.asPictures = on; save { putBoolean(PICTURES, on) } }
    override fun choosing(on: Boolean) { view.choosing = on; view.chosen = emptyList() }
    override fun choose(file: CloudFile) { view.choosing = true; view.chosen = if (view.chosen.any { it.path == file.path }) view.chosen.filter { it.path != file.path } else view.chosen + file }
    override fun chooseAll(files: List<CloudFile>) { view.choosing = true; view.chosen = files }
    private fun loadFavorites() { val cloud = cloud ?: return; if (view.driveHere && node?.state?.value?.localPort != null) scope.launch {
        try { view.favorites = cloud.favorites().mapTo(HashSet()) { it.path } } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("LOAD_FAVORITES", failure) }
    } }
    override fun favorite(file: CloudFile, on: Boolean) { val cloud = cloud ?: return; view.ask = null; scope.launch {
        try { cloud.favorite(file.path, on); view.toast = Toast(if (on) "It’s in your Favorites" else "Removed from your Favorites") }
        catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say(if ((failure as? CloudSaidNo)?.reason == "FAVORITES_FULL") "You have 500 favorites. Remove some first" else "Your Favorites didn’t change", "FAVORITE", failure) }
        loadFavorites(); if (view.kind == Kind.FAVORITES) loadFiles(quietly = true)
    } }
    override fun reload() { view.files = Loaded.Loading; loadFiles() }

    private fun loadFiles(quietly: Boolean = false, after: Long = 0) {
        val cloud = cloud ?: return
        listing?.cancel()
        if (!view.driveHere) return
        val folder = view.folder; val words = view.words; val kind = view.kind; val order = view.order
        fun fits(file: CloudFile) = !file.name.startsWith(".") && file.name.contains(words.trim(), true)
        listing = scope.launch {
            if (after > 0) delay(after)
            val got = loaded("FILES", view.files.takeIf { quietly }) {
                if (kind == Kind.RECENT) indexed { cloud.recent(PAGE) }.filter(::fits).let { Listing(it, it.size) }
                else if (kind == Kind.FAVORITES) cloud.favorites().filter(::fits).let { all -> view.favorites = all.mapTo(HashSet()) { it.path }.let { if (words.isBlank()) it else it + view.favorites }; Listing(all, all.size) }
                else if (words.isBlank() && kind == Kind.ALL) cloud.files(folder, limit, order).let { all -> all.copy(files = all.files.filter { !it.name.startsWith(".") }) }
                else {
                    // Folders are found by name among those that are on the screen; files on the whole drive.
                    val folders = if (kind == Kind.ALL) cloud.files(folder, MOST, order).files.filter { it.isFolder && fits(it) } else emptyList()
                    val files = indexed { cloud.search(words, ENDINGS[kind].orEmpty(), limit, order) }
                    Listing(folders + files.files, folders.size + files.total)
                }
            }
            view.files = got
            if (view.chosen.isNotEmpty() && view.far.open == null) got.orNull?.files?.let { now -> view.chosen = view.chosen.filter { old -> now.any { it.path == old.path } } }
        }
    }
    /** Search reads the whole drive once first. The page asks again as soon as it has. */
    private suspend fun <T> indexed(read: suspend () -> T): T = try { read() } catch (notYet: CloudSaidNo) { if (notYet.reason in setOf("SEARCH_INDEX_UNAVAILABLE", "RECENT_UNAVAILABLE")) throw SearchNotReady() else throw notYet }

    private fun loadBin() { val cloud = cloud ?: return; if (view.driveHere) scope.launch { view.bin = loaded("BIN", view.bin) { cloud.bin().sortedByDescending { it.expiresAt } } } }
    private fun loadShared() { val cloud = cloud ?: return; if (view.driveHere) scope.launch { view.shared = loaded("SHARED", view.shared) { cloud.shared().sortedBy { it.expiresAt } } } }

    /** What was there stays if a second look fails because the drive or the cloud is just leaving. */
    private suspend fun <T> loaded(what: String, before: Loaded<T>?, read: suspend () -> T): Loaded<T> = if (node?.state?.value?.localPort == null) before ?: Loaded.Loading else try { Loaded.Here(read()) }
        catch (stopped: CancellationException) { throw stopped } catch (wait: SearchNotReady) { Loaded.Loading } catch (failure: Exception) {
            DebugEventLogger.failure("LOAD_$what", failure)
            if (before is Loaded.Here && (failure as? CloudSaidNo)?.status in setOf(null, 503)) before
            else if (!view.driveHere || view.phase != Phase.ON) Loaded.Loading
            else Loaded.Failed(problem("Couldn't show $what", "LOAD_$what ${reason(failure)}"))
        }
    private class SearchNotReady : IOException()

    override fun open(file: CloudFile, among: List<CloudFile>, device: DeviceCard?) {
        val shown = among.filter { Shown.can(it, device != null) }; val at = shown.indexOfFirst { it.path == file.path }
        if (at >= 0) view.ask = Ask.Show(shown, at, device) else if (device == null) openFile(file) else view.ask = FarAsk.FileMenu(device, file, file.path in view.far.saved)
    }
    override suspend fun look(file: CloudFile, device: DeviceCard?): Shown = try {
        withContext(Dispatchers.IO) {
            val onDrive = if (device == null) node?.drive?.value?.storage?.onThisComputer(CanonicalStoragePath.parse(file.path)) ?: throw java.nio.file.NoSuchFileException("") else null
            Shown.read(file, onDrive) { most ->
                if (device == null) (node?.drive?.value?.storage?.input(CanonicalStoragePath.parse(file.path)) ?: throw java.nio.file.NoSuchFileException("")).use { if (most == null) it.readBytes() else it.readNBytes(most) }
                else if (most == null) far.read(device, file) else far.beginning(device, file, most)
            }
        }
    } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
        DebugEventLogger.failure("FILE_LOOK", failure)
        Shown.Not((failure as? FarProblem)?.says?.why ?: Shown.why(failure, view.driveHere || device != null, device != null), problem("A file can't be shown in the window", "FILE_LOOK ${(failure as? FarProblem)?.code ?: reason(failure)}"))
    }
    private val smalls = SmallImages()
    override suspend fun small(file: CloudFile, device: DeviceCard?) = smalls.of("${device?.id}:${file.size}:${file.changedAt}:${file.path}") { if (device == null) cloud?.picture(file.path, SmallImages.PIXELS) else far.picture(device, file, SmallImages.PIXELS) }

    override fun openFile(file: CloudFile) = onThisComputer(file, "FILE_OPEN", "This file didn’t open") { ThisComputer.open(it) }
    override fun showInFolder(file: CloudFile) = onThisComputer(file, "FILE_SHOW", "The folder didn’t open") { ThisComputer.show(it) }
    override fun showDrive() {
        val storage = node?.drive?.value?.storage ?: return
        system("DRIVE_SHOW", "Your drive didn’t open") { ThisComputer.open(storage.onThisComputer(CanonicalStoragePath.parse("")) ?: throw java.nio.file.NoSuchFileException("")) }
    }
    private fun onThisComputer(file: CloudFile, code: String, failed: String, act: (Path) -> Unit) {
        val storage = node?.drive?.value?.storage ?: return
        view.ask = null
        system(code, failed) { act(storage.onThisComputer(CanonicalStoragePath.parse(file.path)) ?: throw java.nio.file.NoSuchFileException("")) }
    }
    private fun system(code: String, failed: String, act: () -> Unit) {
        scope.launch { try { withContext(Dispatchers.IO) { act() } } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say(failed, code, failure) } }
    }

    /** Runs a question that was answered: it closes when done, and otherwise says what is wrong. */
    private fun carryOut(code: String, failed: String, done: String? = null, then: Ask? = null, act: suspend () -> Unit) {
        if (view.working) return
        view.working = true; view.askProblem = null
        val asked = view.ask
        scope.launch {
            try { act(); if (view.ask === asked) view.ask = then; if (done != null) view.toast = Toast(done) }
            catch (stopped: CancellationException) { throw stopped }
            catch (typed: Typed) { wrong(code, typed.message.orEmpty()) }
            catch (no: FarProblem) { if (no.typed) view.askProblem = Wrong("${no.says.title}. ${no.says.why}", problem(failed.replace("’", "'"), "$code ${no.code}")) else { if (view.ask === asked && asked !is FarAsk.SignIn && asked != FarAsk.Add) view.ask = null; far.saidNo(no, "", code, failed.replace("’", "'")) } }
            catch (failure: Exception) { if (view.ask === asked) view.ask = null; say(failed, code, failure) }
            finally { view.working = false }
        }
    }

    private fun checkName(name: String, folder: String) {
        if (name.isBlank()) throw Typed("Type a name first.")
        if (name.any { it in "/\\:*?\"<>|" } || name.trim('.').isEmpty() || name.startsWith(".")) throw Typed("A name can’t start with a dot or have / \\ : * ? \" < > | in it.")
        val storage = node?.drive?.value?.storage ?: return
        val path = runCatching { CanonicalStoragePath.parse(folder).child(name) }.getOrElse { throw Typed("Your drive can’t hold that name.") }
        if (storage.entry(path) != null) throw Typed("There already is something with this name.")
        when (storage.refusal(path, 0)) {
            StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE -> throw Typed("Your drive can’t hold that name.")
            StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE -> throw Typed("There already is something with this name.")
            else -> Unit
        }
    }

    override fun rename(file: CloudFile, name: String) = carryOut("FILE_RENAME", "The name didn’t change") {
        if (name.trim() == file.name) return@carryOut
        withContext(Dispatchers.IO) { checkName(name.trim(), LocalCloud.parentOf(file.path)) }
        cloud!!.rename(file, name.trim())
        if (file.path == view.folder) openFolder(LocalCloud.parentOf(file.path))
    }
    override fun makeFolder(name: String) { val folder = view.folder; carryOut("FOLDER_MAKE", "The folder wasn’t made") {
        withContext(Dispatchers.IO) { checkName(name.trim(), folder) }
        cloud!!.makeFolder(folder, name.trim())
    } }
    override fun toBin(file: CloudFile) = carryOut("FILE_DELETE", "This wasn’t moved to the Bin", "Moved to the Bin") { cloud!!.moveToBin(file); if (file.path == view.folder) openFolder(LocalCloud.parentOf(file.path)) }
    override fun toBin(files: List<CloudFile>) = carryOut("FILE_DELETE", "Not everything was moved to the Bin", "Moved to the Bin") {
        // One that can't go doesn't keep the others.
        var no: Exception? = null
        for (file in files) try { cloud!!.moveToBin(file) } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("FILE_DELETE", failure); no = failure }
        choosing(false); no?.let { throw it }
    }
    private var lookingFor: Job? = null
    override fun folders(folder: String) {
        val cloud = cloud ?: return
        view.target = folder; view.targets = Loaded.Loading
        lookingFor?.cancel()
        lookingFor = scope.launch { view.targets = loaded("FOLDERS", null) { cloud.files(folder, MOST).files.filter { it.isFolder && !it.name.startsWith(".") }.map { it.path } } }
    }
    override fun move(files: List<CloudFile>, folder: String) = carryOut("FILE_MOVE", "This wasn’t moved") {
        val stayed = cloud!!.move(files, folder)
        fun why(reason: String) = when (reason) {
            "NAME_TAKEN" -> "That folder already has something with this name."; "INTO_ITSELF" -> "A folder can’t go into itself."
            "ALREADY_THERE" -> "It’s in that folder already."; "NOT_FOUND" -> "It isn’t on your drive any more."
            else -> throw CloudSaidNo(500, reason)
        }
        if (files.size == 1 && stayed.isNotEmpty()) throw Typed(why(stayed[0].second))
        val inside = files.any { it.path == view.folder }
        if (inside) openFolder(LocalCloud.parentOf(view.folder)) else choosing(false)
        if (stayed.isEmpty()) view.toast = Toast("Moved")
        else {
            DebugEventLogger.log("FILE_MOVE stayed=${stayed.size} of ${files.size} ${stayed.map { it.second }.distinct()}")
            view.toast = Toast("${files.size - stayed.size} of ${files.size} moved. " + if (stayed.all { it.second == "NAME_TAKEN" }) "That folder already has something with the names of the others." else "The others stay where they are.", problem("Some files weren't moved", "FILE_MOVE ${stayed[0].second}"))
        }
    }
    override fun share(file: CloudFile, hours: Int) = carryOut("SHARE_MAKE", "The link wasn’t made", "Link copied. Send it to anyone.") {
        val made = cloud!!.share(file.path, hours)
        window.copy(made.link); did(Mission.SHARE)
    }
    override fun stopSharing(file: SharedFile) { scope.launch {
        try { cloud!!.stopSharing(file.token); view.toast = Toast("Sharing stopped") } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("Sharing didn’t stop", "SHARE_STOP", failure) }
        loadShared()
    } }
    override fun putBack(file: BinnedFile) { scope.launch {
        try { cloud!!.putBack(file.id); view.toast = Toast("Put back where it was") } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("This wasn’t put back", "BIN_RESTORE", failure) }
        loadBin()
    } }
    override fun emptyBin() = carryOut("BIN_EMPTY", "The Bin wasn’t emptied", "The Bin is empty") { cloud!!.emptyBin(); loadBin() }

    // ---- Other devices ----

    override fun openDevice(id: String?) { if (id == null) openFolder("") else { view.ask = null; far.choose(id) } }
    override fun findDevice(link: String) = carryOut("OTHER_DEVICE_FIND", "This device wasn’t added") { val next = far.find(link); if (view.ask == FarAsk.Add) view.ask = next }
    override fun meetDevice(id: String) { if (!view.working) { view.askProblem = null; view.ask = far.meet(id) } }
    override fun setFindable(on: Boolean) { view.findable = on; save { putBoolean(SameWifi.SETTING, on) }; if (on && view.door == SameWifi.Door.FAILED) wifi?.again() else wifi?.allow(on); far.lookAround() }
    override fun signInDevice(to: FarAsk.SignIn, name: String, password: String, called: String) = carryOut("OTHER_DEVICE_SIGN_IN", "This computer couldn’t keep the sign-in") { far.signIn(to, name, password, called) }
    override fun signInAgain() = far.signInAgain()
    override fun nameDevice(device: DeviceCard, name: String) = carryOut("OTHER_DEVICE_NAME", "The name didn’t change") { far.name(device, name) }
    override fun removeDevice(device: DeviceCard) = carryOut("OTHER_DEVICE_REMOVE", "This device wasn’t removed") { far.remove(device) }
    override fun farFolder(path: String) { view.ask = null; far.openFolder(path) }
    override fun farReload() { view.ask = null; far.reload() }
    override fun farMakeFolder(to: FarAsk.NewFolder, name: String) = carryOut("OTHER_DEVICE_FOLDER", "The folder wasn’t made") { far.makeFolder(to, name) }
    override fun farRename(what: FarAsk.Rename, name: String) = carryOut("OTHER_DEVICE_RENAME", "The name didn’t change") { far.rename(what, name) }
    override fun farFolders(device: DeviceCard, folder: String) = far.folders(device, folder)
    override fun farMove(what: FarAsk.Move, folder: String) = carryOut("OTHER_DEVICE_MOVE", "This wasn’t moved") { val stayed = far.move(what, folder); choosing(false); went(what.files.size, stayed, "Moved", "OTHER_DEVICE_MOVE") }
    override fun farDelete(what: FarAsk.Delete) = carryOut("OTHER_DEVICE_DELETE", "This wasn’t moved to the Bin") { val stayed = far.delete(what); choosing(false); went(what.files.size, stayed, "Moved to the Bin of ${what.device.name}", "OTHER_DEVICE_DELETE") }
    private fun went(all: Int, stayed: List<FarProblem>, said: String, code: String) {
        if (stayed.isEmpty()) { view.toast = Toast(said); return }
        val why = stayed.first(); DebugEventLogger.log("$code stayed=${stayed.size} of $all ${stayed.map { it.code }.distinct()}")
        view.toast = Toast("${if (stayed.size == all) "None" else "${all - stayed.size}"} of $all moved. " + if (stayed.all { it.of.kind == OtherCloudProblem.Kind.NAME_TAKEN }) "That folder already has something with the names of the others." else "${why.says.title}.", problem("Some files of another device weren't moved", "$code ${why.code}"))
    }
    override fun save(device: DeviceCard, file: CloudFile, again: Boolean) { view.ask = null; far.save(device, file, again) }
    override fun saveAll(device: DeviceCard, files: List<CloudFile>) { choosing(false); far.saveAll(device, files) }
    override fun openCopy(device: DeviceCard, file: CloudFile) = carryOut("COPY_OPEN", "This file didn’t open") { val copy = far.copy(device, file); withContext(Dispatchers.IO) { ThisComputer.open(copy) } }
    override fun showCopy(device: DeviceCard, file: CloudFile) = carryOut("COPY_SHOW", "The folder didn’t open") { val copy = far.copy(device, file); withContext(Dispatchers.IO) { ThisComputer.show(copy) } }

    override fun pickFiles() = window.pickFiles { addFiles(it) }
    override fun addFiles(files: List<Path>) {
        if (view.page == Page.FILES && view.far.open != null) { view.far.device?.let { far.send(it, view.far.folder, files) }; return }
        val node = node ?: return
        if (files.isEmpty() || !view.driveHere || view.phase != Phase.ON) return
        val folder = if (view.page == Page.FILES) view.folder else ""
        scope.launch {
            val refused = mutableListOf<Pair<String, StorageRefusal>>(); var failed: Exception? = null; var added = 0
            val all = withContext(Dispatchers.IO) { everyFile(files, folder).map { (file, into) -> Triple(file, into, runCatching { Files.size(file) }.onFailure { DebugEventLogger.failure("ADD_SIZE", it) }.getOrDefault(0L)) } }
            val batch = adding.begin(all.size, all.sumOf { it.third })
            try {
                for ((file, into, size) in all) {
                    if (batch.stopped) break
                    try {
                        val name = withContext(Dispatchers.IO) { ensureFolder(into); node.add(file, CanonicalStoragePath.parse(into)) }
                        added++; node.activity.emit("upload", name, view.owner)
                        AuditLogger.done(AuditAction.FILE_UPLOAD, if (into.isEmpty()) name else "$into/$name", view.owner, size)
                    } catch (stopped: CancellationException) { if (!isActive) throw stopped }
                    catch (no: UploadRefused) { DebugEventLogger.log("ADD_REFUSED ${no.reason}"); refused += file.fileName.toString() to no.reason }
                    catch (failure: Exception) { DebugEventLogger.failure("ADD_FILE", failure); failed = failure; if (!view.driveHere || view.phase != Phase.ON) break }
                    adding.oneDone(size)
                }
            } finally { adding.end(batch); show(TransferManager.snapshot.value.items) }
            if (added > 0) did(Mission.SEND)
            when {
                failed != null -> say(if (added == 0) "Your files weren’t added" else "Some files weren’t added", "ADD_FILE", failed)
                refused.isNotEmpty() -> view.toast = Toast(refusedWords(refused), problem("A file couldn't be added", "ADD_REFUSED ${refused.first().second}"))
            }
        }
    }
    private fun refusedWords(refused: List<Pair<String, StorageRefusal>>): String {
        val what = if (refused.size == 1) "“${refused[0].first.take(40)}”" else "${refused.size} files"
        return when (refused[0].second) {
            StorageRefusal.FILE_TOO_BIG_FOR_DRIVE -> "$what can’t go on this drive: files must be smaller than 4 GB."
            StorageRefusal.DRIVE_FULL -> "Not enough space on your drive for $what."
            else -> "$what can’t be added: your drive can’t hold the name."
        }
    }
    /** Dropped folders bring what is in them. Links are left out: they could lead anywhere. */
    private fun everyFile(files: List<Path>, folder: String): List<Pair<Path, String>> = files.flatMap { top ->
        if (Files.isRegularFile(top, LinkOption.NOFOLLOW_LINKS)) listOf(top to folder)
        else if (Files.isDirectory(top, LinkOption.NOFOLLOW_LINKS)) Files.walk(top).use { all -> all.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) && !it.fileName.toString().startsWith(".") }.toList() }
            .map { it to (listOf(folder, top.fileName.toString()) + top.relativize(it.parent).map(Path::toString)).filter(String::isNotEmpty).joinToString("/") }
        else emptyList()
    }
    private fun ensureFolder(folder: String) {
        val storage = node?.drive?.value?.storage ?: return
        var path = CanonicalStoragePath.parse("")
        for (name in CanonicalStoragePath.parse(folder).segments) { path = path.child(name); if (storage.entry(path) == null && !storage.mkdir(path) && storage.entry(path) == null) throw IOException("The folder could not be made") }
    }

    // ---- What moves and what happened ----

    /** Several files added here are one row with one total: nobody follows 300 rows that come and go. */
    private val adding = Adding()
    /** In the order they began, so that rows keep their place while they move. */
    private var order = emptyList<String>()

    /** Files of other devices: a row for each that moves, and one for all that wait behind them. */
    private fun withOther(items: List<TransferItem>, row: (TransferItem) -> Moving): List<Moving> = items.groupBy { it.scope.device to it.isDownload }.flatMap { (to, all) ->
        val (wait, go) = all.partition { it.bytesTransferred == 0L }
        if (wait.size <= 3) all.map(row)
        else go.map(row) + Moving(waitingId(to.first, to.second), "${wait.size} more files", null, !to.second, "Waiting", true, "", 0, wait.size, to.first, if (wait.all { it.totalBytes >= 0 }) wait.sumOf { it.totalBytes } else null)
    }
    private fun waitingId(device: String?, saving: Boolean) = "waiting:$saving:$device"
    private var savedOrSent = emptyList<String>()

    private fun show(items: List<TransferItem>) {
        val at = System.currentTimeMillis()
        val together = adding.many
        val now = items.filter { !it.status.terminal && !(together && it.source == TransferSource.LOCAL) }.associateBy { it.id }
        order = order.filter { it in now } + now.values.filter { it.id !in order }.sortedBy { it.lastUpdateMs }.map { it.id }
        fun row(it: TransferItem): Moving {
            val speed = it.recentSpeed(at)
            val other = it.source == TransferSource.OTHER_DEVICE
            // What another device sends comes in, and what this computer's own cloud sends goes out.
            return Moving(it.id, it.filename, it.percent, if (other) !it.isDownload else it.isDownload, when (it.status) {
                TransferStatus.WAITING -> Words.left(it.totalBytes - it.bytesTransferred, it.steadySpeed(at)).ifEmpty { "Waiting" }; TransferStatus.VERIFYING -> "Almost done"; TransferStatus.CANCEL_REQUESTED -> "Stopping"
                else -> if (it.totalBytes < 0) "" else Words.left(it.totalBytes - it.bytesTransferred, it.steadySpeed(at))
            }, it.canCancel && it.status != TransferStatus.CANCEL_REQUESTED, Words.sizeOf(it.bytesTransferred, it.totalBytes), speed, other = if (other) it.scope.device ?: "another device" else null,
                toGo = if (it.totalBytes < 0) null else (it.totalBytes - it.bytesTransferred).coerceAtLeast(0), pace = it.steadySpeed(at))
        }
        val (others, own) = order.map { now.getValue(it) }.partition { it.source == TransferSource.OTHER_DEVICE }
        val one = withOther(others, ::row) + own.map(::row)
        view.moving = if (together) listOf(adding.row(items.filter { it.source == TransferSource.LOCAL && !it.status.terminal }.sumOf { it.bytesTransferred }, at)) + one else one
        movingNow.value = view.moving.isNotEmpty(); tells.moving(items)
        view.notFinished = items.filter { it.needsALook() && it.id !in dismissed }
            .sortedByDescending { it.lastUpdateMs }.take(3).map { NotFinished(it.id, it.filename, !it.isDownload, it.scope.device) }
        items.filter { it.source == TransferSource.OTHER_DEVICE && it.status == TransferStatus.COMPLETED }.map { it.id }.let { if (it != savedOrSent) { savedOrSent = it; showHistory() } }
        keepAwake()
    }
    private val dismissed = HashSet<String>()
    override fun forgetNotFinished(id: String) { dismissed += id; view.notFinished = view.notFinished.filter { it.id != id } }
    override fun stopMoving(id: String) {
        view.ask = null
        val ids = if (id.startsWith("waiting:")) TransferManager.snapshot.value.active.filter { it.source == TransferSource.OTHER_DEVICE && it.bytesTransferred == 0L && waitingId(it.scope.device, it.isDownload) == id }.map { it.id }
            else if (id != Adding.ID) listOf(id) else { adding.stop(); TransferManager.snapshot.value.active.filter { it.source == TransferSource.LOCAL }.map { it.id } }
        scope.launch(Dispatchers.IO) { ids.forEach(TransferManager::requestCancellation) }
    }

    private fun happened(event: ActivityEvent) {
        val you = event.actor.equals(view.owner, ignoreCase = true)
        if (event.action == "login" || event.action == "invite_redeemed") {
            if (you) { did(Mission.OPEN); if (view.ask == Ask.FirstCode) view.ask = Ask.PhoneIsIn }
            else save { putString(SEEN, (seen() + event.actor.lowercase()).joinToString("\n")) }
            loadPeople()
        }
        if (event.action == "upload") did(Mission.SEND)
        if (event.action == "delete" || event.action.startsWith("bin_")) if (view.page == Page.BIN) loadBin()
    }
    /** The phone's words, from the one file that has them. */
    private fun showHistory() { view.happened = (historyRows(AuditLogger.history.value, view.owner) + deviceRows(TransferManager.snapshot.value.items, "this computer")).sortedByDescending { it.at }.map { Happened(it.icon, tintOf(it.icon), it.title, it.at, it.place) } }
    private fun tintOf(icon: ImageVector) = when (icon) {
        Lucide.Upload, Lucide.Link -> 2
        Lucide.User, Lucide.Users -> 3
        Lucide.FolderPlus, Lucide.FolderInput -> 4
        Lucide.Trash2, Lucide.FolderX, Lucide.RotateCcw, Lucide.Lock, Lucide.Link2Off -> 0
        else -> 1
    }

    private fun loadMissions() { view.missions = settings?.getString(DONE, null).orEmpty().split("\n").mapNotNull { saved -> Mission.entries.firstOrNull { it.name == saved } }.toSet() }
    private fun did(mission: Mission) {
        if (mission in view.missions) return
        view.missions = view.missions + mission
        save { putString(DONE, view.missions.joinToString("\n") { it.name }) }
    }
    override fun hideMissions() { view.showMissions = false; save { putBoolean(MISSIONS, false) } }
    override fun showMissions() { view.missions = emptySet(); view.showMissions = true; save { putBoolean(MISSIONS, true).putString(DONE, "") }; go(Page.HOME) }

    // ---- People ----

    private fun seen(): Set<String> = settings?.getString(SEEN, null).orEmpty().split("\n").filter { it.isNotEmpty() }.toSet()
    private fun loadPeople() {
        val data = data ?: return
        scope.launch {
            try {
                val profiles = withContext(Dispatchers.IO) { NodeSecurity.listProfiles(data.accounts) }
                view.people = profiles.filter { it.isOwner || it.canLogin }.sortedWith(compareBy({ !it.isOwner }, { it.createdAt }))
                    .map { Person(it.profileId, it.displayName, ROLES.indexOf(it.role).coerceAtLeast(0), it.isOwner, it.isOwner || it.displayName.lowercase() in seen()) }
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("The people couldn’t be shown", "PEOPLE_LOAD", failure) }
        }
    }

    private suspend fun accounts(change: (KeyValueStore) -> Unit) { val data = data!!; withContext(Dispatchers.IO) { change(data.accounts) }; loadPeople() }

    override fun invite(name: String, right: Int) {
        val wanted = name.trim()
        val random = SecureRandom()
        val password = EasyPassword.of(random::nextInt)
        if (view.working) return
        view.working = true; view.askProblem = null
        scope.launch {
            try {
                when {
                    wanted.isEmpty() -> wrong("PERSON_ADD", "Type a name first.")
                    wanted.length > 64 || wanted.any { it.isISOControl() } -> wrong("PERSON_ADD", "That name is too long.")
                    view.people.any { it.name.equals(wanted, ignoreCase = true) } || wanted.equals(view.owner, true) -> wrong("PERSON_ADD", "Someone with this name can already open your drive.")
                    else -> { accounts { NodeSecurity.createProfile(it, wanted, ROLES[right], password) }; save { putString(SEEN, (seen() - wanted.lowercase()).joinToString("\n")) }
                        did(Mission.SHARE); view.ask = Ask.Invited(wanted, password) }
                }
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { view.ask = null; say("$wanted wasn’t invited", "PERSON_ADD", failure) } finally { view.working = false }
        }
    }
    override fun changeRight(person: Person, right: Int) = carryOut("PERSON_CHANGE", "This didn’t change", "Saved") { accounts { NodeSecurity.updateProfile(it, person.id, role = ROLES[right]) } }
    override fun removePerson(person: Person) = carryOut("PERSON_REMOVE", "${person.name} wasn’t removed", "${person.name} can’t open your drive any more") { accounts { NodeSecurity.deleteProfile(it, person.id) } }

    override fun changePassword(now: String, next: String) = carryOut("PASSWORD_CHANGE", "Your password didn’t change", "Your password is changed") {
        if (next.length < 8) throw Typed("The new password needs at least 8 characters.")
        if (!node!!.changePassword(now, next)) throw Typed("The password now isn’t right.")
        loadPeople()
    }

    override fun newPassword(next: String, again: String) = carryOut("PASSWORD_NEW", "Your password didn’t change", "Your new password is set") {
        if (next.length < 8) throw Typed("The new password needs at least 8 characters.")
        if (next != again) throw Typed("The two aren’t the same. Type them again.")
        when (withContext(Dispatchers.IO) { mode.owner(window.asParent) }) {
            OwnerAnswer.YES -> Unit
            OwnerAnswer.NO -> { DebugEventLogger.log("PASSWORD_NEW not confirmed"); throw Typed("Your password didn’t change, because your computer couldn’t confirm that it’s you. Try again.") }
            OwnerAnswer.NO_PASSWORD -> { DebugEventLogger.log("PASSWORD_NEW no computer password"); throw Typed("Your computer has no password, so Enablit can’t tell that it’s you. Set one in your computer’s settings, then try again.") }
        }
        // They may have closed the question while the system was still asking.
        if (view.ask !== Ask.NewPassword) throw CancellationException("The question was closed")
        node!!.newPassword(next)
        loadPeople()
    }

    // ---- Settings ----

    private fun save(change: KeyValueStore.Editor.() -> Unit) {
        val store = settings ?: return
        if (!store.edit().apply(change).commit()) say("This couldn’t be saved", "SETTINGS_SAVE", IOException("commit"))
    }
    override fun setTells(on: Boolean) { view.tells = on; save { putBoolean(TELLS, on) } }
    override fun nameThis(name: String) = carryOut("DEVICE_NAME", "The name couldn’t be saved", "People see the new name now") {
        val new = DeviceName.clean(name) ?: throw Typed("Type a name first.")
        if (!withContext(Dispatchers.IO) { DeviceName.set(data!!.accounts, new) }) throw IOException("commit")
        view.deviceName = new
    }
    override fun chooseLook(mode: ThemeMode) { view.look = mode; save { putString(LOOK, mode.name) } }
    override fun setAtLogin(on: Boolean) {
        view.atLogin = on
        scope.launch {
            try {
                if (!mode.practice) withContext(Dispatchers.IO) { ThisComputer.startAtLogin(on, System.getProperty("jpackage.app-path")) }
                save { putBoolean(LOGIN, on) }
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { view.atLogin = !on; say("Your computer didn’t take this change", "START_AT_LOGIN", failure) }
        }
    }
    override fun setStayAwake(on: Boolean) { view.stayAwake = on; save { putBoolean(AWAKE, on) }; keepAwake() }
    private var awakeAsked = false
    /** While the cloud is on, if the person wants that; and always while a file is moving, also from another device with this cloud off. */
    private fun keepAwake() {
        val want = view.phase == Phase.ON && view.stayAwake || view.moving.isNotEmpty()
        if (want == awakeAsked || mode.practice) return
        awakeAsked = want
        scope.launch(Dispatchers.IO) { runCatching { ThisComputer.stayAwake(want) }.onFailure { DebugEventLogger.failure("STAY_AWAKE", it) } }
    }

    override fun newLink() = carryOut("NEW_LINK", "You didn’t get a new link", "You have a new link") {
        // Only the key of the link it has now can delete that record.
        if (agreement!!.deletePending && !checkIns!!.deletePending()) throw RecordNotDeleted()
        checkIns!!.changingKey(scope) { node!!.changeLink() }; showAgreement(); trouble = null; settle()
        view.link = withContext(Dispatchers.IO) { node!!.link() }
        // The one from before stands for the old link.
        wifi?.again()
        if (view.phase == Phase.ON) scope.launch { checkingIn { checkInAtStart() } }
    }
    override fun deleteRecord() = carryOut("SERVICE_FORGET", NOT_DELETED, "Deleted") { checkIns!!.forget(); view.forgotten = true }
    override fun shareAgain() = carryOut("SERVICE_SHARE", "This couldn’t be saved", "Thank you") { checkIns!!.startAgain(); view.forgotten = false }
    override fun removeData() {
        if (view.working) return
        view.working = true
        scope.launch {
            try {
                if (!mode.practice && view.atLogin) withContext(Dispatchers.IO) { ThisComputer.startAtLogin(false, "") }
                wanted = false; waking?.cancel(); waking = null
                far.stopAll()
                // Or the copy of the log would be written again behind its back.
                withContext(Dispatchers.IO) { lastCrash.forget(); lastCrash.end() }
                checkIns!!.changingKey(scope) { node!!.forget() }
                DebugEventLogger.clear()
                wifi?.allow(false); view.findable = false; view.reports = emptyList()
                far.forgotten()
                view.ask = null; view.restSettings = false; view.looking = false; view.deviceName = null; view.link = null; view.atLogin = false; view.stayAwake = false; view.tells = true; view.look = ThemeMode.SYSTEM
                view.happened = emptyList(); view.missions = emptySet(); view.owner = ""; view.driveHere = false; view.forgotten = false; view.askAge = false; turnOnThen = false; showAgreement(); trouble = null; justSetUp = false
                view.step = SetupStep.WELCOME; view.phase = Phase.SETUP; watchDrivesForSetup()
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { view.ask = null; say("Not everything could be removed", "FORGET", failure) }
            finally {
                view.working = false
                withContext(Dispatchers.IO) { runCatching { lastCrash.begin() }.onFailure { DebugEventLogger.failure("CRASH_BEGIN", it) } }
            }
        }
    }

    override fun copyLink() { view.link?.let { copy(it, "Link copied") } }
    override fun copyInvitation(name: String) { view.link?.let { copy(Invitation.write(view.owner, it, name), "Invitation copied") } }
    override fun copy(text: String, said: String) { window.copy(text); view.toast = Toast(said) }
    override fun help() = system("HELP", "The help page didn’t open") { ThisComputer.browse(HELP) }
    override fun privacy() = system("PRIVACY", "The page didn’t open") { ThisComputer.browse(PRIVACY) }

    override fun terms() = system("TERMS", "The page didn’t open") { ThisComputer.browse(TERMS) }

    // ---- Reports ----

    /** Both pages about who the cloud is for have one name: a report never says the answer. */
    private fun page() = if (view.step.let { it == SetupStep.AGE || it == SetupStep.PARENT } && (view.askAge || view.phase == Phase.SETUP)) "setup age" else when (view.phase) { Phase.ON -> view.page.name.lowercase(); Phase.SETUP -> "setup ${view.step.name.lowercase()}"; Phase.OFF -> if (view.looking) "${view.page.name.lowercase()}, cloud off" else if (view.restSettings) "settings" else "start"; else -> view.phase.name.lowercase() }
    /** A record that wasn't deleted is always about the same page: where it was said would tell an adult's cloud from another. */
    private fun problem(title: String, code: String) = AppProblem(title, code, happenedAt = System.currentTimeMillis(), screen = if (code.startsWith("SERVICE_FORGET")) "what enablit shares" else page())
    private fun reason(failure: Exception) = (failure as? CloudSaidNo)?.reason ?: failure::class.simpleName.orEmpty()
    private fun say(text: String, code: String, failure: Exception, title: String) { DebugEventLogger.failure(code, failure); view.toast = Toast(text, problem(title, "$code ${reason(failure)}")) }
    private fun say(text: String, code: String, failure: Exception) {
        DebugEventLogger.failure(code, failure)
        view.toast = Toast(text, problem(text.replace("’", "'").replace(Regex("^.* wasn't (invited|removed)$"), "A person wasn't $1"), "$code ${reason(failure)}"))
    }
    /** [text] is one of the app's own sentences, never with a name in it. Its first words tell one from the other in the code. */
    private fun wrong(code: String, text: String) {
        view.askProblem = Wrong(text, problem(text.replace("’", "'"), "$code " + text.uppercase().replace(Regex("[^A-Z0-9 ]"), "").trim().split(" ").take(6).joinToString("_")))
    }

    internal fun composed(report: Ask.Report) = reports.compose(report.problem, report.draft.note, report.draft.withComputer, page(), report.draft.id)
    private fun showReports() { scope.launch { view.reports = withContext(Dispatchers.IO) { reports.history.all() } } }
    /** When the window can't be drawn. Not on the window's thread. */
    fun reportNow(problem: AppProblem) { runCatching { reports.send(reports.compose(problem, "", false, page())) }.onFailure { DebugEventLogger.failure("REPORT", it) } }
    override fun sendReport(report: Ask.Report) {
        if (view.working) return
        view.working = true
        scope.launch {
            val made = composed(report)
            val outcome = withContext(Dispatchers.IO) { runCatching { reports.send(made) }.onFailure { DebugEventLogger.failure("REPORT", it) }.getOrDefault(Reports.Outcome.FAILED) }
            view.working = false; view.ask = Ask.ReportDone(outcome, report, made.readable()); showReports()
        }
    }

    /** Something nothing else caught. From any thread. */
    fun crashed(problem: AppProblem) { runCatching { lastCrash.note(problem, page()) }.onFailure { DebugEventLogger.failure("CRASH_NOTE", it) } }
    override fun dismissed(problem: AppProblem) {
        if (problem.kind == ProblemKind.CRASH) runCatching { lastCrash.forget() }.onFailure { DebugEventLogger.failure("CRASH_FORGET", it) }
    }
    /** Once the person sees the window and nothing else is going on. Nothing waits for it. */
    private fun askAboutCrash() { scope.launch {
        val found = withContext(Dispatchers.IO) { runCatching { lastCrash.begin() }.onFailure { DebugEventLogger.failure("CRASH_BEGIN", it) }.getOrNull() }
        launch(Dispatchers.IO) { while (isActive) { runCatching { lastCrash.keepLog() }.onFailure { DebugEventLogger.failure("CRASH_LOG", it) }; delay(KEEP_LOG_MS) } }
        if (found == null) return@launch
        while (!quiet()) delay(500)
        view.ask = Ask.Crashed(found)
    } }
    private fun quiet() = window.onScreen && view.welcomed && view.ask == null && view.toast == null && !view.askAge && view.update?.needed != true &&
        (view.phase == Phase.SETUP || view.phase == Phase.ON || view.phase == Phase.OFF && view.stage !is Stage.Waking && view.stage != Stage.Awake)

    // ---- The window and the end ----

    override fun closeWindow() {
        val on = view.phase == Phase.ON || view.phase == Phase.OFF && (view.stage is Stage.Waking || wanted) || view.moving.isNotEmpty()
        if (!on || !window.canHide) return quit()
        if (view.ask == Ask.FirstClose) { save { putBoolean(CLOSED, true) }; view.ask = null; return window.hide() }
        if (settings?.getBoolean(CLOSED, false) == true) return window.hide()
        view.ask = Ask.FirstClose
    }
    override fun quit(sure: Boolean) {
        if (!sure && view.moving.isNotEmpty()) { view.ask = Ask.QuitMoving; return }
        window.end()
    }

    private var over = false
    /** Ends the cloud cleanly. Waits for it, so only when the app is closing. */
    @Synchronized fun shutDown() {
        if (over) return
        over = true
        waking?.cancel(); wanted = false
        // What is half saved goes away with it, here and on the other device.
        runCatching { runBlocking { withTimeoutOrNull(5_000) { far.stopAll() } } }.onFailure { DebugEventLogger.failure("STOP_COPIES", it) }
        far.close(); wifi?.close()
        runCatching { cloud?.signOut() }.onFailure { DebugEventLogger.failure("SIGN_OUT", it) }
        runCatching { node?.stopAndWait() }.onFailure { DebugEventLogger.failure("STOP", it) }
        runCatching { if (awakeAsked) ThisComputer.stayAwake(false) }.onFailure { DebugEventLogger.failure("STAY_AWAKE", it) }
        scope.cancel()
        runCatching { lastCrash.end() }.onFailure { DebugEventLogger.failure("CRASH_END", it) }
        runCatching { data?.close() }.onFailure { DebugEventLogger.failure("DATA_CLOSE", it) }
    }

    companion object {
        val ROLES = listOf("VIEWER", "EDITOR", "MANAGER")
        private const val KEEP_LOG_MS = 5_000L
        private const val LOOK = "desktop_look"; private const val LOGIN = "desktop_at_login"; private const val AWAKE = "desktop_stay_awake"; private const val TELLS = "desktop_tells"
        private const val ORDER = "desktop_files_order"; private const val PICTURES = "desktop_files_pictures"
        private const val MISSIONS = "desktop_missions"; private const val DONE = "desktop_missions_done"; private const val SEEN = "desktop_seen_people"; private const val CLOSED = "desktop_closed_once"
        private const val NETWORK_MS = 3_000L; private const val LOOK_AGAIN_MS = 10_000L
        private const val FIRST_LOOK_MS = 8_000L; private const val SLOW_MS = 9_000L
        private const val PAGE = 200; private const val MOST = 500
        const val HELP = "https://enablit.pages.dev/support/"
        /** Fixed here on purpose: see [Updates]. */
        const val DOWNLOAD = "https://enablit.pages.dev/download/"
        const val PRIVACY = "https://enablit.pages.dev/privacy/"
        /** The same words for everybody whose record wasn't deleted, see [RecordNotDeleted]. */
        private const val NOT_DELETED = "Your record wasn’t deleted. Check your internet and try again"
        const val TERMS = "https://enablit.pages.dev/terms/"

        private val ENDINGS: Map<Kind, List<String>> = run {
            val known = ("jpg jpeg png gif webp heic heif bmp svg tif tiff avif dng raw pdf doc docx odt rtf txt md pages xls xlsx ods csv ppt pptx odp key numbers epub").split(" ")
            fun of(vararg kinds: FileTypeClass) = known.filter { fileTypeClassOf(false, null, "x.$it") in kinds }
            mapOf(Kind.PHOTOS to of(FileTypeClass.IMAGE), Kind.DOCUMENTS to of(FileTypeClass.DOCUMENT, FileTypeClass.PDF))
        }
    }
}
