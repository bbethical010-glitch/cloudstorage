package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.HostEntry
import com.pratham.cloudstorage.HostSearch
import com.pratham.cloudstorage.HostStorage
import com.pratham.cloudstorage.HostSync
import com.pratham.cloudstorage.IndexEntry
import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.ScopedSearchIndex
import com.pratham.cloudstorage.SearchIndexUnavailableException
import com.pratham.cloudstorage.SearchQuery
import com.pratham.cloudstorage.StorageAccessPolicy
import com.pratham.cloudstorage.SyncEntry
import com.pratham.cloudstorage.SyncRunResult
import com.pratham.cloudstorage.SyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Finds files by name across the drive, from a list kept in memory. External disks hold far more than a phone: past
 * [maxFiles] the list ends, nearest folders first, and [complete] is false. A folder that can't be read is left out
 * rather than costing the whole search.
 */
class DriveSearch(
    private val storage: HostStorage,
    /** Builds run here, not in a request: one that stops waiting never cancels a build others need. */
    private val scope: CoroutineScope,
    private val maxFiles: Int = 300_000,
    private val clock: () -> Long = System::currentTimeMillis,
) : HostSearch {
    private class Index(val files: List<IndexEntry>, val builtAt: Long, val complete: Boolean)
    @Volatile private var index: Index? = null
    private var build: Job? = null

    /** False when the drive holds more files than are kept, or part of it could not be read. */
    val complete: Boolean get() = index?.complete ?: false

    private fun startBuild(): Job = synchronized(this) {
        build?.takeIf { it.isActive } ?: scope.launch(Dispatchers.IO) { index = read { coroutineContext.isActive } ?: return@launch }.also { build = it }
    }

    override suspend fun buildIndex() = startBuild().join()

    override fun startPeriodicRebuild(scope: CoroutineScope) {
        scope.launch { while (isActive) { delay(5 * 60 * 1000L); if (storage.available()) buildIndex() } }
    }

    override suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long) {
        if (index?.let { clock() - it.builtAt <= maxAgeMs } == true) return
        withTimeoutOrNull(timeoutMs) { startBuild().join() }
    }

    private fun read(wanted: () -> Boolean): Index? {
        val files = ArrayList<IndexEntry>()
        val folders = ArrayDeque(listOf(""))
        var complete = true
        while (folders.isNotEmpty()) {
            if (!wanted() || !storage.available()) return null // The list from before stays.
            val folder = folders.removeFirst()
            val entries: List<HostEntry> = try { storage.folderId(folder)?.let(storage::list).orEmpty() }
                catch (_: java.io.IOException) { if (!storage.available()) return null; complete = false; continue }
            for (entry in entries) {
                val path = if (folder.isEmpty()) entry.name else "$folder/${entry.name}"
                if (!StorageAccessPolicy.canAccess("OWNER", "", path)) continue // The Bin and unfinished uploads.
                if (entry.isDirectory) {
                    if (CanonicalStoragePath.parse(path).segments.size < MAX_DEPTH) folders += path else complete = false
                } else {
                    if (files.size >= maxFiles) { NodeLog.w("SearchIndex", "More files than search keeps"); return Index(files, clock(), false) }
                    files += IndexEntry(entry.name, path, entry.mimeType, entry.size, entry.lastModified, entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT))
                }
            }
        }
        return Index(files, clock(), complete)
    }

    private fun ready() = index ?: throw SearchIndexUnavailableException()
    override fun search(query: SearchQuery, pathAllowed: (String) -> Boolean) = ScopedSearchIndex.search(ready().files, query, pathAllowed)
    override fun recent(limit: Int, pathAllowed: (String) -> Boolean) = ScopedSearchIndex.recent(ready().files, limit, pathAllowed)

    private companion object { const val MAX_DEPTH = 64 }
}

/** Scheduled folder copies are the phone's (WorkManager); a computer says plainly that it has none. */
object NoFolderCopies : HostSync {
    override fun listEntries(): List<SyncEntry> = emptyList()
    override fun addEntry(path: String, destinationPath: String, intervalHours: Int, rootUri: String?): SyncEntry =
        throw UnsupportedOperationException("Folder copies are not available on a computer")
    override fun removeEntry(path: String) = Unit
    override suspend fun triggerSync(path: String) = SyncRunResult(SyncStatus.ERROR, retryable = false, message = "Folder copies are not available on a computer")
}
