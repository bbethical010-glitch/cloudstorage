package com.pratham.cloudstorage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.InputStream

/** [DeviceTransfers.save] for a file as the Files screen lists it: its id is its path on the other device. */
fun DeviceTransfers.save(cloud: OtherCloud, document: NativeDocument, into: () -> SavedFile, destination: String?, device: String? = null, saved: (place: String?) -> Unit = {}, failed: (Exception) -> Unit) =
    save(cloud, CanonicalStoragePath.parse(document.id), document.name, document.size, into, destination, device, saved, failed)

@RequiresApi(Build.VERSION_CODES.Q)
fun DeviceTransfers.Companion.inDownloads(context: Context, document: NativeDocument): SavedFile {
    val files = context.contentResolver
    // Hidden from other apps until it is whole. A name that is taken gets a number by itself.
    val uri = files.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, document.name)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(document))
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }) ?: throw IOException("No new file")
    return object : SavedFile {
        override val place = uri.toString()
        override fun open() = files.openOutputStream(uri, "w") ?: throw IOException("Not writable")
        override fun keep() { if (files.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) != 1) throw IOException("Not kept") }
        override fun drop() { files.delete(uri, null, null) }
    }
}

/** Whether the copy at [place] is still on this phone, whole. */
fun DeviceTransfers.Companion.stillThere(context: Context, place: String, size: Long): Boolean = try {
    context.contentResolver.openFileDescriptor(Uri.parse(place), "r")?.use { it.statSize == size } == true
} catch (_: Exception) { false } // Deleted, in the bin, or no longer this app's to read: then it is fetched again.

/** [uri] is the empty file the person made for it. */
fun DeviceTransfers.Companion.at(context: Context, uri: Uri) = object : SavedFile {
    override fun open() = context.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Not writable")
    override fun keep() = Unit
    override fun drop() { DocumentsContract.deleteDocument(context.contentResolver, uri) }
}

/** A file the person picked, and its size or -1. */
fun DeviceTransfers.Companion.picked(context: Context, uri: Uri): Pair<FileToSend, Long> {
    var name: String? = null
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
        if (it.moveToFirst()) { name = it.getString(0); if (!it.isNull(1)) size = it.getLong(1) }
    }
    val file = object : FileToSend {
        override val name = name?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() } ?: "File"
        override fun open(): InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("Not readable")
    }
    return file to size
}
