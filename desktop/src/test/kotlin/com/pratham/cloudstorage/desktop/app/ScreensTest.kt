package com.pratham.cloudstorage.desktop.app

import kotlin.test.assertEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.host.NewVersion
import com.pratham.cloudstorage.desktop.host.Version
import com.pratham.cloudstorage.ui_v2.components.weather.LocalReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * Draws every screen without a window, with sample content, and leaves the pictures in `desktop/build/screens` to compare
 * with docs/design/redesign/v2/desktop-final.html. Fails when one can't be drawn or comes out empty.
 */
class ScreensTest {
    private val folder = File("build/screens").apply { mkdirs() }
    private val now = System.currentTimeMillis(); private val day = 86_400_000L
    private val drive = DriveInfo("a", "Samsung T7", "/x", "exFAT", 2_000_000_000_000, 1_200_000_000_000, true, "USB")
    private val folders = listOf("Movies" to 312, "Photos" to 4120, "Work" to 831, "Music" to 618, "Backups" to 14, "School" to 96, "Recipes" to 43, "Trips" to 207)
    private val files = listOf(Triple("Beach 014.jpg", 8_100_000L, 0), Triple("Tax 2025.pdf", 1_200_000L, 0), Triple("Holiday film.mp4", 1_900_000_000L, 1), Triple("Budget.xlsx", 212_000L, 1))
        .map { (name, size, ago) -> CloudFile(name, name, false, size, now - ago * day) }
    private val problem = AppProblem("Couldn't show", "LOAD")

    private fun view(phase: Phase = Phase.ON, change: View.() -> Unit = {}) = View().apply {
        this.phase = phase; welcomed = phase != Phase.OPENING; owner = "maya"; link = "https://easy-storage-relay.onrender.com/node/5f1c0a77b2d94e6c8a135f1c0a77b2d9"; driveHere = true
        drive = DriveCard("Samsung T7", 1_200_000_000_000, 2_000_000_000_000, canRemove = true)
        found = listOf(this@ScreensTest.drive); pickedDrive = "a"; counts = { folders.toMap()[it] }
        homeFolders = Loaded.Here(folders.map { HomeFolder(it.first, it.second) })
        this.files = Loaded.Here(Listing(folders.map { CloudFile(it.first, it.first, true, 0, now) } + this@ScreensTest.files, 12))
        happened = listOf(Happened(Lucide.Upload, 2, "Asha added 12 files", now, "In Photos"), Happened(Lucide.Eye, 1, "You opened Tax 2025.pdf", now, "In Work"), Happened(Lucide.User, 3, "Dev signed in", now, "From a browser or another device"),
            Happened(Lucide.Trash2, 0, "You deleted Old notes.txt", now), Happened(Lucide.FolderPlus, 4, "You made the folder Recipes", now - day), Happened(Lucide.Upload, 2, "You added Budget.xlsx", now - 5 * day))
        people = listOf(Person("1", "Maya", 0, true, true), Person("2", "Asha", 1, false, true), Person("3", "Dev", 0, false, true), Person("4", "Priya", 0, false, false))
        shared = Loaded.Here(listOf(SharedFile("t", "Movies/Holiday film.mp4", false, now + 6 * day, "")))
        bin = Loaded.Here(listOf(BinnedFile("1", "Old notes.txt", "Work", false, now + 30 * day), BinnedFile("2", "Drafts", "School", true, now + 24 * day)))
        change()
    }
    private val moving = listOf(Moving("1", "Holiday film.mp4", 64, false, "2 minutes left", true, "1.2 GB of 1.9 GB", 6_100_000), Moving("2", "Tax 2025.pdf", 38, true, "a few seconds left", true, "456 KB of 1.2 MB", 240_000))
    private val adding = Moving(Adding.ID, "Adding 40 files", 30, false, "3 minutes left", true, "12 of 40 files · 1.2 GB of 4 GB", 15_000_000, 28)
    private val all = setOf("BROWSE", "DOWNLOAD", "UPLOAD", "CREATE_FOLDER", "RENAME", "DELETE")
    private val laptop = DeviceCard("A", "Laptop", OtherDevice.Kind.COMPUTER, "SanDisk Extreme", "maya", true, all)
    private val dad = DeviceCard("B", "Dad’s phone", OtherDevice.Kind.PHONE, "Memory card", "maya", false, setOf("BROWSE", "DOWNLOAD"))
    private val farFiles = listOf("Projects", "Scans", "Wedding", "Old laptop").map { CloudFile(it, it, true, 0, now) } + listOf(CloudFile("Contract signed.pdf", "a", false, 640_000, now), CloudFile("Drone over the bay.mp4", "b", false, 2_400_000_000, now - 5 * day), CloudFile("Family portrait.jpg", "c", false, 11_000_000, now - 8 * day))
    /** With other devices; [open] is the one whose files are shown. */
    private fun far(open: DeviceCard? = laptop, ask: Ask? = null, change: View.() -> Unit = {}) = view { page = Page.FILES; far.devices = listOf(laptop, dad); far.open = open?.id; far.files = FarFiles.Here(farFiles); far.saved = setOf("c"); this.ask = ask; change() }
    private fun inTheWay(title: String, why: String, way: FarFiles.Way, device: DeviceCard = laptop) = far(device) { far.files = FarFiles.Trouble(title, why, way, problem) }
    private fun off(stage: Stage, change: View.() -> Unit = {}) = view(Phase.OFF) { this.stage = stage; change() }
    private fun setup(step: SetupStep, change: View.() -> Unit = {}) = view(Phase.SETUP) { this.step = step; change() }
    private fun face(face: Face) = view { this.face = face; driveHere = face.driveHere }
    private fun asked(ask: Ask, page: Page = Page.HOME) = view { this.page = page; this.ask = ask }

    private val screens: Map<String, View> get() = linkedMapOf(
        "setup-welcome" to setup(SetupStep.WELCOME), "setup-plug" to setup(SetupStep.DRIVE) { found = emptyList() }, "setup-found" to setup(SetupStep.DRIVE),
        "setup-several" to setup(SetupStep.DRIVE) { found = listOf(drive0(), DriveInfo("b", "SANDISK", "/y", "FAT32", 64_000_000_000, 41_000_000_000, true, "USB")) },
        "setup-folder" to setup(SetupStep.FOLDER) { setupProblem = "That’s your whole computer. Pick one folder in it." }, "setup-name" to setup(SetupStep.ACCOUNT),
        "off" to off(Stage.Resting), "off-ready" to off(Stage.Ready), "off-gone" to off(Stage.DriveAway), "off-removed" to off(Stage.DriveRemoved), "off-almost" to off(Stage.AlmostRemoved), "off-folder" to off(Stage.FolderGone),
        "off-nonet" to off(Stage.NoInternet), "off-failed" to off(Stage.DidNotWork), "off-denied" to off(Stage.NotAllowed), "off-key" to off(Stage.NeedsKey(false)), "off-keygone" to off(Stage.NeedsKey(true)),
        "waking" to off(Stage.Waking(1)), "waking-slow" to off(Stage.Waking(1, true)), "awake" to off(Stage.Awake),
        "off-settings" to off(Stage.Resting) { restSettings = true }, "off-settings-gone" to off(Stage.DriveAway) { restSettings = true; driveHere = false },
        "home" to view(), "home-first" to view { showMissions = true; happened = emptyList() }, "home-quiet" to view { happened = emptyList() }, "home-moving" to view { face = Face.MOVING; moving = this@ScreensTest.moving },
        "home-empty" to view { homeFolders = Loaded.Here(emptyList()); happened = emptyList() }, "home-note" to view { note = "Enablit online restarts tonight at 02:00 UTC, for about five minutes." }, "home-error" to view { homeFolders = Loaded.Failed(problem) },
        *Face.entries.filter { it != Face.ON && it != Face.MOVING }.map { "home-${it.name.lowercase()}" to face(it) }.toTypedArray(),
        "files" to view { page = Page.FILES }, "files-inside" to view { page = Page.FILES; folder = "Movies"; files = Loaded.Here(Listing(this@ScreensTest.files, 700)) }, "files-empty" to view { page = Page.FILES; files = Loaded.Here(Listing(emptyList(), 0)) },
        "files-gone" to face(Face.DRIVE_AWAY).apply { page = Page.FILES }, "files-removed" to face(Face.REMOVED).apply { page = Page.FILES }, "files-nothing" to view { page = Page.FILES; words = "zzz"; files = Loaded.Here(Listing(emptyList(), 0)) }, "files-error" to view { page = Page.FILES; files = Loaded.Failed(problem) },
        "bin" to view { page = Page.BIN }, "activity" to view { page = Page.ACTIVITY; moving = this@ScreensTest.moving; notFinished = listOf(NotFinished("9", "Trip photos.zip", false)) }, "activity-adding" to view { page = Page.ACTIVITY; moving = listOf(adding) + this@ScreensTest.moving }, "home-adding" to view { face = Face.MOVING; moving = listOf(adding) }, "ask-stop-adding" to asked(Ask.StopFile(adding)), "sharing" to view { page = Page.SHARING }, "more" to view { page = Page.MORE },
        "far-own" to far(null), "far-own-gone" to far(null) { face = Face.DRIVE_AWAY; driveHere = false }, "far-files" to far(), "far-inside" to far { far.folder = "Projects/2025"; far.files = FarFiles.Here(farFiles.drop(4)) }, "far-empty" to far { far.files = FarFiles.Here(emptyList()) }, "far-nothing" to far { far.words = "zzz" },
        "far-look-only" to far(dad), "far-many" to far { far.devices = listOf(laptop, dad) + (1..5).map { laptop.copy(id = "$it", name = "A computer with a long name $it", online = null) } },
        "far-off" to inTheWay("Can’t reach Dad’s phone", "It may be off, asleep or not online. Open Enablit on it and turn its cloud on, then try again.", FarFiles.Way.UNREACHABLE, dad), "far-sign-in" to inTheWay("Sign in to Laptop again", "A sign-in ends after a day, or when its password changes.", FarFiles.Way.SIGN_IN),
        "far-drive" to inTheWay("The drive isn’t plugged in", "Plug it back into Laptop, then try again.", FarFiles.Way.OTHER),
        "far-activity" to view { page = Page.ACTIVITY; notFinished = listOf(NotFinished("9", "Trip photos.zip", true, "Laptop")); moving = listOf(Moving("1", "Drone over the bay.mp4", 38, false, "2 minutes left", true, "0.9 GB of 2.4 GB", 21_000_000, other = "Laptop"), Moving("2", "Trip photos.zip", 61, true, "1 minute left", true, "671 MB of 1.1 GB", 21_000_000, other = "Laptop"), Moving("waiting:false:Laptop", "38 more files", null, true, "Waiting", true, files = 38, other = "Laptop")) },
        "far-ask-add" to asked(FarAsk.Add, Page.FILES).apply { askProblem = "That’s the link of this computer. Copy the one on the other device." }, "far-ask-sign" to asked(FarAsk.SignIn("A", OtherDevice.Kind.UNKNOWN, "Other device", "", false, true), Page.FILES), "far-ask-sign-off" to asked(FarAsk.SignIn("A", OtherDevice.Kind.COMPUTER, "Laptop", "maya", true, false), Page.FILES),
        "far-ask-device" to far(ask = FarAsk.DeviceMenu(laptop)), "far-ask-name" to far(ask = FarAsk.NameDevice(laptop)), "far-ask-remove" to far(ask = FarAsk.Remove(laptop)), "far-ask-file" to far(ask = FarAsk.FileMenu(laptop, farFiles[4], false)), "far-ask-file-saved" to far(ask = FarAsk.FileMenu(laptop, farFiles[6], true)),
        "far-ask-folder" to far(ask = FarAsk.NewFolder(laptop, "")), "far-ask-rename" to far(ask = FarAsk.Rename(laptop, farFiles[4])), "far-ask-delete" to far(ask = FarAsk.Delete(laptop, farFiles[4])), "far-ask-again" to far(ask = FarAsk.SavedBefore(laptop, farFiles[6])),
        "far-ask-move" to far(ask = FarAsk.Move(laptop, farFiles[4])) { far.targets = Loaded.Here(listOf("Projects", "Scans", "Wedding")); far.target = "" }, "far-ask-move-not" to far(ask = FarAsk.Move(laptop, farFiles[4])) { far.target = "Projects"; far.targets = Loaded.Failed(problem) },
        "far-ask-stop" to asked(Ask.StopFile(Moving("1", "Drone over the bay.mp4", 38, false, "", true, other = "Laptop")), Page.ACTIVITY), "far-ask-stop-many" to asked(Ask.StopFile(Moving("1", "38 more files", null, true, "", true, files = 38, other = "Laptop")), Page.ACTIVITY),
        "far-toast" to far { toast = Toast("Saved in Downloads: Contract signed.pdf", act = "Show it" to {}) },
        "opening" to view(Phase.OPENING), "broken" to view(Phase.BROKEN) { broken = problem; brokenText = "Enablit can’t read its settings" to "Your files on the drive are fine. Restart your computer and try again." },
        "update" to view { update = new }, "update-note" to view { update = new; note = "Enablit online restarts tonight at 02:00 UTC, for about five minutes." }, "update-first" to view { update = new; showMissions = true; happened = emptyList() },
        "update-off" to off(Stage.Resting) { update = new }, "update-away" to off(Stage.DriveAway) { update = new }, "update-needed" to view { update = needed }, "update-needed-off" to off(Stage.Resting) { update = needed }, "update-needed-setup" to setup(SetupStep.WELCOME) { update = needed },
        "update-get" to asked(Ask.Updating), "ask-about" to asked(Ask.About, Page.MORE).apply { about = About("1.0.0", newest = true) }, "ask-about-new" to asked(Ask.About, Page.MORE).apply { about = About("1.0.0", new, false) },
        "ask-licences" to asked(Ask.Licences, Page.MORE), "toast" to view { toast = Toast("The name didn’t change", problem) },
        "ask-how" to asked(Ask.How), "ask-code" to asked(Ask.Code), "ask-joined" to asked(Ask.PhoneIsIn), "ask-file" to asked(Ask.FileMenu(files[0]), Page.FILES), "ask-share" to asked(Ask.ShareFile(files[0]), Page.FILES), "ask-invite" to asked(Ask.Invite),
        "ask-invited" to asked(Ask.Invited("Priya", "blue-river-lamp-581")), "ask-person" to asked(Ask.ChangePerson(Person("2", "Asha", 1, false, true)), Page.SHARING), "ask-busy" to asked(Ask.DriveBusy(false)), "ask-pick" to asked(Ask.PickDrive),
        "ask-password" to asked(Ask.Password, Page.MORE).apply { askProblem = "The password now isn’t right." }, "ask-look" to asked(Ask.Look, Page.MORE), "ask-advanced" to asked(Ask.Advanced, Page.MORE), "ask-shares" to asked(Ask.Shares, Page.MORE), "ask-shares-not" to asked(Ask.Shares, Page.MORE).apply { forgotten = true }, "ask-report" to asked(Ask.Report(problem)),
        "ask-log" to asked(Ask.Log), "ask-off" to asked(Ask.TurnOffMoving).apply { moving = this@ScreensTest.moving }, "ask-close" to asked(Ask.FirstClose), "ask-rename" to asked(Ask.Rename(files[0])), "ask-empty" to asked(Ask.EmptyBin(7), Page.BIN),
        "ask-data" to asked(Ask.RemoveData), "ask-sent" to asked(Ask.ReportDone(Reports.Outcome.SENT, "1a2b3c4d")),
    )
    private fun drive0() = drive
    private val new = NewVersion(Version(1, 0, 1), false); private val needed = NewVersion(Version(1, 0, 1), true)

    private fun draw(name: String, view: View, journey: Journey? = null, width: Int = 1080, height: Int = 666) = onWindowThread {
        val scene = ImageComposeScene(width, height, Density(1f)) { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, NoActs, journey) } }
        try {
            // Some of it settles over a few frames: places are measured first, then drawn from.
            var image = scene.render(0); for (frame in 1..12) image = scene.render(frame * 100_000_000L)
            val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(folder, "$name.png").writeBytes(bytes)
            assertTrue(bytes.size > 6_000, "$name came out empty")
        } finally { scene.close() }
    }

    /** As in the app. Drawn from another thread, Compose's own work on the window's thread can lock both up. */
    private fun onWindowThread(work: () -> Unit) {
        var failure: Throwable? = null
        javax.swing.SwingUtilities.invokeAndWait { try { work() } catch (failed: Throwable) { failure = failed } }
        failure?.let { throw it }
    }

    @Test fun `every screen can be drawn, light and dark`() {
        val only = System.getProperty("enablit.screens")?.split(",")
        for ((name, view) in screens) if (only == null || only.any { name.startsWith(it) }) for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) { view.look = mode; draw("$name-${mode.name.lowercase()}", view) }
        draw("home-small-light", view { look = ThemeMode.LIGHT }, width = 1000, height = 610)
    }

    /** A screen reader asks for all of this; a mistake in it stops the window. Every button must say what it is, by itself. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `a screen reader can read every screen and name every button`() = runDesktopComposeUiTest(1080, 666) {
        val all = screens; var shown by mutableStateOf(all.keys.first()); val unnamed = mutableListOf<String>()
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { key(shown) { EnablitApp(all.getValue(shown), NoActs) } } }
        for (name in all.keys) {
            shown = name; waitForIdle()
            val roots = onAllNodes(isRoot()).fetchSemanticsNodes(); var buttons = 0
            fun read(node: SemanticsNode) {
                val says = node.config
                if (SemanticsActions.OnClick in says && SemanticsProperties.Disabled !in says) {
                    buttons++
                    val text = says.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } + says.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
                    if (text.isBlank() && SemanticsActions.SetText !in says) unnamed += "$name at ${node.boundsInRoot}"
                    if (text.length > 160) unnamed += "$name reads too much as one button: ${text.take(80)}"
                }
                node.children.forEach(::read)
            }
            roots.forEach(::read)
            if (all.getValue(name).stage !is Stage.Waking && all.getValue(name).stage != Stage.Awake) assertTrue(buttons > 0, "$name has nothing to click")
            if (all.getValue(name).ask != null) assertTrue(roots.size > 1, "$name shows no question")
        }
        assertTrue(unnamed.isEmpty(), unnamed.joinToString("\n"))
    }

    /** An open question takes the clicks of the whole window; the way to report must still be on top. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `a problem can be reported while a question is open`() = runDesktopComposeUiTest(1080, 666) {
        val view = view { ask = Ask.Password }; var reported: AppProblem? = null
        val acts = object : Acts by NoActs { override fun problem(problem: AppProblem) { reported = problem } }
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, acts) } }
        waitForIdle(); mainClock.autoAdvance = false // Or the message has gone by itself before the click.
        view.toast = Toast("The name didn’t change", problem); mainClock.advanceTimeBy(600)
        // Another question on top of the first, then the click where a person would see it.
        view.ask = Ask.Look; mainClock.advanceTimeBy(600)
        onNodeWithText("Report this problem").performClick(); mainClock.advanceTimeBy(100)
        assertEquals(problem, reported)
    }

    /** The word is drawn once, and the screen stays as long as Enablit is still opening. A click ends it early, but not before that. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `the loading screen shows until Enablit is open`() {
        fun opens(after: Long, click: Boolean = false, check: (Long, Boolean) -> Unit) = runDesktopComposeUiTest(1080, 666) {
            mainClock.autoAdvance = false
            val view = off(Stage.Resting) { phase = Phase.OPENING; welcomed = false }
            setContent { EnablitApp(view, NoActs) }
            for (at in 0L..4_000L step 100) {
                if (at == after) view.phase = Phase.OFF
                val loading = onAllNodes(hasContentDescription("Enablit is starting")).fetchSemanticsNodes().isNotEmpty()
                check(at, loading)
                if (click && at == 200L) onNodeWithContentDescription("Enablit is starting").performClick()
                mainClock.advanceTimeBy(100)
            }
            onNodeWithContentDescription("Turn on my cloud").assertExists()
        }
        opens(after = 100) { at, loading -> if (at <= 1_100) assertTrue(loading, "gone at $at") else if (at >= 1_800) assertTrue(!loading, "still there at $at") }
        opens(after = 3_000) { at, loading -> if (at <= 3_000) assertTrue(loading, "gone at $at") else if (at >= 3_600) assertTrue(!loading, "still there at $at") }
        opens(after = 100, click = true) { at, loading -> if (at >= 900) assertTrue(!loading, "still there at $at") }
        opens(after = 2_000, click = true) { at, loading -> if (at <= 2_000) assertTrue(loading, "gone at $at") }
    }

    /** The message lies above the question, but must not catch the clicks that are meant for it. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `a question can be answered while a message shows`() = runDesktopComposeUiTest(1080, 666) {
        val view = view { ask = Ask.Advanced }; var asked: Ask? = null
        val acts = object : Acts by NoActs { override fun ask(what: Ask?) { asked = what } }
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, acts) } }
        waitForIdle(); mainClock.autoAdvance = false
        view.toast = Toast("Deleted"); mainClock.advanceTimeBy(600)
        onNodeWithText("What Enablit shares").performClick(); mainClock.advanceTimeBy(100)
        assertEquals<Ask?>(Ask.Shares, asked); assertTrue(view.toast != null)
    }

    @Test fun `the way in and out at fixed moments`() {
        fun moment(name: String, way: Way, ms: Float, view: View) = draw("$name-${ms.toInt()}", view.apply { look = ThemeMode.LIGHT }, Journey().apply { this.way = way; this.ms = ms })
        for (ms in listOf(0f, 250f, 550f, 850f, 1100f, 1500f, 2300f)) moment("in", Way.ARRIVING, ms, view { stage = Stage.Awake })
        for (ms in listOf(0f, 200f, 450f, 800f, 1150f)) moment("out", Way.LEAVING, ms, off(Stage.Resting))
    }
}
