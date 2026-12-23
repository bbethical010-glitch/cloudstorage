package com.pratham.cloudstorage

import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** Why this storage can never take a file, whatever is sent. [code] goes to the browser, which says it in plain words. */
enum class StorageRefusal(val status: Int) {
    /** FAT32 holds files up to 4 GB. */
    FILE_TOO_BIG_FOR_DRIVE(413),
    DRIVE_FULL(507),
    /** A name that this drive, or a Windows computer reading it, cannot hold. */
    NAME_NOT_ALLOWED_ON_DRIVE(422),
    /** The drive ignores upper and lower case, and holds this name in another spelling. */
    NAME_DIFFERS_ONLY_IN_CASE(409);
    val code: String get() = name
}

interface OfflineStorage : ShareStorage {
    /** Asked before any bytes of a new file are sent, so that nobody uploads 5 GB to hear that it does not fit. */
    fun refusal(path: CanonicalStoragePath, size: Long): StorageRefusal? = null
    /** Explicitly discard an unpublished stage only when the final destination is absent. */
    fun discardStaged(identity: String, target: CanonicalStoragePath): Boolean = false
    fun mkdir(path: CanonicalStoragePath): Boolean
    fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath): Boolean
    fun delete(path: CanonicalStoragePath): Boolean
    fun mkdir(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean { beforeMutation(); return mkdir(path) }
    fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean { beforeMutation(); return rename(source, destination) }
    fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean { beforeMutation(); return delete(path) }
    /** A delete on behalf of [principal]; storage with a Bin moves the item there under that person. */
    fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit, principal: StoragePrincipal?): Boolean = delete(path, beforeMutation)
}

class OfflineConflict : Exception()
class OfflineCancelled : Exception()
class OfflineReviewLimit : Exception()

/** Bound, non-evicting receipts live only within one storage-context/listener incarnation. */
class OfflineReceipts(private val capacity: Int = 4096) {
    class Ticket(val id: String, val owner: String, val fingerprint: String?, val operation: String, val path: String) {
        val cancelled = AtomicBoolean(false)
        @Volatile var state = "REPLAYING"
        @Volatile var error: String? = null
        @Volatile var bytesWritten: Long? = null
        @Volatile var sha256: String? = null
        fun payload(): Map<String, Any?> = mapOf("id" to id, "fingerprint" to fingerprint, "state" to state,
            "operation" to operation, "path" to path, "error" to error, "bytesWritten" to bytesWritten, "sha256" to sha256)
    }
    private val tickets = linkedMapOf<String, Ticket>()
    private fun key(owner: String, id: String) = "$owner:$id"
    @Synchronized fun begin(owner: String, id: String, fingerprint: String, operation: String, path: String): Pair<Ticket, Boolean> {
        val key = key(owner, id)
        tickets[key]?.let {
            if (it.fingerprint != null && (it.fingerprint != fingerprint || it.operation != operation || it.path != path)) throw OfflineConflict()
            return it to false
        }
        if (tickets.size >= capacity) throw IllegalStateException("Offline receipt capacity reached")
        return Ticket(id, owner, fingerprint, operation, path).also { tickets[key] = it } to true
    }
    @Synchronized fun get(owner: String, id: String): Ticket? = tickets[key(owner, id)]
    @Synchronized fun cancel(owner: String, id: String): Ticket {
        val key = key(owner, id)
        val ticket = tickets[key] ?: run {
            if (tickets.size >= capacity) throw IllegalStateException("Offline receipt capacity reached")
            Ticket(id, owner, null, "cancel", "").also { it.state = "CANCELLED"; tickets[key] = it }
        }
        if (ticket.state != "COMPLETED") ticket.cancelled.set(true)
        return ticket
    }
}

/** Strong source revision includes provider identity and recursive bytes; no display-name authority. */
object OfflineRevision {
    fun hash(storage: ShareStorage, path: CanonicalStoragePath, allowed: (String) -> Boolean): String {
        val hash = MessageDigest.getInstance("SHA-256")
        var count = 0
        var total = 0L
        fun field(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            hash.update(bytes)
        }
        fun walk(current: CanonicalStoragePath, depth: Int) {
            if (!allowed(current.relative)) throw StorageDeniedException()
            if (depth > 64 || ++count > 10_000) throw OfflineReviewLimit()
            val entry = storage.entry(current) ?: throw OfflineConflict()
            if (!allowed(current.relative)) throw StorageDeniedException()
            listOf(entry.path, entry.identity.orEmpty(), entry.isDirectory.toString(), entry.size.toString(), entry.lastModified.toString()).forEach(::field)
            val children = if (entry.isDirectory) storage.children(current).sortedBy { it.name } else emptyList()
            if (!allowed(current.relative)) throw StorageDeniedException()
            if (entry.isDirectory) {
                field(children.size.toString())
                children.forEach { child -> walk(current.child(child.name), depth + 1) }
            } else {
                val contentHash = MessageDigest.getInstance("SHA-256")
                val source = storage.input(current) ?: throw IOException("Source unavailable")
                source.use {
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (!allowed(current.relative)) throw StorageDeniedException()
                        val read = it.read(buffer)
                        if (!allowed(current.relative)) throw StorageDeniedException()
                        if (read < 0) break
                        total = Math.addExact(total, read.toLong())
                        if (total > 100L * 1024 * 1024) throw OfflineReviewLimit()
                        contentHash.update(buffer, 0, read)
                    }
                }
                field(contentHash.digest().joinToString("") { "%02x".format(it) })
            }
            if (!allowed(current.relative)) throw StorageDeniedException()
            val after = storage.entry(current)
            if (!allowed(current.relative)) throw StorageDeniedException()
            if (after != entry) throw OfflineConflict()
            if (entry.isDirectory) {
                val afterChildren = storage.children(current).sortedBy { it.name }
                if (!allowed(current.relative)) throw StorageDeniedException()
                if (afterChildren != children) throw OfflineConflict()
            }
        }
        walk(path, 0)
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}

fun offlineHash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
