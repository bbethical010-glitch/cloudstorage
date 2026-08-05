package com.pratham.cloudstorage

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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.pratham.cloudstorage.ui.theme.VaultdropTheme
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
    private var isNodeRunningState = mutableStateOf(false)
    private var tunnelStatusState = mutableStateOf(TunnelStatus.Offline.name)
    
    private var healthCpuState = mutableStateOf("0%")
    private var healthMemState = mutableStateOf("0 MB")
    private var healthPingState = mutableStateOf("0 ms")
    private var healthIoState = mutableStateOf("Idle")

    private var guestAccessEnabledState = mutableStateOf(false)
    private var memoryModeState = mutableStateOf("Balanced")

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
        if (result.contents != null) {
            Toast.makeText(this, "Scanned: ${result.contents}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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

        shareCodeState.value = preferences.getString(PREF_SHARE_CODE, null) ?: generateAndPersistShareCode()

        val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        requestPermissionLauncher.launch(requiredPermissions)

        val savedRelayUrl = preferences.getString(PREF_RELAY_BASE_URL, null).orEmpty()
        if (savedRelayUrl.isBlank()) {
            relayBaseUrlState.value = sanitizeUrl(BuildConfig.RELAY_BASE_URL)
            preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrlState.value).apply()
        } else {
            relayBaseUrlState.value = sanitizeUrl(savedRelayUrl)
        }

        val authPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        guestAccessEnabledState.value = authPrefs.getBoolean("guest_access_enabled", false)
        memoryModeState.value = authPrefs.getString("memory_mode", "Balanced") ?: "Balanced"
        
        isNodeRunningState.value = preferences.getBoolean("node_was_running", false)
        
        startMetricsMonitoring()

        setContent {
            VaultdropTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }

    @Composable
    fun MainScreen() {
        val scrollState = rememberScrollState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Easy Storage Cloud - Native UI", style = MaterialTheme.typography.headlineMedium)

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Node Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Running: ${isNodeRunningState.value}")
                    Text("Tunnel: ${tunnelStatusState.value}")
                    Text("Share Code: ${shareCodeState.value}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("CPU: ${healthCpuState.value} | Mem: ${healthMemState.value}")
                    Text("Ping: ${healthPingState.value} | I/O: ${healthIoState.value}")
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Node Controls", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { selectFolder() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (selectedUriState.value == null) "Select Storage Folder" else "Change Storage Folder")
                    }
                    Button(onClick = { toggleNode() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isNodeRunningState.value) "Stop Node" else "Start Node")
                    }
                    Button(onClick = { resetNodePassword() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Reset Node Password")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Configuration", style = MaterialTheme.typography.titleMedium)
                    
                    OutlinedTextField(
                        value = relayBaseUrlState.value,
                        onValueChange = { relayBaseUrlState.value = it },
                        label = { Text("Relay Base URL") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = { updateRelayBaseUrl(relayBaseUrlState.value) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Update Relay URL")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text("Guest Access")
                        Switch(
                            checked = guestAccessEnabledState.value,
                            onCheckedChange = { toggleGuestAccess(it) }
                        )
                    }

                    Text("Memory Mode:")
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Button(onClick = { setMemoryMode("Low") }, enabled = memoryModeState.value != "Low") { Text("Low") }
                        Button(onClick = { setMemoryMode("Balanced") }, enabled = memoryModeState.value != "Balanced") { Text("Balanced") }
                        Button(onClick = { setMemoryMode("High") }, enabled = memoryModeState.value != "High") { Text("High") }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Share & Invites", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { shareInviteForRole(VaultRole.Viewer) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Share Viewer Invite")
                    }
                    Button(onClick = { shareInviteForRole(VaultRole.Editor) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Share Editor Invite")
                    }
                    Button(onClick = { shareInviteForRole(VaultRole.Manager) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Share Manager Invite")
                    }
                    Button(onClick = { shareInviteForRole(VaultRole.Owner) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Share Owner Invite")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tools", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { scanDocument() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Scan Document")
                    }
                    Button(onClick = { scanQRCode() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Scan QR Code")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("System Settings", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { openBatterySettings() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Battery Optimization")
                    }
                    Button(onClick = { openNotificationSettings() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Notification Settings")
                    }
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    private fun startMetricsMonitoring() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServerService.tunnelStatusFlow
                    .collect { status ->
                        if (status == TunnelStatus.Error && isNodeRunningState.value) {
                            Toast.makeText(this@MainActivity, "Relay Connection Error: Check Endpoint URL & Internet", Toast.LENGTH_LONG).show()
                        }
                        tunnelStatusState.value = status.name
                    }
            }
        }

        lifecycleScope.launch(Dispatchers.IO) {
            var lastAppRxBytes = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
            var lastAppTxBytes = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid())
            var lastSampleTime = android.os.SystemClock.elapsedRealtime()

            while (isActive) {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val memInfo = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                val usedMemMb = (memInfo.totalMem - memInfo.availMem) / (1024 * 1024)
                
                val cpuTime = android.os.Process.getElapsedCpuTime()
                val uptime = android.os.SystemClock.elapsedRealtime()
                val cpuPct = if (uptime > 0) ((cpuTime.toFloat() / uptime.toFloat()) * 10).toInt().coerceIn(1, 100) else 1
                
                val uid = android.os.Process.myUid()
                val currentRx = android.net.TrafficStats.getUidRxBytes(uid)
                val currentTx = android.net.TrafficStats.getUidTxBytes(uid)
                val now = android.os.SystemClock.elapsedRealtime()
                val timeDiffSec = (now - lastSampleTime) / 1000.0

                var ioString = "Idle"
                if (timeDiffSec > 0 && currentRx != android.net.TrafficStats.UNSUPPORTED.toLong()) {
                    val rxBps = ((currentRx - lastAppRxBytes) / timeDiffSec).toLong().coerceAtLeast(0L)
                    val txBps = ((currentTx - lastAppTxBytes) / timeDiffSec).toLong().coerceAtLeast(0L)
                    val totalBps = rxBps + txBps

                    val formattedRate = if (totalBps >= 1024 * 1024) {
                        String.format(java.util.Locale.US, "%.1f MB/s", totalBps / (1024.0 * 1024.0))
                    } else if (totalBps >= 1024) {
                        String.format(java.util.Locale.US, "%.1f KB/s", totalBps / 1024.0)
                    } else {
                        "$totalBps B/s"
                    }
                    ioString = if (totalBps > 1024) "Active ($formattedRate)" else "Idle"
                }
                lastAppRxBytes = currentRx
                lastAppTxBytes = currentTx
                lastSampleTime = now

                val measuredPing = ServerService.relayPingMsFlow.value
                val pingString = if (measuredPing != null && measuredPing > 0) {
                    "$measuredPing ms"
                } else if (tunnelStatusState.value == TunnelStatus.Connected.name) {
                    "Connected"
                } else {
                    "N/A"
                }

                withContext(Dispatchers.Main) {
                    healthMemState.value = "$usedMemMb MB"
                    healthCpuState.value = "$cpuPct%"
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

    private fun selectFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        }
        selectFolderLauncher.launch(intent)
    }

    private fun toggleNode() {
        if (selectedUriState.value == null) {
            Toast.makeText(this, "Please select a storage folder first", Toast.LENGTH_SHORT).show()
            return
        }

        if (isNodeRunningState.value) {
            val stopIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_STOP_SERVER
            }
            startService(stopIntent)
            isNodeRunningState.value = false
            preferences.edit().putBoolean("node_was_running", false).apply()
        } else {
            val uri = selectedUriState.value
            if (uri == null || !isUriPermissionValid(uri)) {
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
            ContextCompat.startForegroundService(this, startIntent)
            isNodeRunningState.value = true
            preferences.edit().putBoolean("node_was_running", true).apply()
            promptBatteryOptimization()
        }
    }

    private fun generateAndPersistShareCode(): String {
        val newCode = generateShareCode()
        preferences.edit().putString(PREF_SHARE_CODE, newCode).apply()
        return newCode
    }

    private fun shareInviteForRole(role: VaultRole) {
        val invite = ServerService.createInvite(role)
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
            putExtra(Intent.EXTRA_TEXT, shareText as String)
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
        if (sanitized.isBlank()) {
            Toast.makeText(this, "Endpoint cannot be empty", Toast.LENGTH_SHORT).show()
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

    private fun promptBatteryOptimization() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        } catch (e: Exception) {
            android.util.Log.e("NODE_DEBUG", "Battery optimization prompt failed", e)
        }
    }

    private fun openBatterySettings() {
        try {
            val intent = Intent().apply {
                action = android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallback = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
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
        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        Toast.makeText(this, "Node Password has been reset", Toast.LENGTH_SHORT).show()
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
        private const val PREFS_NAME = "cloud_storage_app"
        private const val PREF_SELECTED_URI = "selected_uri"
        private const val PREF_SHARE_CODE = "share_code"
        private const val PREF_RELAY_BASE_URL = "relay_base_url"
    }
}
