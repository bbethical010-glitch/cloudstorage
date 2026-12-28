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
    /** The 513th file ever sent used to be refused: finished receipts were never removed. */
    @Test fun finishedReceiptsMakeRoomSoALargeFolderNeverFillsTheJournal() {
        val storage = Storage(temporary.newFolder("provider")); val journal = temporary.newFolder("journal")
        val store = VerifiedUploadStore(journal, storage, capacity = 8)
        fun start(name: String, print: Int) = store.initialize(owner, spec("abc".toByteArray(), name, fingerprint = "%064x".format(print)), { true })
        val unfinished = start("half.txt", 9_999)
        for (file in 1..40) {
            val row = start("f$file.txt", file)
            send(store, row, "abc".toByteArray(), 0)
            assertEquals("COMPLETED", store.complete(owner, row.id, { true }).state)
        }
        assertTrue(journal.listFiles()!!.size <= 8)
        assertEquals("UPLOADING", store.status(owner, unfinished.id, { true }).state)
        // Sent again after its receipt is gone: the file itself answers, nothing is written twice.
        assertThrows(UploadConflict::class.java) { start("f1.txt", 1) }
    }
    @Test fun unfinishedUploadsAreNeverRemovedToMakeRoom() {
        val store = VerifiedUploadStore(temporary.newFolder("journal"), Storage(temporary.newFolder("provider")), capacity = 3)
        val rows = (1..3).map { store.initialize(owner, spec("abc".toByteArray(), "f$it.txt", fingerprint = "%064x".format(it)), { true }) }
        assertThrows(IllegalStateException::class.java) { store.initialize(owner, spec("abc".toByteArray(), "f4.txt", fingerprint = "%064x".format(4)), { true }) }
        rows.forEach { assertEquals("UPLOADING", store.status(owner, it.id, { true }).state) }
    }
    @Test fun uploadsNobodyCanGoOnWithAreRemovedWithTheirParts() {
        val journal = temporary.newFolder("journal"); val forgotten = mutableListOf<String>()
        val store = VerifiedUploadStore(journal, Storage(temporary.newFolder("provider")), capacity = 3, onForgotten = { forgotten += it })
        fun start(name: String, print: Int) = store.initialize(owner, spec("abcdef".toByteArray(), name, fingerprint = "%064x".format(print)), { true })
            .also { send(store, it, "abcdef".toByteArray(), 0) }
        fun age(row: UploadRecord, ms: Long) = File(journal, row.id).let { folder ->
            for (file in folder.listFiles()!!.toList() + folder) assertTrue(file.setLastModified(System.currentTimeMillis() - ms))
        }
        val left = start("left.txt", 1); val fresh = start("fresh.txt", 2); val look = start("look.txt", 3)
        val record = File(journal, "${look.id}/record.json"); record.writeText(record.readText().replace("UPLOADING", "NEEDS_REVIEW"))
        val hour = 3_600_000L
        age(left, 25 * hour); age(look, 25 * hour); age(fresh, 23 * hour)
        // The list is full, and the one left behind makes room by itself.
        start("next.txt", 4)
        assertEquals(listOf(left.id), forgotten)
        assertThrows(UploadMissing::class.java) { store.status(owner, left.id, { true }) }
        assertEquals("UPLOADING", store.status(owner, fresh.id, { true }).state)
        assertTrue("one that needs a look stays", record.exists())
        val halfMade = File(journal, "e".repeat(64)).apply { mkdir(); setLastModified(0) }
        assertEquals(1, store.forgetAbandoned())
        assertFalse(halfMade.exists())
        assertEquals(0, store.forgetAbandoned())
    }
    @Test fun aFileInsideAnExistingFolderCostsOneLookAtThatFolder() {
        val looked = mutableListOf<String>()
        val disk = Storage(temporary.newFolder("provider")); File(disk.root, "a/b/c").mkdirs()
        val counting = object : OfflineStorage by disk {
            override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? { looked += path.relative; return disk.entry(path) }
        }
        val store = VerifiedUploadStore(temporary.newFolder("journal"), counting)
        val row = store.initialize(owner, spec("abc".toByteArray(), "a/b/c/f.txt"), { true }); send(store, row, "abc".toByteArray(), 0)
        looked.clear(); store.complete(owner, row.id, { true })
        assertEquals(listOf("a/b/c/f.txt", "a/b/c"), looked)
    }
    @Test fun eachReceivedChunkReportsContentFreeTiming() {
        val lines = mutableListOf<String>()
        val storage = Storage(temporary.newFolder("provider"))
        val store = VerifiedUploadStore(temporary.newFolder("journal"), storage, timing = { lines += it })
        val bytes = "abcdefg".toByteArray(); val row = store.initialize(owner, spec(bytes), { true })
        var checks = 0
        send(store, row, bytes, 0) { checks++; true }
        assertEquals(1, lines.size)
        val line = lines.single()
        assertTrue(line, line.startsWith("UPLOAD_CHUNK_TIMING bytes=3 totalMs="))
        assertTrue(line, Regex("authorityChecks=(\\d+)").find(line)!!.groupValues[1].toInt() > 0)
        assertTrue(line, line.contains("fsyncMs="))
        assertFalse(line, line.contains(row.spec.path) || line.contains(row.spec.sha256) || line.contains(row.id))
    }
    /** Request bodies arrive ~4 KiB per read on device; this reproduces that shape. */
    private fun dribble(bytes: ByteArray) = object : java.io.InputStream() {
        private val source = bytes.inputStream()
        override fun read() = source.read()
        override fun read(buffer: ByteArray, offset: Int, length: Int) = source.read(buffer, offset, minOf(length, 4096))
    }
    @Test fun authorityIsRecheckedPerMebibyteNotPerRead() {
        val storage = Storage(temporary.newFolder("provider")); val store = VerifiedUploadStore(temporary.newFolder("journal"), storage)
        val bytes = ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }
        val row = store.initialize(owner, spec(bytes, "big.bin", chunk = bytes.size), { true })
        var checks = 0
        store.receive(owner, row.id, 0, offlineHash(bytes), dribble(bytes)) { checks++; true }
        // start + 3 MiB boundaries + end of copy + the explicit check before the chunk is accepted (+ status reads)
        assertTrue("authority checked $checks times", checks in 4..10)
        assertEquals(listOf(0), store.status(owner, row.id, { true }).payload()["completedChunks"])
    }
    @Test fun authorityRevokedDuringACopyStillRejectsTheChunk() {
        val storage = Storage(temporary.newFolder("provider")); val store = VerifiedUploadStore(temporary.newFolder("journal"), storage)
        val bytes = ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }
        val row = store.initialize(owner, spec(bytes, "big.bin", chunk = bytes.size), { true })
        var calls = 0
        // Allowed at the start of the copy, revoked from the first mid-copy re-check onward.
        assertThrows(StorageDeniedException::class.java) {
            store.receive(owner, row.id, 0, offlineHash(bytes), dribble(bytes)) { calls++ <= 1 }
        }
        assertEquals(emptyList<Int>(), store.status(owner, row.id, { true }).payload()["completedChunks"])
        // Revoked only after the last byte: the end-of-copy check still refuses it.
        var copied = false
        val lateRevoke = object : java.io.InputStream() {
            private val source = bytes.inputStream()
            override fun read() = source.read()
            override fun read(buffer: ByteArray, offset: Int, length: Int) =
                source.read(buffer, offset, minOf(length, 4096)).also { if (it < 0) copied = true }
        }
        assertThrows(StorageDeniedException::class.java) {
            store.receive(owner, row.id, 0, offlineHash(bytes), lateRevoke) { !copied }
        }
        assertEquals(emptyList<Int>(), store.status(owner, row.id, { true }).payload()["completedChunks"])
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
        // Whoever still sends it hears that it was stopped, not that its name is taken.
        assertThrows(UploadStopped::class.java) { store.complete(owner, row.id, { true }) }
        assertThrows(UploadStopped::class.java) { send(store, row, bytes, 0) }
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
