package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

class RemoteRequestsTest {
    private fun json(text: String): JsonObject = JsonParser.parseString(text).asJsonObject
    private fun packet(id: String, offset: Long, bytes: ByteArray): ByteBuffer {
        val uuid = UUID.fromString(id)
        return ByteBuffer.allocate(25 + bytes.size).putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits)
            .put(0).putLong(offset).put(bytes).apply { flip() }
    }

    @Test fun `registers before synchronous response and retains denial status`() = runBlocking {
        lateinit var requests: RemoteRequests
        requests = RemoteRequests(send = { text ->
            val id = json(text)["id"].asString
            requests.text(json("""{"type":"res","id":"$id","status":403,"body":"ZGVuaWVk"}"""))
            true
        })
        val response = requests.request("/api/files", "GET", mapOf("Authorization" to "Bearer test"), null)
        assertEquals(403, response.status)
        assertEquals("denied", String(response.body))
    }

    @Test fun `streamed listing acknowledges bytes and verifies hash across channels`() = runBlocking {
        val sent = mutableListOf<JsonObject>()
        val requests = RemoteRequests(send = { sent += json(it); true })
        val result = async(start = CoroutineStart.UNDISPATCHED) { requests.request("/api/files", "GET", emptyMap(), null) }
        val id = sent.first()["id"].asString
        val bytes = ByteArray(256 * 1024) { (it % 127).toByte() }
        requests.binary(packet(id, 0, bytes)) // Arrival can race res-start on the other channel.
        requests.text(json("""{"type":"res-start","id":"$id","status":200,"size":${bytes.size}}"""))
        assertFalse(result.isCompleted)
        assertEquals(bytes.size, sent.last()["offset"].asInt)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        requests.text(json("""{"type":"download_complete","transferId":"$id","sha256":"$hash"}"""))
        assertArrayEquals(bytes, result.await().body)
    }

    @Test fun `malformed streams cannot complete successfully`() = runBlocking {
        for (fault in listOf("gap", "hash", "short", "size", "error")) {
            var id = ""
            val requests = RemoteRequests(send = { json(it)["id"]?.let { value -> id = value.asString }; true }, maxBytes = 16)
            val result = async(start = CoroutineStart.UNDISPATCHED) { runCatching { requests.request("/api/files", "GET", emptyMap(), null) } }
            requests.text(json("""{"type":"res-start","id":"$id","status":200,"size":${if (fault == "size") 100 else 4}}"""))
            if (fault == "gap") requests.binary(packet(id, 1, byteArrayOf(1)))
            else if (fault == "error") requests.text(json("""{"type":"download_error","transferId":"$id"}"""))
            else {
                if (fault == "hash") requests.binary(packet(id, 0, ByteArray(4)))
                requests.text(json("""{"type":"download_complete","transferId":"$id","sha256":"invalid"}"""))
            }
            assertTrue(fault, result.await().isFailure)
        }
    }

    @Test fun `rejected sends disconnect and timeout finish pending requests`() = runBlocking {
        val rejected = RemoteRequests(send = { false })
        assertTrue(runCatching { rejected.request("/api/files", "GET", emptyMap(), null) }.isFailure)
        val requests = RemoteRequests(send = { true })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { runCatching { requests.request("/api/files", "GET", emptyMap(), null) } }
        requests.close()
        assertTrue(pending.await().isFailure)
        assertTrue(runCatching { requests.request("/api/files", "GET", emptyMap(), null) }.isFailure)
        assertTrue(runCatching { RemoteRequests(send = { true }, timeoutMillis = 10).request("/api/files", "GET", emptyMap(), null) }.exceptionOrNull() is TimeoutCancellationException)
    }
}
