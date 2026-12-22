package com.pratham.cloudstorage

import android.app.usage.StorageStatsManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** The folder or drive chosen on the phone, as [HostStorage]: every read and change goes through the selected SAF tree. */
class SafHostStorage(private val context: Context, private val rootUri: Uri) : HostStorage {
    private val resolver get() = context.contentResolver

    override val rootId: String = rootUri.toString()

    override fun available(): Boolean =
        context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).getString("selected_uri", null) == rootId &&
            resolver.persistedUriPermissions.any { it.uri == rootUri && it.isReadPermission && it.isWritePermission }

    override fun root(): HostNode? = DocumentFile.fromTreeUri(context, rootUri)?.let { Node(it) }

    /** One query per path segment; a DocumentFile walk would cost a query per sibling. */
    override fun folderId(path: String): String? {
        var currentDocId = DocumentsContract.getTreeDocumentId(rootUri) ?: return null
        val segments = runCatching { CanonicalStoragePath.parse(path).segments }.getOrNull() ?: return null
        for (segment in segments) {
            if (segment == ".." || segment == ".") return null
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, currentDocId)
            currentDocId = resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
                var id: String? = null
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == segment) {
                        id = cursor.getString(idIdx)
                        break
                    }
                }
                id
            } ?: return null
        }
        return currentDocId
    }

    override fun list(folderId: String): List<HostEntry> {
        val entries = mutableListOf<HostEntry>()
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, folderId),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED),
            null, null, null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val name = (if (nameIdx != -1) cursor.getString(nameIdx) else null) ?: continue
                val id = if (idIdx != -1) cursor.getString(idIdx) else ""
                val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else ""
                entries += HostEntry(
                    id = DocumentsContract.buildDocumentUriUsingTree(rootUri, id).toString(),
                    name = name,
                    mimeType = mime,
                    isDirectory = mime == Document.MIME_TYPE_DIR,
                    size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else 0L,
                    lastModified = if (modIdx != -1) cursor.getLong(modIdx) else 0L
                )
            }
        }
        return entries
    }

    override fun mimeTypeForExtension(extension: String): String? = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)

    override fun capacity(): HostCapacity {
        val volume = DocumentsContract.getTreeDocumentId(rootUri)?.substringBefore(":") ?: "primary"
        try {
            val stats = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val uuid = if (volume.equals("primary", ignoreCase = true)) StorageManager.UUID_DEFAULT else java.util.UUID.fromString(volume)
            return HostCapacity(stats.getTotalBytes(uuid), stats.getFreeBytes(uuid))
        } catch (e: Exception) {
            // Expected for SD cards and pen drives: their volume IDs ("1A2B-3C4D") aren't UUIDs.
            Log.d("SafHostStorage", "StorageStatsManager can't size this drive (${e::class.simpleName}); using its folder")
        }
        try {
            volumeDirectory(volume)?.let { directory ->
                val stat = StatFs(directory.absolutePath)
                return HostCapacity(stat.blockCountLong * stat.blockSizeLong, stat.availableBlocksLong * stat.blockSizeLong)
            }
            Log.e("SafHostStorage", "No mounted volume matches the chosen drive")
        } catch (e: Exception) {
            Log.e("SafHostStorage", "The drive's size is unavailable (${e::class.simpleName})")
        }
        return HostCapacity(0L, 0L)
    }

    /** The mounted folder of [volume], "primary" for built-in storage. Needs Android 11. */
    private fun volumeDirectory(volume: String): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        return manager.storageVolumes.firstOrNull { candidate ->
            candidate.uuid?.equals(volume, ignoreCase = true) ?: volume.equals("primary", ignoreCase = true)
        }?.directory
    }

    override fun availableBytes(): Long? = fileSystem("available") { it.availableBytes }
    override fun totalBytes(): Long? = fileSystem("total") { it.totalBytes }

    private fun fileSystem(what: String, read: (StatFs) -> Long): Long? {
        val path = fileSystemPath() ?: return null
        return try {
            read(StatFs(path))
        } catch (e: Exception) {
            Log.w("SafHostStorage", "Unable to read $what bytes with StatFs (${e::class.simpleName})")
            null
        }
    }

    private fun fileSystemPath(): String? {
        val treeDocumentId = runCatching { DocumentsContract.getTreeDocumentId(rootUri) }.getOrNull()
        if (!treeDocumentId.isNullOrBlank()) {
            val relativePath = treeDocumentId.substringAfter(":", "").trim('/')
            volumeRoot(treeDocumentId.substringBefore(":", "primary"))?.let { root ->
                return if (relativePath.isBlank()) root.absolutePath else File(root, relativePath).absolutePath
            }
        }
        return rootUri.path?.takeIf { it.isNotBlank() }
    }

    private fun volumeRoot(volume: String): File? {
        if (volume.equals("primary", ignoreCase = true)) return Environment.getExternalStorageDirectory()
        return try {
            volumeDirectory(volume)
        } catch (e: Exception) {
            Log.w("SafHostStorage", "Unable to resolve the drive's folder (${e::class.simpleName})")
            null
        }
    }

    /** What the provider said about a document in its folder's listing. */
    private class Listed(val name: String?, val mimeType: String?, val size: Long, val lastModified: Long)

    /**
     * The rows of [folder] by document id. DocumentFile asks the provider again for every property of every file:
     * checking a 3 000-file folder before moving it to the Bin took about a minute that way (device run 2026-12-22).
     */
    private fun listed(folder: DocumentFile): Map<String, Listed> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder.uri, DocumentsContract.getDocumentId(folder.uri))
        val rows = HashMap<String, Listed>()
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                rows[id] = Listed(cursor.getString(1), cursor.getString(2), cursor.getLong(3), cursor.getLong(4))
            }
        }
        return rows
    }

    private inner class Node(private val file: DocumentFile, private val listed: Listed? = null) : HostNode {
        override val id: String get() = file.uri.toString()
        override val name: String? get() = if (listed != null) listed.name else file.name
        override val isDirectory: Boolean get() = if (listed != null) listed.mimeType == Document.MIME_TYPE_DIR else file.isDirectory
        // As DocumentFile has it: an item without a type is neither a file nor a folder.
        override val isFile: Boolean get() = if (listed != null) !listed.mimeType.isNullOrEmpty() && !isDirectory else file.isFile
        override val size: Long get() = listed?.size ?: file.length()
        override val lastModified: Long get() = listed?.lastModified ?: file.lastModified()
        override val mimeType: String? get() = if (listed != null) listed.mimeType?.takeIf { it != Document.MIME_TYPE_DIR } else file.type
        override fun exists() = file.exists()
        override fun canRead() = file.canRead()
        override fun children(): List<HostNode> {
            val rows = runCatching { listed(file) }.getOrDefault(emptyMap())
            // The handles come from listFiles; an item the second read did not have answers for itself.
            return file.listFiles().map { child -> Node(child, runCatching { rows[DocumentsContract.getDocumentId(child.uri)] }.getOrNull()) }
        }
        override fun child(name: String): HostNode? = SafChildren.find(context, file, name)?.let { Node(it) }
        override fun input() = resolver.openInputStream(file.uri)
        override fun output() = resolver.openOutputStream(file.uri, "w")
        override fun createFolder(name: String): HostNode? = file.createDirectory(name)?.let { Node(it) }
        override fun createFile(mimeType: String, name: String): HostNode? = file.createFile(mimeType, name)?.let { Node(it) }
        override fun renameTo(name: String) = file.renameTo(name)
        override fun moveTo(parent: HostNode, folder: HostNode): Boolean =
            DocumentsContract.moveDocument(resolver, file.uri, Uri.parse(parent.id), Uri.parse(folder.id)) != null
        override fun delete() = file.delete()
    }
}
