package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class TransferManagerTest {
    @Test fun failureRetainsAnObservableTerminalResult() {
        TransferManager.clear()
        TransferManager.startTransfer("failed-test", "example.bin", 100, false)
        TransferManager.updateProgress("failed-test", 40)
        TransferManager.completeTransfer("failed-test", false)
        assertTrue("Failure must remain visible rather than silently disappearing",
            TransferManager.transferHistory.value.any { it.id == "failed-test" })
    }

    @Test fun explicitCompletionUpdatesAggregateExactlyOnce() {
        TransferManager.clear()
        TransferManager.startTransfer("success-test", "example.bin", 100, false)
        TransferManager.updateProgress("success-test", 40)
        TransferManager.updateProgress("success-test", 100)
        TransferManager.completeTransferVerified("success-test", 200, 100, null)
        TransferManager.completeTransferVerified("success-test", 200, 100, null)
        assertEquals(1, TransferManager.transferState.value!!.completedFiles)
    }

    @Test fun completionWithWrongLengthOrStatusCannotBecomeSuccess() {
        TransferManager.clear()
        TransferManager.startTransfer("integrity-test", "example.bin", 100, false)
        TransferManager.updateProgress("integrity-test", 100)
        TransferManager.completeTransferVerified("integrity-test", 200, 99, null)
        assertEquals(TransferStatus.FAILED, TransferManager.transferHistory.value.single().status)

        TransferManager.clear()
        TransferManager.startTransfer("status-test", "example.bin", 100, false)
        TransferManager.completeTransferVerified("status-test", 403, 100, null)
        assertEquals(TransferStatus.FAILED, TransferManager.transferHistory.value.single().status)
    }

    @Test fun cancellationIsObservableUntilProducerAcknowledgesIt() {
        TransferManager.clear()
        var cancelled = false
        TransferManager.startTransfer("cancel-test", "example.bin", 100, false, cancel = { cancelled = true })
        TransferManager.requestCancellation("cancel-test")
        assertTrue(cancelled)
        assertEquals(TransferStatus.CANCEL_REQUESTED, TransferManager.snapshot.value.items.single().status)
        TransferManager.cancelTransfer("cancel-test")
        assertEquals(TransferStatus.CANCELLED, TransferManager.transferHistory.value.single().status)
    }
}
