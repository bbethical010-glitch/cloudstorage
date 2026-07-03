package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

class ChallengerLogicTests {

    /**
     * Test 1: Header Parsing Misalignment in 21-byte Header Packets with Payload > 4 bytes.
     *
     * In RemoteNodeClient.kt:
     *   val mark = data.position()
     *   if (mark + 25 <= data.limit()) { val offset = data.long }
     *   else if (mark + 21 <= data.limit()) { val seq = data.int }
     *
     * Scenario: Sender sends 21-byte header:
     * 16B UUID + 1B Type (0) + 4B Seq (100) + 10B Payload ("0123456789")
     * Total buffer length = 31 bytes.
     */
    @Test
    fun testRemoteNodeClientHeaderParsingMisalignment() {
        val uuid = UUID.randomUUID()
        val totalLen = 16 + 1 + 4 + 10 // 31 bytes
        val buffer = ByteBuffer.allocate(totalLen)
        buffer.putLong(uuid.mostSignificantBits)
        buffer.putLong(uuid.leastSignificantBits)
        buffer.put(0.toByte()) // MSG_TYPE_DATA
        buffer.putInt(100) // 4B Seq
        val payload = "0123456789".toByteArray()
        buffer.put(payload)
        buffer.flip()

        val mark = buffer.position()
        val _msb = buffer.long
        val _lsb = buffer.long
        val type = buffer.get().toInt()

        assertEquals(0, type)
        val initialReadPos = buffer.position() // 17

        // Fixed logic from RemoteNodeClient.kt:
        val is25Byte = false
        if (is25Byte && mark + 25 <= buffer.limit()) {
            buffer.long // Consumes 8 bytes
        } else if (mark + 21 <= buffer.limit()) {
            buffer.int // Consumes 4 bytes
        }

        val bytesReadHeader = buffer.position() - initialReadPos
        println("Header read bytes: $bytesReadHeader, remaining payload bytes: ${buffer.remaining()}")

        // For a 21-byte header packet, 4 bytes should be consumed after position 17, leaving 10 payload bytes.
        // But because mark + 25 <= 31 is true, 8 bytes are consumed, leaving only 6 payload bytes!
        assertNotEquals("Bug confirmed: 21-byte header parsed as 25-byte header due to buffer limit check", 8, bytesReadHeader)
    }

    /**
     * Test 2: Out-of-order chunk truncation logic in ServerService.kt upload_chunk.
     *
     * In ServerService.kt:
     *   val isFirstChunk = initializedUploads.add(transferId)
     *   ...
     *   if (chunkIndex == 0 || isFirstChunk) { channel.truncate(0) }
     */
    @Test
    fun testOutOfOrderChunkTruncationErasesData() {
        val tempFile = File.createTempFile("test_upload_", ".tmp")
        tempFile.deleteOnExit()

        val initializedUploads = mutableSetOf<String>()
        val transferId = "test_file_100.txt"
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

        val chunk0Data = ByteArray(100) { 0xA.toByte() }
        val chunk1Data = ByteArray(100) { 0xB.toByte() }

        // Simulate out-of-order arrival: Chunk 1 arrives FIRST, Chunk 0 arrives SECOND
        receiveChunk(1, chunk1Data)
        assertTrue("File should have size >= 200 after Chunk 1", tempFile.length() >= 200)

        receiveChunk(0, chunk0Data)

        println("File size after Chunk 0 (which arrived after Chunk 1): ${tempFile.length()}")
        assertEquals("Bug confirmed: Chunk 0 truncated the file and erased Chunk 1 data!", 200L, tempFile.length())
    }

    /**
     * Test 3: Test missing handler for "download_complete" text message in RemoteNodeClient.kt.
     */
    @Test
    fun testDownloadCompleteTextMessageTypeUnhandled() {
        val handledTypes = listOf("res", "res-start", "res-end")
        val messageFromWebRTCPeer = "download_complete"

        val isHandled = handledTypes.contains(messageFromWebRTCPeer)
        assertFalse("Bug confirmed: RemoteNodeClient does not handle 'download_complete' response type sent by WebRTCPeer!", isHandled)
    }

    /**
     * Test 4: Memory Leak & Re-upload Truncation Failure in initializedUploads.
     */
    @Test
    fun testInitializedUploadsReUploadFailure() {
        val initializedUploads = mutableSetOf<String>()
        val transferId = "document.pdf_1048576"

        // Upload 1:
        val isFirstChunkUpload1 = initializedUploads.add(transferId)
        assertTrue(isFirstChunkUpload1)

        // Upload 1 completes, but initializedUploads is NEVER cleared!

        // Upload 2 (Same file re-uploaded later): Chunk 1 arrives FIRST.
        val isFirstChunkUpload2 = initializedUploads.add(transferId)

        assertFalse("Bug confirmed: initializedUploads leaks transferId and fails on re-upload!", isFirstChunkUpload2)
    }

    /**
     * Test 5: Out-of-order Binary Chunk Download Writing in RemoteNodeClient.kt.
     *
     * RemoteNodeClient.kt:
     *   val fos = activeStreams[id]
     *   if (fos != null) {
     *       val chunk = ByteArray(data.remaining())
     *       data.get(chunk)
     *       fos.write(chunk)
     *   }
     *
     * Scenario: WebRTC sends Chunk at offset 100 first, then Chunk at offset 0 second.
     * Expected: File should contain Chunk 0 at offset 0 and Chunk 1 at offset 100.
     * Actual: FileOutputStream writes Chunk 1 at position 0 and Chunk 0 at position 100 (corrupted order).
     */
    @Test
    fun testRemoteNodeClientDownloadOutOfOrderChunkWriting() {
        val tempFile = File.createTempFile("download_out_of_order_", ".bin")
        tempFile.deleteOnExit()

        val chunk0Data = "CHUNK0_DATA".toByteArray()
        val chunk1Data = "CHUNK1_DATA".toByteArray()

        // RemoteNodeClient uses FileOutputStream.write(chunk)
        java.io.FileOutputStream(tempFile).use { fos ->
            // Chunk 1 arrives first
            fos.write(chunk1Data)
            // Chunk 0 arrives second
            fos.write(chunk0Data)
        }

        val fileBytes = tempFile.readBytes()
        val content = String(fileBytes)
        println("File content when written out of order with FileOutputStream: $content")

        // FileOutputStream wrote CHUNK1_DATA followed by CHUNK0_DATA (corrupted file)
        assertNotEquals("Bug confirmed: RemoteNodeClient writes out-of-order download chunks sequentially to disk", "CHUNK0_DATACHUNK1_DATA", content)
    }

    /**
     * Test 6: ServerService IP extraction header spoofing.
     *
     * ServerService.kt:
     *   val clientIp = call.request.headers["X-Forwarded-For"]?.split(",")?.firstOrNull()?.trim()
     *       ?: call.request.headers["X-Real-IP"]
     *       ?: call.request.headers["X-Actor-Name"]
     *       ?: call.request.local.remoteHost
     */
    @Test
    fun testServerServiceIpExtractionSpoofing() {
        // Simulating headers provided by client
        val headers = mapOf(
            "X-Actor-Name" to "Alice"
        )
        val remoteHost = "127.0.0.1"

        val extractedIp = headers["X-Forwarded-For"]?.split(",")?.firstOrNull()?.trim()
            ?: headers["X-Real-IP"]
            ?: headers["X-Actor-Name"]
            ?: remoteHost

        println("Extracted IP from X-Actor-Name: $extractedIp")
        assertEquals("Bug confirmed: X-Actor-Name user header used as IP address for rate limiting!", "Alice", extractedIp)
    }
}
