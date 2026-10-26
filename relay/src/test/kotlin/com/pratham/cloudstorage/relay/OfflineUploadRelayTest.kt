package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import io.ktor.websocket.*
import io.ktor.utils.io.writeFully
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlin.test.*

class OfflineUploadRelayTest {
    @Test fun `ambiguous offline context and node selectors are rejected before relay flattening`() = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity(); val ws = createClient { install(WebSockets) }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}"); agent.authenticate(identity)
        var forwarded = 0
        coroutineScope {
            val worker = launch {
                for (frame in agent.incoming) if (frame is Frame.Text) {
                    val envelope = JsonParser.parseString(frame.readText()).asJsonObject
                    if (envelope["type"].asString == "request") {
                        forwarded++
                        agent.send(Frame.Text(Gson().toJson(mapOf("type" to "response", "requestId" to envelope["requestId"].asString, "status" to 200, "bodyBase64" to "e30="))))
                    }
                }
            }
            try {
                for (header in listOf("X-Storage-Context", "X-Offline-Fingerprint", "Authorization", "X-Session-Token", "X-Node-Id")) {
                    val response = client.get("/api/offline/context") {
                        header("X-Node-Id", identity.nodeId)
                        if (header != "X-Node-Id") header(header, "first")
                        header(header, "second")
                    }
                    assertEquals(HttpStatusCode.BadRequest, response.status, header)
                    assertEquals(HttpStatusCode.BadRequest, client.get("/api/offline/context") {
                        if (header != "X-Node-Id") header("X-Node-Id", identity.nodeId)
                        header(header, "first,second")
                    }.status, "Coalesced $header")
                }
                assertEquals(HttpStatusCode.BadRequest, client.get("/api/offline/context?nodeId=${"B".repeat(64)}") { header("X-Node-Id", identity.nodeId) }.status)
                assertEquals(HttpStatusCode.BadRequest, client.get("/api/offline/context?nodeId=${identity.nodeId}&nodeId=${identity.nodeId}").status)
                for (method in listOf(HttpMethod.Post, HttpMethod.Put, HttpMethod.Delete)) {
                    assertEquals(HttpStatusCode.BadRequest, client.request("/api/offline/actions/ambiguous${if (method == HttpMethod.Put) "/file" else ""}") {
                        this.method = method
                        header("X-Node-Id", identity.nodeId)
                        header("X-Storage-Context", "first,second")
                    }.status, method.value)
                }
                assertEquals(0, forwarded)
                // Single query selectors and matching header/query selectors retain normal forwarding.
                assertEquals(HttpStatusCode.OK, client.get("/api/offline/context?nodeId=${identity.nodeId}").status)
                assertEquals(HttpStatusCode.OK, client.get("/api/offline/context?nodeId=${identity.nodeId.lowercase()}") {
                    header("X-Node-Id", identity.nodeId)
                    header("Authorization", "Bearer synthetic-session")
                }.status)
                assertEquals(2, forwarded)
            } finally { worker.cancelAndJoin(); agent.close(); ws.close() }
        }
    }
    @Test fun `unknown length offline body is bounded by actual bytes and aborts agent staging`() = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity(); val ws = createClient { install(WebSockets) }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}"); agent.authenticate(identity)
        coroutineScope {
            val aborted = CompletableDeferred<Long>()
            val worker = launch {
                var bytes = 0L
                for (frame in agent.incoming) when (frame) {
                    is Frame.Binary -> bytes += frame.data.size - 21
                    is Frame.Text -> when (JsonParser.parseString(frame.readText()).asJsonObject["type"].asString) {
                        "stream-request-abort" -> aborted.complete(bytes)
                        "stream-request-end" -> error("Oversize input must never finalize agent staging")
                    }
                    else -> Unit
                }
            }
            try {
                val result = client.put("/api/offline/actions/unknown-length/file") {
                    header("X-Node-Id", identity.nodeId)
                    setBody(object : io.ktor.http.content.OutgoingContent.WriteChannelContent() {
                        override val contentType = ContentType.Application.OctetStream
                        override suspend fun writeTo(channel: io.ktor.utils.io.ByteWriteChannel) {
                            val bytes = ByteArray(64 * 1024)
                            repeat(401) { channel.writeFully(bytes, 0, bytes.size) }
                        }
                    })
                }
                assertEquals(HttpStatusCode.PayloadTooLarge, result.status)
                assertTrue(withTimeout(10000) { aborted.await() } <= 25L * 1024 * 1024)
            } finally { worker.cancelAndJoin(); agent.close(); ws.close() }
        }
    }
    @Test fun `oversized offline body is rejected before buffering on the Android agent`() = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity(); val ws = createClient { install(WebSockets) }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}"); agent.authenticate(identity)
        var starts = 0
        coroutineScope {
            val worker = launch {
                var id = ""
                for (frame in agent.incoming) if (frame is Frame.Text) {
                    val envelope = JsonParser.parseString(frame.readText()).asJsonObject
                    when (envelope["type"].asString) {
                        "stream-request-start" -> { starts++; id = envelope["requestId"].asString }
                        "stream-request-end" -> agent.send(Frame.Text(Gson().toJson(mapOf("type" to "response", "requestId" to id, "status" to 200, "bodyBase64" to "e30="))))
                    }
                }
            }
            try {
                val result = client.put("/api/offline/actions/oversize/file") {
                    header("X-Node-Id", identity.nodeId); contentType(ContentType.Application.OctetStream); setBody(ByteArray(25 * 1024 * 1024 + 1))
                }
                assertEquals(HttpStatusCode.PayloadTooLarge, result.status)
                assertEquals(0, starts)
            } finally { worker.cancelAndJoin(); agent.close(); ws.close() }
        }
    }
    @Test fun `offline binary upload preserves bytes selectors and authority below Android frame limit`() = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity()
        val ws = createClient { install(WebSockets) { maxFrameSize = 8 * 1024 * 1024L } }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        val bytes = ByteArray(7 * 1024 * 1024 + 17) { (it % 251).toByte() }
        val expected = MessageDigest.getInstance("SHA-256").digest(bytes)
        coroutineScope {
            val response = async { client.put("/api/offline/actions/offline_f0/file?path=Common%2FUnicode%20%C3%BC.txt&size=${bytes.size}&sha256=synthetic") {
                header("X-Node-Id", identity.nodeId); header("Authorization", "Bearer synthetic-session")
                header("X-Storage-Context", "original-root"); header("X-Offline-Fingerprint", "1".repeat(64))
                contentType(ContentType.Application.OctetStream); setBody(bytes)
            } }
            try {
                val start = withTimeout(10000) { agent.incoming.receive() } as Frame.Text
                val envelope = JsonParser.parseString(start.readText()).asJsonObject
                assertEquals("stream-request-start", envelope["type"].asString)
                assertEquals("PUT", envelope["method"].asString)
                assertEquals("/api/offline/actions/offline_f0/file", envelope["path"].asString)
                assertTrue(envelope["query"].asString.contains("path=Common"))
                val headers = envelope["headers"].asJsonObject.entrySet().associate { it.key.lowercase() to it.value.asString }
                assertEquals("original-root", headers["x-storage-context"])
                assertEquals("Bearer synthetic-session", headers["authorization"])
                assertEquals("1".repeat(64), headers["x-offline-fingerprint"])
                val id = UUID.fromString(envelope["requestId"].asString)
                val digest = MessageDigest.getInstance("SHA-256"); var count = 0; var sequence = 0
                while (true) {
                    when (val frame = withTimeout(10000) { agent.incoming.receive() }) {
                        is Frame.Binary -> {
                            assertTrue(frame.data.size <= 64 * 1024 + 21)
                            val buffer = ByteBuffer.wrap(frame.data)
                            assertEquals(id, UUID(buffer.long, buffer.long)); assertEquals(0, buffer.get().toInt()); assertEquals(sequence++, buffer.int)
                            digest.update(frame.data, 21, frame.data.size - 21); count += frame.data.size - 21
                        }
                        is Frame.Text -> { assertEquals("stream-request-end", JsonParser.parseString(frame.readText()).asJsonObject["type"].asString); break }
                        else -> error("Unexpected frame")
                    }
                }
                assertEquals(bytes.size, count); assertContentEquals(expected, digest.digest())
                agent.send(Frame.Text(Gson().toJson(mapOf("type" to "response", "requestId" to id.toString(), "status" to 200,
                    "headers" to mapOf("Content-Type" to "application/json"), "bodyBase64" to Base64.getEncoder().encodeToString("{}".toByteArray())))))
                assertEquals(HttpStatusCode.OK, withTimeout(10000) { response.await() }.status)
            } finally { response.cancelAndJoin(); agent.close(); ws.close() }
        }
    }

    @Test fun `versioned upload chunks stream instead of hitting buffered request limit`() = testApplication {
        application { relayModule() }
        val identity = newTestAgentIdentity()
        val ws = createClient { install(WebSockets) { maxFrameSize = 8 * 1024 * 1024L } }
        val agent = ws.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        val bytes = ByteArray(5 * 1024 * 1024 + 17) { (it % 251).toByte() }
        coroutineScope {
            val response = async {
                client.put("/api/uploads/v1/${"a".repeat(64)}/chunk?chunkIndex=0") {
                    header("X-Node-Id", identity.nodeId)
                    header("Authorization", "Bearer synthetic-session")
                    contentType(ContentType.Application.OctetStream)
                    setBody(bytes)
                }
            }
            try {
                val start = withTimeout(10_000) { agent.incoming.receive() } as Frame.Text
                val envelope = JsonParser.parseString(start.readText()).asJsonObject
                assertEquals("stream-request-start", envelope["type"].asString)
                assertEquals("PUT", envelope["method"].asString)
                assertEquals("/api/uploads/v1/${"a".repeat(64)}/chunk", envelope["path"].asString)
                val id = UUID.fromString(envelope["requestId"].asString)
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0
                var sequence = 0
                while (true) {
                    when (val frame = withTimeout(10_000) { agent.incoming.receive() }) {
                        is Frame.Binary -> {
                            assertTrue(frame.data.size <= 64 * 1024 + 21)
                            val buffer = ByteBuffer.wrap(frame.data)
                            assertEquals(id, UUID(buffer.long, buffer.long))
                            assertEquals(0, buffer.get().toInt())
                            assertEquals(sequence++, buffer.int)
                            digest.update(frame.data, 21, frame.data.size - 21)
                            count += frame.data.size - 21
                        }
                        is Frame.Text -> {
                            assertEquals("stream-request-end", JsonParser.parseString(frame.readText()).asJsonObject["type"].asString)
                            break
                        }
                        else -> error("Unexpected frame")
                    }
                }
                assertEquals(bytes.size, count)
                assertContentEquals(MessageDigest.getInstance("SHA-256").digest(bytes), digest.digest())
                agent.send(Frame.Text(Gson().toJson(mapOf(
                    "type" to "response", "requestId" to id.toString(), "status" to 200,
                    "headers" to mapOf("Content-Type" to "application/json"),
                    "bodyBase64" to Base64.getEncoder().encodeToString("{}".toByteArray())
                ))))
                assertEquals(HttpStatusCode.OK, withTimeout(10_000) { response.await() }.status)
            } finally {
                response.cancelAndJoin()
                agent.close()
                ws.close()
            }
        }
    }
}
