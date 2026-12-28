package com.pratham.cloudstorage.desktop.host

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.DataRoute
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.NodeSecurity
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
import com.pratham.cloudstorage.desktop.secrets.KeyUnavailable
import com.pratham.cloudstorage.desktop.secrets.TestSecret
import com.pratham.cloudstorage.offlineHash
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The computer's cloud as a whole: its data, a drive, the server and, where it matters, the real relay. */
class ComputerNodeTest {
    @get:Rule val temporary = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val secret = TestSecret()
    private val pen by lazy { temporary.newFolder("PEN").canonicalFile }
    private val away by lazy { File(temporary.root, "taken out") }
    private val closing = mutableListOf<AutoCloseable>()

    @After fun tidy() { closing.asReversed().forEach { it.close() }; scope.cancel() }

    /** What the system would say: the pen drive while its folder is there. */
    private val lister = object : DriveLister {
        override fun look() = DriveLook(if (pen.isDirectory) listOf(DriveInfo("pen-1", "Pen drive", pen.path, "exFAT", 1_000, 500, true, "USB")) else emptyList())
        override fun fingerprint() = pen.isDirectory.toString()
    }

    private fun data() = ComputerData.open(temporary.root.toPath().resolve("Enablit")) { secret }.also { closing += it }
    private fun node(data: ComputerData, relay: String = NOWHERE) = ComputerNode(data, scope, relay, openDrive = { choice, folder, drives, files ->
        DriveHosting(choice, folder, drives, files, lister, { EjectResult.SAFE_TO_UNPLUG })
    }).also { closing += AutoCloseable { it.stopAndWait() } }

    private fun ready(relay: String = NOWHERE): Pair<ComputerData, ComputerNode> {
        File(pen, "Photos").mkdirs(); File(pen, "Photos/beach.txt").writeText("sun and sea")
        val data = data(); NodeSecurity.establishLocalOwner(data.accounts, "owner", PASSWORD)
        val node = node(data, relay)
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        waitFor("the drive") { node.drive.value?.state?.value == DriveState.ONLINE }
        return data to node
    }

    private fun waitFor(what: String, seconds: Long = 30, done: () -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited $seconds s for $what" }; Thread.sleep(20) }
    }

    /** A browser: at the relay's address with the node's, or at this computer's own. */
    private inner class Browser(val base: String, val node: String? = null) {
        var token: String? = null
        fun send(method: String, path: String, body: ByteArray = ByteArray(0), vararg headers: Pair<String, String>): HttpResponse<ByteArray> {
            fun ask(within: Duration) = http.send(HttpRequest.newBuilder(URI(base + path)).timeout(within).apply {
                method(method, HttpRequest.BodyPublishers.ofByteArray(body))
                node?.let { header("X-Node-Id", it) }; token?.let { header("X-Session-Token", it) }
                headers.forEach { (name, value) -> header(name, value) }
            }.build(), HttpResponse.BodyHandlers.ofByteArray())
            return try { ask(ANSWER_WITHIN) } catch (late: HttpTimeoutException) {
                // Seen once, on 2026-12-24, and not explained: the threads alone didn't show it. New here is whether the server still answers, and the log.
                val again = runCatching { ask(Duration.ofSeconds(10)).statusCode() }
                val threads = Thread.getAllStackTraces().entries.joinToString("\n") { (thread, stack) -> "${thread.name} ${thread.state}\n" + stack.take(20).joinToString("\n") { "    $it" } }
                throw AssertionError("$method $path wasn't answered in $ANSWER_WITHIN. The same once more: $again. The log ends:\n${DebugEventLogger.events.value.takeLast(30).joinToString("\n")}\nThe threads:\n$threads", late)
            }
        }
        fun get(path: String) = send("GET", path)
        fun json(answer: HttpResponse<ByteArray>): JsonObject = JsonParser.parseString(String(answer.body())).asJsonObject
        fun signIn(password: String = PASSWORD): Int = send("POST", "/api/auth/login", """{"username":"owner","password":"$password"}""".toByteArray(), "Content-Type" to "application/json")
            .also { if (it.statusCode() == 200) token = json(it)["token"].asString }.statusCode()
        fun names(path: String = "") = json(get("/api/files?path=$path"))["items"].asJsonArray.map { it.asJsonObject["name"].asString }.toSet()
        fun upload(name: String, bytes: ByteArray, folder: String = "") {
            val start = send("POST", "/api/uploads/v1/init", """{"version":1,"filename":"$name","targetPath":"$folder","totalSize":${bytes.size},"totalChunks":1,"chunkSize":${bytes.size},"sha256":"${offlineHash(bytes)}","fingerprint":"${"b".repeat(64)}"}""".toByteArray(), "Content-Type" to "application/json")
            assertEquals(200, start.statusCode(), String(start.body()))
            val id = json(start)["uploadId"].asString
            send("PUT", "/api/uploads/v1/$id/chunk?chunkIndex=0", bytes, "X-Chunk-Sha256" to offlineHash(bytes)).let { assertEquals(200, it.statusCode(), String(it.body())) }
            send("POST", "/api/uploads/v1/$id/complete").let { assertEquals(200, it.statusCode(), String(it.body())) }
        }
    }

    @Test fun aDriveIsReachableFromAnywhere() {
        val relay = LocalRelay(temporary.root).also { closing += it }
        val (data, node) = ready(relay.url)
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }
        val id = data.signer.identity().nodeId
        assertEquals("${relay.url}/node/$id", node.link())
        val far = Browser(relay.url, id)
        assertEquals(401, far.get("/api/files").statusCode()); assertEquals(401, far.signIn("a wrong password")); assertEquals(200, far.signIn())
        assertEquals(setOf("Photos"), far.names())

        val film = ByteArray(700_000) { (it * 31).toByte() }
        far.upload("film.mp4", film, "Photos")
        assertContentEquals(film, File(pen, "Photos/film.mp4").readBytes())
        assertContentEquals(film, far.get("/api/download?path=Photos&file=film.mp4").body())
        // What a download needs to go on after a break: the rest, and the version it belongs to.
        val whole = far.get("/api/file-content?path=Photos/film.mp4"); val rest = far.send("GET", "/api/file-content?path=Photos/film.mp4", ByteArray(0), "Range" to "bytes=300000-")
        assertEquals(206, rest.statusCode()); assertContentEquals(film.copyOfRange(300_000, film.size), rest.body())
        assertEquals("bytes 300000-699999/700000", rest.headers().firstValue("Content-Range").get())
        assertTrue(whole.headers().firstValue("X-File-Version").get().startsWith("700000-"))
        assertEquals(whole.headers().firstValue("X-File-Version"), rest.headers().firstValue("X-File-Version"))
        // One upload, two whole downloads and the rest of one. This browser has no direct connection.
        val traffic = data.traffic.totals()
        assertEquals(0L to 0L, traffic.direct to traffic.turn); assertTrue(traffic.relay in 2_500_000L..2_700_000L, "counted ${traffic.relay}")
        val share = far.json(far.send("POST", "/api/shares", """{"path":"Photos"}""".toByteArray(), "Content-Type" to "application/json"))["token"].asString
        val stranger = Browser(relay.url, id)
        fun shared() = stranger.get("/api/share/$share/files")
        assertEquals(200, shared().statusCode(), String(shared().body()))

        // Pulled out: the cloud stays on and says why.
        assertTrue(pen.renameTo(away))
        waitFor("the drive to be missed") { node.drive.value?.state?.value == DriveState.UNPLUGGED }
        far.get("/api/files").let { assertEquals(503 to "DRIVE_UNPLUGGED", it.statusCode() to far.json(it)["error"].asString) }
        assertEquals(NodeState.Power.ON to TunnelStatus.Connected, node.state.value.power to node.state.value.tunnel)
        // And put back: the same sign-in and the same link go on.
        assertTrue(away.renameTo(pen))
        waitFor("the drive to come back") { node.drive.value?.state?.value == DriveState.ONLINE }
        assertEquals(setOf("beach.txt", "film.mp4"), far.names("Photos")); assertEquals(200, shared().statusCode())

        // Off and on again: the same address, sign-in and link.
        runBlocking { node.stop() }
        relay.waitFor("the node to be offline") { relay.get("/api/node/$id/status") == """{"online":false}""" }
        assertNotEquals(200, shared().statusCode())
        runBlocking { node.start() }
        waitFor("the internet again") { node.state.value.tunnel == TunnelStatus.Connected }
        assertEquals(id, data.signer.identity().nodeId); assertEquals(setOf("Photos"), far.names()); assertEquals(200, shared().statusCode())
    }

    /** What the share page does for a link that lets people add files, with a photo larger than the relay takes in one piece. */
    @Test fun aPhotoIsAddedThroughAShareLinkFromAnywhere() {
        val relay = LocalRelay(temporary.root).also { closing += it }
        val (data, node) = ready(relay.url)
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }
        val id = data.signer.identity().nodeId
        val far = Browser(relay.url, id); assertEquals(200, far.signIn())
        fun link(permission: String) = far.json(far.send("POST", "/api/shares", """{"path":"Photos","permission":"$permission"}""".toByteArray(), "Content-Type" to "application/json"))["token"].asString
        val open = link("READ_WRITE"); val lookOnly = link("READ_ONLY")
        val stranger = Browser(relay.url, id)
        fun add(share: String, name: String, bytes: ByteArray) = stranger.send("POST", "/api/share/$share/upload?path=Photos&filename=$name", bytes, "Content-Type" to "application/octet-stream")

        val photo = ByteArray(6 * 1024 * 1024 + 5) { (it * 31).toByte() }
        add(open, "photo%20one.jpg", photo).let { assertEquals(200, it.statusCode(), String(it.body())); assertTrue(far.json(it)["success"].asBoolean) }
        assertContentEquals(photo, File(pen, "Photos/photo one.jpg").readBytes())
        // The refusals the share page explains, and nothing of them on the drive.
        assertEquals(409, add(open, "photo%20one.jpg", ByteArray(3)).statusCode())
        assertEquals(403, add(lookOnly, "no.jpg", photo).statusCode())
        assertEquals(413, add(open, "big.bin", ByteArray(25 * 1024 * 1024 + 1)).statusCode())
        assertContentEquals(photo, File(pen, "Photos/photo one.jpg").readBytes())
        assertEquals(setOf("beach.txt", "photo one.jpg"), far.names("Photos"))
    }

    /** Sign-ins and files must never go to a program that happens to hold the phone's port. */
    @Test fun anotherProgramOnThePhonesPortGetsNothing() {
        val calls = AtomicInteger()
        val other = runCatching { ServerSocket(8080, 50, InetAddress.getByName("127.0.0.1")) }.getOrNull()
        if (other != null) {
            closing += AutoCloseable { other.close() }
            thread(isDaemon = true) { while (true) { val call = runCatching { other.accept() }.getOrNull() ?: break; calls.incrementAndGet(); call.close() } }
        } // Else a real program holds it already, and only the working sign-in below shows that it was not asked.
        val relay = LocalRelay(temporary.root).also { closing += it }
        val (data, node) = ready(relay.url)
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }
        assertNotEquals(8080, node.state.value.localPort)
        val far = Browser(relay.url, data.signer.identity().nodeId)
        assertEquals(200, far.signIn()); far.upload("a.txt", "a".toByteArray()); assertContentEquals("a".toByteArray(), far.get("/api/download?path=&file=a.txt").body())
        assertEquals(0, calls.get())
    }

    @Test fun thisComputersOwnBrowserWorksWithoutTheInternet() {
        val (_, node) = ready()
        runBlocking { node.start() }
        val port = assertNotNull(node.state.value.localPort)
        val near = Browser("http://127.0.0.1:$port")
        assertTrue("<div id=\"root\"" in String(near.get("/").body()), "the console is built in")
        assertEquals(200, near.signIn()); assertEquals(setOf("Photos"), near.names())
        // As a page from there asks, and not one from anywhere else.
        http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/files?path=")).timeout(ANSWER_WITHIN).header("Origin", "http://127.0.0.1:$port").header("X-Session-Token", near.token).build(), HttpResponse.BodyHandlers.ofString()).let { assertEquals(200, it.statusCode()) }
        http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/files?path=")).timeout(ANSWER_WITHIN).header("Origin", "https://evil.example").header("X-Session-Token", near.token).build(), HttpResponse.BodyHandlers.ofString()).let { assertEquals(403, it.statusCode()) }
        // Nor a page of whatever program has the phone's port on this computer.
        for (page in listOf("http://localhost:8080", "http://127.0.0.1:8080", "http://127.0.0.1")) {
            http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/files?path=")).timeout(ANSWER_WITHIN).header("Origin", page).header("X-Session-Token", near.token).build(), HttpResponse.BodyHandlers.ofString()).let { assertEquals(403, it.statusCode(), page) }
        }
        // Only on this computer: not at its address on the network.
        java.net.NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }.flatMap { it.inetAddresses.asSequence() }.filterIsInstance<java.net.Inet4Address>().firstOrNull()?.let { outside ->
            assertFalse(runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress(outside, port), 500) } }.isSuccess)
        }

        runBlocking { node.stop() }
        assertFalse(runCatching { near.get("/") }.isSuccess)
        runBlocking { node.start() }
        assertEquals(port, node.state.value.localPort, "the same place, so a browser here finds what it kept")
        runBlocking { node.stop() }
        // Unless something else has moved in there.
        ServerSocket(port, 5, InetAddress.getByName("127.0.0.1")).use {
            runBlocking { node.start() }
            assertNull(node.state.value.failure); assertNotEquals(port, node.state.value.localPort)
        }
    }

    @Test fun itDoesNotStartUnfinishedAndSaysWhy() {
        val data = data(); val node = node(data)
        fun failure(): Throwable? { runBlocking { node.start() }; return node.state.value.also { assertEquals(NodeState.Power.OFF, it.power); assertNull(it.localPort) }.failure }
        assertIs<SetupUnfinished>(failure())
        NodeSecurity.establishLocalOwner(data.accounts, "owner", PASSWORD)
        assertIs<SetupUnfinished>(failure())
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        secret.refuses = true
        assertIs<KeyUnavailable>(failure())
        secret.refuses = false
        assertNull(runBlocking { node.start(); node.state.value.failure }); assertEquals(NodeState.Power.ON, node.state.value.power)
    }

    @Test fun manyClicksEndInTheLastOne() {
        val (_, node) = ready()
        repeat(4) { listOf(thread { runBlocking { node.start() } }, thread { runBlocking { node.stop() } }, thread { runBlocking { node.start() } }).forEach { it.join() } }
        runBlocking { node.stop() }; assertEquals(NodeState(), node.state.value)
        runBlocking { node.start(); node.start() }; assertEquals(NodeState.Power.ON, node.state.value.power)
        assertEquals(200, Browser("http://127.0.0.1:${node.state.value.localPort}").signIn())
    }

    @Test fun anotherFolderGoesOnlineInItsPlace() {
        val (_, node) = ready(); File(pen, "Work").mkdirs(); File(pen, "Work/plan.txt").writeText("plan")
        runBlocking { node.start(); node.choose(DriveChoice("pen-1", "Work", "Work")) }
        assertEquals(NodeState.Power.ON, node.state.value.power)
        waitFor("the folder") { node.drive.value?.state?.value == DriveState.ONLINE }
        val near = Browser("http://127.0.0.1:${node.state.value.localPort}"); assertEquals(200, near.signIn())
        assertEquals(setOf("plan.txt"), near.names())
    }

    /** A link is to a folder on one drive, never to whatever has the same name on the next one. */
    @Test fun aLinkNeverOpensAnotherDrive() {
        val (_, node) = ready(); File(pen, "Work/Photos").mkdirs(); File(pen, "Work/Photos/secret.txt").writeText("secret")
        fun near() = Browser("http://127.0.0.1:${node.state.value.localPort}")
        runBlocking { node.start() }
        val owner = near(); assertEquals(200, owner.signIn())
        val share = owner.json(owner.send("POST", "/api/shares", """{"path":"Photos"}""".toByteArray(), "Content-Type" to "application/json"))["token"].asString
        assertEquals(200, near().get("/api/share/$share/files").statusCode())
        runBlocking { node.choose(DriveChoice("pen-1", "Work", "Work")) }
        waitFor("the other place") { node.drive.value?.state?.value == DriveState.ONLINE }
        assertEquals(410, near().get("/api/share/$share/files").statusCode())
        assertEquals(410, near().get("/api/share/$share/download?file=secret.txt").statusCode())
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        waitFor("the first place") { node.drive.value?.state?.value == DriveState.ONLINE }
        // For good, as on the phone: the app says so before the drive is changed.
        assertEquals(410, near().get("/api/share/$share/files").statusCode())
    }

    @Test fun forgettingTurnsItOffAndLeavesTheDrive() {
        val (data, node) = ready()
        val first = runBlocking { node.start(); data.signer.identity().nodeId }
        val port = node.state.value.localPort
        data.traffic.add(DataRoute.RELAY, 5)
        runBlocking { node.forget() }
        assertEquals(0L, data.traffic.totals().relay)
        assertEquals(NodeState(), node.state.value); assertNull(node.drive.value); assertNull(secret.stored)
        assertFalse(runCatching { Browser("http://127.0.0.1:$port").get("/") }.isSuccess)
        assertEquals("sun and sea", File(pen, "Photos/beach.txt").readText())
        assertFalse(NodeSecurity.hasAccount(data.accounts)); assertNotEquals(first, data.signer.identity().nodeId)
    }

    private companion object {
        const val PASSWORD = "synthetic owner password"
        /** A request that is never answered fails its test instead of holding up all of them. */
        val ANSWER_WITHIN: Duration = Duration.ofSeconds(60)
        /** A relay that isn't there: nothing in these tests may reach the live one. */
        const val NOWHERE = "http://127.0.0.1:9"
    }
}
