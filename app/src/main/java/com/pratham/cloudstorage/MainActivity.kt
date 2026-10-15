package com.pratham.cloudstorage

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.os.IBinder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import com.pratham.cloudstorage.ui.theme.ESCTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private lateinit var preferences: SharedPreferences

    private var selectedUriState = mutableStateOf<Uri?>(null)
    private var shareCodeState = mutableStateOf("")
    private var relayBaseUrlState = mutableStateOf("")
    private var pendingJoinNodeState = mutableStateOf<String?>(null)
    private var pendingJoinSourceState = mutableStateOf<JoinLinkContract.Source?>(null)
    private var isNodeRunningState = mutableStateOf(false)
    private var isNodeStartingState = mutableStateOf(false)
    private val nativeNodeStatusState = mutableStateOf(NodeStatus.STOPPED)
    private val transferOpenRequestState = mutableLongStateOf(0L)
    private var tunnelStatusState = mutableStateOf(TunnelStatus.Offline.name)
    private var remoteSnapshotState = mutableStateOf(RemoteClientSnapshot())
    private var remoteClientService: P2PClientService? = null

    private val remoteServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remoteClientService = (service as? P2PClientService.LocalBinder)?.getService()
            remoteSnapshotState.value = P2PClientService.remoteSnapshot.value
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteClientService = null
            remoteSnapshotState.value = RemoteClientSnapshot(
                status = RemoteConnectionStatus.DISCONNECTED,
                error = "Remote client service disconnected"
            )
        }
    }
    
    private var healthCpuState = mutableStateOf("Not sampled")
    private var healthMemState = mutableStateOf("Not sampled")
    private var healthPingState = mutableStateOf("Not measured")
    private var healthIoState = mutableStateOf("Not sampled")

    private var guestAccessEnabledState = mutableStateOf(false)
    private var memoryModeState = mutableStateOf("Balanced")
    private var ownerSetupRequiredState = mutableStateOf(false)
    private var ownerResetConfirmationState = mutableStateOf(false)

    private val recentEventsState = mutableStateListOf<AuditEvent>()

    private var tempCameraUri: Uri? = null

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
                        DebugEventLogger.failure("STORAGE_GRANT", it)
                        Toast.makeText(this@MainActivity, "Cannot authorize root directory.", Toast.LENGTH_LONG).show()
                        return@let
                    }

                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val root = DocumentFile.fromTreeUri(this@MainActivity, uri)
                            if (root != null && root.findFile("SecureVault") == null) {
                                root.createDirectory("SecureVault")
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("MainActivity", "Failed to create SecureVault directory", e)
                        }
                    }

                    if (selectedUriState.value != uri) {
                        // Never leave a listener/tunnel serving a stale root behind the UI.
                        stopService(Intent(this@MainActivity, ServerService::class.java))
                        preferences.edit().putBoolean("node_was_running", false).apply()
                    }
                    selectedUriState.value = uri
                    preferences.edit().putString(PREF_SELECTED_URI, uri.toString()).apply()
                }
            }
        }

    private val scanDocumentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            tempCameraUri?.let { uri ->
                val rootUri = selectedUriState.value
                if (rootUri != null) {
                    val root = DocumentFile.fromTreeUri(this, rootUri)
                    val newFile = root?.createFile("image/jpeg", "Scan_${System.currentTimeMillis()}.jpg")
                    if (newFile != null) {
                        contentResolver.openInputStream(uri)?.use { input ->
                            contentResolver.openOutputStream(newFile.uri)?.use { output ->
                                input.copyTo(output)
                            }
                        }
                        Toast.makeText(this, "Document saved to node", Toast.LENGTH_SHORT).show()
                    }
                }
                contentResolver.delete(uri, null, null)
            }
        }
    }

    private val scanQrLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents ?: return@registerForActivityResult
        val target = JoinLinkContract.parseQr(contents, appLinkHost())
        if (target == null) {
            Toast.makeText(this, "Unsupported or invalid node QR code", Toast.LENGTH_LONG).show()
        } else {
            showJoinTarget(target)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TransferManager.attachJournal(FileTransferJournal(filesDir))
        UploadNotificationManager(this)
        DebugEventLogger.log("APP_ACTIVITY_CREATE version=${BuildConfig.VERSION_NAME} code=${BuildConfig.VERSION_CODE} restored=${savedInstanceState != null}")
        preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        bindService(Intent(this, P2PClientService::class.java), remoteServiceConnection, Context.BIND_AUTO_CREATE)
        consumeIncomingIntent(intent)

        val uriStr = preferences.getString(PREF_SELECTED_URI, null)
        selectedUriState.value = uriStr?.let(Uri::parse)

        selectedUriState.value?.let { uri ->
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val root = DocumentFile.fromTreeUri(this@MainActivity, uri)
                    if (root != null && root.findFile("SecureVault") == null) {
                        root.createDirectory("SecureVault")
                    }
                } catch (e: Exception) {
                    android.util.Log.e("MainActivity", "Failed to create SecureVault", e)
                }
            }
        }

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

        val authPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        runCatching { NodeSecurity.prepare(authPrefs) }
            .onFailure {
                Log.e("MainActivity", "Authentication state needs recovery", it)
                DebugEventLogger.failure("OWNER_STATE_INIT", it)
            }
        ownerSetupRequiredState.value = !NodeSecurity.canServe(authPrefs)
        guestAccessEnabledState.value = authPrefs.getBoolean("guest_access_enabled", false)
        memoryModeState.value = authPrefs.getString("memory_mode", "Balanced") ?: "Balanced"
        
        // A persisted request is not proof that the service is still alive.
        // The service status flow is the only source for the current UI state.
        isNodeRunningState.value = ServerService.isServiceRunning
        
        startMetricsMonitoring()

        setContent {
            ESCTheme {
                TouchFirstDashboard(
                    isNodeRunning = isNodeRunningState.value,
                    isNodeStarting = isNodeStartingState.value,
                    nodeStatus = nativeNodeStatusState.value,
                    openTransfersRequest = transferOpenRequestState.longValue,
                    selectedUri = selectedUriState.value,
                    shareCode = shareCodeState.value,
                    relayBaseUrl = relayBaseUrlState.value,
                    tunnelStatus = tunnelStatusState.value,
                    cpu = healthCpuState.value,
                    memory = healthMemState.value,
                    ping = healthPingState.value,
                    io = healthIoState.value,
                    recentEvents = recentEventsState.toList(),
                    guestAccessEnabled = guestAccessEnabledState.value,
                    memoryMode = memoryModeState.value,
                    onToggleNode = { toggleNode() },
                    onSelectFolder = { selectFolder() },
                    onUpdateRelayBaseUrl = { updateRelayBaseUrl(it) },
                    onToggleGuestAccess = { toggleGuestAccess(it) },
                    onSetMemoryMode = { setMemoryMode(it) },
                    onResetPassword = { resetNodePassword() },
                    onShareInvite = { shareInviteForRole(it) },
                    onScanDocument = { scanDocument() },
                    onScanQr = { scanQRCode() },
                    onOpenBattery = { openBatterySettings() },
                    onOpenNotifications = { openNotificationSettings() },
                    remoteSnapshot = remoteSnapshotState.value,
                    onConnectRemote = { nodeId, relayUrl, username, password -> connectRemoteClient(nodeId, relayUrl, username, password) },
                    onDisconnectRemote = { disconnectRemoteClient() },
                    onRefreshRemoteFiles = { refreshRemoteFiles() }
                )
                if (ownerSetupRequiredState.value && !ownerResetConfirmationState.value) {
                    var setupUsername by remember { mutableStateOf(NodeSecurity.getStoredUsername(authPrefs).orEmpty()) }
                    var setupPassword by remember { mutableStateOf("") }
                    AlertDialog(
                        onDismissRequest = {},
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Large),
                        containerColor = com.pratham.cloudstorage.ui.theme.Surface,
                        title = {
                            Text(
                                if (NodeSecurity.hasAccount(authPrefs)) "Sign in to Your Cloud" else "Create Cloud Password",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = com.pratham.cloudstorage.ui.theme.Ink
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Create a username and password to protect your files before starting your cloud.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = com.pratham.cloudstorage.ui.theme.InkSecondary
                                )
                                OutlinedTextField(
                                    value = setupUsername,
                                    onValueChange = { setupUsername = it },
                                    label = { Text("Username") },
                                    singleLine = true,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Medium),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = setupPassword,
                                    onValueChange = { setupPassword = it },
                                    label = { Text(if (NodeSecurity.hasAccount(authPrefs)) "Password" else "Password (12+ characters)") },
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Medium),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    runCatching { NodeSecurity.establishLocalOwner(authPrefs, setupUsername, setupPassword) }
                                        .onSuccess {
                                            ownerSetupRequiredState.value = false
                                            setupPassword = ""
                                            Toast.makeText(this@MainActivity, "Password set successfully", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure { Toast.makeText(this@MainActivity, it.message ?: "Could not set password", Toast.LENGTH_LONG).show() }
                                },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Medium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = com.pratham.cloudstorage.ui.theme.Midnight,
                                    contentColor = Color.White
                                )
                            ) { Text("Save & Continue") }
                        },
                        dismissButton = {
                            TextButton(onClick = { resetNodePassword() }) {
                                Text("Reset password", color = com.pratham.cloudstorage.ui.theme.InkSecondary)
                            }
                        }
                    )
                }
                if (ownerResetConfirmationState.value) {
                    AlertDialog(
                        onDismissRequest = { ownerResetConfirmationState.value = false },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Large),
                        containerColor = com.pratham.cloudstorage.ui.theme.Surface,
                        title = {
                            Text(
                                "Reset Cloud Password?",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = com.pratham.cloudstorage.ui.theme.Ink
                            )
                        },
                        text = {
                            Text(
                                "This turns off your cloud and signs out all connected devices. You will choose a new password on this phone. Your stored files and folders remain safe.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = com.pratham.cloudstorage.ui.theme.InkSecondary
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = { confirmOwnerReset() },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Medium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = com.pratham.cloudstorage.ui.theme.AlertRed,
                                    contentColor = Color.White
                                )
                            ) { Text("Reset Password") }
                        },
                        dismissButton = {
                            TextButton(onClick = { ownerResetConfirmationState.value = false }) {
                                Text("Cancel", color = com.pratham.cloudstorage.ui.theme.InkSecondary)
                            }
                        }
                    )
                }
                pendingJoinNodeState.value?.let { nodeId ->
                    AlertDialog(
                        onDismissRequest = {
                            pendingJoinNodeState.value = null
                            pendingJoinSourceState.value = null
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Large),
                        containerColor = com.pratham.cloudstorage.ui.theme.Surface,
                        title = {
                            Text(
                                "Connect to Cloud?",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = com.pratham.cloudstorage.ui.theme.Ink
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "A link opened this Connect Code address:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = com.pratham.cloudstorage.ui.theme.InkSecondary
                                )
                                Text(nodeId, fontWeight = FontWeight.Bold, color = com.pratham.cloudstorage.ui.theme.Midnight)
                                Text(
                                    "You will still sign in before accessing any files.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = com.pratham.cloudstorage.ui.theme.InkSecondary
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    pendingJoinNodeState.value = null
                                    pendingJoinSourceState.value = null
                                    val targetUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrlState.value, nodeId)
                                        ?: NodeUrlBuilder.buildRelayBrowserUrl(nodeId)
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
                                        .onFailure { Toast.makeText(this@MainActivity, "No browser can open this link", Toast.LENGTH_LONG).show() }
                                },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Medium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = com.pratham.cloudstorage.ui.theme.Midnight,
                                    contentColor = Color.White
                                )
                            ) { Text("Open Cloud") }
                        },
                        dismissButton = {
                            Row {
                                TextButton(onClick = { copyToClipboard(nodeId, "Connect Code copied") }) {
                                    Text("Copy Code", color = com.pratham.cloudstorage.ui.theme.Midnight)
                                }
                                TextButton(onClick = {
                                    pendingJoinNodeState.value = null
                                    pendingJoinSourceState.value = null
                                }) { Text("Cancel", color = com.pratham.cloudstorage.ui.theme.InkSecondary) }
                            }
                        }
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun MainScreen() {
        val scrollState = rememberScrollState()

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Easy Storage Cloud", style = MaterialTheme.typography.headlineSmall) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { toggleNode() }, containerColor = if (isNodeRunningState.value) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) {
                    Icon(if (isNodeRunningState.value) Icons.Filled.Close else Icons.Filled.PlayArrow, contentDescription = "Toggle Node")
                }
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(scrollState)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header Status Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Node Status", style = MaterialTheme.typography.titleLarge)
                            Badge(containerColor = if (isNodeRunningState.value) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error) {
                                Text(if (isNodeRunningState.value) "ONLINE" else "OFFLINE", modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                        }
                        Divider()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Tunnel", style = MaterialTheme.typography.bodyMedium)
                            Text(tunnelStatusState.value, fontWeight = FontWeight.Medium, color = if (tunnelStatusState.value == "Connected") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Share Code", style = MaterialTheme.typography.bodyMedium)
                            Text(shareCodeState.value, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                // Real-Time Metrics Grid
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("System Health", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricCard(title = "CPU", value = healthCpuState.value, modifier = Modifier.weight(1f))
                        MetricCard(title = "RAM", value = healthMemState.value, modifier = Modifier.weight(1f))
                        MetricCard(title = "Ping", value = healthPingState.value, modifier = Modifier.weight(1f))
                    }
                    MetricCard(title = "Network I/O", value = healthIoState.value, modifier = Modifier.fillMaxWidth())
                }

                // Live Activity Feed
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Live Activity", style = MaterialTheme.typography.titleLarge)
                            Icon(Icons.Filled.Notifications, contentDescription = "Live", tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (recentEventsState.isEmpty()) {
                            Text("No recent activity", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            recentEventsState.forEach { event ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(event.action.name.replace("_", " "), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                        Text(event.path.takeLast(30), style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(event.timestamp)), style = MaterialTheme.typography.labelSmall)
                                }
                                Divider(thickness = 0.5.dp)
                            }
                        }
                    }
                }

                // Configuration Section
                var configExpanded by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Settings & Configuration", style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = { configExpanded = !configExpanded }) {
                                Icon(if (configExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.Settings, contentDescription = "Expand")
                            }
                        }
                        if (configExpanded) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = relayBaseUrlState.value,
                                onValueChange = { relayBaseUrlState.value = it },
                                label = { Text("Relay Base URL") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(onClick = { updateRelayBaseUrl(relayBaseUrlState.value) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Update Relay URL")
                            }
                            
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("Guest Access")
                                Switch(checked = guestAccessEnabledState.value, onCheckedChange = { toggleGuestAccess(it) })
                            }

                            Text("Memory Mode:")
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                OutlinedButton(onClick = { setMemoryMode("Low") }, border = if (memoryModeState.value == "Low") ButtonDefaults.outlinedButtonBorder else null) { Text("Low") }
                                OutlinedButton(onClick = { setMemoryMode("Balanced") }, border = if (memoryModeState.value == "Balanced") ButtonDefaults.outlinedButtonBorder else null) { Text("Balanced") }
                                OutlinedButton(onClick = { setMemoryMode("High") }, border = if (memoryModeState.value == "High") ButtonDefaults.outlinedButtonBorder else null) { Text("High") }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = { selectFolder() }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (selectedUriState.value == null) "Select Storage Folder" else "Change Storage Folder")
                            }
                            Button(onClick = { resetNodePassword() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                                Text("Reset Node Password")
                            }
                        }
                    }
                }

                // Invites and Tools
                var toolsExpanded by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Invites & Tools", style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = { toolsExpanded = !toolsExpanded }) {
                                Icon(if (toolsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.Build, contentDescription = "Expand")
                            }
                        }
                        if (toolsExpanded) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Share Invites", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { shareInviteForRole(VaultRole.Viewer) }, modifier = Modifier.weight(1f)) { Text("Viewer") }
                                Button(onClick = { shareInviteForRole(VaultRole.Editor) }, modifier = Modifier.weight(1f)) { Text("Editor") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { shareInviteForRole(VaultRole.Manager) }, modifier = Modifier.weight(1f)) { Text("Manager") }
                                Button(onClick = { shareInviteForRole(VaultRole.Owner) }, modifier = Modifier.weight(1f)) { Text("Owner") }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("System Tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { scanDocument() }, modifier = Modifier.weight(1f)) { Text("Scan Doc") }
                                Button(onClick = { scanQRCode() }, modifier = Modifier.weight(1f)) { Text("Scan QR") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { openBatterySettings() }, modifier = Modifier.weight(1f)) { Text("Battery") }
                                OutlinedButton(onClick = { openNotificationSettings() }, modifier = Modifier.weight(1f)) { Text("Notifs") }
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(80.dp)) // Space for FAB
            }
        }
    }

    @Composable
    fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
            shape = MaterialTheme.shapes.large,
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }

    private fun startMetricsMonitoring() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ServerService.tunnelStatusFlow
                        .collect { status ->
                            if (status == TunnelStatus.Error && isNodeRunningState.value) {
                                val message = if (RelayDiagnostics.state.value.lastExceptionMessage == "missing_agent_challenge") {
                                    "Relay authentication did not complete. Open View logs for diagnostics."
                                } else {
                                    "Relay connection failed. Open View logs to copy or download diagnostics."
                                }
                                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                            }
                            tunnelStatusState.value = status.name
                        }
                }
                launch {
                    UploadNotificationManager.nodeStatus.collect { status ->
                        nativeNodeStatusState.value = status
                        isNodeStartingState.value = status == NodeStatus.STARTING || status == NodeStatus.STOPPING
                        isNodeRunningState.value = status == NodeStatus.ACTIVE
                        when (status) {
                            NodeStatus.ACTIVE -> preferences.edit().putBoolean("node_was_running", true).apply()
                            NodeStatus.STOPPED, NodeStatus.ERROR -> preferences.edit().putBoolean("node_was_running", false).apply()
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
                launch {
                    P2PClientService.remoteSnapshot.collect { snapshot ->
                        remoteSnapshotState.value = snapshot
                    }
                }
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
                    healthMemState.value = usedMemMb?.let { "$it MiB" } ?: "Unavailable"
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

    private fun isUriPermissionValid(uri: Uri): Boolean {
        return try {
            contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
        } catch (e: Exception) {
            false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIncomingIntent(intent)
    }

    override fun onDestroy() {
        runCatching { unbindService(remoteServiceConnection) }
        remoteClientService = null
        super.onDestroy()
    }

    private fun appLinkHost(): String = BuildConfig.APP_LINK_HOST.trim().ifBlank { "invite.easystoragecloud.app" }

    private fun connectRemoteClient(nodeId: String, relayUrl: String, username: String, password: String) {
        val config = runCatching { RemoteClientContract.create(nodeId, relayUrl, username, password) }
            .getOrElse {
                Toast.makeText(this, it.message ?: "Remote connection details are invalid", Toast.LENGTH_LONG).show()
                return
            }
        val intent = Intent(this, P2PClientService::class.java).apply {
            action = P2PClientService.ACTION_CONNECT_REMOTE
            putExtra(P2PClientService.EXTRA_REMOTE_NODE_ID, config.nodeId)
            putExtra(P2PClientService.EXTRA_REMOTE_RELAY_URL, config.relayBaseUrl)
            putExtra(P2PClientService.EXTRA_REMOTE_USERNAME, config.username)
            putExtra(P2PClientService.EXTRA_REMOTE_PASSWORD, config.password)
        }
        runCatching { ContextCompat.startForegroundService(this, intent) }
            .onFailure { Toast.makeText(this, "Could not start remote client service", Toast.LENGTH_LONG).show() }
    }

    private fun disconnectRemoteClient() {
        remoteClientService?.stopClient()
            ?: stopService(Intent(this, P2PClientService::class.java).setAction(P2PClientService.ACTION_DISCONNECT_REMOTE))
    }

    private fun refreshRemoteFiles() {
        remoteClientService?.refreshRemoteFiles()
            ?: Toast.makeText(this, "Remote client service is unavailable", Toast.LENGTH_LONG).show()
    }

    private fun showJoinTarget(target: JoinLinkContract.Target) {
        pendingJoinNodeState.value = target.nodeId
        pendingJoinSourceState.value = target.source
    }

    private fun consumeIncomingIntent(intent: Intent?) {
        consumeTransferIntent(intent)
        if (intent?.action != Intent.ACTION_VIEW) return
        val raw = intent.dataString?.trim().orEmpty()
        if (raw.isBlank()) return
        val target = JoinLinkContract.parseUri(raw, appLinkHost())
        if (target == null) {
            Toast.makeText(this, "Invalid node join link", Toast.LENGTH_LONG).show()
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

    private fun toggleNode() {
        DebugEventLogger.log("UI_NODE_TOGGLE requested=${if (isNodeRunningState.value) "stop" else "start"}")
        if (isNodeStartingState.value) {
            Toast.makeText(this, "Node state is changing; wait for it to finish", Toast.LENGTH_SHORT).show()
            return
        }
        if (shareCodeState.value.isBlank()) {
            DebugEventLogger.log("UI_NODE_START_BLOCKED identity_unavailable")
            Toast.makeText(this, "Secure node identity is unavailable", Toast.LENGTH_LONG).show()
            return
        }
        if (selectedUriState.value == null) {
            DebugEventLogger.log("UI_NODE_START_BLOCKED no_storage_selected")
            Toast.makeText(this, "Please select a storage folder first", Toast.LENGTH_SHORT).show()
            return
        }

        if (isNodeRunningState.value) {
            val stopIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_STOP_SERVER
            }
            startService(stopIntent)
            preferences.edit().putBoolean("node_was_running", false).apply()
        } else {
            if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED notifications_disabled")
                Toast.makeText(this, "Enable notifications before starting the node", Toast.LENGTH_LONG).show()
                openNotificationSettings()
                return
            }
            if (!NodeSecurity.canServe(getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE))) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED owner_not_ready")
                ownerSetupRequiredState.value = true
                Toast.makeText(this, "Establish the owner locally before starting the node", Toast.LENGTH_LONG).show()
                return
            }
            val uri = selectedUriState.value
            if (uri == null || !isUriPermissionValid(uri)) {
                DebugEventLogger.log("UI_NODE_START_BLOCKED storage_grant_revoked")
                Toast.makeText(this, "Storage folder permission has been revoked. Please select the folder again.", Toast.LENGTH_LONG).show()
                selectedUriState.value = null
                return
            }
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
                DebugEventLogger.failure("UI_START_FOREGROUND_SERVICE", error)
                Toast.makeText(this, "Could not start node. Open View logs for diagnostics.", Toast.LENGTH_LONG).show()
                return
            }
        }
    }

    private fun generateAndPersistShareCode(): String {
        val newCode = generateShareCode()
        preferences.edit().putString(PREF_SHARE_CODE, newCode).apply()
        return newCode
    }

    private fun shareInviteForRole(role: VaultRole) {
        val invite = ServerService.createInvite(role, this)
        val inviteUrl = NodeUrlBuilder.buildRoleInviteUrl(relayBaseUrlState.value, shareCodeState.value, invite.code)
        val shareText = buildString {
            appendLine("Easy Storage Cloud vault invite")
            appendLine()
            appendLine("Role: ${role.roleName}")
            appendLine("Invite link: $inviteUrl")
            appendLine()
            append("This link expires in 24 hours.")
        }
        copyToClipboard(inviteUrl, "${role.roleName.lowercase().replaceFirstChar { it.uppercase() }} invite link copied")
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Easy Storage Cloud Invite")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        startActivity(Intent.createChooser(sendIntent, "Share App Invite"))
    }

    private fun copyToClipboard(value: String, toastText: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("value", value))
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun updateRelayBaseUrl(url: String) {
        val sanitized = sanitizeUrl(url)
        if (sanitized.isBlank() || !isAllowedRelayBaseUrl(sanitized)) {
            Toast.makeText(this, "Use HTTPS for a relay endpoint; HTTP is limited to local development", Toast.LENGTH_LONG).show()
            return
        }
        relayBaseUrlState.value = sanitized
        preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrlState.value).apply()
        Toast.makeText(this, "Relay Endpoint Updated", Toast.LENGTH_SHORT).show()
    }

    private fun scanDocument() {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "TempScan.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        tempCameraUri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)

        val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, tempCameraUri)
        }
        scanDocumentLauncher.launch(intent)
    }

    private fun scanQRCode() {
        val options = ScanOptions()
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        options.setPrompt("Scan to authenticate local device")
        options.setCameraId(0)
        options.setBeepEnabled(false)
        options.setBarcodeImageEnabled(true)
        scanQrLauncher.launch(options)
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
                e2.printStackTrace()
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
            e.printStackTrace()
        }
    }

    private fun resetNodePassword() {
        ownerResetConfirmationState.value = true
    }

    private fun confirmOwnerReset() {
        ownerResetConfirmationState.value = false
        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        // Do not trust the preference-driven UI flag to decide whether a service exists.
        stopService(Intent(this, ServerService::class.java))
        isNodeRunningState.value = false
        preferences.edit().putBoolean("node_was_running", false).apply()
        runCatching { NodeSecurity.resetLocalOwner(prefs) }
            .onSuccess {
                ownerSetupRequiredState.value = true
                guestAccessEnabledState.value = false
                Toast.makeText(this, "All owner sessions revoked; establish the owner locally", Toast.LENGTH_LONG).show()
            }
            .onFailure {
                ownerSetupRequiredState.value = !NodeSecurity.canServe(prefs)
                Toast.makeText(this, "Owner reset could not be saved. Keep the node stopped and retry local recovery.", Toast.LENGTH_LONG).show()
            }
    }

    private fun toggleGuestAccess(enabled: Boolean) {
        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean("guest_access_enabled", enabled).apply()
        guestAccessEnabledState.value = enabled
        Toast.makeText(
            this,
            if (enabled) "Guest Access Enabled" else "Guest Access Disabled",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun setMemoryMode(mode: String) {
        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("memory_mode", mode).apply()
        memoryModeState.value = mode
        Toast.makeText(this, "Memory Mode: $mode", Toast.LENGTH_SHORT).show()
    }

    companion object {
        internal const val PREFS_NAME = "cloud_storage_app"
        internal const val PREF_SELECTED_URI = "selected_uri"
        private const val PREF_SHARE_CODE = "share_code"
        internal const val PREF_RELAY_BASE_URL = "relay_base_url"
    }
}
