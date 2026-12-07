package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlin.test.*

/**
 * Day 1 reproduction for RELAY_TRANSPORT_RESET on 3 MiB and 7 MiB relay uploads
 * (device evidence: 1 MiB passed, 3/7 MiB failed with SocketException).
 *
 * These run the real relay module against a synthetic agent. If they pass, the relay's
 * framing, sizing and session handling are not the cause, and the reset comes from
 * something outside the JVM relay (app-side blocking, OkHttp timeouts, or the hosted proxy).
 */
class RelayUploadResetReproTest {
    private val mib = 1024 * 1024

    @Test fun `3 MiB single v1 chunk streams intact`() = testApplication {
        assertUploadsSurvive(this, sizes = listOf(3 * mib + 17), perFrameDelayMs = 0, stallAfterFrame = -1, stallMs = 0)
    }

    @Test fun `7 MiB single v1 chunk streams intact`() = testApplication {
        assertUploadsSurvive(this, sizes = listOf(7 * mib + 17), perFrameDelayMs = 0, stallAfterFrame = -1, stallMs = 0)
    }

    @Test fun `7 MiB as sequential 1 MiB chunks keeps agent session alive`() = testApplication {
        assertUploadsSurvive(this, sizes = List(7) { mib }, perFrameDelayMs = 0, stallAfterFrame = -1, stallMs = 0)
    }

    /** The console's 5 MiB chunk size (uploadContract.ts) across a 50 MiB file on one agent session. */
    @Test fun `50 MiB as sequential 5 MiB chunks streams intact`() = testApplication {
        assertUploadsSurvive(this, sizes = List(10) { 5 * mib }, perFrameDelayMs = 0, stallAfterFrame = -1, stallMs = 0)
    }

    /** Simulates inline SAF writes plus SHA-256 on the app's frame loop. */
    @Test fun `7 MiB with slow agent reader survives`() = testApplication {
        assertUploadsSurvive(this, sizes = listOf(7 * mib + 17), perFrameDelayMs = 20, stallAfterFrame = -1, stallMs = 0)
    }

    /** Agent stops reading mid-stream for longer than the relay's 20 s ping period. */
    @Test fun `3 MiB with agent stall past ping period survives`() = testApplication {
        assertUploadsSurvive(this, sizes = listOf(3 * mib + 17), perFrameDelayMs = 0, stallAfterFrame = 10, stallMs = 22_000)
    }

    private suspend fun assertUploadsSurvive(
        app: ApplicationTestBuilder,
        sizes: List<Int>,
        perFrameDelayMs: Long,
        stallAfterFrame: Int,
        stallMs: Long,
    ) = with(app) {
        application { relayModule() }
        val identity = newTestAgentIdentity()
        val ws = createClient { install(WebSockets) { maxFrameSize = 8L * mib } }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        val uploadId = "a".repeat(64)
        try {
            sizes.forEachIndexed { index, size ->
                val bytes = ByteArray(size) { ((it + index) % 251).toByte() }
                coroutineScope {
                    val response = async {
                        client.put("/api/uploads/v1/$uploadId/chunk?chunkIndex=$index") {
                            header("X-Node-Id", identity.nodeId)
                            header("Authorization", "Bearer synthetic-session")
                            contentType(ContentType.Application.OctetStream)
                            setBody(bytes)
                        }
                    }
                    try {
                        val id = receiveStreamedBody(agent, bytes, perFrameDelayMs, stallAfterFrame, stallMs)
                        agent.send(Frame.Text(Gson().toJson(mapOf(
                            "type" to "response", "requestId" to id.toString(), "status" to 200,
                            "headers" to mapOf("Content-Type" to "application/json"),
                            "bodyBase64" to Base64.getEncoder().encodeToString("{}".toByteArray()),
                        ))))
                        assertEquals(HttpStatusCode.OK, withTimeout(30_000) { response.await() }.status, "chunk $index ($size bytes)")
                    } finally {
                        response.cancel()
                    }
                }
            }
            // The agent socket must still be usable after the uploads: a heartbeat must not throw.
            agent.send(Frame.Text(Gson().toJson(mapOf("type" to "heartbeat"))))
            assertTrue(agent.isActive, "agent session closed after uploads")
        } finally {
            agent.close(); ws.close()
        }
    }

    private suspend fun receiveStreamedBody(
        agent: DefaultWebSocketSession,
        expected: ByteArray,
        perFrameDelayMs: Long,
        stallAfterFrame: Int,
        stallMs: Long,
    ): UUID {
        var start: Frame.Text? = null
        while (start == null) {
            when (val frame = withTimeout(30_000) { agent.incoming.receive() }) {
                is Frame.Text -> {
                    val type = JsonParser.parseString(frame.readText()).asJsonObject["type"].asString
                    if (type == "stream-request-start") start = frame
                }
                else -> Unit // relay pings / unrelated frames
            }
        }
        val envelope = JsonParser.parseString(start.readText()).asJsonObject
        assertEquals("PUT", envelope["method"].asString)
        val id = UUID.fromString(envelope["requestId"].asString)
        val digest = MessageDigest.getInstance("SHA-256")
        var received = 0L
        var seq = 0
        while (true) {
            val frame = withTimeout(60_000) { agent.incoming.receive() }
            if (frame is Frame.Binary) {
                val data = frame.readBytes()
                assertTrue(data.size <= 64 * 1024 + 21, "packet too large: ${data.size}")
                val buffer = ByteBuffer.wrap(data)
                assertEquals(id, UUID(buffer.long, buffer.long))
                assertEquals(0, buffer.get().toInt())
                assertEquals(seq, buffer.int)
                digest.update(data, 21, data.size - 21)
                received += data.size - 21
                if (seq == stallAfterFrame) delay(stallMs)
                seq++
                if (perFrameDelayMs > 0) delay(perFrameDelayMs)
            } else if (frame is Frame.Text) {
                val type = JsonParser.parseString(frame.readText()).asJsonObject["type"].asString
                assertNotEquals("stream-request-abort", type, "relay aborted stream after $received bytes")
                if (type == "stream-request-end") break
            }
        }
        assertEquals(expected.size.toLong(), received)
        assertContentEquals(MessageDigest.getInstance("SHA-256").digest(expected), digest.digest())
        return id
    }
}
