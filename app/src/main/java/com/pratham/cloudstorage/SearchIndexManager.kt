package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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
    /** One tree walk at a time: the first build, the periodic rebuild and on-demand refreshes all share it. */
    private val buildMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var builtAt = 0L
    /** Builds run here, not in a request: a request that stops waiting never cancels a build others need. */
    private val buildScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentBuild: Job? = null

    /** Starts a build unless one is already running, and returns it. */
    private fun startBuild(): Job = synchronized(this) {
        currentBuild?.takeIf { it.isActive } ?: buildScope.launch { buildMutex.withLock { buildIndexLocked() } }.also { currentBuild = it }
    }
    private fun invalidateIndex() {
        val lock = mutex.writeLock(); lock.lock()
        try { index.clear(); indexReady = false } finally { lock.unlock() }
    }

    /** Builds the index (or joins the build already running) and waits for it. */
    suspend fun buildIndex() { startBuild().join() }

    /**
     * Rebuilds first when the index is older than [maxAgeMs], waiting at most [timeoutMs]. A rebuild that runs out of
     * time is cancelled and the previous index stays in use, so callers get slightly old results rather than none.
     */
    suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long) {
        if (indexReady && System.currentTimeMillis() - builtAt <= maxAgeMs) return
        val build = startBuild()
        withTimeoutOrNull(timeoutMs) { build.join() }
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

    /** One folder entry from a single provider query (id, name, type, size, date together). */
    private data class SafRow(val documentId: String, val name: String?, val mimeType: String?, val size: Long, val modifiedAt: Long) {
        val isDirectory: Boolean get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    /**
     * Lists one folder with a single query for all the columns the index needs. The DocumentFile walk this replaces
     * made about six provider calls per file (9,282 files took many minutes on a vivo V2544); this makes one per folder.
     */
    private fun children(parent: SafRow, job: Job?): List<SafRow> {
        job?.ensureActive() // A stopped node or service ends the walk between folders.
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, parent.documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val cursor = context.contentResolver.query(uri, projection, null, null, null)
            ?: throw java.io.IOException("Folder listing unavailable")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val id = it.getString(0) ?: continue
                    add(SafRow(id, it.getString(1), it.getString(2),
                        if (it.isNull(3)) 0L else it.getLong(3), if (it.isNull(4)) 0L else it.getLong(4)))
                }
            }
        }
    }

    private suspend fun buildIndexLocked() {
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            try {
                val rootId = DocumentsContract.getTreeDocumentId(rootUri)
                if (DocumentFile.fromTreeUri(context, rootUri)?.exists() != true) {
                    Log.w("SearchIndex", "Root URI unavailable for indexing")
                    invalidateIndex()
                    return@withContext
                }
                val job = coroutineContext[Job]
                val root = SafRow(rootId, "", DocumentsContract.Document.MIME_TYPE_DIR, 0L, 0L)
                val entries = ScopedSearchIndex.collect(root, { children(it, job) }, { it.name }, { it.isDirectory }) { row, path ->
                    val name = row.name ?: throw java.io.IOException("Unnamed index entry")
                    IndexEntry(name, path, row.mimeType, row.size, row.modifiedAt, name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
                }
                updateIndex(entries)
                Log.i("SearchIndex", "Index built: ${entries.size} files in ${System.currentTimeMillis() - started} ms")
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (e: Exception) {
                invalidateIndex() // Failed/unready search is visible, never fabricated as an empty success.
                Log.w("SearchIndex", "Index unavailable (${e::class.simpleName}) after ${System.currentTimeMillis() - started} ms")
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
            // The first build is started by the caller; this loop refreshes every five minutes after it.
            while (isActive) {
                delay(5 * 60 * 1000L)
                try {
                    buildIndex()
                } catch (e: Exception) {
                    Log.w("SearchIndex", "periodic rebuild failed", e)
                }
            }
        }
    }

    fun stopPeriodic() {
        rebuildJob?.cancel()
        synchronized(this) { currentBuild?.cancel() }
    }
}
