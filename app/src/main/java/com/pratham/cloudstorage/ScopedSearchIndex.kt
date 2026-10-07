package com.pratham.cloudstorage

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
        val matched = results.toList()
        val start = query.offset.coerceAtLeast(0)
        val limit = query.limit.coerceIn(0, 500)
        val end = (start.toLong() + limit).coerceAtMost(matched.size.toLong()).toInt()
        return (if (start >= matched.size) emptyList() else matched.subList(start, end)) to matched.size
    }
}
