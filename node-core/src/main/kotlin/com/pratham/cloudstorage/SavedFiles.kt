package com.pratham.cloudstorage

/**
 * Which files of other devices were already saved on this one, and where, so the same file isn't fetched twice by
 * mistake. A file that changed (another size or time) or moved counts as a new one. Whether the saved copy is still
 * there is the caller's to check, in its own storage.
 */
class SavedFiles(private val store: KeyValueStore) {
    /** Null when the other device can't say when the file last changed: then it can't be told from a newer one. */
    private fun key(nodeId: String, path: String, size: Long?, modified: Long?): String? {
        if (size == null || modified == null || modified <= 0) return null
        return offlineHash("$nodeId\n$size\n$modified\n$path".toByteArray(Charsets.UTF_8))
    }

    /** [place] is whatever the caller needs to find the copy again. */
    // ponytail: never tidied; about 150 bytes a file. Clear the oldest if someone ever saves tens of thousands one by one.
    fun remember(nodeId: String, path: String, size: Long?, modified: Long?, place: String) {
        key(nodeId, path, size, modified)?.let { store.edit().putString(it, place).apply() }
    }

    fun placeOf(nodeId: String, path: String, size: Long?, modified: Long?): String? = key(nodeId, path, size, modified)?.let { store.getString(it, null) }
}
