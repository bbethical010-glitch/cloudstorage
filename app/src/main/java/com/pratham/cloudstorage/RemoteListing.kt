package com.pratham.cloudstorage

import com.google.gson.JsonParser

/** Parses the actual paginated /api/files contract, never treating a partial page as a full folder. */
internal object RemoteListing {
    const val PAGE_SIZE = 100
    const val MAX_ENTRIES = 10_000
    data class Page(val items: List<RemoteFile>, val hasMore: Boolean)

    fun parse(body: ByteArray, parent: CanonicalStoragePath, offset: Int): Page {
        val value = JsonParser.parseString(String(body, Charsets.UTF_8)).asJsonObject
        require(value["offset"]?.asInt == offset) { "Remote listing offset changed" }
        val array = value.getAsJsonArray("items") ?: error("Remote listing items missing")
        val total = value["total"]?.asInt ?: error("Remote listing total missing")
        require(total in offset..MAX_ENTRIES && array.size() <= PAGE_SIZE && offset + array.size() <= total) { "Remote folder exceeds limits or changed" }
        val more = value["hasMore"]?.asBoolean ?: error("Remote listing continuation missing")
        require(more == (offset + array.size() < total) && (!more || array.size() > 0)) { "Invalid remote continuation" }
        val items = array.map { entry ->
            val file = entry.asJsonObject
            val name = file["name"]?.asString ?: error("Remote file name missing")
            val child = parent.child(name)
            require(CanonicalStoragePath.parse(file["path"].asString) == child) { "Invalid remote entry path" }
            val size = file["size"]?.asLong ?: error("Remote file size missing")
            require(size >= 0)
            RemoteFile(file["id"]?.asString.orEmpty(), name, child.relative, file["isDirectory"].asBoolean,
                size, file["lastModified"]?.asLong ?: 0, file["mimeType"]?.takeUnless { it.isJsonNull }?.asString)
        }
        require(items.map { it.path }.distinct().size == items.size) { "Duplicate remote paths" }
        return Page(items, more)
    }
}
