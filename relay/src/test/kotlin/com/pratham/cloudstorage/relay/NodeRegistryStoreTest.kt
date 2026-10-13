package com.pratham.cloudstorage.relay

import com.google.gson.JsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NodeRegistryStoreTest {
    @Test
    fun `round trips immutable records across restart`() = withTempDirectory { directory ->
        var now = 1_000L
        val config = config(directory)
        val id = nodeId('A')

        val first = NodeRegistryStore(config, RelayMetrics()) { now }
        first.updateHeartbeat(id, storageUsedBytes = 10L, storageTotalBytes = 100L, isPublic = false)
        assertEquals(NodeRegistryStore.NodeRecord(id, now, 10L, 100L, false), first.getRecord(id))
        assertTrue(first.persistenceHealthy())
        first.close()

        now = 1_001L
        val restarted = NodeRegistryStore(config, RelayMetrics()) { now }
        assertEquals(NodeRegistryStore.NodeRecord(id, 1_000L, 10L, 100L, false), restarted.getRecord(id))
        assertTrue(restarted.persistenceHealthy())
        restarted.close()
    }

    @Test
    fun `heartbeat-only changes flush through maintain`() = withTempDirectory { directory ->
        var now = 10L
        val config = config(directory)
        val id = nodeId('B')
        val store = NodeRegistryStore(config, RelayMetrics()) { now }
        store.updateHeartbeat(id, storageUsedBytes = 1L, storageTotalBytes = 2L)

        now = 20L
        store.updateHeartbeat(id)
        val beforeMaintain = Files.readString(config.persistenceFile.toPath())
        assertTrue(beforeMaintain.contains("\"lastHeartbeat\":10"))

        store.maintain()
        val afterMaintain = Files.readString(config.persistenceFile.toPath())
        assertTrue(afterMaintain.contains("\"lastHeartbeat\":20"))
        store.close()
    }

    @Test
    fun `TTL is applied on reads and physically pruned while idle`() = withTempDirectory { directory ->
        var now = 100L
        val config = config(directory, ttlMillis = 50L)
        val expiredId = nodeId('C')
        val liveId = nodeId('D')
        val store = NodeRegistryStore(config, RelayMetrics()) { now }
        store.updateHeartbeat(expiredId, storageUsedBytes = 1L, storageTotalBytes = 2L)
        now = 120L
        store.updateHeartbeat(liveId, storageUsedBytes = 1L, storageTotalBytes = 2L)

        now = 151L
        assertNull(store.getRecord(expiredId))
        assertNotNull(store.getRecord(liveId))
        assertFalse(Files.readString(config.persistenceFile.toPath()).contains(expiredId))

        now = 171L
        store.maintain()
        assertFalse(Files.readString(config.persistenceFile.toPath()).contains(liveId))
        store.close()

        val restarted = NodeRegistryStore(config, RelayMetrics()) { now }
        assertNull(restarted.getRecord(expiredId))
        assertNull(restarted.getRecord(liveId))
        restarted.close()
    }

    @Test
    fun `cap evicts the deterministic oldest record`() = withTempDirectory { directory ->
        var now = 100L
        val config = config(directory, maxRecords = 2)
        val firstId = nodeId('E')
        val secondId = nodeId('F')
        val thirdId = nodeId('0')
        val store = NodeRegistryStore(config, RelayMetrics()) { now }
        store.updateHeartbeat(firstId, storageUsedBytes = 1L, storageTotalBytes = 2L)
        now = 200L
        store.updateHeartbeat(secondId, storageUsedBytes = 1L, storageTotalBytes = 2L)
        now = 300L
        store.updateHeartbeat(thirdId, storageUsedBytes = 1L, storageTotalBytes = 2L)

        assertNull(store.getRecord(firstId))
        assertNotNull(store.getRecord(secondId))
        assertNotNull(store.getRecord(thirdId))
        store.close()

        val restarted = NodeRegistryStore(config, RelayMetrics()) { now }
        assertNull(restarted.getRecord(firstId))
        assertNotNull(restarted.getRecord(secondId))
        assertNotNull(restarted.getRecord(thirdId))
        restarted.close()
    }

    @Test
    fun `same heartbeat timestamp uses node id as deterministic eviction tie breaker`() = withTempDirectory { directory ->
        val now = 500L
        val config = config(directory, maxRecords = 2)
        val a = nodeId('A')
        val b = nodeId('B')
        val c = nodeId('C')
        val store = NodeRegistryStore(config, RelayMetrics()) { now }
        store.updateHeartbeat(b, storageUsedBytes = 1L, storageTotalBytes = 2L)
        store.updateHeartbeat(a, storageUsedBytes = 1L, storageTotalBytes = 2L)
        store.updateHeartbeat(c, storageUsedBytes = 1L, storageTotalBytes = 2L)

        assertNull(store.getRecord(a))
        assertNotNull(store.getRecord(b))
        assertNotNull(store.getRecord(c))
        store.close()
    }

    @Test
    fun `corrupt state is preserved and valid replacement permits recovery`() = withTempDirectory { directory ->
        val config = config(directory)
        Files.createDirectories(config.dataDir.toPath())
        val corrupt = JsonObject().apply {
            addProperty("schemaVersion", 1)
            addProperty("unexpected", "preserve me")
        }.toString().toByteArray()
        Files.write(config.persistenceFile.toPath(), corrupt)

        val metrics = RelayMetrics()
        val store = NodeRegistryStore(config, metrics) { 700L }
        assertFalse(store.persistenceHealthy())
        store.updateHeartbeat(nodeId('1'), storageUsedBytes = 1L, storageTotalBytes = 2L)
        store.maintain()
        assertContentEquals(corrupt, Files.readAllBytes(config.persistenceFile.toPath()))

        val replacementDirectory = directory.resolve("replacement")
        val replacementConfig = config(replacementDirectory)
        val replacementId = nodeId('2')
        val replacement = NodeRegistryStore(replacementConfig, RelayMetrics()) { 700L }
        replacement.updateHeartbeat(replacementId, storageUsedBytes = 3L, storageTotalBytes = 4L)
        replacement.close()
        Files.write(config.persistenceFile.toPath(), Files.readAllBytes(replacementConfig.persistenceFile.toPath()))

        store.maintain()
        assertTrue(store.persistenceHealthy())
        assertEquals(NodeRegistryStore.NodeRecord(replacementId, 700L, 3L, 4L, true), store.getRecord(replacementId))
        assertNull(store.getRecord(nodeId('1')))
        store.close()
    }

    @Test
    fun `storage failure retries after the data directory recovers and leaves no temp files`() = withTempDirectory { directory ->
        val dataPath = directory.resolve("data")
        Files.write(dataPath, byteArrayOf(1))
        val config = config(dataPath)
        val id = nodeId('3')
        val store = NodeRegistryStore(config, RelayMetrics()) { 800L }
        assertFalse(store.persistenceHealthy())

        store.updateHeartbeat(id, storageUsedBytes = 5L, storageTotalBytes = 6L)
        Files.delete(dataPath)
        Files.createDirectory(dataPath)
        store.maintain()

        assertTrue(store.persistenceHealthy())
        assertEquals(NodeRegistryStore.NodeRecord(id, 800L, 5L, 6L, true), store.getRecord(id))
        assertTrue(Files.list(dataPath).use { entries -> entries.noneMatch { it.fileName.toString().endsWith(".tmp") } })
        store.close()
    }

    @Test
    fun `instances in separate application directories cannot see each other`() = withTempDirectory { directory ->
        var now = 900L
        val firstConfig = config(directory.resolve("one"))
        val secondConfig = config(directory.resolve("two"))
        val id = nodeId('4')
        val first = NodeRegistryStore(firstConfig, RelayMetrics()) { now }
        val second = NodeRegistryStore(secondConfig, RelayMetrics()) { now }

        first.updateHeartbeat(id, storageUsedBytes = 7L, storageTotalBytes = 8L, isPublic = false)
        now = 901L
        second.updateHeartbeat(id, storageUsedBytes = 1L, storageTotalBytes = 2L, isPublic = true)

        assertEquals(NodeRegistryStore.NodeRecord(id, 900L, 7L, 8L, false), first.getRecord(id))
        assertEquals(NodeRegistryStore.NodeRecord(id, 901L, 1L, 2L, true), second.getRecord(id))
        assertTrue(Files.exists(firstConfig.persistenceFile.toPath()))
        assertTrue(Files.exists(secondConfig.persistenceFile.toPath()))
        first.close()
        second.close()
    }

    @Test
    fun `invalid ids and statistics are rejected and invalid snapshots are not loaded`() = withTempDirectory { directory ->
        val config = config(directory)
        val store = NodeRegistryStore(config, RelayMetrics())
        assertFailsWith<IllegalArgumentException> { store.updateHeartbeat("not-a-node") }
        assertFailsWith<IllegalArgumentException> {
            store.updateHeartbeat(nodeId('A'), storageUsedBytes = -1L, storageTotalBytes = 1L)
        }
        assertFailsWith<IllegalArgumentException> {
            store.updateHeartbeat(nodeId('A'), storageUsedBytes = 2L, storageTotalBytes = 1L)
        }
        store.close()

        val invalid = """
            {"schemaVersion":1,"records":[{"nodeId":"${nodeId('5')}","lastHeartbeat":1,"storageUsedBytes":2,"storageTotalBytes":1,"isPublic":true}]}
        """.trimIndent().toByteArray()
        Files.write(config.persistenceFile.toPath(), invalid)
        val reloaded = NodeRegistryStore(config, RelayMetrics())
        assertFalse(reloaded.persistenceHealthy())
        assertContentEquals(invalid, Files.readAllBytes(config.persistenceFile.toPath()))
        reloaded.close()
    }

    private fun config(
        directory: Path,
        ttlMillis: Long = 1_000L,
        maxRecords: Int = 10
    ): RelayConfig = RelayConfig.fromEnvironment(
        mapOf(
            "RELAY_DATA_DIR" to directory.toString(),
            "RELAY_REGISTRY_TTL_MILLIS" to ttlMillis.toString(),
            "RELAY_MAX_REGISTRY_RECORDS" to maxRecords.toString()
        )
    )

    private fun nodeId(character: Char): String = character.toString().repeat(64)

    private fun withTempDirectory(block: (Path) -> Unit) {
        val directory = Files.createTempDirectory("node-registry-store-test-")
        try {
            block(directory)
        } finally {
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
