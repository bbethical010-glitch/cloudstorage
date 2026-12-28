package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DirectCaller
import com.pratham.cloudstorage.DirectDevice
import com.pratham.cloudstorage.DirectEngine
import com.pratham.cloudstorage.FileToSend
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.OtherCloud
import com.pratham.cloudstorage.OtherCloudProblem
import com.pratham.cloudstorage.OtherCloudProblem.Kind
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferSource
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Files straight from one computer to another: a whole cloud and the real relay, with a link that breaks when it is told to. */
class DirectWayTest {
    @get:Rule val temporary = TemporaryFolder()
    /** On GitHub's slow machines one of these fails now and then; the log says at which step. */
    @get:Rule val saying = object : org.junit.rules.TestWatcher() {
        override fun failed(why: Throwable, test: org.junit.runner.Description) = println("The log ends:\n" + DebugEventLogger.events.value.takeLast(80).joinToString("\n"))
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val closing = mutableListOf<AutoCloseable>()
    private val pen by lazy { temporary.newFolder("PEN").canonicalFile }
    private lateinit var data: ComputerData
    private lateinit var way: DirectDevice
    @Volatile private var plugged = true
    private var nodeDrive: () -> DriveState? = { null }
    @Before fun fresh() = TransferManager.clear()
    @After fun tidy() { closing.asReversed().forEach { it.close() }; scope.cancel(); TransferManager.clear() }

    private fun waitFor(what: String, done: () -> Boolean) { val until = System.nanoTime() + 30_000_000_000; while (!done()) { check(System.nanoTime() < until) { "Waited for $what" }; Thread.sleep(10) } }

    private fun other(engine: () -> DirectEngine?, caller: () -> DirectCaller?, quietMs: Long = 1_200, pausesMs: List<Long> = listOf(60_000), signals: OkHttpClient = OkHttpClient()): OtherCloud {
        val relay = LocalRelay(temporary.root).also { closing += it }
        data = ComputerData.open(temporary.root.toPath().resolve("Enablit")) { TestSecret() }.also { closing += it }
        NodeSecurity.establishLocalOwner(data.accounts, "owner", "correct horse battery")
        val lister = object : DriveLister {
            override fun look() = DriveLook(if (plugged) listOf(DriveInfo("pen-1", "Pen drive", pen.path, "exFAT", 1_000_000_000, 500_000_000, true, "USB")) else emptyList())
            override fun fingerprint() = "$plugged"
        }
        val node = ComputerNode(data, scope, relay.url, openDrive = { choice, folder, drives, files -> DriveHosting(choice, folder, drives, files, lister, { EjectResult.SAFE_TO_UNPLUG }) }, directEngine = engine)
        closing += AutoCloseable { node.stopAndWait() }
        nodeDrive = { node.drive.value?.state?.value }
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        waitFor("the drive") { node.drive.value?.state?.value == DriveState.ONLINE }
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }
        val id = data.signer.identity().nodeId
        val token = OtherCloud(relay.url, id).signIn("owner", "correct horse battery").token
        way = DirectDevice(relay.url, id, caller, { emptyList() }, scope, quietMs = quietMs, pausesMs = pausesMs, client = signals).also { closing += it }
        return OtherCloud(relay.url, id, token, pollMs = 50, linked = way)
    }
    private fun path(value: String = "") = CanonicalStoragePath.parse(value)

    private class Large(override val name: String, override val size: Long, private val seed: Int = 7) : FileToSend {
        override fun open() = object : java.io.InputStream() {
            var at = 0L
            override fun read() = if (at >= size) -1 else byte(at++)
            override fun read(b: ByteArray, off: Int, len: Int): Int { if (at >= size) return -1; val n = minOf(len.toLong(), size - at).toInt(); for (i in 0 until n) b[off + i] = byte(at + i).toByte(); at += n; return n }
        }
        private fun byte(at: Long) = ((at * 31 + (at shr 9) * 17 + seed) and 0xff).toInt()
        fun hash() = open().use(::hashOf)
    }
    /** Counts and hashes what arrives. */
    private class Arriving(val each: (Long) -> Unit = {}) : OutputStream() {
        private val digest = MessageDigest.getInstance("SHA-256"); var count = 0L
        override fun write(b: Int) = write(byteArrayOf(b.toByte()))
        override fun write(b: ByteArray, off: Int, len: Int) { digest.update(b, off, len); count += len; each(count) }
        fun hash() = digest.digest().hex()
    }
    private fun File.fill(of: Large) = also { it.parentFile.mkdirs(); outputStream().use { out -> of.open().use { it.copyTo(out) } } }
    /** The relay next door would have sent the rest before there is a new link. A little for each piece, and never long in all. */
    private inner class Patience { private var left = 2_000; fun aLittle() { if (!way.ready && left-- > 0) Thread.sleep(5) } }
    private fun relayed() = data.traffic.totals().relay
    private fun problem(work: suspend () -> Unit) = assertFailsWith<OtherCloudProblem> { runBlocking { work() } }

    @Test fun `large files go both ways past the online service`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 70L * MB); File(pen, film.name).fill(film)
        val out = Arriving(); var told = 0L
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true) { assertTrue(it >= told); told = it }); assertEquals(film.hash(), out.hash()); assertEquals(film.size, told)
        assertEquals("sent.mp4", cloud.upload(Large("sent.mp4", 70L * MB, 9), path())); assertEquals(Large("", 70L * MB, 9).hash(), File(pen, "sent.mp4").inputStream().use(::hashOf))
        assertTrue(relayed() < MB, "the relay carried ${relayed()}"); assertEquals(1, wire.made.get())
        // Small, empty and oddly named ones too; the other computer lists each once.
        for ((name, size) in listOf("a" to 1L, "empty" to 0L, "Fotos & ünï %41+.txt" to 16_348L)) {
            assertEquals(name, cloud.upload(Large(name, size), path())); Arriving().let { assertEquals(size, cloud.download(path(name), size, it, true)); assertEquals(Large("", size).hash(), it.hash()) }
        }
        waitFor("Activity") { TransferManager.snapshot.value.active.isEmpty() }
        assertEquals(1, TransferManager.snapshot.value.items.count { it.filename == "film.mp4" }); assertEquals(1, TransferManager.snapshot.value.items.count { it.filename == "sent.mp4" })
        assertEquals(TransferStatus.COMPLETED, TransferManager.snapshot.value.items.first { it.filename == "sent.mp4" }.status)
        assertTrue(data.cache.toFile().walk().none { it.name.startsWith("upload_") })
    }

    /** On a busy computer the online service's first word can be there before the app goes on after asking for it. */
    @Test fun `a link is made at once when the online service answers sooner than expected`() = runBlocking {
        val hurried = object : OkHttpClient() { override fun newWebSocket(request: Request, listener: WebSocketListener) = super.newWebSocket(request, listener).also { Thread.sleep(500) } }
        val wire = Wire(); other({ wire }, { wire }, signals = hurried)
        assertTrue(way.wait(5_000, insist = true)); assertEquals(1, wire.made.get())
    }

    @Test fun `a link that breaks costs no byte and is used again`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 90L * MB); File(pen, film.name).fill(film)
        var cuts = 0; val patience = Patience()
        val out = Arriving {
            if (it > 20L * MB && cuts == 0 || it > 50L * MB && cuts == 1) { cuts++; wire.cut() }
            else if (cuts == 1 && it < 50L * MB) patience.aLittle()
        }
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true)); assertEquals(film.hash(), out.hash()); assertEquals(2, cuts)
        // After the second cut the relay may have sent the last part before a third link is asked for.
        assertTrue(wire.made.get() >= 2, "made ${wire.made}"); assertTrue(relayed() < 60L * MB, "the relay carried ${relayed()}")
        // Sending: the parts that were on their way are sent again.
        var cut = false
        cloud.upload(Large("sent.mp4", 80L * MB), path(), { sent, _ -> if (sent > 30L * MB && !cut) { cut = true; wire.cut() } })
        assertEquals(Large("", 80L * MB).hash(), File(pen, "sent.mp4").inputStream().use(::hashOf))
    }

    @Test fun `a link that takes no more is replaced before it says that it is over`() = runBlocking {
        // Its regular look at the link comes too late here to notice first.
        val wire = Wire().apply { saysLateMs = 3_000 }; val cloud = other({ wire }, { wire }, quietMs = 8_000); val film = Large("film.mp4", 60L * MB); File(pen, film.name).fill(film)
        // Cut with a piece on its way, so that there is one to confirm afterwards.
        var pieces = 0; val patience = Patience(); wire.toCaller = { _, _, binary -> if (binary && ++pieces == 400) wire.cut(); true }
        val out = Arriving { if (pieces >= 400) patience.aLittle() }
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true)); assertEquals(film.hash(), out.hash())
        assertEquals(2, wire.made.get()); assertTrue(relayed() < 30L * MB, "the relay carried ${relayed()}")
    }

    @Test fun `a new link that fails is asked for again while the relay sends the rest`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }, pausesMs = listOf(100)); val film = Large("film.mp4", 60L * MB); File(pen, film.name).fill(film)
        var cut = false; val patience = Patience()
        val out = Arriving { if (it > 10L * MB) { if (!cut) { cut = true; wire.refuses = true; wire.cut() } else { if (wire.refused.get() > 0) wire.refuses = false; patience.aLittle() } } }
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true)); assertEquals(film.hash(), out.hash())
        assertTrue(wire.made.get() > 2, "made ${wire.made}"); assertTrue(relayed() < 45L * MB, "the relay carried ${relayed()}")
    }

    @Test fun `silence is noticed, and the rest comes the other way`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 30L * MB); File(pen, film.name).fill(film)
        val out = Arriving { if (it > 10L * MB) wire.mute = true }
        val began = System.nanoTime()
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true)); assertEquals(film.hash(), out.hash())
        assertTrue(relayed() > 10L * MB); assertTrue(System.nanoTime() - began < 20_000_000_000)
    }

    @Test fun `a slow line is not a dead one`() = runBlocking {
        // 2 MB a second, and every word waits behind what was sent before it: longer than silence may last.
        val wire = Wire().apply { bytesASecond = 2_000_000 }; val cloud = other({ wire }, { wire }, quietMs = 400)
        cloud.upload(Large("sent.bin", 12L * MB), path()); assertEquals(1, wire.made.get()); assertTrue(relayed() < MB, "the relay carried ${relayed()}")
        assertEquals(Large("", 12L * MB).hash(), File(pen, "sent.bin").inputStream().use(::hashOf))
    }

    @Test fun `without a link small files take the other way and large ones say why`() = runBlocking {
        val wire = Wire().apply { refuses = true }; val cloud = other({ wire }, { wire }); File(pen, "a.txt").writeText("hello"); val film = Large("film.mp4", 65L * MB); File(pen, film.name).fill(film)
        assertEquals(5L, cloud.download(path("a.txt"), 5, Arriving(), true)); assertEquals("b.txt", cloud.upload(Large("b.txt", 7L * MB), path()))
        assertEquals(1, wire.made.get(), "not tried again for every file")
        problem { cloud.download(path(film.name), film.size, Arriving(), true) }.let { assertEquals(Kind.NEEDS_DIRECT to "NOT_CONNECTED", it.kind to it.code) }
        problem { cloud.upload(Large("c.mp4", 65L * MB), path()) }.let { assertEquals(Kind.NEEDS_DIRECT, it.kind) }
        assertEquals(setOf("a.txt", "b.txt", "film.mp4"), pen.list()!!.filterNot { it.startsWith(".") }.toSet())
        // It works again: a large file asks for a link at once.
        wire.refuses = false; assertEquals(film.size, cloud.download(path(film.name), film.size, Arriving(), true)); assertTrue(relayed() < 20L * MB)
    }

    @Test fun `a large file says what is really wrong and gets over a link that died unnoticed`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 65L * MB); File(pen, film.name).fill(film)
        // After sleep or in another network, the link still looks fine.
        assertTrue(way.wait(5_000)); wire.mute = true; wire.whenEnded = { wire.mute = false }
        assertEquals(film.size, cloud.download(path(film.name), film.size, Arriving(), true)); assertEquals(2, wire.made.get()); assertTrue(relayed() < MB)
        plugged = false; waitFor("the drive to be gone") { nodeDrive() != DriveState.ONLINE }
        problem { cloud.download(path(film.name), film.size, Arriving(), true) }.let { assertEquals(Kind.DRIVE_UNPLUGGED, it.kind, it.code) }
    }

    @Test fun `an older app sends straight and takes small files the other way`() = runBlocking {
        val wire = Wire().apply { toCaller = { _, bytes, binary -> binary || "handshake_ack" !in String(bytes) } }; val cloud = other({ wire }, { wire })
        assertEquals("a.bin", cloud.upload(Large("a.bin", 6L * MB), path())); assertEquals(0L, wire.toHost.get())
        assertEquals(6L * MB, cloud.download(path("a.bin"), 6L * MB, Arriving(), true)); assertTrue(wire.fromHost.get() > 6L * MB)
        problem { cloud.upload(Large("c.mp4", 65L * MB), path()) }.let { assertEquals(Kind.NEEDS_DIRECT to "OLD_APP", it.kind to it.code) }
    }

    @Test fun `what is wrong is never taken for whole`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 20L * MB); File(pen, film.name).fill(film)
        var seen = 0
        wire.toCaller = { _, bytes, binary -> if (binary && ++seen == 100) bytes[bytes.size - 1] = (bytes[bytes.size - 1] + 1).toByte(); true }
        problem { cloud.download(path(film.name), film.size, Arriving(), true) }.let { assertEquals(Kind.INCOMPLETE to "DIRECT_HASH", it.kind to it.code) }
        wire.toCaller = { _, _, _ -> true }
        // Another file under the same name when the link breaks.
        var changed = false
        problem { cloud.download(path(film.name), film.size, Arriving { if (it > 5L * MB && !changed) { changed = true; File(pen, film.name).fill(Large("", 20L * MB, 3)); File(pen, film.name).setLastModified(1_000_000_000_000); wire.cut() } }, true) }
            .let { assertEquals(Kind.INCOMPLETE to "FILE_CHANGED", it.kind to it.code) }
        problem { cloud.download(path("nothing.txt"), 5, Arriving(), true) }.let { assertEquals(Kind.GONE, it.kind) }
    }

    @Test fun `a stop at either end is a stop`() = runBlocking {
        val wire = Wire(); val cloud = other({ wire }, { wire }); val film = Large("film.mp4", 80L * MB); File(pen, film.name).fill(film)
        fun there() = TransferManager.snapshot.value.items.first { it.source == TransferSource.HOST_WEBRTC && it.filename == film.name && !it.status.terminal }
        problem { cloud.download(path(film.name), film.size, Arriving { if (it > 10L * MB) runCatching { TransferManager.requestCancellation(there().id) } }, true) }.let { assertEquals(Kind.STOPPED_THERE, it.kind) }
        assertTrue(relayed() < MB)
        val out = Arriving { Thread.sleep(1) }; val taking = launch(Dispatchers.Default) { cloud.download(path(film.name), film.size, out, true) }
        waitFor("some of it") { out.count > 2L * MB }; taking.cancelAndJoin()
        waitFor("the other end to stop") { TransferManager.snapshot.value.active.isEmpty() }
        val sending = launch(Dispatchers.Default) { cloud.upload(Large("sent.mp4", 80L * MB), path(), { sent, _ -> if (sent > 10L * MB) Thread.sleep(20) }) }
        waitFor("some of it") { wire.toHost.get() > 15L * MB }; sending.cancelAndJoin()
        waitFor("the other end to stop") { TransferManager.snapshot.value.active.isEmpty() }; assertTrue(!File(pen, "sent.mp4").exists())
        // Nothing of the parts that were on their way stays there; it would refuse more after a few.
        waitFor("the parts to be dropped") { data.cache.toFile().walk().none { it.name.startsWith("upload_") } }
    }

    @Test fun `only parts of uploads are taken, and only with a sign-in`() = runBlocking {
        val wire = Wire(); other({ wire }, { wire }); assertTrue(way.wait(5_000))
        assertEquals(400, way.put("/api/mkdir", "path=/&name=x", emptyMap(), ByteArray(3)).first); assertEquals(400, way.put("/api/uploads/v1/${"a".repeat(64)}/chunk/../../../../mkdir", "", emptyMap(), ByteArray(3)).first)
        assertEquals(400, way.put("/api/uploads/v1/${"a".repeat(64)}/chunk", "chunkIndex=0", emptyMap(), ByteArray(5 * MB + 1)).first)
        assertEquals(401, way.put("/api/uploads/v1/${"a".repeat(64)}/chunk", "chunkIndex=0", emptyMap(), ByteArray(3)).first); assertEquals(401, way.get("/api/files", "path=", emptyMap()).status)
        assertTrue(pen.list()!!.none { it == "x" }); assertTrue(TransferManager.snapshot.value.items.isEmpty())
    }

    /** With the real library at both ends. A VPN on this computer can keep it from reaching itself. */
    @Test fun `two computers connect`() = runBlocking {
        val caller = checkNotNull(ComputerDirectEngine.orNull()); val cloud = other({ ComputerDirectEngine.orNull() }, { caller }, quietMs = 8_000)
        closing.add(closing.size - 1, AutoCloseable { DirectDevice.afterClosing { caller.close() } })
        val film = Large("film.mp4", 100L * MB); File(pen, film.name).fill(film)
        val out = Arriving(); var began = System.nanoTime()
        fun speed(what: String) { println("$what: %.0f MB/s".format(film.size / 1e6 / ((System.nanoTime() - began) / 1e9))); began = System.nanoTime() }
        assertEquals(film.size, cloud.download(path(film.name), film.size, out, true)); speed("saving"); assertEquals(film.hash(), out.hash()); began = System.nanoTime()
        cloud.upload(Large("sent.mp4", film.size, 9), path()); speed("sending"); assertEquals(Large("", film.size, 9).hash(), File(pen, "sent.mp4").inputStream().use(::hashOf))
        val log = DebugEventLogger.events.value.filter { "DIRECT" in it }.takeLast(12).joinToString("\n")
        assertTrue(relayed() < MB, "the relay carried ${relayed()}\n$log"); assertTrue(data.traffic.totals().direct > 2 * film.size - MB)
    }

    private companion object { const val MB = 1024 * 1024 }
}
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
private fun hashOf(input: java.io.InputStream): String { val digest = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(1 shl 16); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }; return digest.digest().hex() }
