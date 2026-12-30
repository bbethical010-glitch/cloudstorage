package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.VaultPermission
import com.pratham.cloudstorage.VaultRole
import com.google.gson.JsonParser
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.desktop.ControlService
import com.pratham.cloudstorage.desktop.host.NewVersion
import com.pratham.cloudstorage.desktop.host.Version
import com.pratham.cloudstorage.desktop.LocalRelay
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.secrets.KeyUnavailable
import com.pratham.cloudstorage.desktop.secrets.OwnerAnswer
import com.pratham.cloudstorage.desktop.secrets.SecretSlot
import com.pratham.cloudstorage.desktop.secrets.TestSecret
import kotlinx.coroutines.asCoroutineDispatcher
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import javax.imageio.ImageIO
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a person does in the window, against the real cloud and the real relay; a folder stands in for the drive. */
class AppModelTest {
    @get:Rule val temporary = TemporaryFolder()
    private val ui = Executors.newSingleThreadExecutor()
    private val closing = mutableListOf<() -> Unit>()
    private val stick get() = File(temporary.root, "practice/drives/Stick")
    private val away get() = File(temporary.root, "in a pocket")
    @Volatile private var network = true
    /** How much later it is for the check-ins. */
    @Volatile private var later = 0L
    @Volatile private var looking = false; @Volatile private var shown = true; private val told = java.util.concurrent.CopyOnWriteArrayList<String>()
    /** What the system says when it is asked whether the owner sits here, and how often it was. */
    @Volatile private var owner: () -> OwnerAnswer = { OwnerAnswer.YES }; @Volatile private var asked = 0
    private var copied: String? = null; private var hidden = 0; private var ended = 0
    private val window = object : WindowSide {
        override val canHide = true
        override fun pickFiles(done: (List<Path>) -> Unit) = done(emptyList())
        override fun pickFolder(done: (Path?) -> Unit) = done(null)
        override fun copy(text: String) { copied = text }
        override val inFront get() = looking
        override val onScreen get() = shown
        override fun tell(title: String, line: String) { told += title }
        override fun hide() { hidden++ }
        override fun end() { ended++ }
    }

    @Before fun fresh() = AuditLogger.forget()
    @After fun tidy() { closing.asReversed().forEach { it() }; ui.shutdown(); AuditLogger.forget() }

    /** Quit and opened again, the history is still there; removed from this computer, it isn't. */
    @Test fun `who did what is known after a restart until Enablit is removed`() {
        val where = relay(); val first = model(where); first.setUp(); first.goOn()
        val film = File(temporary.root, "Film.mp4").apply { writeText("film") }
        first.on { addFiles(listOf(film.toPath())) }; first.waitFor("the line") { happened.any { it.text == "You added Film.mp4" } }
        closing.removeAt(closing.lastIndex)(); AuditLogger.forget()
        val again = model(where); again.waitFor("the line from before") { happened.any { it.text == "You added Film.mp4" } }
        again.on { removeData() }; again.waitFor("nothing") { phase == Phase.SETUP && happened.isEmpty() }
        assertFalse(File(temporary.root, "practice").walk().any { it.name == "history-v1.jsonl" })
    }

    private fun relay() = LocalRelay(temporary.root).also { closing += it::close }.url
    private fun model(relay: String, secret: SecretSlot? = null, ejector: EjectResult = EjectResult.SAFE_TO_UNPLUG, alone: Long = 60_000, control: String? = null, version: String = "from source", atLogin: Boolean = false): AppModel {
        stick.mkdirs().let { File(stick, "Photos").mkdirs(); File(stick, "Photos/beach.jpg").writeText("sun"); File(stick, "note.txt").writeText("hello") }
        val usual = AppMode.practice(File(temporary.root, "practice"), relay)
        val mode = AppMode(true, usual.folder, secret?.let { { _: Path -> it } } ?: usual.key, relay, usual.drives, { ejector }, null, control, usual.devicesKey, usual.downloads, { asked++; owner() })
        return AppModel(mode, window, ui.asCoroutineDispatcher(), { network }, readMs = 0, awakeMs = 50, aloneMs = alone, times = TellTimes(longMs = 0, quietMs = 200, goneMs = 300), checkMs = 100, version = version, clock = { System.currentTimeMillis() + later }).also { closing += it::shutDown; it.on { open(atLogin) } }
    }
    private fun <T> AppModel.on(work: AppModel.() -> T): T = ui.submit<T> { work() }.get()
    private fun AppModel.waitFor(what: String, seconds: Long = 40, done: View.() -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!on { view.done() }) { check(System.nanoTime() < until) { "Waited $seconds s for $what; phase ${view.phase}, stage ${view.stage}, face ${view.face}, ask ${view.ask}, toast ${view.toast}. The log ends:\n${DebugEventLogger.events.value.takeLast(12).joinToString("\n")}" }; Thread.sleep(25) }
    }
    private fun AppModel.setUp(under18: Boolean = false) {
        waitFor("the welcome") { phase == Phase.SETUP }; on { begin(); assertEquals(SetupStep.AGE, view.step); answerAge(under18) }
        if (under18) { waitFor("the parent's part") { step == SetupStep.PARENT && !working }; on { parentAgrees() } }
        waitFor("the answer") { step == SetupStep.DRIVE && !working }
        waitFor("the drive") { found.isNotEmpty() }; on { useDrive() }
        waitFor("the name") { step == SetupStep.ACCOUNT }; on { setUp("Maya", PASSWORD) }
        waitFor("the start screen") { phase == Phase.OFF }
    }
    private fun AppModel.goOn() { on { turnOn(); assertEquals(Stage.Waking(0), view.stage) }; waitFor("the cloud") { phase == Phase.ON } }

    /** As the page at the relay does it, saying where it comes from. */
    private fun signIn(link: String, name: String, password: String): Int {
        val base = link.substringBefore("/node/")
        return http.send(HttpRequest.newBuilder(URI("$base/api/auth/login")).timeout(Duration.ofSeconds(60)).header("Origin", base).header("X-Node-Id", link.substringAfter("/node/")).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("""{"username":"$name","password":"$password"}""")).build(), HttpResponse.BodyHandlers.ofString()).statusCode()
    }
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()

    @Test fun `from plugging in to sharing, unplugging and off again`() {
        val app = model(relay()); app.setUp()
        assertEquals(Stage.Ready, app.view.stage)
        app.goOn()
        assertTrue(app.view.showMissions); assertEquals(listOf("Photos"), app.view.homeFolders.orNull?.map { it.name }); assertEquals("maya", app.view.owner)
        app.waitFor("the number of files") { counts("Photos") == 1 }

        // The phone opens the link while its code is on the screen.
        val link = app.view.link!!; app.on { ask(Ask.FirstCode) }
        assertEquals(200, signIn(link, "maya", PASSWORD))
        app.waitFor("the phone") { ask == Ask.PhoneIsIn && Mission.OPEN in missions }

        // Files.
        app.on { go(Page.FILES) }; app.waitFor("the files") { files.orNull?.files?.map { it.name } == listOf("Photos", "note.txt") }
        app.on { makeFolder("Work") }; app.waitFor("the new folder") { files.orNull?.files.orEmpty().any { it.name == "Work" } }; assertTrue(File(stick, "Work").isDirectory)
        app.on { ask(Ask.NewFolder); makeFolder("Work") }; app.waitFor("no second one") { askProblem != null }; app.on { ask(null) }
        val note = app.view.files.orNull!!.files.first { it.name == "note.txt" }
        app.on { rename(note, "letter.txt") }; app.waitFor("the new name") { files.orNull?.files.orEmpty().any { it.name == "letter.txt" } }
        val film = File(temporary.root, "Film.mp4").apply { writeBytes(ByteArray(300_000) { it.toByte() }) }; val trip = File(temporary.root, "Trip").apply { File(this, "Day 1").mkdirs(); File(this, "Day 1/a.txt").writeText("a") }
        app.on { addFiles(listOf(film.toPath(), trip.toPath())) }
        app.waitFor("the added files") { files.orNull?.files.orEmpty().map { it.name }.containsAll(listOf("Film.mp4", "Trip")) && Mission.SEND in missions }
        // A folder is listed before what is in it has arrived.
        app.waitFor("what is in the folder") { File(stick, "Trip/Day 1/a.txt").isFile && moving.none { it.id == Adding.ID } }
        assertTrue(film.readBytes().contentEquals(File(stick, "Film.mp4").readBytes())); assertEquals("a", File(stick, "Trip/Day 1/a.txt").readText())
        app.waitFor("one line for both") { happened.count { it.text == "You added 2 files" } == 1 }; assertTrue(app.view.moving.none { it.id == Adding.ID })
        app.on { addFiles(listOf(film.toPath())) }; app.waitFor("both") { files.orNull?.files.orEmpty().any { it.name == "Film (2).mp4" } }; assertEquals(300_000, File(stick, "Film.mp4").length())
        app.waitFor("the search") { counts("Trip") == 1 }
        app.on { search("bea") }; app.waitFor("what was looked for") { files.orNull?.files?.map { it.path } == listOf("Photos/beach.jpg") }
        app.on { filter(Kind.PHOTOS); search("") }; app.waitFor("the photos") { files.orNull?.files?.map { it.name } == listOf("beach.jpg") }

        // The Bin, and back.
        app.on { openFolder("Photos") }; app.waitFor("the folder") { files.orNull?.files?.size == 1 }
        app.on { toBin(view.files.orNull!!.files.single()) }; app.waitFor("the empty folder") { files.orNull?.files?.isEmpty() == true }
        app.on { go(Page.BIN) }; app.waitFor("the Bin") { bin.orNull?.singleOrNull()?.from == "Photos" }
        app.on { putBack(view.bin.orNull!!.single()) }; app.waitFor("it to be back") { bin.orNull?.isEmpty() == true }; assertEquals("sun", File(stick, "Photos/beach.jpg").readText())

        // A link to one file, that opens far away and stops.
        app.on { go(Page.SHARING); share(note.copy(name = "letter.txt", path = "letter.txt"), 24) }; app.waitFor("the link") { shared.orNull?.size == 1 || toast?.text?.startsWith("Link copied") == true }
        assertTrue(assertNotNull(copied).startsWith(link.substringBefore("/node/")), copied)
        app.on { go(Page.SHARING) }; app.waitFor("the list of links") { shared.orNull?.size == 1 }; app.on { stopSharing(view.shared.orNull!!.single()) }; app.waitFor("no links") { shared.orNull?.isEmpty() == true }

        // Someone else.
        app.on { ask(Ask.Invite); invite("maya", 0) }; app.waitFor("no second Maya") { askProblem != null }
        app.on { invite("Priya", 1) }; app.waitFor("the invitation") { ask is Ask.Invited }
        val invited = app.view.ask as Ask.Invited
        app.waitFor("Priya in the list") { people.any { it.name == "Priya" && !it.signedIn && it.right == 1 } }
        assertEquals(200, signIn(link, "Priya", invited.password)); app.waitFor("Priya to be in") { people.single { !it.you }.signedIn }
        app.on { changeRight(view.people.single { !it.you }, 0) }; app.waitFor("less") { people.single { !it.you }.right == 0 }
        app.on { removePerson(view.people.single { !it.you }) }; app.waitFor("Priya to be gone") { people.size == 1 }; assertEquals(401, signIn(link, "Priya", invited.password))

        // Pulled out, and back.
        app.on { go(Page.HOME) }; Files.move(stick.toPath(), away.toPath()); app.waitFor("the drive to be missed") { face == Face.DRIVE_AWAY && !driveHere }
        Files.move(away.toPath(), stick.toPath()); app.waitFor("it to be back") { face == Face.ON && driveHere }
        // Safely removed: it can be unplugged, and off it says the same.
        app.on { removeDrive() }; app.waitFor("it to be let go") { face == Face.REMOVED }
        app.on { turnOff() }; assertEquals(Phase.OFF to Stage.DriveRemoved, app.view.phase to app.view.stage)
        Files.move(stick.toPath(), away.toPath()); Thread.sleep(3_000); assertEquals(Stage.DriveRemoved, app.view.stage); Files.move(away.toPath(), stick.toPath()); app.waitFor("rest") { stage == Stage.Resting }
        assertFalse(app.view.phase == Phase.ON) // Coming back never turns on what was turned off.
        app.goOn(); assertEquals(link, app.view.link)
    }

    @Test fun `files are found, sorted, moved, chosen and looked at`() {
        val app = model(relay())
        fun put(name: String, ago: Long, bytes: ByteArray) = File(stick, name).apply { parentFile.mkdirs(); writeBytes(bytes); setLastModified(System.currentTimeMillis() - ago * 86_400_000) }
        val photo = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(900, 600, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        put("note.txt", 3, "hello".toByteArray()); put("Photos/beach.jpg", 9, "not a photo".toByteArray()); put("Photos/lake.png", 1, photo); put("Work/Tax.pdf", 5, aPdf(2)); put("big.bin", 20, ByteArray(700_000)); put("Photos/._lake.png", 0, ByteArray(9))
        fun sample(kind: String) = java.util.Base64.getMimeDecoder().decode(AppModelTest::class.java.getResource("/check.$kind.txt")!!.readText())
        put("New/photo.HEIC", 1, sample("heic")); put("New/film.mp4", 2, sample("mp4")); put("New/song.m4a", 3, sample("m4a")); put("New/letter.docx", 4, aLetter("Dear Asha")); put("New/old.doc", 5, ByteArray(9))
        app.setUp(); app.goOn(); app.on { go(Page.FILES); openFolder("New") }; app.waitFor("the new kinds") { files.orNull?.files?.size == 5 }
        app.on { open(view.files.orNull!!.files.first { it.name == "photo.HEIC" }, view.files.orNull!!.files, null) }
        (app.view.ask as Ask.Show).files.let { all ->
            assertEquals(setOf("photo.HEIC", "film.mp4", "song.m4a", "letter.docx"), all.map { it.name }.toSet())
            fun shown(name: String) = runBlocking { app.look(all.first { it.name == name }, null) }
            assertTrue(assertIs<Shown.Photo>(shown("photo.HEIC")).picture.width > 0); assertEquals(listOf("Dear Asha"), assertIs<Shown.Text>(shown("letter.docx")).lines.filter { it.isNotBlank() })
            assertIs<Shown.Film>(shown("film.mp4")).player.use { assertTrue(it.facts.picture && it.facts.sound) }; assertIs<Shown.Film>(shown("song.m4a")).player.use { assertTrue(!it.facts.picture && it.facts.sound) }
        }
        app.on { ask(null); go(Page.FILES); openFolder("") }; File(stick, "New").deleteRecursively()
        fun names() = app.on { view.files.orNull?.files?.map { it.name } }
        fun file(name: String) = app.on { view.files.orNull!!.files.first { it.name == name } }
        fun View.shows(vararg names: String) = files.orNull?.files?.map { it.name } == names.toList()

        app.waitFor("by name") { shows("Photos", "Work", "big.bin", "note.txt") }
        app.on { sortBy(ListOrder.NEWEST) }; app.waitFor("the newest") { shows("Photos", "Work", "note.txt", "big.bin") || shows("Work", "Photos", "note.txt", "big.bin") }
        app.on { sortBy(ListOrder.LARGEST) }; app.waitFor("the largest") { files.orNull?.files?.filter { !it.isFolder }?.map { it.name } == listOf("big.bin", "note.txt") }
        app.waitFor("the search") { counts("Photos") != null }
        app.on { filter(Kind.RECENT) }; app.waitFor("recent files, none that are hidden") { shows("lake.png", "note.txt", "Tax.pdf", "beach.jpg", "big.bin") }
        app.on { search("ta") }; app.waitFor("the one looked for") { shows("Tax.pdf") }; app.on { search("") }; app.waitFor("all") { files.orNull?.files?.size == 5 }

        // Looked at, one after the other; what this window can't show opens elsewhere.
        val seen = app.on { open(view.files.orNull!!.files[0], view.files.orNull!!.files, null); view.ask as Ask.Show }; assertEquals(listOf("lake.png", "note.txt", "Tax.pdf", "beach.jpg"), seen.files.map { it.name })
        fun look(name: String) = runBlocking { app.look(seen.files.first { it.name == name }, null) }
        assertEquals(900, assertIs<Shown.Photo>(look("lake.png")).picture.width); assertEquals(listOf("hello"), assertIs<Shown.Text>(look("note.txt")).lines)
        assertIs<Shown.Pages>(look("Tax.pdf")).pdf.use { assertEquals(2, it.count); assertTrue(assertNotNull(it.page(1, 400)).width in 398..402); it.close(); assertNull(it.page(0, 400)) }
        assertFalse("beach" in assertIs<Shown.Not>(look("beach.jpg")).problem.let { it.title + it.code })
        assertEquals(320, assertNotNull(runBlocking { app.small(seen.files[0], null) }).width); assertNull(runBlocking { app.small(seen.files[3], null) }); assertNotNull(runBlocking { app.small(seen.files[2], null) })

        // Favorites follow a file that is renamed or moved, and say when it is gone.
        app.on { favorite(seen.files[0], true) }; app.waitFor("the favorite") { favorites == setOf("Photos/lake.png") }
        app.on { filter(Kind.FAVORITES) }; app.waitFor("it in the list") { shows("lake.png") }
        app.on { ask(Ask.Move(view.files.orNull!!.files)); folders("") }; app.waitFor("the folders") { targets.orNull?.toSet() == setOf("Photos", "Work") }
        app.on { move((view.ask as Ask.Move).files, "Work") }; app.waitFor("it to follow") { ask == null && files.orNull?.files?.singleOrNull()?.path == "Work/lake.png" && favorites == setOf("Work/lake.png") }; assertTrue(File(stick, "Work/lake.png").exists())
        File(stick, "Work/lake.png").delete(); app.on { reload() }; app.waitFor("it to be missed") { files.orNull?.files?.singleOrNull()?.gone == true }
        app.on { favorite(view.files.orNull!!.files.single(), false) }; app.waitFor("none") { shows() && favorites.isEmpty() }

        // Several at once. What can't go stays, and is said.
        app.on { openFolder("") }; app.waitFor("the files") { files.orNull?.files?.size == 4 }
        app.on { choose(view.files.orNull!!.files.first { it.name == "note.txt" }); choose(view.files.orNull!!.files.first { it.name == "big.bin" }); choose(view.files.orNull!!.files.first { it.name == "big.bin" }) }; assertEquals(listOf("note.txt"), app.view.chosen.map { it.name })
        app.on { choose(view.files.orNull!!.files.first { it.name == "big.bin" }) }; File(stick, "Photos/note.txt").writeText("another")
        app.on { move(view.chosen, "Photos") }; app.waitFor("one to stay") { toast?.text?.startsWith("1 of 2 moved. That folder already has") == true && toast?.problem != null && !choosing }
        assertEquals("hello", File(stick, "note.txt").readText()); assertEquals("another", File(stick, "Photos/note.txt").readText()); assertEquals(700_000, File(stick, "Photos/big.bin").length())
        app.waitFor("it to be gone here") { shows("Photos", "Work", "note.txt") || shows("Work", "Photos", "note.txt") }; val note = file("note.txt")
        app.on { ask(Ask.Move(listOf(note))); move(listOf(note), "Photos") }; app.waitFor("why not") { askProblem?.text == "That folder already has something with this name." }
        app.on { ask(null); chooseAll(view.files.orNull!!.files.filter { it.name != "Photos" }); toBin(view.chosen) }; app.waitFor("both in the Bin") { shows("Photos") && !choosing }
        app.on { openFolder("Photos"); showPictures(true); choosing(true) }; assertTrue(app.view.choosing); app.on { go(Page.HOME) }; assertFalse(app.view.choosing)

        // The drive goes away under an open question; the way it is shown is kept.
        app.on { go(Page.FILES); openFolder("Photos") }; app.waitFor("the photos") { files.orNull?.files?.any { it.name == "beach.jpg" } == true }
        app.on { open(view.files.orNull!!.files.first { it.name == "beach.jpg" }, view.files.orNull!!.files, null) }; Files.move(stick.toPath(), away.toPath()); app.waitFor("it to close") { !driveHere && ask == null }
        Files.move(away.toPath(), stick.toPath()); val where = names(); assertTrue(where == null || "beach.jpg" in where)
    }

    @Test fun `a small picture that wasn't there is asked for again`() = runBlocking {
        val images = SmallImages(); val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(9, 6, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray(); var asked = 0
        assertNull(images.of("a") { asked++; null }); assertNull(images.of("a") { asked++; throw java.io.IOException("away") })
        repeat(2) { assertEquals(9, images.of("a") { asked++; png }!!.width) }; assertEquals(3, asked)
    }

    @Test fun `the check of the installed app draws a photo and a PDF`() = assertTrue("pdf=300x" in LookCheck.run(), LookCheck.run())

    @Test fun `the system tells what happened while nobody is looking`() {
        val app = model(relay()); app.setUp(); app.goOn(); app.on { go(Page.FILES) }; assertEquals(emptyList(), told)
        fun gone(name: String) { Files.move(stick.toPath(), away.toPath()); app.waitFor("the drive to be missed $name") { face == Face.DRIVE_AWAY && !driveHere }; Files.move(away.toPath(), stick.toPath()); app.waitFor("it to be back") { face == Face.ON } }
        gone("once"); assertEquals(listOf("Your cloud can’t be reached", "Your cloud is back"), told.toList()); told.clear()
        looking = true; gone("in sight"); looking = false; app.on { setTells(false) }; gone("unwanted"); assertEquals(emptyList(), told); app.on { setTells(true) }
        // What the owner does is no news to them.
        app.on { removeDrive() }; app.waitFor("it to be let go") { face == Face.REMOVED }; app.on { turnOff() }; Thread.sleep(800); assertEquals(emptyList(), told)
    }

    @Test fun `one message for all that moved together`() = runBlocking {
        val said = mutableListOf<String>(); var clock = 0L; val scope = CoroutineScope(coroutineContext + Job()); val tells = Tells(scope, { clock }, TellTimes(10_000, 30, 30)) { title, line -> said += "$title: $line" }
        fun item(id: String, status: TransferStatus, download: Boolean = false) = TransferItem(id = id, filename = "$id.jpg", isDownload = download, totalBytes = 10, bytesTransferred = 5, lastUpdateMs = 0, status = status)
        tells.moving(listOf(item("old", TransferStatus.COMPLETED))); delay(60); assertEquals(emptyList(), said) // Finished before Enablit was opened.
        tells.moving(listOf(item("a", TransferStatus.ACTIVE))); clock += 2_000; tells.moving(listOf(item("a", TransferStatus.COMPLETED))); delay(60); assertEquals(emptyList(), said) // Took a moment only.
        tells.moving(listOf(item("a", TransferStatus.COMPLETED), item("b", TransferStatus.ACTIVE))); clock += 6_000; tells.moving(listOf(item("b", TransferStatus.COMPLETED))); clock += 1; tells.moving(listOf(item("b", TransferStatus.COMPLETED), item("c", TransferStatus.ACTIVE)))
        clock += 6_000; tells.moving(listOf(item("b", TransferStatus.COMPLETED), item("c", TransferStatus.COMPLETED))); delay(60); assertEquals(listOf("All done: 2 files have finished."), said); said.clear()
        // Too quick to be seen moving, but part of it.
        val quick = (1..40).map { item("q$it", TransferStatus.COMPLETED) }
        tells.moving(listOf(item("b", TransferStatus.COMPLETED), item("c", TransferStatus.COMPLETED), item("q1", TransferStatus.ACTIVE))); clock += 12_000; tells.moving(quick + item("b", TransferStatus.COMPLETED) + item("c", TransferStatus.COMPLETED)); delay(60); assertEquals(listOf("All done: 40 files have finished."), said); said.clear()
        // A visitor who stops a download is no news; a file that doesn't arrive is, however short it took.
        tells.moving(listOf(item("d", TransferStatus.ACTIVE, true))); clock += 20_000; tells.moving(listOf(item("d", TransferStatus.INTERRUPTED, true))); delay(60); assertEquals(emptyList(), said)
        tells.moving(listOf(item("e", TransferStatus.ACTIVE))); tells.moving(listOf(item("e", TransferStatus.FAILED))); delay(60); assertEquals(listOf("A file didn’t finish: Open Enablit to see what to do."), said); said.clear()
        // The connection may be away for a moment.
        tells.face(Face.RECONNECTING, "Stick"); tells.face(Face.ON, "Stick"); delay(60); assertEquals(emptyList(), said)
        tells.face(Face.NO_INTERNET, "Stick"); delay(60); tells.face(Face.RECONNECTING, "Stick"); delay(60); tells.face(null, "Stick"); tells.face(Face.ON, "Stick"); assertEquals(1, said.size); said.clear()
        tells.face(Face.RECONNECTING, "Stick", wifi = true); delay(60); assertEquals(listOf("Your cloud works on this Wi-Fi only: It can’t reach the internet and keeps trying. Devices on the same Wi-Fi can still use it."), said)
        scope.cancel()
    }

    @Test fun `a forgotten password is replaced at this computer, and the people stay`() {
        val app = model(relay()); app.setUp(); app.goOn(); val link = app.view.link!!
        app.on { ask(Ask.Invite); invite("Priya", 0) }; app.waitFor("the invitation") { ask is Ask.Invited }; val priya = (app.view.ask as Ask.Invited).password
        app.on { ask(Ask.NewPassword); newPassword("short", "short") }; app.waitFor("at least 8") { askProblem?.text?.contains("8 characters") == true }
        app.on { newPassword("another long one", "another long two") }; app.waitFor("the same twice") { askProblem?.text?.startsWith("The two aren’t") == true }; assertEquals(0, asked); assertEquals(200, signIn(link, "maya", PASSWORD))
        app.on { newPassword("another long one", "another long one") }; app.waitFor("the new one") { toast?.text == "Your new password is set" && ask == null }; app.waitFor("the old one to be over") { signIn(link, "maya", PASSWORD) == 401 } // It is away for a moment first.
        assertEquals(link, app.view.link); assertEquals(200, signIn(link, "maya", "another long one")); assertEquals(200, signIn(link, "Priya", priya))
        assertEquals(setOf("Maya", "Priya"), app.view.people.map { it.name }.toSet()); app.on { go(Page.FILES) }; app.waitFor("the files") { files.orNull?.files?.isNotEmpty() == true }
    }

    /** An unlocked computer alone is no proof: whatever goes wrong with it, the password stays and the cloud was never off. */
    @Test fun `without a proof from the computer a forgotten password stays`() {
        val app = model(relay()); app.setUp(); app.goOn(); val link = app.view.link!!; val new = "another long one"
        fun View.still() = phase == Phase.ON && toast?.text != "Your new password is set"
        owner = { OwnerAnswer.NO }; app.on { ask(Ask.NewPassword); newPassword(new, new) }; app.waitFor("no") { askProblem?.text?.contains("couldn’t confirm") == true && !working }; assertTrue(app.on { view.ask == Ask.NewPassword && view.still() })
        owner = { OwnerAnswer.NO_PASSWORD }; app.on { newPassword(new, new) }; app.waitFor("nothing to prove it with") { askProblem?.text?.startsWith("Your computer has no password") == true && !working }; assertTrue(app.on { view.still() })
        owner = { throw java.io.IOException("The Mac couldn't ask who it is (-1004)") }; app.on { newPassword(new, new) }; app.waitFor("what can be reported") { toast?.problem?.code == "PASSWORD_NEW IOException" && !working }; assertTrue(app.on { view.still() })
        // Closed while the system still asks: a yes comes too late.
        val answer = java.util.concurrent.CountDownLatch(1); owner = { answer.await(); OwnerAnswer.YES }
        app.on { ask(Ask.NewPassword); newPassword(new, new) }; app.waitFor("the system to ask") { asked == 4 }; app.on { ask(null) }; answer.countDown(); app.waitFor("the end") { !working }; assertTrue(app.on { view.still() })
        assertEquals(200, signIn(link, "maya", PASSWORD)); assertEquals(401, signIn(link, "maya", new))
    }

    @Test fun `text is read however it was written`() {
        for (set in listOf(Charsets.UTF_8, Charsets.UTF_16, Charset.forName("windows-1252"))) assertEquals(listOf("Käse", "für 3 €"), Shown.lines("Käse\r\nfür 3 €".toByteArray(set)), set.name())
        assertEquals(listOf("für "), Shown.lines("für €".toByteArray().dropLast(1).toByteArray())) // Cut in the middle of a letter.
        assertEquals(listOf(1_000, 1_000, 500), Shown.lines(ByteArray(2_500) { 'a'.code.toByte() }).map { it.length }); assertEquals(listOf(""), Shown.lines(ByteArray(0)))
    }

    @Test fun `the loading screen is for whoever opens Enablit, not for a start with the computer`() {
        val app = model("http://127.0.0.1:9"); app.waitFor("the welcome") { phase == Phase.SETUP }
        assertFalse(app.view.welcomed) // The window says when the word is drawn.
        app.on { open(atLogin = true) }; app.waitFor("the welcome again") { phase == Phase.SETUP }; assertTrue(app.view.welcomed)
    }

    /** Everything that doesn't need the cloud works without it; the rest says so, and nothing looks like an error. */
    @Test fun `the app can be looked around in while the cloud is off`() {
        val app = model(relay()); app.setUp(); assertFalse(app.view.inside)
        app.on { lookAround() }; assertTrue(app.view.inside); assertEquals(Phase.OFF to Page.HOME, app.view.phase to app.view.page); assertEquals(Face.OFF, app.view.face); assertTrue(app.view.showMissions)
        app.waitFor("the owner") { people.singleOrNull()?.you == true }; app.waitFor("the link") { link != null }
        for (page in Page.entries) { app.on { go(page) }; Thread.sleep(150); assertNull(app.view.toast, "$page"); assertFalse(app.view.files is Loaded.Failed || app.view.bin is Loaded.Failed || app.view.shared is Loaded.Failed || app.view.homeFolders is Loaded.Failed, "$page") }
        app.on { go(Page.MORE); ask(Ask.NameThis); nameThis("  Study   laptop ") }; app.waitFor("the name") { deviceName == "Study laptop" && ask == null }
        app.on { ask(Ask.NameThis); nameThis("   ") }; app.waitFor("no name to be said") { askProblem != null }; assertEquals("Study laptop", app.view.deviceName); app.on { ask(null) }
        app.on { ask(Ask.Invite); invite("Priya", 0) }; app.waitFor("the invitation") { ask is Ask.Invited && people.size == 2 }; assertEquals(0, hidden + ended)
        // From inside, it turns on without leaving the page, and without taking away what is open.
        app.on { ask(null); go(Page.FILES); view.toast = null; turnOn(); ask(Ask.NameThis) }; app.waitFor("the cloud") { phase == Phase.ON }
        assertEquals(Page.FILES, app.view.page); assertFalse(app.view.looking); assertEquals<Ask?>(Ask.NameThis, app.view.ask); app.waitFor("the files") { files.orNull?.files?.map { it.name } == listOf("Photos", "note.txt") }
        // Turned off, the start screen comes back.
        app.on { ask(null); turnOff() }; assertFalse(app.view.inside); app.on { lookAround(); go(Page.FILES) }; Thread.sleep(500); assertNull(app.view.toast); assertFalse(app.view.files is Loaded.Failed)
        app.on { turnOff() }; assertTrue(app.view.inside) // Nothing to turn off: stays as it is.
    }

    /** What the invitation says someone may do is what the cloud lets them do. */
    @Test fun `the titles say what the gates allow`() {
        val roles = AppModel.ROLES.map(VaultRole::fromName); assertEquals(roles.map { it.displayName }, RIGHTS.map { it.name })
        val words = mapOf(VaultPermission.DOWNLOAD to "download", VaultPermission.UPLOAD to "add files", VaultPermission.CREATE_FOLDER to "make folders", VaultPermission.RENAME to "rename", VaultPermission.DELETE to "delete")
        var before = emptySet<VaultPermission>()
        for ((role, right) in roles.zip(RIGHTS)) { // Each one says what comes on top of the one before.
            val more = if ("all that" in right.can) role.permissions - before else role.permissions
            assertEquals(words.filterKeys { it in more }.values.toSet(), words.values.filter { it in right.can }.toSet(), right.name); before = role.permissions
        }
    }

    @Test fun `without internet it waits and goes on by itself`() {
        network = false
        val app = model(relay()); app.setUp(); app.on { turnOn() }
        app.waitFor("the fog") { phase == Phase.OFF && stage == Stage.NoInternet }
        network = true; app.waitFor("the cloud") { phase == Phase.ON }
        app.on { turnOff() }; network = false; app.waitFor("rest") { stage == Stage.Resting }; app.on { turnOn() }; app.waitFor("the fog again") { stage == Stage.NoInternet }
        app.on { turnOff() }; assertEquals(Stage.Resting, app.view.stage); network = true; Thread.sleep(4_000); assertEquals(Phase.OFF, app.view.phase)
    }

    @Test fun `a relay that never answers leaves the cloud on, for this computer and its Wi-Fi`() {
        val app = model("http://127.0.0.1:1", alone = 1_500); app.setUp(); app.on { turnOn() }
        app.waitFor("Home") { phase == Phase.ON && face == Face.RECONNECTING }; assertNotEquals(Stage.Awake, app.view.stage) // It never said that it is online.
        app.on { go(Page.FILES) }; app.waitFor("the files") { files is Loaded.Here }
        Thread.sleep(2_500); assertEquals(Phase.ON to Face.RECONNECTING, app.on { view.phase to view.face }); assertTrue(app.view.files is Loaded.Here)
        app.on { turnOff() }; assertEquals(Stage.Resting, app.view.stage)
        app.on { turnOn(); turnOff() }; Thread.sleep(2_500); assertEquals(Phase.OFF to Stage.Resting, app.on { view.phase to view.stage })
    }

    @Test fun `a break for everyone, a note and a block are said, and end by themselves`() {
        val service = ControlService().also { closing += it::close }; val relay = relay()
        val app = model(relay, control = service.url); app.setUp(); Thread.sleep(400); assertEquals(0, service.sent.size) // Not before the cloud is on.
        app.goOn(); app.waitFor("the check-in") { service.sent.size == 1 }; val link = app.view.link!!
        assertEquals(link.substringAfter("/node/"), service.sent.single().nodeId); assertEquals(200, signIn(link, "maya", PASSWORD))

        service.remoteAccess = false; service.note = "Back at five."; later += 7 * 3_600_000; app.waitFor("the break") { face == Face.PAUSED && note == "Back at five." }
        assertNotEquals(200, signIn(link, "maya", PASSWORD)) // The way in is really closed.
        assertEquals(listOf("Photos"), app.view.homeFolders.orNull?.map { it.name }) // The files still open here.
        app.on { turnOff(); assertEquals(Stage.Resting, view.stage) }; app.on { turnOn() }; app.waitFor("Home during the break") { phase == Phase.ON && face == Face.PAUSED }

        service.remoteAccess = true; service.note = ""; later += 31 * 60_000; app.waitFor("the end of it") { face == Face.ON && note == null }; assertEquals(200, signIn(link, "maya", PASSWORD))

        service.blocked = true; later += 7 * 3_600_000; app.waitFor("the block") { face == Face.BLOCKED }
        service.blocked = false; later += 31 * 60_000; app.waitFor("the end of the block") { face == Face.ON }

        // A break that the service stops confirming doesn't last for ever.
        service.remoteAccess = false; later += 7 * 3_600_000; app.waitFor("another break") { face == Face.PAUSED }
        service.close(); later += 25 * 3_600_000; app.waitFor("it to lapse") { face == Face.ON }
    }

    @Test fun `the record can be deleted, and goes with a new link and with everything else`() {
        val service = ControlService().also { closing += it::close }
        val app = model(relay(), control = service.url); app.setUp(); app.goOn(); app.waitFor("the check-in") { service.sent.size == 1 }; val first = service.sent.single().nodeId
        app.on { ask(Ask.Shares); deleteRecord() }; app.waitFor("it to be deleted") { forgotten && ask == null }; assertEquals("/v1/node/forget" to first, service.sent.last().let { it.path to it.nodeId })
        later += 24 * 3_600_000; Thread.sleep(500); assertEquals(2, service.sent.size) // Not one message while it is deleted.
        app.on { shareAgain() }; app.waitFor("sharing") { !forgotten && service.sent.drop(2).any { it.path == "/v1/node/checkin" && it.nodeId == first } }

        // The old record's goodbye and the new address's first check-in, in either order.
        val before = service.sent.size; fun since() = service.sent.drop(before)
        app.on { newLink() }; app.waitFor("the new link") { !working && since().any { it.path == "/v1/node/forget" } && since().any { it.path == "/v1/node/checkin" && it.nodeId != first } }
        assertEquals(listOf(first), since().filter { it.path == "/v1/node/forget" }.map { it.nodeId })
        assertTrue(since().dropWhile { it.path != "/v1/node/forget" }.none { it.path == "/v1/node/checkin" && it.nodeId == first }) // Nothing makes the old record again.
        val hello = since().first { it.path == "/v1/node/checkin" && it.nodeId != first }; assertTrue(app.view.link!!.endsWith(hello.nodeId))

        service.up = false; app.on { ask(Ask.Shares); deleteRecord() }; app.waitFor("why not") { toast?.problem != null }; assertFalse(app.view.forgotten); service.up = true // Never said to be deleted when it wasn't.
        app.on { removeData() }; app.waitFor("the start") { phase == Phase.SETUP }; app.waitFor("the last goodbye") { service.sent.last().let { it.path == "/v1/node/forget" && it.nodeId == hello.nodeId } }
        val said = service.sent.size; later += 24 * 3_600_000; Thread.sleep(500); assertEquals(said, service.sent.size) // And nothing brings it back.
    }

    @Test fun `a block or a note doesn't outlive the record it came with`() {
        val service = ControlService().also { closing += it::close }; service.blocked = true; service.note = "Hello."
        val app = model(relay(), control = service.url); app.setUp(); app.goOn(); app.waitFor("the block") { face == Face.BLOCKED && note == "Hello." }
        app.on { deleteRecord() }; app.waitFor("the note to go") { forgotten && note == null }; assertEquals(Face.BLOCKED, app.view.face) // The relay still refuses it.
        service.blocked = false; later += 25 * 3_600_000; app.waitFor("the block to lapse") { face == Face.ON }

        service.blocked = true; app.on { shareAgain() }; app.waitFor("the block again, and the button") { face == Face.BLOCKED && note == "Hello." && !working }
        app.on { deleteRecord() }; app.waitFor("it to be deleted") { forgotten }
        app.on { newLink() }; app.waitFor("the new link without the block") { !working && face == Face.ON }
    }

    @Test fun `a newer version is said, later means later, and a needed one leaves nothing else but a way out`() {
        val service = ControlService().also { closing += it::close }; val relay = relay()
        fun say(newest: String, oldest: String) { service.versions = """{"desktop_latest_macos":"$newest","desktop_min_macos":"$oldest","desktop_latest_windows":"$newest","desktop_min_windows":"$oldest"}""" }
        val app = model(relay, control = service.url, version = "1.9.0"); app.waitFor("that this is the newest") { about.newest == true || service.asked.isNotEmpty() && about.version == "1.9.0" }
        app.setUp(); assertNull(app.view.update); assertEquals(listOf("GET /v1/public/config []"), service.asked.distinct()); assertEquals(0, service.sent.size) // Before the cloud was ever on.

        say("1.10.0", ""); later += 7 * 3_600_000; app.waitFor("the news") { update == NewVersion(Version(1, 10, 0), false) }
        app.on { laterUpdate() }; app.waitFor("Later") { update == null }; assertEquals("1.10.0", app.view.about.ready.toString().substringAfter("version=").substringBefore(","))
        later += 7 * 3_600_000; Thread.sleep(300); assertNull(app.view.update)
        say("1.10.1", ""); later += 7 * 3_600_000; app.waitFor("the next one") { update?.version == Version(1, 10, 1) }

        app.goOn(); say("1.10.1", "1.10.0"); later += 7 * 3_600_000; app.waitFor("that it is needed") { update?.needed == true }
        app.on { laterUpdate() }; Thread.sleep(300); assertTrue(app.view.update!!.needed)
        assertEquals(Phase.ON, app.view.phase); assertEquals(200, signIn(app.view.link!!, "maya", PASSWORD)) // The cloud goes on.
        // What can't be read, or isn't there, changes nothing; a withdrawn minimum lets people in again within a minute or two.
        for (wrong in listOf("<html>", "[]", """{"desktop_latest_macos":5}""", """{"desktop_latest_macos":"https://example.com","desktop_min_macos":""}""")) { service.versions = wrong; later += 61_000; Thread.sleep(250); assertTrue(app.view.update!!.needed, wrong) }
        service.up = false; later += 61_000; Thread.sleep(250); assertTrue(app.view.update!!.needed); service.up = true
        say("1.10.1", ""); later += 31 * 60_000; app.waitFor("the end of it") { update?.needed == false }
        say("1.8.0", "1.8.0"); later += 7 * 3_600_000; app.waitFor("nothing newer") { update == null && about.newest == true }
    }

    @Test fun `a copy started from source is never told to update`() {
        val service = ControlService().also { closing += it::close }; service.versions = """{"desktop_latest_macos":"9.0.0","desktop_min_macos":"9.0.0","desktop_latest_windows":"9.0.0","desktop_min_windows":"9.0.0"}"""
        val app = model(relay(), control = service.url); app.setUp(); Thread.sleep(500); assertNull(app.view.update); assertEquals(0, service.asked.size)
    }

    @Test fun `nothing waits for a service that is away`() {
        val app = model(relay(), control = "http://127.0.0.1:1"); app.setUp(); app.goOn(); Thread.sleep(500); assertEquals(Face.ON, app.view.face); assertNull(app.view.toast)
        app.on { newLink() }; app.waitFor("a new link") { !working && toast?.text == "You have a new link" }
    }

    @Test fun `a refused key is asked for again`() {
        val good = TestSecret(); var refuse = true
        val app = model(relay(), object : SecretSlot by good { override fun read() = if (refuse) throw KeyUnavailable(KeyUnavailable.Reason.REFUSED, "no") else good.read() })
        app.setUp(); app.on { turnOn() }; app.waitFor("the key") { stage == Stage.NeedsKey(false) }
        refuse = false; app.goOn()
    }

    @Test fun `on Windows the last step is still the owner's`() {
        val app = model(relay(), ejector = EjectResult.RELEASED); app.setUp(); app.goOn(); app.on { removeDrive() }
        app.waitFor("one more step") { face == Face.ALMOST_REMOVED }; app.on { turnOff() }; assertEquals(Stage.AlmostRemoved, app.view.stage)
    }

    @Test fun `a drive in use stays online`() {
        val app = model(relay(), ejector = EjectResult.IN_USE); app.setUp(); app.goOn(); app.on { removeDrive() }
        app.waitFor("why not") { ask == Ask.DriveBusy(ours = false) }; app.waitFor("it to stay") { face == Face.ON && driveHere }
    }

    @Test fun `password, link, closing and forgetting`() {
        val app = model(relay()); app.setUp(); app.goOn(); val link = app.view.link!!
        app.on { ask(Ask.Password); changePassword("wrong", "another password") }; app.waitFor("no") { askProblem != null }
        app.on { changePassword(PASSWORD, "another password") }; app.waitFor("the new password") { ask == null && !working }; assertEquals("Maya", app.view.people.single { it.you }.name)
        app.waitFor("to be reachable") { face == Face.ON }; app.waitFor("sign-in") { signIn(link, "maya", "another password") == 200 }; assertEquals(401, signIn(link, "maya", PASSWORD))
        app.on { go(Page.FILES) }; app.waitFor("the window's own session to start again") { files.orNull?.files?.isNotEmpty() == true }
        app.on { ask(Ask.NewLink); newLink() }; app.waitFor("the new link") { this.link != link && ask == null }

        app.on { closeWindow() }; assertEquals(Ask.FirstClose, app.view.ask); app.on { closeWindow() }; app.on { closeWindow() }; assertEquals(2, hidden); assertEquals(0, ended)
        app.on { ask(Ask.RemoveData); removeData() }; app.waitFor("the welcome") { phase == Phase.SETUP && step == SetupStep.WELCOME }
        assertTrue(File(stick, "note.txt").exists()); assertNull(app.view.link)
        app.on { closeWindow() }; assertEquals(1, ended)
        app.setUp(); app.goOn(); assertNotEquals(link, app.view.link)
    }

    @Test fun `damaged settings show a page that can be reported, and nothing is overwritten`() {
        val first = model("http://127.0.0.1:1"); first.setUp(); first.shutDown()
        val settings = Files.walk(File(temporary.root, "practice/data").toPath()).use { all -> all.filter { it.toString().endsWith(".json") }.toList() }
        assertTrue(settings.isNotEmpty()); settings.forEach { Files.write(it, "{ broken".toByteArray()) }
        val app = model("http://127.0.0.1:1"); app.waitFor("the page") { phase == Phase.BROKEN && broken != null }
        settings.forEach { assertEquals("{ broken", String(Files.readAllBytes(it))) }
        val second = model("http://127.0.0.1:1"); second.waitFor("the page") { phase == Phase.BROKEN }
    }

    @Test fun `a report is written down here only, without paths or names of files`() {
        val app = model("http://127.0.0.1:1"); app.setUp()
        DebugEventLogger.log("TEST opened /Users/maya/Secret plan.txt")
        app.on { ask(Ask.Report(AppProblem("Couldn't open", "FILE_OPEN"))); sendReport((view.ask as Ask.Report).apply { draft.note = "It failed for C:\\Users\\maya\\tax.pdf"; assertFalse(draft.withComputer) }) }
        app.waitFor("thanks") { ask is Ask.ReportDone }; assertEquals(Reports.Outcome.SAVED, assertIs<Ask.ReportDone>(app.view.ask).outcome)
        val done = app.view.ask as Ask.ReportDone; assertTrue(done.of.draft.id.take(8) in done.text)
        val text = File(temporary.root, "practice/data/reports").listFiles()!!.single { it.extension == "json" }.readText(); val report = JsonParser.parseString(text).asJsonObject
        assertTrue(report["id"].asString.matches(Regex("[0-9a-f]{32}"))); assertEquals(done.of.draft.id, report["id"].asString); assertEquals("error", report["kind"].asString); assertFalse(report.has("device"))
        assertFalse("Secret" in text || "tax.pdf" in text || "maya" in text, text)
    }

    // ---- Who the cloud is for ----

    private val settingsFile get() = File(temporary.root, "practice/data/cloud_storage_app.json")
    /** As an Enablit from before the question left it. */
    private fun forgetTheAnswer() {
        val all = JsonParser.parseString(settingsFile.readText()).asJsonObject
        val values = all.getAsJsonObject("values"); values.keySet().filter { it.startsWith("agreement_") }.also { assertTrue(it.isNotEmpty()) }.forEach(values::remove); settingsFile.writeText(all.toString())
    }
    /** Times are left out: on the day the Terms are from, every one of them starts with their version. */
    private fun saysNothing(all: CharSequence) { val said = all.replace(Regex("\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z"), ""); for (word in listOf("under18", "under_18", "under 18", "adult", "parent", "guardian", "withdr", "agreement", "answerAge", SetupAgreement.TERMS_VERSION)) assertFalse(said.contains(word, ignoreCase = true), "\"$word\" in $said") }
    /** What a report about a record that wasn't deleted says, without the time. */
    private fun AppModel.notDeleted() = on { view.toast!!.problem!!.run { Triple(title, code, screen) } } to DebugEventLogger.events.value.filter { "FORGET" in it || "ERROR" in it }.map { it.substringAfter("] #").substringAfter(' ') }.toSet()

    /** A child's record that can't be deleted has to look like an adult's: the log goes into the report. */
    @Test fun `a record that wasn't deleted doesn't say whose it was`() {
        val service = ControlService().also { closing += it::close }; val where = relay()
        val first = model(where, control = service.url); first.setUp(); first.goOn(); first.waitFor("the check-in") { service.sent.size == 1 }
        service.up = false; DebugEventLogger.clear(); first.on { ask(Ask.Shares); deleteRecord() }; first.waitFor("an adult's failure") { toast?.problem != null && !working }; val adult = first.notDeleted()
        closing.removeAt(closing.lastIndex)(); forgetTheAnswer()

        val app = model(where, control = service.url); app.waitFor("the question") { phase == Phase.OFF && askAge }
        DebugEventLogger.clear(); app.on { answerAge(true) }; app.waitFor("a child's failure") { toast?.problem != null && !working }; assertEquals(adult, app.notDeleted())
        app.on { view.toast = null; parentAgrees() }; app.waitFor("the same again") { toast?.problem != null && !working && !askAge }; assertEquals(adult, app.notDeleted())
        app.on { view.toast = null; ask(Ask.Shares); deleteRecordLeft() }; app.waitFor("and again") { toast?.problem != null && !working }; assertEquals(adult, app.notDeleted())
        app.on { view.toast = null; withdraw() }; app.waitFor("and once more") { toast?.problem != null && !working }; assertEquals(adult, app.notDeleted())
        val said = StringBuilder(); app.on { said.append(composed(Ask.Report(view.toast!!.problem!!)).readable()) }; saysNothing(said)
    }
    private fun ControlService.paths() = sent.map { it.path }

    @Test fun `a cloud for someone under 18 sends no check-in, opens from anywhere and still learns of a needed update`() {
        val service = ControlService().also { closing += it::close }; val where = relay()
        val app = model(where, control = service.url, version = "1.9.0"); app.setUp(under18 = true); app.goOn()
        assertEquals(SetupAgreement.State.UNDER_18, app.view.agreement); assertEquals(200, signIn(app.view.link!!, "maya", PASSWORD))
        repeat(3) { later += 7 * 3_600_000; Thread.sleep(300) }
        app.on { ask(Ask.Shares); shareAgain() }; app.waitFor("no") { !working }; Thread.sleep(200); assertEquals(0, service.sent.size) // Nor by asking for it.
        service.versions = """{"desktop_latest_macos":"1.10.0","desktop_min_macos":"1.10.0","desktop_latest_windows":"1.10.0","desktop_min_windows":"1.10.0"}"""
        later += 7 * 3_600_000; app.waitFor("that an update is needed") { update?.needed == true }; assertEquals(listOf("GET /v1/public/config []"), service.asked.distinct())

        closing.removeAt(closing.lastIndex)()
        val again = model(where, control = service.url, atLogin = true); again.waitFor("the cloud after a restart") { phase == Phase.ON }; assertFalse(again.view.askAge)
        later += 7 * 3_600_000; Thread.sleep(400); assertEquals(0, service.sent.size)
        again.on { newLink() }; again.waitFor("the new link") { !working && toast?.text == "You have a new link" }; Thread.sleep(300); assertEquals(0, service.sent.size) // Nothing there to say goodbye to.
    }

    @Test fun `an Enablit from before the question asks once, keeps the cloud on and is silent until then`() {
        val service = ControlService().also { closing += it::close }; val where = relay()
        val first = model(where, control = service.url); first.setUp(); first.goOn(); first.waitFor("the check-in") { service.sent.size == 1 }
        closing.removeAt(closing.lastIndex)(); forgetTheAnswer()

        val app = model(where, control = service.url, atLogin = true); app.waitFor("the cloud and the question") { phase == Phase.ON && askAge && step == SetupStep.AGE }
        assertEquals(200, signIn(app.view.link!!, "maya", PASSWORD)); later += 7 * 3_600_000; Thread.sleep(400); assertEquals(1, service.sent.size)
        assertFalse(app.view.mayLeaveAge)
        app.on { answerAge(true) }; app.waitFor("the record to go") { step == SetupStep.PARENT && !recordLeft && !working && service.sent.size == 2 }; assertEquals("/v1/node/forget", service.paths().last())
        closing.removeAt(closing.lastIndex)() // Closed before a parent came.
        val next = model(where, control = service.url, atLogin = true); next.waitFor("the parent's part again") { phase == Phase.ON && askAge && step == SetupStep.PARENT }
        next.on { parentAgrees() }; next.waitFor("the app") { !askAge && agreement == SetupAgreement.State.UNDER_18 && !working }
        assertEquals(Phase.ON, next.view.phase); later += 7 * 3_600_000; Thread.sleep(400); assertEquals(2, service.sent.size)
    }

    @Test fun `an adult is asked once and then checks in as before`() {
        val service = ControlService().also { closing += it::close }; val where = relay()
        val first = model(where, control = service.url); first.setUp(); closing.removeAt(closing.lastIndex)(); forgetTheAnswer()
        val app = model(where, control = service.url, atLogin = true); app.waitFor("the question") { phase == Phase.ON && askAge }; Thread.sleep(300); assertEquals(0, service.sent.size)
        app.on { answerAge(false) }; app.waitFor("the check-in") { !askAge && service.sent.size == 1 }; assertEquals("/v1/node/checkin", service.paths().single())
        closing.removeAt(closing.lastIndex)()
        val again = model(where, control = service.url, atLogin = true); again.waitFor("the cloud") { phase == Phase.ON }; assertFalse(again.view.askAge)
    }

    @Test fun `a parent takes the agreement back, and the cloud stays off until one agrees again`() {
        val service = ControlService().also { closing += it::close }; val where = relay()
        val first = model(where, control = service.url); first.setUp(); first.goOn(); first.waitFor("the check-in") { service.sent.size == 1 }
        closing.removeAt(closing.lastIndex)(); forgetTheAnswer(); service.up = false
        val app = model(where, control = service.url, atLogin = true); app.waitFor("the question") { phase == Phase.ON && askAge }
        app.on { answerAge(true) }; app.waitFor("that the record is still there") { recordLeft && toast?.problem?.code?.startsWith("SERVICE_FORGET") == true && !working }
        app.on { view.toast = null; parentAgrees() }; app.waitFor("the app") { !askAge && !working }
        app.on { ask(Ask.Shares); deleteRecordLeft() }; app.waitFor("why not") { toast?.problem != null && !working }; assertTrue(app.view.recordLeft)

        app.on { view.toast = null; ask(Ask.Withdraw); withdraw() }; app.waitFor("rest") { phase == Phase.OFF && agreement == SetupAgreement.State.WITHDRAWN && !working && toast?.problem != null }
        assertTrue(File(stick, "note.txt").exists()); assertEquals(1, service.sent.size)
        service.up = true; later += 31 * 60_000; app.waitFor("it to be deleted by itself, with the cloud off") { !recordLeft }; assertEquals("/v1/node/forget", service.paths().last())
        closing.removeAt(closing.lastIndex)()

        val again = model(where, control = service.url, atLogin = true); again.waitFor("the start screen") { phase == Phase.OFF }; Thread.sleep(500); assertEquals(Phase.OFF, again.view.phase); assertFalse(again.view.askAge)
        again.on { turnOn() }; assertTrue(again.view.askAge && again.view.mayLeaveAge); again.on { leaveAge() }; assertEquals(Phase.OFF, again.view.phase)
        again.on { turnOn(); answerAge(true) }; again.waitFor("the parent's part") { step == SetupStep.PARENT && !working }; again.on { leaveAge(); turnOn() }; assertTrue(again.view.askAge); assertEquals(Phase.OFF, again.view.phase)
        again.on { parentAgrees() }; again.waitFor("the cloud") { phase == Phase.ON && !askAge }; assertEquals(2, service.sent.size)
    }

    @Test fun `a cloud that sent nothing has nothing to delete when the agreement is taken back`() {
        val service = ControlService().also { closing += it::close }
        val app = model(relay(), control = service.url); app.setUp(under18 = true); app.goOn(); app.on { withdraw() }
        app.waitFor("rest") { phase == Phase.OFF && agreement == SetupAgreement.State.WITHDRAWN && !working }; Thread.sleep(300); assertEquals(0, service.sent.size); assertNull(app.view.toast)
    }

    @Test fun `the answer is in no check-in, log or report, and both pages have one name there`() {
        val service = ControlService().also { closing += it::close }; DebugEventLogger.clear()
        val app = model(relay(), control = service.url); app.waitFor("the welcome") { phase == Phase.SETUP }; val folder = File(temporary.root, "practice/data/reports"); val said = StringBuilder()
        fun page(): String { return app.on { reportByHand(); composed(view.ask as Ask.Report).readable().also { said.append(it); ask(null) } }.lines().single { it.startsWith("Page:") } }
        app.on { begin() }; val age = page(); app.on { answerAge(true) }; app.waitFor("the parent") { step == SetupStep.PARENT && !working }; assertEquals(age, page())
        app.on { parentAgrees() }; app.waitFor("the drive") { step == SetupStep.DRIVE && found.isNotEmpty() && !working }; app.on { useDrive() }; app.waitFor("the name") { step == SetupStep.ACCOUNT && !working }; app.on { setUp("Maya", PASSWORD) }; app.waitFor("off") { phase == Phase.OFF }
        app.goOn(); page(); app.on { withdraw() }; app.waitFor("rest") { phase == Phase.OFF && !working }; page()
        app.on { turnOn(); answerAge(false) }; app.waitFor("the cloud") { phase == Phase.ON }; app.waitFor("the check-in") { service.sent.isNotEmpty() }
        service.sent.forEach { said.append(it.body) }; DebugEventLogger.events.value.forEach { said.append(it).append('\n') }
        saysNothing(said)
        assertFalse(folder.exists() && folder.list()!!.isNotEmpty())
    }

    /** They wait for internet, and with everything else gone they must not go out later. */
    @Test fun `removing Enablit's data takes the reports that wait along`() {
        val app = model("http://127.0.0.1:1"); app.setUp(); val folder = File(temporary.root, "practice/data/reports")
        app.on { ask(Ask.Report(AppProblem("Couldn't open", "FILE_OPEN"))); sendReport(view.ask as Ask.Report) }; app.waitFor("thanks") { ask is Ask.ReportDone }; assertEquals(1, folder.list()!!.count { it.endsWith(".json") })
        app.waitFor("it in the list") { reports.singleOrNull()?.state == MadeReport.State.WAITING }
        app.on { ask(Ask.RemoveData); removeData() }; app.waitFor("the welcome") { phase == Phase.SETUP && !working }; assertFalse(folder.exists()); assertTrue(app.view.reports.isEmpty())
        assertEquals(SetupAgreement.State.UNANSWERED, app.view.agreement)
    }

    /** What broke while nobody looked is asked about once at the next start, and it goes into the report with the log from then. */
    @Test fun `what went wrong last time is asked about once`() {
        val crash = AppProblem("Something went wrong", "CRASH IllegalStateException", ProblemKind.CRASH, 1_700_000_000_000)
        val first = model("http://127.0.0.1:1"); first.setUp(); DebugEventLogger.log("TEST_BEFORE_IT_BROKE"); first.crashed(crash); first.shutDown(); DebugEventLogger.clear()
        // Started with the computer, the window hidden: the cloud goes on, and the question waits until someone looks.
        shown = false
        val second = model("http://127.0.0.1:1", atLogin = true); second.waitFor("the cloud to start") { stage is Stage.Waking }; Thread.sleep(1_200); assertNull(second.view.ask)
        second.on { turnOff() }; shown = true
        second.waitFor("the question") { ask is Ask.Crashed }
        second.on { problem((view.ask as Ask.Crashed).problem); sendReport(view.ask as Ask.Report) }; second.waitFor("thanks") { ask is Ask.ReportDone }
        val report = JsonParser.parseString(File(temporary.root, "practice/data/reports").listFiles()!!.single { it.extension == "json" }.readText()).asJsonObject
        assertEquals("crash", report["kind"].asString); assertEquals(1_700_000_000_000, report["happenedAt"].asLong); assertTrue("TEST_BEFORE_IT_BROKE" in report["logs"].asString)
        second.shutDown()
        val third = model("http://127.0.0.1:1"); third.waitFor("the start screen") { phase == Phase.OFF }; Thread.sleep(1_200); assertNull(third.view.ask)
    }

    /** The running app keeps a copy of its log for the case of a crash. It must not bring back what was just removed. */
    @Test fun `removed data stays removed while the app goes on`() {
        val app = model("http://127.0.0.1:1"); app.setUp(); val run = File(temporary.root, "practice/data/last-run")
        DebugEventLogger.log("TEST_BEFORE_REMOVING"); app.waitFor("the copy of the log") { File(run, "log.txt").let { it.isFile && "TEST_BEFORE_REMOVING" in it.readText() } }
        app.on { removeData() }; app.waitFor("the welcome") { phase == Phase.SETUP && !working }; app.waitFor("a new run") { File(run, "run.json").isFile }
        DebugEventLogger.log("TEST_AFTER_REMOVING"); app.waitFor("the next copy") { File(run, "log.txt").let { it.isFile && "TEST_AFTER_REMOVING" in it.readText() } }
        // Windows lets nobody read the file that the running app holds locked. It is always empty.
        val left = File(temporary.root, "practice/data").walk().filter { it.isFile && it.length() > 0 }.toList()
        assertTrue(left.any { it.name == "log.txt" }); assertEquals(emptyList(), left.filter { "TEST_BEFORE_REMOVING" in it.readText() })
    }

    private companion object { const val PASSWORD = "sunny-beach-42" }
}
