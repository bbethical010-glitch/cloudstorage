package com.pratham.cloudstorage

import com.pratham.cloudstorage.OtherCloudProblem.Kind
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What [OtherCloud] makes of answers that a healthy cloud rarely gives. The real one is asked in `:desktop`'s OtherCloudTest. */
class OtherCloudAnswersTest {
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var answer: (String, HttpExchange) -> Pair<Int, String> = { _, _ -> 404 to "{}" }
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply {
        executor = threads
        createContext("/") { call ->
            val what = "${call.requestMethod} ${call.requestURI.path}"
            asked += what
            val sent = call.requestBody.readBytes()
            call.setAttribute("sent", String(sent))
            val (status, body) = answer(what, call)
            if (status < 0) { call.close(); return@createContext } // No answer at all.
            val bytes = body.toByteArray()
            call.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) call.responseBody.write(bytes)
            call.close()
        }
        start()
    }
    @After fun tidy() { server.stop(0); threads.shutdownNow() }

    private fun cloud(patienceMs: Long = 0) = OtherCloud("http://127.0.0.1:${server.address.port}", "AB".repeat(32), "the-sign-in", patienceMs = patienceMs, pollMs = 20)
    private fun path(value: String = "") = CanonicalStoragePath.parse(value)
    private fun folder(vararg names: String, total: Int = names.size, more: Boolean = false) = 200 to
        """{"items":[${names.joinToString(",") { """{"id":"x","name":"$it","path":"/$it","isDirectory":true,"size":0,"lastModified":5}""" }}],"total":$total,"offset":0,"hasMore":$more}"""
    private fun problem(work: () -> Unit) = assertFailsWith<OtherCloudProblem> { work() }

    @Test fun waitsWhileTheServiceWakesUp() {
        var left = 1
        answer = { _, _ -> if (left-- > 0) 503 to "<html>starting</html>" else folder("A") }
        assertEquals(listOf("A"), cloud(patienceMs = 10_000).list(path()).map { it.name })
        left = 99
        assertEquals(Kind.SERVICE_DOWN, problem { cloud().list(path()) }.kind)
        // An answer of ours is an answer: nothing to wait for.
        asked.clear(); answer = { _, _ -> 503 to """{"error":"STORAGE_NOT_ANSWERING"}""" }
        assertEquals(Kind.DRIVE_SILENT, problem { cloud(patienceMs = 10_000).list(path()) }.kind); assertEquals(1, asked.size)
    }

    @Test fun aLargeFolderIsFollowedToTheEnd() {
        fun bin(state: String, extra: String = "") = 200 to """{"items":[],"working":[{"id":"job-1","state":"$state"$extra}]}"""
        var turn = 0
        answer = { what, _ -> if (what == "DELETE /api/delete") 202 to """{"success":true,"working":"job-1"}""" else if (what == "GET /api/bin") bin(if (turn++ < 2) "RUNNING" else "DONE") else folder("Big") }
        cloud().delete(path("Big")); assertEquals(3, turn)
        answer = { what, _ -> if (what == "DELETE /api/delete") 202 to """{"working":"job-1"}""" else if (what == "GET /api/bin") bin("FAILED", ""","error":"BIN_UNAVAILABLE"""") else folder("Big") }
        assertEquals(Kind.REFUSED, problem { cloud().delete(path("Big")) }.kind)
        // Nobody knows about it any more: the folder says how it went.
        answer = { what, _ -> if (what == "DELETE /api/delete") 202 to """{"working":"job-1"}""" else if (what == "GET /api/bin") 200 to """{"items":[],"working":[]}""" else folder() }
        cloud().delete(path("Big"))
        answer = { what, _ -> if (what == "POST /api/bulk_action") 202 to """{"working":"job-1"}""" else bin("DONE", ""","result":"{\"moved\":0,\"notMoved\":1,\"stayed\":[{\"path\":\"\",\"name\":\"Big\",\"reason\":\"NAME_TAKEN\"}]}"""") }
        assertEquals(Kind.NAME_TAKEN, problem { cloud().move(path("Big"), path("A")) }.kind)
    }

    @Test fun aChangeWithoutAnAnswerIsLookedAtAndNeverSentAgain() {
        for (lost in listOf(504 to """{"error":"NODE_UNREACHABLE"}""", -1 to "", 502 to "<html>")) {
            var made = false
            answer = { what, _ -> if (what == "POST /api/mkdir") { made = true; lost } else if (made) folder("New") else folder() }
            asked.clear(); cloud().createFolder(path(), "New")
            assertEquals(1, asked.count { it == "POST /api/mkdir" })
            answer = { what, _ -> if (what == "POST /api/mkdir") lost else folder() }
            asked.clear(); assertEquals(Kind.NOT_CONFIRMED, problem { cloud().createFolder(path(), "New") }.kind)
            assertEquals(1, asked.count { it == "POST /api/mkdir" })
        }
    }

    @Test fun aFolderIsShownWholeOrNotAtAll() {
        var asks = 0
        // Changes while its pages are read, once: read again.
        answer = { _, call -> asks++; if ("offset=0" in call.requestURI.query) folder("A", total = if (asks == 1) 3 else 2, more = true) else folder("B", total = 2) }
        assertEquals(listOf("A", "B"), cloud().list(path()).map { it.name })
        answer = { _, _ -> folder("A", total = 2, more = true) } // The same page for ever.
        assertEquals(Kind.BUSY, problem { cloud().list(path()) }.kind)
        answer = { _, _ -> 200 to """{"items":[{"name":"A"}],"total":1,"hasMore":false}""" }
        assertEquals(Kind.REFUSED, problem { cloud().list(path()) }.kind)
        answer = { _, _ -> 200 to "<html>not ours</html>" }
        assertEquals(Kind.REFUSED, problem { cloud().list(path()) }.kind)
    }

    @Test fun theSignInGoesNowhereElseAndNothingPrivateIsKept() {
        var elsewhere = 0
        val other = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply { createContext("/") { elsewhere++; it.sendResponseHeaders(200, -1); it.close() }; start() }
        try {
            answer = { _, call -> assertEquals("Bearer the-sign-in", call.requestHeaders.getFirst("Authorization")); call.responseHeaders.add("Location", "http://127.0.0.1:${other.address.port}/api/files"); 302 to "" }
            assertEquals(Kind.REFUSED, problem { cloud().list(path()) }.kind)
            assertEquals(Kind.REFUSED, assertFailsWith<OtherCloudProblem> { runBlocking { cloud().beginning("a.txt", 5, 5) } }.kind)
            assertEquals(0, elsewhere)
        } finally { other.stop(0) }
        answer = { _, _ -> 500 to """{"error":"FileNotFoundException: /Volumes/PEN/secret plans.txt"}""" }
        problem { cloud().list(path()) }.let { assertEquals("NONE_500", it.code); assertTrue("secret" !in it.toString()) }
        cloud().let { assertTrue("the-sign-in" !in it.mediaAddress("A b/c&d.mp4")); assertEquals("Bearer the-sign-in", it.mediaHeaders()["Authorization"]) }
        assertFailsWith<IllegalArgumentException> { OtherCloud("http://example.com", "AB".repeat(32)) }
    }

    /** Else the other device would go on waiting for a file that nobody sends. */
    @Test fun aStopWhileTheFileIsAnnouncedTakesItBack() = runBlocking {
        val id = "ab".repeat(32); val announced = CompletableDeferred<Unit>()
        answer = { what, _ -> when {
            what == "GET /api/uploads/v1/context" -> 200 to """{"storageId":"s"}"""
            what == "POST /api/uploads/v1/init" -> { announced.complete(Unit); Thread.sleep(300); 200 to """{"uploadId":"$id"}""" }
            what.startsWith("DELETE") -> 200 to "{}"
            else -> folder()
        } }
        val sending = launch(Dispatchers.Default) { cloud().upload(object : FileToSend { override val name = "a.txt"; override fun open() = "a".byteInputStream() }, path()) }
        announced.await(); sending.cancelAndJoin()
        assertEquals("DELETE /api/uploads/v1/$id", asked.last()); assertTrue(asked.none { "chunk" in it })
    }

    /** It was told as a name that is taken. */
    @Test fun anUploadThatIsStoppedOverThereSaysSo() {
        answer = { what, _ -> when {
            what == "GET /api/uploads/v1/context" -> 200 to """{"storageId":"s"}"""
            what == "POST /api/uploads/v1/init" -> 200 to """{"uploadId":"${"ab".repeat(32)}"}"""
            "chunk" in what -> 409 to """{"error":"UPLOAD_STOPPED"}"""
            what.startsWith("DELETE") -> 200 to "{}"
            else -> folder()
        } }
        val file = object : FileToSend { override val name = "a.txt"; override fun open() = "a".byteInputStream() }
        assertEquals(Kind.STOPPED_THERE, problem { runBlocking { cloud().upload(file, path()) } }.kind)
    }

    @Test fun aStopDoesNotWaitForASilentService() = runBlocking {
        val announced = CompletableDeferred<Unit>()
        answer = { what, _ -> if (what == "GET /api/uploads/v1/context") 200 to """{"storageId":"s"}""" else if (what == "POST /api/uploads/v1/init") { announced.complete(Unit); Thread.sleep(20_000); 200 to "{}" } else folder() }
        val sending = launch(Dispatchers.Default) { cloud().upload(object : FileToSend { override val name = "a.txt"; override fun open() = "a".byteInputStream() }, path()) }
        announced.await(); val began = System.nanoTime(); sending.cancelAndJoin()
        assertTrue(System.nanoTime() - began < 14_000_000_000)
    }

    /** As the relay's /api/turn-credentials gives them. */
    @Test fun theRelaysOwnHelpersAreUsedForADirectLink() {
        answer = { what, _ -> assertEquals("GET /api/turn-credentials", what); 200 to """[{"urls":"stun:stun.example:3478"},{"urls":"turn:turn.example:3478?transport=udp","username":"18:AB","credential":"c2Vj"}]""" }
        assertEquals(listOf(mapOf("urls" to "stun:stun.example:3478"), mapOf("username" to "18:AB", "credential" to "c2Vj", "urls" to "turn:turn.example:3478?transport=udp")), cloud().helpers())
        for (none in listOf(502 to """{"error":"turn_provider_unavailable"}""", 200 to "{}", 200 to "[]")) { answer = { _, _ -> none }; assertEquals(listOf("stun:stun.l.google.com:19302"), cloud().helpers().map { it["urls"] }) }
    }
}
