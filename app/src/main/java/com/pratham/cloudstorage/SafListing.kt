package com.pratham.cloudstorage

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import java.util.concurrent.ConcurrentHashMap

/**
 * The one way to read what is in a SAF folder: an answer that cannot be true throws [StorageNotAnsweringException].
 *
 * Android killed its own file service while memory was low, and the restarted one gave an empty list for every folder,
 * while single files still opened and nothing was missing from the drive (vivo V2238, device run 2026-12-22). Taken at
 * its word, that shows a full drive as empty, lets a check of a folder's contents pass unseen, and can make a folder
 * sync delete files. `DocumentFile.listFiles()` also turns every failed question into an empty list.
 *
 * So an empty answer is checked, by asking about something that must be there:
 *  - inside another folder of the drive that recently had something in it, or in the main folder, which holds at least
 *    the way to the folder being asked about;
 *  - for the main folder itself, about a few items it held before. They are remembered across restarts of the app,
 *    because restarting it did not help. A main folder never seen with anything in it is believed.
 */
internal object SafListing {
    private const val PREFS = "cloud_storage_app" // Left out of backups.
    private const val SEEN = "main_folder_items_seen"
    private const val SEEN_ITEMS = 3
    private val ID = arrayOf(Document.COLUMN_DOCUMENT_ID)

    /** Per drive, the smallest folder seen with something in it: the cheapest question that proves listing works. */
    private class Small(val folderId: String, val items: Int)
    private val smallest = ConcurrentHashMap<String, Small>()

    /** Every row of the folder [folderId] in the drive [tree]. Empty for a folder that is gone. The first column asked for is always the id. */
    fun <T> rows(context: Context, tree: Uri, folderId: String, columns: Array<String>, read: (id: String, row: Cursor) -> T): List<T> {
        val asked = arrayOf(Document.COLUMN_DOCUMENT_ID) + columns
        // A failed or empty answer is asked for once more: the folder may just have changed, or the service just started.
        for (attempt in 1..2) {
            val ids = ArrayList<String>()
            val rows = ArrayList<T>()
            val count = query(context, tree, folderId, asked) { cursor -> cursor.getString(0)?.let { ids += it; rows += read(it, cursor) } }
            if (count != null && count > 0) { remember(context, tree, folderId, ids); return rows }
            if (count == 0 && emptyIsTrue(context, tree, folderId)) return emptyList()
            if (count == null && gone(context, tree, folderId)) return emptyList()
        }
        throw StorageNotAnsweringException()
    }

    /** What is in [folder], as handles to use. */
    fun files(context: Context, folder: DocumentFile): List<DocumentFile> = files(context, folder, emptyArray()) { _, _ -> }.map { it.first }

    /** What is in [folder], each with what [read] made of its row (null for an item that appeared in between). */
    fun <T> files(context: Context, folder: DocumentFile, columns: Array<String>, read: (id: String, row: Cursor) -> T): List<Pair<DocumentFile, T?>> {
        val rows = LinkedHashMap<String, T>()
        rows(context, folder.uri, DocumentsContract.getDocumentId(folder.uri), columns) { id, row -> rows[id] = read(id, row) }
        if (rows.isEmpty()) return emptyList()
        // The handles come from listFiles rather than being rebuilt from an address, which depends on the provider being
        // recognised as one (otherwise DocumentFile quietly answers with the drive's main folder). It hides a failed
        // question, so an item it left out must really be gone.
        val handles = folder.listFiles().associateBy { runCatching { DocumentsContract.getDocumentId(it.uri) }.getOrNull() }
        if (rows.keys.any { it !in handles && exists(context, folder.uri, it) }) throw StorageNotAnsweringException()
        return handles.map { (id, file) -> file to id?.let(rows::get) }
    }

    /** Whether the drive still answers about this one item. Works for a single item even when listing does not. */
    fun exists(context: Context, tree: Uri, id: String): Boolean = runCatching {
        context.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, id), ID, null, null, null)?.use { it.moveToFirst() }
    }.getOrNull() == true

    private fun emptyIsTrue(context: Context, tree: Uri, folderId: String): Boolean {
        val root = rootId(tree)
        if (folderId == root) return itemsSeen(context, root(tree)).none { exists(context, tree, it) }
        val small = smallest[root(tree)]
        if (small != null && small.folderId != folderId) {
            if (hasItems(context, tree, small.folderId)) return true
            smallest.remove(root(tree), small) // Emptied or gone since, or listing is broken: the main folder decides.
        }
        return hasItems(context, tree, root) || gone(context, tree, folderId)
    }

    /** Not there any more, on a drive that still answers. A drive that says nothing at all is unplugged or stuck, not empty. */
    private fun gone(context: Context, tree: Uri, folderId: String) =
        folderId != rootId(tree) && !exists(context, tree, folderId) && exists(context, tree, rootId(tree))

    private fun hasItems(context: Context, tree: Uri, folderId: String) = (query(context, tree, folderId, ID) { } ?: 0) > 0

    /** The number of rows given to [read], or null when the question failed, was only partly answered, or the drive said it has no answer yet. */
    private fun query(context: Context, tree: Uri, folderId: String, columns: Array<String>, read: (Cursor) -> Unit): Int? = try {
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId), columns, null, null, null)?.use { cursor ->
            val extras = cursor.extras
            if (extras?.getBoolean(DocumentsContract.EXTRA_LOADING, false) == true || extras?.containsKey(DocumentsContract.EXTRA_ERROR) == true) return@use null
            var seen = 0
            while (cursor.moveToNext()) { seen++; read(cursor) }
            seen.takeIf { it == cursor.count }
        }
    } catch (stopped: kotlinx.coroutines.CancellationException) { throw stopped }
      catch (refused: NativeFileProblem) { throw refused }
      catch (_: Exception) { null }

    private fun remember(context: Context, tree: Uri, folderId: String, ids: List<String>) {
        val drive = root(tree)
        if (folderId != rootId(tree)) {
            val known = smallest[drive]
            if (known == null || ids.size < known.items) smallest[drive] = Small(folderId, ids.size)
            return
        }
        // Written only when an item it remembers is gone (or nothing is remembered yet), not on every listing.
        val seen = itemsSeen(context, drive)
        if (seen.isNotEmpty() && ids.toHashSet().containsAll(seen)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(SEEN, (listOf(drive) + ids.take(SEEN_ITEMS)).joinToString("\n")).apply()
    }

    private fun itemsSeen(context: Context, drive: String): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SEEN, null)?.split("\n")
            ?.takeIf { it.first() == drive }?.drop(1).orEmpty()

    private fun rootId(tree: Uri): String = DocumentsContract.getTreeDocumentId(tree)
    private fun root(tree: Uri): String = "${tree.authority}/${rootId(tree)}"

    /** For tests: what one run of the app has learnt; the remembered main folder items stay. */
    internal fun forgetThisRun() = smallest.clear()
}
