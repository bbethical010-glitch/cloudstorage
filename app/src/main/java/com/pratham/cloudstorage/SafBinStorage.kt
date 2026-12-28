package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/**
 * [BinStorage] over SAF: every move goes through DocumentsContract on the selected tree, never raw file paths.
 * The Bin folder is found case-insensitively: phone storage usually ignores case, and older app versions made `.Trash`.
 * A new folder is only used if the provider kept the exact name `.trash` (a renamed copy such as `.trash (1)` would not
 * be reserved by [StorageAccessPolicy], so it is removed and the move fails instead).
 */
class SafBinStorage(private val context: Context, private val rootUri: Uri) : BinStorage {
    private val resolver get() = context.contentResolver
    private val storage = SafShareStorage(context, rootUri)

    private fun binRoot(create: Boolean): DocumentFile? {
        val root = DocumentFile.fromTreeUri(context, rootUri) ?: return null
        SafChildren.findFolderIgnoringCase(context, root, BinStore.BIN_FOLDER)?.let { return it }
        if (!create) return null
        val created = root.createDirectory(BinStore.BIN_FOLDER) ?: return null
        if (created.name != BinStore.BIN_FOLDER) { created.delete(); return null }
        return created
    }

    private fun itemFolder(id: String): DocumentFile? = binRoot(false)?.let { bin -> SafChildren.find(context, bin, id)?.takeIf { it.isDirectory } }

    override fun item(path: CanonicalStoragePath): BinStorage.Item? = storage.resolve(path)?.takeIf { it.exists() }?.let {
        BinStorage.Item(it.name ?: path.segments.last(), it.isDirectory, if (it.isDirectory) 0L else it.length())
    }

    override fun moveIntoBin(path: CanonicalStoragePath, id: String): Boolean {
        val target = storage.resolve(path) ?: return false
        val parent = storage.resolve(CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/"))) ?: return false
        val folder = binRoot(true)?.createDirectory(id) ?: return false
        val moved = runCatching { DocumentsContract.moveDocument(resolver, target.uri, parent.uri, folder.uri) }.getOrNull()
        if (moved != null) return true
        // The provider may have moved it and died before it could answer. Deleting this folder deletes what is in it, so it
        // only goes when it is known to be empty; reading it throws if the storage doesn't answer.
        if (SafListing.files(context, folder).isNotEmpty()) return true
        folder.delete()
        return false
    }

    /** One question for all names: putting something back into a folder of thousands must not ask about each of them. */
    override fun childNames(parent: CanonicalStoragePath): Set<String>? {
        val folder = storage.resolve(parent)?.takeIf { it.isDirectory } ?: return null
        return SafListing.rows(context, folder.uri, DocumentsContract.getDocumentId(folder.uri), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)) { _, row -> row.getString(1) }
            .filterNotNull().toSet()
    }

    override fun restore(id: String, name: String, parent: CanonicalStoragePath, newName: String): Boolean {
        val folder = itemFolder(id) ?: return false
        var item = SafChildren.find(context, folder, name) ?: return false
        // Rename inside the Bin first, so the move never lands on a taken name.
        if (newName != name) {
            val renamed = runCatching { DocumentsContract.renameDocument(resolver, item.uri, newName) }.getOrNull() ?: return false
            item = DocumentFile.fromSingleUri(context, renamed) ?: return false
        }
        val destination = ensureFolder(parent) ?: return false
        return runCatching { DocumentsContract.moveDocument(resolver, item.uri, folder.uri, destination.uri) }.getOrNull() != null
    }

    private fun ensureFolder(path: CanonicalStoragePath): DocumentFile? {
        var doc = DocumentFile.fromTreeUri(context, rootUri) ?: return null
        for (segment in path.segments) {
            doc = SafChildren.find(context, doc, segment)?.takeIf { it.isDirectory }
                ?: doc.createDirectory(segment)?.takeIf { it.name == segment } ?: return null
        }
        return doc
    }

    override fun erase(id: String): Boolean {
        require(BinStore.ID.matches(id))
        val folder = itemFolder(id) ?: return true
        // The provider deletes a folder with everything in it.
        return runCatching { DocumentsContract.deleteDocument(resolver, folder.uri) }.getOrDefault(false) || itemFolder(id) == null
    }

    override fun binFolders(): List<Pair<String, Long>> =
        binRoot(false)?.let { SafListing.files(context, it) }?.filter { it.isDirectory }?.mapNotNull { folder -> folder.name?.let { it to folder.lastModified() } }.orEmpty()
}

/** The one Bin per selected storage folder, shared by the server, the offline queue and the phone app. */
object NodeBin {
    fun store(context: Context, rootUri: Uri): BinStore = BinStore(
        java.io.File(context.filesDir, "bin-index-v1.json"),
        SafBinStorage(context, rootUri),
        rootKey = { offlineHash(rootUri.toString().toByteArray()) },
    )
}
