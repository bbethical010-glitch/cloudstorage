package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.desktop.LocalRelay
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import com.pratham.cloudstorage.desktop.drives.DriveHosting
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.WifiIdentity
import com.pratham.cloudstorage.WifiRadio
import com.pratham.cloudstorage.desktop.drives.DriveLister
import com.pratham.cloudstorage.desktop.drives.DriveLook
import com.pratham.cloudstorage.desktop.drives.DriveState
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.host.ComputerNode
import com.pratham.cloudstorage.desktop.host.InDownloads
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.TestSecret
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a person does with the files of another computer: this app, the real relay, and a second computer's whole cloud. */
class OtherDevicesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val ui = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val closing = mutableListOf<() -> Unit>()
    private val stick get() = File(temporary.root, "practice/drives/Stick")
    private val downloads get() = File(temporary.root, "practice/downloads")
    private val far by lazy { temporary.newFolder("FAR").canonicalFile }
    private lateinit var laptop: ComputerNode
    private lateinit var laptopData: ComputerData
    private var picks = emptyList<Path>()
    private val window = object : WindowSide {
        override val canHide = true
        override fun pickFiles(done: (List<Path>) -> Unit) = done(picks)
        override fun pickFolder(done: (Path?) -> Unit) = done(null)
        override fun copy(text: String) = Unit
        override val inFront = true
        override fun tell(title: String, line: String) = Unit
        override fun hide() = Unit
        override fun end() = Unit
    }

    @Before fun fresh() { AuditLogger.forget(); TransferManager.clear() }
    @After fun tidy() { closing.asReversed().forEach { it() }; ui.shutdown(); scope.cancel(); AuditLogger.forget(); TransferManager.clear() }

    private fun await(what: String, done: () -> Boolean) { val until = System.nanoTime() + 40_000_000_000; while (!done()) { check(System.nanoTime() < until) { "Waited for $what" }; Thread.sleep(20) } }

    /** The other computer, with its drive online, before this app: the lists that are kept on the disk then belong to the app. */
    private fun laptop(relay: String) {
        File(far, "Movies").mkdirs(); File(far, "Work/Old").mkdirs(); File(far, "Contract.pdf").writeText("signed"); File(far, "Movies/film.mp4").writeBytes(FILM); File(far, "note.txt").writeText("from the laptop")
        val lister = object : DriveLister {
            override fun look() = DriveLook(if (far.isDirectory) listOf(DriveInfo("far-1", "SanDisk", far.path, "exFAT", 1_000_000_000, 500_000_000, true, "USB")) else emptyList())
            override fun fingerprint() = far.isDirectory.toString()
        }
        laptopData = ComputerData.open(temporary.root.toPath().resolve("Laptop")) { TestSecret() }.also { closing += it::close }
        NodeSecurity.establishLocalOwner(laptopData.accounts, "maya", FAR_PASSWORD)
        laptop = ComputerNode(laptopData, scope, relay, openDrive = { choice, folder, drives, files -> DriveHosting(choice, folder, drives, files, lister, { EjectResult.SAFE_TO_UNPLUG }) }).also { closing += it::stopAndWait }
        runBlocking { laptop.choose(DriveChoice("far-1", "", "SanDisk")) }
        await("the laptop's drive") { laptop.drive.value?.state?.value == DriveState.ONLINE }
        laptopOn()
    }
    private fun laptopOn() { runBlocking { laptop.start() }; await("the laptop to be online") { laptop.state.value.tunnel == TunnelStatus.Connected } }

    private fun <T> AppModel.on(work: AppModel.() -> T): T = ui.submit<T> { work() }.get()
    private fun AppModel.waitFor(what: String, seconds: Long = 40, done: View.() -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!on { view.done() }) { check(System.nanoTime() < until) { "Waited $seconds s for $what; page ${view.page}, ask ${view.ask}, problem ${view.askProblem}, toast ${view.toast}, files ${view.far.files}, moving ${view.moving}. The log ends:\n${DebugEventLogger.events.value.takeLast(12).joinToString("\n")}" }; Thread.sleep(25) }
    }
    private fun app(radio: WifiRadio? = null, alone: Long = 15_000, through: (String) -> String = { it }): AppModel {
        val relay = through(LocalRelay(temporary.root).also { closing += it::close }.url)
        laptop(relay)
        File(stick, "Photos").mkdirs(); File(stick, "note.txt").writeText("from the stick")
        val app = AppModel(AppMode.practice(File(temporary.root, "practice"), relay, null, radio = { radio }), window, ui.asCoroutineDispatcher(), { true }, readMs = 0, awakeMs = 50, aloneMs = alone, watchMs = 200, version = "from source").also { closing += it::shutDown; it.on { open() } }
        app.waitFor("the welcome") { phase == Phase.SETUP }; app.on { begin(); answerAge(false) }; app.waitFor("the answer") { step == SetupStep.DRIVE }; app.waitFor("the drive") { found.isNotEmpty() }; app.on { useDrive() }
        app.waitFor("the name") { step == SetupStep.ACCOUNT }; app.on { setUp("Asha", "another long password") }; app.waitFor("the start screen") { phase == Phase.OFF }
        app.on { turnOn() }; app.waitFor("the cloud") { phase == Phase.ON }; app.on { go(Page.FILES) }
        return app
    }
    private val View.here get() = (far.files as? FarFiles.Here)?.files?.map { it.name }
    private fun AppModel.file(name: String) = on { (view.far.files as FarFiles.Here).files.first { it.name == name } }
    private val AppModel.device get() = on { view.far.device!! }
    private fun AppModel.added() {
        on { ask(FarAsk.Add); findDevice(laptop.link()!!) }; waitFor("the sign-in") { ask is FarAsk.SignIn }
        on { signInDevice(view.ask as FarAsk.SignIn, "maya", FAR_PASSWORD, "Laptop") }; waitFor("the files of the laptop") { here != null && ask == null }
    }
    private fun leftovers() = downloads.list().orEmpty().filter { it.startsWith(InDownloads.HIDDEN) }

    @Test fun `from its link to its files, and back`() {
        val app = app()
        assertTrue(app.view.far.devices.isEmpty())
        app.on { ask(FarAsk.Add); findDevice("hello") }; app.waitFor("no") { askProblem?.text?.contains("isn’t an Enablit link") == true && !working }
        app.on { findDevice(view.link!!) }; app.waitFor("not itself") { askProblem?.text?.contains("link of this computer") == true && !working }
        app.on { findDevice("https://other.example/node/" + "A".repeat(64)) }; app.waitFor("not another service") { askProblem?.text?.contains("another online address") == true && !working }
        app.on { findDevice(laptop.link()!!) }; app.waitFor("the sign-in") { ask is FarAsk.SignIn }
        val signIn = app.view.ask as FarAsk.SignIn; assertTrue(signIn.online && !signIn.known)
        app.on { signInDevice(signIn, "maya", "not it at all", "Laptop") }; app.waitFor("no") { askProblem?.text?.contains("isn’t right") == true && !working }; assertEquals<Ask?>(signIn, app.view.ask)
        app.on { signInDevice(signIn, "maya", FAR_PASSWORD, "Laptop") }; app.waitFor("its files") { here == listOf("Movies", "Work", "Contract.pdf", "note.txt") && ask == null }
        app.waitFor("its drive") { far.device?.drive == "SanDisk" && far.device?.online == true }
        assertEquals("Laptop" to "maya", app.device.name to app.device.user)
        app.on { farFolder("Movies") }; app.waitFor("the folder") { here == listOf("film.mp4") }

        // Another page and back: still there. A second click on Files leads home, and so does a folder on Home.
        app.on { go(Page.ACTIVITY); go(Page.FILES) }; assertEquals("Movies", app.view.far.folder); assertNotNull(app.view.far.open)
        app.on { go(Page.FILES) }; assertNull(app.view.far.open); app.waitFor("the own files") { files.orNull?.files?.any { it.name == "Photos" } == true }
        app.on { openDevice(view.far.devices.single().id) }; app.waitFor("the laptop again") { here?.contains("Work") == true }
        app.on { openFolder("Photos") }; assertNull(app.view.far.open)
        // Its link again opens it at once.
        app.on { ask(FarAsk.Add); findDevice(laptop.link()!!) }; app.waitFor("the laptop") { here?.contains("Work") == true && ask == null }

        app.on { nameDevice(view.far.device!!, "Old laptop") }; app.waitFor("the new name") { far.device?.name == "Old laptop" }
        app.on { removeDevice(view.far.device!!) }; app.waitFor("it to be gone") { far.devices.isEmpty() && far.open == null }
    }

    @Test fun `someone else's invitation, pasted on Home, needs only the password`() {
        val app = app(); val password = "calm-river-lamp-581"
        NodeSecurity.createProfile(laptopData.accounts, "Sara", "VIEWER", password)
        app.on { go(Page.HOME); ask(FarAsk.Add); findDevice("Maya wrote:\n" + Invitation.write("Maya", laptop.link()!!, "Sara")) }; app.waitFor("the sign-in") { ask is FarAsk.SignIn }
        val signIn = app.view.ask as FarAsk.SignIn
        assertEquals(listOf("Sara", "Maya", "Maya’s device"), listOf(signIn.user, signIn.from, signIn.name)); assertTrue(signIn.online)
        app.on { signInDevice(signIn, signIn.user, password, signIn.name) }; app.waitFor("the files") { here?.contains("note.txt") == true && ask == null }
        assertEquals(Page.FILES, app.view.page); assertTrue(app.device.may("DOWNLOAD") && !app.device.may("DELETE") && !app.device.may("UPLOAD"))
        // From Home it is one click away, and Home says whether it is on.
        app.on { go(Page.HOME) }; app.waitFor("whether it is on") { far.devices.single().online == true }
        app.on { openDevice(view.far.devices.single().id) }; app.waitFor("its files again") { page == Page.FILES && here?.contains("note.txt") == true }
    }

    @Test fun `files are saved here and sent there`() {
        val app = app(); app.added()
        app.on { save(app.view.far.device!!, (view.far.files as FarFiles.Here).files.first { it.name == "note.txt" }) }
        app.waitFor("it to be saved") { toast?.text == "Saved in Downloads: note.txt" }; assertEquals("from the laptop", File(downloads, "note.txt").readText()); assertEquals("Show it", app.view.toast?.act?.first)
        app.waitFor("the mark") { far.saved == setOf("note.txt") }; app.waitFor("the history") { happened.any { it.text == "You saved note.txt from Laptop" } }
        // The same path on this computer's own drive is another file.
        assertEquals("from the stick", File(stick, "note.txt").readText())
        // A second time it asks first.
        val note = app.file("note.txt"); val device = app.device
        app.on { save(device, note) }; app.waitFor("the question") { ask == FarAsk.SavedBefore(device, note) }; assertEquals(listOf("note.txt"), downloads.list()!!.toList())
        app.on { save(device, note, again = true) }; app.waitFor("both") { File(downloads, "note (2).txt").exists() }
        // Deleted here, or changed there: it is fetched without a question.
        File(downloads, "note.txt").delete(); File(downloads, "note (2).txt").delete(); app.on { ask(null); save(device, note) }; app.waitFor("it again") { File(downloads, "note.txt").exists() && ask == null }

        // Files and folders go to the folder that is open there, not to this computer's drive.
        val out = File(temporary.root, "out").apply { File(this, "Trip/Day 1").mkdirs(); File(this, "Trip/Day 1/a.txt").writeText("a"); File(this, "Trip/.hidden").writeText("no"); File(this, "big.bin").writeBytes(FILM); File(this, "Old").mkdirs(); File(this, "Old/b.txt").writeText("b") }
        app.on { farFolder("Work") }; app.waitFor("the folder") { here == listOf("Old") }
        picks = listOf(File(out, "big.bin").toPath()); app.on { pickFiles() }; app.waitFor("it to be there") { here == listOf("Old", "big.bin") }; assertContentEquals(FILM, File(far, "Work/big.bin").readBytes())
        app.on { addFiles(listOf(File(out, "Trip").toPath(), File(out, "Old").toPath())) }
        app.waitFor("both folders") { here == listOf("Old", "Old (2)", "Trip", "big.bin") && toast?.text == "2 files arrived on Laptop" }
        assertEquals("a", File(far, "Work/Trip/Day 1/a.txt").readText()); assertEquals("b", File(far, "Work/Old (2)/b.txt").readText()); assertFalse(File(far, "Work/Trip/.hidden").exists()); assertTrue(File(far, "Work/Old").list()!!.isEmpty())
        assertEquals(setOf("Photos", "note.txt"), stick.list()!!.filterNot { it.startsWith(".") }.toSet()); app.waitFor("the history") { happened.any { it.text == "You sent big.bin to Laptop" } }

        // This computer's own drive has no part in it.
        Files.move(stick.toPath(), File(temporary.root, "in a pocket").toPath()); app.waitFor("the drive to be missed") { !driveHere }
        assertTrue(app.view.takesFiles); assertEquals(listOf("Old", "Old (2)", "Trip", "big.bin"), app.view.here)
        val big = app.file("big.bin"); app.on { save(device, big) }; app.waitFor("it to be saved") { File(downloads, "big.bin").exists() }; assertContentEquals(FILM, File(downloads, "big.bin").readBytes())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun `folders, names, moving and its Bin`() {
        val app = app(); app.added(); val device = app.device
        app.on { ask(FarAsk.NewFolder(device, "")); farMakeFolder(view.ask as FarAsk.NewFolder, "Trips") }; app.waitFor("the folder") { here?.contains("Trips") == true && ask == null }; assertTrue(File(far, "Trips").isDirectory)
        app.on { ask(FarAsk.NewFolder(device, "")); farMakeFolder(view.ask as FarAsk.NewFolder, "trips") }; app.waitFor("no second one") { askProblem?.text?.startsWith("That name is taken") == true }
        val note = app.file("note.txt")
        app.on { ask(FarAsk.Rename(device, note)); farRename(view.ask as FarAsk.Rename, "a/b") }; app.waitFor("no slash") { askProblem != null }
        app.on { farRename(view.ask as FarAsk.Rename, "letter.txt") }; app.waitFor("the new name") { here?.contains("letter.txt") == true && ask == null }
        val letter = app.file("letter.txt")
        app.on { ask(FarAsk.Move(device, listOf(letter))); farFolders(device, "") }; app.waitFor("the folders") { targets.orNull == listOf("Movies", "Trips", "Work") }
        // Another folder is open by the time it is answered.
        app.on { val ask = view.ask as FarAsk.Move; view.far.folder = "Movies"; farMove(ask, "Trips") }; app.waitFor("the move") { here == listOf("film.mp4") && ask == null }; assertEquals("from the laptop", File(far, "Trips/letter.txt").readText())
        app.on { farFolder("Trips") }; app.waitFor("the folder") { here == listOf("letter.txt") }
        // Deleting the folder that is open leads to the one it is in.
        app.on { ask(FarAsk.Delete(device, listOf(CloudFile("Trips", "Trips", true, 0, 0)))); farDelete(view.ask as FarAsk.Delete) }; app.waitFor("it to be gone") { far.folder == "" && here == listOf("Movies", "Work", "Contract.pdf") }; assertFalse(File(far, "Trips").exists())
        val gone = CloudFile("gone.txt", "gone.txt", false, 5, 5)
        app.on { save(device, gone) }; app.waitFor("a no that can be reported") { toast?.problem != null }
        // One that can't go doesn't keep the others, and is said.
        File(far, "Work/clip.mp4").writeBytes(java.util.Base64.getMimeDecoder().decode(OtherDevicesTest::class.java.getResource("/check.mp4.txt")!!.readText())); File(far, "Work/bad.mp4").writeText("no film")
        for (n in 1..3) File(far, "Work/m$n.txt").writeText("m$n"); File(far, "Movies/m2.txt").writeText("another"); File(far, "Work/words.txt").writeText("looked at"); app.on { ask(null); farFolder("Work") }; app.waitFor("the three") { here?.containsAll(listOf("m1.txt", "m2.txt", "m3.txt")) == true }
        val three = app.on { (view.far.files as FarFiles.Here).files.filter { it.name.startsWith("m") } }
        app.on { chooseAll(three); ask(FarAsk.Move(device, three)); farMove(view.ask as FarAsk.Move, "Movies") }; app.waitFor("two to go") { toast?.text?.startsWith("2 of 3 moved. That folder already") == true && toast?.problem != null && ask == null && !choosing }
        assertEquals("m2", File(far, "Work/m2.txt").readText()); assertEquals("another", File(far, "Movies/m2.txt").readText()); assertEquals("m3", File(far, "Movies/m3.txt").readText())
        val left = listOf(three[0], three[1]) // The first is gone from there.
        app.on { view.toast = null; ask(FarAsk.Delete(device, left)); farDelete(view.ask as FarAsk.Delete) }; app.waitFor("the other to go") { toast?.text?.startsWith("1 of 2 moved.") == true && toast?.problem != null }; assertFalse(File(far, "Work/m2.txt").exists())
        for (n in 1..3) File(far, "Movies/m$n.txt").delete()
        // Several at once; what is here already is not fetched again, and small things can be looked at without keeping them.
        app.on { ask(null); farFolder("Movies"); view.toast = null }; app.waitFor("the film") { here?.contains("film.mp4") == true }
        app.on { chooseAll((view.far.files as FarFiles.Here).files.filter { it.name == "film.mp4" }); saveAll(device, view.chosen) }; app.waitFor("it to be saved") { toast?.text == "Saved in Downloads: 1 file" && !choosing }
        app.on { saveAll(device, (view.far.files as FarFiles.Here).files.filter { it.name == "film.mp4" }) }; app.waitFor("not again") { toast?.text == "These are in your Downloads folder already" }; assertEquals(1, downloads.list()!!.size)
        app.on { farFolder("Work") }; app.waitFor("the text and the films") { here?.containsAll(listOf("words.txt", "clip.mp4", "bad.mp4")) == true }; val words = app.file("words.txt")
        app.on { open(words, listOf(words), device) }; assertIs<Ask.Show>(app.view.ask); assertEquals(listOf("looked at"), assertIs<Shown.Text>(runBlocking { app.look(words, device) }).lines); assertEquals(1, downloads.list()!!.size)
        // A film of it plays from a copy that goes with the window; one that can't play leaves none.
        fun copies() = File(System.getProperty("java.io.tmpdir")).list().orEmpty().filter { Regex("enablit\\d+").matches(it) }.toSet()
        val before = copies()
        val clip = app.file("clip.mp4")
        assertIs<Shown.Film>(runBlocking { app.look(clip, device) }).player.use { assertTrue(it.facts.picture) }; assertIs<Shown.Not>(runBlocking { app.look(app.file("bad.mp4"), device) }); assertEquals(before, copies())
        app.on { ask(null); view.toast = null; save(device, gone) }; app.waitFor("the no again") { toast?.problem != null }
        // Nobody's file or device in what goes to us.
        app.on { view.toast!!.problem!! }.let { assertFalse("Laptop" in it.title + it.code || "gone.txt" in it.title + it.code, "$it") }; assertTrue("gone.txt" in app.view.toast!!.text); assertTrue(leftovers().isEmpty())
    }

    @Test fun `it says what is in the way and goes on by itself`() {
        val app = app(); app.added()
        runBlocking { laptop.stop() }; app.on { farReload() }
        app.waitFor("it to be away") { (far.files as? FarFiles.Trouble)?.way == FarFiles.Way.UNREACHABLE && far.device?.online == false }
        assertEquals("Can’t reach Laptop", (app.view.far.files as FarFiles.Trouble).title)
        laptopOn(); app.waitFor("it to come back by itself") { here?.contains("Work") == true && far.device?.online == true }
        val away = File(temporary.root, "taken out"); assertTrue(far.renameTo(away)); await("the drive to be missed") { laptop.drive.value?.state?.value == DriveState.UNPLUGGED }
        app.on { farReload() }; app.waitFor("the drive to be missed") { (far.files as? FarFiles.Trouble)?.title == "The drive isn’t plugged in" }
        assertTrue(away.renameTo(far)); app.waitFor("its files again") { here?.contains("Work") == true }
        // Another password there: this sign-in is over, and a new one opens the files again.
        assertTrue(runBlocking { laptop.changePassword(FAR_PASSWORD, "a new long password") }); app.on { farReload() }
        app.waitFor("the sign-in to be over") { (far.files as? FarFiles.Trouble)?.way == FarFiles.Way.SIGN_IN }
        app.on { signInAgain() }; val again = app.view.ask as FarAsk.SignIn; assertTrue(again.known); assertEquals("maya", again.user)
        app.on { signInDevice(again, "maya", "a new long password", again.name) }; app.waitFor("its files") { here?.contains("Work") == true && ask == null }
    }

    /** Half a file is never left, neither here nor there. */
    @Test fun `other devices don't need this cloud, and removing the data takes them along`() {
        File(far, "long.bin").apply { parentFile.mkdirs() }.outputStream().use { out -> repeat(400) { out.write(ByteArray(1_000_000)) } }
        val app = app(); app.added(); val device = app.device; val long = app.file("long.bin")
        app.on { save(device, long) }; app.waitFor("it to move") { moving.any { it.other == "Laptop" && !it.leaving && (it.percent ?: 0) > 0 } }; assertEquals(1, leftovers().size)
        // This copy isn't this cloud's: it goes on in sight, and the device stays open. (The laptop shares this test's list of what moves, so its own half is asked about.)
        assertEquals(listOf<String?>(null), app.on { view.ownMoving.map { it.other }.distinct() })
        app.on { turnOff(sure = true); assertEquals(Phase.OFF, view.phase); assertTrue(view.inside && view.moving.any { it.other == "Laptop" }) }
        app.waitFor("it to be kept", 90) { moving.isEmpty() && toast?.text?.startsWith("Saved in Downloads") == true }; assertEquals(400_000_000L, File(downloads, "long.bin").length()); assertTrue(leftovers().isEmpty())
        app.on { view.toast = null; farFolder("Work") }; app.waitFor("another folder while off") { here?.contains("Old") == true }; assertTrue(app.view.takesFiles)
        val note = File(temporary.root, "sent.txt").apply { writeText("sent while off") }
        app.on { addFiles(listOf(note.toPath())) }; await("it to arrive there") { File(far, "Work/sent.txt").let { it.isFile && it.readText() == "sent while off" } }; app.waitFor("rest") { moving.isEmpty() }
        // Quitting would end a copy, so it asks; the start screen comes back once nothing of theirs is in use.
        app.on { farFolder("") }; app.waitFor("the long one") { here?.contains("long.bin") == true }; File(downloads, "long.bin").delete()
        app.on { save(device, long) }; app.waitFor("it to move again") { moving.any { (it.percent ?: 0) > 0 } }; app.on { quit() }; assertEquals<Ask?>(Ask.QuitMoving, app.view.ask)
        val row = app.on { ask(null); view.moving.first() }; app.on { stopMoving(row.id) }; app.waitFor("nothing to move") { moving.isEmpty() }; await("nothing to be left") { leftovers().isEmpty() }; assertFalse(File(downloads, "long.bin").exists())
        app.on { turnOn() }; app.waitFor("the cloud") { phase == Phase.ON }
        // Many at once: a row for each that moves, one for the rest.
        val many = File(temporary.root, "many").apply { mkdirs(); repeat(12) { File(this, "f$it.bin").writeBytes(ByteArray(9_000_000)) } }
        app.on { openDevice(device.id); view.page = Page.FILES }; app.waitFor("its files") { here != null }
        app.on { addFiles(many.listFiles()!!.map { it.toPath() }) }; app.waitFor("the row for the rest") { moving.any { it.files > 3 && it.other == "Laptop" && it.leaving } }
        val rest = app.on { view.moving.first { it.files > 3 } }; app.on { stopMoving(rest.id) }; app.waitFor("only what moved") { moving.isEmpty() }
        assertTrue(TransferManager.snapshot.value.items.count { it.source == TransferSource.OTHER_DEVICE && !it.isDownload && it.status == com.pratham.cloudstorage.TransferStatus.CANCELLED } > 3)
        app.on { removeData() }; app.waitFor("nothing") { phase == Phase.SETUP && far.devices.isEmpty() }
        // "in-use" is locked by the app, and Windows lets nobody read it. A file that is being written can't be read there for a moment either.
        await("its name to be nowhere") { runCatching { File(temporary.root, "practice/data").walk().filter { it.isFile && it.name != "in-use" }.none { "Laptop" in it.readText() } }.getOrDefault(false) }
        assertFalse(File(temporary.root, "practice/data/practice-devices-key").exists())
        assertIs<Phase>(app.view.phase)
    }

    private companion object { const val FAR_PASSWORD = "a long enough password 1"; val FILM = ByteArray(9_000_000) { (it * 31 + it / 7).toByte() } }

    /** What the Wi-Fi does with notices; the devices themselves really talk to each other. */
    private class Air { private val said = java.util.concurrent.ConcurrentHashMap<String, Pair<Map<String, String>, Int>>(); private val ears = java.util.concurrent.CopyOnWriteArrayList<Ears>()
        inner class Ears : WifiRadio {
            private var heard: ((String, Map<String, ByteArray?>, java.net.InetAddress, Int) -> Unit)? = null; private var left: ((String) -> Unit)? = null; private var mine: String? = null
            private fun tell(name: String) { said[name]?.let { (fields, port) -> heard?.invoke(name, fields.mapValues { it.value.toByteArray() }, java.net.InetAddress.getByName("127.0.0.1"), port) } }
            override fun announce(name: String, port: Int, fields: Map<String, String>) { mine = name; said[name] = fields to port; ears.forEach { it.tell(name) } }
            override fun silence() { mine?.let { name -> said -= name; ears.forEach { it.left?.invoke(name) } }; mine = null }
            override fun listen(heard: (String, Map<String, ByteArray?>, java.net.InetAddress, Int) -> Unit, left: (String) -> Unit) { this.heard = heard; this.left = left; ears += this; said.keys.forEach(::tell) }
            override fun stopListening() { ears -= this }
        }
    }

    @Test fun `a computer on the same Wi-Fi is found, checked by its code and opened, also with the service gone`() {
        val air = Air(); val app = app(air.Ears())
        val other = SameWifi(air.Ears(), OtherDevice.Kind.COMPUTER, { laptopData.signer }) { null }.also { closing += it::close }
        app.on { ask(FarAsk.Add) }; assertEquals(emptyList(), app.view.far.near)
        // It isn't there before its owner allows it.
        other.cloud(laptop.state.value.localPort); Thread.sleep(300); assertEquals(emptyList(), app.view.far.near)
        other.allow(true); app.waitFor("the laptop on the Wi-Fi") { far.near?.size == 1 }
        val found = app.view.far.near!!.single(); val id = laptopData.signer.identity().nodeId
        assertEquals(listOf(id, SameWifi.plainName(OtherDevice.Kind.COMPUTER, id), false), listOf(found.id, found.name, found.signedIn))
        app.on { meetDevice(id) }; val signIn = app.view.ask as FarAsk.SignIn; assertEquals(WifiIdentity.code(id), signIn.code)
        // From here on nothing goes over the internet.
        runBlocking { laptop.allowInternet(false) }
        app.on { signInDevice(signIn, "maya", FAR_PASSWORD, "Laptop") }; app.waitFor("its files") { here?.contains("note.txt") == true && ask == null }
        app.waitFor("near") { far.device?.near == true }
        app.on { save(app.view.far.device!!, (view.far.files as FarFiles.Here).files.first { it.name == "note.txt" }) }; app.waitFor("it to be saved") { toast?.text == "Saved in Downloads: note.txt" }; assertEquals("from the laptop", File(downloads, "note.txt").readText())
        app.on { ask(FarAsk.Add) }; app.waitFor("it as known") { far.near?.single()?.signedIn == true }; app.on { meetDevice(id) }; app.waitFor("its files at once") { ask == null && far.open == id }
        // It leaves: nothing is claimed that isn't so, and it opens again by itself when it is back.
        other.allow(false); app.waitFor("it to be gone") { far.device?.near == false && far.device?.online == false }
        app.on { farFolder("Movies") }; app.waitFor("the trouble") { (far.files as? FarFiles.Trouble)?.way == FarFiles.Way.UNREACHABLE }
        other.allow(true); app.waitFor("the folder by itself") { here == listOf("film.mp4") }
    }

    @Test fun `this computer is found only while the switch and its cloud are on`() {
        val air = Air(); val app = app(air.Ears()); val other = SameWifi(air.Ears(), OtherDevice.Kind.PHONE, { laptopData.signer }) { null }.also { closing += it::close }
        other.look(true); Thread.sleep(300); assertTrue(other.neighbours.all.value.isEmpty()); assertFalse(app.view.findable)
        app.on { setFindable(true) }; await("this computer") { other.neighbours.all.value.size == 1 }; app.waitFor("the switch") { findable && door == SameWifi.Door.OPEN }
        val near = other.neighbours.all.value.values.single(); assertEquals(OtherDevice.Kind.COMPUTER, near.kind); assertEquals(app.view.ownCode, WifiIdentity.code(near.nodeId))
        // A new link is a new identity: the old one is gone, the new one there.
        app.on { newLink() }; await("the new identity") { other.neighbours.all.value.keys.let { it.size == 1 && near.nodeId !in it } }; app.waitFor("the new code") { !working && ownCode == WifiIdentity.code(other.neighbours.all.value.keys.single()) }
        app.on { turnOff() }; await("it to be gone") { other.neighbours.all.value.isEmpty() }
    }

    /** Owner report 2026-12-28: after 90 s without internet the whole cloud was turned off again, and with it the way over the Wi-Fi. */
    @Test fun `without the internet this computer can still be found and used on the same Wi-Fi`() {
        val air = Air(); val middle = Middle().also { closing += it::close }; val app = app(air.Ears(), alone = 1_500, through = middle::to)
        val other = SameWifi(air.Ears(), OtherDevice.Kind.PHONE, { laptopData.signer }) { null }.also { closing += it::close }; other.look(true)
        app.on { setFindable(true) }; app.waitFor("the switch") { findable && door == SameWifi.Door.OPEN }
        app.on { turnOff() }; await("it to be gone") { other.neighbours.all.value.isEmpty() }
        // Not allowed yet: Home knows that it could be, and offers it.
        middle.silent = true; app.on { setFindable(false); turnOn() }
        app.waitFor("Home, without the internet") { phase == Phase.ON && face == Face.RECONNECTING }; assertTrue(app.on { !view.onWifi && view.far.near != null })
        app.on { setFindable(true) }; app.waitFor("the Wi-Fi alone") { onWifi && face == Face.RECONNECTING }
        await("this computer") { other.neighbours.all.value.size == 1 }; Thread.sleep(2_500); assertTrue(app.on { view.phase == Phase.ON && view.onWifi })
        val id = other.neighbours.all.value.keys.single()
        fun cloud(token: String? = null) = com.pratham.cloudstorage.OtherCloud("http://127.0.0.1:1", id, token, patienceMs = 0, near = { other.neighbours[id] })
        val me = cloud(cloud().signIn("Asha", "another long password").token)
        assertTrue(me.list(com.pratham.cloudstorage.CanonicalStoragePath.parse("")).any { it.name == "note.txt" })
    }

    /** Owner report 2026-12-28: no covers in the list of another device, and what was only looked at was listed there as sent. */
    @Test fun `files of another device show their pictures at once, and looking at one is no transfer`() {
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(90, 60, 1), "png", it) }.toByteArray()
        far.mkdirs(); File(far, "sun.png").writeBytes(png); File(far, "Tax.pdf").writeBytes(aPdf(1)); File(far, "long.pdf").writeBytes(aPdf(1) + ByteArray(5_000_000) { ' '.code.toByte() })
        val app = app(); app.on { ask(FarAsk.Add); findDevice(laptop.link()!!) }; app.waitFor("the sign-in") { ask is FarAsk.SignIn }
        app.on { signInDevice(view.ask as FarAsk.SignIn, "maya", FAR_PASSWORD, "Laptop") }; app.waitFor("the files") { here != null }
        for (name in listOf("sun.png", "Tax.pdf")) assertNotNull(runBlocking { app.small(app.file(name), app.device) }, name)
        TransferManager.clear()
        for (name in listOf("sun.png", "long.pdf")) runBlocking { app.look(app.file(name), app.device) }.let { assertFalse(it is Shown.Not, name); (it as? Shown.Pages)?.pdf?.close() }
        Thread.sleep(300); assertEquals(emptyList(), TransferManager.snapshot.value.items.map { it.filename })
    }

    /** It used to say "Looking…" for ever. */
    @Test fun `when the service doesn't answer it says so instead of looking on`() {
        val middle = Middle().also { closing += it::close }
        val app = app(through = middle::to); app.added(); app.waitFor("on") { far.device?.online == true }
        middle.silent = true; app.on { go(Page.HOME) }
        app.waitFor("an end", seconds = 25) { far.devices.single().unsure }; assertNull(app.view.far.devices.single().online)
        middle.silent = false; app.waitFor("on again") { far.devices.single().online == true && !far.devices.single().unsure }
    }
    /** Stands before the online service, and can take calls and say nothing, as one that sleeps does. */
    private class Middle {
        private val server = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")); private val threads = Executors.newCachedThreadPool(); private val open = java.util.concurrent.CopyOnWriteArrayList<java.net.Socket>()
        @Volatile var silent = false; private var port = 0
        fun to(url: String): String { port = java.net.URI(url).port; threads.execute { try { while (true) pass(server.accept().also(open::add)) } catch (closed: java.io.IOException) { /* The test is over. */ } }; return "http://127.0.0.1:${server.localPort}" }
        private fun pass(from: java.net.Socket) { if (silent) return; val on = java.net.Socket("127.0.0.1", port).also(open::add); copy(from, on); copy(on, from) }
        private fun copy(from: java.net.Socket, on: java.net.Socket) = threads.execute { try { val buffer = ByteArray(65_536); while (true) { val n = from.getInputStream().read(buffer); if (n < 0) break; if (silent) continue; on.getOutputStream().write(buffer, 0, n) } } catch (closed: java.io.IOException) { /* One side is gone. */ } finally { from.close(); on.close() } }
        fun close() { server.close(); open.forEach { it.close() }; threads.shutdownNow() }
    }
}
