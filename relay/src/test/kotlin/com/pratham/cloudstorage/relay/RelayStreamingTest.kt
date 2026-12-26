package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** Downloads that arrive. Those that fail need the real server: see [RelaySlowDownloadTest]. */
class RelayStreamingTest {
    @Test
    fun `download registers before request and preserves an immediate first frame`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        val body = "first frame wins".toByteArray()

        try {
            kotlinx.coroutines.coroutineScope {
                val response = async {
                    client.get("/api/file-content?path=Common%2Ffirst.txt") {
                        header("X-Node-Id", identity.nodeId)
                    }
                }
                val request = withTimeout(2_000) {
                    (agent.incoming.receive() as Frame.Text).readText()
                }.let { JsonParser.parseString(it).asJsonObject }
                val requestId = UUID.fromString(request["requestId"].asString)

                agent.send(Frame.Text(Gson().toJson(mapOf(
                    "type" to "stream-response-start",
                    "requestId" to requestId.toString(),
                    "status" to 200,
                    "headers" to mapOf("Content-Type" to "text/plain", "Content-Length" to body.size.toString())
                ))))
                agent.send(Frame.Binary(true, packet(requestId, 0, body)))
                agent.send(Frame.Text(Gson().toJson(mapOf(
                    "type" to "stream-response-end",
                    "requestId" to requestId.toString()
                ))))

                val result = withTimeout(2_000) { response.await() }
                assertEquals(HttpStatusCode.OK, result.status)
                assertContentEquals(body, result.bodyAsText().toByteArray())
            }
        } finally {
            agent.close()
            sockets.close()
        }
    }

    private fun packet(id: UUID, sequence: Int, payload: ByteArray): ByteArray {
        val packet = ByteBuffer.allocate(21 + payload.size)
            .putLong(id.mostSignificantBits)
            .putLong(id.leastSignificantBits)
            .put(0)
            .putInt(sequence)
            .put(payload)
        return packet.array()
    }
}
