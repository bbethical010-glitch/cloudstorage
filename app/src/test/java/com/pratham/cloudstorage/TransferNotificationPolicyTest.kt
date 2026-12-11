package com.pratham.cloudstorage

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
