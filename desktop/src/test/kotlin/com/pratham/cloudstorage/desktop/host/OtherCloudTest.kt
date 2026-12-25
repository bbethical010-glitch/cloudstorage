package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.FileToSend
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.OtherCloud
import com.pratham.cloudstorage.OtherCloudProblem
import com.pratham.cloudstorage.OtherCloudProblem.Kind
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
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The phone app's way into another device ([OtherCloud]), all the way: the real relay, the tunnel and a computer's cloud. */
class OtherCloudTest {
    @get:Rule val temporary = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pen by lazy { temporary.newFolder("PEN").canonicalFile }
    private val closing = mutableListOf<AutoCloseable>()
    @After fun tidy() { closing.asReversed().forEach { it.close() }; scope.cancel() }

    private val lister = object : DriveLister {
        override fun look() = DriveLook(if (pen.isDirectory) listOf(DriveInfo("pen-1", "Pen drive", pen.path, "exFAT", 1_000_000_000, 500_000_000, true, "USB")) else emptyList())
        override fun fingerprint() = pen.isDirectory.toString()
    }
    private lateinit var relay: LocalRelay
    private lateinit var data: ComputerData
    private lateinit var node: ComputerNode
    private val id get() = data.signer.identity().nodeId

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.nanoTime() + 30_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited for $what" }; Thread.sleep(20) }
    }

    private fun online() {
        relay = LocalRelay(temporary.root).also { closing += it }
        data = ComputerData.open(temporary.root.toPath().resolve("Enablit")) { TestSecret() }.also { closing += it }
        NodeSecurity.establishLocalOwner(data.accounts, "owner", PASSWORD)
        node = ComputerNode(data, scope, relay.url, openDrive = { choice, folder, drives, files -> DriveHosting(choice, folder, drives, files, lister, { EjectResult.SAFE_TO_UNPLUG }) })
            .also { closing += AutoCloseable { it.stopAndWait() } }
        runBlocking { node.choose(DriveChoice("pen-1", "", "Pen drive")) }
        waitFor("the drive") { node.drive.value?.state?.value == DriveState.ONLINE }
        runBlocking { node.start() }
        waitFor("the internet") { node.state.value.tunnel == TunnelStatus.Connected }
    }

    private fun cloud(token: String? = null) = OtherCloud(relay.url, id, token, patienceMs = 0, pollMs = 50)
    private fun signedIn() = cloud(cloud().signIn("owner", PASSWORD).token)
    private fun path(value: String = "") = CanonicalStoragePath.parse(value)
    private fun problem(work: () -> Unit) = assertFailsWith<OtherCloudProblem> { work() }.kind
    private fun file(called: String, bytes: ByteArray) = object : FileToSend { override val name = called; override fun open() = bytes.inputStream() }

    @Test fun signsInAndLooksAround() {
        File(pen, "Photos/Älter & neuer").mkdirs(); File(pen, "Photos/beach 1.txt").writeText("sun and sea")
        val many = File(pen, "Many").apply { mkdirs() }
        repeat(1_203) { File(many, "note %04d.txt".format(it)).createNewFile() }
        online()
        assertTrue(cloud().online())
        assertEquals(Kind.WRONG_SIGN_IN, problem { cloud().signIn("owner", "not it at all") })
        assertEquals(Kind.SIGN_IN_AGAIN, problem { cloud("made-up").list(path()) })
        val given = cloud().signIn("owner", PASSWORD)
        assertEquals("owner", given.username); assertTrue("UPLOAD" in given.permissions); assertTrue(given.expiresAt > System.currentTimeMillis())
        val other = cloud(given.token)
        assertEquals(setOf("Photos", "Many"), other.list(path()).map { it.name }.toSet())
        val photos = other.list(path("Photos"))
        assertEquals(mapOf("Älter & neuer" to true, "beach 1.txt" to false), photos.associate { it.name to it.directory })
        photos.first { !it.directory }.let { assertEquals("Photos/beach 1.txt" to 11L, it.path to it.size); assertTrue(it.modified > 0) }
        // More than two pages, all of them.
        assertEquals(1_203, other.list(path("Many")).map { it.path }.toSet().size)
        assertEquals("note 0007.txt", other.find(path("Many"), "NOTE 0007.txt")?.name)
        assertEquals(Kind.GONE, problem { other.list(path("Nowhere")) })
        assertTrue(other.drive()!!.makesPictures)
        assertNull(runBlocking { other.picture("Photos/beach 1.txt", 160) })
        assertEquals("sun", String(runBlocking { other.beginning("Photos/beach 1.txt", 11, 3) }))
        assertEquals("sun and sea", String(runBlocking { other.beginning("Photos/beach 1.txt", 11, 5_000) }))
        assertEquals(0, runBlocking { other.beginning("Many/note 0000.txt", 0, 100) }.size)
        other.signOut()
        assertEquals(Kind.SIGN_IN_AGAIN, problem { other.list(path()) })
    }

    @Test fun filesTravelBothWays() = runBlocking {
        File(pen, "Movies").mkdirs()
        online()
        val other = signedIn()
        // Three pieces, far above what the relay may keep in memory for one request.
        val film = ByteArray(12_000_000) { (it * 31 + it / 7).toByte() }
        val seen = mutableListOf<Long>()
        assertEquals("my film.mp4", other.upload(file("my film.mp4", film), path("Movies"), { sent, total -> assertEquals(film.size.toLong(), total); seen += sent }))
        assertContentEquals(film, File(pen, "Movies/my film.mp4").readBytes())
        assertEquals(seen.sorted(), seen); assertEquals(film.size.toLong(), seen.last())
        // Nothing is ever replaced.
        assertEquals("my film (1).mp4", other.upload(file("my film.mp4", byteArrayOf(1)), path("Movies")))
        assertContentEquals(film, File(pen, "Movies/my film.mp4").readBytes())
        assertEquals("empty", other.upload(file("empty", ByteArray(0)), path()))
        assertEquals(0L, File(pen, "empty").length())

        for (counted in listOf(true, false)) {
            val back = ByteArrayOutputStream()
            var told = 0L
            assertEquals(film.size.toLong(), other.download(path("Movies/my film.mp4"), film.size.toLong(), back, counted) { told = it })
            assertContentEquals(film, back.toByteArray()); assertEquals(film.size.toLong(), told)
        }
        assertEquals(0L, other.download(path("empty"), 0, ByteArrayOutputStream(), true))
        assertEquals(Kind.GONE, assertFailsWith<OtherCloudProblem> { other.download(path("Movies/other.mp4"), 5, ByteArrayOutputStream(), true) }.kind)
        val full = object : OutputStream() { override fun write(b: Int) = throw IOException("full"); override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("full") }
        assertEquals(Kind.NOT_SAVED_HERE, assertFailsWith<OtherCloudProblem> { other.download(path("Movies/my film.mp4"), film.size.toLong(), full, true) }.kind)
        // Grown since it was listed: still whole.
        File(pen, "empty").writeText("no longer")
        assertEquals(9L, other.download(path("empty"), 0, ByteArrayOutputStream(), false))
    }

    @Test fun aStoppedUploadLeavesNothing() = runBlocking {
        File(pen, "Movies").mkdirs()
        online()
        val other = signedIn()
        val begun = kotlinx.coroutines.CompletableDeferred<Unit>()
        val sending = launch(Dispatchers.Default) { other.upload(file("long.mp4", ByteArray(30_000_000)), path("Movies"), { sent, _ -> if (sent > 0) begun.complete(Unit) }) }
        begun.await(); sending.cancelAndJoin()
        assertTrue(sending.isCancelled)
        assertEquals(emptyList(), File(pen, "Movies").list()!!.toList())
        // The same file can be sent again, whole.
        assertEquals("long.mp4", other.upload(file("long.mp4", ByteArray(6_000_000)), path("Movies")))
        assertEquals(6_000_000L, File(pen, "Movies/long.mp4").length())
        val stopped = launch(Dispatchers.Default) { other.download(path("Movies/long.mp4"), 6_000_000, object : OutputStream() { override fun write(b: Int) = Unit; override fun write(b: ByteArray, off: Int, len: Int) = Thread.sleep(20) }, true) }
        kotlinx.coroutines.delay(200); stopped.cancelAndJoin()
        assertEquals(1, other.list(path("Movies")).size)
    }

    @Test fun foldersNamesMovesAndTheBin() {
        File(pen, "A/Inside").mkdirs(); File(pen, "B").mkdirs(); File(pen, "A/x.txt").writeText("x"); File(pen, "B/x.txt").writeText("other")
        online()
        val other = signedIn()
        other.createFolder(path("A"), "New one"); assertTrue(File(pen, "A/New one").isDirectory)
        assertEquals(Kind.NAME_TAKEN, problem { other.createFolder(path("A"), "new ONE") })
        other.rename(path("A"), "New one", "Trips & more"); assertTrue(File(pen, "A/Trips & more").isDirectory); assertFalse(File(pen, "A/New one").exists())
        assertEquals(Kind.NAME_TAKEN, problem { other.rename(path("A"), "x.txt", "Inside") })
        assertEquals(Kind.GONE, problem { other.rename(path("A"), "gone.txt", "here.txt") })

        assertEquals(Kind.NAME_TAKEN, problem { other.move(path("A/x.txt"), path("B")) }); assertEquals("other", File(pen, "B/x.txt").readText())
        assertEquals(Kind.INTO_ITSELF, problem { other.move(path("A"), path("A/Inside")) })
        other.move(path("A/x.txt"), path("A/Inside")); assertEquals("x", File(pen, "A/Inside/x.txt").readText()); assertFalse(File(pen, "A/x.txt").exists())
        other.move(path("A/Inside"), path()); assertEquals("x", File(pen, "Inside/x.txt").readText())

        other.delete(path("Inside")); assertFalse(File(pen, "Inside").exists())
        assertEquals(Kind.GONE, problem { other.delete(path("Inside")) })
        assertEquals(setOf("A", "B"), other.list(path()).map { it.name }.toSet())
    }

    /** The other device decides: someone who may only look gets a plain no, and nothing happens. */
    @Test fun someoneWhoMayOnlyLookChangesNothing() {
        File(pen, "A").mkdirs(); File(pen, "A/x.txt").writeText("x")
        online()
        NodeSecurity.createProfile(data.accounts, "guest", "VIEWER", "guest password 1")
        val signIn = cloud().signIn("guest", "guest password 1")
        assertFalse("DELETE" in signIn.permissions || "UPLOAD" in signIn.permissions)
        val other = cloud(signIn.token)
        assertEquals(listOf("A"), other.list(path()).map { it.name })
        assertEquals(Kind.NOT_ALLOWED, problem { other.createFolder(path(), "Mine") })
        assertEquals(Kind.NOT_ALLOWED, problem { other.rename(path("A"), "x.txt", "y.txt") })
        assertEquals(Kind.NOT_ALLOWED, problem { other.delete(path("A/x.txt")) })
        assertEquals(Kind.NOT_ALLOWED, problem { other.move(path("A/x.txt"), path()) })
        assertEquals(Kind.NOT_ALLOWED, problem { runBlocking { other.upload(file("z.txt", byteArrayOf(1)), path()) } })
        assertEquals(listOf("A"), pen.list()!!.filterNot { it.startsWith(".") }); assertEquals("x", File(pen, "A/x.txt").readText())
    }

    @Test fun itSaysWhatIsMissing() {
        File(pen, "A").mkdirs()
        online()
        val other = signedIn()
        val away = File(temporary.root, "taken out")
        assertTrue(pen.renameTo(away)); waitFor("the drive to be missed") { node.drive.value?.state?.value == DriveState.UNPLUGGED }
        assertEquals(Kind.DRIVE_UNPLUGGED, problem { other.list(path()) })
        assertTrue(away.renameTo(pen)); waitFor("the drive to come back") { node.drive.value?.state?.value == DriveState.ONLINE }
        assertEquals(1, other.list(path()).size)

        runBlocking { node.stop() }
        waitFor("the computer to be offline") { !cloud().online() }
        assertEquals(Kind.OFF, problem { other.list(path()) }); assertEquals(Kind.OFF, problem { cloud().signIn("owner", PASSWORD) })
        runBlocking { node.start() }; waitFor("the internet again") { cloud().online() }
        assertEquals(1, other.list(path()).size)
        relay.close()
        // A connection that is still open from before can break first; that says the service is gone, which is as true.
        waitFor("nobody to be there") { problem { other.list(path()) }.also { assertTrue(it == Kind.NO_INTERNET || it == Kind.SERVICE_DOWN, "$it") } == Kind.NO_INTERNET }
    }

    /** Half a film must never look like a film. */
    @Test fun aFileCutOffOnTheWayIsNotTakenForWhole() = runBlocking {
        val film = ByteArray(40_000_000) { it.toByte() }
        File(pen, "film.mp4").writeBytes(film)
        online()
        val other = signedIn()
        var arrived = 0L
        val slow = object : OutputStream() { override fun write(b: Int) = Unit; override fun write(b: ByteArray, off: Int, len: Int) { arrived += len; if (arrived > 1_000_000) Thread.sleep(5) } }
        val stopping = launch(Dispatchers.IO) { while (arrived < 1_000_000) kotlinx.coroutines.delay(5); node.stop() }
        val kind = assertFailsWith<OtherCloudProblem> { other.download(path("film.mp4"), film.size.toLong(), slow, true) }.kind
        stopping.join()
        assertTrue(kind == Kind.INCOMPLETE || kind == Kind.OFF, "$kind"); assertTrue(arrived < film.size)
    }

    private companion object { const val PASSWORD = "a long enough password 1" }
}
