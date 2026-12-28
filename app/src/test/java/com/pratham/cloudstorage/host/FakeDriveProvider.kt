package com.pratham.cloudstorage.host

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException

/** An Android drive over a temporary folder: document ids are "primary:<relative path>", times are fixed. */
class FakeDriveProvider : DocumentsProvider() {
    override fun onCreate() = true

    private fun file(id: String): File = id.substringAfter(':').let { if (it.isEmpty()) root else File(root, it) }
    private fun id(file: File): String = "primary:" + (if (file == root) "" else file.relativeTo(root).invariantSeparatorsPath)
    private fun row(cursor: MatrixCursor, file: File) {
        val row = cursor.newRow()
        cursor.columnNames.forEach { column ->
            row.add(column, when (column) {
                Document.COLUMN_DOCUMENT_ID -> id(file)
                Document.COLUMN_DISPLAY_NAME -> if (file == root) "Pen drive" else file.name
                Document.COLUMN_MIME_TYPE -> mime(file)
                Document.COLUMN_SIZE -> if (file.isDirectory) 0L else file.length()
                Document.COLUMN_LAST_MODIFIED -> FIXED_TIME
                Document.COLUMN_FLAGS -> Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_MOVE or
                    if (file.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE
                else -> null
            })
        }
    }
    private fun mime(file: File) = when {
        file.isDirectory -> Document.MIME_TYPE_DIR
        file.extension == "txt" -> "text/plain"
        file.extension == "jpg" -> "image/jpeg"
        else -> "application/octet-stream"
    }
    private fun columns(projection: Array<out String>?) = projection?.map { it }?.toTypedArray() ?: arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)
    private fun existing(id: String) = file(id).also { if (!it.exists()) throw FileNotFoundException(id) }

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf("root_id"))
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(columns(projection)).also { questions.incrementAndGet(); row(it, existing(documentId)) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(columns(projection)).also { cursor -> questions.incrementAndGet(); check(parentDocumentId != failing) { "unreadable" }; existing(parentDocumentId).listFiles().orEmpty().filter { !silent }.sortedBy { order(it.name) }.forEach { row(cursor, it) } }
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
        ParcelFileDescriptor.open(existing(documentId), ParcelFileDescriptor.parseMode(mode))
    override fun isChildDocument(parentDocumentId: String, documentId: String) = file(documentId).startsWith(file(parentDocumentId))
    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val target = File(existing(parentDocumentId), displayName)
        check(!target.exists()) { "exists" }
        if (mimeType == Document.MIME_TYPE_DIR) check(target.mkdir()) else check(target.createNewFile())
        return id(target)
    }
    override fun deleteDocument(documentId: String) { check(existing(documentId).deleteRecursively()) }
    override fun renameDocument(documentId: String, displayName: String): String {
        val source = existing(documentId); val target = File(source.parentFile, displayName)
        check(!target.exists() && source.renameTo(target)); return id(target)
    }
    override fun moveDocument(sourceDocumentId: String, sourceParentDocumentId: String, targetParentDocumentId: String): String {
        val source = existing(sourceDocumentId); val target = File(existing(targetParentDocumentId), source.name)
        check(!target.exists() && source.renameTo(target))
        check(!loseMoveReply) { "the file service died before it could answer" }
        return id(target)
    }

    companion object {
        const val AUTHORITY = "com.pratham.cloudstorage.test.drive"
        const val FIXED_TIME = 1_700_000_000_000L
        lateinit var root: File
        /** How many questions the drive was asked; each is a call to another process on a real phone. */
        val questions = java.util.concurrent.atomic.AtomicInteger()
        /** Every folder lists as empty while single items still answer, as on the vivo V2238 after Android restarted its file service. */
        @Volatile var silent = false
        /** A move is carried out, but its answer never arrives. */
        @Volatile var loseMoveReply = false
        /** The document id of one folder that fails to list; everything else answers. */
        @Volatile var failing: String? = null
        /** Listing order by name; a test with random names supplies stable ones. */
        var order: (String) -> String = { it }
    }
}

/** Robolectric's resolver still makes the pre-Android 8 query call, which [DocumentsProvider] refuses; this passes it on in today's form. */
class FakeDriveGateway : ContentProvider() {
    private val drive = FakeDriveProvider()
    override fun attachInfo(context: Context?, info: ProviderInfo?) { super.attachInfo(context, info); drive.attachInfo(context, info) }
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
        drive.query(uri, projection, Bundle.EMPTY, null)
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = drive.call(method, arg, extras)
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = drive.openFile(uri, mode)
    override fun getType(uri: Uri): String? = drive.getType(uri)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
