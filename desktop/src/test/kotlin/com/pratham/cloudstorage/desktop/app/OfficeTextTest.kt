package com.pratham.cloudstorage.desktop.app

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OfficeTextTest {
    private fun zip(vararg parts: Pair<String, String>) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip -> parts.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } } }.toByteArray()
    private val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""

    @Test fun `the words of a letter`() {
        val letter = zip("[Content_Types].xml" to "<Types/>", "word/document.xml" to "<w:document $w><w:body><w:p><w:r><w:t>Dear </w:t></w:r><w:r><w:t>Käthe &amp; Tom,</w:t></w:r></w:p><w:p/><w:p><w:r><w:t>a</w:t><w:tab/><w:t>b</w:t></w:r></w:p></w:body></w:document>")
        val read = OfficeText.read("Letter.DOCX", letter); assertEquals(listOf("Dear Käthe & Tom,", "", "a\tb"), read.lines); assertTrue(read.words && !read.cut)
        val open = zip("content.xml" to "<o:d xmlns:o=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\" xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\"><text:h>Title</text:h><text:p>One<text:s/>two</text:p></o:d>")
        assertEquals(listOf("Title", "One two"), OfficeText.read("a.odt", open).lines)
    }

    @Test fun `sheets by row, slides in their order`() {
        val sheet = zip("xl/worksheets/sheet1.xml" to "<worksheet><sheetData><row><c t=\"s\"><v>1</v></c><c><v>12.5</v></c></row><row><c t=\"inlineStr\"><is><t>here</t></is></c></row></sheetData></worksheet>", "xl/sharedStrings.xml" to "<sst><si><t>no</t></si><si><r><t>Ho</t></r><r><t>tel</t></r></si></sst>")
        assertEquals(listOf("Hotel\t12.5", "here"), OfficeText.read("a.xlsx", sheet).lines)
        val a = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
        val slides = zip(*listOf(10, 2, 1).map { "ppt/slides/slide$it.xml" to "<p:sld xmlns:p=\"p\" $a><a:p><a:r><a:t>text $it</a:t></a:r></a:p></p:sld>" }.toTypedArray())
        assertEquals(listOf("Slide 1", "text 1", "", "Slide 2", "text 2", "", "Slide 10", "text 10"), OfficeText.read("a.pptx", slides).lines)
    }

    @Test fun `a file made to do harm does none`() {
        assertFailsWith<IOException> { OfficeText.read("a.docx", "not a zip".toByteArray()) }
        assertFailsWith<IOException> { OfficeText.read("a.docx", zip("word/document.xml" to "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><w:document $w><w:p><w:t>&x;</w:t></w:p></w:document>")) }
        assertFailsWith<IOException> { OfficeText.read("a.docx", zip("filler" to "0".repeat(61 * 1024 * 1024))) } // Tiny as a zip.
        OfficeText.read("a.docx", zip("word/document.xml" to "<w:document $w>" + "<w:p><w:r><w:t>${"long ".repeat(100)}</w:t></w:r></w:p>".repeat(1_000) + "</w:document>")).let { assertTrue(it.cut && it.lines.size < 500, "${it.lines.size}") }
    }
}

/** A Word file with one line. */
internal fun aLetter(line: String): ByteArray = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip -> zip.putNextEntry(ZipEntry("word/document.xml"))
    zip.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>$line</w:t></w:r></w:p></w:body></w:document>".toByteArray()) } }.toByteArray()
