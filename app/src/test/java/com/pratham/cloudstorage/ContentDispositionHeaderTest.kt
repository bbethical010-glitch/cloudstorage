package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentDispositionHeaderTest {
    @Test fun unicodeAndSpacesSurviveTheRoundTrip() {
        for (name in listOf("My Photos.zip", "résumé 2026.pdf", "数据 备份.zip", "a\"quote\".txt", "back\\slash.txt", "plain.bin")) {
            val header = ContentDispositionHeader.value(name)
            assertEquals(name.substringAfterLast('\\'), ContentDispositionHeader.fileName(header))
        }
    }

    @Test fun asciiFallbackIsSafeAndHeaderHasNoControlCharacters() {
        val header = ContentDispositionHeader.value("数据\r\n\"x\".zip")
        assertTrue(header, header.startsWith("attachment; filename=\""))
        assertFalse(header, header.any { it.code < 0x20 || it.code > 0x7E })
        assertTrue(header, header.contains("filename*=UTF-8''"))
    }

    @Test fun inlineDispositionIsKept() {
        assertTrue(ContentDispositionHeader.value("clip.mp4", "inline").startsWith("inline; filename=\"clip.mp4\""))
    }

    @Test fun legacyHeadersStillParse() {
        assertEquals("report.csv", ContentDispositionHeader.fileName("attachment; filename=report.csv"))
        assertEquals("My_Photos.zip", ContentDispositionHeader.fileName("attachment; filename=\"My_Photos.zip\""))
    }

    @Test fun directoryPartsAndEmptyNamesAreRejected() {
        assertEquals("passwd", ContentDispositionHeader.fileName("attachment; filename=\"../../etc/passwd\""))
        assertEquals("evil.txt", ContentDispositionHeader.fileName("attachment; filename*=UTF-8''..%2F..%2Fevil.txt"))
        assertNull(ContentDispositionHeader.fileName("attachment; filename=\"..\""))
        assertNull(ContentDispositionHeader.fileName(null))
        assertNull(ContentDispositionHeader.fileName("attachment"))
    }
}
