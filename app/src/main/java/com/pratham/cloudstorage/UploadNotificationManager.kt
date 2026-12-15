package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui_v2.screens.plainLabel
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformLatest

enum class NodeStatus { STOPPED, STARTING, ACTIVE, STOPPING, ERROR }

/** Notification rendering is a projection of the same snapshot used by the native Transfers tab. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class UploadNotificationManager(context: Context) {
    companion object {
        const val CHANNEL_ID = "UploadProgressChannel"
        const val SUMMARY_ID = 1000
        const val OPEN_TRANSFERS = "open_native_transfers"
        private const val TAG_PREFIX = "native-transfer:"
        private var job: Job? = null
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val _nodeStatus = MutableStateFlow(NodeStatus.STOPPED)
        val nodeStatus = _nodeStatus.asStateFlow()
        private val _cpuUsage = MutableStateFlow("Not sampled")
        val cpuUsage = _cpuUsage.asStateFlow()
        private val _memUsage = MutableStateFlow("Not sampled")
        val memUsage = _memUsage.asStateFlow()
        private val _netLatency = MutableStateFlow("Not measured")
        val netLatency = _netLatency.asStateFlow()
        private val _storageIo = MutableStateFlow("Not sampled")
        val storageIo = _storageIo.asStateFlow()
        fun updateNodeStatus(status: NodeStatus) { _nodeStatus.value = status }
        fun updateMetrics(cpu: String, mem: String, latency: String, io: String) {
            _cpuUsage.value = cpu; _memUsage.value = mem; _netLatency.value = latency; _storageIo.value = io
        }
    }
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "File transfers", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Progress of files moving to and from your phone"
            setSound(null, null); enableVibration(false)
        })
        synchronized(UploadNotificationManager::class.java) {
            if (job == null) job = scope.launch {
                // Null until the first render in this process: saved history is then a baseline, not news.
                var previous: Map<String, TransferItem>? = null

                fun render(snapshot: TransferSnapshot) {
                    // Bounded notifications; the summary counts all jobs and the screen shows every record.
                    val visible = (snapshot.active.take(5) + snapshot.history.take(5)).associateBy { it.id }
                    if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) {
                        // Outcomes that happen while notifications are off are not replayed later.
                        previous = visible
                        return
                    }
                    try {
                        manager.activeNotifications.filter { it.tag?.startsWith(TAG_PREFIX) == true && it.tag!!.removePrefix(TAG_PREFIX) !in visible }
                            .forEach { manager.cancel(it.tag, it.id) }
                        val open = PendingIntent.getActivity(app, 1000, Intent(app, MainActivity::class.java).apply {
                            putExtra(OPEN_TRANSFERS, true); flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        // Clear the active group summary before publishing terminal children. Some
                        // Android 16/OEM notification managers remove grouped children when the
                        // summary is canceled in the same render pass; terminal outcomes must
                        // remain observable after the active transfer has ended.
                        if (snapshot.active.isEmpty()) manager.cancel("native-transfers", SUMMARY_ID)
                        TransferNotificationPolicy.toPost(previous, visible.values, System.currentTimeMillis()).forEach { item ->
                            val builder = NotificationCompat.Builder(app, CHANNEL_ID)
                                .setSmallIcon(if (item.status == TransferStatus.FAILED || item.status == TransferStatus.NEEDS_REVIEW) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_upload)
                                .setContentTitle(item.status.plainLabel(item.isDownload))
                                .setContentText("${transferBytes(item.bytesTransferred)} of ${if (item.totalBytes > 0) transferBytes(item.totalBytes) else "unknown size"}")
                                .setSubText(item.filename).setContentIntent(open).setOnlyAlertOnce(true)
                                .setOngoing(!item.status.terminal).setAutoCancel(item.status.terminal)
                                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setGroup("native-transfers")
                            if (!item.status.terminal) builder.setProgress(100, item.percent ?: 0, item.percent == null)
                            if (item.canCancel && item.status != TransferStatus.CANCEL_REQUESTED) {
                                val cancel = PendingIntent.getBroadcast(app, 0, Intent(app, TransferCancelReceiver::class.java).apply {
                                    data = Uri.Builder().scheme("native-transfer").authority("cancel").appendPath(item.id).build()
                                    putExtra("transferId", item.id)
                                }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancel)
                            }
                            manager.notify(TAG_PREFIX + item.id, 0, builder.build())
                        }
                        if (snapshot.active.isNotEmpty()) manager.notify("native-transfers", SUMMARY_ID, NotificationCompat.Builder(app, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Enablit")
                            .setContentText("${snapshot.active.size} ${if (snapshot.active.size == 1) "file" else "files"} moving · Open Activity for details")
                            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setGroup("native-transfers").setGroupSummary(true).build())
                        previous = visible
                    } catch (_: SecurityException) {
                        // Notification permission can be revoked between the enabled check and notify.
                        // Start again from a baseline rather than replaying the whole history.
                        previous = null
                    }
                }

                TransferManager.snapshot
                    // Cancel stale progress renders when a newer snapshot arrives, while
                    // publishing terminal transitions without waiting for the throttle.
                    .transformLatest { snapshot ->
                        val terminalChanged = snapshot.items.any { item ->
                            item.status.terminal && previous?.get(item.id)?.status != item.status
                        }
                        if (terminalChanged) emit(snapshot)
                        else {
                            delay(250)
                            emit(snapshot)
                        }
                    }
                    .collect { snapshot -> render(snapshot) }
            }
        }
    }

    // Retained legacy producer adapters share the same state rather than a separate upload/card map.
    fun onUploadStarted(id: String, filename: String, totalBytes: Long) =
        TransferManager.startTransfer("legacy:$id", filename, totalBytes, false)
    fun onProgressUpdate(id: String, bytesWritten: Long) = TransferManager.updateProgress("legacy:$id", bytesWritten)
    fun onExtractionStarted(id: String) = TransferManager.phase("legacy:$id", TransferStatus.VERIFYING)
    fun onUploadComplete(id: String, bytesWritten: Long? = null) {
        val transferId = "legacy:$id"
        val item = TransferManager.snapshot.value.items.singleOrNull { it.id == transferId }
        if (item == null) return
        if (bytesWritten == null) {
            TransferManager.finish(transferId, TransferStatus.NEEDS_REVIEW)
        } else {
            TransferManager.completeTransferVerified(transferId, 200, bytesWritten, null)
        }
    }
    fun onUploadFailed(id: String, error: String) = TransferManager.completeTransfer("legacy:$id", false)
    fun hasActiveUpload(id: String) = TransferManager.getActiveTransfers().any { it.id == "legacy:$id" }
    fun cancelAll() {
        TransferManager.getActiveTransfers().filter { it.id.startsWith("legacy:") }.forEach { TransferManager.finish(it.id, TransferStatus.INTERRUPTED) }
    }
}

/**
 * Which transfer notifications to (re)post on a render. Once a baseline exists, anything that changed
 * since the last render is posted. On the first render in a process (no baseline) the saved history
 * would otherwise come back as a burst of old "Completed" notifications on every app start, so only
 * active transfers and outcomes from the last [RECENT_MS] (e.g. a transfer the restart interrupted)
 * are posted.
 */
internal object TransferNotificationPolicy {
    const val RECENT_MS = 15 * 60_000L

    fun toPost(previous: Map<String, TransferItem>?, visible: Collection<TransferItem>, now: Long): List<TransferItem> =
        if (previous == null) visible.filter { !it.status.terminal || now - it.lastUpdateMs in 0..RECENT_MS }
        else visible.filter { previous[it.id] != it }
}

class TransferCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TransferManager.attachJournal(FileTransferJournal(context.filesDir))
        UploadNotificationManager(context)
        intent.getStringExtra("transferId")?.let(TransferManager::requestCancellation)
    }
}
