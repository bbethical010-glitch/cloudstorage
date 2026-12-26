package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** The direct link broke, not the request: the same bytes can be asked for another way. */
class WayLost(message: String) : IOException(message)

/** A way to another device that doesn't lead through the online service. */
interface DirectWay {
    val ready: Boolean
    /** Whether the other device takes parts of files over it; an older app doesn't. */
    val takesParts: Boolean
    /** Makes the link if there is none, and waits for it at most [ms]. False when there is none by then. [insist]: also right after it failed. */
    suspend fun wait(ms: Long, insist: Boolean = false): Boolean
    /** Has the link made in the background, unless it just failed. */
    fun want()
    /** Reads [path]. Every call may throw [WayLost]. */
    suspend fun get(path: String, query: String, headers: Map<String, String>): DirectReply
    /** Sends a part of a file and gives the answer's status and text. */
    suspend fun put(path: String, query: String, headers: Map<String, String>, part: ByteArray): Pair<Int, String>
}

interface DirectReply {
    val status: Int
    fun header(name: String): String?
    /** The next bytes, or null at the end, which is reached only when all of them are right. */
    suspend fun read(): ByteArray?
    fun cancel()
}

/**
 * This device's end of a direct link to another one: it does what the web console does in a browser (`useWebRTC.ts`,
 * `p2pTransport.ts`, `directStream.ts`), and [DirectPeers] is the other end. The two find each other through the relay;
 * the files don't pass it. The link is made when it is wanted, closed when nobody used it for a while, and after it
 * failed it is only tried again now and then.
 */
class DirectDevice(
    relay: String,
    private val nodeId: String,
    /** Loads the system's library when it is first needed; null where it doesn't work. May take a while. */
    private val library: () -> DirectCaller?,
    /** Who helps the two find each other, with TURN when there is any. */
    private val helpers: () -> List<Map<String, String>>,
    private val scope: CoroutineScope,
    private val quietMs: Long = 8_000,
    /** How long none is made after the first, second and every later failure. */
    private val pausesMs: List<Long> = PAUSES_MS,
    private val client: OkHttpClient = signals,
) : DirectWay, AutoCloseable {
    private val gson = Gson()
    private val address = normalizeRelayBaseUrl(relay).replaceFirst(Regex("^http"), "ws") + "/signal/" + nodeId.uppercase()
    private var link: Link? = null
    private var closed = false
    private var failures = 0
    private var tryAgain: Long? = null

    override val ready get() = synchronized(this) { link }?.isReady == true
    override val takesParts get() = synchronized(this) { link }?.let { it.isReady && it.parts } == true

    @Synchronized private fun current(insist: Boolean = false): Link? {
        link?.let { return it }
        if (closed || !insist && tryAgain.let { it != null && System.nanoTime() - it < 0 }) return null
        return Link().also { link = it; it.begin() }
    }
    override fun want() { current() }
    override suspend fun wait(ms: Long, insist: Boolean): Boolean = withTimeoutOrNull(ms) {
        // One that was made may have ended since; then the next one is waited for.
        while (true) { if (current(insist)?.made?.await() != true) return@withTimeoutOrNull false; if (ready) break; delay(10) }
        true
    } == true

    @Synchronized private fun ended(which: Link, worked: Boolean) {
        if (link !== which) return
        link = null
        // One that worked may be made again at once. Where none can be made, asking all the time helps nobody.
        if (worked) { failures = 0; tryAgain = null } else tryAgain = System.nanoTime() + pausesMs[minOf(failures++, pausesMs.size - 1)] * 1_000_000L
    }
    override fun close() { synchronized(this) { closed = true; link }?.end("CLOSED") }

    private fun using(): Link = synchronized(this) { link }?.takeIf { it.isReady } ?: throw WayLost("NOT_CONNECTED")
    override suspend fun get(path: String, query: String, headers: Map<String, String>): DirectReply = using().get(path, query, headers)
    override suspend fun put(path: String, query: String, headers: Map<String, String>, part: ByteArray): Pair<Int, String> = using().put(path, query, headers, part)

    /** One connection, from the first word to its end. */
    private inner class Link {
        val made = CompletableDeferred<Boolean>()
        @Volatile var isReady = false; private set
        /** What the other end said it can do. */
        @Volatile var parts = false; private set
        private var worked = false
        private var over = false
        private var socket: WebSocket? = null
        private var call: DirectCall? = null
        private var asked = false
        private var answered = false
        private val early = ArrayList<Triple<String, Int, String>>()
        private val replies = ConcurrentHashMap<String, Reply>()
        @Volatile private var heardAt = System.nanoTime()
        @Volatile private var usedAt = System.nanoTime()
        private var watch: Job? = null
        private val given = AtomicLong()

        fun begin() {
            watch = scope.launch(Dispatchers.IO) {
                try {
                    val servers = helpers()
                    val library = library() ?: return@launch end("NO_LIBRARY")
                    signal(servers, library)
                    if (withTimeoutOrNull(MAKE_MS) { made.await() } != true) return@launch end("NOT_MADE")
                    watch()
                } catch (stopped: CancellationException) { end("STOPPED"); throw stopped }
                catch (error: Exception) { DebugEventLogger.failure("DIRECT_LINK", error); end("FAILED") }
            }
        }

        private fun signal(servers: List<Map<String, String>>, library: DirectCaller) {
            val opened = client.newWebSocket(Request.Builder().url(address).build(), object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    // The first word can be here before [newWebSocket] has returned; without this the offer would go nowhere, and nobody would notice for a quarter of a minute.
                    synchronized(this@Link) { if (over) return; socket = webSocket }
                    try { heard(JsonParser.parseString(text).asJsonObject, servers, library) }
                    catch (error: RuntimeException) { DebugEventLogger.failure("DIRECT_LINK_SIGNAL", error); end("SIGNAL") }
                }
                // Once connected, the two don't need the relay any more.
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { if (!isReady) end("SIGNAL_LOST") }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); if (!isReady) end("SIGNAL_CLOSED") }
            })
            synchronized(this) { if (over) opened.cancel() else socket = opened }
        }

        private fun heard(message: JsonObject, servers: List<Map<String, String>>, library: DirectCaller) {
            when (message["type"]?.asString) {
                "status" -> if (message["agentOnline"]?.asBoolean != true) end("OFF") else if (!asked) { asked = true; offer(servers, library) }
                "signal" -> {
                    val given = message.getAsJsonObject("signal")
                    when (given["type"].asString) {
                        // The library's own thread must not wait, and adding an address does.
                        "answer" -> synchronized(this) { call }?.answered(given["sdp"].asString, onDone = { scope.launch(Dispatchers.IO) {
                            // Its addresses may arrive before its answer, and are only good after it.
                            val waiting = synchronized(this@Link) { answered = true; ArrayList(early).also { early.clear() } }
                            waiting.forEach { (mid, line, sdp) -> synchronized(this@Link) { call }?.addCandidate(mid, line, sdp) }
                        } }, onFailure = { failed(it) })
                        "ice" -> {
                            val one = Triple(given["sdpMid"].asString, given["sdpMLineIndex"].asInt, given["candidate"].asString)
                            val now = synchronized(this) { if (!answered) early += one; answered }
                            if (now) synchronized(this) { call }?.addCandidate(one.first, one.second, one.third)
                        }
                    }
                }
            }
        }

        private fun offer(servers: List<Map<String, String>>, library: DirectCaller) {
            val made = library.call(servers, mapOf("control" to control, "files" to files), object : DirectLinkEvents {
                override fun candidate(mid: String?, line: Int, sdp: String) = tell(mapOf("type" to "ice", "candidate" to sdp, "sdpMid" to mid, "sdpMLineIndex" to line))
                override fun channel(channel: DirectChannel) {}
                override fun state(state: DirectLinkState) {
                    if (state == DirectLinkState.FAILED) end("ICE_FAILED")
                    // It may recover, and says something then.
                }
                override fun routeChanged() {}
            }) ?: return end("REFUSED")
            if (synchronized(this) { if (!over) call = made; over }) return CLOSING.execute { made.close() }
            made.offer({ tell(mapOf("type" to "offer", "sdp" to it)) }, ::failed)
        }
        private fun failed(why: String) { DebugEventLogger.log("DIRECT_LINK ${why.take(120).filterNot { it.isISOControl() }}"); end("SDP") }
        private fun tell(what: Map<String, Any?>) { socket?.send(gson.toJson(mapOf("type" to "signal", "signal" to what))) }

        private val control = object : DirectChannelEvents {
            override fun opened() = open()
            override fun text(text: String) {
                heardAt = System.nanoTime()
                try { heard(JsonParser.parseString(text).asJsonObject) } catch (error: RuntimeException) { DebugEventLogger.failure("DIRECT_LINK_TEXT", error) }
            }
            override fun closed() = end("CONTROL_CLOSED")
        }
        private val files = object : DirectChannelEvents {
            override fun opened() = open()
            override fun binary(data: ByteBuffer) {
                heardAt = System.nanoTime()
                if (data.remaining() < 25) return
                val reply = replies[UUID(data.long, data.long).toString()]
                if (data.get().toInt() != 0 || reply == null) return
                val offset = data.long
                reply.data(offset, ByteArray(data.remaining()).also { data.get(it) })
            }
            override fun closed() = end("FILES_CLOSED")
        }

        private val greeted = CompletableDeferred<Unit>()
        private var open = 0
        private fun open() {
            if (synchronized(this) { ++open } < 2) return
            heardAt = System.nanoTime(); usedAt = heardAt
            // Not from here: this is the library's own thread.
            scope.launch(Dispatchers.IO) {
                if (!say(mapOf("type" to "handshake", "maxChunkSize" to FRAME, "answer" to true))) return@launch end("HANDSHAKE")
                // An older app doesn't answer.
                withTimeoutOrNull(GREET_MS) { greeted.await() }
                synchronized(this@Link) { if (over) return@launch; isReady = true; worked = true }
                made.complete(true)
                DebugEventLogger.log("DIRECT_LINK made parts=$parts")
            }
        }

        private fun say(message: Map<String, Any?>): Boolean = send("control", ByteBuffer.wrap(gson.toJson(message).toByteArray()), binary = false)
        /** A link that takes nothing more is over. Its own word for that can come later, and until then nobody would get a new one. */
        private fun send(channel: String, data: ByteBuffer, binary: Boolean): Boolean =
            (synchronized(this) { call }?.channel(channel)?.send(data, binary) == true).also { if (!it) end("NOT_SENT") }

        private fun heard(message: JsonObject) {
            if (message["type"]?.asString == "handshake_ack") { parts = message["parts"]?.asBoolean == true; greeted.complete(Unit); return }
            val reply = replies[(message["id"] ?: message["transferId"])?.asString ?: return] ?: return
            when (message["type"].asString) {
                "res-start" -> reply.start(message["status"].asInt, message.getAsJsonObject("headers"), message["size"]?.asLong ?: -1)
                "res" -> reply.whole(message["status"].asInt, message.getAsJsonObject("headers"), message["body"]?.takeIf { it.isJsonPrimitive }?.asString?.let { Base64.getDecoder().decode(it) } ?: ByteArray(0))
                "download_complete" -> reply.complete(message["sha256"].asString)
                "download_error" -> reply.fail(if (message["error"]?.asString == TransferTracker.STOPPED) OtherCloudProblem(OtherCloudProblem.Kind.STOPPED_THERE, TransferTracker.STOPPED) else WayLost("REPLY_BROKE"))
            }
        }

        /** What was sent and has not left this device yet. */
        private fun waiting(): Long = synchronized(this) { call }?.channel("files")?.buffered ?: 0

        /** A dead link can take half a minute to say so. While something is asked for, the other end is made to answer. */
        private suspend fun watch() {
            var gone = 0L
            while (true) {
                delay(minOf(2_000, quietMs / 4))
                val now = System.nanoTime()
                if (replies.isEmpty()) { heardAt = now; if (now - usedAt > IDLE_S * 1_000_000_000L) return end("IDLE"); continue }
                usedAt = now
                // On a slow line the answer to a heartbeat waits behind a part. But the line only takes more of the part once the other end has confirmed what came before.
                (given.get() - waiting()).let { if (it > gone) { gone = it; heardAt = now } }
                if (now - heardAt > quietMs * 1_000_000) return end("QUIET")
                if (!say(mapOf("type" to "heartbeat", "ts" to 0))) return end("CONTROL_CLOSED")
            }
        }

        fun end(why: String) {
            val (call, socket) = synchronized(this) { if (over) return; over = true; isReady = false; this.call to this.socket }
            ended(this, worked)
            DebugEventLogger.log("DIRECT_LINK ended $why")
            made.complete(false)
            replies.values.forEach { it.fail(WayLost(why)) }
            // Not from here: this may be the library's own thread, which closing waits for.
            CLOSING.execute {
                try { call?.close() } catch (error: RuntimeException) { DebugEventLogger.failure("DIRECT_LINK_CLOSE", error) }
                socket?.close(1000, null)
            }
            if (why != "STOPPED") watch?.cancel()
        }

        // ---- Asking ----

        private fun register(id: String) = Reply(id).also {
            usedAt = System.nanoTime(); if (replies.isEmpty()) heardAt = usedAt
            replies[id] = it
            if (synchronized(this) { over }) { replies -= id; throw WayLost("ENDED") }
        }

        suspend fun get(path: String, query: String, headers: Map<String, String>): DirectReply {
            val reply = register(UUID.randomUUID().toString())
            try {
                if (!say(mapOf("type" to "req", "id" to reply.id, "method" to "GET", "path" to path, "query" to query, "headers" to headers))) throw WayLost("NOT_SENT")
                reply.answered()
                return reply
            } catch (error: Throwable) { reply.cancel(); throw error }
        }

        suspend fun put(path: String, query: String, headers: Map<String, String>, part: ByteArray): Pair<Int, String> {
            val id = UUID.randomUUID(); val reply = register(id.toString())
            fun frame(type: Int, number: Int, data: ByteArray, from: Int = 0, size: Int = data.size) {
                val frame = ByteBuffer.allocate(21 + size).putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).put(type.toByte()).putInt(number).put(data, from, size)
                frame.flip()
                if (!send("files", frame, binary = true)) throw WayLost("NOT_SENT")
                given.addAndGet(21L + size)
            }
            var number = 0; var ended = false
            try {
                frame(1, number++, gson.toJson(mapOf("method" to "PUT", "path" to path, "query" to query, "headers" to headers, "contentLength" to part.size)).toByteArray())
                var at = 0
                while (at < part.size) {
                    // No more on its way than the link carries off, so a stop takes effect soon.
                    while (waiting() > FULL) { reply.check(); delay(5) }
                    reply.check()
                    val size = minOf(FRAME - 21, part.size - at)
                    frame(0, number++, part, at, size); at += size
                }
                frame(2, number, ByteArray(0)); ended = true
                reply.answered(PART_ANSWER_MS)
                val text = StringBuilder(); while (true) text.append(String(reply.read() ?: break))
                return reply.status to text.toString()
            } finally {
                replies -= reply.id
                // Stopped halfway: the end, too early, makes the other device drop what it has of the part. It would keep it otherwise.
                if (!ended && number > 0) try { frame(2, number, ByteArray(0)) } catch (gone: WayLost) { DebugEventLogger.log("DIRECT_LINK part dropped with its link") }
            }
        }

        private inner class Reply(val id: String) : DirectReply {
            override var status = 0; private set
            private var headers: JsonObject? = null
            private var size = -1L
            private val begun = CompletableDeferred<Unit>()
            private val frames = Channel<ByteArray>(Channel.UNLIMITED) // The other end sends at most 1 MB more than was read.
            private val digest = MessageDigest.getInstance("SHA-256")
            @Volatile private var received = 0L
            @Volatile private var whole = false
            private var read = 0L
            private var told = 0L
            @Volatile private var failure: IOException? = null
            @Volatile private var done = false

            override fun header(name: String): String? = headers?.entrySet()?.firstOrNull { it.key.equals(name, true) }?.value?.takeIf { it.isJsonPrimitive }?.asString

            // From the link's thread.
            fun start(status: Int, headers: JsonObject?, size: Long) { this.status = status; this.headers = headers; this.size = size; begun.complete(Unit) }
            fun whole(status: Int, headers: JsonObject?, body: ByteArray) {
                whole = true; start(status, headers, body.size.toLong())
                if (body.isNotEmpty()) frames.trySend(body)
                done = true; frames.close(); replies -= id
            }
            fun data(offset: Long, bytes: ByteArray) {
                if (failure != null) return
                if (offset != received || size >= 0 && offset + bytes.size > size) return fail(WayLost("OUT_OF_ORDER"), tell = true)
                digest.update(bytes); received += bytes.size; frames.trySend(bytes)
            }
            fun complete(expected: String) {
                val right = (size < 0 || received == size) && digest.digest().joinToString("") { "%02x".format(it) } == expected.lowercase()
                // What came was already handed on, so another way can't put this right.
                if (right) { done = true; frames.close(); replies -= id } else fail(OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "DIRECT_HASH"))
            }
            fun fail(error: IOException, tell: Boolean = false) {
                if (failure != null || done) return
                failure = error; replies -= id
                if (tell) scope.launch(Dispatchers.IO) { say(mapOf("type" to "download_error", "transferId" to id, "error" to "REPLY_REJECTED")) }
                begun.completeExceptionally(error); frames.close(error)
            }
            override fun cancel() = fail(WayLost("CANCELLED"), tell = true)

            // From the reader's.
            fun check() { failure?.let { throw it } }
            /** Several files share the link, and one may have to wait for its turn. */
            suspend fun answered(ms: Long = TURN_MS) { withTimeoutOrNull(ms) { begun.await() } ?: throw WayLost("NO_ANSWER").also { fail(it, tell = true) } }
            override suspend fun read(): ByteArray? {
                val next = withTimeoutOrNull(TURN_MS) { frames.receiveCatching() } ?: throw WayLost("STUCK").also { fail(it, tell = true) }
                val bytes = next.getOrNull() ?: return next.exceptionOrNull()?.let { throw it }
                read += bytes.size
                if (!whole && (read == received || read - told >= TELL)) { told = read; if (!say(mapOf("type" to "download_progress", "transferId" to id, "offset" to read))) throw WayLost("NOT_SENT") }
                return bytes
            }
        }
    }

    companion object {
        private const val FRAME = 65_536
        private const val FULL = 1024 * 1024L
        private const val TELL = 256 * 1024
        private const val GREET_MS = 1_000L
        private const val MAKE_MS = 15_000L
        private const val TURN_MS = 30_000L
        /** Its drive has to write the part first, and may have to wake up. */
        private const val PART_ANSWER_MS = 60_000L
        private const val IDLE_S = 180
        /** As the web console does it (directRetryPolicy.ts). */
        private val PAUSES_MS = listOf(60_000L, 120_000L, 240_000L)
        /** What must wait until every link that was ended is closed: closing the library. */
        fun afterClosing(work: () -> Unit) = CLOSING.execute(work)
        private val CLOSING = Executors.newSingleThreadExecutor { Thread(it, "direct-link-close").apply { isDaemon = true } }
        private val signals: OkHttpClient by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(20, TimeUnit.SECONDS).followRedirects(false).build() }
    }
}
