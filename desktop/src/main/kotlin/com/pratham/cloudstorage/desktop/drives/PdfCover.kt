package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.NodeLog
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.imageio.IIOException

/** The first page of a PDF, small. The file can come from anyone who may add files, so it gets only so much memory and time. */
internal object PdfCover {
    const val MOST_BYTES = 40L * 1024 * 1024
    /** The first page of all can wait for the list of this computer's fonts. */
    private const val WITHIN_S = 15L
    fun isPdf(name: String): Boolean = FileTypes.of(name) == "application/pdf"

    /** The last page that was drawn. One that never ends keeps its thread; no other is started beside it. */
    private var last: Thread? = null

    /** Null when that is nobody's fault, and it can be asked for again. Throws [IOException] when the file has no such page. */
    @Synchronized fun of(most: Int, read: () -> ByteArray?): BufferedImage? {
        last?.let { it.join(1_000); if (it.isAlive) return null }
        val bytes = read() ?: return null
        val work = FutureTask { draw(bytes, most) }
        last = Thread(work, "enablit-pdf-cover").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
        return try { work.get(WITHIN_S, TimeUnit.SECONDS) }
        catch (late: TimeoutException) { NodeLog.w("Pictures", "A PDF's page takes too long"); null }
        catch (failed: ExecutionException) { if (failed.cause is OutOfMemoryError) null else throw IIOException("No page to show", failed.cause) }
    }

    private fun draw(bytes: ByteArray, most: Int): BufferedImage = Loader.loadPDF(bytes).use { pdf ->
        if (pdf.numberOfPages == 0) throw IOException("No page in it")
        val box = pdf.getPage(0).cropBox; val longer = maxOf(box.width, box.height)
        if (!(minOf(box.width, box.height) > 0) || !longer.isFinite()) throw IOException("A page without a size")
        PDFRenderer(pdf).apply { isSubsamplingAllowed = true }.renderImage(0, most / longer, ImageType.RGB)
    }
}
