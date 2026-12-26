package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.server.engine.ApplicationEngine
import kotlinx.coroutines.runBlocking
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Downloads that pause or fail, on the real Netty server with real sockets. testApplication has neither buffers nor
 * write timeouts, and a response that fails there can take the whole server with it, the phone's connection included.
 * On 2026-12-20 a phone on 5G sent files faster than they were read: after 10 s without room both the
 * relay's queue and Netty gave up, and 35 and 50 MiB files arrived cut short.
 */
class RelaySlowDownloadTest {
    private val server: ApplicationEngine = relayServer("127.0.0.1", 0).start()
    private val port = runBlocking { server.resolvedConnectors().first().port }
    private val identity = newTestAgentIdentity()
    private val phone = Phone()

    @AfterTest fun stop() { phone.socket.abort(); server.stop(0, 0) }

    /** Longer than both former 10 s limits. */
    private val pauseMs = 12_000L

    @Test fun `a paced download over 50 MiB survives a paused reader, and the phone stays usable meanwhile`() {
        val total = 60L * 1024 * 1024
        val paused = CompletableFuture<Unit>()
        val result = read { if (it == 1) { paused.complete(Unit); Thread.sleep(pauseMs) } }
        val request = phone.next("streaming-request")
        val sender = thread { phone.sendPaced(request, total) }

        paused.get(10, TimeUnit.SECONDS)
        Thread.sleep(3_000) // Everything on the way is full by now.
        assertPhoneAnswers("a paused download must not hold up the phone's other requests")

        val body = result.get(60, TimeUnit.SECONDS)
        sender.join(5_000)
        assertTrue(body.complete, "the response must end properly")
        assertEquals(total, body.bytes)
        assertEquals(-1L, body.firstWrongByte)
        assertTrue(phone.largestLead.get() <= request["flowWindowBytes"].asLong + CHUNK, "sent ${phone.largestLead} bytes ahead")
    }

    @Test fun `an app that cannot pace itself gets a visibly failed download, and is told to stop`() {
        val result = read { if (it == 1) Thread.sleep(pauseMs + 3_000) }
        val request = phone.next("streaming-request")
        val sender = thread { runCatching { phone.sendAllAtOnce(request, 30L * 1024 * 1024) } }
        assertEquals(request["requestId"], phone.next("stream-request-abort", 20)["requestId"])
        assertFalse(result.get(30, TimeUnit.SECONDS).complete, "a cut-off download must not look finished")
        sender.join(5_000)
        assertPhoneAnswers("one failed download must not disconnect the phone")
    }

    @Test fun `a piece out of order ends that download visibly, and only that one`() = refused { request -> phone.data(request, sequence = 1, from = 0, size = 17) }

    @Test fun `a piece that is too large ends that download visibly, and only that one`() = refused { request -> phone.data(request, sequence = 0, from = 0, size = STREAM_MAX_PAYLOAD_BYTES + 1) }

    /** Ten in a row over one connection: whatever a bad download breaks must not be the phone's connection. */
    private fun refused(bad: (JsonObject) -> Unit) = repeat(10) {
        val result = read(mustBegin = false) {}
        val request = phone.next("streaming-request")
        phone.start(request, emptyMap()); bad(request)
        assertEquals(request["requestId"], phone.next("stream-request-abort")["requestId"])
        val body = result.get(5, TimeUnit.SECONDS)
        assertFalse(body.complete, "a refused download must not look finished"); assertEquals(0, body.bytes, "nothing of a refused piece may arrive")
        assertPhoneAnswers("one refused download must not disconnect the phone")
    }

    @Test fun `the phone is told to stop when the browser leaves`() {
        val result = read { if (it == 5) throw InterruptedException("browser closed") }
        val request = phone.next("streaming-request")
        val sender = thread { phone.sendPaced(request, 30L * 1024 * 1024) }
        assertEquals(request["requestId"], phone.next("stream-request-abort", 20)["requestId"])
        assertFalse(result.get(5, TimeUnit.SECONDS).complete)
        phone.stopped = true; phone.creditFor(request).put(1); sender.join(5_000)
        assertTrue(phone.sent.get() < 30L * 1024 * 1024, "the rest of the file must not be sent to nobody")
        assertPhoneAnswers("a browser that leaves must not disconnect the phone")
    }

    @Test fun `many downloads asked for at once start as the phone's upload has room, and all finish`() {
        // 30: the relay's own default allows 32 requests in flight, and each one here stays open.
        val total = 256L * 1024
        val results = List(30) { read {} }
        val windows = ArrayList<Long>()
        val senders = List(30) {
            val request = phone.next("streaming-request", 40)
            windows += request["flowWindowBytes"].asLong
            thread { phone.sendPaced(request, total) }
        }
        results.forEach { val body = it.get(60, TimeUnit.SECONDS); assertTrue(body.complete); assertEquals(total, body.bytes); assertEquals(-1L, body.firstWrongByte) }
        senders.forEach { it.join(5_000) }
        // The first starts at what any phone may have on its way before its upload speed is known; it grows from there.
        assertEquals(PACE_FLOOR_BYTES, windows.first())
        assertTrue(windows.all { it >= PACE_MIN_GRANT_BYTES })
        assertTrue(windows.all { it <= 1024L * 1024 }, "$windows")
        // Everything the phone was allowed to send but had not sent yet, all downloads together, at its highest.
        assertTrue(phone.mostPromised.get() <= STREAM_WINDOW_BUDGET_BYTES + 30 * CHUNK, "the phone could have queued ${phone.mostPromised} bytes")
    }

    private fun assertPhoneAnswers(why: String) {
        val answer = CompletableFuture.supplyAsync {
            (URI("http://127.0.0.1:$port/api/status").toURL().openConnection() as HttpURLConnection).run {
                setRequestProperty("X-Node-Id", identity.nodeId); connectTimeout = 3_000; readTimeout = 3_000; responseCode
            }
        }
        val request = phone.next("request")
        phone.send(mapOf("type" to "response", "requestId" to request["requestId"].asString, "status" to 200, "headers" to emptyMap<String, String>(), "bodyBase64" to ""))
        assertEquals(200, answer.get(4, TimeUnit.SECONDS), why)
    }

    private data class Body(val bytes: Long, val complete: Boolean, val firstWrongByte: Long)

    /**
     * A plain HTTP/1.1 reader with a small buffer. [onRead] runs after each chunk. Without [mustBegin] the answer may
     * also be another status or a closed connection, as when nothing was sent yet; neither looks like a finished file.
     */
    private fun read(mustBegin: Boolean = true, onRead: (Int) -> Unit): CompletableFuture<Body> = CompletableFuture.supplyAsync({
        Socket("127.0.0.1", port).use { socket ->
            socket.receiveBufferSize = 64 * 1024
            socket.getOutputStream().write("GET /api/share/x/download HTTP/1.1\r\nHost: 127.0.0.1\r\nX-Node-Id: ${identity.nodeId}\r\n\r\n".toByteArray())
            val input = socket.getInputStream().buffered()
            val status = try { input.line() } catch (closed: java.io.IOException) { if (mustBegin) throw closed else "" }
            if (!mustBegin && !status.contains(" 200 ")) return@use Body(0, false, -1)
            assertTrue(status.contains(" 200 ")); while (input.line().isNotEmpty()) Unit
            var bytes = 0L; var wrong = -1L; var reads = 0
            try {
                while (true) {
                    val size = input.line().toInt(16)
                    val chunk = ByteArray(size)
                    var at = 0
                    while (at < size) { val n = input.read(chunk, at, size - at); if (n < 0) return@use Body(bytes + at, false, wrong); at += n }
                    input.line()
                    if (size == 0) return@use Body(bytes, true, wrong)
                    if (wrong < 0) chunk.indices.firstOrNull { chunk[it] != pattern(bytes + it) }?.let { wrong = bytes + it }
                    bytes += size
                    onRead(++reads)
                }
            } catch (_: Exception) {}
            Body(bytes, false, wrong)
        }
    }, readers) // Each reader blocks on its socket: the shared pool runs only a few at once.

    private val readers = java.util.concurrent.Executors.newCachedThreadPool { java.lang.Thread(it).apply { isDaemon = true } }

    private fun InputStream.line(): String = buildString {
        while (true) { val c = read(); if (c < 0) throw java.io.EOFException(); if (c == '\n'.code) break; if (c != '\r'.code) append(c.toChar()) }
    }

    private inner class Phone : WebSocket.Listener {
        private val inbox = LinkedBlockingQueue<JsonObject>()
        private val text = StringBuilder()
        private val credits = java.util.concurrent.ConcurrentHashMap<String, LinkedBlockingQueue<Long>>()
        fun creditFor(request: JsonObject): LinkedBlockingQueue<Long> = creditFor(request["requestId"].asString)
        private fun creditFor(requestId: String) = credits.computeIfAbsent(requestId) { LinkedBlockingQueue() }
        val sent = AtomicLong(); val largestLead = AtomicLong()
        /** What all paced downloads together may still send: OkHttp on the phone closes the tunnel at 16 MiB waiting. */
        private val promised = AtomicLong(); val mostPromised = AtomicLong()
        private fun promise(bytes: Long) { mostPromised.accumulateAndGet(promised.addAndGet(bytes), ::maxOf) }
        @Volatile var stopped = false
        val socket: WebSocket = HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI("ws://127.0.0.1:$port/agent/connect?nodeId=${identity.nodeId}"), this).join()

        init {
            val challenge = next("agent_challenge")
            socket.sendText(identity.auth(challenge.entrySet().associate { (name, value) ->
                name to if (value.asJsonPrimitive.isNumber) value.asNumber else value.asString
            }), true).join()
            next("connected")
        }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            text.append(data)
            if (last) {
                val message = JsonParser.parseString(text.toString()).asJsonObject; text.clear()
                if (message["type"].asString == "stream-response-credit") creditFor(message["requestId"].asString).put(message["creditBytes"].asLong) else inbox.put(message)
            }
            webSocket.request(1)
            return null
        }

        fun next(type: String, seconds: Long = 10): JsonObject {
            while (true) { val message = inbox.poll(seconds, TimeUnit.SECONDS) ?: error("no $type arrived"); if (message["type"].asString == type) return message }
        }

        fun send(message: Map<String, Any?>) { synchronized(this) { socket.sendText(Gson().toJson(message), true).join() } }

        fun start(request: JsonObject, extra: Map<String, Any?>) = send(mapOf("type" to "stream-response-start",
            "requestId" to request["requestId"].asString, "status" to 200, "headers" to emptyMap<String, String>()) + extra)

        private fun end(request: JsonObject) = send(mapOf("type" to "stream-response-end", "requestId" to request["requestId"].asString))

        fun data(request: JsonObject, sequence: Int, from: Long, size: Int) {
            val id = UUID.fromString(request["requestId"].asString)
            val packet = ByteBuffer.allocate(21 + size).putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).put(0).putInt(sequence)
            repeat(size) { packet.put(pattern(from + it)) }
            synchronized(this) { socket.sendBinary(packet.flip(), true).join() }
        }

        fun sendPaced(request: JsonObject, total: Long) {
            start(request, mapOf("flowControl" to true))
            val window = request["flowWindowBytes"].asLong
            val credit = creditFor(request)
            var available = window; var sequence = 0; var at = 0L
            promise(window)
            try {
                while (at < total) {
                    while (available <= 0) credit.take().let { available += it; promise(it) }
                    generateSequence { credit.poll() }.forEach { available += it; promise(it) }
                    if (stopped) return
                    val size = minOf(CHUNK, total - at).toInt()
                    data(request, sequence++, at, size)
                    at += size; available -= size; promise(-size.toLong()); sent.set(at)
                    largestLead.accumulateAndGet(window - available, ::maxOf)
                }
                end(request)
            } finally {
                promise(-available)
            }
        }

        fun sendAllAtOnce(request: JsonObject, total: Long) {
            start(request, emptyMap())
            repeat((total / CHUNK).toInt()) { data(request, it, it * CHUNK, CHUNK.toInt()) }
            end(request)
        }
    }

    private companion object {
        const val CHUNK = 64L * 1024
        fun pattern(at: Long): Byte = (at * 31 + (at shr 16)).toByte()
    }
}
