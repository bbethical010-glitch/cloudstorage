package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.runtime.LaunchedEffect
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
    Host("Home", Lucide.House),
    Files("Files", Lucide.FolderOpen),
    Transfers("Activity", Lucide.ArrowDownUp),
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
    onShareInvite: (VaultRole, Int) -> Unit,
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
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetOwnerPassword: (String, String) -> Unit,
    onRetryOperation: () -> Unit = {},
    onDismissOperation: () -> Unit = {},
    updateOffer: UpdateOfferV2? = null,
    /** Other phones and computers with Enablit; with one of them open, Files shows its files. */
    devices: OtherDevicesState = OtherDevicesState(),
    deviceActions: OtherDevicesActions = OtherDevicesActions.NONE,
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
    var showUsers by rememberSaveable { mutableStateOf(false) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var choosingDevice by rememberSaveable { mutableStateOf(false) }
    val phone = com.pratham.cloudstorage.ui_v2.devices.ThisPhone(storageFolderLabel(selectedUri?.lastPathSegment), isNodeRunning)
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

    // Use a scanned or linked phone code once setup is done: this phone's own code gets a plain note instead.
    LaunchedEffect(pendingJoinNodeId, setupActive) {
        val code = pendingJoinNodeId ?: return@LaunchedEffect
        if (setupActive) return@LaunchedEffect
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

    // Named in reports, so it is known where a problem was met.
    val inSetup = setupActive || selectedUri == null || !hasOwnerAccount
    val screenName = when {
        inSetup -> "Setup"
        viewingPath != null -> "File viewer"
        devices.signIn != null -> "Sign in to a device"
        currentTab == AppTabV2.Files && devices.current != null -> "Files on another device"
        currentTab == AppTabV2.Settings && showLogs -> "Report a problem"
        currentTab == AppTabV2.Settings && showUsers -> "People"
        else -> currentTab.label
    }
    LaunchedEffect(screenName) { com.pratham.cloudstorage.ProblemReporter.onScreen(screenName) }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = GraphiteTheme.colors.bg,
            bottomBar = {
                GNavBar(
                    items = AppTabV2.entries.filter { it.inNavBar }.map { tab ->
                        GNavItem(tab, tab.label, tab.icon, badgeCount = if (tab == AppTabV2.Transfers) transferSnapshot.active.size else 0)
                    },
                    selected = currentTab.navOwner,
                    onSelect = { tab ->
                        // Re-tapping More while inside Users or Diagnostics returns to More itself.
                        if (tab == AppTabV2.Settings && currentTab == AppTabV2.Settings) { showUsers = false; showLogs = false }
                        currentTab = tab
                    }
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                .padding(paddingValues)
            ) {
                // Screens fade through to each other (ScreenMotion); the key names the screen showing, so a change
                // inside one screen (new data, a refresh) does not animate.
                val shownScreen = ShownScreen(
                    tab = currentTab,
                    users = currentTab == AppTabV2.Settings && showUsers && !showLogs,
                    logs = currentTab == AppTabV2.Settings && showLogs,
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
                        screen.logs -> com.pratham.cloudstorage.DiagnosticsScreen(onBack = { showLogs = false })
                        screen.users -> UsersScreenV2(profileManager,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode), onBack = { showUsers = false })
                        screen.loading ->
                            DashboardSkeletonV2()

                        screen.storageGone ->
                            StorageDisconnectedScreenV2(
                                onSelectFolder = onSelectFolder,
                                onRetry = onRefreshFiles,
                                lastKnownLocation = storageFolderLabel(selectedUri?.lastPathSegment)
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
                            cpu = cpu,
                            memory = memory,
                            speed = speed,
                            recentEvents = recentEvents,
                            onToggleNode = onToggleNode,
                            onSelectFolder = onSelectFolder,
                            onCopyCode = onCopyCode,
                            onShareInvite = { role, hours -> onShareInvite(role, hours) },
                            onNavigateToFiles = { currentTab = AppTabV2.Files },
                            onNavigateToTransfers = { currentTab = AppTabV2.Transfers },
                            onNavigateToShared = { currentTab = AppTabV2.Shared },
                            onNavigateToVault = { currentTab = AppTabV2.Files },
                            onOpenSettings = { currentTab = AppTabV2.Settings },
                            tour = tour.takeIf { !setupActive && selectedUri != null && hasOwnerAccount },
                            onConnectPhone = { currentTab = AppTabV2.Remote },
                            onResetPassword = onResetPassword,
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
                                onView = { files, index -> viewing = files to index; viewingPath = files.getOrNull(index)?.path?.relative; viewingIn = placeKey },
                                covered = viewingPath != null || devices.signIn != null,
                                place = place,
                                deviceBar = { com.pratham.cloudstorage.ui_v2.devices.DeviceBar(phone, other, { choosingDevice = true }) },
                                device = other,
                                actions = deviceActions,
                                onThisPhone = { deviceActions.choose(null) }
                            )
                        }

                        screen.tab == AppTabV2.Transfers -> TransfersScreenV2(
                            snapshot = transferSnapshot,
                            onCancelTransfer = onCancelTransfer,
                            onClearHistory = onClearTransferHistory
                        )

                        screen.tab == AppTabV2.Shared -> SharedAccessControlScreenV2(
                            shareCode = shareCode,
                            onCopyCode = onCopyCode,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                            onShareInvite = onShareInvite,
                            currentFolderPath = com.pratham.cloudstorage.storageFolderLabel(selectedUri?.lastPathSegment),
                            onManageUsers = { currentTab = AppTabV2.Settings; showUsers = true }
                        )

                        screen.tab == AppTabV2.Remote -> com.pratham.cloudstorage.ui_v2.devices.OtherDevicesScreen(
                            phone = phone, state = devices, actions = deviceActions, shareCode = shareCode,
                            parse = { JoinLinkContract.parseWebLink(it, remoteRelayAddress(relayBaseUrl)) ?: JoinLinkContract.parseQr(it, "") },
                            onFound = { target ->
                                // A phone's link to its cloud looks the same as a computer's.
                                if (!target.nodeId.equals(shareCode, ignoreCase = true)) {
                                    deviceActions.found(target.nodeId, if (target.source == JoinLinkContract.Source.WEB_LINK) OtherDevice.Kind.UNKNOWN else OtherDevice.Kind.PHONE)
                                    if (devices.devices.any { it.nodeId == target.nodeId }) currentTab = AppTabV2.Files
                                } else android.widget.Toast.makeText(joinContext, "That's this phone's own code. Scan the code shown on the other phone.", android.widget.Toast.LENGTH_LONG).show()
                            },
                            onChoose = { deviceActions.choose(it); currentTab = AppTabV2.Files },
                            onScan = onScanQr,
                            onBack = { currentTab = AppTabV2.Settings }
                        )

                        screen.tab == AppTabV2.Settings -> SettingsScreenV2(
                            guestAccessEnabled = guestAccessEnabled,
                            memoryMode = memoryMode,
                            relayBaseUrl = relayBaseUrl,
                            onToggleGuestAccess = onToggleGuestAccess,
                            onSetMemoryMode = onSetMemoryMode,
                            themeMode = themeMode,
                            onSetThemeMode = onSetThemeMode,
                            onUpdateRelayBaseUrl = onUpdateRelayBaseUrl,
                            onResetPassword = onResetPassword,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onManageUsers = { showUsers = true },
                            onReplayTutorial = { tour.start(); currentTab = AppTabV2.Host },
                            onViewLogs = { showLogs = true },
                            onOpenRemote = { currentTab = AppTabV2.Remote }
                        )
                    }
                }
            }
        }

        viewingPath?.let { path ->
            val open = viewing ?: shownFiles.folder?.entries.orEmpty().filter { com.pratham.cloudstorage.ui_v2.files.previewKind(it.document) != null }
                .let { files -> files.indexOfFirst { it.path.relative == path }.takeIf { it >= 0 }?.let { files to it } }?.also { viewing = it }
            val close = { viewing = null; viewingPath = null }
            if (viewingIn != placeKey) LaunchedEffect(placeKey) { close() } // Another drive, folder or device was chosen.
            else if (open != null) com.pratham.cloudstorage.ui_v2.files.FileViewerV2(
                files = open.first, first = open.second, place = place,
                onShowing = { viewingPath = it.path.relative }, onOpenElsewhere = if (devices.current != null) ({ deviceActions.openElsewhere(it.document) }) else onOpenFile, onClose = close,
                onSave = if (devices.current?.may("DOWNLOAD") == true) ({ deviceActions.save(it.document) }) else null
            )
            // The folder changed hands or the file is gone: there is nothing to come back to.
            else if (!shownFiles.loading && (shownFiles.folder != null || shownFiles.error != null)) LaunchedEffect(path) { close() }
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
            )
        }

        if (choosingDevice) com.pratham.cloudstorage.ui_v2.devices.ChooseDeviceSheet(phone, devices, deviceActions,
            // The camera opens at once; behind it is the page where a link can be pasted instead.
            onAdd = { currentTab = AppTabV2.Remote; onScanQr() }, onDismiss = { choosingDevice = false })

        devices.signIn?.let { page ->
            com.pratham.cloudstorage.ui_v2.devices.DeviceSignInScreen(page, deviceActions::signIn, onBack = deviceActions::leaveSignIn, onOpenInBrowser = {
                NodeUrlBuilder.buildWebConsoleUrl(remoteRelayAddress(relayBaseUrl), page.nodeId)?.let(onOpenInBrowser)
            })
        }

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

        // Start-up screen, over the first screen while it builds. Saved, so turning the phone or opening a
        // join link in the running app does not play it again.
        var bootDone by rememberSaveable { mutableStateOf(false) }
        com.pratham.cloudstorage.ui_v2.components.BootScreenV2(visible = !bootDone, onDone = { bootDone = true })
    }
}

/** The online address this app uses: the one set under More, else the built-in one. */
internal fun remoteRelayAddress(configured: String): String = configured.trim().ifBlank { BuildConfig.RELAY_BASE_URL }

/** Which screen the container shows; [MainAppContainerV2] animates only when this changes. */
private data class ShownScreen(
    val tab: AppTabV2,
    val users: Boolean,
    val logs: Boolean,
    val loading: Boolean,
    val storageGone: Boolean,
)
