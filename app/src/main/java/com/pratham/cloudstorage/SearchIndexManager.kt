package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import kotlinx.coroutines.*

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

    suspend fun buildIndex() {
        withContext(Dispatchers.IO) {
            try {
                val root = DocumentFile.fromTreeUri(context, rootUri)
                if (root == null) {
                    Log.w("SearchIndex", "Root URI unavailable for indexing")
                    updateIndex(emptyList())
                    return@withContext
                }

                val entries = mutableListOf<IndexEntry>()
                val stack = ArrayDeque<DocumentFile>()
                stack.add(root)

                while (stack.isNotEmpty()) {
                    val dir = stack.removeFirst()
                    try {
                        val files = dir.listFiles()
                        for (f in files) {
                            if (f.isDirectory) {
                                stack.add(f)
                                continue
                            }
                            try {
                                val name = f.name ?: continue
                                val relPath = computeRelativePath(root, f)
                                val mime = context.contentResolver.getType(f.uri)
                                val size = f.length()
                                val modified = f.lastModified()
                                val ext = name.substringAfterLast('.', "").lowercase()
                                entries.add(IndexEntry(name = name, path = relPath, mimeType = mime, size = size, modifiedAt = modified, extension = ext))
                            } catch (e: Exception) {
                                // Skip problematic files
                            }
                        }
                    } catch (e: Exception) {
                        // skip this directory
                    }
                }

                updateIndex(entries)
            } catch (e: Exception) {
                Log.e("SearchIndex", "buildIndex error", e)
            }
        }
    }

    private fun computeRelativePath(root: DocumentFile, file: DocumentFile): String {
        // Attempt to build a relative path by walking up parents. DocumentFile doesn't expose parent easily,
        // so fall back to using the file's name if a full path cannot be built.
        try {
            val rootUriStr = root.uri.toString().trimEnd('/')
            val fileUriStr = file.uri.toString()
            if (fileUriStr.startsWith(rootUriStr)) {
                // crude but useful fallback: use the path portion after rootUri
                return fileUriStr.removePrefix(rootUriStr).trimStart('/').replace("/document/", "")
            }
        } catch (_: Exception) {}
        return file.name ?: ""
    }

    private fun updateIndex(entries: List<IndexEntry>) {
        val lock = mutex.writeLock()
        try {
            lock.lock()
            index.clear()
            index.addAll(entries)
            Log.d("SearchIndex", "Index updated: ${index.size} entries")
        } finally {
            lock.unlock()
        }
    }

    /**
     * Search the in-memory index using the ordered filters described in the spec.
     * Returns a pair of (resultsPage, totalMatched)
     */
    fun search(query: SearchQuery): Pair<List<IndexEntry>, Int> {
        val lock = mutex.readLock()
        lock.lock()
        try {
            var results = index.asSequence()
            // name filter first
            query.nameContains?.takeIf { it.isNotBlank() }?.let { q ->
                val lower = q.lowercase()
                results = results.filter { it.name.lowercase().contains(lower) }
            }
            // extension filter
            query.extensions?.takeIf { it.isNotEmpty() }?.let { exts ->
                val set = exts.map { it.lowercase().trimStart('.') }.toSet()
                results = results.filter { set.contains(it.extension) }
            }
            // size range
            query.minSize?.let { min -> results = results.filter { it.size >= min } }
            query.maxSize?.let { max -> results = results.filter { it.size <= max } }
            // date range
            query.modifiedAfter?.let { after -> results = results.filter { it.modifiedAt >= after } }
            query.modifiedBefore?.let { before -> results = results.filter { it.modifiedAt <= before } }

            val matched = results.toList()
            val total = matched.size
            val start = query.offset.coerceAtLeast(0)
            val end = (start + query.limit).coerceAtMost(matched.size)
            val page = if (start >= matched.size) emptyList() else matched.subList(start, end)
            return Pair(page, total)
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
