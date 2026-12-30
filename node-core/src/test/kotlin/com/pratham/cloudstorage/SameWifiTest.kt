package com.pratham.cloudstorage

import com.pratham.cloudstorage.OtherCloudProblem.Kind
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Collections
import java.util.concurrent.Executors
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two devices on the same Wi-Fi: who gets in, what gets through, and what happens when one of them leaves. */
class SameWifiTest {
    private class Vault : NodeKeyVault {
        private val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().let { NodeKey(it.public.encoded, it.private) }
        override fun getOrCreate() = key
        override fun delete() = Unit
    }
    private class Asked(val what: String, val headers: Map<String, String>, val body: ByteArray)

    private val threads = Executors.newCachedThreadPool()
    private val here = InetAddress.getByName("127.0.0.1")
    private fun server(answer: (Asked, HttpExchange) -> Unit) = HttpServer.create(InetSocketAddress(here, 0), 0).apply {
        executor = threads
        createContext("/") { call -> call.use { answer(Asked("${it.requestMethod} ${it.requestURI}", it.requestHeaders.entries.associate { h -> h.key.lowercase() to h.value.joinToString("|") }, it.requestBody.readBytes()), it) } }
        start()
    }
    private inline fun HttpExchange.use(work: (HttpExchange) -> Unit) = try { work(this) } finally { close() }
    private fun HttpExchange.say(status: Int, bytes: ByteArray) { sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong()); if (bytes.isNotEmpty()) responseBody.write(bytes) }

    private val asked: MutableList<Asked> = Collections.synchronizedList(mutableListOf())
    @Volatile private var answer: (Asked, HttpExchange) -> Unit = { it, call -> call.say(if (it.what == "GET /api/health") 200 else 404, "ok".toByteArray()) }
    private val node = server { it, call -> if (it.what != "GET /api/health") asked += it; if (it.what == "GET /api/health") call.say(200, "ok".toByteArray()) else answer(it, call) }
    private val online: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile private var relayAnswer: (Asked, HttpExchange) -> Unit = { _, call -> call.say(200, """{"online":false}""".toByteArray()) }
    private val relay = server { it, call -> online += it.what; relayAnswer(it, call) }

    private val signer = NodeSigner(Vault()); private val id = signer.identity().nodeId
    private val traffic = RouteTraffic()
    private val door = WifiDoor(signer, node.address.port, traffic, headMs = 2_000)
    private val around = Neighbours()
    @After fun tidy() { door.close(); node.stop(0); relay.stop(0); threads.shutdownNow() }

    private fun find(port: Int = door.port, nodeId: String = id) = around.heard(nodeId, OtherDevice.Kind.PHONE, here, port)
    private fun cloud(relayPort: Int = relay.address.port) = OtherCloud("http://127.0.0.1:$relayPort", id, "the-sign-in", patienceMs = 0, pollMs = 20, near = { around[id] })
    private fun path(value: String) = CanonicalStoragePath.parse(value)
    private val emptyFolder = """{"items":[],"total":0,"offset":0,"hasMore":false}""".toByteArray()

    /** Sends [text] as it is, encrypted, and gives everything that comes back. */
    private fun raw(text: String): String {
        val socket = SSLContext.getInstance("TLS").apply { init(null, arrayOf(WifiIdentity.Expecting(id)), null) }.socketFactory.createSocket(here, door.port) as SSLSocket
        return socket.use { it.soTimeout = 5_000; it.outputStream.write(text.toByteArray()); it.outputStream.flush(); try { String(it.inputStream.readBytesNow()) } catch (closed: java.io.IOException) { "" } }
    }
    private fun InputStream.readBytesNow(): ByteArray { val all = ByteArrayOutputStream(); val buffer = ByteArray(4096); while (true) { val n = read(buffer); if (n < 0) return all.toByteArray(); all.write(buffer, 0, n) } }

    @Test fun onlyTheDeviceWithTheKeyIsFound() {
        find(); assertEquals(setOf(id), around.all.value.keys)
        // Someone else says that they are this device, at another door.
        val stranger = NodeSigner(Vault())
        WifiDoor(stranger, node.address.port).use { other ->
            val fooled = Neighbours(); fooled.heard(id, OtherDevice.Kind.PHONE, here, other.port); assertNull(fooled[id])
            fooled.heard(stranger.identity().nodeId, OtherDevice.Kind.PHONE, here, other.port); assertEquals(setOf(stranger.identity().nodeId), fooled.all.value.keys)
            find(other.port); assertEquals(door.port, around[id]!!.port) // The one that works stays.
        }
    }

    @Test fun aCertificateIsGoodForItsOwnKeyItsOwnDeviceAndItsTime() {
        fun certificate(server: WifiIdentity.Server): X509Certificate {
            val listening = server.context.serverSocketFactory.createServerSocket(0, 1, here)
            threads.execute { try { listening.accept().use { it.getInputStream().read() } } catch (closed: java.io.IOException) { /* It was only looked at. */ } }
            var seen: X509Certificate? = null
            val all = object : javax.net.ssl.X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) { seen = chain[0]; throw CertificateException("Only looking") }
                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            }
            try { (SSLContext.getInstance("TLS").apply { init(null, arrayOf(all), null) }.socketFactory.createSocket(here, listening.localPort) as SSLSocket).use { it.startHandshake() } } catch (looked: java.io.IOException) { /* As meant. */ }
            listening.close(); return seen!!
        }
        val now = System.currentTimeMillis() / 1000
        val good = certificate(WifiIdentity.server(signer)); WifiIdentity.check(good, id)
        assertFailsWith<CertificateException> { WifiIdentity.check(good, "AB".repeat(32)) }
        assertFailsWith<CertificateException> { WifiIdentity.check(good, id, now + WifiIdentity.VALID_S + 3 * 24 * 3600) }
        WifiIdentity.check(good, id, now - 5 * 365 * 24 * 3600L) // A clock that was never set.
        // The proof of one certificate in another one: the key isn't the one that was signed.
        val signed = NodeSigner(Vault()).signWifiKey("ab".repeat(32), now)
        assertEquals("wifi_key", signed.type); assertFailsWith<IllegalArgumentException> { signer.signWifiKey("agent-auth-v1", now) }
        assertFailsWith<CertificateException> { WifiIdentity.Expecting(id).checkClientTrusted(arrayOf(good), "EC") }
        assertFailsWith<CertificateException> { WifiIdentity.Expecting(id).checkServerTrusted(emptyArray(), "EC") }
    }

    @Test fun theCodeIsShortAndTellsDevicesApart() {
        assertEquals("0000 0000 0000", WifiIdentity.code("0".repeat(64))); assertEquals("ZZZZ ZZZZ ZZZZ", WifiIdentity.code("F".repeat(64)))
        assertTrue(WifiIdentity.code(id).matches(Regex("[0-9A-HJKMNP-TV-Z]{4}( [0-9A-HJKMNP-TV-Z]{4}){2}"))); assertEquals(WifiIdentity.code(id), WifiIdentity.code(id.lowercase()))
        val said = WifiNotice.fields(id, OtherDevice.Kind.COMPUTER).mapValues { it.value.toByteArray() }
        assertEquals(id to OtherDevice.Kind.COMPUTER, WifiNotice.read(said)); assertNull(WifiNotice.read(mapOf("id" to "x".toByteArray()))); assertNull(WifiNotice.read(emptyMap()))
    }

    @Test fun everythingWorksWithoutTheInternet() {
        find()
        val nobody = Socket().use { it.bind(InetSocketAddress(here, 0)); it.localPort }
        val cloud = cloud(relayPort = nobody)
        assertTrue(cloud.online())
        answer = { it, call -> assertEquals("Bearer the-sign-in", it.headers["authorization"]); call.say(200, emptyFolder) }
        assertEquals(emptyList(), cloud.list(path("")))
        answer = { it, call -> assertEquals("""{"username":"a","password":"b"}""", String(it.body)); call.say(200, """{"token":"t","username":"a","expiresAt":5,"permissions":["DOWNLOAD"]}""".toByteArray()) }
        assertEquals("t", cloud.signIn("a", "b").token)
        assertEquals("127.0.0.1", asked.last().headers["x-forwarded-for"]) // For the limit on wrong passwords.
        door.close()
        assertEquals(Kind.NO_INTERNET, assertFailsWith<OtherCloudProblem> { cloud.list(path("")) }.kind)
        assertNull(around[id])
    }

    /** Owner report 2026-12-28: a list asked for its pictures before the device had said that it makes any, and got none for good. */
    @Test fun picturesComeWithoutAnythingKnownAboutTheDriveBefore() = runBlocking {
        find()
        fun storage(makes: Boolean?) = "{\"isReady\":${makes != null},\"mountPoint\":\"Stick\",\"totalBytes\":2,\"freeBytes\":1,\"thumbnails\":${makes == true}}".toByteArray()
        fun answering(makes: Boolean?) { asked.clear(); answer = { it, call -> if (it.what == "GET /api/storage") call.say(200, storage(makes)) else call.say(200, "small".toByteArray()) } }
        val cloud = cloud()
        answering(null); assertNull(cloud.picture("a.jpg", 160)); assertEquals(listOf("GET /api/storage"), asked.map { it.what })
        answering(true); assertEquals("small", String(cloud.picture("a.jpg", 160)!!)); assertEquals("small", String(cloud.picture("b.jpg", 160)!!))
        assertEquals(1, asked.count { it.what == "GET /api/storage" }); assertTrue(asked.any { "thumb=160" in it.what })
        // An older app would send the whole file.
        answering(false); val old = cloud(); repeat(3) { assertNull(old.picture("a.jpg", 160)) }; assertEquals(listOf("GET /api/storage"), asked.map { it.what })
    }

    @Test fun onlyAFileThatIsSavedIsCalledATransfer() = runBlocking {
        find(); answer = { it, call -> call.responseHeaders.add(FILE_VERSION_HEADER, "v1"); call.say(200, "0123456789".toByteArray()) }
        for (straight in listOf(false, true)) { asked.clear(); cloud().download(path("a.bin"), 10, ByteArrayOutputStream(), counted = false, straight = straight); assertTrue(asked.isNotEmpty() && asked.all { "looking=true" in it.what }, "${asked.map { it.what }}") }
        asked.clear(); cloud().download(path("a.bin"), 10, ByteArrayOutputStream(), counted = true); assertTrue(asked.isNotEmpty() && asked.none { "looking" in it.what })
    }

    @Test fun aFileComesWholeAndGoesOnOnlineWhenTheWifiEnds() = runBlocking {
        find()
        val file = ByteArray(3_000_000) { (it * 31 % 251).toByte() }
        fun serve(from: Int, call: HttpExchange, upTo: Int = file.size) {
            call.responseHeaders.add(FILE_VERSION_HEADER, "v1"); if (from > 0) call.responseHeaders.add("Content-Range", "bytes $from-${file.size - 1}/${file.size}")
            call.sendResponseHeaders(if (from > 0) 206 else 200, (file.size - from).toLong()); call.responseBody.write(file, from, upTo - from)
        }
        fun from(it: Asked) = it.headers["range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
        answer = { it, call -> serve(from(it), call) }
        ByteArrayOutputStream().let { out -> assertEquals(file.size.toLong(), cloud().download(path("a.bin"), file.size.toLong(), out, counted = true)); assertContentEquals(file, out.toByteArray()) }
        assertEquals(emptyList(), online.toList()); assertTrue(traffic.totals().direct >= file.size)
        // Leaves in the middle.
        answer = { it, call -> serve(from(it), call, upTo = 1_000_000); call.responseBody.flush(); Thread.sleep(200); door.close() }
        relayAnswer = { it, call -> serve(from(it), call) }
        ByteArrayOutputStream().let { out -> cloud().download(path("a.bin"), file.size.toLong(), out, counted = true); assertContentEquals(file, out.toByteArray()) }
        assertTrue(online.single().startsWith("GET /api/file-content"))
    }

    @Test fun aChangeThatMayHaveArrivedIsNotSentAgain() {
        find()
        answer = { it, call -> if (it.what.startsWith("GET")) call.say(200, emptyFolder) else throw IllegalStateException("No answer") }
        relayAnswer = { it, call -> if (it.what.startsWith("GET")) call.say(200, emptyFolder) else call.say(200, "{}".toByteArray()) }
        assertEquals(Kind.NOT_CONFIRMED, assertFailsWith<OtherCloudProblem> { cloud().createFolder(path(""), "New") }.kind)
        assertEquals(1, asked.count { it.what.startsWith("POST") }); assertEquals(0, online.count { it.startsWith("POST") })
        // One that never left goes online.
        find(); asked.clear(); door.close()
        cloud().createFolder(path(""), "New")
        assertEquals(0, asked.count { it.what.startsWith("POST") }); assertEquals(1, online.count { it.startsWith("POST") })
    }

    @Test fun nothingButThePublicWaysGetThrough() {
        answer = { _, call -> call.say(200, "fine".toByteArray()) }
        fun ask(first: String, vararg fields: String) = raw((listOf(first, "Host: x") + fields).joinToString("\r\n") + "\r\n\r\n").lineSequence().first()
        assertTrue("200" in ask("GET /api/files?path=%2F HTTP/1.1", "X-Forwarded-For: 9.9.9.9", "X-Actor-Name: Owner", "X-Peer-Id: p", "X-Enablit-Direct: d", "X-Session-Token: s"))
        asked.single().headers.let { assertEquals("127.0.0.1", it["x-forwarded-for"]); assertEquals("s", it["x-session-token"]); assertFalse("x-actor-name" in it || "x-peer-id" in it || "x-enablit-direct" in it) }
        asked.clear()
        for (first in listOf("GET / HTTP/1.1", "GET /index.html HTTP/1.1", "GET /api/../secret HTTP/1.1", "GET //evil/api/files HTTP/1.1", "GET http://evil/api/files HTTP/1.1", "CONNECT /api/files HTTP/1.1", "GET /api/files HTTP/1.0", "POST /api/upload_chunk HTTP/1.1"))
            assertTrue("400" in ask(first), first)
        for (bad in listOf(arrayOf("Transfer-Encoding: chunked"), arrayOf("Content-Length: 5", "Content-Length: 6"), arrayOf("Content-Length: +5"), arrayOf("Upgrade: websocket"), arrayOf("Cookie: a", "cookie: b")))
            assertTrue("400" in ask("POST /api/files HTTP/1.1", *bad), bad.joinToString())
        // Not a request at all, or one without an end.
        assertEquals("", raw("GET /api/files HTTP/1.1\nHost: x\n\n")); assertEquals("", raw("GET /api/files HTTP/1.1\r\nA : b\r\n\r\n")); assertEquals("", raw("GET /" + "a".repeat(40_000)))
        assertEquals(0, asked.size)
        assertTrue("connection: close" in raw("GET /api/files HTTP/1.1\r\nHost: x\r\n\r\n").lowercase())
    }

    @Test fun whoComesFromAnotherNetworkStaysOut() {
        fun ip(text: String) = InetAddress.getByName(text).address
        assertTrue(WifiDoor.samePrefix(ip("192.168.1.4"), ip("192.168.1.200"), 24)); assertFalse(WifiDoor.samePrefix(ip("192.168.1.4"), ip("192.168.2.4"), 24))
        assertTrue(WifiDoor.samePrefix(ip("10.0.7.1"), ip("10.0.4.9"), 22)); assertFalse(WifiDoor.samePrefix(ip("10.0.7.1"), ip("10.0.8.9"), 22)); assertFalse(WifiDoor.samePrefix(ip("10.0.7.1"), ip("10.0.7.1"), 0))
        assertTrue(WifiDoor.sameNetwork(here, here)); assertFalse(WifiDoor.sameNetwork(here, InetAddress.getByName("192.168.1.4")))
    }

    @Test fun manyAtOnceAndALostOneComesBack() {
        find()
        answer = { _, call -> Thread.sleep(50); call.say(200, emptyFolder) }
        val all = (1..8).map { threads.submit { repeat(5) { cloud().list(path("")) } } }; all.forEach { it.get() }
        assertEquals(40, asked.size); assertEquals(0, online.size)
        around[id]!!.gone(); assertNull(around[id])
        around.askAgain(); assertTrue(around[id] != null)
        around.left(id); around.askAgain(); assertNull(around[id])
    }

    /** What a Wi-Fi does with notices, for several devices in one test. */
    private class Air { val said = Collections.synchronizedMap(LinkedHashMap<String, Triple<Map<String, String>, Int, Any>>()); val ears = java.util.concurrent.CopyOnWriteArrayList<Ears>()
        inner class Ears : WifiRadio {
            var heard: ((String, Map<String, ByteArray?>, InetAddress, Int) -> Unit)? = null; var left: ((String) -> Unit)? = null; var broken = false; private var mine: String? = null
            private fun tell(name: String, notice: Triple<Map<String, String>, Int, Any>) = heard?.invoke(name, notice.first.mapValues { it.value.toByteArray() }, InetAddress.getByName("127.0.0.1"), notice.second)
            override fun announce(name: String, port: Int, fields: Map<String, String>) { if (broken) throw java.io.IOException("No Wi-Fi"); mine = name; val notice = Triple(fields, port, this as Any); said[name] = notice; ears.forEach { it.tell(name, notice) } }
            override fun silence() { val name = mine ?: return; mine = null; said -= name; ears.forEach { it.left?.invoke(name) } }
            override fun listen(heard: (String, Map<String, ByteArray?>, InetAddress, Int) -> Unit, left: (String) -> Unit) { this.heard = heard; this.left = left; ears += this; said.toMap().forEach { (name, notice) -> tell(name, notice) } }
            override fun stopListening() { ears -= this; heard = null; left = null }
        }
    }
    private fun until(what: String, done: () -> Boolean) { val end = System.nanoTime() + 10_000_000_000; while (!done()) { check(System.nanoTime() < end) { "Waited for $what" }; Thread.sleep(10) } }

    @Test fun aDeviceIsFoundOnlyWhileItsOwnerAllowsItAndItsCloudIsOn() {
        val air = Air(); val ears = air.Ears()
        val phone = SameWifi(ears, OtherDevice.Kind.PHONE, { signer }) { null }; val computer = SameWifi(air.Ears(), OtherDevice.Kind.COMPUTER, { NodeSigner(Vault()) }) { null }
        try {
            computer.look(true); phone.look(true)
            phone.cloud(node.address.port); Thread.sleep(100); assertTrue(air.said.isEmpty()); assertEquals(SameWifi.Door.SHUT, phone.door.value)
            phone.allow(true); until("the phone") { computer.neighbours[id] != null }; assertEquals(OtherDevice.Kind.PHONE, computer.neighbours[id]!!.kind); assertEquals(SameWifi.Door.OPEN, phone.door.value)
            assertTrue(phone.neighbours.all.value.isEmpty()) // Not itself.
            assertFalse(air.said.toString().contains(id.lowercase())); assertEquals(setOf("id", "kind"), air.said.values.single().first.keys)
            phone.cloud(null); until("it to be gone") { computer.neighbours.all.value.isEmpty() }; assertTrue(air.said.isEmpty())
            phone.cloud(node.address.port); until("the phone again") { computer.neighbours[id] != null }
            phone.allow(false); until("it to be gone again") { computer.neighbours.all.value.isEmpty() && phone.door.value == SameWifi.Door.SHUT }
            // It can't: that is said, and another try works.
            ears.broken = true; phone.allow(true); until("the failure") { phone.door.value == SameWifi.Door.FAILED }
            ears.broken = false; phone.again(); until("the phone after a failure") { computer.neighbours[id] != null && phone.door.value == SameWifi.Door.OPEN }
        } finally { phone.close(); computer.close() }
        assertTrue(air.said.isEmpty() && air.ears.isEmpty())
    }
}
