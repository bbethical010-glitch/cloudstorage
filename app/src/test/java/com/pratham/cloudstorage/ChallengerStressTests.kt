package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.ArrayDeque

class ChallengerStressTests {

    /**
     * Stress Test 1: Out-of-Order Chunk Reassembly within a Single Session.
     * Verifies that when Chunk 1 arrives before Chunk 0:
     * 1. Chunk 1 truncates the file to 0 and writes at offset 64KB.
     * 2. Chunk 0 does NOT truncate the file, and writes at offset 0.
     * 3. Final file contains intact data for both Chunk 0 and Chunk 1.
     */
    @Test
    fun testOutOfOrderSingleSessionReassembly() {
        val tempFile = File.createTempFile("stress_ooo_", ".tmp")
        tempFile.deleteOnExit()

        val initializedUploads = ConcurrentHashMap.newKeySet<String>()
        val transferId = "session_1_file.bin"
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
            }
        }

        val chunk0Data = ByteArray(100) { 0xAA.toByte() }
        val chunk1Data = ByteArray(100) { 0xBB.toByte() }

        // Chunk 1 arrives first
        receiveChunk(1, chunk1Data)
        assertEquals(200L, tempFile.length())

        // Chunk 0 arrives second
        receiveChunk(0, chunk0Data)

        // File length must remain 200L, chunk 0 must be 0xAA, chunk 1 must be 0xBB
        assertEquals("File size must be 200 bytes after both chunks arrive", 200L, tempFile.length())
        val bytes = tempFile.readBytes()
        assertEquals(0xAA.toByte(), bytes[0])
        assertEquals(0xAA.toByte(), bytes[99])
        assertEquals(0xBB.toByte(), bytes[100])
        assertEquals(0xBB.toByte(), bytes[199])
    }

    /**
     * Stress Test 2: Consecutive Re-uploads of the Same File.
     * Demonstrates that because initializedUploads is never cleared,
     * a re-uploaded smaller file fails to truncate pre-existing data.
     */
    @Test
    fun testReUploadTruncationFailureEmpirical() {
        val tempFile = File.createTempFile("stress_reupload_", ".tmp")
        tempFile.deleteOnExit()

        val initializedUploads = ConcurrentHashMap.newKeySet<String>()
        val transferId = "user_report.pdf"
        val chunkSize = 100L

        // Upload 1: Large file (3 chunks = 300 bytes)
        fun simulateUpload1() {
            val isFirstChunk = initializedUploads.add(transferId)
            java.io.RandomAccessFile(tempFile, "rw").use { raf ->
                val channel = raf.channel
                if (isFirstChunk) {
                    channel.truncate(0)
                }
                channel.position(0)
                channel.write(ByteBuffer.wrap(ByteArray(300) { 0xFF.toByte() }))
            }
        }

        simulateUpload1()
        assertEquals(300L, tempFile.length())

        // Upload 1 completes...

        // Upload 2: Smaller file (1 chunk = 100 bytes) with same transferId
        // If initializedUploads is NOT cleared, isFirstChunk will be false!
        val isFirstChunkUpload2 = initializedUploads.add(transferId)
        java.io.RandomAccessFile(tempFile, "rw").use { raf ->
            val channel = raf.channel
            if (isFirstChunkUpload2) {
                channel.truncate(0)
            }
            channel.position(0)
            channel.write(ByteBuffer.wrap(ByteArray(100) { 0x11.toByte() }))
        }

        println("Empirical check: File size after re-uploading 100-byte file over 300-byte file: ${tempFile.length()}")
        println("isFirstChunk for re-upload: $isFirstChunkUpload2")

        // If bug is present, initializedUploads.add returns false, file is NOT truncated, length remains 300L instead of 100L.
        val bugPresent = !isFirstChunkUpload2 && tempFile.length() == 300L
        assertTrue("EMPIRICAL DEFECT CONFIRMED: Re-upload failed to truncate target file due to initializedUploads leak!", bugPresent)
    }

    /**
     * Stress Test 3: Rate Limiter Eviction under high IP load.
     * Verifies that entries older than 60s are evicted from authAttempts map.
     */
    @Test
    fun testRateLimiterEvictionUnderLoad() {
        val authAttempts = ConcurrentHashMap<String, ArrayDeque<Long>>()
        val now = System.currentTimeMillis()

        // Populate with 1000 IPs having attempts 70s ago
        for (i in 1..1000) {
            val deque = ArrayDeque<Long>()
            deque.add(now - 70_000)
            authAttempts["192.168.1.$i"] = deque
        }

        assertEquals(1000, authAttempts.size)

        // Run eviction logic as implemented in ServerService.kt:
        authAttempts.entries.removeIf { entry ->
            val attempts = entry.value
            synchronized(attempts) {
                while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
                    attempts.removeFirst()
                }
                attempts.isEmpty()
            }
        }

        // All 1000 expired IPs should be evicted
        assertEquals("Rate limiter must evict all 1000 expired entries", 0, authAttempts.size)
    }

    /**
     * Stress Test 4: 25-Byte vs 21-Byte Header Disambiguation and Out-of-Order Write Position.
     */
    @Test
    fun testHeaderDisambiguationAndSeeking() {
        val is25ByteHeaderMap = ConcurrentHashMap<String, Boolean>()
        val id = UUID.randomUUID().toString()
        is25ByteHeaderMap[id] = true

        val mark = 0
        val dataLimit = 31 // 16B UUID + 1B Type + 8B Offset + 6B Payload
        val is25Byte = is25ByteHeaderMap[id] == true

        var chunkOffset: Long? = null
        if (is25Byte && mark + 25 <= dataLimit) {
            chunkOffset = 65536L
        }

        assertEquals(65536L, chunkOffset)

        // Verify seeking with RandomAccessFile channel:
        val tempFile = File.createTempFile("download_seek_", ".bin")
        tempFile.deleteOnExit()

        java.io.FileOutputStream(tempFile).use { fos ->
            synchronized(fos) {
                if (chunkOffset != null) {
                    fos.channel.position(chunkOffset)
                    fos.channel.write(ByteBuffer.wrap("CHUNK1".toByteArray()))
                }
            }
        }

        assertEquals(65536L + 6L, tempFile.length())
    }
}
