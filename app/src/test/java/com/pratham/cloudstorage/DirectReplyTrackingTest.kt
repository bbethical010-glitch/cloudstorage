package com.pratham.cloudstorage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Device run 2026-12-22: folder listings over the direct link showed in Activity as "files — Interrupted". */
class DirectReplyTrackingTest {
    @Test fun fileTransfersAreListedInActivity() {
        listOf("/api/download", "/api/download-folder", "/api/download_bulk", "/api/file-content", "/api/stream")
            .forEach { assertTrue(it, isUserFileTransfer(it)) }
    }

    @Test fun otherApiRepliesAreNot() {
        listOf("/api/files", "/api/recent", "/api/favorites", "/api/search", "/api/bin", "/api/shares", "/api/storage")
            .forEach { assertFalse(it, isUserFileTransfer(it)) }
    }
}
