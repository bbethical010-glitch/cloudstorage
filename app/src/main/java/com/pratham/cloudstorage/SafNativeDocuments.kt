package com.pratham.cloudstorage

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/** A null/failed/loading provider query is an error, never an empty successful listing. */
internal class SafNativeDocuments(private val context: Context, private val tree: Uri) : NativeDocuments {
    private val resolver get() = context.contentResolver
    private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)

    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun query(target: Uri): List<NativeDocument> {
        val cursor = resolver.query(target, columns, null, null, null)
            ?: throw NativeFileProblem(
                "The storage provider is unavailable. Retry or choose a folder again.",
                NativeFilesErrorKind.PROVIDER_UNAVAILABLE
            )
        return cursor.use {
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING, false))
                throw NativeFileProblem(
                    "The storage provider is still loading. Tap Refresh to retry.",
                    NativeFilesErrorKind.PROVIDER_UNAVAILABLE
                )
            if (it.extras.containsKey(DocumentsContract.EXTRA_ERROR))
                throw NativeFileProblem(
                    "The storage provider reported an error. Tap Refresh or choose another folder.",
                    NativeFilesErrorKind.PROVIDER_UNAVAILABLE
                )
            val result = ArrayList<NativeDocument>()
            while (it.moveToNext()) result += metadata(it)
            result
        }
    }

    private fun metadata(cursor: Cursor): NativeDocument {
        fun text(column: String): String = cursor.getString(cursor.getColumnIndexOrThrow(column))
            ?: throw NativeFileProblem("The storage provider returned incomplete file metadata.")
        fun number(column: String): Long? {
            val index = cursor.getColumnIndexOrThrow(column)
            return if (cursor.isNull(index)) null else cursor.getLong(index).takeIf { it >= 0 }
        }
        val flags = number(Document.COLUMN_FLAGS) ?: 0
        val mime = text(Document.COLUMN_MIME_TYPE)
        return NativeDocument(text(Document.COLUMN_DOCUMENT_ID), text(Document.COLUMN_DISPLAY_NAME),
            mime == Document.MIME_TYPE_DIR, number(Document.COLUMN_SIZE), number(Document.COLUMN_LAST_MODIFIED), mime,
            flags and Document.FLAG_DIR_SUPPORTS_CREATE.toLong() != 0L,
            flags and Document.FLAG_SUPPORTS_RENAME.toLong() != 0L,
            flags and Document.FLAG_SUPPORTS_DELETE.toLong() != 0L,
            flags and Document.FLAG_SUPPORTS_MOVE.toLong() != 0L)
    }

    private fun document(target: Uri): NativeDocument = query(target).singleOrNull()
        ?: throw NativeFileProblem("The file or folder is unavailable. Refresh or choose a folder again.")

    override fun root(): NativeDocument = document(uri(DocumentsContract.getTreeDocumentId(tree)))
    override fun children(directory: NativeDocument): List<NativeDocument> {
        return try {
            SafListing.rows(context, tree, directory.id, columns.drop(1).toTypedArray()) { _, row -> // The id is always asked for.
                if (row.count > NativeFileRepository.MAX_CHILDREN)
                    throw NativeFileProblem("Folder exceeds the 10,000 entry limit. Choose a smaller folder.")
                metadata(row)
            }
        } catch (_: StorageNotAnsweringException) {
            throw NativeFileProblem("The storage is not answering about this folder. Tap Refresh to retry.", NativeFilesErrorKind.PROVIDER_UNAVAILABLE)
        }
    }
    override fun createDirectory(parent: NativeDocument, name: String): NativeDocument {
        val created = DocumentsContract.createDocument(resolver, uri(parent.id), Document.MIME_TYPE_DIR, name)
            ?: throw NativeFileProblem("The provider did not confirm folder creation.")
        return document(created)
    }
    override fun rename(document: NativeDocument, name: String): NativeDocument {
        val renamed = DocumentsContract.renameDocument(resolver, uri(document.id), name)
            ?: throw NativeFileProblem("The provider did not confirm renaming.")
        return document(renamed)
    }
    override fun delete(document: NativeDocument) {
        if (!DocumentsContract.deleteDocument(resolver, uri(document.id)))
            throw NativeFileProblem("The provider did not confirm deletion.")
    }
    override fun move(document: NativeDocument, from: NativeDocument, to: NativeDocument): NativeDocument {
        val moved = DocumentsContract.moveDocument(resolver, uri(document.id), uri(from.id), uri(to.id))
            ?: throw NativeFileProblem("The provider did not confirm the move.")
        return document(moved)
    }
    override fun readUri(document: NativeDocument): String = uri(document.id).toString()
    override fun reread(document: NativeDocument): NativeDocument = document(uri(document.id))
}
