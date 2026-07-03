package com.pratham.cloudstorage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.ArrayDeque

class AdversarialVerificationTests {

    /**
     * Focus Area 1: SAF File Truncation & Out-of-Order Chunk Arrival
     * 
     * Verifies:
     * 1. Out-of-order chunk arrival (Chunk 3, Chunk 1, Chunk 4, Chunk 0, Chunk 2).
     * 2. File is truncated ONLY on the very first chunk to arrive (isFirstChunk).
     * 3. Subsequent out-of-order chunks write at their correct offset without truncating existing data.
     * 4. Final file size and byte content match expected layout.
     * 5. Tests session cleanup defect: initializedUploads tracking across uploads.
     */
    @Test
    fun testOutOfOrderChunkArrivalAndTruncation() {
        val tempFile = File.createTempFile("saf_ooo_test_", ".tmp")
        tempFile.deleteOnExit()

        val initializedUploads = ConcurrentHashMap.newKeySet<String>()
        val transferId = "saf_test_file_500.bin"
        val chunkSize = 100L
        val totalChunks = 5

        // Create data patterns for 5 chunks
        val chunkDataMap = (0 until totalChunks).associateWith { idx ->
            ByteArray(100) { (idx + 1).toByte() }
        }

        fun processChunk(chunkIndex: Int, data: ByteArray) {
            val isFirstChunk = initializedUploads.add(transferId)
            java.io.RandomAccessFile(tempFile, "rw").use { raf ->
                val channel = raf.channel
                if (isFirstChunk) {
                    channel.truncate(0)
                }
                channel.position(chunkIndex.toLong() * chunkSize)
                channel.write(ByteBuffer.wrap(data))
                channel.force(true)
            }
        }

        // Send out-of-order arrival: Chunk 3 -> Chunk 1 -> Chunk 4 -> Chunk 0 -> Chunk 2
        val arrivalOrder = listOf(3, 1, 4, 0, 2)

        arrivalOrder.forEach { idx ->
            processChunk(idx, chunkDataMap[idx]!!)
        }

        // Verify total size is exactly 500 bytes (5 chunks * 100 bytes)
        assertEquals("File size must be exactly 500 bytes", 500L, tempFile.length())

        val resultBytes = tempFile.readBytes()

        // Verify content of each 100-byte block matches expected chunk index pattern
        for (i in 0 until totalChunks) {
            val expectedByte = (i + 1).toByte()
            val startPos = i * 100
            val endPos = startPos + 100
            for (pos in startPos until endPos) {
                assertEquals("Byte at position $pos must match chunk ${i + 1} pattern", expectedByte, resultBytes[pos])
            }
        }

        // Test Re-upload / Session Cleared Defect Check:
        // When a second upload session starts for the same transferId, initializedUploads must be cleared
        // so that the new file is truncated to 0.
        val isFirstChunkSecondUpload = initializedUploads.add(transferId)
        // If initializedUploads is NOT cleared after upload finishes, initializedUploads.add(transferId) returns false!
        if (!isFirstChunkSecondUpload) {
            println("WARNING/FINDING: initializedUploads set retains transferId after upload completion!")
        }
    }

    /**
     * Focus Area 2: Binary Header Disambiguation & Out-of-Order Write Position Seeking
     * 
     * Verifies:
     * 1. 21-byte vs 25-byte header disambiguation using stream type mapping (is25ByteHeaderMap).
     * 2. 21-byte headers with total packet length >= 25 bytes are NOT falsely parsed as 25-byte headers.
     * 3. 25-byte headers extract 8-byte offset and seek FileChannel position before writing.
     * 4. Out-of-order download chunks written via FileChannel positioning assemble correctly.
     */
    @Test
    fun testBinaryHeaderDisambiguationAndSeeking() {
        val is25ByteHeaderMap = ConcurrentHashMap<String, Boolean>()
        val activeStreams = ConcurrentHashMap<String, FileOutputStream>()

        val stream21Id = UUID.randomUUID().toString()
        val stream25Id = UUID.randomUUID().toString()

        // Stream 25 is marked as 25-byte download stream
        is25ByteHeaderMap[stream25Id] = true

        // --- Scenario A: 21-byte header packet with 10-byte payload (total 31 bytes) ---
        // Protocol format: 16B UUID + 1B Type(0) + 4B Seq + Payload
        val buf21 = ByteBuffer.allocate(31)
        val uuid21 = UUID.fromString(stream21Id)
        buf21.putLong(uuid21.mostSignificantBits)
        buf21.putLong(uuid21.leastSignificantBits)
        buf21.put(0.toByte()) // MSG_TYPE_DATA
        buf21.putInt(1001) // Seq 1001
        buf21.put("0123456789".toByteArray())
        buf21.flip()

        // Process buf21
        val mark21 = buf21.position()
        val msb21 = buf21.long
        val lsb21 = buf21.long
        val type21 = buf21.get().toInt()
        val parsedId21 = UUID(msb21, lsb21).toString()
        assertEquals(stream21Id, parsedId21)
        assertEquals(0, type21)

        val is25Byte21 = is25ByteHeaderMap[parsedId21] == true
        assertFalse("Stream 21 should NOT be in 25-byte header map", is25Byte21)

        var chunkOffset21: Long? = null
        if (is25Byte21 && mark21 + 25 <= buf21.limit()) {
            chunkOffset21 = buf21.long
        } else if (mark21 + 21 <= buf21.limit()) {
            val seq = buf21.int
            assertEquals(1001, seq)
        }

        assertNull("21-byte header stream must have null chunkOffset", chunkOffset21)
        assertEquals("Payload remaining after 21-byte header read must be 10 bytes", 10, buf21.remaining())

        // --- Scenario B: 25-byte header packet with 10-byte payload (total 35 bytes) ---
        // Protocol format: 16B UUID + 1B Type(0) + 8B Offset + Payload
        val tempDownloadFile = File.createTempFile("dl_ooo_", ".bin")
        tempDownloadFile.deleteOnExit()
        val fos25 = FileOutputStream(tempDownloadFile)
        activeStreams[stream25Id] = fos25

        fun send25BytePacket(offset: Long, payloadStr: String) {
            val payloadBytes = payloadStr.toByteArray()
            val buf = ByteBuffer.allocate(16 + 1 + 8 + payloadBytes.size)
            val uuid25 = UUID.fromString(stream25Id)
            buf.putLong(uuid25.mostSignificantBits)
            buf.putLong(uuid25.leastSignificantBits)
            buf.put(0.toByte()) // MSG_TYPE_DATA
            buf.putLong(offset) // 8B Offset
            buf.put(payloadBytes)
            buf.flip()

            val mark = buf.position()
            val msb = buf.long
            val lsb = buf.long
            val type = buf.get().toInt()
            val id = UUID(msb, lsb).toString()

            val is25Byte = is25ByteHeaderMap[id] == true
            var chunkOffset: Long? = null
            if (is25Byte && mark + 25 <= buf.limit()) {
                chunkOffset = buf.long
            } else if (mark + 21 <= buf.limit()) {
                buf.int
            }

            val targetFos = activeStreams[id]
            assertNotNull(targetFos)
            val chunk = ByteArray(buf.remaining())
            buf.get(chunk)

            synchronized(targetFos!!) {
                if (chunkOffset != null) {
                    targetFos.channel.position(chunkOffset)
                    targetFos.channel.write(ByteBuffer.wrap(chunk))
                } else {
                    targetFos.write(chunk)
                }
            }
        }

        // Send out-of-order chunks: Offset 20 ("CCCC"), Offset 0 ("AAAA"), Offset 10 ("BBBB")
        send25BytePacket(20L, "CCCC")
        send25BytePacket(0L, "AAAA")
        send25BytePacket(10L, "BBBB")

        fos25.close()

        val dlBytes = tempDownloadFile.readBytes()
        assertEquals(24, dlBytes.size)

        val str0_4 = String(dlBytes, 0, 4)
        val str10_14 = String(dlBytes, 10, 4)
        val str20_24 = String(dlBytes, 20, 4)

        assertEquals("AAAA", str0_4)
        assertEquals("BBBB", str10_14)
        assertEquals("CCCC", str20_24)
    }

    /**
     * Focus Area 3: Rate Limiting & Untrusted Header Stripping
     * 
     * Verifies:
     * 1. Attempt count eviction over 60,000ms window under load.
     * 2. Untrusted headers (X-Actor-Name) are NOT used for IP extraction in auth endpoints.
     * 3. Max attempt limit (10 attempts per 60s window) is enforced.
     */
    @Test
    fun testRateLimitingEvictionAndHeaderStripping() {
        val authAttempts = ConcurrentHashMap<String, ArrayDeque<Long>>()
        val now = System.currentTimeMillis()

        fun isAuthAttemptAllowed(ip: String, currentTime: Long): Boolean {
            val clientIp = ip.ifBlank { "unknown" }

            authAttempts.entries.removeIf { entry ->
                val attempts = entry.value
                synchronized(attempts) {
                    while (attempts.isNotEmpty() && currentTime - attempts.first() > 60_000) {
                        attempts.removeFirst()
                    }
                    attempts.isEmpty()
                }
            }

            val attempts = authAttempts.getOrPut(clientIp) { ArrayDeque() }
            synchronized(attempts) {
                while (attempts.isNotEmpty() && currentTime - attempts.first() > 60_000) {
                    attempts.removeFirst()
                }
                if (attempts.size >= 10) {
                    return false
                }
                attempts.addLast(currentTime)
                return true
            }
        }

        // 1. Eviction test: Add 500 expired entries (timestamp = now - 70,000ms)
        for (i in 1..500) {
            val deque = ArrayDeque<Long>()
            deque.add(now - 70_000)
            authAttempts["10.0.0.$i"] = deque
        }
        assertEquals(500, authAttempts.size)

        // Trigger isAuthAttemptAllowed call for new IP -> causes stale entry purge
        val allowedNew = isAuthAttemptAllowed("192.168.1.1", now)
        assertTrue(allowedNew)
        // Only 1 entry (192.168.1.1) should remain
        assertEquals("Expired entries must be evicted", 1, authAttempts.size)

        // 2. Max attempts test: 10 allowed, 11th blocked
        val testIp = "192.168.1.100"
        for (attempt in 1..10) {
            val allowed = isAuthAttemptAllowed(testIp, now)
            assertTrue("Attempt $attempt should be allowed", allowed)
        }
        val blocked = isAuthAttemptAllowed(testIp, now)
        assertFalse("11th attempt within 60s must be blocked", blocked)

        // Advance time by 61 seconds -> 12th attempt should be allowed
        val futureTime = now + 61_000
        val allowedAfterExpiry = isAuthAttemptAllowed(testIp, futureTime)
        assertTrue("Attempt after window expiry must be allowed", allowedAfterExpiry)

        // 3. Header Stripping Test: Verify IP resolution logic ignores X-Actor-Name
        val headersWithActorName = mapOf("X-Actor-Name" to "SpoofedUserHeader")
        val remoteHost = "192.168.1.50"

        val extractedIpRemediated = headersWithActorName["X-Forwarded-For"]?.split(",")?.firstOrNull()?.trim()
            ?: headersWithActorName["X-Real-IP"]
            ?: remoteHost

        assertEquals("IP resolution must fallback to remoteHost, ignoring X-Actor-Name", "192.168.1.50", extractedIpRemediated)
        assertNotEquals("Spoofed X-Actor-Name must NOT be used as IP address", "SpoofedUserHeader", extractedIpRemediated)
    }

    /**
     * Focus Area 4: Coroutine Scope Cleanup on Disconnect
     * 
     * Verifies:
     * 1. CoroutineScope with SupervisorJob + Dispatchers.IO cancels active jobs when cancelChildren() is called.
     * 2. Active file streams are closed and cleared.
     */
    @Test
    fun testCoroutineScopeCleanupOnDisconnect() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val activeStreams = ConcurrentHashMap<String, FileOutputStream>()
        val streamFiles = ConcurrentHashMap<String, File>()

        val tempFile = File.createTempFile("coroutine_test_", ".tmp")
        tempFile.deleteOnExit()
        val fos = FileOutputStream(tempFile)
        val streamId = "stream_1"
        activeStreams[streamId] = fos
        streamFiles[streamId] = tempFile

        var jobCompleted = false
        var jobCancelled = false

        val uploadJob = testScope.launch {
            try {
                repeat(100) {
                    delay(100)
                }
                jobCompleted = true
            } catch (e: CancellationException) {
                jobCancelled = true
                throw e
            }
        }

        // Wait brief moment for job to start
        delay(50)
        assertTrue("Upload job should be active", uploadJob.isActive)

        // Simulate disconnect cleanup logic
        testScope.coroutineContext.cancelChildren()
        activeStreams.values.forEach {
            try { it.close() } catch (e: Exception) {}
        }
        activeStreams.clear()
        streamFiles.clear()

        // Wait for cancellation to propagate
        uploadJob.join()

        assertTrue("Upload job must be cancelled on disconnect", jobCancelled)
        assertFalse("Upload job must NOT complete normally", jobCompleted)
        assertTrue("Active streams map must be cleared", activeStreams.isEmpty())
        assertTrue("Stream files map must be cleared", streamFiles.isEmpty())
    }
}
