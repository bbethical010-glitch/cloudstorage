package com.pratham.cloudstorage.host

import android.app.Application
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.*
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.channels.Channel as Outbox

/** The phone's real tunnel and web server against a stand-in relay. The relay's half is its RelaySlowDownloadTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RelayTunnelDownloadTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val toPhone = Outbox<String>(Outbox.UNLIMITED)
    private val fromPhone = LinkedBlockingQueue<JsonObject>()
    private val received = AtomicLong()
    private val produced = AtomicLong()

    private val node by lazy {
        nodeEngine("127.0.0.1", DEFAULT_PORT) {
            routing {
                get("/api/share/big/download") { call.respondTrackedDownload { val part = ByteArray(64 * 1024); repeat(1_000) { write(part); produced.addAndGet(part.size.toLong()) } } }
                get("/api/share/small/download") { call.respondTrackedDownload { write(ByteArray(8 * 1024 * 1024)) } }
                get("/api/share/broken/download") { call.respondTrackedDownload { write(ByteArray(300_000)); flush(); throw IOException("drive gone") } }
            }
        }
    }
    private val relay = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
        install(WebSockets) { maxFrameSize = 8L * 1024 * 1024 }
        routing {
            webSocket("/agent/connect") {
                send(Frame.Text(Gson().toJson(mapOf("type" to "agent_challenge", "challengeId" to "c", "nonce" to "n",
                    "nodeId" to call.request.queryParameters["nodeId"], "relayOrigin" to "http://127.0.0.1", "expiresAt" to System.currentTimeMillis() + 30_000))))
                val sender = launch { for (text in toPhone) send(Frame.Text(text)) }
                try {
                    for (frame in incoming) when (frame) {
                        is Frame.Binary -> received.addAndGet(frame.data.size - 21L)
                        is Frame.Text -> JsonParser.parseString(frame.readText()).asJsonObject.let {
                            if (it["type"].asString == "agent_auth") toPhone.send("""{"type":"connected"}""")
                            fromPhone.put(it)
                        }
                        else -> Unit
                    }
                } finally { sender.cancel() }
            }
        }
    }
    private var tunnel: RelayTunnelClient? = null

    @Before fun connect() {
        assumeTrue("Port $DEFAULT_PORT is in use on this machine", runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess)
        FakeAndroidKeyStore.install()
        node.start(); relay.start()
        val accounts = app.nodeAuthStore().also { NodeSecurity.establishLocalOwner(it, "owner", "synthetic owner password") }
        val port = runBlocking { relay.resolvedConnectors().first().port }
        tunnel = RelayTunnelClient(RelayTunnelHost(accounts, NodeIdentity::signChallenge, app.cacheDir, { System.nanoTime() / 1_000_000 }, { null }),
            "http://127.0.0.1:$port", NodeIdentity.getOrCreate(app).nodeId).also { it.start() }
        next("agent_auth")
    }

    @After fun disconnect() {
        tunnel?.stop(); relay.stop(0, 0); node.stop(0, 0)
        repeat(100) { if (runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess) return; Thread.sleep(50) }
    }

    private fun next(type: String, seconds: Long = 15): JsonObject {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds) // Heartbeats keep arriving meanwhile
        while (true) {
            val message = fromPhone.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS) ?: error("no $type arrived")
            if (message["type"].asString == type) return message
        }
    }

    private fun tell(vararg message: Pair<String, Any?>) { toPhone.trySend(Gson().toJson(message.toMap())) }

    private fun ask(share: String, window: Long?): String {
        val id = UUID.randomUUID().toString()
        tell("type" to "streaming-request", "requestId" to id, "method" to "GET", "path" to "/api/share/$share/download", "flowWindowBytes" to window)
        return id
    }

    private fun settled(): Long { var last = -1L; while (true) { val now = received.get(); if (now == last) return now; last = now; Thread.sleep(400) } }

    @Test fun `the phone waits for credit, continues with it, and stops when told`() {
        val window = 512L * 1024; val slack = 64L * 1024
        val id = ask("big", window)
        assertTrue(next("stream-response-start")["flowControl"].asBoolean)
        val first = settled(); assertTrue("sent $first", first in window..window + slack)
        tell("type" to "stream-response-credit", "requestId" to id, "creditBytes" to first)
        val second = settled(); assertTrue("sent $second", second in first + window - slack..first + window + slack)
        tell("type" to "stream-request-abort", "requestId" to id)
        Thread.sleep(500); val made = produced.get()
        tell("type" to "stream-response-credit", "requestId" to id, "creditBytes" to 50_000_000)
        assertEquals(second, settled()); assertEquals("the phone must stop reading the file too", made, produced.get())
    }

    /** Kept small: unpaced, more than 16 MiB waiting to be sent makes OkHttp close the connection. */
    @Test fun `with a relay that offers no window the phone sends everything, as before`() {
        ask("small", null)
        assertEquals(false, next("stream-response-start")["flowControl"].asBoolean)
        next("stream-response-end", 30); assertEquals(8L * 1024 * 1024, received.get())
    }

    @Test fun `a read that breaks halfway is reported as failed, never as complete`() {
        ask("broken", 1024L * 1024)
        var last = next("stream-response-start")
        while (last["type"].asString !in setOf("stream-response-end", "stream-response-error")) last = fromPhone.poll(15, TimeUnit.SECONDS) ?: error("nothing was reported")
        assertEquals("stream-response-error", last["type"].asString)
    }
}
