package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.files.LocalShareFile
import com.pratham.cloudstorage.ui_v2.components.rememberLightDark
import com.pratham.cloudstorage.ui_v2.components.LocalLightDark
import com.pratham.cloudstorage.FileLinksState
import com.pratham.cloudstorage.FileLinksActions
import androidx.compose.runtime.LaunchedEffect
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.fillMaxWidth
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.tour.TourStatus
import com.pratham.cloudstorage.ui_v2.tour.rememberMissionTour
import androidx.compose.runtime.saveable.rememberSaveable
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavBar
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.components.weather.rememberDeviceOnline
import com.pratham.cloudstorage.ui_v2.components.screenFadeThrough
import com.pratham.cloudstorage.ui_v2.components.weather.weatherState
import com.pratham.cloudstorage.ui_v2.theme.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip

/**
 * App destinations. Names are kept (the tour, QR pairing and Sharing switch to them directly); labels follow the
 * approved mockup. Remote has no tab of its own: it opens from More → Your other devices.
 */
enum class AppTabV2(val label: String, val icon: ImageVector, val inNavBar: Boolean = true) {
    Transfers("Activity", Lucide.ArrowDownUp),
    Files("Files", Lucide.FolderOpen),
    Host("Home", Lucide.House),
    Shared("Sharing", Lucide.Link),
    Remote("Your other devices", Lucide.Laptop, inNavBar = false),
    Settings("More", Lucide.Ellipsis);

    /** The nav item lit while this destination is open. */
    val navOwner: AppTabV2 get() = if (inNavBar) this else Settings
}

/**
 * Main app shell: Graphite bottom navigation, setup, the tour and the folder-missing screen.
 */
@Composable
fun MainAppContainerV2(
    profileManager: ProfileManager,
    uiState: AndroidUiStateV2,
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    tunnelStatus: String,
    selectedUri: Uri?,
    shareCode: String,
    relayBaseUrl: String,
    cpu: String,
    memory: String,
    speed: String,
    recentEvents: List<AuditEvent>,
    guestAccessEnabled: Boolean,
    memoryMode: String,
    filesState: NativeFilesState,
    transferSnapshot: TransferSnapshot,
    hasOwnerAccount: Boolean,
    hasSeenTutorial: Boolean = false,
    onFinishTutorial: () -> Unit = {},
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: suspend (String, VaultRole) -> Invited,
    onScanQr: () -> Unit,
    /**
     * The cloud a QR scan or a join link led to, waiting to be used: its files open, after signing in there the first
     * time. [onJoinHandled] clears it.
     */
    pendingJoinNodeId: String? = null,
    onJoinHandled: () -> Unit = {},
    /** The waiting code is a web address, which is what a computer shows. */
    pendingJoinIsComputer: Boolean = false,
    onOpenInBrowser: (String) -> Unit = {},
    onUploadFile: () -> Unit,
    onNavigateFiles: (CanonicalStoragePath) -> Unit,
    onRefreshFiles: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (NativeDocument, String) -> Unit,
    onDeleteFile: (NativeDocument) -> Unit,
    onOpenFile: (com.pratham.cloudstorage.NativeFileEntry) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearTransferHistory: () -> Unit,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onUpdateRelayBaseUrl: (String) -> Unit,
    /** Starts over: a new name and password, and nobody else signed in. */
    onResetPassword: () -> Unit,
    password: PasswordActions = PasswordActions(),
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetOwnerPassword: (String, String) -> Unit,
    onRetryOperation: () -> Unit = {},
    onDismissOperation: () -> Unit = {},
    updateOffer: UpdateOfferV2? = null,
    /** Other phones and computers with Enablit; with one of them open, Files shows its files. */
    devices: OtherDevicesState = OtherDevicesState(),
    deviceActions: OtherDevicesActions = OtherDevicesActions.NONE,
    /** What is on this phone's drive besides the open folder, and what can be done with it. */
    library: PhoneLibraryState = PhoneLibraryState(),
    phoneActions: PhoneFilesActions = PhoneFilesActions.NONE,
    links: FileLinksState = FileLinksState(),
    linkActions: FileLinksActions = FileLinksActions.NONE,
    /** What happened on this phone's drive, newest first. [recentEvents] only has what happened since the app started. */
    history: List<AuditEvent> = emptyList(),
    /** Who the cloud is for. Setup asks it; an app that was set up before the question asks it once, over everything. */
    age: AgeAnswers = AgeAnswers.ANSWERED,
    /** Android 8 to 12 ask nobody about notifications, so the app does once, before there is a push token. Null: nothing to ask. */
    onPushAnswer: ((Boolean) -> Unit)? = null,
) {
    // G3e: the mission tour replaces the old walkthrough. Missions tick on real events (cloud on, a browser
    // sign-in, an upload, a share link); people who finished the old tour get a one-time offer instead.
    val tour = rememberMissionTour(finishedOldTour = hasSeenTutorial, cloudRunning = isNodeRunning, events = recentEvents)
    LaunchedEffect(tour.state.status) {
        if (tour.state.status == TourStatus.Finished || tour.state.status == TourStatus.Closed) onFinishTutorial()
    }
    // Decided on the first frame from state the activity reads synchronously (folder and owner account).
    var setupActive by rememberSaveable { mutableStateOf(selectedUri == null || !hasOwnerAccount) }
    // Saved, so turning the phone keeps the screen that is open.
    var currentTab by rememberSaveable { mutableStateOf(AppTabV2.Host) }
    val deviceOnline = rememberDeviceOnline()
    val reduceMotion = com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion()
    // A page behind More can also be asked for from Home or Sharing; back returns to whoever asked.
    var morePage by rememberSaveable { mutableStateOf<MorePage?>(null) }
    var moreFrom by rememberSaveable { mutableStateOf(AppTabV2.Settings) }
    // Only between two pages: the one that led to the page that is open.
    var pageBefore by rememberSaveable { mutableStateOf<MorePage?>(null) }
    val openPage: (MorePage) -> Unit = { moreFrom = currentTab; pageBefore = null; morePage = it; currentTab = AppTabV2.Settings }
    val closePage = { val before = pageBefore; pageBefore = null; morePage = before; if (before == null) currentTab = moreFrom }
    var filesTab by rememberSaveable { mutableStateOf(FilesTab.All) }
    var choosingDevice by rememberSaveable { mutableStateOf(false) }
    var connecting by rememberSaveable { mutableStateOf(false) }
    var pickingFile by remember { mutableStateOf(false) }
    var sharingFile by remember { mutableStateOf<com.pratham.cloudstorage.NativeFileEntry?>(null) }
    val phone = com.pratham.cloudstorage.ui_v2.devices.ThisPhone(library.drive?.name ?: storageFolderLabel(selectedUri?.lastPathSegment), isNodeRunning, devices.own)
    val phonePlace = remember(selectedUri) { selectedUri?.let(::PhoneFolder) }
    val place = if (devices.current != null) devices.place else phonePlace
    val placeKey = devices.current?.nodeId ?: selectedUri?.toString()
    val shownFiles = devices.files ?: filesState
    // Another device was opened, here or by a code: Files shows it.
    var openedDevice by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(devices.current?.nodeId) {
        val now = devices.current?.nodeId
        if (now != openedDevice) { openedDevice = now; if (now != null) currentTab = AppTabV2.Files }
    }
    val joinContext = androidx.compose.ui.platform.LocalContext.current
    val parseDevice: (String) -> JoinLinkContract.Target? = { JoinLinkContract.parseWebLink(it, remoteRelayAddress(relayBaseUrl)) ?: JoinLinkContract.parseQr(it, "") }
    val foundDevice: (JoinLinkContract.Target, com.pratham.cloudstorage.Invitation.Read?) -> Unit = { target, invited ->
        // A phone's link to its cloud looks the same as a computer's.
        if (!target.nodeId.equals(shareCode, ignoreCase = true)) {
            deviceActions.found(target.nodeId, if (target.source == JoinLinkContract.Source.WEB_LINK) OtherDevice.Kind.UNKNOWN else OtherDevice.Kind.PHONE, invited)
            // Else it opens once the person has signed in.
            if (devices.devices.any { it.nodeId == target.nodeId }) currentTab = AppTabV2.Files
        } else android.widget.Toast.makeText(joinContext, "That's this phone's own link. Use the one from the other device.", android.widget.Toast.LENGTH_LONG).show()
    }
    // Home says which of them are on.
    LaunchedEffect(currentTab, devices.devices.size) { if (currentTab == AppTabV2.Host) deviceActions.look() }

    // Use a scanned or linked phone code once setup is done: this phone's own code gets a plain note instead.
    val askingAge = !setupActive && age.overTheApp
    LaunchedEffect(pendingJoinNodeId, setupActive, askingAge) {
        val code = pendingJoinNodeId ?: return@LaunchedEffect
        if (setupActive || askingAge) return@LaunchedEffect
        if (code.equals(shareCode, ignoreCase = true)) {
            android.widget.Toast.makeText(joinContext, "That's this phone's own code. Scan the code shown on the other phone.", android.widget.Toast.LENGTH_LONG).show()
        } else {
            deviceActions.found(code, if (pendingJoinIsComputer) OtherDevice.Kind.COMPUTER else OtherDevice.Kind.PHONE)
            // Also when it is the one that was open already.
            if (devices.devices.any { it.nodeId.equals(code, ignoreCase = true) }) currentTab = AppTabV2.Files
        }
        onJoinHandled()
    }

    // The files open in the viewer. Only the one in view is saved: after a turn of the phone the rest comes from the folder.
    var viewing by remember { mutableStateOf<Pair<List<com.pratham.cloudstorage.NativeFileEntry>, Int>?>(null) }
    var viewingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingIn by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingFrom by rememberSaveable { mutableStateOf(FilesSource.Folder) }
    val view: (List<com.pratham.cloudstorage.NativeFileEntry>, Int, FilesSource) -> Unit = { files, index, from ->
        viewing = files to index; viewingPath = files.getOrNull(index)?.path?.relative; viewingIn = placeKey; viewingFrom = from
    }

    // Named in reports, so it is known where a problem was met.
    val inSetup = setupActive || selectedUri == null || !hasOwnerAccount
    // While the cloud is off, the app opens with one thing to do; the tabs come with the cloud, or for whoever looks around first.
    // Saved, so turning the phone or opening a join link in the running app does not play the start-up screen again.
    var bootDone by rememberSaveable { mutableStateOf(false) }
    val (opening, lookAround) = rememberOpening(
        running = isNodeRunning,
        off = !isNodeRunning && uiState.hostLifecycle !in setOf(HostLifecycleUiState.STARTING, HostLifecycleUiState.INITIALIZING),
        aside = currentTab != AppTabV2.Host || devices.signIn != null || pendingJoinNodeId != null || viewingPath != null,
        setup = inSetup,
        covered = !bootDone,
    )
    val screenName = when {
        inSetup || askingAge -> "Setup" // The same name, whoever the cloud is for.
        opening.up -> "Opening screen"
        viewingPath != null -> "File viewer"
        devices.signIn != null -> "Sign in to a device"
        currentTab == AppTabV2.Files && devices.current != null -> "Files on another device"
        currentTab == AppTabV2.Files && filesTab != FilesTab.All -> filesTab.label
        currentTab == AppTabV2.Settings && morePage != null -> morePage?.label.orEmpty()
        else -> currentTab.label
    }
    LaunchedEffect(screenName) { com.pratham.cloudstorage.ProblemReporter.onScreen(screenName) }

    androidx.compose.runtime.CompositionLocalProvider(LocalOpening provides opening, LocalLightDark provides rememberLightDark(onSetThemeMode),
        LocalShareFile provides { sharingFile = it }) { Box(modifier = Modifier.fillMaxSize()) {
        // Under the opening screen there is nothing to find, for a screen reader either. It is built in time to arrive.
        if (!opening.up || opening.awake || opening.way != Opening.Way.NONE) Scaffold(
            modifier = if (opening.up || askingAge) Modifier.clearAndSetSemantics { } else Modifier,
            containerColor = GraphiteTheme.colors.bg,
            bottomBar = {
                GNavBar(
                    items = AppTabV2.entries.filter { it.inNavBar }.map { tab ->
                        GNavItem(tab, tab.label, tab.icon, badgeCount = if (tab == AppTabV2.Transfers) transferSnapshot.active.size else 0)
                    },
                    selected = currentTab.navOwner,
                    onSelect = { tab ->
                        // More itself, not the page that was open in it; and Files starts with the folders.
                        morePage = null; pageBefore = null
                        if (tab == AppTabV2.Files && currentTab == AppTabV2.Files) filesTab = FilesTab.All
                        currentTab = tab
                    },
                    modifier = Modifier.barArrives(opening),
                    each = { n -> Modifier.tabArrives(opening, n) }
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                .padding(paddingValues)
                .arrives(opening, GraphiteTheme.colors.bg)
            ) {
                // Screens fade through to each other (ScreenMotion); the key names the screen showing, so a change
                // inside one screen (new data, a refresh) does not animate.
                val shownScreen = ShownScreen(
                    tab = currentTab,
                    page = morePage.takeIf { currentTab == AppTabV2.Settings },
                    loading = currentTab == AppTabV2.Host && uiState.dashboardLoading,
                    storageGone = currentTab == AppTabV2.Files && devices.current == null && uiState.storage.isUnavailable,
                )
                AnimatedContent(
                    targetState = shownScreen,
                    transitionSpec = { screenFadeThrough(reduceMotion) },
                    modifier = Modifier.fillMaxSize(),
                    label = "screen",
                ) { screen ->
                    when {
                        screen.page != null -> when (screen.page) {
                            MorePage.Report -> ReportPage({ pageBefore = MorePage.Report.takeIf { pageBefore != MorePage.Reports }; morePage = MorePage.Reports }, closePage)
                            MorePage.Reports -> YourReportsPage({ pageBefore = MorePage.Reports.takeIf { pageBefore != MorePage.Report }; morePage = MorePage.Report }, closePage)
                            MorePage.SameWifi -> com.pratham.cloudstorage.ui_v2.devices.SameWifiPage(devices, deviceActions, shareCode, isNodeRunning,
                                onMeet = { id -> deviceActions.meet(id); if (devices.near.any { it.nodeId == id && it.signedIn }) { morePage = null; currentTab = AppTabV2.Files } }, onBack = closePage)
                            MorePage.People -> UsersScreenV2(profileManager,
                                consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode), onBack = closePage)
                            MorePage.KeepRunning -> KeepRunningPage(memoryMode, onSetMemoryMode, onOpenBatterySettings, onOpenNotificationSettings, closePage, onBackgroundUse = { pageBefore = MorePage.KeepRunning; morePage = MorePage.BackgroundUse })
                            MorePage.BackgroundUse -> BackgroundUsePage(onDone = closePage, onBack = closePage)
                            MorePage.Password -> PasswordPage(library.owner, password, onResetPassword, closePage)
                            MorePage.Privacy -> PrivacyPage(closePage, age)
                            MorePage.Help -> HelpPage({ tour.start(); morePage = null; currentTab = AppTabV2.Host }, closePage)
                            MorePage.Advanced -> AdvancedPage(relayBaseUrl, onUpdateRelayBaseUrl, cpu, memory, speed, tunnelStatus, closePage)
                        }
                        screen.loading ->
                            DashboardSkeletonV2()

                        screen.storageGone ->
                            StorageDisconnectedScreenV2(
                                onSelectFolder = onSelectFolder,
                                onRetry = onRefreshFiles,
                                lastKnownLocation = storageFolderLabel(selectedUri?.lastPathSegment),
                                top = { com.pratham.cloudstorage.ui_v2.devices.PlaceTitle(library.drive?.name, { choosingDevice = true }, Modifier.fillMaxWidth()) }
                            )

                        screen.tab == AppTabV2.Host -> HomeScreenV2(
                            weather = uiState.weatherState(
                                reachability = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus).reachability,
                                deviceOnline = deviceOnline
                            ),
                            isNodeRunning = isNodeRunning,
                            isNodeStarting = isNodeStarting,
                            tunnelStatus = tunnelStatus,
                            shareCode = shareCode,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                            folderUri = selectedUri,
                            onToggleNode = onToggleNode,
                            onSelectFolder = onSelectFolder,
                            onCopyCode = onCopyCode,
                            onShareInvite = onShareInvite,
                            onOpenFiles = { tab -> if (devices.current != null) deviceActions.choose(null); filesTab = tab; currentTab = AppTabV2.Files },
                            library = library,
                            actions = phoneActions,
                            place = phonePlace,
                            onView = { files, index -> view(files, index, FilesSource.Recent); viewingIn = selectedUri?.toString() },
                            onLookAgain = { onRefreshFiles(); phoneActions.readAgain() },
                            devices = devices.devices,
                            onOpenDevice = { deviceActions.choose(it); currentTab = AppTabV2.Files },
                            onConnect = { connecting = true },
                            onAllDevices = { currentTab = AppTabV2.Remote },
                            onOpenSettings = { openPage(MorePage.Advanced) },
                            onKeepRunning = { openPage(MorePage.KeepRunning) },
                            onKeepCloudOn = { openPage(MorePage.BackgroundUse) },
                            tour = tour.takeIf { !setupActive && selectedUri != null && hasOwnerAccount },
                            onConnectPhone = { currentTab = AppTabV2.Remote },
                            onResetPassword = { openPage(MorePage.Password) },
                            sameWifi = { com.pratham.cloudstorage.ui_v2.devices.SameWifiRow(devices) { openPage(MorePage.SameWifi) } },
                            onWifi = devices.door == com.pratham.cloudstorage.SameWifi.Door.OPEN,
                            updateOffer = updateOffer
                        )

                        screen.tab == AppTabV2.Files -> key(devices.current?.nodeId) {
                            val other = devices.current
                            FilesScreenV2(
                                state = shownFiles,
                                folderUri = selectedUri,
                                onNavigate = if (other != null) deviceActions::navigate else onNavigateFiles,
                                onRefresh = if (other != null) deviceActions::refresh else onRefreshFiles,
                                onCreateFolder = if (other != null) deviceActions::createFolder else onCreateFolder,
                                onRename = if (other != null) deviceActions::renameFile else onRenameFile,
                                onDelete = if (other != null) deviceActions::delete else onDeleteFile,
                                onOpen = if (other != null) ({ deviceActions.openElsewhere(it.document) }) else onOpenFile,
                                onSelectStorageFolder = onSelectFolder,
                                onUploadFile = onUploadFile,
                                onBack = { currentTab = AppTabV2.Host },
                                onView = view,
                                covered = viewingPath != null || devices.signIn != null,
                                place = place,
                                drive = library.drive?.name ?: selectedUri?.let { storageFolderLabel(it.lastPathSegment) },
                                onChooseDevice = { choosingDevice = true },
                                library = library,
                                phoneActions = phoneActions,
                                tab = filesTab,
                                onTab = { filesTab = it },
                                device = other,
                                actions = deviceActions,
                                onThisPhone = { deviceActions.choose(null) }
                            )
                        }

                        screen.tab == AppTabV2.Transfers -> TransfersScreenV2(
                            snapshot = transferSnapshot,
                            onCancelTransfer = onCancelTransfer,
                            onClearHistory = onClearTransferHistory,
                            events = history,
                            owner = library.owner
                        )

                        screen.tab == AppTabV2.Shared -> SharedAccessControlScreenV2(
                            shareCode = shareCode,
                            onCopyCode = onCopyCode,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                            onShareInvite = onShareInvite,
                            onManageUsers = { openPage(MorePage.People) },
                            cloudOn = isNodeRunning || isNodeStarting,
                            reachability = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus).reachability,
                            people = rememberPeople(profileManager),
                            publicFolder = guestAccessEnabled,
                            onPublicFolder = onToggleGuestAccess,
                            links = links,
                            onLinks = linkActions::look,
                            onStopLink = linkActions::stop,
                            onShareFile = { pickingFile = true },
                            onSameWifi = { openPage(MorePage.SameWifi) }
                        )

                        screen.tab == AppTabV2.Remote -> com.pratham.cloudstorage.ui_v2.devices.OtherDevicesScreen(
                            phone = phone, state = devices, actions = deviceActions, shareCode = shareCode,
                            parse = parseDevice,
                            onFound = foundDevice,
                            onChoose = { deviceActions.choose(it); currentTab = AppTabV2.Files },
                            onScan = onScanQr,
                            onBack = { currentTab = AppTabV2.Settings },
                            onSameWifi = { openPage(MorePage.SameWifi) }
                        )

                        screen.tab == AppTabV2.Settings -> SettingsScreenV2(
                            onOpen = openPage,
                            onOpenDevices = { currentTab = AppTabV2.Remote },
                            devices = devices.devices,
                            owner = library.owner,
                            reports = rememberReports()?.let(::reportsLine),
                            phoneName = devices.own,
                            onNamePhone = deviceActions::nameThis
                        )
                    }
                }
            }
        }

        // Setup covers everything: nothing may be found under it.
        val sky = uiState.weatherState(hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus).reachability, deviceOnline)
        if (!inSetup && !askingAge && (opening.up || opening.way == Opening.Way.ARRIVING)) OpeningScreenV2(
            opening = opening,
            covered = !bootDone,
            weather = sky,
            drive = library.drive ?: selectedUri?.let { com.pratham.cloudstorage.DriveInfo(storageFolderLabel(it.lastPathSegment), false, null, 0, 0) },
            busy = isNodeStarting,
            said = uiState.operationError != null,
            onTurnOn = onToggleNode,
            onLookAround = lookAround,
            onLookAgain = { onRefreshFiles(); phoneActions.readAgain() },
            onSelectFolder = onSelectFolder,
            notice = { OpeningNotice(resting = !isNodeRunning && !isNodeStarting, { openPage(MorePage.Advanced) }, { openPage(MorePage.KeepRunning) }, { openPage(MorePage.BackgroundUse) }, updateOffer) },
        )

        viewingPath?.let { path ->
            // Home and the lists over the whole drive are always this phone's, whatever Files shows.
            val here = viewingFrom != FilesSource.Folder
            val key = if (here) selectedUri?.toString() else placeKey
            val listed = when (viewingFrom) {
                FilesSource.Folder -> shownFiles.folder?.entries
                FilesSource.Recent -> library.recent
                FilesSource.Favorites -> library.favorites?.mapNotNull { it.entry }
                FilesSource.Search -> library.results?.entries
            }
            val open = viewing ?: listed.orEmpty().filter { com.pratham.cloudstorage.ui_v2.files.previewKind(it.document) != null }
                .let { files -> files.indexOfFirst { it.path.relative == path }.takeIf { it >= 0 }?.let { files to it } }?.also { viewing = it }
            val close = { viewing = null; viewingPath = null }
            val device = devices.current.takeIf { !here }
            if (viewingIn != key) LaunchedEffect(key) { close() } // Another drive, folder or device was chosen.
            else if (open != null) com.pratham.cloudstorage.ui_v2.files.FileViewerV2(
                files = open.first, first = open.second, place = if (here) phonePlace else place,
                onShowing = { viewingPath = it.path.relative },
                onOpenElsewhere = when { device != null -> ({ deviceActions.openElsewhere(it.document) }); here -> phoneActions::open; else -> onOpenFile }, onClose = close,
                onSave = if (device?.may("DOWNLOAD") == true) ({ deviceActions.save(it.document) }) else null
            )
            // The folder changed hands or the file is gone: there is nothing to come back to.
            else if (if (here) listed != null || library.driveUnread else !shownFiles.loading && (shownFiles.folder != null || shownFiles.error != null)) LaunchedEffect(path) { close() }
        }

        // Setup (G3d). New installs get the whole flow once; if the folder or the account goes missing later,
        // only those steps come back. Installs that already have both never see it.
        val needsBasics = selectedUri == null || !hasOwnerAccount
        // Setup shows at once on the first frame, and fades away when it is done.
        AnimatedVisibility(
            visible = setupActive || needsBasics,
            enter = EnterTransition.None,
            exit = if (reduceMotion) ExitTransition.None else fadeOut(androidx.compose.animation.core.tween(250)),
        ) {
            val status = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus)
            SetupFlowV2(
                folderUri = selectedUri,
                hasPasswordSet = hasOwnerAccount,
                onSelectFolder = onSelectFolder,
                onSetPassword = onSetOwnerPassword,
                onComplete = { setupActive = false },
                basicsOnly = !setupActive,
                isNodeRunning = isNodeRunning,
                isNodeStarting = isNodeStarting,
                reachability = status.reachability,
                consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                recentEvents = recentEvents,
                onToggleNode = onToggleNode,
                onCopyLink = onCopyCode,
                onOpenNotificationSettings = onOpenNotificationSettings,
                age = age,
            )
        }

        if (connecting) com.pratham.cloudstorage.ui_v2.devices.ConnectSheet(parseDevice, foundDevice, onScanQr) { connecting = false }

        if (pickingFile) PickFileSheet(library, phoneActions, { pickingFile = false; sharingFile = it }) { pickingFile = false }
        sharingFile?.let { file -> ShareFileSheet(file, isNodeRunning && !isNodeStarting, isNodeStarting, onToggleNode, linkActions::make) { sharingFile = null } }

        if (choosingDevice) com.pratham.cloudstorage.ui_v2.devices.ChooseDeviceSheet(phone, devices, deviceActions,
            // The camera opens at once; behind it is the page where a link can be pasted instead.
            onAdd = { currentTab = AppTabV2.Remote; onScanQr() }, onDismiss = { choosingDevice = false })

        devices.savedBefore?.let { document ->
            com.pratham.cloudstorage.ui_v2.components.graphite.GDialog(
                title = "You already saved this file",
                message = "“${document.name}” is in this phone's Downloads and hasn't changed since. Save it a second time?",
                confirmLabel = "Save again", onConfirm = { deviceActions.saveAgain(true) }, onDismiss = { deviceActions.saveAgain(false) }
            )
        }

        devices.signIn?.let { page ->
            com.pratham.cloudstorage.ui_v2.devices.DeviceSignInScreen(page, deviceActions::signIn, onBack = deviceActions::leaveSignIn, onOpenInBrowser = {
                NodeUrlBuilder.buildWebConsoleUrl(remoteRelayAddress(relayBaseUrl), page.nodeId)?.let(onOpenInBrowser)
            })
        }

        if (askingAge) AgeQuestionV2(age)
        else if (onPushAnswer != null && bootDone && !inSetup) com.pratham.cloudstorage.ui_v2.components.graphite.GDialog(
            title = "Tell you when your cloud stops?",
            message = "Enablit can send this phone a notification when your cloud goes offline. For that it needs a push token, which Google Firebase makes for this phone. You can change this under More, Privacy.",
            confirmLabel = "Yes, tell me", dismissLabel = "No, thanks", icon = Lucide.Bell,
            onConfirm = { onPushAnswer(true) }, onDismiss = { onPushAnswer(false) },
        )

        // Over setup too, which can also have something to say.
        com.pratham.cloudstorage.ui_v2.components.NoticesV2(
            files = listOfNotNull(filesState.notice, devices.notice).maxByOrNull { it.id },
            doing = filesState.doing ?: devices.files?.doing ?: devices.doing, transfers = transferSnapshot, onOpenTransfers = { viewing = null; viewingPath = null; currentTab = AppTabV2.Transfers },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp)
        )

        uiState.operationError?.let { error ->
            OperationErrorCardV2(
                error = error,
                onRetry = onRetryOperation,
                onDismiss = onDismissOperation,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
                onChooseFolder = onSelectFolder
            )
        }

        // Start-up screen, over the first screen while it builds.
        com.pratham.cloudstorage.ui_v2.components.BootScreenV2(visible = !bootDone, onDone = { bootDone = true })
    } }
}

/** The online address this app uses: the one set under More, else the built-in one. */
internal fun remoteRelayAddress(configured: String): String = configured.trim().ifBlank { BuildConfig.RELAY_BASE_URL }

/** Which screen the container shows; [MainAppContainerV2] animates only when this changes. */
private data class ShownScreen(
    val tab: AppTabV2,
    val page: MorePage?,
    val loading: Boolean,
    val storageGone: Boolean,
)

/** Who can sign in besides the owner, for the list under Sharing. The page behind it reads them again to change them. */
@Composable
private fun rememberPeople(manager: ProfileManager): List<SharedWith>? {
    var people by remember { mutableStateOf<List<SharedWith>?>(null) }
    LaunchedEffect(manager) {
        people = withContext(Dispatchers.IO) {
            try { manager.locally(manager.ownerGeneration()) { listProfiles() }.filterNot { it.isOwner }.map { SharedWith(it.displayName, VaultRole.fromName(it.role)) } }
            catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                // The page behind "Manage" says so and can report it.
                com.pratham.cloudstorage.DebugEventLogger.failure("PEOPLE_SHORT_LIST", error)
                null
            }
        }
    }
    return people
}
