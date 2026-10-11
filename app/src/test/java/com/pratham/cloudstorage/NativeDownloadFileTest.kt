package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class NativeDownloadFileTest {
    @get:Rule val temporary = TemporaryFolder()
    @Test fun verifiedCopiesKeepExactBytesAndNeverOverwriteAnExistingFile() {
        val source = temporary.newFile(); val bytes = ByteArray(160001) { (it % 251).toByte() }; source.writeBytes(bytes)
        val destination = temporary.newFolder()
        val original = File(destination, "original.bin").apply { writeText("keep") }
        val first = persistNativeDownload(source, destination, bytes.size.toLong())
        val second = persistNativeDownload(source, destination, bytes.size.toLong())
        assertNotEquals(first, second)
        assertArrayEquals(bytes, first.readBytes()); assertArrayEquals(bytes, second.readBytes())
        assertEquals("keep", original.readText())
    }
    @Test fun wrongSizeAndUnavailableDestinationNeverYieldCompletedFiles() {
        val source = temporary.newFile().apply { writeText("abc") }
        val target = temporary.newFolder()
        assertThrows(IOException::class.java) { persistNativeDownload(source, target, 4) }
        assertTrue(target.listFiles()!!.isEmpty())
        val notDirectory = temporary.newFile()
        assertThrows(IOException::class.java) { persistNativeDownload(source, notDirectory, 3) }
    }
}
