package com.pratham.cloudstorage

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class UploadPublicationTest {
    private val completed = """{"state":"COMPLETED","sha256":"abc","bytesWritten":52428800}"""

    @Test fun completedRecordIsReturnedAsProof() = runBlocking {
        val row = UploadPublication.await(pollMillis = 1) { 200 to completed }
        assertEquals("COMPLETED", row["state"])
        assertEquals("abc", row["sha256"])
    }

    @Test fun keepsWaitingThroughTimeoutsAndPublishingStates() = runBlocking {
        val replies = ArrayDeque(listOf(504 to "", 200 to """{"state":"PUBLISHING"}""", 200 to """{"state":"VERIFYING"}""", 200 to completed))
        var calls = 0
        val row = UploadPublication.await(pollMillis = 1) { calls++; replies.removeFirst() }
        assertEquals("COMPLETED", row["state"])
        assertEquals(4, calls)
    }

    @Test fun requestTimeoutWhileReadingStatusCountsAsStillPublishing() = runBlocking {
        var calls = 0
        val row = UploadPublication.await(pollMillis = 1) {
            calls++
            if (calls == 1) withTimeout(1) { kotlinx.coroutines.delay(1_000); 200 to completed } else 200 to completed
        }
        assertEquals("COMPLETED", row["state"])
        assertEquals(2, calls)
    }

    @Test fun settledNonCompletedStateIsUnconfirmedNotSuccess() = runBlocking {
        try {
            UploadPublication.await(pollMillis = 1) { 200 to """{"state":"NEEDS_REVIEW","error":"PUBLICATION_INTERRUPTED"}""" }
            fail("NEEDS_REVIEW must not be treated as a completed upload")
        } catch (e: java.io.IOException) {
            assertTrue(e.message!!.contains("NEEDS_REVIEW · PUBLICATION_INTERRUPTED"))
        }
    }

    @Test fun otherHttpFailuresStopPolling() = runBlocking {
        var calls = 0
        try {
            UploadPublication.await(pollMillis = 1) { calls++; 403 to "" }
            fail("A denied status read must not be retried")
        } catch (e: java.io.IOException) {
            assertTrue(e.message!!.contains("HTTP 403"))
        }
        assertEquals(1, calls)
    }

    @Test fun givesUpAfterTheWaitWindow() = runBlocking {
        var calls = 0
        try {
            UploadPublication.await(waitMillis = 5, pollMillis = 1) { calls++; 504 to "" }
            fail("An upload that never settles must not be reported as completed")
        } catch (e: java.io.IOException) {
            assertTrue(e.message!!.contains("did not confirm"))
        }
        assertEquals(5, calls)
    }
}
