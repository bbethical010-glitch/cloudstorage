package com.pratham.cloudstorage

import com.google.gson.Gson
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

class UploadConflict : Exception()
/** Someone stopped this upload: whoever still sends parts of it, or wants it put in place, is told so. */
class UploadStopped : Exception()
class UploadMissing : Exception()
class UploadRefused(val reason: StorageRefusal) : Exception()

data class UploadOwner(val sessionHash: String, val generation: String, val storageId: String)
data class UploadSpec(val path: String, val size: Long, val chunkSize: Int, val sha256: String, val fingerprint: String) {
    val chunks: Int get() = maxOf(1, ((size + chunkSize - 1) / chunkSize).toInt())
    fun validate() {
        val canonical = CanonicalStoragePath.parse(path)
        require(canonical.relative == path && canonical.segments.isNotEmpty())
        require(size in 0..50L * 1024 * 1024 * 1024 && chunkSize in 1..5 * 1024 * 1024)
        require(sha256.matches(Regex("[a-f0-9]{64}")) && fingerprint.matches(Regex("[a-f0-9]{64}")))
        require(maxOf(1L, (size + chunkSize - 1) / chunkSize) <= 100_000)
    }
}
data class UploadRecord(val version: Int = 1, val id: String, val owner: UploadOwner, val spec: UploadSpec,
    var state: String = "UPLOADING", val createdAt: Long, val hashes: MutableMap<Int, String> = linkedMapOf(),
    var stageIdentity: String? = null, var error: String? = null) {
    fun payload(): Map<String, Any?> = mapOf("version" to version, "uploadId" to id, "filename" to spec.path.substringAfterLast('/'),
        "path" to spec.path, "totalSize" to spec.size, "totalChunks" to spec.chunks, "chunkSize" to spec.chunkSize,
        "fingerprint" to spec.fingerprint, "state" to state, "completedChunks" to hashes.keys.sorted(), "chunkHashes" to hashes,
        "sha256" to if (state == "COMPLETED") spec.sha256 else null,
        "bytesWritten" to if (state == "COMPLETED") spec.size else null, "error" to error)
}

/** Bytes copied between mid-copy authority re-checks (see AuthorityRecheck). */
const val AUTHORITY_RECHECK_BYTES = 1024L * 1024

/** Private, fsynced chunk/receipt journal. Provider publication happens only after full readback. */
class VerifiedUploadStore(private val directory: File, private val storage: OfflineStorage,
    private val now: () -> Long = System::currentTimeMillis, private val capacity: Int = 512,
    private val observer: (UploadRecord, TransferStatus, Long) -> Unit = { _, _, _ -> },
    /** One line per received chunk with where the time went; content-free (no paths, names or hashes). */
    private val timing: (String) -> Unit = {},
    /** An upload that nobody can go on with was removed. */
    private val onForgotten: (id: String) -> Unit = {}) {
    private val gson = Gson()
    /** Guards the set of receipts. One upload's own steps take [lockOf] only, so one file's bytes never wait for another's. */
    private val lock = directory.absolutePath.intern()
    private fun lockOf(id: String) = "${directory.absolutePath}/$id".intern()
    init { if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Upload journal unavailable") }
    private fun work(id: String): File {
        require(id.matches(ID))
        return File(directory, id)
    }
    private fun chunk(id: String, index: Int) = File(work(id), "chunk_$index")
    private fun acceptedBytes(row: UploadRecord) = row.hashes.keys.sumOf {
        minOf(row.spec.chunkSize.toLong(), row.spec.size - it.toLong() * row.spec.chunkSize)
    }
    private fun observe(row: UploadRecord, status: TransferStatus = when (row.state) {
        "COMPLETED" -> TransferStatus.COMPLETED
        "CANCELLED" -> if (row.error == null) TransferStatus.CANCELLED else TransferStatus.NEEDS_REVIEW
        "NEEDS_REVIEW" -> TransferStatus.NEEDS_REVIEW
        "VERIFYING", "PUBLISHING" -> TransferStatus.VERIFYING
        else -> if (row.error == null) TransferStatus.WAITING else TransferStatus.FAILED
    }, bytes: Long = acceptedBytes(row)) {
        // Display/notification failures must never alter the durable upload transaction.
        runCatching { observer(row, status, bytes) }
    }
    private fun save(row: UploadRecord) {
        val folder = work(row.id)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Upload journal unavailable")
        val temporary = File.createTempFile("journal_", ".tmp", folder)
        try {
            FileOutputStream(temporary).use { it.write(gson.toJson(row).toByteArray(Charsets.UTF_8)); it.fd.sync() }
            Files.move(temporary.toPath(), File(folder, "record.json").toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            observe(row)
        } finally { if (temporary.exists() && !temporary.delete()) throw IOException("Upload journal cleanup failed") }
    }
    private fun read(id: String, owner: UploadOwner): UploadRecord {
        val file = File(work(id), "record.json")
        if (!file.isFile) throw UploadMissing()
        if (file.length() > 8 * 1024 * 1024) throw IOException("Invalid upload journal")
        val row = try { gson.fromJson(file.readText(Charsets.UTF_8), UploadRecord::class.java) }
            catch (_: Exception) { throw IOException("Invalid upload journal") }
        if (row.version != 1 || row.id != id || row.owner != owner) throw StorageDeniedException()
        row.spec.validate()
        require(row.hashes.keys.all { it in 0 until row.spec.chunks })
        return row
    }
    private fun current(allowed: (String) -> Boolean, row: UploadRecord) {
        if (!allowed(row.spec.path)) throw StorageDeniedException()
    }
    /**
     * Keeps the journal below [capacity]. A cleanly finished or cancelled upload no longer needs its receipt (the file
     * itself then answers a repeated upload), so the oldest of those make room: without this, the 513th file ever sent
     * was refused. Uploads that can still go on and ones that need a look are never removed.
     */
    private fun makeRoom() {
        if (receiptFolders().size >= capacity) forgetAbandoned(receiptFolders())
        val receipts = receiptFolders()
        if (receipts.size < capacity) return
        val wanted = receipts.size - capacity + maxOf(1, capacity / 4)
        var removed = 0
        for (folder in receipts.sortedBy { File(it, "record.json").lastModified() }) {
            if (removed >= wanted) break
            synchronized(lockOf(folder.name)) {
                val row = runCatching { gson.fromJson(File(folder, "record.json").readText(Charsets.UTF_8), UploadRecord::class.java) }.getOrNull()
                if (row != null && row.state in setOf("COMPLETED", "CANCELLED") && row.error == null && folder.deleteRecursively()) removed++
            }
        }
        if (receipts.size - removed >= capacity) throw IllegalStateException("Upload receipt capacity reached")
    }
    private fun receiptFolders() = directory.listFiles().orEmpty().filter { File(it, "record.json").isFile }

    /**
     * Removes uploads that were left halfway, with the parts that arrived: those parts wait on the device's own storage,
     * and nothing else ever clears them. An upload belongs to one sign-in, and a sign-in ends after
     * [NodeSecurity.SESSION_TTL_MS]. So once nothing has arrived for that long, nobody can go on with it.
     * Returns how many were removed.
     */
    fun forgetAbandoned(): Int = forgetAbandoned(directory.listFiles().orEmpty().toList())

    // [makeRoom] gives only folders with a record: whoever holds the lock of one of those never waits for [lock].
    private fun forgetAbandoned(folders: List<File>): Int = folders.count { folder ->
        folder.isDirectory && folder.name.matches(ID) && quiet(folder) && synchronized(lockOf(folder.name)) {
            val record = File(folder, "record.json")
            // Without a record the app was closed in the very first moment of the upload.
            val left = quiet(folder) && (!record.isFile || runCatching { gson.fromJson(record.readText(Charsets.UTF_8), UploadRecord::class.java) }.getOrNull()
                .let { it != null && it.state == "UPLOADING" && it.stageIdentity == null })
            left && folder.deleteRecursively().also { gone -> if (gone) onForgotten(folder.name) }
        }
    }

    /** Whether nothing has been saved in [folder] for longer than a sign-in lasts. */
    private fun quiet(folder: File): Boolean {
        val last = maxOf(folder.lastModified(), File(folder, "record.json").lastModified())
        return now() - last > NodeSecurity.SESSION_TTL_MS
    }

    fun initialize(owner: UploadOwner, spec: UploadSpec, allowed: (String) -> Boolean): UploadRecord {
        spec.validate()
        if (!allowed(spec.path)) throw StorageDeniedException()
        val id = offlineHash(gson.toJson(listOf(owner.sessionHash, owner.generation, owner.storageId, spec.fingerprint)).toByteArray())
        return synchronized(lockOf(id)) { initialize(id, owner, spec, allowed) }
    }
    private fun initialize(id: String, owner: UploadOwner, spec: UploadSpec, allowed: (String) -> Boolean): UploadRecord {
        if (File(work(id), "record.json").exists()) {
            val old = read(id, owner)
            if (old.spec != spec) throw UploadConflict()
            observe(old)
            return old
        }
        // Taken only by an upload with no receipt yet, so makeRoom can never be waiting for this upload's own lock.
        synchronized(lock) { makeRoom() }
        val target = CanonicalStoragePath.parse(spec.path)
        if (storage.entry(target) != null) throw UploadConflict()
        storage.refusal(target, spec.size)?.let { throw UploadRefused(it) }
        val row = UploadRecord(id = id, owner = owner, spec = spec, createdAt = now())
        current(allowed, row); save(row)
        return row
    }
    /**
     * Re-checks upload authority before a copy, after every [AUTHORITY_RECHECK_BYTES] and after the copy.
     * The decisions that matter (before and after each chunk is copied, before publication, at commit)
     * are unchanged; mid-copy checks only stop a revoked transfer early. Checking around every read cost
     * ~2,500 checks (~9 s) per 5 MiB chunk on device, because request streams return ~4 KiB per read.
     */
    private class AuthorityRecheck(private val check: () -> Unit) {
        private var sinceCheck = 0L
        init { check() }
        fun advanced(count: Int) {
            sinceCheck += count
            if (sinceCheck >= AUTHORITY_RECHECK_BYTES) { check(); sinceCheck = 0 }
        }
        fun finish() = check()
    }
    private fun copyHash(input: InputStream, limit: Long, allowed: () -> Unit, output: java.io.OutputStream? = null,
        progress: (Long) -> Unit = {}): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024); var bytes = 0L
        val recheck = AuthorityRecheck(allowed)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            bytes += count
            if (bytes > limit) throw IllegalArgumentException("Upload length mismatch")
            digest.update(buffer, 0, count); output?.write(buffer, 0, count)
            progress(bytes)
            recheck.advanced(count)
        }
        recheck.finish()
        return bytes to digest.digest().joinToString("") { "%02x".format(it) }
    }
    fun receive(owner: UploadOwner, id: String, index: Int, hash: String, input: InputStream, allowed: (String) -> Boolean): UploadRecord = synchronized(lockOf(id)) {
        val row = read(id, owner); current(allowed, row)
        require(index in 0 until row.spec.chunks && hash.matches(Regex("[a-f0-9]{64}")))
        if (row.state == "CANCELLED") throw UploadStopped()
        if (row.state != "UPLOADING") throw UploadConflict()
        if (row.hashes[index] != null && row.hashes[index] != hash) throw UploadConflict()
        val length = minOf(row.spec.chunkSize.toLong(), row.spec.size - index.toLong() * row.spec.chunkSize)
        val temporary = File.createTempFile("incoming_", ".tmp", work(id))
        val base = acceptedBytes(row) - if (index in row.hashes) length else 0L
        observe(row, TransferStatus.ACTIVE)
        val started = System.nanoTime(); var checkNanos = 0L; var checks = 0; var syncNanos = 0L
        try {
            val received = FileOutputStream(temporary).use { output ->
                val result = input.use { copyHash(it, length, {
                    val checkStarted = System.nanoTime()
                    current(allowed, row)
                    checkNanos += System.nanoTime() - checkStarted; checks++
                }, output) {
                    bytes -> observe(row, TransferStatus.ACTIVE, base + bytes)
                } }
                val syncStarted = System.nanoTime(); output.fd.sync(); syncNanos = System.nanoTime() - syncStarted
                result
            }
            timing("UPLOAD_CHUNK_TIMING bytes=$length totalMs=${(System.nanoTime() - started) / 1_000_000} " +
                "authorityChecks=$checks authorityMs=${checkNanos / 1_000_000} fsyncMs=${syncNanos / 1_000_000}")
            require(received.first == length && received.second == hash)
            current(allowed, row)
            if (row.hashes[index] != null) {
                val previous = chunk(id, index).inputStream().use { copyHash(it, length, { current(allowed, row) }) }
                if (previous != received) throw UploadConflict()
            } else {
                Files.move(temporary.toPath(), chunk(id, index).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                row.hashes[index] = hash
            }
            row.error = null; save(row)
            row
        } catch (error: Exception) {
            observe(row, TransferStatus.FAILED)
            throw error
        } finally { if (temporary.exists() && !temporary.delete()) throw IOException("Upload chunk cleanup failed") }
    }
    fun status(owner: UploadOwner, id: String, allowed: (String) -> Boolean): UploadRecord = synchronized(lockOf(id)) {
        val row = read(id, owner); current(allowed, row)
        if (row.state in setOf("VERIFYING", "PUBLISHING")) {
            row.state = "NEEDS_REVIEW"; row.error = "PUBLICATION_INTERRUPTED"; save(row)
        }
        observe(row); row
    }
    fun complete(owner: UploadOwner, id: String, allowed: (String) -> Boolean): UploadRecord = synchronized(lockOf(id)) {
        val row = read(id, owner); current(allowed, row)
        if (row.state == "COMPLETED") { observe(row); return@synchronized row }
        if (row.state == "CANCELLED") throw UploadStopped()
        if (row.state != "UPLOADING" || row.hashes.size != row.spec.chunks) throw UploadConflict()
        val target = CanonicalStoragePath.parse(row.spec.path)
        if (storage.entry(target) != null) throw UploadConflict()
        val parent = CanonicalStoragePath.parse(target.segments.dropLast(1).joinToString("/"))
        // Usually the folder is there already: one look instead of one per folder on the way to it.
        val existing = storage.entry(parent); current(allowed, row)
        if (existing != null && !existing.isDirectory) throw UploadConflict()
        var path = CanonicalStoragePath.parse("")
        for (segment in if (existing == null) parent.segments else emptyList()) {
            path = path.child(segment); current(allowed, row)
            val entry = storage.entry(path); current(allowed, row)
            if (entry == null) { if (!storage.mkdir(path) { current(allowed, row) }) throw IOException("Upload parent unavailable") }
            else if (!entry.isDirectory) throw UploadConflict()
        }
        current(allowed, row)
        val staged = storage.stage(parent, target.segments.last()) ?: throw IOException("Upload staging unavailable")
        row.stageIdentity = staged.identity; row.state = "VERIFYING"
        var published = false
        try {
            save(row)
            val digest = MessageDigest.getInstance("SHA-256"); var total = 0L
            staged.output.use { output ->
                for (index in 0 until row.spec.chunks) {
                    val file = chunk(id, index)
                    val length = minOf(row.spec.chunkSize.toLong(), row.spec.size - index.toLong() * row.spec.chunkSize)
                    val verified = file.inputStream().use { copyHash(it, length, { current(allowed, row) }) }
                    if (verified.first != length || verified.second != row.hashes[index]) throw UploadConflict()
                    file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        val recheck = AuthorityRecheck { current(allowed, row) }
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count; require(total <= row.spec.size)
                            digest.update(buffer, 0, count); output.write(buffer, 0, count)
                            recheck.advanced(count)
                        }
                        recheck.finish()
                    }
                }
            }
            if (total != row.spec.size || digest.digest().joinToString("") { "%02x".format(it) } != row.spec.sha256) throw UploadConflict()
            val stored = staged.input()?.use { copyHash(it, row.spec.size, { current(allowed, row) }) } ?: throw IOException("Upload readback unavailable")
            if (stored != (row.spec.size to row.spec.sha256)) throw UploadConflict()
            current(allowed, row); row.state = "PUBLISHING"; save(row)
            if (!staged.commit { allowed(row.spec.path) }) throw UploadConflict()
            published = true
            val final = storage.input(target)?.use { copyHash(it, row.spec.size, { current(allowed, row) }) } ?: throw IOException("Final upload readback unavailable")
            if (final != stored) throw IOException("Final upload integrity unconfirmed")
            row.state = "COMPLETED"; row.stageIdentity = null; row.error = null; save(row)
            // A complete receipt is durable before releasing local chunk bytes.
            if (row.hashes.keys.any { chunk(id, it).exists() && !chunk(id, it).delete() }) {
                row.error = "LOCAL_CACHE_CLEANUP_REQUIRED"; save(row)
            }
            row
        } catch (error: Exception) {
            val uncertain = published || row.state == "PUBLISHING"
            row.state = if (uncertain) "NEEDS_REVIEW" else "UPLOADING"
            row.error = if (uncertain) "PUBLICATION_UNCONFIRMED" else "FINALIZATION_REJECTED"
            save(row); throw error
        } finally {
            if (!published) {
                try { staged.abort(); row.stageIdentity = null; save(row) }
                catch (_: Exception) { row.state = "NEEDS_REVIEW"; row.error = "STAGING_CLEANUP_UNCONFIRMED"; save(row) }
            }
        }
    }
    fun cancel(owner: UploadOwner, id: String, allowed: (String) -> Boolean): UploadRecord = synchronized(lockOf(id)) {
        val row = read(id, owner); current(allowed, row)
        if (row.state == "COMPLETED") { observe(row); return@synchronized row }
        if (row.state == "NEEDS_REVIEW") {
            val identity = row.stageIdentity ?: throw UploadConflict()
            if (!storage.discardStaged(identity, CanonicalStoragePath.parse(row.spec.path))) throw UploadConflict()
            row.stageIdentity = null
        } else if (row.stageIdentity != null || row.state in setOf("VERIFYING", "PUBLISHING")) throw UploadConflict()
        row.state = "CANCELLED"; row.error = null; save(row)
        try {
            row.hashes.keys.forEach { if (chunk(id, it).exists() && !chunk(id, it).delete()) throw IOException("Upload cleanup failed") }
        } catch (failure: IOException) {
            row.error = "UPLOAD_CLEANUP_REQUIRED"; save(row); throw failure
        }
        row
    }

    private companion object { val ID = Regex("[a-f0-9]{64}") }
}
