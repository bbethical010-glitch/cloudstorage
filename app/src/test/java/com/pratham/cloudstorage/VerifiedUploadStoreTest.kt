package com.pratham.cloudstorage

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Production journal/validation/finalization over real disk; only SAF operations substituted. */
class VerifiedUploadStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val owner = UploadOwner("synthetic-session-digest", "generation", "selected-root")
    internal class Storage(val root: File) : OfflineStorage {
        var failWrite = false
        var corruptReadback = false
        var losePublicationReply = false
        var aborts = 0
        var onWrite: (() -> Unit)? = null
        private fun file(path: CanonicalStoragePath) = if (path.relative.isEmpty()) root else File(root, path.relative)
        override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? = file(path).takeIf { it.exists() }?.let {
            ShareStorage.Entry(it.name, path.relative, it.isDirectory, it.length(), it.lastModified(), it.absolutePath)
        }
        override fun children(path: CanonicalStoragePath) = file(path).listFiles().orEmpty().mapNotNull { entry(path.child(it.name)) }
        override fun input(path: CanonicalStoragePath) = file(path).takeIf { it.isFile }?.inputStream()
        override fun discardStaged(identity: String, target: CanonicalStoragePath): Boolean {
            if (entry(target) != null) return false
            val staged = File(identity)
            return staged.isFile && staged.delete()
        }
        override fun mkdir(path: CanonicalStoragePath) = file(path).mkdir()
        override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath) = file(source).renameTo(file(destination))
        override fun delete(path: CanonicalStoragePath) = file(path).deleteRecursively()
        override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload {
            val staged = File.createTempFile(".partial_", ".tmp", file(parent)); val target = File(file(parent), name)
            return object : ShareStorage.PendingUpload {
                var published = false
                override val identity = staged.absolutePath
                override val output = object : java.io.FilterOutputStream(staged.outputStream()) {
                    override fun write(bytes: ByteArray, offset: Int, count: Int) {
                        if (failWrite) throw IOException("Synthetic full provider")
                        out.write(bytes, offset, count); onWrite?.invoke()
                    }
                }
                override fun input() = if (corruptReadback) byteArrayOf(9).inputStream() else staged.inputStream()
                override fun commit(): Boolean {
                    if (target.exists()) return false
                    Files.move(staged.toPath(), target.toPath()); published = true
                    if (losePublicationReply) throw IOException("Synthetic lost publication response")
                    return true
                }
                override fun abort() { aborts++; output.close(); if (!published && !staged.delete()) throw IOException("Cleanup failed") }
            }
        }
    }
    private fun spec(bytes: ByteArray, path: String = "Common/exact ü.txt", chunk: Int = 3, fingerprint: String = "1".repeat(64)) =
        UploadSpec(path, bytes.size.toLong(), chunk, offlineHash(bytes), fingerprint)
    private fun send(store: VerifiedUploadStore, row: UploadRecord, bytes: ByteArray, index: Int, allowed: (String) -> Boolean = { true }) {
        val body = bytes.copyOfRange(index * row.spec.chunkSize, minOf((index + 1) * row.spec.chunkSize, bytes.size))
        store.receive(owner, row.id, index, offlineHash(body), body.inputStream(), allowed)
    }
    @Test fun outOfOrderChunksPublishOnlyExactVerifiedBytesAndReceiptIsIdempotent() {
        val storage = Storage(temporary.newFolder("provider")); val store = VerifiedUploadStore(temporary.newFolder("journal"), storage)
        val bytes = "abcdefg".toByteArray(); val row = store.initialize(owner, spec(bytes), { true })
        send(store, row, bytes, 2); send(store, row, bytes, 0)
        assertNull(storage.entry(CanonicalStoragePath.parse(row.spec.path)))
        assertThrows(UploadConflict::class.java) { store.complete(owner, row.id, { true }) }
        send(store, row, bytes, 1)
        assertEquals("COMPLETED", store.complete(owner, row.id, { true }).state)
        assertArrayEquals(bytes, storage.input(CanonicalStoragePath.parse(row.spec.path))!!.use { it.readBytes() })
        assertEquals("COMPLETED", store.complete(owner, row.id, { true }).state)
        assertEquals(bytes.size.toLong(), store.status(owner, row.id, { true }).payload()["bytesWritten"])
    }
    @Test fun emptyRootFileAndLongUnicodeNameRemainExact() {
        val storage = Storage(temporary.newFolder()); val store = VerifiedUploadStore(temporary.newFolder(), storage)
        val bytes = byteArrayOf(); val name = "ü".repeat(70) + " spaces.txt"
        val row = store.initialize(owner, spec(bytes, name), { true }); send(store, row, bytes, 0)
        store.complete(owner, row.id, { true })
        assertEquals(setOf(name), storage.root.list()!!.toSet())
        assertEquals(0L, File(storage.root, name).length())
    }
    @Test fun chunkBoundsLengthDigestAndChangedRetriesAreRejectedBeforeAcknowledgement() {
        val storage = Storage(temporary.newFolder()); val store = VerifiedUploadStore(temporary.newFolder(), storage)
        val bytes = "abcdef".toByteArray(); val row = store.initialize(owner, spec(bytes), { true })
        for (index in listOf(-1, 2)) assertThrows(IllegalArgumentException::class.java) { store.receive(owner, row.id, index, offlineHash(bytes), bytes.inputStream(), { true }) }
        assertThrows(IllegalArgumentException::class.java) { store.receive(owner, row.id, 0, offlineHash(bytes), "ab".byteInputStream(), { true }) }
        assertThrows(IllegalArgumentException::class.java) { store.receive(owner, row.id, 0, offlineHash(bytes), "abcd".byteInputStream(), { true }) }
        assertTrue(store.status(owner, row.id, { true }).hashes.isEmpty())
        send(store, row, bytes, 0); send(store, row, bytes, 0)
        assertThrows(UploadConflict::class.java) { store.receive(owner, row.id, 0, offlineHash("xyz".toByteArray()), "xyz".byteInputStream(), { true }) }
        assertEquals(listOf(0), store.status(owner, row.id, { true }).hashes.keys.toList())
    }
    @Test fun restartLoadsSameImmutableWorkAndCannotAdoptAnotherIdentityOrDescriptor() {
        val storage = Storage(temporary.newFolder()); val journal = temporary.newFolder(); val bytes = "abcdef".toByteArray()
        val first = VerifiedUploadStore(journal, storage); val row = first.initialize(owner, spec(bytes), { true }); send(first, row, bytes, 0)
        val restarted = VerifiedUploadStore(journal, storage)
        assertEquals(row.id, restarted.initialize(owner, spec(bytes), { true }).id)
        assertEquals(listOf(0), restarted.status(owner, row.id, { true }).hashes.keys.toList())
        assertThrows(StorageDeniedException::class.java) { restarted.status(owner.copy(sessionHash = "another"), row.id, { true }) }
        assertThrows(StorageDeniedException::class.java) { restarted.status(owner.copy(storageId = "replacement-root"), row.id, { true }) }
        assertThrows(UploadConflict::class.java) { restarted.initialize(owner, spec(bytes, "Other.txt"), { true }) }
        send(restarted, row, bytes, 1); assertEquals("COMPLETED", restarted.complete(owner, row.id, { true }).state)
    }
    @Test fun concurrentSourcesHaveSeparateStagingAndOccupiedDestinationIsNeverDeleted() {
        val storage = Storage(temporary.newFolder()); val store = VerifiedUploadStore(temporary.newFolder(), storage)
        val bytes = "abc".toByteArray(); val one = store.initialize(owner, spec(bytes, "same.txt"), { true })
        val two = store.initialize(owner, spec(bytes, "same.txt", fingerprint = "2".repeat(64)), { true })
        assertNotEquals(one.id, two.id); send(store, one, bytes, 0); send(store, two, bytes, 0)
        store.complete(owner, one.id, { true })
        assertThrows(UploadConflict::class.java) { store.complete(owner, two.id, { true }) }
        assertArrayEquals(bytes, File(storage.root, "same.txt").readBytes())
    }
    @Test fun corruptDiskChunkAndCorruptProviderReadbackNeverPublish() {
        val storage = Storage(temporary.newFolder()); val journal = temporary.newFolder(); val store = VerifiedUploadStore(journal, storage)
        val bytes = "abc".toByteArray(); val row = store.initialize(owner, spec(bytes, "exact.txt"), { true }); send(store, row, bytes, 0)
        File(journal, "${row.id}/chunk_0").writeText("xyz")
        assertThrows(UploadConflict::class.java) { store.complete(owner, row.id, { true }) }
        assertFalse(File(storage.root, "exact.txt").exists())
        File(journal, "${row.id}/chunk_0").writeBytes(bytes); storage.corruptReadback = true
        assertThrows(UploadConflict::class.java) { store.complete(owner, row.id, { true }) }
        assertFalse(File(storage.root, "exact.txt").exists()); assertEquals(2, storage.aborts)
    }
    @Test fun fullProviderAndAuthorityLossRetainChunksAndCleanUnpublishedStages() {
        val storage = Storage(temporary.newFolder()); val store = VerifiedUploadStore(temporary.newFolder(), storage)
        val bytes = "abc".toByteArray(); val row = store.initialize(owner, spec(bytes, "exact.txt"), { true }); send(store, row, bytes, 0)
        storage.failWrite = true
        assertThrows(IOException::class.java) { store.complete(owner, row.id, { true }) }
        assertEquals("UPLOADING", store.status(owner, row.id, { true }).state)
        storage.failWrite = false; var authorized = true; storage.onWrite = { authorized = false }
        assertThrows(StorageDeniedException::class.java) { store.complete(owner, row.id, { authorized }) }
        assertFalse(File(storage.root, "exact.txt").exists()); assertEquals(2, storage.aborts)
        storage.onWrite = null; assertEquals("COMPLETED", store.complete(owner, row.id, { true }).state)
    }
    @Test fun publicationUncertaintySurvivesRestartWithoutRepeatOrDeletingPublishedBytes() {
        val storage = Storage(temporary.newFolder()); val journal = temporary.newFolder(); val store = VerifiedUploadStore(journal, storage)
        val bytes = "abc".toByteArray(); val row = store.initialize(owner, spec(bytes, "exact.txt"), { true }); send(store, row, bytes, 0)
        storage.losePublicationReply = true
        assertThrows(IOException::class.java) { store.complete(owner, row.id, { true }) }
        val restarted = VerifiedUploadStore(journal, storage)
        assertEquals("NEEDS_REVIEW", restarted.status(owner, row.id, { true }).state)
        assertThrows(UploadConflict::class.java) { restarted.complete(owner, row.id, { true }) }
        assertArrayEquals(bytes, File(storage.root, "exact.txt").readBytes())
    }
    @Test fun cancellationPersistsAndDoesNotRemoveEarlierCompletedFiles() {
        val storage = Storage(temporary.newFolder()); val journal = temporary.newFolder(); val store = VerifiedUploadStore(journal, storage)
        val bytes = "abc".toByteArray(); val row = store.initialize(owner, spec(bytes, "cancel.txt"), { true }); send(store, row, bytes, 0)
        assertEquals("CANCELLED", store.cancel(owner, row.id, { true }).state)
        assertEquals("CANCELLED", VerifiedUploadStore(journal, storage).status(owner, row.id, { true }).state)
        assertFalse(File(journal, "${row.id}/chunk_0").exists())
        assertThrows(UploadConflict::class.java) { store.complete(owner, row.id, { true }) }
        val done = store.initialize(owner, spec(bytes, "done.txt", fingerprint = "2".repeat(64)), { true }); send(store, done, bytes, 0); store.complete(owner, done.id, { true })
        assertEquals("COMPLETED", store.cancel(owner, done.id, { true }).state)
        assertArrayEquals(bytes, File(storage.root, "done.txt").readBytes())
    }
    @Test fun explicitReviewCleanupRemovesOnlyUnpublishedStageAndNeverPublishedDestination() {
        val storage = Storage(temporary.newFolder()); val journal = temporary.newFolder(); val store = VerifiedUploadStore(journal, storage)
        val bytes = "abc".toByteArray(); val row = store.initialize(owner, spec(bytes, "review.txt"), { true }); send(store, row, bytes, 0)
        val staged = File(storage.root, ".partial-review").apply { writeBytes(bytes) }
        File(journal, "${row.id}/record.json").writeText(com.google.gson.Gson().toJson(row.copy(state = "VERIFYING", stageIdentity = staged.absolutePath)))
        val restarted = VerifiedUploadStore(journal, storage)
        assertEquals("NEEDS_REVIEW", restarted.status(owner, row.id, { true }).state)
        assertEquals("CANCELLED", restarted.cancel(owner, row.id, { true }).state)
        assertFalse(staged.exists())

        val second = restarted.initialize(owner, spec(bytes, "published-review.txt", fingerprint = "2".repeat(64)), { true }); send(restarted, second, bytes, 0)
        val published = File(storage.root, "published-review.txt").apply { writeBytes(bytes) }
        val unsafeStage = File(storage.root, ".partial-published-review").apply { writeBytes(bytes) }
        File(journal, "${second.id}/record.json").writeText(com.google.gson.Gson().toJson(second.copy(state = "VERIFYING", stageIdentity = unsafeStage.absolutePath)))
        assertEquals("NEEDS_REVIEW", restarted.status(owner, second.id, { true }).state)
        assertThrows(UploadConflict::class.java) { restarted.cancel(owner, second.id, { true }) }
        assertTrue(published.exists()); assertTrue(unsafeStage.exists())
    }
}
