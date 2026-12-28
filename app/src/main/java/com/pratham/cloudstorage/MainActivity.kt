package com.pratham.cloudstorage

import kotlinx.coroutines.NonCancellable
import com.pratham.cloudstorage.ui_v2.screens.PasswordChanged
import com.pratham.cloudstorage.ui_v2.screens.PasswordActions
import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.pratham.cloudstorage.ui_v2.screens.AgeAnswers
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateGateV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateOfferV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateRequiredScreenV2
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.theme.ThemePreferences
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val filesViewModel: NativeFilesViewModel by viewModels()
    private val otherDevices = OtherDevicesHost(this)
    private lateinit var preferences: SharedPreferences

    private var selectedUriState = mutableStateOf<Uri?>(null)
    private var shareCodeState = mutableStateOf("")
    private var relayBaseUrlState = mutableStateOf("")
    private var pendingJoinNodeState = mutableStateOf<String?>(null)
    private var pendingJoinSourceState = mutableStateOf<JoinLinkContract.Source?>(null)
    private var isNodeRunningState = mutableStateOf(false)
    private var isNodeStartingState = mutableStateOf(false)
    private val nativeNodeStatusState = mutableStateOf(NodeStatus.STOPPED)
    private val hostStatusInitializedState = mutableStateOf(false)
    private val storageGrantValidState = mutableStateOf(false)
    private val operationErrorState = mutableStateOf<AndroidOperationErrorV2?>(null)
    private var pendingHostOperation = AndroidOperationV2.HOST_START
    private val transferOpenRequestState = mutableLongStateOf(0L)
    private var tunnelStatusState = mutableStateOf(TunnelStatus.Offline.name)

    private var healthCpuState = mutableStateOf("Not sampled")
    private var healthMemState = mutableStateOf("Not sampled")
    private var healthPingState = mutableStateOf("Not measured")
    private var healthIoState = mutableStateOf("Not sampled")

    private var guestAccessEnabledState = mutableStateOf(false)
    private var memoryModeState = mutableStateOf("Balanced")
    private val themeModeState = mutableStateOf(ThemeMode.SYSTEM)
    private var ownerSetupRequiredState = mutableStateOf(false)
    private var ownerResetConfirmationState = mutableStateOf(false)
    /** Whether an owner account exists. Kept here so a password reset can send people back through setup. */
    private val hasAccountState = mutableStateOf(false)

    private val recentEventsState = mutableStateListOf<AuditEvent>()

    private var tempCameraUri: Uri? = null
    private var pendingCameraAction: (() -> Unit)? = null

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val action = pendingCameraAction
            pendingCameraAction = null
            action?.invoke()
        } else {
            tempCameraUri?.let { contentResolver.delete(it, null, null) }
            tempCameraUri = null
            pendingCameraAction = null
            reportOperationFailure(AndroidOperationV2.QR_SCAN, "Camera permission is required to scan a document.")
        }
    }

    private val selectFolderLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.data?.let { uri ->
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }.onFailure {
                        reportOperationFailure(AndroidOperationV2.STORAGE_CHOICE, "Storage folder unavailable: its permission could not be kept.",
                            why = "Android didn't let Enablit use this folder. Choose it again, or another one on the drive.", error = it)
                        return@let
                    }

                    // SecureVault is turned off for now (2026-12-22): no SecureVault folder is made on the drive.

                    if (selectedUriState.value != uri) {
                        // Never leave a listener/tunnel serving a stale root behind the UI.
                        stopService(Intent(this@MainActivity, ServerService::class.java))
                        preferences.edit().putBoolean("node_was_running", false).apply()
                    }
                    selectedUriState.value = uri
                    storageGrantValidState.value = isUriPermissionValid(uri)
                    operationErrorState.value = null
                    preferences.edit().putString(PREF_SELECTED_URI, uri.toString()).apply()
                    lifecycleScope.launch(Dispatchers.IO) { PhoneDrive.look(applicationContext) }
                }
            }
        }

    private val scanDocumentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = tempCameraUri
        tempCameraUri = null
        if (uri != null) {
            fun discard() {
                try { contentResolver.delete(uri, null, null) } catch (error: Exception) { DebugEventLogger.failure("SCAN_TEMPORARY", error) }
            }
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult discard()
            val resolver = applicationContext.contentResolver
            filesViewModel.addScan(finished = ::discard) { place ->
                val input = resolver.openInputStream(uri) ?: throw java.io.IOException("No picture")
                input.use { from -> (resolver.openOutputStream(place) ?: throw java.io.IOException("Not writable")).use { from.copyTo(it) } }
            }
        }
    }

    private val appUpdater by lazy { AppUpdater(this, AppUpdateManagerFactory.create(applicationContext)) }
    private val updateLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        appUpdater.onResult(result.resultCode)
    }

    private val scanQrLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents ?: return@registerForActivityResult
        val target = JoinLinkContract.parseWebLink(contents, relayBaseUrlState.value) ?: JoinLinkContract.parseQr(contents, appLinkHost())
        if (target == null) {
            // Another cloud's address, on a service this phone doesn't use.
            val elsewhere = nodeIdFromUserInput(contents) != null
            DebugEventLogger.log("QR_REFUSED kind=" + if (elsewhere) "other_service" else if (contents.trim().startsWith("http", ignoreCase = true)) "web_address" else "other")
            reportOperationFailure(AndroidOperationV2.QR_SCAN, "This QR code is invalid or unsupported.",
                why = if (elsewhere) "That cloud uses a different online address than this phone." else "Scan the code that Enablit shows on the other phone or computer.")
        } else {
            showJoinTarget(target)
        }
    }

    /** Who the cloud is for (SetupAgreement). What was answered is kept on this phone and never logged. */
    private val ageState = mutableStateOf(SetupAgreement.State.UNANSWERED)
    private val ageAskedAgainState = mutableStateOf(false)
    private val pushToAskState = mutableStateOf(false)

    private fun showAgreement() {
        ageState.value = setupAgreement().state
        pushToAskState.value = ControlPlane.pushToAsk(this)
    }

    /** Writes an answer down, and then does what follows from it. False when it couldn't be written: the screen says so. */
    private fun answered(turnOn: Boolean = false, answer: SetupAgreement.() -> Unit): Boolean {
        // Only what kind of failure: where it happened would say which answer it was.
        val kept = runCatching { setupAgreement().answer() }.onFailure { DebugEventLogger.log("SETUP_SAVE ${it.javaClass.simpleName}") }.isSuccess
        showAgreement()
        if (kept) {
            followAgreement()
            if (turnOn && ageAskedAgainState.value) { ageAskedAgainState.value = false; if (!isNodeRunningState.value) toggleNode() }
        }
        return kept
    }

    private fun followAgreement() {
        lifecycleScope.launch {
            if (!ControlPlane.agreementChanged(this@MainActivity)) reportOperationFailure(AndroidOperationV2.SERVICE_RECORD, "The service did not confirm the deletion.",
                why = "Check your internet. Enablit tries again by itself, and you can too.")
            showAgreement()
        }
    }

    private fun ageAnswers() = AgeAnswers(
        state = ageState.value, askedAgain = ageAskedAgainState.value,
        onAdult = {
            // What was counted while the cloud was for someone under 18 is not for the service.
            if (setupAgreement().state != SetupAgreement.State.UNANSWERED) routeTraffic().forget()
            answered(turnOn = true) { answerAdult() }
        },
        onUnder18 = { answered { answerUnder18(ControlPlane.recordMayExist(this@MainActivity)) } },
        onParentAgrees = { answered(turnOn = true) { parentAgrees() } },
        onWithdraw = ::withdrawAgreement,
        onLeave = { if (ageAskedAgainState.value) ageAskedAgainState.value = false else moveTaskToBack(true) },
    )

    /** The cloud goes off first, whatever the service answers. The files stay on the drive. */
    private fun withdrawAgreement(): Boolean = answered {
        withdraw(ControlPlane.recordMayExist(this@MainActivity))
        preferences.edit().putBoolean("node_was_running", false).apply()
        // As for a password reset: whatever the screen says, a service that exists ends.
        stopService(Intent(this@MainActivity, ServerService::class.java))
        isNodeRunningState.value = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashRecorder.install(this)
        installAndroidNodeLog()
        TransferManager.attachJournal(FileTransferJournal(filesDir))
        AuditLogger.attachJournal(FileAuditJournal(filesDir))
        UploadNotificationManager(this)
        DebugEventLogger.log("APP_ACTIVITY_CREATE version=${BuildConfig.VERSION_NAME} code=${BuildConfig.VERSION_CODE} restored=${savedInstanceState != null}")
        preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // Control backend check-in every 6 h (no-op until local owner setup exists).
        ControlPlane.schedule(this)
        PushNotifications.ensureChannel(this)
        showAgreement()
        consumeIncomingIntent(intent)

        val uriStr = preferences.getString(PREF_SELECTED_URI, null)
        selectedUriState.value = uriStr?.let(Uri::parse)
        storageGrantValidState.value = selectedUriState.value?.let(::isUriPermissionValid) == true


        // Share codes are public addresses only. Ownership is proved by the
        // persistent Android Keystore identity used by RelayTunnelClient.
        shareCodeState.value = runCatching {
            NodeIdentity.getOrCreate(this).nodeId
        }.getOrElse {
            DebugEventLogger.failure("NODE_IDENTITY_INIT", it)
            Log.e("MainActivity", "Unable to initialize secure relay identity", it)
            ""
        }
        if (shareCodeState.value.isNotBlank()) {
            // Migrate the old random share code to the self-certifying node ID.
            preferences.edit().putString(PREF_SHARE_CODE, shareCodeState.value).apply()
        }

        val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyArray()
        }
        if (requiredPermissions.isNotEmpty()) {
            requestPermissionLauncher.launch(requiredPermissions)
        }

        val savedRelayUrl = preferences.getString(PREF_RELAY_BASE_URL, null).orEmpty()
        if (savedRelayUrl.isBlank()) {
            relayBaseUrlState.value = sanitizeUrl(BuildConfig.RELAY_BASE_URL)
            preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrlState.value).apply()
        } else {
            relayBaseUrlState.value = sanitizeUrl(savedRelayUrl)
        }
        DebugEventLogger.log("APP_RELAY_CONFIG origin=${DiagnosticRedactor.endpoint(relayBaseUrlState.value)}")

        val authPrefs = nodeAuthStore()
        runCatching { NodeSecurity.prepare(authPrefs) }
            .onFailure {
                Log.e("MainActivity", "Authentication state needs recovery", it)
                DebugEventLogger.failure("OWNER_STATE_INIT", it)
            }
        ownerSetupRequiredState.value = !NodeSecurity.canServe(authPrefs)
        hasAccountState.value = NodeSecurity.hasAccount(authPrefs)
        guestAccessEnabledState.value = authPrefs.getBoolean("guest_access_enabled", false)
        memoryModeState.value = authPrefs.getString("memory_mode", "Balanced") ?: "Balanced"
        
        // A persisted request is not proof that the service is still alive.
        // The service status flow is the only source for the current UI state.
        isNodeRunningState.value = ServerService.isServiceRunning
        
        startMetricsMonitoring()
        themeModeState.value = ThemePreferences.read(this)

        setContent {
            EnablitThemeV2(themeMode = themeModeState.value) {
                val filesState by filesViewModel.controller.state.collectAsState()
                val transferSnapshot by TransferManager.snapshot.collectAsState()
                val devices by otherDevices.model.state.collectAsState()
                val driveGone by PhoneDrive.gone.collectAsState(PhoneDrive.isGone)
                val authPrefs = remember { nodeAuthStore() }
                val appPrefs = remember { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
                var hasAccount by hasAccountState
                var hasSeenTutorial by remember { mutableStateOf(appPrefs.getBoolean("tutorial_completed_v3", false)) }

                val uiState = AndroidUiStateV2(
                    hostLifecycle = hostLifecycleUiState(
                        nativeNodeStatusState.value,
                        hostStatusInitializedState.value
                    ),
                    storage = deriveStorageAccessUiState(
                        hasSelectedUri = selectedUriState.value != null,
                        storageGrantValid = storageGrantValidState.value,
                        filesState = filesState,
                        driveGone = driveGone
                    ),
                    files = filesState,
                    transfers = transferSnapshot,
                    operationError = operationErrorState.value
                )

                val control by remember { ControlPlane.stateFlow(this) }.collectAsState()
                val update by appUpdater.state.collectAsState()
                UpdateGateV2(
                    required = control?.let { ControlPolicy.updateRequired(it, BuildConfig.VERSION_CODE.toLong()) } == true,
                    updateScreen = {
                        UpdateRequiredScreenV2(
                            versionName = BuildConfig.VERSION_NAME,
                            opening = update.opening,
                            failed = update.failed,
                            filesMoving = transferSnapshot.active.size,
                            onUpdate = { appUpdater.update(updateLauncher) },
                            onOpenStore = { appUpdater.openStorePage() },
                        )
                        // Lets people back in soon after the oldest supported version is lowered again.
                        LaunchedEffect(Unit) {
                            repeatOnLifecycle(Lifecycle.State.STARTED) {
                                while (true) {
                                    delay(ControlPolicy.VERSION_CHECK_BLOCKED_INTERVAL_MS)
                                    ControlPlane.checkVersion(this@MainActivity)
                                }
                            }
                        }
                    },
                ) {
                    val library by filesViewModel.library.state.collectAsState()
                    val links by filesViewModel.links.state.collectAsState()
                    val history by AuditLogger.history.collectAsState()
                    val phoneActions = remember { filesViewModel.actions(::showInAnotherApp) }
                    MainAppContainerV2(
                        profileManager = remember(authPrefs) { ProfileManager(authPrefs) },
                        uiState = uiState,
                        isNodeRunning = isNodeRunningState.value,
                        isNodeStarting = isNodeStartingState.value,
                        tunnelStatus = tunnelStatusState.value,
                        selectedUri = selectedUriState.value,
                        shareCode = shareCodeState.value,
                        relayBaseUrl = relayBaseUrlState.value,
                        cpu = healthCpuState.value,
                        memory = healthMemState.value,
                        speed = healthIoState.value,
                        recentEvents = recentEventsState.toList(),
                        guestAccessEnabled = guestAccessEnabledState.value,
                        memoryMode = memoryModeState.value,
                        filesState = filesState,
                        transferSnapshot = transferSnapshot,
                        hasOwnerAccount = hasAccount,
                        hasSeenTutorial = hasSeenTutorial,
                        onFinishTutorial = {
                            appPrefs.edit().putBoolean("tutorial_completed_v3", true).apply()
                            hasSeenTutorial = true
                        },
                        onToggleNode = { toggleNode() },
                        onSelectFolder = { selectFolder() },
                        onCopyCode = {
                            // S17: copy the console link the browser accepts, not a bare id.
                            val link = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrlState.value, shareCodeState.value)
                            if (link != null) copyToClipboard(link, "Console link copied")
                            else reportOperationFailure(AndroidOperationV2.INVITE, "No link: phone code or address missing.",
                                why = "Your link isn't ready yet. Turn your cloud on, then try again.")
                        },
                        onShareInvite = ::invitePerson,
                        onScanQr = { scanQRCode() },
                        pendingJoinNodeId = pendingJoinNodeState.value,
                        pendingJoinIsComputer = pendingJoinSourceState.value == JoinLinkContract.Source.WEB_LINK,
                        onOpenInBrowser = { openInBrowser(it) },
                        onJoinHandled = {
                            pendingJoinNodeState.value = null
                            pendingJoinSourceState.value = null
                        },
                        onUploadFile = {
                            if (VaultPathPolicy.isInVault(filesViewModel.controller.state.value.path)) {
                                filesViewModel.controller.reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE)
                            } else scanDocument()
                        },
                        onNavigateFiles = { path -> filesViewModel.controller.refresh(path) },
                        onRefreshFiles = {
                            lifecycleScope.launch(Dispatchers.IO) { PhoneDrive.look(applicationContext) }
                            filesViewModel.controller.refresh()
                        },
                        onCreateFolder = { name -> filesViewModel.controller.create(name) },
                        onRenameFile = { doc, newName -> filesViewModel.controller.rename(doc, newName) },
                        onDeleteFile = { doc -> filesViewModel.controller.delete(doc) },
                        onOpenFile = { entry -> openNativeFile(entry) },
                        onCancelTransfer = { id -> TransferManager.requestCancellation(id) },
                        onClearTransferHistory = { TransferManager.clearHistory() },
                        onToggleGuestAccess = { toggleGuestAccess(it) },
                        onSetMemoryMode = { setMemoryMode(it) },
                        onSetThemeMode = { mode ->
                            ThemePreferences.write(this@MainActivity, mode)
                            themeModeState.value = mode
                        },
                        onUpdateRelayBaseUrl = { updateRelayBaseUrl(it) },
                        onResetPassword = { resetNodePassword() },
                        password = PasswordActions(passwordUnlockedState.value, ::unlockForPassword, { passwordUnlockedState.value = false }, ::changePassword),
                        onOpenBatterySettings = { openBatterySettings() },
                        onOpenNotificationSettings = { openNotificationSettings() },
                        onSetOwnerPassword = { username, pass ->
                            runCatching { NodeSecurity.establishLocalOwner(authPrefs, username, pass) }
                                .onSuccess {
                                    hasAccount = true
                                    ownerSetupRequiredState.value = false
                                    operationErrorState.value = null
                                    Toast.makeText(this@MainActivity, "Password set successfully", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure {
                                    reportOperationFailure(AndroidOperationV2.OWNER_SETUP, it.message ?: "Could not set the local owner",
                                        why = it.message.takeIf { _ -> it is IllegalArgumentException }, error = it)
                                }
                        },
                        onRetryOperation = { retryOperation() },
                        onDismissOperation = { operationErrorState.value = null },
                        updateOffer = update.offeredVersion?.let {
                            UpdateOfferV2(update.opening, update.failed, onUpdate = { appUpdater.update(updateLauncher) }, onLater = { appUpdater.later() })
                        },
                        devices = devices,
                        deviceActions = otherDevices,
                        library = library,
                        phoneActions = phoneActions,
                        links = links,
                        linkActions = filesViewModel.links,
                        history = history,
                        age = ageAnswers(),
                        onPushAnswer = if (pushToAskState.value && hasAccount) ({ yes -> ControlPlane.answerPush(this@MainActivity, yes); pushToAskState.value = false }) else null
                    )
                    // The reset confirmation was lost in an earlier rebuild, so "Reset your password" did nothing.
                    // Same behaviour and warning as the original dialog; the reset itself is unchanged.
                    if (ownerResetConfirmationState.value) {
                        GDialog(
                            title = "Start over?",
                            message = "This turns your cloud off, signs everyone out and removes the people you invited. Then you set a " +
                                "new name and password on this phone. Your files, your folder and your link stay as they are.",
                            confirmLabel = "Start over",
                            onConfirm = { confirmOwnerReset() },
                            onDismiss = { ownerResetConfirmationState.value = false },
                            destructive = true,
                            icon = Lucide.RotateCcwKey,
                        )
                    }
                }
                com.pratham.cloudstorage.ui_v2.components.ProblemReportHost()
            }
        }
    }


    private fun startMetricsMonitoring() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { otherDevices.model.watchWifi() }
                launch { PhoneDrive.watch(this@MainActivity) }
                launch {
                    var wasGone = false
                    PhoneDrive.gone.collectLatest { gone ->
                        if (wasGone && !gone) {
                            filesViewModel.library.readAgain()
                            // The drive's files can take a moment longer than the drive itself.
                            for (wait in listOf(0L, 2_000L, 4_000L, 8_000L)) {
                                delay(wait)
                                filesViewModel.controller.refreshQuietly()
                                delay(1_000)
                                if (filesViewModel.controller.state.value.errorKind == null) break
                            }
                        }
                        wasGone = gone
                    }
                }
                launch {
                    ServerService.tunnelStatusFlow
                        .collect { status ->
                            if (status == TunnelStatus.Error && isNodeRunningState.value) {
                                val message = if (RelayDiagnostics.state.value.lastExceptionMessage == "missing_agent_challenge") {
                                    "Relay authentication did not complete."
                                } else {
                                    "Relay connection failed."
                                }
                                reportOperationFailure(AndroidOperationV2.RELAY_ENDPOINT, message)
                            }
                            tunnelStatusState.value = status.name
                        }
                }
                launch {
                    UploadNotificationManager.nodeStatus.collect { status ->
                        hostStatusInitializedState.value = true
                        showNodeStatus(status)
                        when (status) {
                            NodeStatus.ACTIVE -> {
                                // Only what running puts right: this also arrives when the app opens on a cloud that is on already.
                                if (operationErrorState.value?.operation in CLEARED_BY_RUNNING) operationErrorState.value = null
                                preferences.edit().putBoolean("node_was_running", true).apply()
                            }
                            NodeStatus.STOPPED -> {
                                // Not "turned off by hand": a new process also starts here. ServerService records a real stop.
                                if (pendingHostOperation == AndroidOperationV2.HOST_STOP) operationErrorState.value = null
                            }
                            NodeStatus.ERROR -> {
                                preferences.edit().putBoolean("node_was_running", false).apply()
                                reportOperationFailure(
                                    pendingHostOperation,
                                    if (pendingHostOperation == AndroidOperationV2.HOST_STOP)
                                        "The local host did not stop cleanly. Check logs and try again."
                                    else
                                        "The local host could not start. Check storage, owner setup and notifications, then retry."
                                )
                            }
                            NodeStatus.STARTING, NodeStatus.STOPPING -> Unit
                        }
                    }
                }
                launch {
                    AuditLogger.eventsFlow.collect { event ->
                        recentEventsState.add(0, event)
                        if (recentEventsState.size > 5) {
                            recentEventsState.removeAt(recentEventsState.lastIndex)
                        }
                    }
                }
                launch { filesViewModel.controller.followChanges(ServerService.filesChangedFlow) }
                launch { filesViewModel.library.followChanges(ServerService.filesChangedFlow) }
                launch { otherDevices.model.watch() }
            }
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val sampler = NativeMetricSampler()

            while (isActive) {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val usedMemMb = runCatching { am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid())).firstOrNull()?.totalPss?.div(1024) }.getOrNull()
                val uid = android.os.Process.myUid()
                val currentRx = android.net.TrafficStats.getUidRxBytes(uid)
                val currentTx = android.net.TrafficStats.getUidTxBytes(uid)
                val now = android.os.SystemClock.elapsedRealtime()
                val rates = sampler.sample(NativeCounterSample(now, android.os.Process.getElapsedCpuTime(), currentRx, currentTx))
                val cpuString = rates.processCpuPercent?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "Not sampled"
                val ioString = rates.networkBytesPerSecond?.let { "${transferBytes(it)}/s" } ?: "Unavailable"

                val measuredPing = ServerService.relayPingMsFlow.value
                val pingString = if (ServerService.tunnelStatusFlow.value != TunnelStatus.Connected) {
                    "Disconnected"
                } else if (measuredPing != null && measuredPing >= 0) {
                    "$measuredPing ms"
                } else {
                    "Not measured"
                }

                withContext(Dispatchers.Main) {
                    healthMemState.value = usedMemMb?.let { "$it MB" } ?: "Unavailable"
                    healthCpuState.value = cpuString
                    healthIoState.value = ioString
                    healthPingState.value = pingString
                    
                    UploadNotificationManager.updateMetrics(
                        healthCpuState.value, 
                        healthMemState.value, 
                        healthPingState.value, 
                        healthIoState.value
                    )
                }
                delay(3000)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Neither holds the screen up: the app shows at once with what it last knew.
        lifecycleScope.launch { ControlPlane.checkVersion(this@MainActivity) }
        // Push follows what is allowed, and a record that has to go is asked for again. Neither is a check-in.
        lifecycleScope.launch { ControlPlane.appOpened(this@MainActivity) }
        showAgreement()
        appUpdater.onAppInFront(ControlPlane.updateRequired(this), updateLauncher)
        // In front of the user, so Android allows starting the service. No-op while it runs or after a stop by hand.
        // The service reports a moment later; until then the screen would say that the cloud is off and offer to turn it on.
        NodeToggleFeedback.whenItStartsItself(NodeAutoStart.startIfWanted(this, "app_opened"), UploadNotificationManager.nodeStatus.value)?.let {
            pendingHostOperation = AndroidOperationV2.HOST_START
            showPendingNodeStatus(it)
        }
        val selected = selectedUriState.value
        storageGrantValidState.value = selected?.let(::isUriPermissionValid) == true
        // Quietly: what was on screen stays there. NativeFilesViewModel starts over by itself when the folder changes.
        filesViewModel.controller.refreshQuietly()
        filesViewModel.library.look()
        otherDevices.model.resumed()
    }

    private fun isUriPermissionValid(uri: Uri): Boolean {
        return try {
            contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
        } catch (e: Exception) {
            DebugEventLogger.failure("STORAGE_GRANT_CHECK", e)
            false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIncomingIntent(intent)
    }

    /** Out of sight, the phone may change hands. Asking for its lock comes through here too, before the answer. */
    override fun onStop() {
        super.onStop()
        passwordUnlockedState.value = false
    }

    override fun onDestroy() {
        appUpdater.close()
        super.onDestroy()
    }

    private fun appLinkHost(): String = BuildConfig.APP_LINK_HOST.trim().ifBlank { "invite.easystoragecloud.app" }

    private fun showJoinTarget(target: JoinLinkContract.Target) {
        pendingJoinSourceState.value = target.source
        pendingJoinNodeState.value = target.nodeId
    }

    private fun openInBrowser(link: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (error: Exception) {
            reportOperationFailure(AndroidOperationV2.REMOTE_CONNECTION, "No browser could open the link.",
                why = "This phone has no browser that can open the link.", error = error)
        }
    }

    private fun consumeIncomingIntent(intent: Intent?) {
        consumeTransferIntent(intent)
        if (intent?.action != Intent.ACTION_VIEW) return
        val raw = intent.dataString?.trim().orEmpty()
        if (raw.isBlank()) return
        val target = JoinLinkContract.parseUri(raw, appLinkHost())
        if (target == null) {
            reportOperationFailure(AndroidOperationV2.QR_SCAN, "This join link is invalid or unsupported.",
                why = "That link doesn't lead to an Enablit phone. Ask for a new one.")
        } else {
            showJoinTarget(target)
            // A singleTop activity may receive the same VIEW intent again from
            // the launcher. Consume its data so it cannot replay silently.
            intent.data = null
        }
    }

    private fun consumeTransferIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(UploadNotificationManager.OPEN_TRANSFERS, false) == true) {
            transferOpenRequestState.longValue++
            intent.removeExtra(UploadNotificationManager.OPEN_TRANSFERS)
        }
    }

    private fun selectFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        }
        selectFolderLauncher.launch(intent)
    }

    private var pendingNodeStatusJob: kotlinx.coroutines.Job? = null

    /** The node status flags as the UI shows them (the service's reports and a tap's instant feedback alike). */
    private fun showNodeStatus(status: NodeStatus) {
        pendingNodeStatusJob?.cancel()
        nativeNodeStatusState.value = status
        val flags = NodeToggleFeedback.flagsFor(status)
        isNodeStartingState.value = flags.starting
        isNodeRunningState.value = flags.running
    }

    /** A tap shows Starting/Stopping at once; the service's next report replaces it (NodeToggleFeedback). */
    private fun showPendingNodeStatus(pending: NodeStatus) {
        showNodeStatus(pending)
        pendingNodeStatusJob = lifecycleScope.launch {
            kotlinx.coroutines.delay(NodeToggleFeedback.TIMEOUT_MS)
            NodeToggleFeedback.resyncTo(nativeNodeStatusState.value, pending, UploadNotificationManager.nodeStatus.value)
                ?.let { showNodeStatus(it) }
        }
    }

    private fun toggleNode() {
        DebugEventLogger.log("UI_NODE_TOGGLE requested=${if (isNodeRunningState.value) "stop" else "start"}")
        if (isNodeStartingState.value) {
            Toast.makeText(this, "One moment, your cloud is still turning on or off", Toast.LENGTH_SHORT).show()
            return
        }
        if (shareCodeState.value.isBlank()) {
            DebugEventLogger.log("UI_NODE_START_BLOCKED identity_unavailable")
            reportOperationFailure(AndroidOperationV2.HOST_START, "Secure node identity is unavailable. Restart the app and try again.")
            return
        }
        if (selectedUriState.value == null) {
            DebugEventLogger.log("UI_NODE_START_BLOCKED no_storage_selected")
            reportOperationFailure(AndroidOperationV2.HOST_START, "Choose a storage folder before starting the local host.")
            return
        }

        if (isNodeRunningState.value) {
            pendingHostOperation = AndroidOperationV2.HOST_STOP
            showPendingNodeStatus(NodeToggleFeedback.pendingFor(isRunning = true))
            val stopIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_STOP_SERVER
            }
            startService(stopIntent)
            preferences.edit().putBoolean("node_was_running", false).apply()
        } else {
            if (!setupAgreement().mayRunCloud) { ageAskedAgainState.value = true; return }
            if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED notifications_disabled")
                reportOperationFailure(AndroidOperationV2.HOST_START, "Enable notifications before starting the local host.")
                openNotificationSettings()
                return
            }
            if (!NodeSecurity.canServe(nodeAuthStore())) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED owner_not_ready")
                reportOperationFailure(AndroidOperationV2.OWNER_SETUP, "Establish the local owner before starting the host.")
                ownerSetupRequiredState.value = true
                return
            }
            val uri = selectedUriState.value
            if (uri == null || !isUriPermissionValid(uri)) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED storage_grant_revoked")
                storageGrantValidState.value = false
                reportOperationFailure(AndroidOperationV2.HOST_START, "Storage folder access was revoked.")
                selectedUriState.value = null
                preferences.edit().remove(PREF_SELECTED_URI).apply()
                return
            }
            pendingHostOperation = AndroidOperationV2.HOST_START
            showPendingNodeStatus(NodeToggleFeedback.pendingFor(isRunning = false))
            val startIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_START_SERVER
                putExtra(ServerService.EXTRA_URI, uri.toString())
                putExtra(ServerService.EXTRA_SHARE_CODE, shareCodeState.value)
                putExtra(ServerService.EXTRA_RELAY_BASE_URL, relayBaseUrlState.value)
            }
            try {
                DebugEventLogger.log("UI_START_FOREGROUND_SERVICE")
                ContextCompat.startForegroundService(this, startIntent)
            } catch (error: Exception) {
                showNodeStatus(UploadNotificationManager.nodeStatus.value)
                reportOperationFailure(AndroidOperationV2.HOST_START, "Could not start the local host.", error = error)
                return
            }
        }
    }

    private fun generateAndPersistShareCode(): String {
        val newCode = generateShareCode()
        preferences.edit().putString(PREF_SHARE_CODE, newCode).apply()
        return newCode
    }

    private suspend fun invitePerson(name: String, role: VaultRole): Invited = withContext(Dispatchers.IO) {
        invite(nodeAuthStore(), NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrlState.value, shareCodeState.value), name, role)
    }

    private fun copyToClipboard(value: String, toastText: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("value", value))
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun updateRelayBaseUrl(url: String) {
        val sanitized = sanitizeUrl(url)
        if (sanitized.isBlank() || !isAllowedRelayBaseUrl(sanitized)) {
            reportOperationFailure(AndroidOperationV2.RELAY_ENDPOINT, "Use HTTPS for a relay endpoint; HTTP is limited to local development.")
            return
        }
        relayBaseUrlState.value = sanitized
        operationErrorState.value = null
        preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrlState.value).apply()
        Toast.makeText(this, "Relay Endpoint Updated", Toast.LENGTH_SHORT).show()
    }

    private fun scanDocument() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingCameraAction = { launchDocumentScanner() }
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        launchDocumentScanner()
    }

    private fun launchDocumentScanner() {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "TempScan.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        tempCameraUri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)

        if (tempCameraUri == null) {
            reportOperationFailure(AndroidOperationV2.QR_SCAN, "The camera could not prepare a temporary image.")
            return
        }

        val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, tempCameraUri)
        }
        try {
            scanDocumentLauncher.launch(intent)
        } catch (security: SecurityException) {
            tempCameraUri?.let { contentResolver.delete(it, null, null) }
            tempCameraUri = null
            reportOperationFailure(AndroidOperationV2.QR_SCAN, "Camera access was denied. Allow permission and try again.")
        }
    }

    private fun scanQRCode() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingCameraAction = { launchQrScanner() }
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        launchQrScanner()
    }

    private fun launchQrScanner() {
        val options = ScanOptions()
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        options.setPrompt("Point the camera at the code on the other phone or computer")
        options.setCameraId(0)
        options.setBeepEnabled(false)
        options.setBarcodeImageEnabled(true)
        scanQrLauncher.launch(options)
    }

    /** Opens a storage file in another app through its provider URI (S11; read grant only). */
    private fun openNativeFile(entry: NativeFileEntry) = filesViewModel.controller.open(entry, ::showInAnotherApp)

    private fun showInAnotherApp(uri: String, type: String) {
        try {
            val target = Uri.parse(uri)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(target, type)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = android.content.ClipData.newRawUri("Selected file", target)
            })
        } catch (error: Exception) {
            DebugEventLogger.failure("OPEN_ELSEWHERE", error)
            filesViewModel.controller.tell(false, "Can't open this file", "No app on this phone opens this type of file.", "OPEN_ELSEWHERE ${error.javaClass.simpleName}")
        }
    }

    private fun openBatterySettings() {
        try {
            val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallback = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(fallback)
            } catch (e2: Exception) {
                settingsDidNotOpen(e2)
            }
        }
    }

    private fun openNotificationSettings() {
        try {
            val intent = Intent().apply {
                action = android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
            }
            startActivity(intent)
        } catch (e: Exception) {
            settingsDidNotOpen(e)
        }
    }

    private fun settingsDidNotOpen(error: Exception) {
        DebugEventLogger.failure("OPEN_SETTINGS", error)
        filesViewModel.controller.tell(false, "Can't open the phone's settings", "Open them yourself: Settings, Apps, Enablit.", "OPEN_SETTINGS ${error.javaClass.simpleName}")
    }

    /** Whoever holds this phone has just unlocked it, and may set a new password without the old one. Gone with the page. */
    private val passwordUnlockedState = mutableStateOf(false)
    private val unlockLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        DebugEventLogger.log("PASSWORD_UNLOCK ok=${result.resultCode == Activity.RESULT_OK}")
        if (result.resultCode == Activity.RESULT_OK) passwordUnlockedState.value = true
    }

    /** Android's own screen asks for the fingerprint, face or PIN; Enablit only hears whether it was right. */
    @Suppress("DEPRECATION") // The newer way needs a permission of its own.
    private fun unlockForPassword() {
        val ask = getSystemService(android.app.KeyguardManager::class.java)?.takeIf { it.isDeviceSecure }
            ?.createConfirmDeviceCredentialIntent("Set a new password", "To be sure that it's you")
        // Without a screen lock whoever holds the phone can do everything on it already, starting over too.
        if (ask == null) { DebugEventLogger.log("PASSWORD_UNLOCK no screen lock"); passwordUnlockedState.value = true; return }
        try { unlockLauncher.launch(ask) } catch (error: Exception) {
            reportOperationFailure(AndroidOperationV2.PASSWORD_RESET, "The screen lock could not be asked for.", why = "This phone didn't show its screen lock. Try again.", error = error)
        }
    }

    /** Goes through to the end, also when the page is left. */
    private suspend fun changePassword(now: String?, next: String): PasswordChanged = withContext(NonCancellable) {
        PasswordChange.run(this@MainActivity, now, next, passwordUnlockedState.value) { started ->
            NodeToggleFeedback.whenItStartsItself(started, UploadNotificationManager.nodeStatus.value)?.let(::showPendingNodeStatus)
        }.also {
            if (it !is PasswordChanged.Yes) return@also
            passwordUnlockedState.value = false
            ownerSetupRequiredState.value = !NodeSecurity.canServe(nodeAuthStore())
            guestAccessEnabledState.value = nodeAuthStore().getBoolean("guest_access_enabled", false)
        }
    }

    private fun resetNodePassword() {
        ownerResetConfirmationState.value = true
    }

    private fun confirmOwnerReset() {
        ownerResetConfirmationState.value = false
        val prefs = nodeAuthStore()
        // Do not trust the preference-driven UI flag to decide whether a service exists.
        stopService(Intent(this, ServerService::class.java))
        isNodeRunningState.value = false
        preferences.edit().putBoolean("node_was_running", false).apply()
        runCatching { NodeSecurity.resetLocalOwner(prefs) }
            .onSuccess {
                ownerSetupRequiredState.value = true
                guestAccessEnabledState.value = false
                operationErrorState.value = null
                // Setup asks for a new name and password once the account is gone.
                hasAccountState.value = NodeSecurity.hasAccount(prefs)
                Toast.makeText(this, "Everyone is signed out. Set a new name and password to finish.", Toast.LENGTH_LONG).show()
            }
            .onFailure {
                ownerSetupRequiredState.value = !NodeSecurity.canServe(prefs)
                hasAccountState.value = NodeSecurity.hasAccount(prefs)
                reportOperationFailure(AndroidOperationV2.PASSWORD_RESET, "Owner reset could not be saved.",
                    why = "Keep your cloud off and try again.", error = it)
            }
    }

    private fun toggleGuestAccess(enabled: Boolean) {
        val prefs = nodeAuthStore()
        prefs.edit().putBoolean("guest_access_enabled", enabled).apply()
        guestAccessEnabledState.value = enabled
        Toast.makeText(
            this,
            if (enabled) "Guest Access Enabled" else "Guest Access Disabled",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun setMemoryMode(mode: String) {
        val prefs = nodeAuthStore()
        prefs.edit().putString("memory_mode", mode).apply()
        memoryModeState.value = mode
        Toast.makeText(this, "Memory Mode: $mode", Toast.LENGTH_SHORT).show()
    }

    /**
     * The one way this activity says that something went wrong: the card it shows can be reported, a toast cannot
     * (docs/production/PROBLEM_REPORTS.md). [message] is for support, [why] is for the person.
     */
    private fun reportOperationFailure(operation: AndroidOperationV2, message: String, why: String? = null, error: Throwable? = null) {
        if (error != null) DebugEventLogger.failure("OPERATION_$operation", error)
        operationErrorState.value = AndroidOperationErrorV2(operation, message, why = why, cause = error?.javaClass?.simpleName)
    }

    private fun retryOperation() {
        when (operationErrorState.value?.operation) {
            AndroidOperationV2.HOST_START,
            AndroidOperationV2.HOST_STOP -> toggleNode()
            AndroidOperationV2.SERVICE_RECORD -> { operationErrorState.value = null; followAgreement() }
            else -> operationErrorState.value = null
        }
    }

    companion object {
        private val CLEARED_BY_RUNNING = setOf(AndroidOperationV2.HOST_START, AndroidOperationV2.HOST_STOP, AndroidOperationV2.OWNER_SETUP, AndroidOperationV2.RELAY_ENDPOINT)
        internal const val PREFS_NAME = "cloud_storage_app"
        internal const val PREF_SELECTED_URI = "selected_uri"
        private const val PREF_SHARE_CODE = "share_code"
        internal const val PREF_RELAY_BASE_URL = "relay_base_url"
    }
}
