package com.pratham.cloudstorage

import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * What was on the drive when it was last read, so that Recent, Favorites and search have something to show while a
 * large drive is read again after a start. No file's content, and in a private file that is never backed up or reported.
 */
internal class SavedIndex(context: Context, private val root: String) {
    data class Content(val files: List<IndexEntry>, val folders: List<IndexEntry>, val ids: Map<String, String>)

    private val file = File(context.noBackupFilesDir, "drive-index-v1.gz")
    private var last: Content? = null

    /** Null when nothing was kept for this folder, or it can't be read. */
    @Synchronized fun load(): Content? {
        if (!file.exists()) return null
        return try {
            DataInputStream(GZIPInputStream(file.inputStream()).buffered()).use { data ->
                if (data.readUTF() != root) return null
                val ids = HashMap<String, String>()
                fun entries() = List(data.readInt()) {
                    val path = data.readUTF(); val name = data.readUTF(); val type = data.readUTF()
                    val entry = IndexEntry(name, path, type.ifEmpty { null }, data.readLong(), data.readLong(), name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
                    ids[path] = data.readUTF()
                    entry
                }
                Content(entries(), entries(), ids)
            }.also { last = it }
        } catch (error: Exception) {
            DebugEventLogger.failure("SAVED_INDEX_READ", error)
            file.delete()
            null
        }
    }

    @Synchronized fun save(content: Content) {
        if (content == last && file.exists()) return
        val next = File(file.parentFile, file.name + ".tmp")
        try {
            DataOutputStream(GZIPOutputStream(next.outputStream()).buffered()).use { data ->
                data.writeUTF(root)
                for (entries in listOf(content.files, content.folders)) {
                    data.writeInt(entries.size)
                    for (entry in entries) {
                        data.writeUTF(entry.path); data.writeUTF(entry.name); data.writeUTF(entry.mimeType.orEmpty())
                        data.writeLong(entry.size); data.writeLong(entry.modifiedAt); data.writeUTF(content.ids[entry.path].orEmpty())
                    }
                }
            }
            if (!next.renameTo(file)) throw IOException("The list could not be put in place")
            last = content
        } catch (error: Exception) {
            // Only the next start is slower without it.
            DebugEventLogger.failure("SAVED_INDEX_WRITE", error)
            next.delete()
        }
    }
}
