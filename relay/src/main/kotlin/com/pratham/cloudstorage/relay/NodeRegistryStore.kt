package com.pratham.cloudstorage.relay

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

/**
 * Bounded, per-relay-instance persistence for node metadata.
 *
 * The file contains only the fields in [NodeRecord]. It is local operational metadata and is
 * deliberately not a session, credential, request, or connection store. Each instance owns its
 * own in-memory map and configured file; there is no process-wide registry.
 *
 * Crash-retention contract: a snapshot is considered successfully published only after its
 * temporary file has been flushed with [FileChannel.force] and atomically moved into place. If
 * the process stops before that point, readers see the previous successfully published complete
 * snapshot (or no snapshot), never a partially written target. A heartbeat that was only marked
 * dirty and had not reached a successful publication can be lost. This class makes no stronger
 * claim about sudden power loss, filesystem journaling, or storage hardware behavior than the
 * guarantees provided by the platform's fsync and atomic-move operations.
 */
internal class NodeRegistryStore(
    private val config: RelayConfig,
    private val metrics: RelayMetrics,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /** The local, non-session metadata retained for one relay node. */
    internal data class NodeRecord(
        val nodeId: String,
        val lastHeartbeat: Long,
        val storageUsedBytes: Long,
        val storageTotalBytes: Long,
        val isPublic: Boolean
    )

    private val lock = Any()
    private val persistenceFile: Path = config.persistenceFile.absoluteFile.toPath()
    private val records = LinkedHashMap<String, NodeRecord>()
    private val maximumPersistenceBytes = calculateMaximumPersistenceBytes(config.maxRegistryRecords)

    private var dirty = false
    private var healthy = false
    private var closed = false
    private var corruptionBlocked = false
    private var knownFileExisted = false
    private var knownFileDigest: ByteArray? = null

    init {
        require(config.registryTtlMillis > 0) { "Invalid node registry configuration" }
        require(config.maxRegistryRecords > 0) { "Invalid node registry configuration" }
        synchronized(lock) {
            initializeLocked()
        }
    }

    /**
     * Refreshes a node's heartbeat and optionally replaces its storage/public metadata.
     *
     * New records and metadata changes request an immediate publication. Heartbeat-only changes
     * remain dirty for the parent's periodic [maintain] call, which must run at least every ten
     * seconds. A failed publication is retained in memory and retried by [maintain].
     */
    fun updateHeartbeat(
        nodeId: String,
        storageUsedBytes: Long? = null,
        storageTotalBytes: Long? = null,
        isPublic: Boolean? = null
    ) {
        requireValidNodeId(nodeId)
        storageUsedBytes?.let(::requireValidStorageValue)
        storageTotalBytes?.let(::requireValidStorageValue)

        synchronized(lock) {
            checkOpenLocked()
            val now = currentTimeLocked() ?: return
            val pruned = pruneExpiredLocked(now)
            val previous = records[nodeId]
            val used = storageUsedBytes ?: previous?.storageUsedBytes ?: 0L
            val total = storageTotalBytes ?: previous?.storageTotalBytes ?: 0L
            requireValidStorageStats(used, total)

            if (previous == null && records.size >= config.maxRegistryRecords) {
                evictOldestLocked()
            }

            val next = NodeRecord(
                nodeId = nodeId,
                lastHeartbeat = now,
                storageUsedBytes = used,
                storageTotalBytes = total,
                isPublic = isPublic ?: previous?.isPublic ?: true
            )
            records[nodeId] = next
            val metadataChanged = previous == null ||
                previous.storageUsedBytes != next.storageUsedBytes ||
                previous.storageTotalBytes != next.storageTotalBytes ||
                previous.isPublic != next.isPublic
            dirty = true

            if (previous == null || metadataChanged || pruned) {
                persistLocked()
            }
        }
    }

    /**
     * Returns a current immutable record. Expired records are removed during the read and that
     * physical pruning is published when possible.
     */
    fun getRecord(nodeId: String): NodeRecord? {
        if (!isValidNodeId(nodeId)) return null
        synchronized(lock) {
            if (closed) return null
            val now = currentTimeLocked() ?: return null
            if (pruneExpiredLocked(now)) persistLocked()
            return records[nodeId]
        }
    }

    /** Returns whether the last load/publication attempt was healthy. */
    fun persistenceHealthy(): Boolean = synchronized(lock) { healthy }

    /**
     * Prunes expired records and publishes a dirty heartbeat snapshot. Parents should call this
     * at least every ten seconds, including when no new heartbeat arrives, so idle TTL expiry is
     * reflected on disk.
     */
    fun maintain() {
        synchronized(lock) {
            if (closed) return
            if (corruptionBlocked) {
                recoverCorruptFileLocked()
                if (corruptionBlocked) return
            }

            val now = currentTimeLocked() ?: return
            val pruned = pruneExpiredLocked(now)
            if (pruned || dirty) persistLocked()
            else if (!healthy) recoverStorageLocked()
            else Unit
        }
    }

    /** Flushes pending state once and makes this instance unusable. */
    fun close() {
        synchronized(lock) {
            if (closed) return
            maintainLockedForClose()
            closed = true
        }
    }

    private fun initializeLocked() {
        try {
            ensureParentLocked()
            if (Files.exists(persistenceFile)) {
                val loaded = readSnapshotLocked()
                records.putAll(loaded.records)
                rememberFileLocked(loaded.digest)
            } else {
                knownFileExisted = false
                knownFileDigest = null
            }
            healthy = true
            val now = currentTimeLocked() ?: return
            if (pruneExpiredLocked(now)) persistLocked()
        } catch (_: RegistryCorruptException) {
            records.clear()
            corruptionBlocked = true
            healthy = false
            recordPersistenceFailure()
        } catch (_: Exception) {
            healthy = false
            recordPersistenceFailure()
        }
    }

    private fun maintainLockedForClose() {
        if (corruptionBlocked) {
            recoverCorruptFileLocked()
            if (corruptionBlocked) return
        }
        val now = currentTimeLocked() ?: return
        val pruned = pruneExpiredLocked(now)
        if (pruned || dirty) persistLocked()
        else if (!healthy) recoverStorageLocked()
    }

    private fun recoverStorageLocked() {
        try {
            ensureParentLocked()
            if (Files.exists(persistenceFile)) {
                val loaded = readSnapshotLocked()
                if (!knownFileExisted) {
                    // Another owner created the file while this instance was unhealthy.
                    throw RegistryExternalStateException()
                }
                if (!loaded.digest.contentEquals(knownFileDigest ?: ByteArray(0))) {
                    throw RegistryExternalStateException()
                }
            }
            healthy = true
            if (dirty) persistLocked()
        } catch (_: RegistryCorruptException) {
            corruptionBlocked = true
            healthy = false
            recordPersistenceFailure()
        } catch (_: Exception) {
            healthy = false
            recordPersistenceFailure()
        }
    }

    private fun recoverCorruptFileLocked() {
        if (!Files.exists(persistenceFile)) {
            corruptionBlocked = false
            knownFileExisted = false
            knownFileDigest = null
            healthy = true
            return
        }

        try {
            val loaded = readSnapshotLocked()
            records.clear()
            records.putAll(loaded.records)
            rememberFileLocked(loaded.digest)
            corruptionBlocked = false
            healthy = true
            dirty = false
            val now = currentTimeLocked() ?: return
            if (pruneExpiredLocked(now)) persistLocked()
        } catch (_: RegistryCorruptException) {
            healthy = false
            recordPersistenceFailure()
        } catch (_: Exception) {
            healthy = false
            recordPersistenceFailure()
        }
    }

    private fun persistLocked(): Boolean {
        if (corruptionBlocked || closed) {
            healthy = false
            recordPersistenceFailure()
            return false
        }

        var temporary: Path? = null
        try {
            ensureParentLocked()
            verifyTargetUnchangedLocked()
            val snapshot = encodeSnapshot(records.values)
            if (snapshot.size.toLong() > maximumPersistenceBytes) throw RegistryPersistenceException()

            temporary = Files.createTempFile(
                persistenceFile.parent,
                ".${persistenceFile.fileName}.",
                ".tmp"
            )
            protectPathLocked(temporary, directory = false)
            writeAndForceLocked(temporary, snapshot)
            try {
                Files.move(
                    temporary,
                    persistenceFile,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                // Replacing in place would turn an unsupported atomic provider into a data-loss
                // path. The old target and the temp file are preserved/cleaned instead.
                throw RegistryPersistenceException()
            }
            temporary = null
            rememberFileLocked(sha256(snapshot))
            protectPathLocked(persistenceFile, directory = false)
            forceDirectoryMetadataLocked()
            dirty = false
            healthy = true
            return true
        } catch (_: RegistryExternalStateException) {
            corruptionBlocked = true
            healthy = false
            recordPersistenceFailure()
            return false
        } catch (_: Exception) {
            healthy = false
            recordPersistenceFailure()
            return false
        } finally {
            temporary?.let { deleteQuietly(it) }
        }
    }

    private fun verifyTargetUnchangedLocked() {
        val exists = Files.exists(persistenceFile)
        if (knownFileExisted) {
            if (!exists || !Files.isRegularFile(persistenceFile)) throw RegistryExternalStateException()
            val current = readSnapshotLocked()
            if (!current.digest.contentEquals(knownFileDigest ?: ByteArray(0))) {
                throw RegistryExternalStateException()
            }
        } else if (exists) {
            throw RegistryExternalStateException()
        }
    }

    private fun readSnapshotLocked(): LoadedSnapshot {
        if (!Files.isRegularFile(persistenceFile)) throw RegistryCorruptException()
        val bytes = readBoundedLocked(persistenceFile)
        val root = try {
            JsonParser.parseString(bytes.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            throw RegistryCorruptException()
        }
        if (!root.isJsonObject) throw RegistryCorruptException()
        val rootObject = root.asJsonObject
        val recordsJson = rootObject.objectMember("records")
        val version = rootObject.numberMember("schemaVersion")
        if (version != SCHEMA_VERSION.toLong() || rootObject.keys != SNAPSHOT_KEYS || !recordsJson.isJsonArray) {
            throw RegistryCorruptException()
        }
        val array = recordsJson.asJsonArray
        if (array.size() > config.maxRegistryRecords) throw RegistryCorruptException()

        val loaded = LinkedHashMap<String, NodeRecord>(array.size())
        array.forEach { element ->
            val record = decodeRecord(element)
            if (loaded.put(record.nodeId, record) != null) throw RegistryCorruptException()
        }
        return LoadedSnapshot(loaded, sha256(bytes))
    }

    private fun decodeRecord(element: JsonElement): NodeRecord {
        if (!element.isJsonObject) throw RegistryCorruptException()
        val objectValue = element.asJsonObject
        if (objectValue.keys != RECORD_KEYS) throw RegistryCorruptException()
        val nodeId = objectValue.stringMember("nodeId")
        if (!isValidNodeId(nodeId)) throw RegistryCorruptException()
        val heartbeat = objectValue.numberMember("lastHeartbeat")
        val used = objectValue.numberMember("storageUsedBytes")
        val total = objectValue.numberMember("storageTotalBytes")
        val isPublic = objectValue.booleanMember("isPublic")
        if (heartbeat < 0L) throw RegistryCorruptException()
        try {
            requireValidStorageStats(used, total)
        } catch (_: IllegalArgumentException) {
            throw RegistryCorruptException()
        }
        return NodeRecord(nodeId, heartbeat, used, total, isPublic)
    }

    private fun pruneExpiredLocked(now: Long): Boolean {
        var removed = false
        val iterator = records.entries.iterator()
        while (iterator.hasNext()) {
            val record = iterator.next().value
            if (now >= record.lastHeartbeat && now - record.lastHeartbeat >= config.registryTtlMillis) {
                iterator.remove()
                removed = true
            }
        }
        if (removed) dirty = true
        return removed
    }

    private fun evictOldestLocked() {
        val oldest = records.values.minWithOrNull(
            compareBy<NodeRecord> { it.lastHeartbeat }.thenBy { it.nodeId }
        ) ?: return
        records.remove(oldest.nodeId)
    }

    private fun currentTimeLocked(): Long? = try {
        clock().also { if (it < 0L) throw IllegalArgumentException("Invalid node registry time") }
    } catch (_: Exception) {
        healthy = false
        recordPersistenceFailure()
        null
    }

    private fun ensureParentLocked() {
        val parent = persistenceFile.parent ?: throw IOException()
        if (Files.exists(parent)) {
            if (!Files.isDirectory(parent)) throw IOException()
        } else if (!Files.createDirectories(parent).let { Files.isDirectory(parent) }) {
            throw IOException()
        }
        protectPathLocked(parent, directory = true)
    }

    private fun writeAndForceLocked(path: Path, bytes: ByteArray) {
        FileChannel.open(path, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
            var offset = 0
            while (offset < bytes.size) {
                offset += channel.write(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
            }
            channel.force(true)
        }
    }

    private fun forceDirectoryMetadataLocked() {
        val parent = persistenceFile.parent ?: return
        try {
            FileChannel.open(parent, StandardOpenOption.READ).use { it.force(true) }
        } catch (_: UnsupportedOperationException) {
            // Directory fsync is not available on every supported filesystem. The file itself
            // was forced and the move remained atomic; no stronger power-loss claim is made.
        }
    }

    private fun readBoundedLocked(path: Path): ByteArray {
        val output = ByteArrayOutputStream(minOf(maximumPersistenceBytes.toInt(), 64 * 1024))
        Files.newInputStream(path, StandardOpenOption.READ).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size().toLong() + count > maximumPersistenceBytes) {
                    throw RegistryCorruptException()
                }
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    private fun protectPathLocked(path: Path, directory: Boolean) {
        val permissions = try {
            Files.getPosixFilePermissions(path)
        } catch (_: UnsupportedOperationException) {
            return
        }
        val required = if (directory) DIRECTORY_PERMISSIONS else FILE_PERMISSIONS
        if (permissions != required) Files.setPosixFilePermissions(path, required)
    }

    private fun rememberFileLocked(digest: ByteArray) {
        knownFileExisted = true
        knownFileDigest = digest.copyOf()
    }

    private fun recordPersistenceFailure() {
        metrics.persistenceFailure()
    }

    private fun checkOpenLocked() {
        check(!closed) { "Node registry store is closed" }
    }

    private fun deleteQuietly(path: Path) {
        try {
            Files.deleteIfExists(path)
        } catch (_: Exception) {
            // A failed cleanup must not expose path or filesystem details to callers.
        }
    }

    private data class LoadedSnapshot(
        val records: Map<String, NodeRecord>,
        val digest: ByteArray
    )

    private class RegistryCorruptException : Exception()
    private class RegistryExternalStateException : Exception()
    private class RegistryPersistenceException : Exception()

    companion object {
        private const val SCHEMA_VERSION = 1
        private const val MAX_PERSISTENCE_BYTES = 8L * 1024L * 1024L
        private const val BYTES_PER_RECORD_BUDGET = 512L
        private const val PERSISTENCE_OVERHEAD_BYTES = 1_024L
        private const val NODE_ID_LENGTH = 64
        private val NODE_ID_PATTERN = Regex("[A-F0-9]{${NODE_ID_LENGTH}}")
        private val SNAPSHOT_KEYS = setOf("schemaVersion", "records")
        private val RECORD_KEYS = setOf(
            "nodeId",
            "lastHeartbeat",
            "storageUsedBytes",
            "storageTotalBytes",
            "isPublic"
        )
        private val FILE_PERMISSIONS: Set<PosixFilePermission> = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE
        )
        private val DIRECTORY_PERMISSIONS: Set<PosixFilePermission> = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE
        )

        private fun calculateMaximumPersistenceBytes(maxRecords: Int): Long {
            val recordsBudget = maxRecords.toLong().coerceAtMost(MAX_PERSISTENCE_BYTES / BYTES_PER_RECORD_BUDGET)
            return (PERSISTENCE_OVERHEAD_BYTES + recordsBudget * BYTES_PER_RECORD_BUDGET)
                .coerceAtMost(MAX_PERSISTENCE_BYTES)
        }

        private fun encodeSnapshot(records: Collection<NodeRecord>): ByteArray {
            val root = JsonObject()
            root.addProperty("schemaVersion", SCHEMA_VERSION)
            val array = JsonArray()
            records.sortedBy { it.nodeId }.forEach { record ->
                val objectValue = JsonObject()
                objectValue.addProperty("nodeId", record.nodeId)
                objectValue.addProperty("lastHeartbeat", record.lastHeartbeat)
                objectValue.addProperty("storageUsedBytes", record.storageUsedBytes)
                objectValue.addProperty("storageTotalBytes", record.storageTotalBytes)
                objectValue.addProperty("isPublic", record.isPublic)
                array.add(objectValue)
            }
            root.add("records", array)
            return root.toString().toByteArray(Charsets.UTF_8)
        }

        private fun sha256(bytes: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(bytes)

        private fun requireValidNodeId(nodeId: String) {
            require(isValidNodeId(nodeId)) { "Invalid node registry record" }
        }

        private fun isValidNodeId(nodeId: String): Boolean = NODE_ID_PATTERN.matches(nodeId)

        private fun requireValidStorageValue(value: Long) {
            require(value >= 0L) { "Invalid node registry record" }
        }

        private fun requireValidStorageStats(used: Long, total: Long) {
            requireValidStorageValue(used)
            requireValidStorageValue(total)
            require(used <= total) { "Invalid node registry record" }
        }

        private fun JsonObject.stringMember(name: String): String {
            val value = get(name) ?: throw RegistryCorruptException()
            if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) throw RegistryCorruptException()
            return value.asString
        }

        private fun JsonObject.booleanMember(name: String): Boolean {
            val value = get(name) ?: throw RegistryCorruptException()
            if (!value.isJsonPrimitive || !value.asJsonPrimitive.isBoolean) throw RegistryCorruptException()
            return value.asBoolean
        }

        private fun JsonObject.numberMember(name: String): Long {
            val value = get(name) ?: throw RegistryCorruptException()
            if (!value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) throw RegistryCorruptException()
            val raw = value.asJsonPrimitive.asString
            if (!raw.matches(Regex("(?:0|[1-9][0-9]*)"))) throw RegistryCorruptException()
            return raw.toLongOrNull() ?: throw RegistryCorruptException()
        }

        private fun JsonObject.objectMember(name: String): JsonElement {
            return get(name) ?: throw RegistryCorruptException()
        }

        private val JsonObject.keys: Set<String>
            get() = keySet()
    }
}
