package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.writeFully
import io.ktor.websocket.*
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlinx.coroutines.*
import kotlin.test.*

/** A file added through a share link: streamed like the console's uploads, up to what the device allows for one file. */
class ShareUploadRelayTest {
    private val token = "S".repeat(43)

    /** A device that keeps what it is sent and says yes to every finished request. */
    private class Device(val nodeId: String) {
        val streamed = mutableListOf<JsonObject>()
        val inOnePiece = mutableListOf<JsonObject>()
        val bytes = ByteArrayOutputStream()
        val aborted = CompletableDeferred<Unit>()
        var finished = 0
    }

    private fun withDevice(block: suspend ApplicationTestBuilder.(Device) -> Unit) = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity()
        val ws = createClient { install(WebSockets) { maxFrameSize = 8 * 1024 * 1024L } }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        val device = Device(identity.nodeId)
        suspend fun yes(id: String) = agent.send(Frame.Text(Gson().toJson(mapOf("type" to "response", "requestId" to id, "status" to 200,
            "headers" to mapOf("Content-Type" to "application/json"),
            "bodyBase64" to Base64.getEncoder().encodeToString("""{"success":true}""".toByteArray())))))
        coroutineScope {
            val worker = launch {
                for (frame in agent.incoming) when (frame) {
                    is Frame.Binary -> device.bytes.write(frame.data, 21, frame.data.size - 21)
                    is Frame.Text -> {
                        val envelope = JsonParser.parseString(frame.readText()).asJsonObject
                        when (envelope["type"].asString) {
                            "stream-request-start" -> device.streamed += envelope
                            "stream-request-end" -> { device.finished++; yes(device.streamed.last()["requestId"].asString) }
                            "stream-request-abort" -> device.aborted.complete(Unit)
                            "request" -> { device.inOnePiece += envelope; yes(envelope["requestId"].asString) }
                        }
                    }
                    else -> Unit
                }
            }
            try { block(device) } finally { worker.cancelAndJoin(); agent.close(); ws.close() }
        }
    }

    @Test fun `a photo larger than one piece arrives whole with its grant`() = withDevice { device ->
        val photo = ByteArray(5 * 1024 * 1024 + 17) { (it % 251).toByte() }
        val answer = client.post("/api/share/$token/upload?nodeId=${device.nodeId}&filename=photo%20one.jpg&path=Shared%2Fdocs") {
            header("X-Node-Id", device.nodeId); header("X-Share-Access", "G".repeat(43))
            contentType(ContentType.Application.OctetStream); setBody(photo)
        }
        assertEquals(HttpStatusCode.OK, answer.status)
        assertEquals("""{"success":true}""", answer.bodyAsText())
        val start = device.streamed.single()
        assertEquals("POST", start["method"].asString)
        assertEquals("/api/share/$token/upload", start["path"].asString)
        val query = parseQueryString(start["query"].asString)
        assertEquals("photo one.jpg", query["filename"])
        assertEquals("Shared/docs", query["path"])
        val headers = start["headers"].asJsonObject.entrySet().associate { it.key.lowercase() to it.value.asString }
        assertEquals("G".repeat(43), headers["x-share-access"])
        assertContentEquals(photo, device.bytes.toByteArray())
    }

    @Test fun `a file over 25 MiB never reaches the device`() = withDevice { device ->
        val answer = client.post("/api/share/$token/upload?filename=big.bin") {
            header("X-Node-Id", device.nodeId); contentType(ContentType.Application.OctetStream); setBody(ByteArray(25 * 1024 * 1024 + 1))
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, answer.status)
        assertTrue("SHARE_BODY_TOO_LARGE" in answer.bodyAsText())
        assertTrue(device.streamed.isEmpty() && device.inOnePiece.isEmpty())
    }

    @Test fun `a file that hides its size is stopped at 25 MiB and never finished`() = withDevice { device ->
        val answer = client.post("/api/share/$token/upload?filename=big.bin") {
            header("X-Node-Id", device.nodeId)
            setBody(object : io.ktor.http.content.OutgoingContent.WriteChannelContent() {
                override val contentType = ContentType.Application.OctetStream
                override suspend fun writeTo(channel: io.ktor.utils.io.ByteWriteChannel) {
                    val piece = ByteArray(64 * 1024)
                    repeat(401) { channel.writeFully(piece, 0, piece.size) }
                }
            })
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, answer.status)
        assertTrue("SHARE_BODY_TOO_LARGE" in answer.bodyAsText())
        withTimeout(10_000) { device.aborted.await() }
        assertEquals(0, device.finished)
        assertTrue(device.bytes.size() <= 25 * 1024 * 1024)
    }

    @Test fun `only adding a file is streamed and everything else keeps the small limit`() = withDevice { device ->
        suspend fun post(path: String, size: Int) = client.post(path) {
            header("X-Node-Id", device.nodeId); contentType(ContentType.Application.OctetStream); setBody(ByteArray(size))
        }.status
        assertEquals(HttpStatusCode.OK, post("/api/share/$token/unlock", 10))
        for (path in listOf("/api/share/$token/unlock", "/api/share/short/upload", "/api/share/$token/upload/more", "/api/share/$token/uploads")) {
            assertEquals(HttpStatusCode.PayloadTooLarge, post(path, 20 * 1024 * 1024), path)
        }
        assertTrue(device.streamed.isEmpty())
        assertEquals(1, device.inOnePiece.size)
    }
}
