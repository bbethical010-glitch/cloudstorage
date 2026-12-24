package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock

/**
 * Manages an in-memory index of files under the provided rootUri. The index is
 * rebuilt on demand and periodically to pick up external changes.
 */
class SearchIndexManager(private val context: Context, private val rootUri: Uri) : HostSearch {
    private val index = mutableListOf<IndexEntry>()
    /** Folders have their own list: the console's search and Recent are about files. */
    private val folders = mutableListOf<IndexEntry>()
    /** The provider's own name of each file and folder, by path. Only this phone's screens need it, so it is no part of [IndexEntry]. */
    private val ids = HashMap<String, String>()
    private val _version = MutableStateFlow(0L)
    /** Counts up whenever what is known here changed. */
    val version = _version.asStateFlow()
    private val mutex = java.util.concurrent.locks.ReentrantReadWriteLock()
    private var rebuildJob: Job? = null
    private var indexReady = false
    /** One tree walk at a time: the first build, the periodic rebuild and on-demand refreshes all share it. */
    private val buildMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var builtAt = 0L
    /** Builds run here, not in a request: a request that stops waiting never cancels a build others need. */
    private val buildScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentBuild: Job? = null
    private val saved = SavedIndex(context, rootUri.toString())
    private var savedAsked = false

    /** Starts a build unless one is already running, and returns it. */
    private fun startBuild(): Job = synchronized(this) {
        currentBuild?.takeIf { it.isActive } ?: buildScope.launch { buildMutex.withLock { buildIndexLocked() } }.also { currentBuild = it }
    }
    private fun invalidateIndex() {
        val lock = mutex.writeLock(); lock.lock()
        try { index.clear(); folders.clear(); ids.clear(); indexReady = false } finally { lock.unlock() }
        _version.update { it + 1 }
    }

    /** Builds the index (or joins the build already running) and waits for it. */
    override suspend fun buildIndex() { startBuild().join() }

    /**
     * Rebuilds first when the index is older than [maxAgeMs], waiting at most [timeoutMs]. A rebuild that runs out of
     * time is cancelled and the previous index stays in use, so callers get slightly old results rather than none.
     */
    override suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long) {
        if (indexReady && System.currentTimeMillis() - builtAt <= maxAgeMs) return
        val build = startBuild()
        withTimeoutOrNull(timeoutMs) { build.join() }
    }

    /** Newest files first; see [ScopedSearchIndex.recent]. Throws when the index is not ready. */
    override fun recent(limit: Int, pathAllowed: (String) -> Boolean): List<IndexEntry> {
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
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return SafListing.rows(context, rootUri, parent.documentId, projection) { id, row ->
            SafRow(id, row.getString(1), row.getString(2), if (row.isNull(3)) 0L else row.getLong(3), if (row.isNull(4)) 0L else row.getLong(4))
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
                // The drive is there. Until it is read, what was on it last time is better than nothing; it stays "old", so everyone who wants to be current still waits.
                if (!savedAsked) { savedAsked = true; if (!indexReady) saved.load()?.let { updateIndex(it.files, it.folders, it.ids, readAt = 0L) } }
                val job = coroutineContext[Job]
                val root = SafRow(rootId, "", DocumentsContract.Document.MIME_TYPE_DIR, 0L, 0L)
                val found = AuthorizedStorageTree.visible(root, CanonicalStoragePath.parse(""), { children(it, job) }, { it.name }, { it.isDirectory }, { true })
                    .filter { it.second.segments.isNotEmpty() }
                fun entries(directories: Boolean) = found.filter { it.first.isDirectory == directories }.map { (row, path) ->
                    val name = row.name ?: throw java.io.IOException("Unnamed index entry")
                    IndexEntry(name, path.relative, row.mimeType, row.size, row.modifiedAt, name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
                }
                val entries = entries(false)
                val directories = entries(true)
                val ids = found.associate { (row, path) -> path.relative to row.documentId }
                updateIndex(entries, directories, ids, System.currentTimeMillis())
                buildScope.launch { saved.save(SavedIndex.Content(entries, directories, ids)) } // Nobody waits for it.
                Log.i("SearchIndex", "Index built: ${entries.size} files in ${System.currentTimeMillis() - started} ms")
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (e: Exception) {
                invalidateIndex() // Failed/unready search is visible, never fabricated as an empty success.
                Log.w("SearchIndex", "Index unavailable (${e::class.simpleName}) after ${System.currentTimeMillis() - started} ms")
            }
        }
    }

    private fun updateIndex(entries: List<IndexEntry>, directories: List<IndexEntry>, documents: Map<String, String>, readAt: Long) {
        val lock = mutex.writeLock()
        try {
            lock.lock()
            index.clear()
            index.addAll(entries)
            folders.clear()
            folders.addAll(directories)
            ids.clear()
            ids.putAll(documents)
            indexReady = true
            builtAt = readAt
        } finally {
            lock.unlock()
        }
        _version.update { it + 1 }
    }

    /** False until the drive was read, and after it could not be. */
    val ready: Boolean get() = indexReady
    val reading: Boolean get() = synchronized(this) { currentBuild?.isActive == true }

    private fun <T> reading(block: () -> T): T {
        val lock = mutex.readLock()
        lock.lock()
        try {
            if (!indexReady) throw SearchIndexUnavailableException()
            return block()
        } finally { lock.unlock() }
    }

    /** One of [entries] for this phone's screens. What may be done with it is not known here: it is asked about again before it is changed. */
    private fun shown(entry: IndexEntry, directory: Boolean): NativeFileEntry? = ids[entry.path]?.let { id ->
        NativeFileEntry(CanonicalStoragePath.parse(entry.path), NativeDocument(id, entry.name, directory, entry.size.takeIf { !directory },
            entry.modifiedAt.takeIf { it > 0 }, entry.mimeType ?: "application/octet-stream"))
    }

    /** The newest files, for this phone's screens. Throws when the drive isn't read yet. */
    fun recentEntries(limit: Int, pathAllowed: (String) -> Boolean): List<NativeFileEntry> =
        reading { ScopedSearchIndex.recent(index, limit, pathAllowed).mapNotNull { shown(it, false) } }

    /** Folders and files whose name has [words] in it, folders first. */
    fun named(words: String, pathAllowed: (String) -> Boolean): List<NativeFileEntry> = reading {
        fun matches(entries: List<IndexEntry>) = entries.filter { it.name.contains(words, ignoreCase = true) && pathAllowed(it.path) }
        matches(folders).mapNotNull { shown(it, true) } + matches(index).mapNotNull { shown(it, false) }
    }

    /** What is at each of [paths]; one that isn't on the drive is left out. */
    fun at(paths: Collection<String>): Map<String, NativeFileEntry> = reading {
        val wanted = paths.toHashSet()
        (folders.filter { it.path in wanted }.mapNotNull { shown(it, true) } + index.filter { it.path in wanted }.mapNotNull { shown(it, false) })
            .associateBy { it.path.relative }
    }

    /**
     * A change made on this phone, without reading the whole drive again: what was at [gone] left with everything in
     * it, and [added] is there now. What is inside a folder that moved is known again after the next reading.
     */
    fun changed(gone: String?, added: NativeFileEntry?) {
        val lock = mutex.writeLock(); lock.lock()
        try {
            if (!indexReady) return
            fun left(path: String) = path == gone || path == added?.path?.relative || (gone != null && path.startsWith("$gone/"))
            index.removeAll { left(it.path) }; folders.removeAll { left(it.path) }; ids.keys.removeAll(::left)
            added?.let { (path, document) ->
                val entry = IndexEntry(document.name, path.relative, document.mimeType, document.size ?: 0L, document.modified ?: 0L,
                    document.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
                (if (document.directory) folders else index).add(entry)
                ids[path.relative] = document.id
            }
        } finally { lock.unlock() }
        _version.update { it + 1 }
    }

    /**
     * Search the in-memory index using the ordered filters described in the spec.
     * Returns a pair of (resultsPage, totalMatched)
     */
    override fun search(query: SearchQuery, pathAllowed: (String) -> Boolean): Pair<List<IndexEntry>, Int> {
        val lock = mutex.readLock()
        lock.lock()
        try {
            if (!indexReady) throw SearchIndexUnavailableException()
            return ScopedSearchIndex.search(index, query, pathAllowed)
        } finally {
            lock.unlock()
        }
    }

    override fun startPeriodicRebuild(scope: CoroutineScope) {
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

    companion object {
        private var current: SearchIndexManager? = null

        /** The one index of the folder [rootUri], for the phone's screens and its server: reading a large drive twice takes twice as long. */
        fun shared(context: Context, rootUri: Uri): SearchIndexManager = synchronized(this) {
            current?.takeIf { it.rootUri == rootUri } ?: run {
                current?.stopPeriodic()
                SearchIndexManager(context.applicationContext, rootUri).also { current = it }
            }
        }
    }
}
