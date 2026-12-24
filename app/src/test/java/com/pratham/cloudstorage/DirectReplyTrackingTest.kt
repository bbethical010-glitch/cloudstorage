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

    /** Without these, a download could not go on after a break, and every phone would look like one with an old app. */
    @Test fun whatADownloadNeedsToGoOnGetsThrough() {
        assertEquals("bytes=5-", LocalForwardingPolicy.headers(mapOf("range" to "bytes=5-"))["range"]) // Browsers send lower case.
        assertTrue("only this phone says what came over the direct link", LocalForwardingPolicy.headers(mapOf("x-enablit-direct" to "a")).isEmpty())
        assertEquals("synthetic", LocalForwardingPolicy.sessionToken(mapOf("authorization" to "Bearer synthetic")))
        assertEquals(mapOf("X-File-Version" to "11-17", "Content-Range" to "bytes 5-10/11"), directReplyHeaders(headersOf(
            "X-File-Version" to listOf("11-17"), "Content-Range" to listOf("bytes 5-10/11"), "Connection" to listOf("close"), "Transfer-Encoding" to listOf("chunked"))))
    }

    @Test fun otherApiRepliesAreNot() {
        listOf("/api/files", "/api/recent", "/api/favorites", "/api/search", "/api/bin", "/api/shares", "/api/storage")
            .forEach { assertFalse(it, isUserFileTransfer(it)) }
    }
}
