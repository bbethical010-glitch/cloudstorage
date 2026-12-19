package com.pratham.cloudstorage

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import java.io.File

private const val TAG = "P2PClientService"
private const val CHANNEL_ID = "P2PClientChannel"
private const val NOTIFICATION_ID = 101

/**
 * Service to manage outbound P2P client connections and background downloads.
 */
class P2PClientService : Service(), DownloadListener, RemoteNodeClient.UploadListener {

    companion object {
        const val ACTION_CONNECT_REMOTE = "com.pratham.cloudstorage.action.CONNECT_REMOTE"
        const val ACTION_DISCONNECT_REMOTE = "com.pratham.cloudstorage.action.DISCONNECT_REMOTE"
        const val EXTRA_REMOTE_NODE_ID = "EXTRA_REMOTE_NODE_ID"
        const val EXTRA_REMOTE_RELAY_URL = "EXTRA_REMOTE_RELAY_URL"
        const val EXTRA_REMOTE_USERNAME = "EXTRA_REMOTE_USERNAME"
        const val EXTRA_REMOTE_PASSWORD = "EXTRA_REMOTE_PASSWORD"

        @Volatile
        private var instance: P2PClientService? = null
        fun getInstance(): P2PClientService? = instance

        private val _remoteSnapshot = MutableStateFlow(RemoteClientSnapshot())
        val remoteSnapshot = _remoteSnapshot.asStateFlow()
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    
    private var client: RemoteNodeClient? = null
    private var clientObservation: Job? = null
    private var remoteOperation: Job? = null
    private val _clientFlow = MutableStateFlow<RemoteNodeClient?>(null)
    val clientFlow = _clientFlow.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress = _downloadProgress.asStateFlow()
    
    private val _uploadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val uploadProgress = _uploadProgress.asStateFlow()

    private val _completedDownloads = MutableStateFlow<List<CompletedDownload>>(emptyList())
    val completedDownloads = _completedDownloads.asStateFlow()

    private val totalBytesMap = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val fileNameMap = java.util.concurrent.ConcurrentHashMap<String, String>()

    inner class LocalBinder : Binder() {
        fun getService(): P2PClientService = this@P2PClientService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT_REMOTE -> {
                val nodeId = intent.getStringExtra(EXTRA_REMOTE_NODE_ID).orEmpty()
                val relayUrl = intent.getStringExtra(EXTRA_REMOTE_RELAY_URL).orEmpty()
                val username = intent.getStringExtra(EXTRA_REMOTE_USERNAME).orEmpty()
                val password = intent.getStringExtra(EXTRA_REMOTE_PASSWORD).orEmpty()
                intent.removeExtra(EXTRA_REMOTE_PASSWORD)
                runCatching {
                    showForegroundNotification("Starting remote access")
                    startClient(nodeId, relayUrl, username, password)
                }
                    .onFailure { error ->
                        stopClient()
                        _remoteSnapshot.value = RemoteClientSnapshot(
                            status = RemoteConnectionStatus.ERROR,
                            error = error.message ?: "Remote connection configuration is invalid"
                        )
                    }
            }
            ACTION_DISCONNECT_REMOTE -> stopClient()
            else -> stopClient()
        }
        // A killed client has no safe way to reconstruct its remote node,
        // credentials or transfer state from a stale Intent.
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        installAndroidNodeLog()
        TransferManager.attachJournal(FileTransferJournal(filesDir))
        UploadNotificationManager(this)
        instance = this
        createNotificationChannel()
    }

    /**
     * Starts a P2P client connection for a specific share code.
     */
    fun startClient(shareCode: String, relayUrl: String, username: String, password: String) {
        val config = RemoteClientContract.create(shareCode, relayUrl, username, password)
        check(NotificationManagerCompat.from(this).areNotificationsEnabled()) { "Enable notifications before remote access" }
        stopClient(stopService = false)
        showForegroundNotification("Connecting to remote node")
        if (client != null) {
            client?.disconnect()
        }
        clientObservation?.cancel()

        client = RemoteNodeClient(this, config.relayBaseUrl, config.nodeId, config.username, config.password, this).also {
            it.uploadListener = this
            it.connect()
            _clientFlow.value = it
            clientObservation = scope.launch {
                val state = combine(it.connectionStatus, it.error, it.remoteFiles, it.remotePath, it.remoteLoading) { status, error, files, path, loading ->
                    RemoteClientSnapshot(status, error, files, path, loading, false)
                }
                combine(state, it.remoteLoaded) { snapshot, loaded -> snapshot.copy(loaded = loaded) }
                    .collect { snapshot -> _remoteSnapshot.value = snapshot }
            }
        }

        showForegroundNotification("Connecting to ${config.nodeId.take(12)}...")
    }

    /**
     * Disconnects the current client.
     */
    fun stopClient(stopService: Boolean = true) {
        clientObservation?.cancel()
        remoteOperation?.cancel()
        clientObservation = null
        client?.disconnect()
        client = null
        _clientFlow.value = null
        _remoteSnapshot.value = RemoteClientSnapshot()
        TransferManager.interrupt(TransferSource.WEBRTC)
        fileNameMap.clear(); totalBytesMap.clear()
        _downloadProgress.value = emptyMap(); _uploadProgress.value = emptyMap()
        stopForeground(true)
        releaseWakeLock()
        if (stopService) stopSelf()
    }

    fun refreshRemoteFiles(path: String = "") {
        val remote = client ?: return
        remoteOperation?.cancel()
        remoteOperation = scope.launch {
            runCatching { remote.listFiles(path) }
                .onFailure { error ->
                    _remoteSnapshot.value = _remoteSnapshot.value.copy(error = error.message ?: "Remote file listing failed")
                }
        }
    }

    fun cancelUpload(transferId: String) {
        TransferManager.requestCancellation(transferId)
    }

    private fun showForegroundNotification(text: String, progress: Int = -1) {
        val notification = createNotification(text, progress)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: RuntimeException) {
            // e.g. dataSync time limit exhausted (Android 15+) or a background start: never crash.
            DebugEventLogger.failure("P2P_FOREGROUND_START", error)
            stopSelf()
        }
    }

    private fun updateNotification(text: String, progress: Int = -1) {
        val active = TransferManager.getActiveTransfers().filter { it.source == TransferSource.WEBRTC }
        val notification = if (active.isEmpty()) createNotification(text, -1)
            else createNotification("${active.size} remote transfer(s) active — see Transfers", -1)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotification(text: String, progress: Int): Notification {
        val open = android.app.PendingIntent.getActivity(this, 101, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val stop = android.app.PendingIntent.getService(this, 101, Intent(this, P2PClientService::class.java).setAction(ACTION_DISCONNECT_REMOTE), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_weather_busy)
            .setContentTitle("Another phone")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disconnect", stop)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        
        if (progress in 0..100) {
            builder.setProgress(100, progress, false)
        }
        
        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Enablit::P2PClientWakeLock")
            wakeLock?.acquire(30 * 60 * 1000L) // 30 min max for a single file
            Log.i(TAG, "WakeLock acquired")
        }
    }

    private fun releaseWakeLock() {
        if (fileNameMap.isNotEmpty()) return
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
            Log.i(TAG, "WakeLock released")
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Another phone", NotificationManager.IMPORTANCE_LOW)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    // --- DownloadListener Implementation ---

    override fun onDownloadStarted(requestId: String, fileName: String, totalBytes: Long) {
        totalBytesMap[requestId] = totalBytes
        fileNameMap[requestId] = fileName
        acquireWakeLock()
        TransferManager.startTransfer(requestId, fileName, totalBytes, isDownload = true, source = TransferSource.WEBRTC)
        updateNotification("Downloading $fileName...", 0)
    }

    override fun onDownloadProgress(requestId: String, downloadedBytes: Long) {
        val total = totalBytesMap[requestId] ?: -1L
        TransferManager.updateProgress(requestId, downloadedBytes)
        if (total > 0) {
            val progress = downloadedBytes.toFloat() / total.toFloat()
            _downloadProgress.update { it + (requestId to progress) }
            
            // Throttle notification updates to prevent system lag
            if (downloadedBytes % (1024 * 512) == 0L) {
                updateNotification("Downloading...", (progress * 100).toInt())
            }
        }
    }

    override fun onDownloadCompleted(requestId: String, file: File, expectedSha256: String?) {
        val totalBytes = totalBytesMap[requestId] ?: file.length()
        val originalName = fileNameMap[requestId] ?: file.name
        TransferManager.phase(requestId, TransferStatus.VERIFYING)
        val finalFile = try { persistNativeDownload(file, File(filesDir, "downloads"), totalBytes) }
            catch (_: Exception) { onDownloadFailed(requestId, "Download could not be saved and verified"); return }
        val actualBytes = finalFile.length()
        val actualHash = try { sha256File(finalFile) }
        catch (_: Exception) { onDownloadFailed(requestId, "Download hash could not be verified"); return }
        totalBytesMap.remove(requestId); fileNameMap.remove(requestId)
        _downloadProgress.update { it - requestId }
        TransferManager.completeTransferVerified(requestId, 200, actualBytes, actualHash, expectedSha256)
        val completedStatus = TransferManager.snapshot.value.items.singleOrNull { it.id == requestId }?.status
        if (completedStatus != TransferStatus.COMPLETED) {
            finalFile.delete()
            onDownloadFailed(requestId, "Downloaded bytes failed integrity verification")
            return
        }
        val completed = CompletedDownload(
            requestId = requestId,
            name = originalName,
            remotePath = "",
            localFile = finalFile,
            size = actualBytes
        )
        _completedDownloads.update { listOf(completed) + it.take(19) }

        updateNotification("Downloaded: $originalName")

        if (client?.getActiveStreamCount() == 0) {
            scope.launch {
                delay(5000)
                if (client?.getActiveStreamCount() == 0) {
                    releaseWakeLock()
                }
            }
        }
    }

    override fun onDownloadFailed(requestId: String, error: String) {
        totalBytesMap.remove(requestId)
        fileNameMap.remove(requestId)
        _downloadProgress.update { it - requestId }
        val requested = TransferManager.snapshot.value.items.singleOrNull { it.id == requestId }?.status == TransferStatus.CANCEL_REQUESTED
        TransferManager.finish(requestId, if (requested || error.equals("Cancelled by user", true)) TransferStatus.CANCELLED else TransferStatus.FAILED)
        updateNotification("Download failed: $error")
        if (client?.getActiveStreamCount() == 0) {
            releaseWakeLock()
        }
    }

    override fun onUploadStarted(transferId: String, fileName: String, totalBytes: Long, expectedSha256: String?) {
        acquireWakeLock()
        totalBytesMap[transferId] = totalBytes
        fileNameMap[transferId] = fileName
        _uploadProgress.update { it + (transferId to 0f) }
        TransferManager.startTransfer(transferId, fileName, totalBytes, isDownload = false, source = TransferSource.WEBRTC,
            cancel = { (client ?: error("Remote client unavailable")).cancelUpload(transferId) })
        TransferManager.setExpectedHash(transferId, expectedSha256)
        showForegroundNotification("Uploading $fileName...", 0)
    }

    override fun onUploadProgress(transferId: String, uploadedBytes: Long) {
        val totalBytes = totalBytesMap[transferId] ?: return
        val progress = if (totalBytes > 0) uploadedBytes.toFloat() / totalBytes else 0f
        _uploadProgress.update { it + (transferId to progress) }
        TransferManager.updateProgress(transferId, uploadedBytes)

        if (uploadedBytes % (1024 * 512) == 0L) {
            updateNotification("Uploading...", (progress * 100).toInt())
        }
    }

    override fun onUploadCompleted(transferId: String, actualBytes: Long?, actualSha256: String?) {
        val fileName = fileNameMap.remove(transferId) ?: "File"
        totalBytesMap.remove(transferId)
        _uploadProgress.update { it - transferId }
        val expected = TransferManager.snapshot.value.items.singleOrNull { it.id == transferId }?.totalBytes ?: -1L
        TransferManager.completeTransferVerified(transferId, 200, actualBytes ?: expected, actualSha256)
        updateNotification("Uploaded: $fileName")
        if (client?.getActiveStreamCount() == 0) {
            scope.launch {
                delay(5000)
                if (client?.getActiveStreamCount() == 0) releaseWakeLock()
            }
        }
    }

    override fun onUploadFailed(transferId: String, error: String) {
        totalBytesMap.remove(transferId)
        fileNameMap.remove(transferId)
        _uploadProgress.update { it - transferId }
        val requested = TransferManager.snapshot.value.items.singleOrNull { it.id == transferId }?.status == TransferStatus.CANCEL_REQUESTED
        if (requested && error == "Cancelled by user") TransferManager.cancelTransfer(transferId)
        else TransferManager.completeTransfer(transferId, false)
        updateNotification("Upload failed: $error")
        if (client?.getActiveStreamCount() == 0) releaseWakeLock()
    }

    override fun onDestroy() {
        instance = null
        stopClient()
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int) { timeoutRemote() }
    override fun onTimeout(startId: Int, fgsType: Int) { timeoutRemote() }

    private fun timeoutRemote() {
        stopClient()
        _remoteSnapshot.value = RemoteClientSnapshot(RemoteConnectionStatus.ERROR, "Android stopped remote access at its service time limit. Reconnect from the app.")
    }
}
