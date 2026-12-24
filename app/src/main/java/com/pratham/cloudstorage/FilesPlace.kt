package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Where the files on screen are, for looking into them: this phone's folder, or another device. */
interface FilesPlace {
    /** Tells places apart: two devices can hold the same path. */
    val key: String
    /** What this phone calls the device; null for this phone itself. */
    val device: String?
    /** A small JPEG of the file, or null when there is none. */
    suspend fun picture(context: Context, document: NativeDocument, pixels: Int): ByteArray?
    /** The whole file, at an address Android can read here. */
    suspend fun file(context: Context, document: NativeDocument): Uri
    /** At most the first [bytes] of the file. */
    suspend fun beginning(context: Context, document: NativeDocument, bytes: Int): ByteArray
    /** Where a player reads the file from, and what it must send along. */
    fun media(document: NativeDocument): Pair<Uri, Map<String, String>>
}

/** The folder this phone puts online. Everything is read straight from the drive. */
data class PhoneFolder(val tree: Uri) : FilesPlace {
    override val key get() = tree.toString()
    override val device: String? get() = null
    /** Null when the folder's address or the file's can't be used: what is on screen then goes without, and never ends the app. */
    private fun address(document: NativeDocument): Uri? = try { DocumentsContract.buildDocumentUriUsingTree(tree, document.id) }
        catch (error: IllegalArgumentException) { DebugEventLogger.failure("FILE_ADDRESS", error); null }
    override suspend fun picture(context: Context, document: NativeDocument, pixels: Int): ByteArray? = address(document)?.let {
        FileThumbnails.jpeg(context, it, document.name, document.mimeType, document.modified ?: 0, document.size ?: 0, pixels)
    }
    override suspend fun file(context: Context, document: NativeDocument) = address(document) ?: throw IOException("No address")
    override suspend fun beginning(context: Context, document: NativeDocument, bytes: Int): ByteArray =
        (context.contentResolver.openInputStream(file(context, document)) ?: throw IOException("Not readable")).use { input ->
            val read = ByteArray(bytes)
            var count = 0
            while (count < bytes) { val more = input.read(read, count, bytes - count); if (more < 0) break; count += more }
            read.copyOf(count)
        }
    // The player says that it can't play an empty address.
    override fun media(document: NativeDocument) = (address(document) ?: Uri.EMPTY) to emptyMap<String, String>()
}

/** Too large to fetch only to look at it. */
class TooLargeToShow : IOException("Too large to show")

/**
 * Another device's files. Photos and PDFs are fetched whole into a bounded cache before they are shown; songs and videos
 * play as they arrive, and of a text only its beginning is fetched.
 */
class OtherDeviceFiles(val nodeId: String, override val device: String, private val pictures: Boolean, private val cloud: OtherCloud, cacheDir: File) : FilesPlace {
    override val key get() = "device:$nodeId"
    private val folder = folder(cacheDir, nodeId)
    private val fetching = ConcurrentHashMap<String, Mutex>()
    private val pictureTurns = Semaphore(3)
    @Volatile private var pictureFailed = false

    override suspend fun picture(context: Context, document: NativeDocument, pixels: Int): ByteArray? {
        if (!pictures) return null
        return try { pictureTurns.withPermit { cloud.picture(document.id, pixels.coerceIn(64, 640)) } }
        catch (problem: OtherCloudProblem) {
            // Once is enough to know: a folder has hundreds of them.
            if (!pictureFailed) { pictureFailed = true; DebugEventLogger.log("OTHER_DEVICE_PICTURE ${problem.kind} ${problem.code}") }
            null
        }
    }

    /** Named by a fingerprint, so the cache doesn't tell what was looked at. A changed file gets another one. */
    private fun cached(document: NativeDocument): File {
        val ending = document.name.substringAfterLast('.', "").lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "file"
        return File(folder, offlineHash("${document.id}|${document.size}|${document.modified}".toByteArray()) + ".$ending")
    }

    suspend fun fetch(document: NativeDocument): File {
        if ((document.size ?: 0) > MAX_FILE) throw TooLargeToShow()
        val file = cached(document)
        return fetching.getOrPut(file.name) { Mutex() }.withLock {
            withContext(Dispatchers.IO) {
                if (file.isFile) { file.setLastModified(System.currentTimeMillis()); return@withContext file }
                if (!folder.isDirectory && !folder.mkdirs()) throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, "CACHE_FOLDER")
                val part = File(folder, file.name + ".part")
                try {
                    val out = try { part.outputStream() } catch (error: IOException) { throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, "CACHE_FILE", error) }
                    out.use { cloud.download(CanonicalStoragePath.parse(document.id), document.size ?: 0, it, counted = false) }
                    if (!part.renameTo(file)) throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, "CACHE_RENAME")
                } finally { part.delete() }
                trim(folder.parentFile!!, file)
                file
            }
        }
    }

    override suspend fun file(context: Context, document: NativeDocument): Uri = Uri.fromFile(fetch(document))
    override suspend fun beginning(context: Context, document: NativeDocument, bytes: Int) = cloud.beginning(document.id, document.size ?: 0, bytes)
    // Asking for a part from the start makes the answer say how long the whole is, which a player needs to jump.
    override fun media(document: NativeDocument) = Uri.parse(cloud.mediaAddress(document.id)) to cloud.mediaHeaders() + ("Range" to "bytes=0-")

    /** An address for another app, under the file's own name. */
    suspend fun forOtherApps(context: Context, document: NativeDocument): Pair<Uri, String> {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fetch(document), document.name)
        return uri to mimeOf(document)
    }

    companion object {
        const val MAX_FILE = 100L * 1024 * 1024
        private const val MAX_CACHE = 200L * 1024 * 1024
        private fun root(cacheDir: File) = File(cacheDir, "other-devices")
        private fun folder(cacheDir: File, nodeId: String) = File(root(cacheDir), offlineHash(nodeId.toByteArray()).take(16))
        /** What was looked at on a device leaves with the device. */
        fun forget(cacheDir: File, nodeId: String) {
            if (!folder(cacheDir, nodeId).deleteRecursively()) DebugEventLogger.log("OTHER_DEVICE_CACHE not_emptied")
        }
        /** The files looked at longest ago go first. */
        internal fun trim(root: File, keep: File, max: Long = MAX_CACHE) {
            val files = root.walkTopDown().filter { it.isFile && !it.name.endsWith(".part") }.sortedBy { it.lastModified() }.toList()
            var total = files.sumOf { it.length() }
            for (file in files) { if (total <= max) break; if (file == keep) continue; total -= file.length(); file.delete() }
        }
    }
}

/** The type other apps are told; many drives only know "a file". */
internal fun mimeOf(document: NativeDocument): String = document.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
    ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(document.name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
