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
        TransferManager.completeTransfer("success-test", true)
        TransferManager.completeTransfer("success-test", true)
        assertEquals(1, TransferManager.transferState.value!!.completedFiles)
    }
}
