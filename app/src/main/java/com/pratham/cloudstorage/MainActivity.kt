package com.pratham.cloudstorage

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
import android.webkit.WebChromeClient
import android.webkit.ValueCallback
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.Manifest
import android.webkit.JavascriptInterface
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {

    private lateinit var preferences: SharedPreferences

    private lateinit var webView: WebView
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    private var selectedUri: Uri? = null
    private var shareCode = ""
    private var relayBaseUrl = ""
    private var isNodeRunning = false
    private var tunnelStatus = TunnelStatus.Offline.name
    private var isWebAppReady = false

    private lateinit var assetLoader: WebViewAssetLoader

    private var healthCpu = "0%"
    private var healthMem = "0 MB"
    private var healthPing = "0 ms"
    private var healthIo = "Idle"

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
                        Toast.makeText(this@MainActivity, "Cannot authorize root directory. Please select a specific sub-folder like Documents or Pictures.", Toast.LENGTH_LONG).show()
                        return@let
                    }

                    lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            val root = DocumentFile.fromTreeUri(this@MainActivity, uri)
                            if (root != null && root.findFile("SecureVault") == null) {
                                root.createDirectory("SecureVault")
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("MainActivity", "Failed to create SecureVault directory", e)
                        }
                    }

                    selectedUri = uri
                    preferences.edit().putString(PREF_SELECTED_URI, uri.toString()).apply()
                    updateWebState()
                }
            }
        }

    private var tempCameraUri: Uri? = null

    private val scanDocumentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            tempCameraUri?.let { uri ->
                val rootUri = selectedUri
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
                        updateWebState()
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

    private val filePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = fileChooserCallback
            fileChooserCallback = null

            if (callback == null) return@registerForActivityResult

            if (result.resultCode != Activity.RESULT_OK) {
                callback.onReceiveValue(null)
                return@registerForActivityResult
            }

            val uris = mutableListOf<Uri>()
            result.data?.data?.let { uris.add(it) }
            result.data?.clipData?.let { clipData ->
                for (index in 0 until clipData.itemCount) {
                    clipData.getItemAt(index)?.uri?.let { uris.add(it) }
                }
            }

            callback.onReceiveValue(uris.distinct().takeIf { it.isNotEmpty() }?.toTypedArray())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        selectedUri = preferences.getString(PREF_SELECTED_URI, null)?.let(Uri::parse)

        selectedUri?.let { uri ->
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val root = DocumentFile.fromTreeUri(this@MainActivity, uri)
                    if (root != null && root.findFile("SecureVault") == null) {
                        root.createDirectory("SecureVault")
                    }
                } catch (e: Exception) {
                    android.util.Log.e("MainActivity", "Failed to create SecureVault directory on startup", e)
                }
            }
        }

        shareCode = preferences.getString(PREF_SHARE_CODE, null) ?: generateAndPersistShareCode()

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
            relayBaseUrl = sanitizeUrl(BuildConfig.RELAY_BASE_URL)
            preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrl).apply()
        } else {
            relayBaseUrl = sanitizeUrl(savedRelayUrl)
        }

        assetLoader = WebViewAssetLoader.Builder()
            .setDomain("app.local.cloud")
            .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        setupWebView()
        webView.loadUrl("https://app.local.cloud/web/index.html")

        // Pure WebView wrapper — all UI is in the React app
        setContent {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Observe tunnel status changes
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServerService.tunnelStatusFlow
                    .debounce(1000L)
                    .distinctUntilChanged()
                    .collect { status ->
                        if (status == TunnelStatus.Error && isNodeRunning) {
                            Toast.makeText(this@MainActivity, "Relay Connection Error: Check Endpoint URL & Internet", Toast.LENGTH_LONG).show()
                        }
                        tunnelStatus = status.name
                        updateWebState()
                    }
            }
        }

        // Observe connected peers changes and update web state
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServerService.connectedPeersFlow
                    .collect {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            updateWebState()
                        }
                    }
            }
        }

        // Forward peer join/leave events to WebView as JS callbacks
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServerService.peerEventsFlow.collect { event ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (::webView.isInitialized) {
                            val eventJson = when (event) {
                                is PeerEvent.Joined -> org.json.JSONObject().apply {
                                    put("type", "joined")
                                    put("browserId", event.peer.browserId)
                                    put("displayName", event.peer.displayName)
                                }.toString()
                                is PeerEvent.Left -> org.json.JSONObject().apply {
                                    put("type", "left")
                                    put("browserId", event.browserId)
                                    put("displayName", event.displayName)
                                }.toString()
                            }
                            val escaped = eventJson.replace("\\", "\\\\").replace("'", "\\'")
                            webView.evaluateJavascript(
                                "if(window.onPeerEvent) window.onPeerEvent('$escaped');", null
                            )
                            // Also push the full updated peer list for real-time UI refresh
                            val peersJson = org.json.JSONArray()
                            ServerService.connectedPeersFlow.value.forEach { p ->
                                peersJson.put(org.json.JSONObject().apply {
                                    put("browserId", p.browserId)
                                    put("connectedAt", p.connectedAt)
                                    put("displayName", p.displayName)
                                    put("role", p.role ?: "viewer")
                                })
                            }
                            val peersEscaped = peersJson.toString().replace("\\", "\\\\").replace("'", "\\'")
                            webView.evaluateJavascript(
                                "if(window.onPeersUpdated) window.onPeersUpdated('$peersEscaped');", null
                            )
                        }
                    }
                }
            }
        }

        // Forward activity events (uploads, deletes, etc.) to WebView
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServerService.activityEventsFlow.collect { event ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (::webView.isInitialized) {
                            val eventJson = org.json.JSONObject().apply {
                                put("action", event.action)
                                put("fileName", event.fileName)
                                put("actor", event.actor)
                                put("timestamp", event.timestamp)
                                put("details", event.details)
                            }.toString()
                            val escaped = eventJson.replace("\\", "\\\\").replace("'", "\\'")
                            webView.evaluateJavascript(
                                "if(window.onActivityEvent) window.onActivityEvent('$escaped');", null
                            )
                        }
                    }
                }
            }
        }

        // Synchronize native theme changes back to the WebView React app
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                kotlinx.coroutines.flow.flow {
                    while (true) {
                        emit(VaultTheme.isDarkTheme)
                        kotlinx.coroutines.delay(1000)
                    }
                }.distinctUntilChanged()
                    .collect { isDark ->
                        if (::webView.isInitialized) {
                            val themeStr = if (isDark) "Dark" else "Light"
                            webView.evaluateJavascript(
                                "if(window.setAppTheme) window.setAppTheme('$themeStr');", null
                            )
                        }
                    }
            }
        }

        // Forward live transfer progress to WebView for dashboard progress card
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                UploadNotificationManager.cardState.collect { state ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (::webView.isInitialized) {
                            val json = when (state) {
                                is TransferCardState.Active -> org.json.JSONObject().apply {
                                    put("state", "active")
                                    put("fileName", state.fileName)
                                    put("progressPercent", state.progressPercent)
                                    put("bytesWritten", state.bytesWritten)
                                    put("totalBytes", state.totalBytes)
                                    put("speedBps", state.speedBytesPerSecond)
                                    put("activeCount", state.activeCount)
                                }.toString()
                                is TransferCardState.Extracting -> org.json.JSONObject().apply {
                                    put("state", "extracting")
                                    put("fileName", state.fileName)
                                    put("totalBytes", state.totalBytes)
                                }.toString()
                                is TransferCardState.Completing -> org.json.JSONObject().apply {
                                    put("state", "completing")
                                    put("fileName", state.fileName)
                                    put("totalBytes", state.totalBytes)
                                }.toString()
                                is TransferCardState.Idle -> org.json.JSONObject().apply {
                                    put("state", "idle")
                                }.toString()
                            }
                            val escaped = json.replace("\\", "\\\\").replace("'", "\\'")
                            webView.evaluateJavascript(
                                "if(window.onTransferProgress) window.onTransferProgress('$escaped');", null
                            )
                        }
                    }
                }
            }
        }

        // Health metrics polling loop
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var lastAppRxBytes = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
            var lastAppTxBytes = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid())
            var lastSampleTime = android.os.SystemClock.elapsedRealtime()

            while (isActive) {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val memInfo = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                val usedMemMb = (memInfo.totalMem - memInfo.availMem) / (1024 * 1024)
                healthMem = "$usedMemMb MB"

                val cpuTime = android.os.Process.getElapsedCpuTime()
                val uptime = android.os.SystemClock.elapsedRealtime()
                val cpuPct = if (uptime > 0) ((cpuTime.toFloat() / uptime.toFloat()) * 10).toInt().coerceIn(1, 100) else 1
                healthCpu = "$cpuPct%"

                val uid = android.os.Process.myUid()
                val currentRx = android.net.TrafficStats.getUidRxBytes(uid)
                val currentTx = android.net.TrafficStats.getUidTxBytes(uid)
                val now = android.os.SystemClock.elapsedRealtime()
                val timeDiffSec = (now - lastSampleTime) / 1000.0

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
                    healthIo = if (totalBps > 1024) "Active ($formattedRate)" else "Idle"
                } else {
                    healthIo = "Idle"
                }
                lastAppRxBytes = currentRx
                lastAppTxBytes = currentTx
                lastSampleTime = now

                val measuredPing = ServerService.relayPingMsFlow.value
                healthPing = if (measuredPing != null && measuredPing > 0) {
                    "$measuredPing ms"
                } else if (tunnelStatus == TunnelStatus.Connected.name) {
                    "Connected"
                } else {
                    "N/A"
                }

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    updateWebState()
                    UploadNotificationManager.updateMetrics(healthCpu, healthMem, healthPing, healthIo)
                }
                kotlinx.coroutines.delay(3000)
            }
        }
    }

    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        webView = WebView(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            settings.userAgentString = settings.userAgentString + " EasyStorageAndroid/1.0"
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE

            clearCache(true)

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                    consoleMessage?.let {
                        val msg = "JS Console: ${it.message()} -- From line ${it.lineNumber()} of ${it.sourceId()}"
                        android.util.Log.e("WebViewDebug", msg)
                    }
                    return true
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.fileChooserCallback?.onReceiveValue(null)
                    this@MainActivity.fileChooserCallback = filePathCallback

                    return try {
                        val chooserIntent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        filePickerLauncher.launch(chooserIntent)
                        true
                    } catch (e: Exception) {
                        this@MainActivity.fileChooserCallback = null
                        Toast.makeText(this@MainActivity, "Unable to open file picker", Toast.LENGTH_LONG).show()
                        false
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    android.util.Log.e("WebViewDebug", "Page loaded: $url")
                    isWebAppReady = true
                    updateWebState()
                }

                override fun onReceivedError(
                    view: WebView?,
                    errorCode: Int,
                    description: String?,
                    failingUrl: String?
                ) {
                    android.util.Log.e("WebViewDebug", "Error loading $failingUrl: $description")
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Load Error: $description", Toast.LENGTH_LONG).show()
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    if (request == null) return null
                    proxyLocalNodeRequest(request)?.let { return it }
                    return assetLoader.shouldInterceptRequest(request.url)
                }
            }
            addJavascriptInterface(WebAppInterface(), "Android")
        }
    }

    private fun proxyLocalNodeRequest(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        if (uri.host != "app.local.cloud" || !uri.path.orEmpty().startsWith("/api/")) return null
        if (!request.method.equals("GET", ignoreCase = true)) return null

        return try {
            val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
            val target = URL("http://127.0.0.1:$DEFAULT_PORT${uri.encodedPath}$query")
            val connection = (target.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 30000
                useCaches = false
                request.requestHeaders.forEach { (key, value) ->
                    if (!key.equals("Host", ignoreCase = true) && !key.equals("Origin", ignoreCase = true)) {
                        setRequestProperty(key, value)
                    }
                }
            }

            val statusCode = connection.responseCode
            val input = if (statusCode >= 400) {
                val errorBytes = connection.errorStream?.readBytes() ?: ByteArray(0)
                android.util.Log.e("WebViewDebug", "Local API returned $statusCode for ${request.url}. Body: ${String(errorBytes)}")
                ByteArrayInputStream(errorBytes)
            } else connection.inputStream
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapValues { (_, values) -> values.joinToString(",") }
                .toMutableMap()
            headers["Access-Control-Allow-Origin"] = "https://app.local.cloud"

            WebResourceResponse(
                connection.contentType?.substringBefore(";") ?: "application/json",
                connection.contentEncoding ?: "UTF-8",
                statusCode,
                connection.responseMessage ?: if (statusCode < 400) "OK" else "Error",
                headers,
                input ?: ByteArrayInputStream(ByteArray(0))
            )
        } catch (e: Exception) {
            android.util.Log.e("WebViewDebug", "Local API proxy failed for ${request.url}", e)
            WebResourceResponse(
                "application/json",
                "UTF-8",
                503,
                "Service Unavailable",
                mapOf("Access-Control-Allow-Origin" to "https://app.local.cloud"),
                ByteArrayInputStream("""{"error":"local_node_unavailable"}""".toByteArray())
            )
        }
    }

    inner class WebAppInterface {
        @JavascriptInterface
        fun onWebAppReady() {
            runOnUiThread { this@MainActivity.isWebAppReady = true }
        }

        @JavascriptInterface
        fun toggleTheme(isDark: Boolean) {
            runOnUiThread {
                VaultTheme.isDarkTheme = isDark
            }
        }

        @JavascriptInterface
        fun getInitialState(): String {
            val stats = resolveStorageStats(selectedUri ?: Uri.EMPTY)
            val state = JSONObject().apply {
                put("node", JSONObject().apply {
                    put("folderName", resolveFolderName(selectedUri ?: Uri.EMPTY))
                    put("shareCode", shareCode)
                    put("relayBaseUrl", relayBaseUrl)
                    put("publicUrl", NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode) ?: "")
                    put("isRunning", isNodeRunning)
                    put("tunnelConnected", tunnelStatus == TunnelStatus.Connected.name)
                    put("tunnelStatus", tunnelStatus)
                    put("health", JSONObject().apply {
                        put("cpu", healthCpu)
                        put("memory", healthMem)
                        put("ping", healthPing)
                        put("io", healthIo)
                    })
                    val peersArray = org.json.JSONArray()
                    ServerService.connectedPeersFlow.value.forEach { peer ->
                        peersArray.put(org.json.JSONObject().apply {
                            put("browserId", peer.browserId)
                            put("connectedAt", peer.connectedAt)
                            put("displayName", peer.displayName)
                        })
                    }
                    put("connectedPeers", peersArray)
                    val authPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                    put("guestAccessEnabled", authPrefs.getBoolean("guest_access_enabled", false))
                    put("memoryMode", authPrefs.getString("memory_mode", "Balanced"))
                })
                put("storage", JSONObject().apply {
                    put("usedBytes", stats.first)
                    put("totalBytes", stats.second)
                    put("freeBytes", if (stats.second > 0L) stats.second - stats.first else 0L)
                })
            }
            android.util.Log.e("API_DEBUG", "Emitted initial SSOT: $state")
            return state.toString()
        }

        @JavascriptInterface
        fun selectFolder() {
            runOnUiThread { this@MainActivity.selectFolder() }
        }

        @JavascriptInterface
        fun toggleNode() {
            runOnUiThread { this@MainActivity.toggleNode() }
        }

        @JavascriptInterface
        fun updateRelayBaseUrl(url: String) {
            runOnUiThread { this@MainActivity.updateRelayBaseUrl(url) }
        }

        @JavascriptInterface
        fun shareInvite() {
            runOnUiThread { this@MainActivity.shareInvite() }
        }

        @JavascriptInterface
        fun copyToClipboard(text: String, toast: String) {
            runOnUiThread { this@MainActivity.copyToClipboard(text, toast) }
        }

        @JavascriptInterface
        fun scanDocument() {
            runOnUiThread { this@MainActivity.scanDocument() }
        }

        @JavascriptInterface
        fun scanQRCode() {
            runOnUiThread { this@MainActivity.scanQRCode() }
        }

        @JavascriptInterface
        fun shareLink(text: String) {
            runOnUiThread {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Easy Storage Cloud")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(sendIntent, "Share Link"))
            }
        }

        @JavascriptInterface
        fun openBatterySettings() {
            runOnUiThread {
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
        }

        @JavascriptInterface
        fun openNotificationSettings() {
            runOnUiThread {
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
        }

        @JavascriptInterface
        fun resetNodePassword() {
            runOnUiThread {
                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                prefs.edit().clear().apply()
                android.widget.Toast.makeText(this@MainActivity, "Node Password has been reset", android.widget.Toast.LENGTH_SHORT).show()
                updateWebState()
            }
        }

        @JavascriptInterface
        fun toggleGuestAccess(enabled: Boolean) {
            runOnUiThread {
                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                prefs.edit().putBoolean("guest_access_enabled", enabled).apply()
                android.widget.Toast.makeText(
                    this@MainActivity,
                    if (enabled) "Guest Access Enabled" else "Guest Access Disabled",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                updateWebState()
            }
        }

        @JavascriptInterface
        fun setMemoryMode(mode: String) {
            runOnUiThread {
                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                prefs.edit().putString("memory_mode", mode).apply()
                android.widget.Toast.makeText(
                    this@MainActivity,
                    "Memory Mode: $mode",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                updateWebState()
            }
        }

        @JavascriptInterface
        fun changePeerRole(browserId: String, role: String) {
            runOnUiThread {
                val currentPeers = ServerService.connectedPeersFlow.value
                val peerIndex = currentPeers.indexOfFirst { it.browserId == browserId }
                if (peerIndex != -1 && PeerRole.isValid(role)) {
                    val updated = currentPeers[peerIndex].copy(role = role.lowercase())
                    val newList = currentPeers.toMutableList()
                    newList[peerIndex] = updated
                    ServerService.connectedPeersFlow.value = newList
                    ServerService.emitActivity("role_change", updated.displayName, "Admin", "Role changed to $role")
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "${updated.displayName} → ${role.replaceFirstChar { it.uppercase() }}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    updateWebState()
                }
            }
        }
    }

    private fun updateWebState() {
        android.util.Log.e("API_DEBUG", "updateWebState STARTED")
        if (!::webView.isInitialized) {
            android.util.Log.e("API_DEBUG", "webView not initialized, aborting")
            return
        }
        val uriToResolve = selectedUri ?: Uri.EMPTY
        val stats = resolveStorageStats(uriToResolve)

        val state = try {
            JSONObject().apply {
                put("node", JSONObject().apply {
                    put("folderName", resolveFolderName(selectedUri ?: Uri.EMPTY))
                    put("shareCode", shareCode)
                    put("relayBaseUrl", relayBaseUrl)
                    put("lanUrl", buildLocalAccessUrl() ?: "")
                    put("publicUrl", NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode) ?: "")
                    put("isRunning", isNodeRunning)
                    put("tunnelConnected", tunnelStatus == TunnelStatus.Connected.name)
                    put("tunnelStatus", tunnelStatus)
                    put("health", JSONObject().apply {
                        put("cpu", healthCpu)
                        put("memory", healthMem)
                        put("ping", healthPing)
                        put("io", healthIo)
                    })
                    val peersArray = org.json.JSONArray()
                    ServerService.connectedPeersFlow.value.forEach { peer ->
                        peersArray.put(org.json.JSONObject().apply {
                            put("browserId", peer.browserId)
                            put("connectedAt", peer.connectedAt)
                            put("displayName", peer.displayName)
                            put("role", peer.role)
                        })
                    }
                    put("connectedPeers", peersArray)
                    val authPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                    put("guestAccessEnabled", authPrefs.getBoolean("guest_access_enabled", false))
                })
                put("storage", JSONObject().apply {
                    put("usedBytes", stats.first)
                    put("totalBytes", stats.second)
                    put("freeBytes", if (stats.second > 0L) stats.second - stats.first else 0L)
                })
            }
        } catch (e: Exception) {
            android.util.Log.e("API_DEBUG", "Failed to build JSON: ${e.message}")
            return
        }
        webView.post {
            val escapedJson = state.toString()
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            webView.evaluateJavascript("if(window.updateWebState) window.updateWebState('$escapedJson');", null)
        }
    }

    private fun resolveStorageStats(uri: Uri): Triple<Long, Long, Int> {
        if (uri == Uri.EMPTY) return Triple(0L, 0L, 0)
        return try {
            var capacityBytes = 0L
            var availableBytes = 0L

            if (uri.scheme == "file" && uri.path != null) {
                val stat = android.os.StatFs(uri.path!!)
                val blockSize = stat.blockSizeLong
                val totalBlocks = stat.blockCountLong
                val availableBlocks = stat.availableBlocksLong
                capacityBytes = totalBlocks * blockSize
                availableBytes = availableBlocks * blockSize
            } else {
                val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
                val uuidStr = docId?.substringBefore(":") ?: "primary"

                try {
                    val statsManager = getSystemService(Context.STORAGE_STATS_SERVICE) as android.app.usage.StorageStatsManager
                    val uuidObj = if (uuidStr.equals("primary", ignoreCase = true)) {
                        android.os.storage.StorageManager.UUID_DEFAULT
                    } else {
                        java.util.UUID.fromString(uuidStr)
                    }
                    capacityBytes = statsManager.getTotalBytes(uuidObj)
                    availableBytes = statsManager.getFreeBytes(uuidObj)
                } catch (e: Exception) {
                    try {
                        val storageManager = getSystemService(Context.STORAGE_SERVICE) as android.os.storage.StorageManager
                        var targetDir: java.io.File? = null
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            for (volume in storageManager.storageVolumes) {
                                val volUuid = volume.uuid
                                if (volUuid != null && volUuid.equals(uuidStr, ignoreCase = true)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        targetDir = volume.directory
                                        break
                                    }
                                } else if (volUuid == null && uuidStr.equals("primary", ignoreCase = true)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        targetDir = volume.directory
                                        break
                                    }
                                }
                            }
                        }
                        if (targetDir != null) {
                            val stat = android.os.StatFs(targetDir.absolutePath)
                            availableBytes = stat.availableBlocksLong * stat.blockSizeLong
                            capacityBytes = stat.blockCountLong * stat.blockSizeLong
                        }
                    } catch (fallbackEx: Exception) {
                        // Total failure
                    }
                }
            }

            if (capacityBytes <= 0L) {
                val internalStats = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                capacityBytes = internalStats.blockCountLong * internalStats.blockSizeLong
                availableBytes = internalStats.availableBlocksLong * internalStats.blockSizeLong
            }

            val used = capacityBytes - availableBytes
            val percent = if (capacityBytes > 0L) ((used.toDouble() / capacityBytes.toDouble()) * 100).toInt() else 0
            Triple(used, capacityBytes, percent)
        } catch (e: Exception) {
            Triple(0L, 0L, 0)
        }
    }

    private fun resolveFolderName(uri: Uri): String? {
        if (uri == Uri.EMPTY) return null
        return try {
            DocumentFile.fromTreeUri(this, uri)?.name
        } catch (e: Exception) {
            null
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
        if (selectedUri == null) {
            Toast.makeText(this, "Please select a storage folder first", Toast.LENGTH_SHORT).show()
            return
        }

        if (isNodeRunning) {
            android.util.Log.e("NODE_DEBUG", "Shutting down the engine...")
            val stopIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_STOP_SERVER
            }
            startService(stopIntent)
            isNodeRunning = false
            preferences.edit().putBoolean("node_was_running", false).apply()
        } else {
            val uri = selectedUri
            if (uri == null || !isUriPermissionValid(uri)) {
                Toast.makeText(this, "Storage folder permission has been revoked. Please select the folder again.", Toast.LENGTH_LONG).show()
                selectedUri = null
                return
            }
            android.util.Log.e("NODE_DEBUG", "Launching the engine on relay: $relayBaseUrl")
            val startIntent = Intent(this, ServerService::class.java).apply {
                action = ServerService.ACTION_START_SERVER
                putExtra(ServerService.EXTRA_URI, uri.toString())
                putExtra(ServerService.EXTRA_SHARE_CODE, shareCode)
                putExtra(ServerService.EXTRA_RELAY_BASE_URL, relayBaseUrl)
            }
            ContextCompat.startForegroundService(this, startIntent)
            isNodeRunning = true
            preferences.edit().putBoolean("node_was_running", true).apply()
            promptBatteryOptimization()
        }
        updateWebState()
    }

    private fun generateAndPersistShareCode(): String {
        val newCode = generateShareCode()
        preferences.edit().putString(PREF_SHARE_CODE, newCode).apply()
        return newCode
    }

    private fun shareInvite() {
        val invite = ServerService.createInvite(VaultRole.Viewer)
        val inviteUrl = NodeUrlBuilder.buildRoleInviteUrl(relayBaseUrl, shareCode, invite.code)
        val shareText = buildString {
            appendLine("Easy Storage Cloud vault invite")
            appendLine()
            appendLine("Role: ${VaultRole.Viewer.roleName}")
            appendLine("Invite link: $inviteUrl")
            appendLine()
            append("This link expires in 24 hours.")
        }
        copyToClipboard(inviteUrl, "Invite link copied")
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Easy Storage Cloud Invite")
            putExtra(Intent.EXTRA_TEXT, shareText as String)
        }
        startActivity(Intent.createChooser(sendIntent, "Share App Invite"))
    }

    private fun shareInviteForRole(role: VaultRole) {
        val invite = ServerService.createInvite(role)
        val inviteUrl = NodeUrlBuilder.buildRoleInviteUrl(relayBaseUrl, shareCode, invite.code)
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

    fun updateRelayBaseUrl(url: String) {
        val sanitized = sanitizeUrl(url)
        if (sanitized.isBlank()) {
            Toast.makeText(this, "Endpoint cannot be empty", Toast.LENGTH_SHORT).show()
            return
        }
        relayBaseUrl = sanitized
        preferences.edit().putString(PREF_RELAY_BASE_URL, relayBaseUrl).apply()
        Toast.makeText(this, "Relay Endpoint Updated", Toast.LENGTH_SHORT).show()
        updateWebState()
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

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    companion object {
        private const val PREFS_NAME = "cloud_storage_app"
        private const val PREF_SELECTED_URI = "selected_uri"
        private const val PREF_SHARE_CODE = "share_code"
        private const val PREF_RELAY_BASE_URL = "relay_base_url"
    }
}
