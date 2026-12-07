package com.pratham.cloudstorage

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.time.Duration
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.server.websocket.WebSockets as ServerWebSockets

/**
 * Check 1 for the RELAY_TRANSPORT_RESET investigation (session 20261205_161848).
 *
 * A fake relay floods 64 KiB binary DATA packets, as RelayServer.forwardStreamingEnvelope does.
 * The client copies the app's relay HttpClient config (RelayTunnelClient: OkHttp, ping 15 s,
 * 45 s timeouts, 5 s text heartbeat) and its frame loop, calling the real
 * StreamingUploadProxySession.handlePacket inline. Slowness is injected through onProgress,
 * which runs inside handlePacket on the frame loop.
 *
 * If a slow frame loop drops the tunnel, that supports hypothesis (a): app work on the frame
 * loop backs up into OkHttp's reader thread, so pongs are not read. Only the baseline case
 * asserts; the slow cases are diagnostic and write their outcome to
 * app/build/flood-test-results.txt.
 */
class RelayTunnelFloodTest {
    private val packetBytes = 64 * 1024
    private val totalBytes = 7 * 1024 * 1024 + 17

    @Test fun `baseline 7 MiB flood with fast frame loop keeps tunnel alive`() = runBlocking {
        val result = runCase("baseline-5ms", perPacketMs = 5, stallAfterPacket = -1, stallMs = 0)
        assertNull("tunnel failed: ${result.error}", result.error)
        assertEquals(totalBytes.toLong(), result.bytesReceived)
        assertTrue("heartbeat gap ${result.maxHeartbeatGapMs} ms", result.maxHeartbeatGapMs < 15_000)
    }

    @Test fun `diagnostic 150 ms per packet`() = runBlocking {
        runCase("slow-150ms-per-packet", perPacketMs = 150, stallAfterPacket = -1, stallMs = 0); Unit
    }

    @Test fun `diagnostic 8 s stall mid stream`() = runBlocking {
        runCase("stall-8s", perPacketMs = 0, stallAfterPacket = 10, stallMs = 8_000); Unit
    }

    @Test fun `diagnostic 14 s stall mid stream`() = runBlocking {
        runCase("stall-14s", perPacketMs = 0, stallAfterPacket = 10, stallMs = 14_000); Unit
    }

    @Test fun `diagnostic 20 s stall mid stream`() = runBlocking {
        runCase("stall-20s", perPacketMs = 0, stallAfterPacket = 10, stallMs = 20_000); Unit
    }

    @Test fun `diagnostic 40 s stall mid stream`() = runBlocking {
        runCase("stall-40s", perPacketMs = 0, stallAfterPacket = 10, stallMs = 40_000); Unit
    }

    private data class CaseResult(
        val name: String,
        val bytesReceived: Long,
        val error: String?,
        val serverCloseReason: String?,
        val maxHeartbeatGapMs: Long,
        val elapsedMs: Long,
    )

    private suspend fun runCase(name: String, perPacketMs: Long, stallAfterPacket: Int, stallMs: Long): CaseResult {
        val heartbeats = Collections.synchronizedList(mutableListOf<Long>())
        val serverClose = CompletableDeferred<String?>()
        val port = java.net.ServerSocket(0).use { it.localPort }
        val server = embeddedServer(Netty, port = port, host = "127.0.0.1") {
            // Relay-side settings from RelayServer: ping 20 s, timeout 60 s, 8 MiB frames.
            install(ServerWebSockets) {
                pingPeriod = Duration.ofSeconds(20)
                timeout = Duration.ofSeconds(60)
                maxFrameSize = 8L * 1024 * 1024
            }
            routing {
                webSocket("/agent") {
                    val sender = launch { flood(this@webSocket) }
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text && frame.readText().contains("heartbeat")) heartbeats += System.currentTimeMillis()
                        }
                    } finally {
                        sender.cancel()
                        serverClose.complete(runCatching { closeReason.await()?.toString() }.getOrNull())
                    }
                }
            }
        }.start(wait = false)

        val directory = java.nio.file.Files.createTempDirectory("flood-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val localClient = HttpClient(OkHttp)
        // Same engine settings as RelayTunnelClient.relayClient.
        val client = HttpClient(OkHttp) {
            install(ClientWebSockets) { maxFrameSize = 8L * 1024 * 1024 }
            engine {
                config {
                    pingInterval(15, TimeUnit.SECONDS)
                    retryOnConnectionFailure(true)
                    connectTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    readTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    writeTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            }
            expectSuccess = false
        }

        var packets = 0
        var received = 0L
        val session = StreamingUploadProxySession(
            scope, localClient, "POST", "/api/mkdir", "", emptyMap(), totalBytes.toLong(),
            LocalForwardingPolicy.uploadFile(directory, UUID.randomUUID()),
            onProgress = { bytes ->
                received = bytes
                packets++
                if (perPacketMs > 0) Thread.sleep(perPacketMs)
                if (packets == stallAfterPacket) Thread.sleep(stallMs)
            },
            onResponse = { _, _, _ -> },
            onFailure = { },
            log = { _, _ -> },
        )

        val started = System.currentTimeMillis()
        var error: String? = null
        try {
            // The app's tunnel scope runs on Dispatchers.IO, so the heartbeat coroutine has its own thread.
            withTimeout(stallMs + 120_000) { withContext(Dispatchers.IO) {
                client.webSocket("ws://127.0.0.1:$port/agent") {
                    val heartbeat = launch {
                        while (isActive) {
                            delay(5_000)
                            outgoing.send(Frame.Text("""{"type":"heartbeat"}"""))
                        }
                    }
                    try {
                        for (frame in incoming) {
                            when (frame) {
                                is Frame.Binary -> {
                                    val payload = frame.data
                                    if (payload.size < 21) continue
                                    val bb = ByteBuffer.wrap(payload)
                                    UUID(bb.long, bb.long)
                                    val type = payload[16].toInt()
                                    val seq = bb.getInt(17).toLong() and 0xFFFFFFFFL
                                    session.handlePacket(type, seq, payload.copyOfRange(21, payload.size))
                                }
                                is Frame.Text -> if (frame.readText().contains("\"done\"")) {
                                    // Stay connected long enough for a few heartbeats after the flood.
                                    delay(6_000)
                                    close(CloseReason(CloseReason.Codes.NORMAL, "flood complete"))
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        heartbeat.cancel()
                    }
                }
            } }
        } catch (e: Throwable) {
            error = "${e::class.simpleName}: ${e.message}"
        }
        val elapsed = System.currentTimeMillis() - started
        val closeReason = withTimeoutOrNull(10_000) { serverClose.await() }
        val stamps = synchronized(heartbeats) { listOf(started) + heartbeats.toList() }
        val maxGap = stamps.zipWithNext { a, b -> b - a }.maxOrNull() ?: elapsed

        client.close(); localClient.close(); scope.cancel()
        server.stop(100, 1_000)
        directory.deleteRecursively()

        val result = CaseResult(name, received, error, closeReason, maxGap, elapsed)
        File("build").mkdirs()
        File("build/flood-test-results.txt").appendText(
            "${java.time.LocalDateTime.now()} $result\n"
        )
        println("FLOOD_RESULT $result")
        return result
    }

    /** Relay-style flood: START (seq 0), DATA 64 KiB packets (seq 1..N) with no flow control, then a done marker. */
    private suspend fun flood(ws: DefaultWebSocketSession) {
        val id = UUID.randomUUID()
        fun packet(type: Int, seq: Int, body: ByteArray): Frame.Binary {
            val buf = ByteBuffer.allocate(21 + body.size)
            buf.putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).put(type.toByte()).putInt(seq).put(body)
            return Frame.Binary(true, buf.array())
        }
        ws.send(packet(1, 0, ByteArray(0)))
        var sent = 0
        var seq = 1
        while (sent < totalBytes) {
            val size = minOf(packetBytes, totalBytes - sent)
            ws.send(packet(0, seq++, ByteArray(size) { ((sent + it) % 251).toByte() }))
            sent += size
        }
        ws.send(Frame.Text("""{"type":"done"}"""))
    }
}
