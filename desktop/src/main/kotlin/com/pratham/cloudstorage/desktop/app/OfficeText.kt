package com.pratham.cloudstorage.desktop.app

import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

/**
 * What is written in a Word, Excel, PowerPoint or OpenDocument file, without its layout: enough to see which one it is.
 * These files are zips of XML. They can come from anyone, so what is unpacked has a limit and nothing outside the file is read.
 */
internal object OfficeText {
    private val KINDS = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
    private const val MOST_UNPACKED = 60L * 1024 * 1024
    private const val MOST_TEXT = 200_000
    fun can(name: String): Boolean = kind(name) in KINDS
    private fun kind(name: String) = name.substringAfterLast('.', "").lowercase()

    fun read(name: String, bytes: ByteArray): Shown.Text {
        var left = MOST_UNPACKED
        val parts = sortedMapOf<Pair<Int, String>, List<String>>(compareBy({ it.first }, { it.second })); var words = emptyList<String>(); var cut = false; var any = false
        val wanted = when (kind(name)) {
            "docx" -> Regex("word/document\\.xml"); "pptx" -> Regex("ppt/slides/slide(\\d+)\\.xml")
            "xlsx" -> Regex("xl/(?:sharedStrings|worksheets/sheet(\\d+))\\.xml"); else -> Regex("content\\.xml")
        }
        // A sheet names its words by their number in one list, which can come after it.
        val sheets = kind(name) == "xlsx"; val held = sortedMapOf<Int, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break; any = true
                val found = wanted.matchEntire(entry.name)
                val whole = object : InputStream() {
                    override fun read(): Int = zip.read().also { if (it >= 0) count(1) }
                    override fun read(into: ByteArray, from: Int, length: Int): Int = zip.read(into, from, length).also { if (it > 0) count(it) }
                    private fun count(by: Int) { left -= by; if (left < 0) throw IOException("Too much inside") }
                }
                if (found == null) { val part = ByteArray(8192); while (whole.read(part, 0, part.size) >= 0) Unit; continue }
                val number = found.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
                if (sheets && number > 0) held[number] = whole.readAllBytes()
                else if (sheets) words = Written(entries = true).of(whole).lines
                else Written().of(whole).let { parts[number to entry.name] = it.lines; cut = cut || it.full }
            }
        }
        if (!any) throw IOException("Not a document") // With a password it is another kind of file altogether.
        for ((number, sheet) in held) Cells(words).of(sheet.inputStream()).let { parts[number to ""] = it.lines; cut = cut || it.full }
        val lines = ArrayList<String>(); val several = parts.size > 1
        for ((key, part) in parts) {
            if (several) { if (lines.isNotEmpty()) lines += ""; lines += (if (sheets) "Sheet " else "Slide ") + key.first }
            lines += part
        }
        return Shown.Text(lines.flatMap { if (it.length <= 1_000) listOf(it) else it.chunked(1_000) }, cut, words = true)
    }

    private abstract class Reading : DefaultHandler() {
        val lines = ArrayList<String>(); protected val line = StringBuilder(); private var size = 0; var full = false
        protected fun end() { lines += line.toString(); size += line.length + 1; line.setLength(0); if (size > MOST_TEXT) { full = true; throw Enough() } }
        override fun resolveEntity(publicId: String?, systemId: String?) = org.xml.sax.InputSource(java.io.StringReader(""))
        private class Enough : SAXException()
        fun of(xml: InputStream) = apply {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true; setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true); setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            // The zip goes on after this part, so the parser may not close it.
            val open = object : java.io.FilterInputStream(xml) { override fun close() = Unit }
            try { factory.newSAXParser().parse(open, this) } catch (_: Enough) { } catch (failure: SAXException) { throw IOException("Not readable", failure) }
        }
    }

    /** Paragraphs. [entries]: Excel's list of words, where each entry is one line. */
    private class Written(private val entries: Boolean = false) : Reading() {
        private var inText = false; private var open = false; private var office = false
        override fun startElement(uri: String, name: String, q: String, attributes: Attributes) {
            if (uri.startsWith("urn:oasis")) office = true
            when (name) {
                "t" -> inText = true
                "tab" -> line.append('\t'); "s" -> if (office) line.append(' '); "br", "line-break" -> line.append(' ')
                "p", "h" -> if (office) open = true
            }
        }
        override fun endElement(uri: String, name: String, q: String) { when (name) {
            "t" -> inText = false; "p", "h" -> if (!entries) { open = false; end() }; "si" -> if (entries) end()
        } }
        override fun characters(text: CharArray, from: Int, length: Int) { if (inText || open) line.append(text, from, length) }
    }

    /** One line for each row, its cells apart by a tab. */
    private class Cells(private val words: List<String>) : Reading() {
        private var kind = ""; private val value = StringBuilder(); private var inValue = false; private var cells = 0
        override fun startElement(uri: String, name: String, q: String, attributes: Attributes) { when (name) {
            "row" -> cells = 0; "c" -> { kind = attributes.getValue("t").orEmpty(); value.setLength(0) }; "v", "t" -> inValue = true
        } }
        override fun endElement(uri: String, name: String, q: String) { when (name) {
            "v", "t" -> inValue = false
            "c" -> { if (cells++ > 0) line.append('\t'); line.append(if (kind == "s") value.toString().toIntOrNull()?.let(words::getOrNull).orEmpty() else value) }
            "row" -> end()
        } }
        override fun characters(text: CharArray, from: Int, length: Int) { if (inValue) value.append(text, from, length) }
    }
}
