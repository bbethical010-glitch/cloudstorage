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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import android.os.Environment

private const val TAG = "P2PClientService"
private const val CHANNEL_ID = "P2PClientChannel"
private const val NOTIFICATION_ID = 101

/**
 * Service to manage outbound P2P client connections and background downloads.
 */
class P2PClientService : Service(), DownloadListener, RemoteNodeClient.UploadListener {

    companion object {
        @Volatile
        private var instance: P2PClientService? = null
        fun getInstance(): P2PClientService? = instance
    }

    fun registerHostDownloadStarted(transferId: String, fileName: String, totalBytes: Long) {
        fileNameMap[transferId] = fileName
        totalBytesMap[transferId] = totalBytes
        acquireWakeLock()
        showForegroundNotification("Serving download $fileName...", 0)
    }

    fun updateHostDownloadProgress(transferId: String, sentBytes: Long) {
        val total = totalBytesMap[transferId] ?: -1L
        if (total > 0) {
            val progress = sentBytes.toFloat() / total.toFloat()
            // Throttle notifications slightly (every 512KB)
            if (sentBytes % (1024 * 512) == 0L) {
                val fileName = fileNameMap[transferId] ?: "file"
                updateNotification("Serving download $fileName...", (progress * 100).toInt())
            }
        }
    }

    fun registerHostDownloadCompleted(transferId: String) {
        val fileName = fileNameMap.remove(transferId) ?: "File"
        totalBytesMap.remove(transferId)
        updateNotification("Completed download service: $fileName")
        releaseWakeLock()
    }

    fun registerHostDownloadFailed(transferId: String, error: String) {
        val fileName = fileNameMap.remove(transferId) ?: "File"
        totalBytesMap.remove(transferId)
        updateNotification("Download service failed for $fileName: $error")
        releaseWakeLock()
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    
    private var client: RemoteNodeClient? = null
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
        // A killed client has no safe way to reconstruct its remote node,
        // credentials or transfer state from a stale Intent.
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    /**
     * Starts a P2P client connection for a specific share code.
     */
    fun startClient(shareCode: String, relayUrl: String, username: String, password: String) {
        if (client != null) {
            client?.disconnect()
        }

        client = RemoteNodeClient(this, relayUrl, shareCode, username, password, this).also {
            it.uploadListener = this
            it.connect()
            _clientFlow.value = it
        }

        showForegroundNotification("Connecting to $shareCode...")
    }

    /**
     * Disconnects the current client.
     */
    fun stopClient() {
        client?.disconnect()
        client = null
        _clientFlow.value = null
        stopForeground(true)
        releaseWakeLock()
    }

    fun cancelUpload(transferId: String) {
        client?.cancelUpload(transferId)
    }

    private fun showForegroundNotification(text: String, progress: Int = -1) {
        val notification = createNotification(text, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String, progress: Int = -1) {
        val notification = createNotification(text, progress)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotification(text: String, progress: Int): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Remote Vault Link")
            .setContentText(text)
            .setOngoing(true)
        
        if (progress in 0..100) {
            builder.setProgress(100, progress, false)
        }
        
        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EasyStorage::P2PClientWakeLock")
            wakeLock?.acquire(30 * 60 * 1000L) // 30 min max for a single file
            Log.i(TAG, "WakeLock acquired")
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
            Log.i(TAG, "WakeLock released")
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "P2P Client", NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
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
        if (total > 0) {
            val progress = downloadedBytes.toFloat() / total.toFloat()
            _downloadProgress.value = _downloadProgress.value + (requestId to progress)
            TransferManager.updateProgress(requestId, downloadedBytes)
            
            // Throttle notification updates to prevent system lag
            if (downloadedBytes % (1024 * 512) == 0L) {
                updateNotification("Downloading...", (progress * 100).toInt())
            }
        }
    }

    override fun onDownloadCompleted(requestId: String, file: File) {
        val totalBytes = totalBytesMap.remove(requestId) ?: file.length()
        val originalName = fileNameMap.remove(requestId) ?: file.name
        _downloadProgress.value = _downloadProgress.value - requestId

        // Copy to Downloads/EasyStorage for persistence
        val destDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "EasyStorage"
        )
        destDir.mkdirs()
        val destFile = File(destDir, originalName)
        try {
            file.copyTo(destFile, overwrite = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy to Downloads: ${e.message}")
            // Fall back to the cache file
        }

        val finalFile = if (destFile.exists()) destFile else file
        val completed = CompletedDownload(
            requestId = requestId,
            name = originalName,
            remotePath = "",
            localFile = finalFile,
            size = totalBytes
        )
        _completedDownloads.value = listOf(completed) + _completedDownloads.value.take(19)

        updateNotification("Downloaded: $originalName")
        TransferManager.completeTransfer(requestId, true)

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
        _downloadProgress.value = _downloadProgress.value - requestId
        TransferManager.completeTransfer(requestId, false)
        updateNotification("Download failed: $error")
        if (client?.getActiveStreamCount() == 0) {
            releaseWakeLock()
        }
    }

    override fun onUploadStarted(transferId: String, fileName: String, totalBytes: Long) {
        acquireWakeLock()
        totalBytesMap[transferId] = totalBytes
        fileNameMap[transferId] = fileName
        _uploadProgress.value = _uploadProgress.value + (transferId to 0f)
        TransferManager.startTransfer(transferId, fileName, totalBytes, isDownload = false, source = TransferSource.WEBRTC)
        showForegroundNotification("Uploading $fileName...", 0)
    }

    override fun onUploadProgress(transferId: String, uploadedBytes: Long) {
        val totalBytes = totalBytesMap[transferId] ?: return
        val progress = if (totalBytes > 0) uploadedBytes.toFloat() / totalBytes else 0f
        _uploadProgress.value = _uploadProgress.value + (transferId to progress)
        TransferManager.updateProgress(transferId, uploadedBytes)

        if (uploadedBytes % (1024 * 512) == 0L) {
            updateNotification("Uploading...", (progress * 100).toInt())
        }
    }

    override fun onUploadCompleted(transferId: String) {
        val fileName = fileNameMap.remove(transferId) ?: "File"
        totalBytesMap.remove(transferId)
        _uploadProgress.value = _uploadProgress.value - transferId
        TransferManager.completeTransfer(transferId, true)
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
        _uploadProgress.value = _uploadProgress.value - transferId
        TransferManager.completeTransfer(transferId, false)
        updateNotification("Upload failed: $error")
        if (client?.getActiveStreamCount() == 0) releaseWakeLock()
    }

    override fun onDestroy() {
        instance = null
        stopClient()
        scope.cancel()
        super.onDestroy()
    }
}
