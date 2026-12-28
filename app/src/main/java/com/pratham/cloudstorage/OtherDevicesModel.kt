package com.pratham.cloudstorage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** A device in the list. [online] is null until it was asked. */
data class DeviceRow(val nodeId: String, val name: String, val kind: OtherDevice.Kind, val storage: String?, val online: Boolean?, val permissions: Set<String>, val username: String,
                     /** It was asked, and nobody could say. */ val unsure: Boolean = false, /** On this Wi-Fi. */ val near: Boolean = false) {
    fun may(what: String) = what in permissions
}

/** A device found on this Wi-Fi. [known]: what this phone calls it already. */
data class NearDevice(val nodeId: String, val kind: OtherDevice.Kind, val known: String?, val signedIn: Boolean) {
    val name: String get() = known ?: SameWifi.plainName(kind, nodeId)
}

/** The sign-in page: for a device just found, or one whose sign-in ended ([known]). */
data class DeviceSignIn(val nodeId: String, val kind: OtherDevice.Kind, val name: String, val username: String, val known: Boolean,
                        /** Whose device it is, when their invitation said so. */ val from: String? = null,
                        val online: Boolean? = null, val working: Boolean = false, val problem: DeviceProblem? = null,
                        /** Of a new device from this Wi-Fi: what it has to show on its own screen too. */ val code: String? = null)

data class OtherDevicesState(
    val devices: List<DeviceRow> = emptyList(),
    /** The device whose files are open; null for this phone. */
    val current: DeviceRow? = null,
    /** The files of [current]. */
    val files: NativeFilesState? = null,
    val place: FilesPlace? = null,
    val signIn: DeviceSignIn? = null,
    /** Something that takes a moment, for a message on screen. */
    val doing: String? = null,
    /** The latest thing said about any other device. */
    val notice: FilesNotice? = null,
    /** A file that is on this phone already, and waits for a yes before it is saved a second time. */
    val savedBefore: NativeDocument? = null,
    /** What this phone is called for the people who may open it; null until its owner named it. */
    val own: String? = null,
    /** Who is on this Wi-Fi. */
    val near: List<NearDevice> = emptyList(),
    /** Its owner lets others on the Wi-Fi find this phone. */
    val findable: Boolean = false,
    /** Whether they can now. */
    val door: SameWifi.Door = SameWifi.Door.SHUT
)

/** What the screens can do with other devices. */
interface OtherDevicesActions {
    /** A code or link led to a device. Known and signed in, its files open; else the person signs in first. */
    fun found(nodeId: String, kind: OtherDevice.Kind, invited: Invitation.Read? = null)
    fun signIn(username: String, password: String, name: String)
    fun leaveSignIn()
    /** Null is this phone. */
    fun choose(nodeId: String?)
    fun signInAgain()
    fun rename(nodeId: String, name: String)
    /** Names this phone itself, for everyone who may open it. */
    fun nameThis(name: String)
    fun remove(nodeId: String)
    /** Asks every device whether it is online. */
    fun look()
    fun navigate(path: CanonicalStoragePath)
    fun refresh()
    fun createFolder(name: String)
    fun renameFile(document: NativeDocument, name: String)
    fun move(document: NativeDocument, destination: CanonicalStoragePath)
    fun delete(document: NativeDocument)
    /** The folders inside [path] on the open device, for choosing where to move something. */
    suspend fun folders(path: CanonicalStoragePath): Result<List<NativeFileEntry>>
    fun save(document: NativeDocument)
    /** The answer about [OtherDevicesState.savedBefore]. */
    fun saveAgain(yes: Boolean)
    fun openElsewhere(document: NativeDocument)
    fun addFiles()
    /** One from the list of this Wi-Fi: its files open, or the person signs in first. */
    fun meet(nodeId: String)
    fun setFindable(on: Boolean)
    /** Somebody looks at the list of this Wi-Fi, or stopped. */
    fun lookAround(on: Boolean)

    companion object {
        /** For screens shown without other devices. */
        val NONE = object : OtherDevicesActions {
            override fun found(nodeId: String, kind: OtherDevice.Kind, invited: Invitation.Read?) = Unit
            override fun signIn(username: String, password: String, name: String) = Unit
            override fun leaveSignIn() = Unit
            override fun choose(nodeId: String?) = Unit
            override fun signInAgain() = Unit
            override fun rename(nodeId: String, name: String) = Unit
            override fun nameThis(name: String) = Unit
            override fun remove(nodeId: String) = Unit
            override fun look() = Unit
            override fun navigate(path: CanonicalStoragePath) = Unit
            override fun refresh() = Unit
            override fun createFolder(name: String) = Unit
            override fun renameFile(document: NativeDocument, name: String) = Unit
            override fun move(document: NativeDocument, destination: CanonicalStoragePath) = Unit
            override fun delete(document: NativeDocument) = Unit
            override suspend fun folders(path: CanonicalStoragePath): Result<List<NativeFileEntry>> = Result.success(emptyList())
            override fun save(document: NativeDocument) = Unit
            override fun saveAgain(yes: Boolean) = Unit
            override fun openElsewhere(document: NativeDocument) = Unit
            override fun addFiles() = Unit
            override fun meet(nodeId: String) = Unit
            override fun setFindable(on: Boolean) = Unit
            override fun lookAround(on: Boolean) = Unit
        }
    }
}

/** Other devices in this app: which are known, which one is open, and one [NativeFilesController] for each that was opened. */
@OptIn(ExperimentalCoroutinesApi::class)
class OtherDevicesModel(
    private val scope: CoroutineScope,
    private val store: OtherDeviceStore,
    private val cacheDir: File,
    private val transfers: DeviceTransfers,
    /** This app's online address, for devices found from now on. */
    private val relay: () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val notices: AtomicLong = fileNoticeNumbers,
    private val saved: SavedFiles? = null,
    private val stillThere: (place: String, size: Long) -> Boolean = { _, _ -> false },
    /** Where this phone's own name is kept. */
    private val own: KeyValueStore? = null,
    /** This phone on its Wi-Fi, and where the owner's switch for it is kept. */
    private val wifi: SameWifi? = null,
    private val settings: KeyValueStore? = null,
    private val open: (relay: String, nodeId: String, token: String?) -> OtherCloud = { address, id, token -> OtherCloud(address, id, token, near = { wifi?.neighbours?.get(id) }) }
) {
    private data class Core(val devices: List<OtherDevice>, /** Null: it was asked, and nobody could say. */ val online: Map<String, Boolean?> = emptyMap(), val current: String? = null,
                            val signIn: DeviceSignIn? = null, val doing: String? = null, val notice: FilesNotice? = null, val savedBefore: NativeDocument? = null, val own: String? = null,
                            val near: Map<String, OtherDevice.Kind> = emptyMap(), val findable: Boolean = false, val door: SameWifi.Door = SameWifi.Door.SHUT)

    /** One sign-in to one device: a new sign-in or name makes a new one. */
    private class Connection(val device: OtherDevice, val cloud: OtherCloud, val files: OtherDeviceFiles)

    private fun connect(relay: String, nodeId: String, token: String?): OtherCloud = try { open(relay, nodeId, token) }
        catch (error: IllegalArgumentException) { throw OtherCloudProblem(OtherCloudProblem.Kind.SERVICE_DOWN, "ADDRESS_NOT_USABLE", error) }

    private val core = MutableStateFlow(Core(store.all(), own = own?.let(DeviceName::of), findable = settings?.getBoolean(SameWifi.SETTING, false) == true))
    private val controllers = HashMap<String, NativeFilesController>()
    private val connections = HashMap<String, Connection>()

    private fun row(device: OtherDevice, core: Core) = DeviceRow(device.nodeId, device.name, device.kind, device.storage, core.online[device.nodeId], device.permissions, device.username,
        unsure = device.nodeId in core.online && core.online[device.nodeId] == null, near = device.nodeId in core.near)
    private fun around(core: Core) = core.near.map { (id, kind) -> core.devices.firstOrNull { it.nodeId == id }.let { NearDevice(id, kind, it?.name, it?.sealed != null) } }.sortedWith(compareBy({ it.known == null }, { it.name.lowercase() }))

    val state: StateFlow<OtherDevicesState> = core.flatMapLatest { now ->
        val files = now.current?.let { controller(it).state } ?: flowOf(null)
        files.combine(flowOf(now)) { shown, core ->
            val device = core.devices.firstOrNull { it.nodeId == core.current }
            OtherDevicesState(core.devices.map { row(it, core) }, device?.let { row(it, core) }, shown.takeIf { device != null }, device?.let { connection(it)?.files },
                core.signIn, core.doing, core.notice, core.savedBefore, core.own, around(core), core.findable, core.door)
        }
    }.flowOn(io).stateIn(scope, SharingStarted.Eagerly, OtherDevicesState(core.value.devices.map { row(it, core.value) }, own = core.value.own, findable = core.value.findable))

    private fun changed() = core.update { it.copy(devices = store.all()) }

    /** Null when there is no sign-in to use. */
    @Synchronized private fun connection(device: OtherDevice): Connection? {
        connections[device.nodeId]?.let { if (it.device == device) return it }
        val token = store.token(device)
        if (token == null) { connections.remove(device.nodeId); return null }
        val cloud = connect(device.relay, device.nodeId, token)
        return Connection(device, cloud, OtherDeviceFiles(device.nodeId, device.name, device.pictures, cloud, cacheDir)).also { connections[device.nodeId] = it }
    }
    private fun connection(nodeId: String?): Connection? = nodeId?.let(store::get)?.let(::connection)

    /** Writes to the list of devices. False when this phone couldn't, which a full one can't. */
    private fun keep(write: () -> Unit): Boolean = try { write(); true } catch (error: java.io.IOException) { DebugEventLogger.failure("OTHER_DEVICES_WRITE", error); false }

    /** What [problem], met with the sign-in in [device], says about it besides what went wrong. */
    private fun learn(device: OtherDevice, problem: OtherCloudProblem) {
        val nodeId = device.nodeId
        when (problem.kind) {
            OtherCloudProblem.Kind.SIGN_IN_AGAIN -> {
                // Something that waited for its turn may still hold an old sign-in. A newer one stays.
                if (device.sealed == null || store.get(nodeId)?.sealed != device.sealed) return
                keep { store.change(nodeId) { if (it.sealed == device.sealed) it.copy(sealed = null) else it } }
                changed()
                // The open folder gives way to the way back in.
                scope.launch { synchronized(this@OtherDevicesModel) { controllers[nodeId] }?.let { if (it.state.value.folder != null) it.refreshQuietly() } }
            }
            OtherCloudProblem.Kind.OFF -> core.update { it.copy(online = it.online + (nodeId to false)) }
            else -> Unit
        }
    }

    private fun repository(nodeId: String): FilesRepository {
        val device = store.get(nodeId) ?: throw NativeFileProblem("This device was removed.", NativeFilesErrorKind.DEVICE_REFUSED)
        val open = connection(device) ?: OtherCloudProblem(OtherCloudProblem.Kind.SIGN_IN_AGAIN, "NO_SIGN_IN").about(device.name).let { throw NativeFileProblem(it.why, it.kind) }
        return OtherDeviceRepository(device, open.cloud) { learn(open.device, it) }
    }

    @Synchronized private fun controller(nodeId: String) = controllers.getOrPut(nodeId) {
        NativeFilesController(scope, { repository(nodeId) }, io, notices).also { files ->
            // How a change ended is said also when another device is open by then.
            scope.launch { files.state.collect { now -> now.notice?.let { said -> core.update { if (said.id > (it.notice?.id ?: 0)) it.copy(notice = said) else it } } } }
        }
    }
    private val shown get() = core.value.current?.let(::controller)

    private fun tell(done: Boolean, title: String, detail: String?, code: String? = null) = core.update { it.copy(notice = FilesNotice(notices.incrementAndGet(), done, title, detail, code)) }
    /** Says that [action] failed. */
    private fun failed(device: OtherDevice, action: String, title: String, error: Exception) {
        if (error is OtherCloudProblem) learn(device, error)
        val said = when (error) {
            is OtherCloudProblem -> error.about(device.name)
            is TooLargeToShow -> DeviceProblem("", "It's too large to open from here. Save it to this phone first.", NativeFilesErrorKind.DEVICE_REFUSED, "TOO_LARGE_TO_SHOW")
            else -> DeviceProblem("", "This phone couldn't read the file. Try again.", NativeFilesErrorKind.OPERATION_FAILED, error.javaClass.simpleName)
        }
        tell(false, title, said.why, "OTHER_DEVICE_$action ${said.code}")
    }

    // ── Devices ──────────────────────────────────────────

    private var signingIn: Job? = null

    fun found(nodeId: String, kind: OtherDevice.Kind, invited: Invitation.Read? = null) {
        val id = nodeId.uppercase()
        val known = store.get(id)
        if (known?.sealed != null) choose(id) else ask(id, known, kind, invited)
    }
    fun signInAgain() { core.value.current?.let(store::get)?.let { ask(it.nodeId, it, it.kind) } }

    private fun ask(nodeId: String, known: OtherDevice?, kind: OtherDevice.Kind, invited: Invitation.Read? = null, fromWifi: Boolean = false) {
        val now = if (kind == OtherDevice.Kind.UNKNOWN) known?.kind ?: kind else kind
        val page = DeviceSignIn(nodeId, now, known?.name ?: if (fromWifi) store.free(SameWifi.plainName(now, nodeId)) else freeName(now, invited?.from), invited?.name ?: known?.username.orEmpty(), known != null, invited?.from,
            code = if (fromWifi && known == null) WifiIdentity.code(nodeId) else null)
        signingIn?.cancel()
        core.update { it.copy(signIn = page) }
        signingIn = scope.launch {
            val online = isOnline(known?.relay ?: relay(), nodeId, FIND_MS)
            page(nodeId) { it.copy(online = online.getOrNull(), problem = online.exceptionOrNull()?.let { error -> (error as OtherCloudProblem).about(it.name) }) }
        }
    }
    private fun page(nodeId: String, how: (DeviceSignIn) -> DeviceSignIn) = core.update { now -> now.copy(signIn = now.signIn?.let { if (it.nodeId == nodeId) how(it) else it }) }

    private fun freeName(kind: OtherDevice.Kind, of: String?): String {
        val plain = if (of != null) "${of.take(28)}'s device" else when (kind) { OtherDevice.Kind.COMPUTER -> "Laptop"; OtherDevice.Kind.PHONE -> "Other phone"; OtherDevice.Kind.UNKNOWN -> "Other device" }
        return store.free(plain)
    }

    /** Not for long: the service may be asleep or gone, and looking for ever says nothing. */
    private suspend fun isOnline(address: String, nodeId: String, withinMs: Long = LOOK_MS): Result<Boolean> = try { Result.success(withContext(io) { connect(address, nodeId, null).online(withinMs) }) }
        catch (problem: OtherCloudProblem) { DebugEventLogger.log("OTHER_DEVICE_ONLINE ${problem.kind} ${problem.code}"); Result.failure(problem) }

    fun signIn(username: String, password: String, name: String) {
        val page = core.value.signIn ?: return
        if (page.working) return
        val address = store.get(page.nodeId)?.relay ?: relay()
        val called = name.trim().take(40).ifEmpty { page.name }
        signingIn?.cancel()
        page(page.nodeId) { it.copy(working = true, problem = null, name = called, username = username.trim()) }
        signingIn = scope.launch {
            try {
                val given = withContext(io) { connect(address, page.nodeId, null).signIn(username.trim(), password) }
                withContext(io) { store.signedIn(page.nodeId, called, page.kind, address, given, chosen = called != page.name) }
                core.update { it.copy(devices = store.all(), signIn = null, online = it.online + (page.nodeId to true)) }
                listen()
                DebugEventLogger.log("OTHER_DEVICE_SIGNED_IN kind=${page.kind}")
                choose(page.nodeId, again = true)
            } catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) {
                DebugEventLogger.failure("OTHER_DEVICE_SIGN_IN", error)
                val problem = (error as? OtherCloudProblem)?.about(called)
                    ?: DeviceProblem("This phone couldn't keep the sign-in", "Restart the phone, then try again.", NativeFilesErrorKind.DEVICE_REFUSED, "SIGN_IN_KEEP ${error.javaClass.simpleName}")
                page(page.nodeId) { it.copy(working = false, problem = problem, online = if (problem.kind == NativeFilesErrorKind.DEVICE_OFFLINE) false else it.online) }
            }
        }
    }
    fun leaveSignIn() { signingIn?.cancel(); core.update { it.copy(signIn = null) } }

    fun choose(nodeId: String?) = choose(nodeId, again = false)
    private fun choose(nodeId: String?, again: Boolean) {
        if (nodeId != null && store.get(nodeId) == null) return
        core.update { it.copy(current = nodeId) }
        if (nodeId == null) return
        val files = controller(nodeId)
        // Seen before: what was there shows at once, and is read again behind it.
        if (again || files.state.value.folder == null) files.refresh() else files.refreshQuietly()
        describe(nodeId)
    }

    private val heardAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Learns what drive the device has and what it is called. Its files don't wait for it. */
    private fun describe(nodeId: String) {
        val asked = connection(nodeId) ?: return
        scope.launch {
            try {
                val drive = withContext(io) { asked.cloud.drive() } ?: return@launch
                withContext(io) { keep { store.heard(nodeId, drive) } }
                heardAt[nodeId] = System.nanoTime()
                core.update { it.copy(devices = store.all(), online = it.online + (nodeId to true)) }
            } catch (problem: OtherCloudProblem) { DebugEventLogger.log("OTHER_DEVICE_DRIVE ${problem.kind} ${problem.code}"); learn(asked.device, problem) }
        }
    }

    private fun notKept(title: String) = tell(false, title, "This phone may be full. Make some room, then try again.", "OTHER_DEVICES_WRITE")

    fun rename(nodeId: String, name: String) {
        val new = name.trim().take(40).ifEmpty { return }
        scope.launch { if (withContext(io) { keep { store.name(nodeId, new) } }) changed() else notKept("Couldn't rename it") }
    }

    fun nameThis(name: String) {
        val new = DeviceName.clean(name) ?: return
        val kept = own ?: return
        scope.launch {
            if (withContext(io) { DeviceName.set(kept, new) }) core.update { it.copy(own = new) }
            else { DebugEventLogger.log("DEVICE_NAME not kept"); notKept("Couldn't name this phone") }
        }
    }

    fun remove(nodeId: String) {
        scope.launch(io) {
            val cloud = connection(nodeId)?.cloud
            if (!keep { store.remove(nodeId) }) return@launch notKept("Couldn't remove it")
            // First no screen shows it, then what belongs to it goes.
            core.update { it.copy(devices = store.all(), current = it.current.takeIf { open -> open != nodeId }, online = it.online - nodeId) }
            synchronized(this@OtherDevicesModel) { controllers.remove(nodeId); connections.remove(nodeId) }
            OtherDeviceFiles.forget(cacheDir, nodeId)
            // This phone has forgotten the sign-in; the other device is told when it can be reached.
            try { cloud?.signOut() } catch (problem: OtherCloudProblem) { DebugEventLogger.log("OTHER_DEVICE_SIGN_OUT ${problem.kind} ${problem.code}") }
        }
    }

    fun look() {
        for (device in store.all()) scope.launch {
            isOnline(device.relay, device.nodeId).onFailure { core.update { it.copy(online = it.online + (device.nodeId to null)) } }.onSuccess { online ->
                core.update { it.copy(online = it.online + (device.nodeId to online)) }
                // Its owner may have renamed it, or put another drive in it.
                if (online && device.sealed != null && heardAt[device.nodeId].let { it == null || System.nanoTime() - it > HEARD_NS }) withContext(io) { describe(device.nodeId) }
            }
        }
    }

    /** While the app is in front: a device that couldn't be reached opens by itself once it is back. */
    suspend fun watch(everyMs: Long = 10_000) {
        var turn = 0
        while (true) {
            delay(everyMs)
            turn++
            val device = core.value.current?.let(store::get) ?: continue
            val files = controller(device.nodeId)
            val kind = files.state.value.errorKind
            val away = files.state.value.folder == null && kind?.cutOff == true && kind != NativeFilesErrorKind.DEVICE_SIGN_IN
            if (!away && turn % 3 != 0) continue
            val online = isOnline(device.relay, device.nodeId).getOrNull()
            core.update { it.copy(online = it.online + (device.nodeId to online)) }
            if (away && online == true && (kind != NativeFilesErrorKind.DEVICE_DRIVE || turn % 3 == 0)) { files.refreshQuietly(); describe(device.nodeId) }
        }
    }

    // ── On this Wi-Fi ────────────────────────────────────

    @Volatile private var inFront = false
    @Volatile private var looking = false
    /** Only with a reason, and never for an app nobody looks at: it takes battery, and says on the Wi-Fi that Enablit is here. */
    private fun listen() { wifi?.look(inFront && (looking || core.value.findable || store.all().isNotEmpty())) }

    /** While the app is in front: who comes to this Wi-Fi and who leaves it. */
    suspend fun watchWifi() {
        val wifi = wifi ?: return
        try { coroutineScope {
            inFront = true; listen()
            launch { wifi.door.collect { door -> core.update { it.copy(door = door) } } }
            launch {
                var before: Set<String>? = null
                wifi.neighbours.all.collect { now ->
                    core.update { it.copy(near = now.mapValues { one -> one.value.kind }) }
                    // One that couldn't be reached opens by itself; one that went is asked for online.
                    core.value.current?.takeIf { it in now && before?.contains(it) != true }?.let { id ->
                        val files = controller(id); val kind = files.state.value.errorKind
                        if (files.state.value.folder == null && kind?.cutOff == true && kind != NativeFilesErrorKind.DEVICE_SIGN_IN) files.refreshQuietly()
                    }
                    if (before != null && before != now.keys) look()
                    before = now.keys
                }
            }
            while (true) { delay(if (looking) 3_000 else 10_000); withContext(io) { wifi.refresh() } }
        } } finally { inFront = false; listen() }
    }

    fun lookAround(on: Boolean) {
        if (on == looking) return
        looking = on
        // From the start: the phone may have changed to another Wi-Fi since.
        if (on) wifi?.look(false)
        listen()
    }

    fun meet(nodeId: String) {
        val known = store.get(nodeId)
        if (known?.sealed != null) choose(nodeId) else ask(nodeId, known, core.value.near[nodeId] ?: OtherDevice.Kind.UNKNOWN, fromWifi = true)
    }

    fun setFindable(on: Boolean) {
        val wifi = wifi ?: return; val settings = settings ?: return
        scope.launch {
            if (!withContext(io) { settings.edit().putBoolean(SameWifi.SETTING, on).commit() }) { DebugEventLogger.log("WIFI_SWITCH not kept"); return@launch notKept("Couldn't change that") }
            core.update { it.copy(findable = on) }
            wifi.allow(on)
            if (on && wifi.door.value == SameWifi.Door.FAILED) wifi.again()
            listen()
        }
    }

    /** Coming back to the app. */
    fun resumed() { shown?.refreshQuietly() }

    // ── Files of the open device ─────────────────────────

    fun navigate(path: CanonicalStoragePath) { shown?.refresh(path) }
    fun refresh() { shown?.refresh(); core.value.current?.let(::describe) }
    fun createFolder(name: String) { shown?.create(name) }
    fun renameFile(document: NativeDocument, name: String) { shown?.rename(document, name) }
    fun move(document: NativeDocument, destination: CanonicalStoragePath) { shown?.move(document, destination) }
    fun delete(document: NativeDocument) { shown?.delete(document) }
    suspend fun folders(path: CanonicalStoragePath): Result<List<NativeFileEntry>> {
        val nodeId = core.value.current ?: return Result.success(emptyList())
        return try { Result.success(withContext(io) { repository(nodeId).list(path).entries.filter { it.document.directory } }) }
        catch (problem: NativeFileProblem) { DebugEventLogger.failure("OTHER_DEVICE_FOLDERS", problem); Result.failure(problem) }
    }

    /** The device to act on, asked for when the person starts something: they may open another one before it goes on. */
    fun target(): Target? = core.value.current?.let(store::get)?.let { Target(it.nodeId, controller(it.nodeId).state.value.path) }
    data class Target(val nodeId: String, val folder: CanonicalStoragePath)

    private fun signedOut(target: Target, title: String): Connection? = connection(target.nodeId).also {
        if (it == null) store.get(target.nodeId)?.let { device -> failed(device, "SIGN_IN", title, OtherCloudProblem(OtherCloudProblem.Kind.SIGN_IN_AGAIN, "NO_SIGN_IN")) }
    }

    fun save(target: Target, document: NativeDocument, into: () -> SavedFile, destination: String?) {
        val title = "Couldn't save “${document.name}”"
        val from = signedOut(target, title) ?: return
        fun fetch() { transfers.save(from.cloud, document, into, destination, from.device.name, { place ->
            if (place != null) saved?.remember(target.nodeId, document.id, document.size, document.modified, place)
        }) { failed(from.device, "SAVE", title, it) } }
        scope.launch(io) {
            val place = saved?.placeOf(target.nodeId, document.id, document.size, document.modified)
            if (place == null || !stillThere(place, document.size ?: -1)) return@launch fetch()
            again = ::fetch
            core.update { it.copy(savedBefore = document) }
        }
    }

    @Volatile private var again: (() -> Unit)? = null
    fun saveAgain(yes: Boolean) {
        val fetch = again.also { again = null }
        core.update { it.copy(savedBefore = null) }
        if (yes) fetch?.invoke()
    }

    fun send(target: Target, file: FileToSend, size: Long) {
        val title = "Couldn't add “${file.name}”"
        val to = signedOut(target, title) ?: return
        transfers.send(to.cloud, file, size, target.folder, to.device.name,
            arrived = { scope.launch { synchronized(this@OtherDevicesModel) { controllers[target.nodeId] }?.let { if (it.state.value.path == target.folder) it.refreshQuietly(keepNotice = true) } } }) { failed(to.device, "SEND", title, it) }
    }
    /** A picked file that can't even be looked at. */
    fun notSent(target: Target, error: Exception) { store.get(target.nodeId)?.let { DebugEventLogger.failure("OTHER_DEVICE_SEND", error); failed(it, "SEND", "Couldn't add a file", error) } }

    /** Android closed the app while the person was choosing. */
    fun lost() = tell(false, "Try that again", "Android closed Enablit while you were choosing.", "OTHER_DEVICE_CHOICE_LOST")
    fun cantPick(error: Exception) { DebugEventLogger.failure("OTHER_DEVICE_PICK", error); tell(false, "Can't choose files", "This phone has no app for choosing files.", "OTHER_DEVICE_PICK ${error.javaClass.simpleName}") }

    private var opening: Job? = null
    /** Fetches the file and gives [launch] what another app needs to open it. */
    fun openElsewhere(document: NativeDocument, fetch: suspend (OtherDeviceFiles) -> Pair<android.net.Uri, String>, launch: (android.net.Uri, String) -> Unit) {
        val from = target()?.let { signedOut(it, "Can't open this file") } ?: return
        opening?.cancel()
        core.update { it.copy(doing = "Opening “${document.name}”…") }
        opening = scope.launch {
            try { fetch(from.files).let { (uri, type) -> launch(uri, type) } }
            catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) { DebugEventLogger.failure("OTHER_DEVICE_OPEN", error); failed(from.device, "OPEN", "Can't open this file", error) }
            finally { if (opening === coroutineContext[Job]) core.update { it.copy(doing = null) } }
        }
    }
    fun cantOpen(error: Exception) { DebugEventLogger.failure("OPEN_ELSEWHERE", error); tell(false, "Can't open this file", "No app on this phone opens this type of file.", "OPEN_ELSEWHERE ${error.javaClass.simpleName}") }

    private companion object { const val HEARD_NS = 5 * 60 * 1_000_000_000L; const val LOOK_MS = 8_000L; const val FIND_MS = 15_000L }
}
