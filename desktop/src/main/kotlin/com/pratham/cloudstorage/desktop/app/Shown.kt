package com.pratham.cloudstorage.desktop.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.desktop.drives.FileTypes
import com.pratham.cloudstorage.desktop.drives.Media
import com.pratham.cloudstorage.desktop.drives.Pictures
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.jetbrains.skia.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import javax.imageio.ImageIO

/** What the window shows of a file. It lives in memory only and is gone when the person goes on. */
sealed interface Shown {
    data class Photo(val picture: ImageBitmap) : Shown
    class Pages(val pdf: PdfPages) : Shown
    /** [cut]: only the beginning of a longer text. [words]: taken out of a document, whose layout isn't shown. */
    data class Text(val lines: List<String>, val cut: Boolean, val words: Boolean = false) : Shown
    /** A film or a song. */
    class Film(val player: Player) : Shown
    data class Not(val why: String, val problem: AppProblem) : Shown

    companion object {
        private const val PIXELS = 2600
        private const val TEXT_BYTES = 256 * 1024
        private const val MOST_PDF = 100L * 1024 * 1024
        /** Another device's file is fetched first, and all of it has to arrive before anything shows. */
        private const val MOST_AWAY = 40L * 1024 * 1024
        private val TEXTS = setOf("txt", "md", "csv", "log", "json", "xml", "yml", "yaml", "ini", "conf", "srt")

        private fun isText(name: String) = fileTypeClassOf(false, null, name) == FileTypeClass.CODE || name.substringAfterLast('.', "").lowercase() in TEXTS
        private fun plays(name: String) = Media.isFilm(name) || Media.isSong(name)
        private fun isPdf(name: String) = FileTypes.of(name) == "application/pdf"

        /** Everything else opens in the program this computer has for it. [away]: it is on another device. */
        fun can(file: CloudFile, away: Boolean): Boolean = !file.isFolder && !file.gone && when {
            isText(file.name) -> true
            plays(file.name) -> file.size in 1..(if (away) MOST_AWAY else Long.MAX_VALUE)
            OfficeText.can(file.name) -> file.size in 1..MOST_AWAY
            isPdf(file.name) -> file.size in 1..(if (away) MOST_AWAY else MOST_PDF)
            else -> Pictures.canShow(file.name) && file.size in 1..(if (away) MOST_AWAY else Pictures.MOST_BYTES)
        }

        /** [bytes] gives as many of the file's first bytes as asked for, or all of them. [onDrive]: where it lies, when that is on this computer. */
        suspend fun read(file: CloudFile, onDrive: Path?, bytes: suspend (Int?) -> ByteArray): Shown = when {
            isText(file.name) -> { val start = bytes(TEXT_BYTES); Text(lines(start), file.size > start.size) }
            plays(file.name) -> if (onDrive != null) Film(Player(onDrive)) else Kept(bytes(null)).let { kept -> var plays = false; try { Film(Player(kept.path, kept)).also { plays = true } } finally { if (!plays) kept.close() } }
            OfficeText.can(file.name) -> OfficeText.read(file.name, bytes(null))
            isPdf(file.name) -> Pages(PdfPages(bytes(null)))
            else -> {
                val whole = bytes(null); var kept: Kept? = null
                try { Photo(Pictures.read(file.name, whole.inputStream(), PIXELS) { onDrive ?: Kept(whole).also { kept = it }.path }.toComposeImageBitmap()) } finally { kept?.close() }
            }
        }

        /** Another device's film or photo, in a file only this person can read, for the program that shows it. Gone when it is closed. */
        private class Kept(bytes: ByteArray) : Closeable {
            val path: Path = Files.createTempFile("enablit", "").also { it.toFile().deleteOnExit(); try { Files.write(it, bytes) } catch (failure: IOException) { Files.deleteIfExists(it); throw failure } }
            override fun close() { try { Files.deleteIfExists(path) } catch (failure: IOException) { DebugEventLogger.failure("KEPT_FILE", failure) } }
        }

        fun why(failure: Exception, driveHere: Boolean, away: Boolean): String = when {
            failure is InvalidPasswordException -> if (away) "This PDF needs a password. Save it and open it in your usual program." else "This PDF needs a password. Open it in your usual program."
            !driveHere -> "Plug your drive in again, then try once more."
            else -> "It may be damaged, or of a kind this window can’t show. " + if (away) "Save it and try your usual program." else "Try your usual program."
        }

        /** Text as most programs write it today, or as Windows used to. Long lines are cut into pieces, or drawing one would take seconds. */
        internal fun lines(bytes: ByteArray): List<String> = text(bytes).removePrefix("\uFEFF").lines().flatMap { if (it.length <= 1_000) listOf(it) else it.chunked(1_000) }
        private fun text(bytes: ByteArray): String {
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16LE)
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16BE)
            // The last letter may be cut in half.
            for (less in 0..minOf(3, bytes.size)) try { return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, bytes.size - less)).toString() } catch (_: CharacterCodingException) { }
            return String(bytes, Charset.forName("windows-1252"))
        }
    }
}

/** The pages of a PDF, drawn one at a time as they come into view. */
class PdfPages(bytes: ByteArray) : Closeable {
    private val pdf = Loader.loadPDF(bytes)
    private val draw = PDFRenderer(pdf).apply { isSubsamplingAllowed = true }
    private var open = true
    val count: Int = pdf.numberOfPages
    /** Width by height of the first page: the place each one gets until it is drawn. */
    val shape: Float = if (count == 0) 1f else pdf.getPage(0).let { page -> page.cropBox.let { if (page.rotation % 180 == 0) it.width / it.height else it.height / it.width } }.takeIf { it.isFinite() }?.coerceIn(.2f, 5f) ?: 1f

    /** Null when it was closed meanwhile. */
    @Synchronized fun page(index: Int, width: Int): ImageBitmap? {
        if (!open) return null
        val page = pdf.getPage(index); val turned = page.rotation % 180 != 0
        val wide = if (turned) page.cropBox.height else page.cropBox.width; val high = if (turned) page.cropBox.width else page.cropBox.height
        if (!(wide > 0) || !(high > 0)) throw IOException("A page without a size")
        return draw.renderImage(index, minOf(width / wide, MOST / high, MOST / wide), ImageType.RGB).toComposeImageBitmap()
    }
    @Synchronized override fun close() { if (open) { open = false; pdf.close() } }
    private companion object { const val MOST = 4_000f }
}

/** The small pictures on the screen. A few are fetched at a time, those looked at last stay. */
internal class SmallImages {
    private val kept = object : LinkedHashMap<String, ImageBitmap>(64, .75f, true) { override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > 300 }
    private val turns = Semaphore(3)
    suspend fun of(key: String, fetch: suspend () -> ByteArray?): ImageBitmap? {
        synchronized(kept) { kept[key] }?.let { return it }
        return try {
            turns.withPermit { withContext(Dispatchers.IO) { fetch()?.let { Image.makeFromEncoded(it).toComposeImageBitmap() } } }.also { if (it != null) synchronized(kept) { kept[key] = it } } // None now may be there later: the drive or the device was not ready.
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("SMALL_PICTURE", failure); null } // Its icon stays.
    }
    companion object { const val PIXELS = 320 }
}

/** Part of `Enablit --probe`: photos and PDFs need parts of Java that the installed app brings along itself. */
internal object LookCheck {
    fun run(): String {
        if (System.getProperty("pdfbox.fontcache") == null) System.setProperty("pdfbox.fontcache", System.getProperty("java.io.tmpdir"))
        check(ImageIO.getImageReadersByFormatName("JBIG2").hasNext()) { "Scanned pages can't be read" }
        val photo = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
        val small = Pictures.jpeg(Pictures.read("a.jpg", photo.inputStream(), 160))
        val pdf = PDDocument().use { pdf ->
            val page = PDPage(); pdf.addPage(page)
            PDPageContentStream(pdf, page).use { it.beginText(); it.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 40f); it.newLineAtOffset(72f, 600f); it.showText("Enablit"); it.endText() }
            ByteArrayOutputStream().also { pdf.save(it) }.toByteArray()
        }
        val drawn = PdfPages(pdf).use { it.page(0, 300)!! }.toAwtImage()
        check((0 until drawn.width).any { x -> (0 until drawn.height).any { y -> drawn.getRGB(x, y) and 0xff < 0x80 } }) { "The page has no writing on it" }
        return "photo=${small.size}B pdf=${drawn.width}x${drawn.height} ${media()}"
    }

    /** That the programs for iPhone photos, films and songs came along, may be started, and find all they need. */
    private fun media(): String {
        check(Media.isPhoto("a.heic") && Media.isFilm("a.mp4") && Media.isSong("a.mp3")) { "Nothing here to read films with" }
        val folder = Files.createTempDirectory("enablit")
        try {
            // Red above blue, lying on its side with the note to turn it, as phones do.
            val photo = Files.write(folder.resolve("a.heic"), Base64.getMimeDecoder().decode(LookCheck::class.java.getResource("/check.heic.txt")!!.readText()))
            val seen = Media.photo(photo, 600); fun red(y: Int) = seen.getRGB(32, y).let { (it shr 16 and 0xff) > (it and 0xff) }
            check(seen.width == 64 && seen.height == 96 && red(20) && !red(76)) { "The iPhone photo came out as ${seen.width}x${seen.height}" }
            val film = Files.write(folder.resolve("a.mp4"), Base64.getMimeDecoder().decode(LookCheck::class.java.getResource("/check.mp4.txt")!!.readText()))
            val facts = Media.facts(film); check(facts.picture && facts.sound) { "$facts" }
            val first = Media.pictures(film, 0.0, 64, 48, 10).use { it.out.readNBytes(64 * 48 * 4).size }; val heard = Media.sound(film, 0.0).use { it.out.readNBytes(9_600).size }
            check(first == 64 * 48 * 4 && heard == 9_600) { "Only $first and $heard" }
            return "heic=${seen.width}x${seen.height} film=${facts.width}x${facts.height} still=${Media.still(film, 100).size}B"
        } finally { folder.toFile().deleteRecursively() }
    }
}
