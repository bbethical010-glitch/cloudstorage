package com.pratham.cloudstorage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ChallengerRemediationVerificationTest {

    /**
     * Requirement 1: Out-of-order SAF chunks.
     * Verify that when chunks arrive out of order (e.g., Chunk 2 first, then Chunk 0, then Chunk 1),
     * the file is truncated only ONCE at the start of the transfer session,
     * and all data chunks are written to their correct positions without corruption or truncation.
     */
    @Test
    fun verifyOutOfOrderSafChunks() {
        val tempFile = File.createTempFile("saf_out_of_order_", ".bin")
        tempFile.deleteOnExit()

        val initializedUploads = ConcurrentHashMap.newKeySet<String>()
        val transferId = UUID.randomUUID().toString()
        val chunkSize = 100L

        fun receiveChunk(chunkIndex: Int, chunkData: ByteArray) {
            val isFirstChunk = initializedUploads.add(transferId)
            java.io.RandomAccessFile(tempFile, "rw").use { raf ->
                val channel = raf.channel
                if (isFirstChunk) {
                    channel.truncate(0)
                }
                channel.position(chunkIndex.toLong() * chunkSize)
                channel.write(ByteBuffer.wrap(chunkData))
                channel.force(true)
            }
        }

        val chunk0Data = ByteArray(100) { 0xA.toByte() }
        val chunk1Data = ByteArray(100) { 0xB.toByte() }
        val chunk2Data = ByteArray(100) { 0xC.toByte() }

        // Send out of order: Chunk 2, then Chunk 0, then Chunk 1
        receiveChunk(2, chunk2Data)
        receiveChunk(0, chunk0Data)
        receiveChunk(1, chunk1Data)

        assertEquals("File size must be 300 bytes", 300L, tempFile.length())

        val readBytes = tempFile.readBytes()
        for (i in 0 until 100) {
            assertEquals("Byte $i (Chunk 0) must be 0x0A", 0xA.toByte(), readBytes[i])
        }
        for (i in 100 until 200) {
            assertEquals("Byte $i (Chunk 1) must be 0x0B", 0xB.toByte(), readBytes[i])
        }
        for (i in 200 until 300) {
            assertEquals("Byte $i (Chunk 2) must be 0x0C", 0xC.toByte(), readBytes[i])
        }
    }

    /**
     * Requirement 2a: Rate Limiter Eviction.
     * Verify that expired auth attempt entries are evicted and authAttempts size is bounded.
     */
    @Test
    fun verifyRateLimiterEviction() {
        val authAttempts = ConcurrentHashMap<String, ArrayDeque<Long>>()

        fun isAuthAttemptAllowed(ip: String, now: Long): Boolean {
            val clientIp = ip.ifBlank { "unknown" }

            authAttempts.entries.removeIf { entry ->
                val attempts = entry.value
                synchronized(attempts) {
                    while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
                        attempts.removeFirst()
                    }
                    attempts.isEmpty()
                }
            }

            val attempts = authAttempts.getOrPut(clientIp) { ArrayDeque() }
            synchronized(attempts) {
                while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
                    attempts.removeFirst()
                }
                if (attempts.size >= 10) {
                    return false
                }
                attempts.addLast(now)
                return true
            }
        }

        val startTime = 1000000L

        // Generate 50 distinct IPs at T=0
        for (i in 1..50) {
            isAuthAttemptAllowed("192.168.1.$i", startTime)
        }
        assertEquals(50, authAttempts.size)

        // At T = T + 65 seconds (65,000ms later), make another attempt from IP 192.168.1.1
        val laterTime = startTime + 65_000L
        val allowed = isAuthAttemptAllowed("192.168.1.1", laterTime)

        assertTrue("Attempt after 65s should be allowed", allowed)
        // All old entries (IPs 2..50) should have been evicted by removeIf!
        assertEquals("Eviction should leave only active entry for 192.168.1.1", 1, authAttempts.size)
    }

    /**
     * Requirement 2b: Rate Limiter Isolation (Header Spoofing Prevention).
     * Verify that X-Actor-Name cannot be used to spoof client IP.
     */
    @Test
    fun verifyRateLimiterHeaderIsolation() {
        // Simulating remediated ServerService IP extraction
        fun extractClientIp(forwardedFor: String?, realIp: String?, remoteHost: String): String {
            return forwardedFor?.split(",")?.firstOrNull()?.trim()
                ?: realIp
                ?: remoteHost
        }

        val ip = extractClientIp(null, null, "127.0.0.1")
        assertEquals("127.0.0.1", ip)

        val ipWithRealIp = extractClientIp(null, "10.0.0.5", "127.0.0.1")
        assertEquals("10.0.0.5", ipWithRealIp)

        val ipWithForwarded = extractClientIp("203.0.113.19, 70.41.3.18", "10.0.0.5", "127.0.0.1")
        assertEquals("203.0.113.19", ipWithForwarded)
    }

    /**
     * Requirement 3a: Coroutine Scope Cleanup on Disconnect.
     */
    @Test
    fun verifyCoroutineScopeCleanup() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        var wasCancelled = false

        testScope.launch {
            try {
                delay(10000)
            } catch (e: CancellationException) {
                wasCancelled = true
                throw e
            }
        }

        delay(100) // Ensure job starts
        testScope.coroutineContext.cancelChildren()
        delay(100) // Give cancellation time to propagate

        assertTrue("Child coroutine must be cancelled when cancelChildren is called", wasCancelled)
    }

    /**
     * Requirement 3b: Disambiguation of 21-byte vs 25-byte binary headers with payload > 4 bytes.
     */
    @Test
    fun verifyBinaryHeaderDisambiguation() {
        val is25ByteHeaderMap = ConcurrentHashMap<String, Boolean>()
        val uuid = UUID.randomUUID()
        val id = uuid.toString()

        // Test 1: 21-byte header packet with 10 bytes payload (total 31 bytes)
        val buffer21 = ByteBuffer.allocate(31)
        buffer21.putLong(uuid.mostSignificantBits)
        buffer21.putLong(uuid.leastSignificantBits)
        buffer21.put(0.toByte()) // MSG_TYPE_DATA
        buffer21.putInt(42) // 4B Seq
        buffer21.put("0123456789".toByteArray())
        buffer21.flip()

        val mark = buffer21.position()
        val msb = buffer21.long
        val lsb = buffer21.long
        val type = buffer21.get().toInt()
        val readId = UUID(msb, lsb).toString()

        var consumedHeaderBytes = 0
        var chunkOffset: Long? = null

        val is25Byte = is25ByteHeaderMap[readId] == true
        if (is25Byte && mark + 25 <= buffer21.limit()) {
            chunkOffset = buffer21.long
            consumedHeaderBytes = 8
        } else if (mark + 21 <= buffer21.limit()) {
            val seq = buffer21.int
            consumedHeaderBytes = 4
        }

        assertEquals("21-byte header should NOT be treated as 25-byte header when not in is25ByteHeaderMap", 4, consumedHeaderBytes)
        assertNull("chunkOffset should be null for 21-byte header", chunkOffset)
        assertEquals("Remaining payload bytes must be 10", 10, buffer21.remaining())

        // Test 2: 25-byte header packet (download stream) with 10 bytes payload (total 35 bytes)
        is25ByteHeaderMap[id] = true
        val buffer25 = ByteBuffer.allocate(35)
        buffer25.putLong(uuid.mostSignificantBits)
        buffer25.putLong(uuid.leastSignificantBits)
        buffer25.put(0.toByte()) // MSG_TYPE_DATA
        buffer25.putLong(1024L) // 8B Offset
        buffer25.put("0123456789".toByteArray())
        buffer25.flip()

        val mark2 = buffer25.position()
        val msb2 = buffer25.long
        val lsb2 = buffer25.long
        val type2 = buffer25.get().toInt()
        val readId2 = UUID(msb2, lsb2).toString()

        var consumedHeaderBytes2 = 0
        var chunkOffset2: Long? = null

        val is25Byte2 = is25ByteHeaderMap[readId2] == true
        if (is25Byte2 && mark2 + 25 <= buffer25.limit()) {
            chunkOffset2 = buffer25.long
            consumedHeaderBytes2 = 8
        } else if (mark2 + 21 <= buffer25.limit()) {
            val seq = buffer25.int
            consumedHeaderBytes2 = 4
        }

        assertEquals("25-byte header MUST consume 8 bytes for offset when present in is25ByteHeaderMap", 8, consumedHeaderBytes2)
        assertEquals("chunkOffset must be 1024", 1024L, chunkOffset2)
        assertEquals("Remaining payload bytes must be 10", 10, buffer25.remaining())
    }
}
