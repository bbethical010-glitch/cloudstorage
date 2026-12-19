package com.pratham.cloudstorage

enum class SyncStatus { IDLE, SYNCING, SYNCED, CONFLICT, ERROR, NEEDS_REVIEW }

data class SyncEntry(
    val path: String,
    val destinationPath: String = "",
    var status: SyncStatus = SyncStatus.IDLE,
    var lastSyncTimestamp: Long = 0L,
    var nextSyncTimestamp: Long = 0L,
    var intervalHours: Int = 24,
    var errorMessage: String? = null,
    var copiedFiles: Int = 0,
    var deletedFiles: Int = 0,
    var conflictCount: Int = 0
)

data class SyncRunResult(val status: SyncStatus, val retryable: Boolean = false, val message: String? = null)

/** The host's scheduled folder copies. */
interface HostSync {
    fun listEntries(): List<SyncEntry>
    fun addEntry(path: String, destinationPath: String, intervalHours: Int, rootUri: String?): SyncEntry
    fun removeEntry(path: String)
    suspend fun triggerSync(path: String): SyncRunResult
}
