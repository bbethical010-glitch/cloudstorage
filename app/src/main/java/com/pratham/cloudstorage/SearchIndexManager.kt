package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

data class IndexEntry(
    val name: String,
    val path: String,
    val mimeType: String?,
    val size: Long,
    val modifiedAt: Long,
    val extension: String
)

data class SearchQuery(
    val nameContains: String? = null,
    val extensions: List<String>? = null,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val modifiedAfter: Long? = null,
    val modifiedBefore: Long? = null,
    val offset: Int = 0,
    val limit: Int = 50
)

/**
 * Manages an in-memory index of files under the provided rootUri. The index is
 * rebuilt on demand and periodically to pick up external changes.
 */
class SearchIndexManager(private val context: Context, private val rootUri: Uri) {
    private val index = mutableListOf<IndexEntry>()
    private val mutex = java.util.concurrent.locks.ReentrantReadWriteLock()
    private var rebuildJob: Job? = null
    private var indexReady = false
    /** One tree walk at a time: the periodic rebuild and on-demand refreshes share it. */
    private val buildMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var builtAt = 0L
    private fun invalidateIndex() {
        val lock = mutex.writeLock(); lock.lock()
        try { index.clear(); indexReady = false } finally { lock.unlock() }
    }

    suspend fun buildIndex() = buildMutex.withLock { buildIndexLocked() }

    /**
     * Rebuilds first when the index is older than [maxAgeMs], waiting at most [timeoutMs]. A rebuild that runs out of
     * time is cancelled and the previous index stays in use, so callers get slightly old results rather than none.
     */
    suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long) {
        if (indexReady && System.currentTimeMillis() - builtAt <= maxAgeMs) return
        withTimeoutOrNull(timeoutMs) { buildIndex() }
    }

    /** Newest files first; see [ScopedSearchIndex.recent]. Throws when the index is not ready. */
    fun recent(limit: Int, pathAllowed: (String) -> Boolean): List<IndexEntry> {
        val lock = mutex.readLock()
        lock.lock()
        try {
            if (!indexReady) throw SearchIndexUnavailableException()
            return ScopedSearchIndex.recent(index, limit, pathAllowed)
        } finally {
            lock.unlock()
        }
    }

    private suspend fun buildIndexLocked() {
        withContext(Dispatchers.IO) {
            try {
                val root = DocumentFile.fromTreeUri(context, rootUri)
                if (root == null) {
                    Log.w("SearchIndex", "Root URI unavailable for indexing")
                    invalidateIndex()
                    return@withContext
                }

                val entries = ScopedSearchIndex.collect(root, { it.listFiles().toList() }, { it.name }, { it.isDirectory }) { file, path ->
                    val name = file.name ?: throw java.io.IOException("Unnamed index entry")
                    IndexEntry(name, path, context.contentResolver.getType(file.uri), file.length(), file.lastModified(), name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
                }
                updateIndex(entries)
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (e: Exception) {
                invalidateIndex() // Failed/unready search is visible, never fabricated as an empty success.
                Log.w("SearchIndex", "Index unavailable (${e::class.simpleName})")
            }
        }
    }

    private fun updateIndex(entries: List<IndexEntry>) {
        val lock = mutex.writeLock()
        try {
            lock.lock()
            index.clear()
            index.addAll(entries)
            indexReady = true
            builtAt = System.currentTimeMillis()
            Log.d("SearchIndex", "Index updated: ${index.size} entries")
        } finally {
            lock.unlock()
        }
    }

    /**
     * Search the in-memory index using the ordered filters described in the spec.
     * Returns a pair of (resultsPage, totalMatched)
     */
    fun search(query: SearchQuery, pathAllowed: (String) -> Boolean = { true }): Pair<List<IndexEntry>, Int> {
        val lock = mutex.readLock()
        lock.lock()
        try {
            if (!indexReady) throw SearchIndexUnavailableException()
            return ScopedSearchIndex.search(index, query, pathAllowed)
        } finally {
            lock.unlock()
        }
    }

    fun startPeriodicRebuild(scope: CoroutineScope) {
        rebuildJob?.cancel()
        rebuildJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    buildIndex()
                } catch (e: Exception) {
                    Log.w("SearchIndex", "periodic rebuild failed", e)
                }
                delay(5 * 60 * 1000L)
            }
        }
    }

    fun stopPeriodic() {
        rebuildJob?.cancel()
    }
}
