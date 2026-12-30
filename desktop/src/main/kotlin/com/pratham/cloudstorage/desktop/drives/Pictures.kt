package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.StorageNotAnsweringException
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import java.util.concurrent.Semaphore
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.ImageWriteParam
import javax.imageio.stream.ImageInputStream
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlin.math.max

/**
 * Turns photo files into pictures no larger than asked. A file can come from anyone who may add files, so what it says
 * about itself is checked before anything is made of it: its size, then its width and height.
 */
object Pictures {
    /** What can be shown. */
    fun canShow(name: String): Boolean = FileTypes.of(name) in SHOWN || Media.isPhoto(name)
    private val SHOWN = setOf("image/jpeg", "image/png", "image/gif", "image/bmp", "image/webp", "image/tiff")
    /** Larger files are no photos a person took, and all of the file has to fit in memory. */
    const val MOST_BYTES = 80L * 1024 * 1024
    private const val MOST_PIXELS = 250_000_000L
    /** One format is read whole before it is made smaller. */
    private const val MOST_PIXELS_WHOLE = 40_000_000L

    /** The picture the right way up, its longer side at most [most] pixels. Throws [IOException] when it can't be read. */
    fun read(name: String, input: InputStream, most: Int): BufferedImage = try {
        if (FileTypes.of(name) == "image/webp") webp(input.readBytes(), most)
        else MemoryCacheImageInputStream(input).use { stream ->
            val turn = turnOf(stream); stream.seek(0)
            val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: throw IOException("No such picture")
            try { turned(small(reader, stream, most), turn, most) } finally { reader.dispose() }
        }
    } catch (failure: IOException) { throw failure }
    // The system's reader answers a damaged file with whatever went wrong inside it.
    catch (failure: RuntimeException) { throw IOException("Picture not readable", failure) }

    /** The same for a file of which [path] is asked only when it is an iPhone's photo (HEIC), whatever its name says. */
    fun read(name: String, input: InputStream, most: Int, path: () -> Path?): BufferedImage {
        val whole = BufferedInputStream(input); whole.mark(16); val start = whole.readNBytes(12); whole.reset()
        if (!Media.isPhoto(start)) return read(name, whole, most)
        return Media.photo(path() ?: throw IOException("Not there any more"), most)
    }

    private fun small(reader: ImageReader, stream: ImageInputStream, most: Int): BufferedImage {
        reader.setInput(stream, true, true)
        val width = reader.getWidth(0); val height = reader.getHeight(0)
        if (width <= 0 || height <= 0 || width.toLong() * height > MOST_PIXELS) throw IOException("Picture too large")
        // Only every n-th dot is kept while reading, but at least twice as many as shown, so that it stays smooth.
        val step = max(1, max(width, height) / (most * 2))
        return reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
    }

    private fun webp(bytes: ByteArray, most: Int): BufferedImage = Data.makeFromBytes(bytes).use { data ->
        try {
            Codec.makeFromData(data).use { codec -> if (codec.width.toLong() * codec.height > MOST_PIXELS_WHOLE) throw IOException("Picture too large") }
            Image.makeFromEncoded(bytes).use { whole ->
                val scale = minOf(1f, most.toFloat() / max(whole.width, whole.height))
                val w = max(1, (whole.width * scale).toInt()); val h = max(1, (whole.height * scale).toInt())
                Surface.makeRasterN32Premul(w, h).use { small ->
                    small.canvas.clear(-1)
                    small.canvas.drawImageRect(whole, Rect.makeWH(whole.width.toFloat(), whole.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), SamplingMode.MITCHELL, null, true)
                    Bitmap().use { bitmap ->
                        bitmap.allocN32Pixels(w, h); small.readPixels(bitmap, 0, 0)
                        BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { image -> for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, bitmap.getColor(x, y)) }
                    }
                }
            }
        } catch (failure: IllegalArgumentException) { throw IOException("Picture not readable", failure) }
    }

    /** On white, as a JPEG has nothing to see through, and turned as the camera was held. [turn] is EXIF's number for it, 1 to 8. */
    private fun turned(from: BufferedImage, turn: Int, most: Int): BufferedImage {
        val scale = minOf(1.0, most.toDouble() / max(from.width, from.height))
        val w = max(1, (from.width * scale).toInt()); val h = max(1, (from.height * scale).toInt())
        val lies = turn >= 5
        val to = BufferedImage(if (lies) h else w, if (lies) w else h, BufferedImage.TYPE_INT_RGB)
        val draw = to.createGraphics()
        try {
            draw.color = Color.WHITE; draw.fillRect(0, 0, to.width, to.height)
            draw.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            val x = w.toDouble(); val y = h.toDouble()
            // Each row of the picture, and each column, to where it belongs.
            draw.transform(when (turn) {
                2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, x, 0.0); 3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, x, y); 4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, y)
                5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0); 6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, y, 0.0)
                7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, y, x); 8 -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, x)
                else -> AffineTransform()
            })
            draw.drawImage(from, 0, 0, w, h, null)
        } finally { draw.dispose() }
        return to
    }

    /** Which way up the camera says a JPEG goes (EXIF, tag 274); 1 is as it is. */
    private fun turnOf(stream: ImageInputStream): Int = try {
        if (stream.readUnsignedShort() != 0xFFD8) 1 else {
            var turn = 1
            while (true) {
                val mark = stream.readUnsignedShort()
                if (mark and 0xFF00 != 0xFF00 || mark == 0xFFDA) break
                val length = stream.readUnsignedShort() - 2
                if (length < 0) break
                if (mark != 0xFFE1 || length < 14) { stream.seek(stream.streamPosition + length); continue }
                val block = ByteArray(length); stream.readFully(block)
                turn = turnIn(block) ?: continue
                break
            }
            turn
        }
    } catch (_: java.io.EOFException) { 1 }

    private fun turnIn(block: ByteArray): Int? {
        if (String(block, 0, 4, Charsets.ISO_8859_1) != "Exif") return null
        val little = block[6] == 'I'.code.toByte()
        fun number(at: Int, bytes: Int): Int? {
            if (at < 0 || at + bytes > block.size - 6) return null
            var value = 0
            for (n in 0 until bytes) value = value shl 8 or (block[6 + at + if (little) bytes - 1 - n else n].toInt() and 0xFF)
            return value
        }
        val list = number(4, 4) ?: return null
        for (n in 0 until (number(list, 2) ?: return null)) {
            val at = list + 2 + n * 12
            if ((number(at, 2) ?: return null) == 0x0112) return number(at + 8, 2)?.takeIf { it in 1..8 }
        }
        return null
    }

    fun jpeg(image: BufferedImage): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            javax.imageio.stream.MemoryCacheImageOutputStream(out).use { stream ->
                writer.output = stream
                writer.write(null, IIOImage(image, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = .82f })
            }
        } finally { writer.dispose() }
        return out.toByteArray()
    }
}

/**
 * The small pictures of photos, films, PDFs (their first page) and songs (the cover inside) for lists, here and in browsers and phones. They are kept in memory for a while and never
 * written anywhere: Enablit doesn't keep a copy of what is on the drive.
 */
internal class SmallPictures(private val mostBytes: Long = 24L * 1024 * 1024) {
    private val kept = LinkedHashMap<String, ByteArray>(64, .75f, true)
    private var size = 0L
    /** A page of a hundred photos asks for all of them at once. */
    private val turns = Semaphore(2, true)

    /** Null when the file has no picture that can be read. [open] and [path] are only called for one that isn't kept. */
    fun of(id: String, name: String, bytes: Long, changedAt: Long, pixels: Int, path: () -> Path?, open: () -> InputStream?): ByteArray? {
        val film = Media.isFilm(name); val song = Media.isSong(name); val pdf = PdfCover.isPdf(name)
        if (!can(name) || bytes <= 0 || bytes > when { film || song -> Long.MAX_VALUE; pdf -> PdfCover.MOST_BYTES; else -> Pictures.MOST_BYTES }) return null
        val key = "$pixels:$bytes:$changedAt:$id"
        synchronized(kept) { kept[key] }?.let { return it.takeIf { found -> found.isNotEmpty() } }
        // PDFs wait for each other instead, and never hold up the photos.
        if (!pdf) turns.acquire()
        val made = try {
            synchronized(kept) { kept[key] } ?: when {
                film -> Media.still(path() ?: return null, pixels)
                song -> Media.cover(path() ?: return null, pixels)
                pdf -> Pictures.jpeg(PdfCover.of(pixels) { open()?.use { it.readBytes() } } ?: return null)
                else -> (open() ?: return null).use { Pictures.jpeg(Pictures.read(name, it, pixels, path)) }
            }
        } catch (failure: StorageNotAnsweringException) { throw failure }
        catch (failure: IOException) {
            // The drive may just have been pulled out: only a file that was read and makes no sense is remembered as such.
            NodeLog.w("Pictures", "No small picture (${(failure.cause ?: failure)::class.simpleName})")
            if (failure.cause is RuntimeException || failure is javax.imageio.IIOException) ByteArray(0) else return null
        } finally { if (!pdf) turns.release() }
        synchronized(kept) {
            kept.put(key, made)?.let { size -= it.size + EXTRA }
            size += made.size + EXTRA
            val oldest = kept.entries.iterator()
            while (size > mostBytes && oldest.hasNext()) { size -= oldest.next().value.size + EXTRA; oldest.remove() }
        }
        return made.takeIf { it.isNotEmpty() }
    }
    companion object {
        private const val EXTRA = 200
        fun can(name: String): Boolean = Pictures.canShow(name) || Media.isFilm(name) || Media.isSong(name) || PdfCover.isPdf(name)
    }
}
