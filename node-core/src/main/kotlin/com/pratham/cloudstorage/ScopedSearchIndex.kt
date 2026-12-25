package com.pratham.cloudstorage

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
    val limit: Int = 50,
    val order: ListOrder = ListOrder.NAME
)

class SearchIndexUnavailableException : IllegalStateException("Search index unavailable")

/** Build paths from the actual traversal, never from provider URI text or a basename fallback. */
object ScopedSearchIndex {
    fun <T> collect(root: T, children: (T) -> List<T>, name: (T) -> String?, directory: (T) -> Boolean,
                    metadata: (T, String) -> IndexEntry): List<IndexEntry> =
        AuthorizedStorageTree.visible(root, CanonicalStoragePath.parse(""), children, name, directory, { true })
            .filter { !directory(it.first) }.map { (file, path) -> metadata(file, path.relative) }

    fun search(entries: List<IndexEntry>, query: SearchQuery, pathAllowed: (String) -> Boolean): Pair<List<IndexEntry>, Int> {
        var results = entries.asSequence().filter { pathAllowed(it.path) }
        query.nameContains?.takeIf { it.isNotBlank() }?.let { q -> results = results.filter { it.name.contains(q, ignoreCase = true) } }
        query.extensions?.takeIf { it.isNotEmpty() }?.let { exts ->
            val normalized = exts.map { it.lowercase(java.util.Locale.ROOT).trimStart('.') }.toSet()
            results = results.filter { it.extension.lowercase(java.util.Locale.ROOT) in normalized }
        }
        query.minSize?.let { min -> results = results.filter { it.size >= min } }
        query.maxSize?.let { max -> results = results.filter { it.size <= max } }
        query.modifiedAfter?.let { after -> results = results.filter { it.modifiedAt >= after } }
        query.modifiedBefore?.let { before -> results = results.filter { it.modifiedAt <= before } }
        val matched = (query.order.found?.let(results::sortedWith) ?: results).toList()
        val start = query.offset.coerceAtLeast(0)
        val limit = query.limit.coerceIn(0, 500)
        val end = (start.toLong() + limit).coerceAtMost(matched.size.toLong()).toInt()
        return (if (start >= matched.size) emptyList() else matched.subList(start, end)) to matched.size
    }

    /** The vault keeps encrypted blobs; they are opened from the vault page, never listed as recent files. */
    const val VAULT_FOLDER = "SecureVault"

    /**
     * Newest files first (ties by path), only paths the caller may see, never the vault, and nothing hidden: apps keep
     * caches in dot folders (WhatsApp's .Shared, .wamocache and so on; 16 of the 20 newest files on a test phone), so
     * like Android's Files app, Recent skips any hidden file or folder. Search still finds them when asked.
     */
    fun recent(entries: List<IndexEntry>, limit: Int, pathAllowed: (String) -> Boolean): List<IndexEntry> =
        entries.asSequence()
            .filter { it.path != VAULT_FOLDER && !it.path.startsWith("$VAULT_FOLDER/") && pathAllowed(it.path) }
            .filter { entry -> entry.path.split('/').none { it.startsWith('.') } }
            .sortedWith(compareByDescending<IndexEntry> { it.modifiedAt }.thenBy { it.path })
            .take(limit.coerceIn(0, 200))
            .toList()
}
