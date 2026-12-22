package com.pratham.cloudstorage

import android.content.Context
import android.os.Build
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/**
 * Finding one child of a SAF folder by name without listing the folder when that can be avoided.
 *
 * On the vivo (device run 2026-12-22) one listing of a 3 320-item camera folder cost about 6 s, whatever columns were
 * asked for, and every action on a file there (read, move to the Bin, saving an upload) looked a name up by listing:
 * reading 100 bytes of one photo took 13 s, a move to the Bin 31–96 s.
 *
 * The phone's own storage, and SD cards and USB drives it mounts, use path-like document ids
 * (`primary:DCIM/Camera/IMG_1.jpg`, `1234-ABCD:Photos`). For that provider the child's id is built from the parent's
 * and checked with one small query: it must exist, carry exactly this name, and be inside the parent. Anything else —
 * another provider, a name that differs only in case, an unexpected answer — falls back to listing the folder.
 * Matching stays exact, as `DocumentFile.findFile`'s is, and it is still SAF only, never a raw file path.
 */
internal object SafChildren {
    const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"

    private val LIST_PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    private val ONE_PROJECTION = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)

    /** The id a path-style provider gives [name] inside the folder [parentId], or null when ids are not paths. */
    fun pathStyleChildId(parentId: String, name: String): String? {
        val colon = parentId.indexOf(':')
        if (colon < 0 || name.isEmpty() || '/' in name || name == "." || name == "..") return null
        return if (colon == parentId.length - 1) parentId + name else "$parentId/$name"
    }

    /** The child of [parent] named exactly [name], or null. */
    fun find(context: Context, parent: DocumentFile, name: String): DocumentFile? =
        when (val direct = direct(context, parent, name)) {
            is Direct.Found -> direct.file
            Direct.Missing -> null
            Direct.Unknown -> scan(context, parent) { childName, _ -> childName == name }
        }

    /** The child folder of [parent] whose name equals [name] ignoring case, or null. */
    fun findFolderIgnoringCase(context: Context, parent: DocumentFile, name: String): DocumentFile? {
        (direct(context, parent, name) as? Direct.Found)?.file?.takeIf { it.isDirectory }?.let { return it }
        return scan(context, parent) { childName, mime -> mime == DocumentsContract.Document.MIME_TYPE_DIR && childName.equals(name, ignoreCase = true) }
    }

    private sealed interface Direct {
        data class Found(val file: DocumentFile) : Direct
        /** The provider says there is nothing at that path. */
        object Missing : Direct
        /** Cannot tell without listing. */
        object Unknown : Direct
    }

    private fun direct(context: Context, parent: DocumentFile, name: String): Direct {
        val parentUri = parent.uri
        if (parentUri.authority != EXTERNAL_STORAGE) return Direct.Unknown
        val parentId = runCatching { DocumentsContract.getDocumentId(parentUri) }.getOrNull() ?: return Direct.Unknown
        val childId = pathStyleChildId(parentId, name) ?: return Direct.Unknown
        val childUri = DocumentsContract.buildDocumentUriUsingTree(parentUri, childId)
        val resolver = context.contentResolver
        // The provider answers no row (or none at all) for a path with nothing at it.
        val cursor = try { resolver.query(childUri, ONE_PROJECTION, null, null, null) }
            catch (_: java.io.FileNotFoundException) { return Direct.Missing }
            catch (_: IllegalArgumentException) { return Direct.Missing }
            catch (_: Exception) { return Direct.Unknown }
            ?: return Direct.Missing
        val shownName = cursor.use { if (it.moveToFirst()) it.getString(0) else null } ?: return Direct.Missing
        // A different spelling (case-insensitive storage answering "IMG.JPG" for "img.jpg") is left to the listing.
        if (shownName != name) return Direct.Unknown
        // The parentage check exists from Android 10. Older phones list the folder instead: slower, never less strict.
        val inside = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            runCatching { DocumentsContract.isChildDocument(resolver, parentUri, childUri) }.getOrDefault(false)
        if (!inside) return Direct.Unknown
        val file = DocumentFile.fromTreeUri(context, childUri) ?: return Direct.Unknown
        // If DocumentFile did not take the document uri as given, it answered with another document: do not use it.
        return if (file.uri == childUri) Direct.Found(file) else Direct.Unknown
    }

    /** One listing: names, ids and types in a single cursor, then the handle from listFiles (two queries in all). */
    private inline fun scan(context: Context, parent: DocumentFile, matches: (String, String?) -> Boolean): DocumentFile? {
        val parentUri = parent.uri
        val parentId = runCatching { DocumentsContract.getDocumentId(parentUri) }.getOrNull() ?: return null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parentUri, parentId)
        val cursor = runCatching { context.contentResolver.query(children, LIST_PROJECTION, null, null, null) }.getOrNull() ?: return null
        val matchId = cursor.use {
            var found: String? = null
            while (found == null && it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val childName = it.getString(1) ?: continue
                if (matches(childName, it.getString(2))) found = id
            }
            found
        } ?: return null
        // The handle comes from listFiles rather than being rebuilt from a uri, which depends on the provider being
        // recognised as a documents provider (otherwise DocumentFile quietly answers with the tree's root).
        return parent.listFiles().firstOrNull { child -> runCatching { DocumentsContract.getDocumentId(child.uri) }.getOrNull() == matchId }
    }
}
