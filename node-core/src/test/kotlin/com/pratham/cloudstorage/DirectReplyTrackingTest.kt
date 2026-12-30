package com.pratham.cloudstorage

import io.ktor.http.headersOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Device run 2026-12-22: folder listings over the direct link showed in Activity as "files — Interrupted". */
class DirectReplyTrackingTest {
    @Test fun fileTransfersAreListedInActivity() {
        listOf("/api/download", "/api/download-folder", "/api/download_bulk", "/api/file-content", "/api/stream")
            .forEach { assertTrue(it, isUserFileTransfer(it)) }
    }

    /** Owner report 2026-12-28: a file that was only looked at was in Activity as sent to the other device. */
    @Test fun aFileThatIsOnlyLookedAtIsNoTransfer() {
        assertFalse(isUserFileTransfer("/api/file-content", "path=a.jpg&looking=true"))
        assertFalse(isUserFileTransfer("/api/file-content?path=a.jpg&looking=true"))
        assertTrue(isUserFileTransfer("/api/file-content", "path=looking%3Dtrue.jpg"))
    }

    /** Without these, a download could not go on after a break, and every phone would look like one with an old app. */
    @Test fun whatADownloadNeedsToGoOnGetsThrough() {
        assertEquals("bytes=5-", LocalForwardingPolicy.headers(mapOf("range" to "bytes=5-"))["range"]) // Browsers send lower case.
        assertTrue("only this phone says what came over the direct link", LocalForwardingPolicy.headers(mapOf("x-enablit-direct" to "a")).isEmpty())
        assertEquals("a page can't claim another address", mapOf("range" to "bytes=5-"), fromBrowser(mapOf("x-forwarded-for" to "203.0.113.7", "range" to "bytes=5-")))
        assertEquals("synthetic", LocalForwardingPolicy.sessionToken(mapOf("authorization" to "Bearer synthetic")))
        assertEquals(mapOf("X-File-Version" to "11-17", "Content-Range" to "bytes 5-10/11"), directReplyHeaders(headersOf(
            "X-File-Version" to listOf("11-17"), "Content-Range" to listOf("bytes 5-10/11"), "Connection" to listOf("close"), "Transfer-Encoding" to listOf("chunked"))))
    }

    /** Phone test 2026-12-25: every direct download was called "file-content". */
    @Test fun aFileIsListedByItsOwnName() {
        val disposition = headersOf("content-disposition" to listOf("inline; filename=\"b.txt\""))
        assertEquals("Mölln 1.jpg", sentFileName("/api/file-content", "path=Trip%2FM%C3%B6lln+1.jpg&download=true", disposition))
        assertEquals("a.txt", sentFileName("/api/file-content?path=a.txt", "", headersOf()))
        assertEquals("b.txt", sentFileName("/api/file-content", "", disposition))
        assertEquals("Trip.zip", sentFileName("/api/download-folder", "path=Trip", headersOf("Content-Disposition" to listOf(ContentDispositionHeader.value("Trip.zip")))))
        assertEquals("File", sentFileName("/api/download", "", headersOf()))
    }

    @Test fun otherApiRepliesAreNot() {
        listOf("/api/files", "/api/recent", "/api/favorites", "/api/search", "/api/bin", "/api/shares", "/api/storage")
            .forEach { assertFalse(it, isUserFileTransfer(it)) }
    }
}
