package com.pratham.cloudstorage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Where a file from another device is kept on this phone. It counts as kept only after [keep]. */
interface SavedFile {
    fun open(): OutputStream
    fun keep()
    fun drop()
    /** Where to find it again later (its address), or null if this app won't be allowed to look. */
    val place: String? get() = null
}

/**
 * Files on their way between this phone and another device. They go on when the screen is left, and end with the app: the
 * cloud's own notification keeps the app running while the cloud is on, nothing else does.
 */
class DeviceTransfers(
    private val tracker: TransferTracker = TransferManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis
) {
    /** More at once only makes each one slower. */
    private val turns = Semaphore(2)

    private fun start(name: String, size: Long, saving: Boolean, destination: String?, failed: (Exception) -> Unit, work: suspend ((Long) -> Unit) -> Long): Job {
        val id = "device-${UUID.randomUUID()}"
        lateinit var job: Job
        fun show() = tracker.startTransfer(id, name, size, isDownload = saving, source = TransferSource.OTHER_DEVICE, cancel = { job.cancel() }, scope = TransferScope(destination = destination))
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                turns.withPermit {
                    show() // Of a very long row not all were shown yet.
                    NodeActivity.begin().use {
                        var told = 0L
                        val count = work { sent -> clock().let { if (it - told >= PROGRESS_MS) { told = it; tracker.updateProgress(id, sent) } } }
                        // Checked already, against what the other device says.
                        tracker.finish(id, TransferStatus.COMPLETED, 200, count, null, validateCompletion = false)
                    }
                }
            } catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) {
                DebugEventLogger.failure(if (saving) "OTHER_DEVICE_SAVE" else "OTHER_DEVICE_SEND", error)
                tracker.finish(id, TransferStatus.FAILED)
                failed(error)
            }
        }
        // Also when it is stopped before its turn came.
        job.invokeOnCompletion { if (it is CancellationException) tracker.finish(id, TransferStatus.CANCELLED) }
        show()
        job.start()
        return job
    }

    /** Fetches [document] from [cloud] into [into]. [destination] says where that is, when this app chose it. */
    fun save(cloud: OtherCloud, document: NativeDocument, into: () -> SavedFile, destination: String?, saved: (place: String?) -> Unit = {}, failed: (Exception) -> Unit): Job =
        start(document.name, document.size ?: -1, saving = true, destination, failed) { progress ->
            fun <T> here(work: () -> T): T = try { work() } catch (error: Exception) { throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, error.javaClass.simpleName, error) }
            val file = here(into)
            var kept = false
            try {
                val out = here { file.open() }
                val count = out.use { cloud.download(CanonicalStoragePath.parse(document.id), document.size ?: 0, it, counted = true, progress = progress) }
                here { file.keep() }
                kept = true
                saved(file.place)
                count
            } finally { if (!kept) runCatching { file.drop() }.onFailure { DebugEventLogger.failure("OTHER_DEVICE_SAVE_CLEANUP", it) } }
        }

    /** Sends [file] into [folder] on the other device. */
    fun send(cloud: OtherCloud, file: FileToSend, size: Long, folder: CanonicalStoragePath, arrived: () -> Unit, failed: (Exception) -> Unit): Job =
        start(file.name, size, saving = false, null, failed) { progress ->
            var whole = 0L
            cloud.upload(file, folder, { sent, total -> whole = total; progress(sent) })
            arrived()
            whole
        }

    companion object {
        private const val PROGRESS_MS = 200L
        /** One for the whole app, so leaving the screen stops nothing. */
        val shared by lazy { DeviceTransfers() }

        @RequiresApi(Build.VERSION_CODES.Q)
        fun inDownloads(context: Context, document: NativeDocument): SavedFile {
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
        fun stillThere(context: Context, place: String, size: Long): Boolean = try {
            context.contentResolver.openFileDescriptor(Uri.parse(place), "r")?.use { it.statSize == size } == true
        } catch (_: Exception) { false } // Deleted, in the bin, or no longer this app's to read: then it is fetched again.

        /** [uri] is the empty file the person made for it. */
        fun at(context: Context, uri: Uri) = object : SavedFile {
            override fun open() = context.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Not writable")
            override fun keep() = Unit
            override fun drop() { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }

        /** A file the person picked, and its size or -1. */
        fun picked(context: Context, uri: Uri): Pair<FileToSend, Long> {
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
    }
}
