package com.pratham.cloudstorage.desktop.host

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.desktop.LocalRelay
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import com.pratham.cloudstorage.desktop.drives.DriveHosting
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.drives.DriveLister
import com.pratham.cloudstorage.desktop.drives.DriveLook
import com.pratham.cloudstorage.desktop.drives.DriveState
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.TestSecret
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A browser connects straight to a computer: signals through the real relay, files past it. */
class DirectDownloadTest {
    @get:Rule val temporary = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val closing = mutableListOf<AutoCloseable>()
    private val http = HttpClient.newHttpClient()
    @After fun tidy() { closing.asReversed().forEach { it.close() }; scope.cancel() }

    private fun waitFor(what: String, seconds: Long = 30, done: () -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited $seconds s for $what" }; Thread.sleep(20) }
    }

    /** What the web page does (`TransportController.ts`, `directStream.ts`). */
    private inner class Page(relay: String, id: String) : AutoCloseable {
        private val gson = Gson()
        private inner class Reply { val done = CompletableFuture<JsonObject>(); @Volatile var status = 0; var received = 0L; val digest: MessageDigest = MessageDigest.getInstance("SHA-256") }
        private val replies = ConcurrentHashMap<String, Reply>()
        private lateinit var socket: WebSocket
        private val caller: Caller = Caller(listOf("control", "files"),
            onCandidate = { tell(mapOf("type" to "ice", "candidate" to it.sdp, "sdpMid" to it.sdpMid, "sdpMLineIndex" to it.sdpMLineIndex)) },
            onText = { _, text -> heard(JsonParser.parseString(text).asJsonObject) },
            onBinary = { frame ->
                val transfer = UUID(frame.long, frame.long).toString(); assertEquals(0, frame.get())
                val reply = replies.getValue(transfer)
                if (frame.long != reply.received) reply.done.completeExceptionally(AssertionError("out of order"))
                reply.received += frame.remaining(); reply.digest.update(frame)
                // From another thread: this one also has to receive.
                val at = reply.received; scope.launchQuietly { say(mapOf("type" to "download_progress", "transferId" to transfer, "offset" to at)) }
            })

        init {
            val text = StringBuilder()
            socket = http.newWebSocketBuilder().buildAsync(URI("ws" + relay.removePrefix("http") + "/signal/$id"), object : WebSocket.Listener {
                override fun onText(socket: WebSocket, part: CharSequence, last: Boolean): CompletionStage<*>? {
                    text.append(part)
                    if (last) { val message = JsonParser.parseString(text.toString()).asJsonObject; text.clear(); message.getAsJsonObject("signal")?.let(::signalled) }
                    socket.request(1); return null
                }
            }).get(10, TimeUnit.SECONDS)
            caller.call { tell(mapOf("type" to "offer", "sdp" to it)) }
            caller.open.get(20, TimeUnit.SECONDS)
        }

        @Synchronized private fun tell(signal: Map<String, Any?>) { socket.sendText(gson.toJson(mapOf("type" to "signal", "signal" to signal)), true).get(10, TimeUnit.SECONDS) }
        private fun signalled(signal: JsonObject) = when (signal["type"].asString) {
            "answer" -> caller.answered(signal["sdp"].asString)
            else -> caller.candidate(signal["sdpMid"].asString, signal["sdpMLineIndex"].asInt, signal["candidate"].asString)
        }
        fun say(message: Map<String, Any?>) = caller.send("control", gson.toJson(message))

        private fun heard(message: JsonObject) {
            val reply = replies[(message["id"] ?: message["transferId"])?.asString] ?: return
            when (message["type"].asString) {
                "res-start" -> reply.status = message["status"].asInt
                "res" -> { reply.status = message["status"].asInt; reply.done.complete(message) }
                "download_complete" -> reply.done.complete(message)
                "download_error" -> reply.done.completeExceptionally(IllegalStateException(message["error"].asString))
            }
        }

        /** The status, how much came, and whether its hash is the one the computer names. */
        fun ask(path: String, query: String, headers: Map<String, String>, seconds: Long = 60): Triple<Int, Long, Boolean> {
            val id = UUID.randomUUID().toString(); val reply = Reply(); replies[id] = reply
            say(mapOf("type" to "req", "id" to id, "method" to "GET", "path" to path, "query" to query, "headers" to headers))
            val end = reply.done.get(seconds, TimeUnit.SECONDS)
            return Triple(reply.status, reply.received, end["sha256"]?.asString == reply.digest.digest().joinToString("") { "%02x".format(it) })
        }
        override fun close() { caller.close(); socket.abort() }
    }
    private fun CoroutineScope.launchQuietly(work: () -> Unit) { Thread { runCatching(work) }.start() }

    @Test fun aLargeFileComesWithoutTheRelay() {
        val size = 70L * 1024 * 1024
        val pen = temporary.newFolder("PEN").canonicalFile
        File(pen, "film.mp4").outputStream().use { out -> val piece = ByteArray(1 shl 20) { (it * 31).toByte() }; repeat(70) { piece[0] = it.toByte(); out.write(piece) } }
        val relay = LocalRelay(temporary.root).also { closing += it }
        val data = ComputerData.open(temporary.root.toPath().resolve("Enablit")) { TestSecret() }.also { closing += it }
        NodeSecurity.establishLocalOwner(data.accounts, "owner", "correct horse battery")
        val lister = object : DriveLister {
            override fun look() = DriveLook(listOf(DriveInfo("pen-1", "Pen drive", pen.path, "exFAT", 1_000, 500, true, "USB")))
            override fun fingerprint() = "same"
        }
        val node = ComputerNode(data, scope, relay.url, openDrive = { choice, folder, drives, files -> DriveHosting(choice, folder, drives, files, lister, { EjectResult.SAFE_TO_UNPLUG }) })
        closing += AutoCloseable { node.stopAndWait() }
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        waitFor("the drive") { node.drive.value?.state?.value == DriveState.ONLINE }
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }

        val id = data.signer.identity().nodeId
        val signIn = http.send(HttpRequest.newBuilder(URI("${relay.url}/api/auth/login")).header("X-Node-Id", id).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("""{"username":"owner","password":"correct horse battery"}""")).build(), HttpResponse.BodyHandlers.ofString())
        val session = mapOf("X-Session-Token" to JsonParser.parseString(signIn.body()).asJsonObject["token"].asString)
        TransferManager.clear()

        val page = Page(relay.url, id).also { closing += it }
        assertEquals(401, page.ask("/api/file-content", "path=film.mp4", emptyMap()).first, "the direct link needs the same sign-in")
        assertEquals(200, page.ask("/api/files", "path=", session).first)
        val began = System.nanoTime()
        assertEquals(Triple(200, size, true), page.ask("/api/file-content", "path=film.mp4", session))
        println("direct: %.0f MB/s".format(size / 1e6 / ((System.nanoTime() - began) / 1e9)))
        assertEquals(206 to 5L * 1024 * 1024, page.ask("/api/file-content", "path=film.mp4", session + ("Range" to "bytes=${size - 5 * 1024 * 1024}-")).let { it.first to it.second })

        waitFor("the count") { data.traffic.totals().direct >= size }
        assertTrue(data.traffic.totals().relay < 1_000_000, "the relay carried ${data.traffic.totals().relay}")
        waitFor("Activity") { TransferManager.snapshot.value.items.any { it.filename == "film.mp4" && it.status == TransferStatus.COMPLETED } }

        // Turning the cloud off with a page connected, and on again: the page can connect anew.
        runBlocking { node.stop(); node.start() }
        waitFor("the internet again") { node.state.value.tunnel == TunnelStatus.Connected }
        assertEquals(200, Page(relay.url, id).also { closing += it }.ask("/api/files", "path=", session).first)
    }

    @Test fun theCheckOfTheInstalledAppConnects() { assertEquals("connected to itself", DirectCheck.run()) }
}
