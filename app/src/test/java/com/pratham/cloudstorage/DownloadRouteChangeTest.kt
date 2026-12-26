package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone test 2026-12-24: a download that changed its route was listed as "Didn't finish", although the file arrived whole. */
class DownloadRouteChangeTest {
    private val mb = 1024L * 1024
    private val size = 8 * mb
    private var now = 1_000_000L
    private val waiting = ArrayDeque<Pair<Long, () -> Unit>>()
    private val tracker = TransferTracker({ delay, work -> waiting += now + delay to work }) { now }
    private fun pass(ms: Long) { now += ms; waiting.filter { it.first <= now }.also { waiting.removeAll(it) }.forEach { it.second() } }
    private fun rest(from: Long, person: String = "sam", version: String = "1") = FilePart("$person\nfilm.mp4\n$version", from, size)
    /** As the phone's side of the direct link does it: the server's route announces, then the sending starts. */
    private fun direct(id: String, from: Long = 0, person: String = "sam", version: String = "1", cancel: () -> Unit = {}) {
        tracker.announce(id, rest(from, person, version))
        tracker.startTransfer(id, "film.mp4", size - from, true, TransferSource.HOST_WEBRTC, cancel = cancel)
    }
    private fun relay(id: String, from: Long) = tracker.startPart(id, rest(from), "film.mp4", TransferSource.HOST_API, null)
    private val only get() = tracker.snapshot.value.items.single()

    @Test fun theRelayFinishesWhatTheDirectLinkBegan() {
        direct("a"); tracker.updateProgress("a", 3 * mb)
        tracker.finish("a", TransferStatus.INTERRUPTED)
        assertEquals("a pause, not the end", TransferStatus.WAITING, only.status)
        pass(2_000); assertTrue(tracker.continues(rest(2 * mb))); relay("b", 2 * mb)
        tracker.updateProgress("b", mb / 2); assertEquals("never goes back", 3 * mb, only.bytesTransferred)
        tracker.updateProgress("b", 4 * mb); assertEquals(6 * mb, only.bytesTransferred); assertEquals(size, only.totalBytes)
        pass(60_000); assertEquals("the old pause no longer counts", TransferStatus.ACTIVE, only.status)
        tracker.completeTransferVerified("b", 206, 6 * mb, null)
        assertEquals(TransferStatus.COMPLETED, only.status); assertEquals(size, only.bytesTransferred)
    }

    @Test fun theDirectLinkTakesOverWhileTheRelayIsStillSending() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.FAILED)
        relay("b", mb); tracker.updateProgress("b", 64_000)
        direct("c", 3 * mb + 64_000); tracker.updateProgress("c", 100_000)
        tracker.finish("b", TransferStatus.INTERRUPTED)
        assertEquals("the relay was only told to stop", TransferStatus.ACTIVE, only.status)
        tracker.completeTransferVerified("c", 206, 5 * mb - 64_000, "f".repeat(64))
        only.run { assertEquals(TransferStatus.COMPLETED, status); assertEquals("a", id); assertEquals("a part's hash isn't the file's", null, actualSha256) }
        pass(60_000); assertEquals(TransferStatus.COMPLETED, only.status)
    }

    @Test fun aTryOfTheDirectLinkThatIsNotNeededChangesNothing() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.FAILED)
        relay("b", mb); direct("c", 3 * mb); tracker.finish("c", TransferStatus.INTERRUPTED)
        assertEquals(TransferStatus.ACTIVE, only.status)
        tracker.completeTransferVerified("b", 206, 7 * mb, null)
        assertEquals(TransferStatus.COMPLETED, only.status)
    }

    @Test fun aDownloadNobodyAsksTheRestOfDidNotFinish() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        pass(14_000); assertEquals(TransferStatus.WAITING, only.status)
        pass(1_500); assertEquals(TransferStatus.INTERRUPTED, only.status)
        // The browser goes on for two minutes, so a network that was away for one comes back to the same entry.
        pass(60_000); relay("b", mb); assertEquals(TransferStatus.ACTIVE, only.status)
        tracker.finish("b", TransferStatus.INTERRUPTED); pass(15_000); pass(200_000)
        assertEquals(TransferStatus.INTERRUPTED, only.status); assertFalse("too late", tracker.continues(rest(mb)))
    }

    @Test fun aLateReportOfAnEndedRequestDoesNotKeepThePauseOpen() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        tracker.updateProgress("a", 2 * mb)
        pass(15_000); assertEquals(TransferStatus.INTERRUPTED, only.status)
    }

    /** What the relay sends from the beginning isn't listed, so the phone can't tell how such a download ended. */
    @Test fun aDownloadThatBeganOverTheRelayIsNeverCalledUnfinished() {
        direct("c", 3 * mb); assertEquals(3 * mb, only.bytesTransferred)
        tracker.finish("c", TransferStatus.INTERRUPTED); pass(15_000)
        assertTrue(tracker.snapshot.value.items.isEmpty())
        direct("d", 3 * mb); tracker.completeTransferVerified("d", 206, 5 * mb, null)
        assertEquals(TransferStatus.COMPLETED, only.status)
    }

    /** Phone test 2026-12-25: ten seconds after Stop the phone was sending again. */
    @Test fun theRestOfAStoppedDownloadIsRefusedButANewDownloadIsNot() {
        var told = 0
        direct("a", cancel = { told++; tracker.finish("a", TransferStatus.INTERRUPTED) }); tracker.updateProgress("a", mb)
        assertFalse(tracker.wasStopped(rest(mb)))
        tracker.requestCancellation("a")
        assertEquals(1, told); assertEquals(TransferStatus.CANCELLED, only.status)
        assertTrue(tracker.wasStopped(rest(mb))); assertTrue(tracker.wasStopped(rest(3 * mb)))
        assertFalse("someone else's download goes on", tracker.wasStopped(rest(mb, person = "mia")))
        assertFalse("from the beginning is a new download", tracker.wasStopped(rest(0)))
        assertFalse("and that one may change its route", tracker.wasStopped(rest(mb)))
    }

    @Test fun aStopWhileTheRelayHelpsOrDuringAPauseCountsToo() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        tracker.requestCancellation("a"); assertEquals(TransferStatus.CANCELLED, only.status); assertTrue(tracker.wasStopped(rest(mb)))
        pass(TransferTracker.RESUME_MS + 1); assertFalse("the browser has given up by then", tracker.wasStopped(rest(mb)))
    }

    @Test fun everyPauseGetsItsFullTime() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        pass(10_000); relay("b", mb); tracker.finish("b", TransferStatus.INTERRUPTED)
        pass(6_000); assertEquals("the first pause is over, the second is not", TransferStatus.WAITING, only.status)
        pass(9_000); assertEquals(TransferStatus.INTERRUPTED, only.status)
    }

    @Test fun onlyTheSamePersonsSameFileGoesOn() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.FAILED)
        assertFalse(tracker.continues(rest(mb, person = "eve"))); assertFalse(tracker.continues(rest(mb, version = "2")))
        assertFalse("a new download", tracker.continues(rest(0))); assertFalse("far ahead, as a player asks", tracker.continues(rest(7 * mb)))
        direct("b"); assertEquals(2, tracker.snapshot.value.items.size)
    }

    @Test fun stoppedOnThePhoneIsStopped() {
        var stopped = 0
        direct("a", cancel = { stopped++ }); tracker.updateProgress("a", mb)
        tracker.requestCancellation("a"); assertEquals(1, stopped)
        tracker.finish("a", TransferStatus.INTERRUPTED)
        assertEquals(TransferStatus.CANCELLED, only.status); assertFalse(tracker.continues(rest(mb)))
    }

    @Test fun stoppedInAPauseIsStoppedToo() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        assertTrue(only.canCancel); tracker.requestCancellation("a")
        assertEquals(TransferStatus.CANCELLED, only.status); pass(20_000); assertEquals(TransferStatus.CANCELLED, only.status)
    }

    /** Phone test 2026-12-26: it was "Interrupted. Send it again." */
    @Test fun cancelledInTheBrowserIsStoppedWhetherTheLinkOrTheWordComesFirst() {
        val file = FilePart.of("sam", "film.mp4")
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        assertTrue(tracker.cancelledThere(file)); assertEquals(TransferStatus.CANCELLED, only.status)
        pass(60_000); assertEquals(TransferStatus.CANCELLED, only.status); assertFalse("nothing left to cancel", tracker.cancelledThere(file))
        tracker.clearHistory()

        for (ending in listOf(TransferStatus.INTERRUPTED, TransferStatus.FAILED)) { // A zip whose connection breaks has "failed".
            direct("b") { throw AssertionError("nothing is stopped for a word") }; tracker.updateProgress("b", mb)
            assertTrue(tracker.cancelledThere(file)); assertEquals(TransferStatus.ACTIVE, only.status)
            tracker.finish("b", ending); assertEquals(TransferStatus.CANCELLED, only.status)
            // It wasn't stopped here: a download that began since goes on when its route changes.
            assertFalse(tracker.wasStopped(rest(mb))); tracker.clearHistory()
        }
    }

    @Test fun cancellingOneOfTwoDownloadsOfAFileLeavesTheOtherAlone() {
        direct("a"); tracker.updateProgress("a", mb); direct("b"); tracker.updateProgress("b", 5)
        fun states() = tracker.snapshot.value.items.associate { it.id to it.status }
        assertTrue(tracker.cancelledThere(FilePart.of("sam", "film.mp4"))); tracker.finish("b", TransferStatus.INTERRUPTED)
        assertEquals(mapOf("a" to TransferStatus.ACTIVE, "b" to TransferStatus.CANCELLED), states())
        tracker.finish("a", TransferStatus.INTERRUPTED); assertEquals("the word was for one", TransferStatus.WAITING, states()["a"])
    }

    @Test fun aWordIsNotKeptForALaterDownload() {
        direct("a"); assertTrue(tracker.cancelledThere(FilePart.of("sam", "film.mp4")))
        tracker.completeTransferVerified("a", 200, size, null) // All of it had been sent before the browser hung up.
        tracker.clearHistory(); direct("b"); tracker.updateProgress("b", mb); tracker.finish("b", TransferStatus.INTERRUPTED)
        assertEquals(TransferStatus.WAITING, only.status)
    }

    @Test fun cancellingEndsOnlyOnesOwnDownloadOfThatFile() {
        direct("a", person = "ann"); tracker.updateProgress("a", mb)
        assertFalse(tracker.cancelledThere(FilePart.of("sam", "film.mp4"))); assertFalse(tracker.cancelledThere(FilePart.of("ann", "film")))
        assertEquals(TransferStatus.ACTIVE, only.status)
        // Begun again at once: the one that already waits is meant, not the new one.
        tracker.finish("a", TransferStatus.INTERRUPTED); direct("b", person = "ann"); tracker.updateProgress("b", 5)
        assertTrue(tracker.cancelledThere(FilePart.of("ann", "film.mp4")))
        assertEquals(mapOf("a" to TransferStatus.CANCELLED, "b" to TransferStatus.ACTIVE), tracker.snapshot.value.items.associate { it.id to it.status })
    }

    @Test fun aSmallRestIsCountedAndOtherSmallAnswersAreNot() {
        tracker.announce("x", rest(size - 5_000)); tracker.finishRest("x", 5_000)
        assertTrue(tracker.snapshot.value.items.isEmpty())
        direct("a"); tracker.updateProgress("a", size - 5_000); tracker.finish("a", TransferStatus.FAILED)
        tracker.announce("y", rest(size - 5_000)); tracker.finishRest("y", 5_000)
        assertEquals(TransferStatus.COMPLETED, only.status)
    }

    @Test fun turningTheCloudOffEndsAPauseAtOnce() {
        direct("a"); tracker.updateProgress("a", mb); tracker.finish("a", TransferStatus.INTERRUPTED)
        tracker.interrupt(TransferSource.HOST_WEBRTC)
        assertEquals(TransferStatus.INTERRUPTED, only.status)
    }
}
