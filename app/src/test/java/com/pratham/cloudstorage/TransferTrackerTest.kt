package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TransferTrackerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun allBytesAndEmptyFilesStayActiveUntilExplicitTerminalOutcome() {
        val tracker = TransferTracker()
        for (size in listOf(0L, 100L, -1L)) {
            val id = size.toString()
            tracker.startTransfer(id, "file", size, false)
            tracker.updateProgress(id, maxOf(0, size))
            assertEquals(TransferStatus.ACTIVE, tracker.snapshot.value.items.single { it.id == id }.status)
            tracker.phase(id, TransferStatus.VERIFYING)
            assertTrue(tracker.transferHistory.value.none { it.id == id })
            tracker.completeTransfer(id)
            tracker.completeTransfer(id)
        }
        assertEquals(3, tracker.transferState.value!!.completedFiles)
        assertEquals(3, tracker.transferHistory.value.size)
    }

    @Test fun lateProgressAndDuplicateStartCannotResurrectFinishedOrResetActiveJobs() {
        val tracker = TransferTracker()
        tracker.startTransfer("id", "original", 100, false)
        tracker.updateProgress("id", 60)
        tracker.startTransfer("id", "replacement", 200, true)
        assertEquals("original", tracker.getActiveTransfers().single().filename)
        assertEquals(60L, tracker.getActiveTransfers().single().bytesTransferred)
        tracker.completeTransfer("id", false)
        tracker.updateProgress("id", 100)
        tracker.startTransfer("id", "late", 100, false)
        assertTrue(tracker.getActiveTransfers().isEmpty())
        assertEquals(TransferStatus.FAILED, tracker.transferHistory.value.single().status)
    }

    @Test fun cancellationIsRequestedOnceAndWaitsForProducerAcknowledgement() {
        val tracker = TransferTracker(); var calls = 0
        tracker.startTransfer("cancel", "file", 10, false, cancel = { calls++ })
        tracker.requestCancellation("cancel"); tracker.requestCancellation("cancel")
        assertEquals(1, calls)
        assertEquals(TransferStatus.CANCEL_REQUESTED, tracker.getActiveTransfers().single().status)
        tracker.cancelTransfer("cancel")
        assertEquals(TransferStatus.CANCELLED, tracker.transferHistory.value.single().status)
        assertEquals(0, tracker.transferState.value!!.completedFiles)
    }

    @Test fun unsupportedOrFailedCancellationNeverClaimsCancelled() {
        val tracker = TransferTracker()
        tracker.startTransfer("uncancellable", "file", 10, false)
        tracker.requestCancellation("uncancellable")
        assertEquals(TransferStatus.ACTIVE, tracker.getActiveTransfers().single().status)
        tracker.startTransfer("uncertain", "file", 10, false, cancel = { throw IOException() })
        tracker.requestCancellation("uncertain")
        assertEquals(TransferStatus.NEEDS_REVIEW, tracker.transferHistory.value.single().status)
    }

    @Test fun concurrentJobsKeepExactIndependentTerminalResults() {
        val tracker = TransferTracker(); val pool = Executors.newFixedThreadPool(8)
        try {
            repeat(64) { index -> pool.submit {
                tracker.startTransfer("$index", "file$index", 100, false)
                tracker.updateProgress("$index", 100)
                tracker.completeTransfer("$index", index % 2 == 0)
            } }
            pool.shutdown(); assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
            assertEquals(64, tracker.transferHistory.value.size)
            assertEquals(32, tracker.transferState.value!!.completedFiles)
            assertEquals(32, tracker.transferHistory.value.count { it.status == TransferStatus.FAILED })
            assertTrue(tracker.getActiveTransfers().isEmpty())
        } finally { pool.shutdownNow() }
    }

    @Test fun restartRecoversPrivateMetadataAsInterruptedWithoutReplayingCancellation() {
        val directory = temporary.newFolder(); val first = TransferTracker()
        first.attachJournal(FileTransferJournal(directory))
        var cancelled = false
        first.startTransfer("active", "private/path/file.txt", 100, false, cancel = { cancelled = true })
        first.updateProgress("active", 50)
        first.phase("active", TransferStatus.VERIFYING)
        first.startTransfer("done", "done.txt", 10, true); first.completeTransfer("done")
        val restarted = TransferTracker(); restarted.attachJournal(FileTransferJournal(directory))
        assertTrue(restarted.getActiveTransfers().isEmpty())
        val interrupted = restarted.transferHistory.value.single { it.id == "active" }
        assertEquals("file.txt", interrupted.filename)
        assertEquals(50L, interrupted.bytesTransferred)
        assertEquals(TransferStatus.INTERRUPTED, interrupted.status)
        assertFalse(interrupted.canCancel)
        restarted.requestCancellation("active"); assertFalse(cancelled)
        assertEquals(TransferStatus.COMPLETED, restarted.transferHistory.value.single { it.id == "done" }.status)
    }

    @Test fun journalFailureIsVisibleWhileRealOperationStateIsRetained() {
        val tracker = TransferTracker()
        tracker.attachJournal(object : TransferJournal {
            override fun load(): List<TransferItem> = throw IOException()
            override fun save(items: List<TransferItem>) { throw IOException() }
        })
        tracker.startTransfer("active", "file", 1, false)
        tracker.completeTransfer("active", false)
        assertNotNull(tracker.snapshot.value.warning)
        assertEquals(TransferStatus.FAILED, tracker.transferHistory.value.single().status)
    }

    @Test fun monotonicProgressUnknownSizeAndStaleSpeedAreHonest() {
        var now = 1000L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "file", -1, false)
        now += 1000; tracker.updateProgress("id", 1000)
        tracker.updateProgress("id", 500)
        val item = tracker.getActiveTransfers().single()
        assertNull(item.percent)
        assertEquals(1000L, item.bytesTransferred)
        assertEquals(1000L, item.recentSpeed(now))
        assertEquals(0L, item.recentSpeed(now + 3001))
    }

    /** 10 MB/s in uneven steps, some of them a thousandth of a second apart: the speed must not jump, or the time left does. */
    @Test fun theSpeedIsSteadyWhileTheStepsAreNot() {
        var now = 0L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "film", 1_000_000_000, true)
        var sent = 0L; val seen = mutableListOf<Long>()
        repeat(100) {
            for (step in listOf(1L, 1L, 98L, 100L)) { now += step; sent += 500_000; tracker.updateProgress("id", sent) }
            if (now >= 1000) seen += tracker.getActiveTransfers().single().recentSpeed(now)
        }
        assertTrue("from ${seen.minOrNull()} to ${seen.maxOrNull()}", seen.all { it in 9_000_000..11_000_000 })
        tracker.phase("id", TransferStatus.WAITING); now += 3_001; tracker.phase("id", TransferStatus.ACTIVE)
        now += 200; tracker.updateProgress("id", sent + 1) // Not the speed from before the wait.
        assertEquals(0L, tracker.getActiveTransfers().single().recentSpeed(now))
    }

    /** A screen's clock is up to a second behind the file: that hid the speed and the time left (phone test 2026-12-26). */
    @Test fun aScreenThatLooksAtTheClockOnceASecondStillKnowsTheSpeed() {
        val item = TransferItem("id", "film", 10, 100, true, lastUpdateMs = 5_900, speedBps = 7)
        assertEquals(7L, item.recentSpeed(5_000)); assertEquals(7L, item.steadySpeed(5_000))
        assertEquals("parts of a file on a slow connection", 7L, item.steadySpeed(5_900 + 12_000)); assertEquals(0L, item.recentSpeed(5_900 + 12_000))
        assertEquals(0L, item.steadySpeed(5_900 + 15_001)); assertEquals(0L, item.copy(status = TransferStatus.VERIFYING).steadySpeed(5_900))
    }

    /** After each part of an upload it waits for a moment; the speed must not start over with every part. */
    @Test fun anUploadOfManyShortPartsHasASpeed() {
        var now = 0L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "film", 1_000_000_000, false)
        var sent = 0L; val seen = mutableListOf<Long>()
        repeat(30) { part ->
            tracker.phase("id", TransferStatus.ACTIVE)
            repeat(5) { now += 100; sent += 1_000_000; tracker.updateProgress("id", sent) }
            if (part > 2) seen += tracker.getActiveTransfers().single().steadySpeed(now)
            tracker.phase("id", TransferStatus.WAITING)
            assertEquals(0L, tracker.getActiveTransfers().single().steadySpeed(now))
        }
        assertTrue("$seen", seen.all { it in 9_000_000..11_000_000 })
    }

    @Test fun clearHistoryDoesNotCancelActiveWorkAndTerminalHistoryIsBounded() {
        var now = 0L; val tracker = TransferTracker { ++now }
        repeat(120) { tracker.startTransfer("$it", "file", 1, false); tracker.completeTransfer("$it") }
        tracker.startTransfer("active", "active", 1, false)
        assertEquals(100, tracker.transferHistory.value.size)
        tracker.clearHistory()
        assertEquals("active", tracker.getActiveTransfers().single().id)
        assertTrue(tracker.transferHistory.value.isEmpty())
    }

    @Test fun resumedTransportRebindsCancellationWithoutResettingProgress() {
        val tracker = TransferTracker(); var oldCancelled = false; var currentCancelled = false
        tracker.startTransfer("id", "file", 100, true, cancel = { oldCancelled = true })
        tracker.updateProgress("id", 50)
        tracker.bindCancellation("id") { currentCancelled = true; tracker.cancelTransfer("id") }
        assertEquals(50L, tracker.getActiveTransfers().single().bytesTransferred)
        tracker.requestCancellation("id")
        assertFalse(oldCancelled); assertTrue(currentCancelled)
        assertEquals(TransferStatus.CANCELLED, tracker.transferHistory.value.single().status)
    }
}
