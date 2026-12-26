package com.pratham.cloudstorage

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Device defect D8 (2026-12-11): every app start re-posted days-old "Upload: Completed" notifications. */
class TransferNotificationPolicyTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60_000L

    private fun item(id: String, status: TransferStatus, updated: Long) =
        TransferItem(id, "f-$id", 10, 10, false, updated, status = status)

    @Test fun firstRenderDoesNotRepostOldHistory() {
        val old = listOf(
            item("a", TransferStatus.COMPLETED, now - 4 * day),
            item("b", TransferStatus.INTERRUPTED, now - 4 * day),
            item("c", TransferStatus.FAILED, now - TransferNotificationPolicy.RECENT_MS - 1)
        )
        assertEquals(emptyList<TransferItem>(), TransferNotificationPolicy.toPost(null, old, now))
    }

    @Test fun firstRenderPostsActiveTransfersAndRecentOutcomes() {
        val active = item("live", TransferStatus.WAITING, now - 4 * day)
        val recent = item("cut", TransferStatus.INTERRUPTED, now - 60_000)
        val old = item("old", TransferStatus.COMPLETED, now - day)
        assertEquals(listOf(active, recent), TransferNotificationPolicy.toPost(null, listOf(active, recent, old), now))
    }

    @Test fun theNotificationSaysHowLongItStillTakesOnceThatIsKnown() {
        val film = TransferItem("a", "film", 30_000_000, 200_000_000, true, now, steadyBps = 1_000_000)
        assertEquals("${transferBytes(30_000_000)} of ${transferBytes(200_000_000)} · About 3 minutes left", progressText(film, now - 400))
        assertEquals("${transferBytes(30_000_000)} of ${transferBytes(200_000_000)}", progressText(film.copy(steadyBps = 0), now))
        assertEquals("${transferBytes(30_000_000)} of unknown size", progressText(film.copy(totalBytes = -1), now))
    }

    /** Phone test 2026-12-26: a transfer that stood still kept "About 3 minutes left" for good. */
    @Test fun aTimeLeftThatNoLongerHoldsIsTakenAway() {
        val film = TransferItem("a", "film", 30_000_000, 200_000_000, true, now, steadyBps = 1_000_000); val other = film.copy(id = "b")
        val said = setOf("a")
        assertEquals(emptyList<TransferItem>(), TransferNotificationPolicy.outdated(said, listOf(film, other), now + Trend.STALE_MS))
        val later = now + Trend.STALE_MS + 1_000
        assertEquals("nothing changed, and still it is posted again", listOf(film), TransferNotificationPolicy.outdated(said, listOf(film, other), later))
        assertEquals("${transferBytes(30_000_000)} of ${transferBytes(200_000_000)}", progressText(film, later))
        assertEquals("only once", emptyList<TransferItem>(), TransferNotificationPolicy.outdated(emptySet(), listOf(film), later))
    }

    @Test fun whatStandsStillIsSaidOnceMore() = runBlocking {
        fun at(n: Int, status: TransferStatus = TransferStatus.ACTIVE) = TransferSnapshot(listOf(item("a", status, now + n)))
        val moving = flow { repeat(12) { emit(at(it)); delay(50) } } // 600 ms in all, and never quiet for 400.
        assertEquals("not while it moves, and once after", listOf(at(11)), moving.standingStill(400).toList())
        assertEquals("nothing left to say", emptyList<TransferSnapshot>(), flowOf(at(0), at(1, TransferStatus.COMPLETED)).standingStill(20).toList())
    }

    @Test fun aLongHistoryIsNotNewsWhileAFileMoves() {
        val history = (1..9).map { item("h$it", TransferStatus.COMPLETED, now - it) }
        val before = TransferSnapshot(listOf(item("live", TransferStatus.ACTIVE, now)) + history)
        val shown = TransferNotificationPolicy.shown(before)
        assertEquals(6, shown.size)
        assertEquals(false, TransferNotificationPolicy.hasEnded(shown, TransferSnapshot(listOf(item("live", TransferStatus.ACTIVE, now + 50)) + history)))
        assertEquals(true, TransferNotificationPolicy.hasEnded(shown, TransferSnapshot(listOf(item("live", TransferStatus.COMPLETED, now + 50)) + history)))
    }

    @Test fun afterBaselineOnlyChangesArePosted() {
        val done = item("a", TransferStatus.COMPLETED, now - day)
        val running = item("b", TransferStatus.ACTIVE, now - 1_000)
        val previous = mapOf(done.id to done, running.id to running)
        val finished = running.copy(status = TransferStatus.COMPLETED, lastUpdateMs = now)
        assertEquals(listOf(finished), TransferNotificationPolicy.toPost(previous, listOf(done, finished), now))
        assertEquals(emptyList<TransferItem>(), TransferNotificationPolicy.toPost(previous, listOf(done, running), now))
    }

    @Test fun clockSkewIntoTheFutureIsNotTreatedAsRecent() {
        val future = item("x", TransferStatus.COMPLETED, now + day)
        assertEquals(emptyList<TransferItem>(), TransferNotificationPolicy.toPost(null, listOf(future), now))
    }
}
