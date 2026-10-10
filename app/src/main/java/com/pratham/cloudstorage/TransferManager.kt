package com.pratham.cloudstorage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

// ──────────────────────────────────────────────────────────────────────────────
// Transfer Manager — Native State Management for WebRTC Live Stats
//
// This singleton tracks the progress of binary file transfers (upload/download)
// occurring over the WebRTC DataChannel. It now supports multiple concurrent
// transfers and provides an aggregate view for the UI.
// ──────────────────────────────────────────────────────────────────────────────

/** Indicates where the transfer was initiated from */
enum class TransferSource { LOCAL, WEBRTC, RELAY }

data class TransferItem(
    val id: String,
    val filename: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val isDownload: Boolean,
    val lastUpdateMs: Long,
    val source: TransferSource = TransferSource.LOCAL
)

data class TransferState(
    val totalFiles: Int,
    val activeFiles: Int,
    val completedFiles: Int,
    val totalBytesTransferred: Long,
    val totalBytes: Long,
    val speedBps: Long,
    val primaryFileName: String, // The name of the most recent/largest active file
    val isDownload: Boolean,
    val isComplete: Boolean
) {
    val progress: Float get() = if (totalBytes > 0) totalBytesTransferred.toFloat() / totalBytes else 0f
    val percent: Int get() = (progress * 100).toInt()
}

object TransferManager {
    private val _transferState = MutableStateFlow<TransferState?>(null)
    val transferState = _transferState.asStateFlow()

    /** Per-item transfer state for UI showing individual file progress */
    private val _transferItems = MutableStateFlow<Map<String, TransferItem>>(emptyMap())
    val transferItems: StateFlow<Map<String, TransferItem>> = _transferItems.asStateFlow()

    /** Recently completed transfers (last 10, kept for 30s) */
    private val _transferHistory = MutableStateFlow<List<TransferItem>>(emptyList())
    val transferHistory: StateFlow<List<TransferItem>> = _transferHistory.asStateFlow()

    private val activeTransfers = ConcurrentHashMap<String, TransferItem>()
    private var completedFilesCount = 0
    private var totalBytesTransferredHistorical = 0L // Bytes from finished transfers in this session
    
    private var lastGlobalUpdateMs = 0L
    private var lastGlobalBytesTransferred = 0L
    private val UPDATE_INTERVAL_MS = 50L
    private val HISTORY_RETENTION_MS = 30_000L

    private val scope = CoroutineScope(Dispatchers.Main)
    private var dismissalJob: kotlinx.coroutines.Job? = null

    /**
     * Initialize a new transfer in the queue.
     */
    fun startTransfer(
        id: String,
        filename: String,
        totalBytes: Long,
        isDownload: Boolean,
        source: TransferSource = TransferSource.LOCAL
    ) {
        dismissalJob?.cancel()
        
        activeTransfers[id] = TransferItem(
            id = id,
            filename = filename,
            bytesTransferred = 0L,
            totalBytes = totalBytes,
            isDownload = isDownload,
            lastUpdateMs = System.currentTimeMillis(),
            source = source
        )
        
        publishItemsSnapshot()
        updateAggregateState()
    }

    /**
     * Update progress for a specific transfer in the queue.
     */
    fun updateProgress(id: String, bytesTransferred: Long) {
        val item = activeTransfers[id] ?: return
        val updatedItem = item.copy(
            bytesTransferred = bytesTransferred,
            lastUpdateMs = System.currentTimeMillis()
        )
        
        if (bytesTransferred >= item.totalBytes) {
            activeTransfers.remove(id)
            completedFilesCount++
            totalBytesTransferredHistorical += item.totalBytes

            // Add to history
            addToHistory(updatedItem.copy(bytesTransferred = item.totalBytes))
            
            if (activeTransfers.isEmpty()) {
                handleAllComplete()
            }
        } else {
            activeTransfers[id] = updatedItem
        }
        
        publishItemsSnapshot()
        val now = System.currentTimeMillis()
        if (now - lastGlobalUpdateMs >= UPDATE_INTERVAL_MS) {
            updateAggregateState()
        }
    }

    private fun addToHistory(item: TransferItem) {
        val current = _transferHistory.value.toMutableList()
        current.add(0, item)
        // Keep last 10
        if (current.size > 10) current.subList(10, current.size).clear()
        _transferHistory.value = current
    }

    private fun cleanupHistory() {
        val now = System.currentTimeMillis()
        val cleaned = _transferHistory.value.filter { now - it.lastUpdateMs < HISTORY_RETENTION_MS }
        if (cleaned.size != _transferHistory.value.size) {
            _transferHistory.value = cleaned
        }
    }

    fun cancelTransfer(id: String) {
        val item = activeTransfers.remove(id)
        if (item != null) {
            publishItemsSnapshot()
            updateAggregateState()
        }
    }

    private fun publishItemsSnapshot() {
        _transferItems.value = activeTransfers.toMap()
    }

    private fun updateAggregateState() {
        val now = System.currentTimeMillis()
        val currentActive = activeTransfers.values.toList()
        
        val totalActiveBytes = currentActive.sumOf { it.bytesTransferred }
        val grandTotalTransferred = totalBytesTransferredHistorical + totalActiveBytes
        
        val totalBytes = totalBytesTransferredHistorical + currentActive.sumOf { it.totalBytes }
        
        val timeElapsedSec = (now - lastGlobalUpdateMs) / 1000.0
        val bytesSinceLastTick = grandTotalTransferred - lastGlobalBytesTransferred
        
        val speed = if (timeElapsedSec > 0 && lastGlobalUpdateMs > 0) {
            (bytesSinceLastTick / timeElapsedSec).toLong()
        } else {
            0L
        }

        val primaryFile = currentActive.maxByOrNull { it.totalBytes }?.filename ?: ""
        val isDownload = currentActive.any { it.isDownload }

        _transferState.value = TransferState(
            totalFiles = activeTransfers.size + completedFilesCount,
            activeFiles = activeTransfers.size,
            completedFiles = completedFilesCount,
            totalBytesTransferred = grandTotalTransferred,
            totalBytes = totalBytes,
            speedBps = speed,
            primaryFileName = primaryFile,
            isDownload = isDownload,
            isComplete = activeTransfers.isEmpty() && completedFilesCount > 0
        )

        lastGlobalUpdateMs = now
        lastGlobalBytesTransferred = grandTotalTransferred

        // Clean old history entries
        cleanupHistory()
    }

    fun completeTransfer(transferId: String, isSuccess: Boolean = true) {
        val item = activeTransfers[transferId] ?: return
        val updated = item.copy(bytesTransferred = if (isSuccess) item.totalBytes else item.bytesTransferred)
        activeTransfers.remove(transferId)
        _transferItems.value = activeTransfers.toMap()
        
        if (isSuccess) {
            val history = _transferHistory.value.toMutableList()
            history.add(0, updated)
            if (history.size > 10) history.removeAt(history.lastIndex)
            _transferHistory.value = history
        }
        updateAggregateState()
    }

    fun getActiveTransfers(): List<TransferItem> {
        return activeTransfers.values.toList()
    }

    private fun handleAllComplete() {
        updateAggregateState()
        dismissalJob = scope.launch {
            delay(5000) // Keep the "All Complete" state for 5 seconds
            clear()
        }
    }

    fun clear() {
        activeTransfers.clear()
        completedFilesCount = 0
        totalBytesTransferredHistorical = 0L
        lastGlobalBytesTransferred = 0L
        lastGlobalUpdateMs = 0L
        _transferState.value = null
        publishItemsSnapshot()
    }
}
