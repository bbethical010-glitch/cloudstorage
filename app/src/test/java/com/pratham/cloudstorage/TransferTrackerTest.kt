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
        val item = TransferItem("id", "film", 10, 100, true, lastUpdateMs = 5_900, speedBps = 7, steadyBps = 8)
        assertEquals(7L, item.recentSpeed(5_000)); assertEquals(8L, item.steadySpeed(5_000)); assertEquals(0L, item.recentSpeed(5_900 + 12_000))
    }

    /** After each part of an upload it waits for a moment; the speed must not start over with every part. */
    @Test fun anUploadOfManyShortPartsHasASpeed() {
        var now = 0L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "film", 1_000_000_000, false)
        var sent = 0L; val seen = mutableListOf<Long>()
        repeat(30) { part ->
            tracker.phase("id", TransferStatus.ACTIVE)
            repeat(5) { now += 100; sent += 1_000_000; tracker.updateProgress("id", sent) }
            if (part > 2) seen += tracker.getActiveTransfers().single().recentSpeed(now)
            tracker.phase("id", TransferStatus.WAITING)
        }
        assertTrue("$seen", seen.all { it in 9_000_000..11_000_000 })
    }

    /** As seen on a phone (2026-12-26): two parts of 5 MB land within half a second, then nothing for 10 seconds or more. */
    @Test fun anUploadWhosePartsLandSecondsApartStillHasATimeLeft() {
        var now = 0L; val tracker = TransferTracker { now }
        val uploads = { tracker.getActiveTransfers().single() }
        tracker.startTransfer("id", "film", 500_000_000, false, initialStatus = TransferStatus.WAITING)
        var sent = 0L; val seen = mutableListOf<Long>()
        for (gap in listOf(10, 11, 9, 14, 10, 10, 12, 8, 10, 10)) {
            repeat(gap) { now += 1000; if (sent > 0) seen += uploads().steadySpeed(now) } // A screen looks once a second.
            repeat(2) {
                tracker.phase("id", TransferStatus.ACTIVE); tracker.updateProgress("id", sent)
                repeat(5) { now += 50; sent += 1_000_000; tracker.updateProgress("id", sent) }
                tracker.phase("id", TransferStatus.WAITING); tracker.updateProgress("id", sent)
            }
        }
        assertTrue("$seen", seen.size > 80 && seen.all { it in 700_000..1_300_000 })
        assertEquals("nobody sends any more", 0L, uploads().steadySpeed(now + 30_001))
        now += 120_001; tracker.phase("id", TransferStatus.ACTIVE); tracker.updateProgress("id", sent)
        assertEquals("not the speed from before a real wait", 0L, uploads().steadySpeed(now))
        tracker.phase("id", TransferStatus.VERIFYING); assertEquals(0L, uploads().steadySpeed(now))
    }

    /** Counted from the last part only, two parts that land together would look very fast. */
    @Test fun aSlowConnectionIsNotTakenForAFastOne() {
        var now = 0L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "film", 500_000_000, false, initialStatus = TransferStatus.WAITING)
        var sent = 0L
        repeat(5) {
            now += 40_000
            repeat(2) {
                tracker.phase("id", TransferStatus.ACTIVE); tracker.updateProgress("id", sent)
                repeat(10) { now += 100; sent += 500_000; tracker.updateProgress("id", sent) }
                tracker.phase("id", TransferStatus.WAITING); tracker.updateProgress("id", sent)
            }
            val speed = tracker.getActiveTransfers().single().steadySpeed(now)
            assertTrue("$speed", speed in 150_000..350_000)
        }
    }

    @Test fun whatAnUploadAlreadyHadIsNotItsSpeed() {
        var now = 0L; val tracker = TransferTracker { now }
        tracker.startTransfer("id", "film", 1_000_000_000, false); tracker.updateProgress("id", 600_000_000)
        now += 5_000; tracker.updateProgress("id", 605_000_000)
        assertEquals(1_000_000L, tracker.getActiveTransfers().single().steadySpeed(now))
    }

    /** An upload and a download as they went on a phone (2026-12-26). The minutes went up and down, and one began with "11 hours". */
    @Test fun theTimeLeftDoesNotJumpAndBeginsWithoutNonsense() {
        fun minutes(total: Long, news: List<Pair<Int, Long>>): List<Long> {
            var now = 0L; val tracker = TransferTracker { now }
            tracker.startTransfer("id", "film", total, false); tracker.updateProgress("id", 0)
            return news.mapNotNull { (at, bytes) ->
                now = at.toLong(); tracker.updateProgress("id", bytes)
                tracker.getActiveTransfers().single().steadySpeed(now).takeIf { it > 0 && bytes < total }?.let { ((total - bytes) / it + 59) / 60 }
            }.fold(emptyList()) { said, next -> if (said.lastOrNull() == next) said else said + next }
        }
        val part = 5_242_880L
        val parts = listOf(16.0, 17.5, 27.0, 29.0, 38.0, 39.0, 46.0, 51.0, 56.0, 60.0, 63.0, 68.0, 70.0, 73.0, 77.0, 81.0, 83.0, 87.0, 90.0, 94.0)
        val upload = minutes(20 * part, parts.flatMapIndexed { i, at -> (1..5).map { (at * 1000).toInt() - 1000 + it * 200 to i * part + it * part / 5 } })
        assertEquals("$upload", upload.sortedDescending(), upload); assertTrue("$upload", upload.first() <= 6)
        val size = 62_914_560L
        val percent = listOf(5000 to 0.1, 6000 to 1.0, 7000 to 2.0, 8000 to 4.0, 9000 to 7.0, 10_000 to 11.0, 12_000 to 17.0, 14_000 to 23.0, 18_000 to 32.0, 22_000 to 45.0, 26_000 to 56.0, 30_000 to 68.0, 34_000 to 82.0, 38_000 to 98.0)
        val download = minutes(size, percent.map { (at, done) -> at to (size * done / 100).toLong() })
        assertEquals("$download", download.sortedDescending(), download); assertTrue("$download", download.first() <= 5)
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
