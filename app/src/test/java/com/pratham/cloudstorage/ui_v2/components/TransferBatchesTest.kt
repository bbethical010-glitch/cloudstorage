package com.pratham.cloudstorage.ui_v2.components

import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One message per batch of files, counted as they end. */
class TransferBatchesTest {
    private fun item(id: String, status: TransferStatus, download: Boolean = false, at: Long = 2_000, response: Int? = null) =
        TransferItem(id, "$id.jpg", 10, 10, download, at, status = status, responseStatus = response)
    private fun snapshot(vararg items: TransferItem) = TransferSnapshot(items.toList())

    @Test fun savedHistoryIsNeverAnnounced() {
        val batches = TransferBatches(since = 1_000)
        assertFalse(batches.take(snapshot(item("old", TransferStatus.COMPLETED, at = 500), item("stopped", TransferStatus.INTERRUPTED, at = 500))))
        assertNull(batches.summary())
    }

    @Test fun aBatchLargerThanTheHistoryIsCountedInFull() {
        val batches = TransferBatches(since = 1_000)
        for (i in 0 until 300) {
            assertTrue(batches.take(snapshot(item("f$i", TransferStatus.ACTIVE))))
            // The history keeps only a few, so earlier files are gone from it by the end.
            batches.take(snapshot(item("f$i", TransferStatus.COMPLETED)))
        }
        val notice = batches.summary()!!
        assertTrue(notice.done); assertEquals("300 files arrived", notice.title)
        assertNull("said once", batches.summary())
    }

    @Test fun whatDidNotFinishIsSaid() {
        val batches = TransferBatches(since = 1_000)
        batches.take(snapshot(item("a", TransferStatus.COMPLETED), item("b", TransferStatus.FAILED), item("c", TransferStatus.CANCELLED), item("d", TransferStatus.COMPLETED, download = true)))
        val notice = batches.summary()!!
        assertFalse(notice.done); assertEquals("1 file arrived, 1 file sent", notice.title); assertTrue(notice.detail!!.startsWith("1 file didn't finish"))
    }

    @Test fun aRetriedFileCountsAgainAndPiecesOfAVideoDoNot() {
        val batches = TransferBatches(since = 1_000)
        batches.take(snapshot(item("a", TransferStatus.FAILED))); batches.summary()
        assertTrue(batches.take(snapshot(item("a", TransferStatus.ACTIVE))))
        batches.take(snapshot(item("a", TransferStatus.COMPLETED), item("v", TransferStatus.COMPLETED, download = true, response = 206)))
        assertEquals("1 file arrived", batches.summary()!!.title)
    }
}
