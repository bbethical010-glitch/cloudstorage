package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class NativeUploadProgressTest {
    @get:Rule val temporary = TemporaryFolder()
    private val owner = UploadOwner("test-session", "generation", "root")

    @Test fun completeChunksAreWaitingUntilRealStorePublishesVerifiedDestination() {
        val tracker = TransferTracker(); val events = mutableListOf<TransferStatus>()
        val progress = NativeUploadProgress(tracker)
        val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder())
        val store = VerifiedUploadStore(temporary.newFolder(), storage, observer = { row, phase, bytes ->
            progress.observe(row, phase, bytes); events += phase
        })
        val bytes = "test bytes".toByteArray()
        val row = store.initialize(owner, UploadSpec("file.txt", bytes.size.toLong(), 100, offlineHash(bytes), "1".repeat(64))) { true }
        store.receive(owner, row.id, 0, offlineHash(bytes), bytes.inputStream()) { true }
        assertEquals(TransferStatus.WAITING, tracker.snapshot.value.items.single().status)
        assertEquals(bytes.size.toLong(), tracker.snapshot.value.items.single().bytesTransferred)
        assertTrue(tracker.transferHistory.value.isEmpty())
        store.complete(owner, row.id) { true }
        assertTrue(TransferStatus.VERIFYING in events)
        assertEquals(TransferStatus.COMPLETED, tracker.transferHistory.value.single().status)
        assertArrayEquals(bytes, storage.input(CanonicalStoragePath.parse("file.txt"))!!.use { it.readBytes() })
        store.complete(owner, row.id) { true }
        assertEquals(1, tracker.transferState.value!!.completedFiles)
    }

    @Test fun actualProviderFailureAndLostPublicationReplyAreNotSuccessfulJobs() {
        for (uncertain in listOf(false, true)) {
            val tracker = TransferTracker(); val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder())
            val store = VerifiedUploadStore(temporary.newFolder(), storage, observer = NativeUploadProgress(tracker)::observe)
            val bytes = "test bytes".toByteArray()
            val row = store.initialize(owner, UploadSpec("file.txt", bytes.size.toLong(), 100, offlineHash(bytes), "2".repeat(64))) { true }
            store.receive(owner, row.id, 0, offlineHash(bytes), bytes.inputStream()) { true }
            storage.failWrite = !uncertain; storage.losePublicationReply = uncertain
            assertThrows(IOException::class.java) { store.complete(owner, row.id) { true } }
            assertTrue(tracker.getActiveTransfers().isEmpty())
            assertEquals(if (uncertain) TransferStatus.NEEDS_REVIEW else TransferStatus.FAILED, tracker.transferHistory.value.single().status)
            assertEquals(0, tracker.transferState.value!!.completedFiles)
        }
    }

    @Test fun nativeCancellationUsesRealStoreAndCannotPublishCancelledBytes() {
        val tracker = TransferTracker(); val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder())
        lateinit var store: VerifiedUploadStore
        val progress = NativeUploadProgress(tracker) { row -> store.cancel(row.owner, row.id) { true } }
        store = VerifiedUploadStore(temporary.newFolder(), storage, observer = progress::observe)
        val bytes = "test bytes".toByteArray()
        val row = store.initialize(owner, UploadSpec("file.txt", bytes.size.toLong(), 100, offlineHash(bytes), "3".repeat(64))) { true }
        store.receive(owner, row.id, 0, offlineHash(bytes), bytes.inputStream()) { true }
        tracker.requestCancellation("upload:${row.id}")
        assertEquals("CANCELLED", store.status(owner, row.id) { true }.state)
        assertEquals(TransferStatus.CANCELLED, tracker.transferHistory.value.single().status)
        assertFalse(storage.root.resolve("file.txt").exists())
        assertThrows(UploadConflict::class.java) { store.complete(owner, row.id) { true } }
    }
}
