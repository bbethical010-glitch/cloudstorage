package com.pratham.cloudstorage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Point
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import android.util.LruCache
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import java.io.ByteArrayOutputStream
import java.util.concurrent.Semaphore

/**
 * Small pictures of files, for the console's cards and the app's own Files list: photos, a frame of a video, the first
 * page of a PDF, the cover inside a song. Made on the phone from the file itself, so nothing large is sent for them.
 */
object FileThumbnails {
    /** Decoding a photo takes many megabytes for a moment: two at a time keeps a page of them from filling the memory. */
    private val turns = Semaphore(2, true)
    private val kept = object : LruCache<String, ByteArray>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size.coerceAtLeast(64)
    }
    private val NONE = ByteArray(0)
    /** Larger pictures than this are not opened just for a card. */
    private const val MAX_SOURCE_PIXELS = 150_000_000L

    fun supports(type: FileTypeClass): Boolean =
        type == FileTypeClass.IMAGE || type == FileTypeClass.VIDEO || type == FileTypeClass.PDF || type == FileTypeClass.AUDIO

    /** A JPEG at most [maxPixels] on its longest side, or null when this file has no picture. Blocks; never throws. */
    fun jpeg(context: Context, uri: Uri, name: String, mimeType: String?, modified: Long, size: Long, maxPixels: Int): ByteArray? {
        val type = fileTypeClassOf(false, mimeType, name)
        if (!supports(type)) return null
        val key = "$uri|$modified|$size|$maxPixels"
        kept.get(key)?.let { return it.takeIf { found -> found !== NONE } }
        turns.acquire()
        try {
            kept.get(key)?.let { return it.takeIf { found -> found !== NONE } }
            val picture = try { draw(context, uri, type, maxPixels) }
                catch (e: Exception) { Log.i("FileThumbnails", "No picture for a ${type.name.lowercase()} file (${e::class.simpleName})"); null }
                catch (_: OutOfMemoryError) { return null } // Not the file's fault: do not remember it.
            val bytes = picture?.let(::encode)
            // "None" is remembered too, or a folder of broken files would be tried again on every look.
            kept.put(key, bytes ?: NONE)
            return bytes
        } finally { turns.release() }
    }

    private fun draw(context: Context, uri: Uri, type: FileTypeClass, max: Int): Bitmap? = when (type) {
        FileTypeClass.IMAGE -> image(context, uri, max)
        FileTypeClass.VIDEO -> media(context, uri) { retriever ->
            // A second in: the very first frame is often black.
            (retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: retriever.frameAtTime)
        }
        FileTypeClass.AUDIO -> media(context, uri) { it.embeddedPicture?.let { art -> sampled(art, max) } }
        FileTypeClass.PDF -> context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
            PdfRenderer(file).use { pdf -> if (pdf.pageCount == 0) null else pdf.openPage(0).use { page(it, max) } }
        }
        else -> null
    }?.let { fit(it, max) }

    /** [page] drawn on white, [max] on its longest side. */
    fun page(page: PdfRenderer.Page, max: Int): Bitmap {
        val scale = max.toFloat() / maxOf(page.width, page.height, 1)
        val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE) // PDF pages are see-through where nothing is printed.
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    /** The picture the right way up, decoded close to [max] on its longest side rather than in full. */
    fun image(context: Context, uri: Uri, max: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val (width, height) = info.size.width to info.size.height
                require(width.toLong() * height <= MAX_SOURCE_PIXELS) { "Too large" }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = max.toFloat() / maxOf(width, height, 1)
                if (scale < 1f) decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            }
        } else if (uri.scheme == "file") file(uri.path!!, max) // Another device's picture, fetched into the cache.
        else DocumentsContract.getDocumentThumbnail(context.contentResolver, uri, Point(max, max), null)

    private fun file(path: String, max: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, size)
        require(size.outWidth.toLong() * size.outHeight <= MAX_SOURCE_PIXELS) { "Too large" }
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= max) sample *= 2
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
    }

    private fun media(context: Context, uri: Uri, read: (MediaMetadataRetriever) -> Bitmap?): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try { retriever.setDataSource(context, uri); read(retriever) } finally { retriever.release() }
    }

    private fun sampled(bytes: ByteArray, max: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= max) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun fit(bitmap: Bitmap, max: Int): Bitmap {
        val scale = max.toFloat() / maxOf(bitmap.width, bitmap.height, 1)
        return if (scale >= 1f) bitmap
        else Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun encode(bitmap: Bitmap): ByteArray {
        val opaque = if (!bitmap.hasAlpha()) bitmap else {
            // JPEG has no see-through; without this a transparent picture gets a black background.
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { white ->
                android.graphics.Canvas(white).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
            }
        }
        return ByteArrayOutputStream().also { opaque.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }
}
