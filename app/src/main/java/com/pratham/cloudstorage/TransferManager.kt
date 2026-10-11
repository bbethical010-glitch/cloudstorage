package com.pratham.cloudstorage

import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class TransferSource { LOCAL, WEBRTC, RELAY, HOST_API, HOST_WEBRTC }
enum class TransferStatus(val terminal: Boolean, val label: String) {
    ACTIVE(false, "Transferring"), WAITING(false, "Waiting for sender"), VERIFYING(false, "Verifying"),
    CANCEL_REQUESTED(false, "Cancellation requested"), COMPLETED(true, "Completed"),
    FAILED(true, "Failed"), CANCELLED(true, "Cancelled"), INTERRUPTED(true, "Interrupted — check source"),
    NEEDS_REVIEW(true, "Outcome unconfirmed — review required")
}

data class TransferItem(
    val id: String, val filename: String, val bytesTransferred: Long, val totalBytes: Long,
    val isDownload: Boolean, val lastUpdateMs: Long, val source: TransferSource = TransferSource.LOCAL,
    val status: TransferStatus = TransferStatus.ACTIVE, val speedBps: Long = 0,
    val canCancel: Boolean = false
) {
    val percent: Int? get() = if (totalBytes > 0) (bytesTransferred.toDouble() / totalBytes * 100).toInt().coerceIn(0, 100) else null
    fun recentSpeed(now: Long): Long = if (status == TransferStatus.ACTIVE && now - lastUpdateMs in 0..3000) speedBps else 0
}

data class TransferState(
    val totalFiles: Int, val activeFiles: Int, val completedFiles: Int, val totalBytesTransferred: Long,
    val totalBytes: Long, val speedBps: Long, val primaryFileName: String, val isDownload: Boolean,
    val isComplete: Boolean
)
data class TransferSnapshot(val items: List<TransferItem> = emptyList(), val warning: String? = null) {
    val active get() = items.filter { !it.status.terminal }
    val history get() = items.filter { it.status.terminal }
}

interface TransferJournal {
    fun load(): List<TransferItem>
    fun save(items: List<TransferItem>)
}

/** Private metadata only. No credentials, full paths or file bytes; never replays an operation. */
class FileTransferJournal(private val directory: File) : TransferJournal {
    private val file = File(directory, "native-transfers-v1.json")
    private val gson = Gson()
    override fun load(): List<TransferItem> {
        if (!file.exists()) return emptyList()
        require(file.length() <= 512 * 1024) { "Transfer history too large" }
        val items = gson.fromJson(file.readText(), Array<TransferItem>::class.java).toList()
        require(items.size <= 228 && items.all {
            it.id.length in 1..200 && it.filename.length <= 160 && it.bytesTransferred >= 0 &&
                it.totalBytes >= -1 && it.status in TransferStatus.values() && it.source in TransferSource.values()
        }) { "Invalid transfer history" }
        return items
    }
    override fun save(items: List<TransferItem>) {
        if (!directory.isDirectory && !directory.mkdirs()) throw java.io.IOException("Transfer journal unavailable")
        val temp = File.createTempFile("transfer-", ".tmp", directory)
        try {
            FileOutputStream(temp).use { it.write(gson.toJson(items).toByteArray()); it.fd.sync() }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
}

/** One synchronized state machine for producers, native UI and notification projections. */
open class TransferTracker(private val now: () -> Long = System::currentTimeMillis) {
    private val records = linkedMapOf<String, TransferItem>()
    private val cancellation = mutableMapOf<String, () -> Unit>()
    private var journal: TransferJournal? = null
    private var lastPersisted = 0L
    private var warning: String? = null
    private val _snapshot = MutableStateFlow(TransferSnapshot())
    val snapshot = _snapshot.asStateFlow()
    private val _history = MutableStateFlow<List<TransferItem>>(emptyList())
    val transferHistory = _history.asStateFlow()
    private val _aggregate = MutableStateFlow<TransferState?>(null)
    val transferState = _aggregate.asStateFlow()

    @Synchronized fun attachJournal(store: TransferJournal) {
        if (journal != null) return
        journal = store
        try {
            store.load().forEach { item ->
                if (item.id !in records) records[item.id] = item.copy(
                    status = if (item.status.terminal) item.status else TransferStatus.INTERRUPTED,
                    speedBps = 0, canCancel = false)
            }
        } catch (_: Exception) { warning = "Saved transfer history is unavailable. Check original files before retrying." }
        publish(true)
    }

    @Synchronized fun startTransfer(id: String, filename: String, totalBytes: Long, isDownload: Boolean,
        source: TransferSource = TransferSource.LOCAL, cancel: (() -> Unit)? = null, restart: Boolean = false) {
        require(id.length in 1..200 && totalBytes >= -1)
        if (id in records && (records[id]?.status?.terminal == false || !restart)) return
        if (records.values.count { !it.status.terminal } >= 128) {
            warning = "Transfer display limit reached. Additional operations may be running; check their originating client."
            publish(false); return
        }
        val name = filename.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.take(160).ifBlank { "File" }
        records[id] = TransferItem(id, name, 0, totalBytes, isDownload, now(), source, canCancel = cancel != null)
        if (cancel != null) cancellation[id] = cancel
        publish(true)
    }

    @Synchronized fun updateProgress(id: String, bytesTransferred: Long) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        if (bytesTransferred < item.bytesTransferred || bytesTransferred < 0) return
        val bytes = if (item.totalBytes >= 0) bytesTransferred.coerceAtMost(item.totalBytes) else bytesTransferred
        val elapsed = now() - item.lastUpdateMs
        val speed = if (elapsed > 0) ((bytes - item.bytesTransferred).toDouble() * 1000 / elapsed).toLong().coerceAtLeast(0) else item.speedBps
        records[id] = item.copy(bytesTransferred = bytes, lastUpdateMs = now(), speedBps = speed)
        publish(false) // Reaching total bytes is NOT a completion signal.
    }

    @Synchronized fun phase(id: String, status: TransferStatus) {
        require(!status.terminal)
        val item = records[id]?.takeUnless { it.status.terminal || it.status == TransferStatus.CANCEL_REQUESTED } ?: return
        if (item.status == status) return
        records[id] = item.copy(status = status, speedBps = 0, lastUpdateMs = now())
        publish(false)
    }

    @Synchronized fun finish(id: String, status: TransferStatus) {
        require(status.terminal)
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        records[id] = item.copy(status = status, speedBps = 0, lastUpdateMs = now(), canCancel = false,
            bytesTransferred = if (status == TransferStatus.COMPLETED && item.totalBytes >= 0) item.totalBytes else item.bytesTransferred)
        cancellation.remove(id)
        publish(true)
    }
    fun completeTransfer(transferId: String, isSuccess: Boolean = true) =
        finish(transferId, if (isSuccess) TransferStatus.COMPLETED else TransferStatus.FAILED)
    fun cancelTransfer(id: String) = finish(id, TransferStatus.CANCELLED)

    /** A resumed transport keeps its byte count but replaces the job which cancellation targets. */
    @Synchronized fun bindCancellation(id: String, cancel: () -> Unit) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        cancellation[id] = cancel
        records[id] = item.copy(canCancel = true)
        publish(false)
    }

    fun requestCancellation(id: String) {
        val callback = synchronized(this) {
            val item = records[id]?.takeUnless { it.status.terminal || it.status == TransferStatus.CANCEL_REQUESTED } ?: return
            val action = cancellation[id] ?: return
            records[id] = item.copy(status = TransferStatus.CANCEL_REQUESTED, speedBps = 0)
            publish(true); action
        }
        try { callback() } catch (_: Exception) { finish(id, TransferStatus.NEEDS_REVIEW) }
    }
    @Synchronized fun interrupt(source: TransferSource? = null) {
        records.values.filter { !it.status.terminal && (source == null || it.source == source) }.toList()
            .forEach { finish(it.id, TransferStatus.INTERRUPTED) }
    }
    @Synchronized fun getActiveTransfers() = records.values.filter { !it.status.terminal }
    @Synchronized fun clearHistory() { records.entries.removeAll { it.value.status.terminal }; publish(true) }
    /** Only reset test/session metadata after producers have stopped. Never a user cancellation action. */
    @Synchronized fun clear() { records.clear(); cancellation.clear(); publish(true) }

    private fun publish(forceSave: Boolean) {
        records.values.filter { it.status.terminal }.sortedByDescending { it.lastUpdateMs }.drop(100).forEach { records.remove(it.id) }
        val items = records.values.sortedByDescending { it.lastUpdateMs }
        if (forceSave || now() - lastPersisted >= 1000) {
            lastPersisted = now()
            try { journal?.save(items.map { it.copy(canCancel = false, speedBps = 0) }) }
            catch (_: Exception) { warning = "Transfer history could not be saved. Some progress may be missing after a restart." }
        }
        _snapshot.value = TransferSnapshot(items, warning)
        _history.value = items.filter { it.status.terminal }
        val active = items.filter { !it.status.terminal }
        _aggregate.value = if (items.isEmpty()) null else TransferState(items.size, active.size,
            items.count { it.status == TransferStatus.COMPLETED }, items.sumOf { it.bytesTransferred },
            if (items.any { it.totalBytes < 0 }) -1 else items.sumOf { it.totalBytes }, active.sumOf { it.recentSpeed(now()) },
            active.firstOrNull()?.filename.orEmpty(), active.any { it.isDownload }, items.all { it.status == TransferStatus.COMPLETED })
    }
}

object TransferManager : TransferTracker()
