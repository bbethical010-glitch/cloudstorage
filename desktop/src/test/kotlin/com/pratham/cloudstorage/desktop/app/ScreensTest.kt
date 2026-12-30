package com.pratham.cloudstorage.desktop.app

import kotlin.test.assertEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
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
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.host.NewVersion
import com.pratham.cloudstorage.desktop.host.Version
import com.pratham.cloudstorage.ui_v2.components.weather.LocalReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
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
        agreement = SetupAgreement.State.ADULT
        happened = listOf(Happened(Lucide.Upload, 2, "Asha added 12 files", now, "In Photos"), Happened(Lucide.Eye, 1, "You opened Tax 2025.pdf", now, "In Work"), Happened(Lucide.User, 3, "Dev signed in", now, "From a browser or another device"),
            Happened(Lucide.Trash2, 0, "You deleted Old notes.txt", now), Happened(Lucide.FolderPlus, 4, "You made the folder Recipes", now - day), Happened(Lucide.Upload, 2, "You added Budget.xlsx", now - 5 * day))
        people = listOf(Person("1", "Maya", 0, true, true), Person("2", "Asha", 1, false, true), Person("3", "Dev", 0, false, true), Person("4", "Priya", 0, false, false))
        shared = Loaded.Here(listOf(SharedFile("t", "Movies/Holiday film.mp4", false, now + 6 * day, "")))
        bin = Loaded.Here(listOf(BinnedFile("1", "Old notes.txt", "Work", false, now + 30 * day), BinnedFile("2", "Drafts", "School", true, now + 24 * day)))
        change()
    }
    private val moving = listOf(Moving("1", "Holiday film.mp4", 64, false, "2 minutes left", true, "1.2 GB of 1.9 GB", 6_100_000, toGo = 700_000_000), Moving("2", "Tax 2025.pdf", 38, true, "a few seconds left", true, "456 KB of 1.2 MB", 240_000, toGo = 744_000))
    private val adding = Moving(Adding.ID, "Adding 40 files", 30, false, "3 minutes left", true, "12 of 40 files · 1.2 GB of 4 GB", 15_000_000, 28, toGo = 2_800_000_000)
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
    /** Past the start screen while the cloud is off. */
    private fun looking(stage: Stage, page: Page = Page.HOME, change: View.() -> Unit = {}) = off(stage) { looking = true; this.page = page; change() }
    private fun asked(ask: Ask, page: Page = Page.HOME) = view { this.page = page; this.ask = ask }

    private val screens: Map<String, View> get() = linkedMapOf(
        "setup-welcome" to setup(SetupStep.WELCOME), "setup-age" to setup(SetupStep.AGE), "setup-parent" to setup(SetupStep.PARENT),
        "age-asked-off" to off(Stage.Resting) { askAge = true; step = SetupStep.AGE }, "age-asked-on" to view { askAge = true; step = SetupStep.PARENT }, "age-asked-again" to off(Stage.Resting) { askAge = true; step = SetupStep.AGE; mayLeaveAge = true },
        "ask-shares-under18" to asked(Ask.Shares, Page.MORE).apply { agreement = SetupAgreement.State.UNDER_18 }, "ask-shares-left" to asked(Ask.Shares, Page.MORE).apply { agreement = SetupAgreement.State.UNDER_18; recordLeft = true },
        "ask-shares-withdrawn" to off(Stage.Resting) { agreement = SetupAgreement.State.WITHDRAWN; ask = Ask.Shares }, "ask-withdraw" to asked(Ask.Withdraw, Page.MORE).apply { agreement = SetupAgreement.State.UNDER_18 },
        "setup-plug" to setup(SetupStep.DRIVE) { found = emptyList() }, "setup-found" to setup(SetupStep.DRIVE),
        "setup-several" to setup(SetupStep.DRIVE) { found = listOf(drive0(), DriveInfo("b", "SANDISK", "/y", "FAT32", 64_000_000_000, 41_000_000_000, true, "USB")) },
        "setup-folder" to setup(SetupStep.FOLDER) { setupProblem = Wrong("That’s your whole computer. Pick one folder in it.", problem) }, "setup-name" to setup(SetupStep.ACCOUNT),
        "off" to off(Stage.Resting), "off-ready" to off(Stage.Ready), "off-gone" to off(Stage.DriveAway), "off-removed" to off(Stage.DriveRemoved), "off-almost" to off(Stage.AlmostRemoved), "off-folder" to off(Stage.FolderGone),
        "off-nonet" to off(Stage.NoInternet), "off-failed" to off(Stage.DidNotWork), "off-denied" to off(Stage.NotAllowed), "off-key" to off(Stage.NeedsKey(false)), "off-keygone" to off(Stage.NeedsKey(true)),
        "waking" to off(Stage.Waking(1)), "waking-slow" to off(Stage.Waking(1, true)), "awake" to off(Stage.Awake),
        "off-settings" to off(Stage.Resting) { restSettings = true }, "off-settings-gone" to off(Stage.DriveAway) { restSettings = true; driveHere = false },
        "look-home" to looking(Stage.Resting), "look-first" to looking(Stage.Ready) { showMissions = true; happened = emptyList(); link = null; people = people.take(1); homeFolders = Loaded.Loading }, "look-waking" to looking(Stage.Waking(1)),
        "look-gone" to looking(Stage.DriveAway) { driveHere = false }, "look-removed" to looking(Stage.DriveRemoved) { driveHere = false }, "look-nonet" to looking(Stage.NoInternet), "look-failed" to looking(Stage.DidNotWork), "look-denied" to looking(Stage.NotAllowed) { driveHere = false },
        "look-key" to looking(Stage.NeedsKey(true)), "look-files" to looking(Stage.Resting, Page.FILES), "look-files-gone" to looking(Stage.DriveAway, Page.FILES) { driveHere = false }, "look-files-devices" to looking(Stage.Resting, Page.FILES) { far.devices = listOf(laptop, dad) },
        "look-bin" to looking(Stage.Resting, Page.BIN), "look-sharing" to looking(Stage.Resting, Page.SHARING), "look-more" to looking(Stage.Resting, Page.MORE) { deviceName = "Maya’s study" }, "look-activity" to looking(Stage.Resting, Page.ACTIVITY),
        "far-while-off" to far { phase = Phase.OFF; stage = Stage.Resting; looking = true },
        "home" to view(), "home-first" to view { showMissions = true; happened = emptyList() }, "home-quiet" to view { happened = emptyList() }, "home-moving" to view { face = Face.MOVING; moving = this@ScreensTest.moving },
        "home-devices" to view { far.devices = listOf(laptop, dad) }, "home-devices-many" to view { far.devices = listOf(laptop, dad) + (1..5).map { laptop.copy(id = "$it", name = "A computer with a long name $it", online = null) } },
        "home-empty" to view { homeFolders = Loaded.Here(emptyList()); happened = emptyList() }, "home-note" to view { note = "Enablit online restarts tonight at 02:00 UTC, for about five minutes." }, "home-error" to view { homeFolders = Loaded.Failed(problem) },
        *Face.entries.filter { it != Face.ON && it != Face.MOVING && it != Face.OFF }.map { "home-${it.name.lowercase()}" to face(it) }.toTypedArray(),
        "home-wifi-only" to face(Face.RECONNECTING).apply { door = com.pratham.cloudstorage.SameWifi.Door.OPEN; far.near = emptyList() }, "home-wifi-offered" to face(Face.RECONNECTING).apply { far.near = emptyList() }, "home-nonet-offered" to face(Face.NO_INTERNET).apply { far.near = emptyList() },
        "files" to view { page = Page.FILES }, "files-inside" to view { page = Page.FILES; folder = "Movies"; files = Loaded.Here(Listing(this@ScreensTest.files, 700)) }, "files-empty" to view { page = Page.FILES; files = Loaded.Here(Listing(emptyList(), 0)) },
        "files-gone" to face(Face.DRIVE_AWAY).apply { page = Page.FILES }, "files-removed" to face(Face.REMOVED).apply { page = Page.FILES }, "files-nothing" to view { page = Page.FILES; words = "zzz"; files = Loaded.Here(Listing(emptyList(), 0)) }, "files-error" to view { page = Page.FILES; files = Loaded.Failed(problem) },
        "bin" to view { page = Page.BIN }, "activity" to view { page = Page.ACTIVITY; moving = this@ScreensTest.moving; notFinished = listOf(NotFinished("9", "Trip photos.zip", false)) }, "activity-adding" to view { page = Page.ACTIVITY; moving = listOf(adding) + this@ScreensTest.moving }, "home-adding" to view { face = Face.MOVING; moving = listOf(adding) }, "ask-stop-adding" to asked(Ask.StopFile(adding)), "sharing" to view { page = Page.SHARING }, "more" to view { page = Page.MORE },
        "far-own" to far(null), "far-own-gone" to far(null) { face = Face.DRIVE_AWAY; driveHere = false }, "far-files" to far(), "far-inside" to far { far.folder = "Projects/2025"; far.files = FarFiles.Here(farFiles.drop(4)) }, "far-empty" to far { far.files = FarFiles.Here(emptyList()) }, "far-nothing" to far { far.words = "zzz" },
        "far-look-only" to far(dad), "far-many" to far { far.devices = listOf(laptop, dad) + (1..5).map { laptop.copy(id = "$it", name = "A computer with a long name $it", online = null) } },
        "far-off" to inTheWay("Can’t reach Dad’s phone", "It may be off, asleep or not online. Open Enablit on it and turn its cloud on, then try again.", FarFiles.Way.UNREACHABLE, dad), "far-sign-in" to inTheWay("Sign in to Laptop again", "A sign-in ends after a day, or when its password changes.", FarFiles.Way.SIGN_IN),
        "far-drive" to inTheWay("The drive isn’t plugged in", "Plug it back into Laptop, then try again.", FarFiles.Way.OTHER),
        "far-activity" to view { page = Page.ACTIVITY; notFinished = listOf(NotFinished("9", "Trip photos.zip", true, "Laptop")); moving = listOf(Moving("1", "Drone over the bay.mp4", 38, false, "2 minutes left", true, "0.9 GB of 2.4 GB", 21_000_000, other = "Laptop"), Moving("2", "Trip photos.zip", 61, true, "1 minute left", true, "671 MB of 1.1 GB", 21_000_000, other = "Laptop"), Moving("waiting:false:Laptop", "38 more files", null, true, "Waiting", true, files = 38, other = "Laptop")) },
        "far-ask-add" to asked(FarAsk.Add, Page.FILES).apply { askProblem = Wrong("That’s the link of this computer. Copy the one on the other device.", problem) }, "far-ask-sign" to asked(FarAsk.SignIn("A", OtherDevice.Kind.UNKNOWN, "Other device", "", false, true), Page.FILES), "far-ask-sign-off" to asked(FarAsk.SignIn("A", OtherDevice.Kind.COMPUTER, "Laptop", "maya", true, false), Page.FILES),
        "far-ask-connect" to asked(FarAsk.Add), "far-ask-invited" to asked(FarAsk.SignIn("A", OtherDevice.Kind.UNKNOWN, "Maya’s device", "Sara", false, true, "Maya")),
        "far-ask-device" to far(ask = FarAsk.DeviceMenu(laptop)), "far-ask-name" to far(ask = FarAsk.NameDevice(laptop)), "far-ask-remove" to far(ask = FarAsk.Remove(laptop)), "far-ask-file" to far(ask = FarAsk.FileMenu(laptop, farFiles[4], false)), "far-ask-file-saved" to far(ask = FarAsk.FileMenu(laptop, farFiles[6], true)),
        "far-ask-folder" to far(ask = FarAsk.NewFolder(laptop, "")), "far-ask-rename" to far(ask = FarAsk.Rename(laptop, farFiles[4])), "far-ask-delete" to far(ask = FarAsk.Delete(laptop, listOf(farFiles[4]))), "far-ask-again" to far(ask = FarAsk.SavedBefore(laptop, farFiles[6])),
        "far-ask-move" to far(ask = FarAsk.Move(laptop, listOf(farFiles[4]))) { targets = Loaded.Here(listOf("Projects", "Scans", "Wedding")); target = "" }, "far-ask-move-not" to far(ask = FarAsk.Move(laptop, listOf(farFiles[4]))) { target = "Projects"; targets = Loaded.Failed(problem) },
        "far-ask-stop" to asked(Ask.StopFile(Moving("1", "Drone over the bay.mp4", 38, false, "", true, other = "Laptop")), Page.ACTIVITY), "far-ask-stop-many" to asked(Ask.StopFile(Moving("1", "38 more files", null, true, "", true, files = 38, other = "Laptop")), Page.ACTIVITY),
        "far-toast" to far { toast = Toast("Saved in Downloads: Contract signed.pdf", act = "Show it" to {}) },
        "files-recent" to files(Kind.RECENT), "files-favorites" to files(Kind.FAVORITES) { files = Loaded.Here(Listing(listOf(CloudFile("Trips", "Trips", true, 0, now), CloudFile("Old film.mp4", "Movies/Old film.mp4", false, 0, 0, gone = true)) + this@ScreensTest.files, 6)) },
        "files-favorites-none" to files(Kind.FAVORITES) { files = Loaded.Here(Listing(emptyList(), 0)) }, "files-photos" to files(Kind.PHOTOS) { asPictures = true; files = Loaded.Here(Listing(photos, 7)) },
        "files-pictures" to files(Kind.ALL) { asPictures = true; order = ListOrder.NEWEST; folder = "Trips"; files = Loaded.Here(Listing(photos.take(3) + this@ScreensTest.files, 7)) },
        "files-choosing" to files(Kind.ALL) { choosing = true; chosen = listOf(this@ScreensTest.files[1], files.orNull!!.files[2]) }, "files-choosing-none" to files(Kind.ALL) { choosing = true },
        "files-choosing-pictures" to files(Kind.PHOTOS) { asPictures = true; choosing = true; files = Loaded.Here(Listing(photos, 7)); chosen = photos.take(2) },
        "far-choosing" to far { choosing = true; chosen = farFiles.takeLast(2) }, "far-pictures" to far { asPictures = true; far.files = FarFiles.Here(farFiles.takeLast(3)) },
        "ask-file-favorite" to asked(Ask.FileMenu(files[1]), Page.FILES).apply { favorites = setOf(this@ScreensTest.files[1].path) }, "ask-folder" to asked(Ask.FileMenu(CloudFile("Trips", "Trips", true, 0, now)), Page.FILES), "ask-sort" to asked(Ask.Sort, Page.FILES),
        "ask-move" to asked(Ask.Move(files.take(3)), Page.FILES).apply { targets = Loaded.Here(listOf("Movies", "Photos", "Work", "Music", "Backups", "School", "Trips")) }, "ask-move-here" to asked(Ask.Move(files.take(1)), Page.FILES).apply { target = "Photos/2025"; targets = Loaded.Here(emptyList()); askProblem = Wrong("That folder already has something with this name.", problem) },
        "ask-bin-several" to asked(Ask.ToBin(files.take(3)), Page.FILES),
        "show-photo" to asked(Ask.Show(photos, 1, null), Page.FILES), "show-pdf" to asked(Ask.Show(listOf(files[1]), 0, null), Page.FILES), "show-text" to asked(Ask.Show(listOf(CloudFile("Packing list.txt", "a", false, 900_000, now)), 0, null), Page.FILES),
        "show-film" to asked(Ask.Show(listOf(files[2]), 0, null), Page.FILES), "show-song" to asked(Ask.Show(listOf(CloudFile("Old song.mp3", "a", false, 4_100_000, now)), 0, null), Page.FILES), "show-words" to asked(Ask.Show(listOf(CloudFile("Letter.docx", "a", false, 41_000, now)), 0, null), Page.FILES),
        "show-not" to asked(Ask.Show(listOf(CloudFile("Broken.jpg", "a", false, 900, now)), 0, null), Page.FILES), "show-far" to far(ask = Ask.Show(listOf(CloudFile("Family portrait.jpg", "x", false, 11_000_000, now)), 0, laptop)),
        "opening" to view(Phase.OPENING), "broken" to view(Phase.BROKEN) { broken = problem; brokenText = "Enablit can’t read its settings" to "Your files on the drive are fine. Restart your computer and try again." },
        "update" to view { update = new }, "update-note" to view { update = new; note = "Enablit online restarts tonight at 02:00 UTC, for about five minutes." }, "update-first" to view { update = new; showMissions = true; happened = emptyList() },
        "update-off" to off(Stage.Resting) { update = new }, "update-away" to off(Stage.DriveAway) { update = new }, "update-needed" to view { update = needed }, "update-needed-off" to off(Stage.Resting) { update = needed }, "update-needed-setup" to setup(SetupStep.WELCOME) { update = needed },
        "update-get" to asked(Ask.Updating), "ask-about" to asked(Ask.About, Page.MORE).apply { about = About("1.0.0", newest = true) }, "ask-about-new" to asked(Ask.About, Page.MORE).apply { about = About("1.0.0", new, false) },
        "ask-licences" to asked(Ask.Licences, Page.MORE), "toast" to view { toast = Toast("The name didn’t change", problem) },
        "ask-how" to asked(Ask.How), "ask-code" to asked(Ask.Code), "ask-joined" to asked(Ask.PhoneIsIn), "ask-file" to asked(Ask.FileMenu(files[0]), Page.FILES), "ask-share" to asked(Ask.ShareFile(files[0]), Page.FILES), "ask-invite" to asked(Ask.Invite),
        "ask-invited" to asked(Ask.Invited("Priya", "blue-river-lamp-581")), "ask-person" to asked(Ask.ChangePerson(Person("2", "Asha", 1, false, true)), Page.SHARING), "ask-busy" to asked(Ask.DriveBusy(false)), "ask-pick" to asked(Ask.PickDrive),
        "ask-name-this" to asked(Ask.NameThis, Page.MORE).apply { deviceName = "Maya’s study" }, "ask-password" to asked(Ask.Password, Page.MORE).apply { askProblem = Wrong("The password now isn’t right.", problem) }, "ask-new-password" to asked(Ask.NewPassword, Page.MORE), "ask-advanced" to asked(Ask.Advanced, Page.MORE), "ask-shares" to asked(Ask.Shares, Page.MORE), "ask-shares-not" to asked(Ask.Shares, Page.MORE).apply { forgotten = true }, "ask-report" to asked(Ask.Report(problem)),
        "ask-off" to asked(Ask.TurnOffMoving).apply { moving = this@ScreensTest.moving }, "ask-close" to asked(Ask.FirstClose), "ask-rename" to asked(Ask.Rename(files[0])), "ask-empty" to asked(Ask.EmptyBin(7), Page.BIN),
        "ask-data" to asked(Ask.RemoveData), "ask-sent" to done(Reports.Outcome.SENT), "ask-report-saved" to done(Reports.Outcome.SAVED), "ask-report-failed" to done(Reports.Outcome.FAILED),
        "ask-reports" to asked(Ask.MyReports, Page.MORE).apply { reports = made }, "ask-reports-none" to asked(Ask.MyReports, Page.MORE), "more-reports" to view { page = Page.MORE; reports = made },
        "wifi-sharing" to wifi { page = Page.SHARING }, "wifi-sharing-on" to wifi { page = Page.SHARING; findable = true; door = SameWifi.Door.OPEN }, "wifi-sharing-failed" to wifi { page = Page.SHARING; findable = true; door = SameWifi.Door.FAILED }, "wifi-sharing-off" to looking(Stage.Resting, Page.SHARING) { far.near = emptyList(); findable = true },
        "wifi-ask" to wifi { page = Page.FILES; ask = FarAsk.Add; findable = true; door = SameWifi.Door.OPEN }, "wifi-ask-none" to wifi { ask = FarAsk.Add; far.near = emptyList() }, "wifi-ask-sign" to wifi { ask = FarAsk.SignIn("9".repeat(64), OtherDevice.Kind.PHONE, "Phone 42XD", "", false, true, code = "42XD 9PLA K3TR") },
        "wifi-devices" to far(laptop.copy(near = true)) { far.devices = listOf(laptop.copy(near = true), dad.copy(online = null, unsure = true), dad.copy(id = "C", name = "New phone", online = null)) },
        "ask-report-again" to asked(Ask.Report(AppProblem("Reported by the owner", "MANUAL", ProblemKind.MANUAL))).apply { reports = made }, "ask-report-hand" to asked(Ask.Report(AppProblem("Reported by the owner", "MANUAL", ProblemKind.MANUAL))),
        "ask-crashed" to asked(Ask.Crashed(AppProblem("Something went wrong", "CRASH", ProblemKind.CRASH))), "ask-crashed-hard" to off(Stage.Resting) { ask = Ask.Crashed(AppProblem("Enablit closed unexpectedly", "CRASH_NATIVE", ProblemKind.CRASH)) },
    )
    private fun drive0() = drive
    private fun wifi(change: View.() -> Unit) = view { link = "https://easy-storage-relay.onrender.com/node/" + "5f1c0a77b2d94e6c".repeat(4); far.near = listOf(NearDevice("A", OtherDevice.Kind.COMPUTER, "Laptop", true), NearDevice("9".repeat(64), OtherDevice.Kind.PHONE, null, false)); change() }
    private val made get() = listOf(MadeReport("1a2b3c4d5e6f", "Reported by the owner", now, "The photos stay grey", MadeReport.State.WAITING), MadeReport("2b3c4d5e6f1a", "Couldn't open", now - day, null, MadeReport.State.SENT), MadeReport("3c4d5e6f1a2b", "Couldn't move", now - 9 * day, null, MadeReport.State.NOT_SENT))
    private fun done(outcome: Reports.Outcome) = asked(Ask.ReportDone(outcome, Ask.Report(problem), "Couldn't show"))
    private fun files(kind: Kind, change: View.() -> Unit = {}) = view { page = Page.FILES; this.kind = kind; favorites = setOf(this@ScreensTest.files[0].path); if (kind != Kind.ALL) files = Loaded.Here(Listing(this@ScreensTest.files, 4)); change() }
    private val photos = listOf("Beach 014.jpg", "Sunset.jpg", "Portrait with a rather long name.png", "Lake.jpg", "Snow.webp", "Forest.jpg", "No picture.heic").mapIndexed { n, name -> CloudFile(name, "Trips/$name", false, 2_000_000L + n * 300_000, now - n * day) }
    /** Pictures as the app would give them, drawn here. */
    private fun painted(name: String, wide: Int, high: Int) = BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB).apply { createGraphics().run {
        val hue = (name.hashCode() and 0xff) / 255f
        paint = GradientPaint(0f, 0f, Color.getHSBColor(hue, .45f, .95f), 0f, high.toFloat(), Color.getHSBColor(hue + .12f, .6f, .55f)); fillRect(0, 0, wide, high)
        color = Color(255, 245, 220); fillOval(wide / 2, high / 5, high / 4, high / 4); color = Color(40, 60, 70); fillPolygon(intArrayOf(0, wide / 3, wide), intArrayOf(high, high / 2, high), 3); dispose()
    } }.toComposeImageBitmap()
    private object Pictured : Acts {
        lateinit var test: ScreensTest
        override suspend fun small(file: CloudFile, device: DeviceCard?) = if (file.name.endsWith("heic")) null else test.painted(file.name, 320, 214)
        override suspend fun look(file: CloudFile, device: DeviceCard?): Shown = when {
            file.name == "Broken.jpg" -> Shown.Not("It may be damaged, or of a kind this window can’t show. Try your usual program.", test.problem)
            file.name.endsWith("pdf") -> Shown.Pages(PdfPages(aPdf(3)))
            file.name.endsWith("mp4") -> Shown.Film(Player(test.sample("mp4")).also { test.film = it })
            file.name.endsWith("mp3") -> Shown.Film(Player(test.sample("m4a")))
            file.name.endsWith("docx") -> Shown.Text(listOf("Dear Asha,", "", "Thank you for the photos of the lake."), false, words = true)
            file.name.endsWith("txt") -> Shown.Text(listOf("Packing list", "", "Passport", "Sun cream", "A warm jumper for the evenings, because the coast gets cold as soon as the sun is down and the last bus back leaves early", "Charger"), true)
            else -> Shown.Photo(test.painted(file.name, 1500, 1000))
        }
    }
    @Volatile private var film: Player? = null
    /** A film of a second and a half, or its sound alone. */
    private fun sample(kind: String) = File.createTempFile("sample", ".$kind").apply { deleteOnExit(); writeBytes(java.util.Base64.getMimeDecoder().decode(ScreensTest::class.java.getResource("/check.$kind.txt")!!.readText())) }.toPath()
    private val acts: Acts = Pictured.also { it.test = this }
    private val new = NewVersion(Version(1, 0, 1), false); private val needed = NewVersion(Version(1, 0, 1), true)

    private fun draw(name: String, view: View, journey: Journey? = null, width: Int = 1080, height: Int = 666) = onWindowThread {
        val scene = ImageComposeScene(width, height, Density(1f)) { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, acts, journey) } }
        try {
            // Some of it settles over a few frames: places are measured first, then drawn from.
            var image = scene.render(0)
            if (name.startsWith("show-pdf")) { Thread.sleep(1_500); scene.render(50_000_000L); Thread.sleep(1_500) } // Its pages are drawn away from the window.
            // A film begins once its programs run, which takes longer on a busy computer.
            if (name.startsWith("show-film")) { val until = System.nanoTime() + 20_000_000_000; var frame = 0L
                while (film?.picture == null) { check(System.nanoTime() < until) { "The film shows no picture" }; Thread.sleep(50); scene.render(++frame * 1_000_000L) } }
            for (frame in 1..12) image = scene.render(frame * 100_000_000L)
            val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(folder, "$name.png").writeBytes(bytes)
            assertTrue(bytes.size > 6_000, "$name came out empty")
        } finally { scene.close(); film?.close(); film = null }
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
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { key(shown) { EnablitApp(all.getValue(shown), acts) } } }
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
        view.ask = Ask.About; mainClock.advanceTimeBy(600)
        onNodeWithText("Report this problem").performClick(); mainClock.advanceTimeBy(100)
        assertEquals(problem, reported)
    }

    /** For most people a log is only in the way: it goes along, and one sentence says so. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `a report goes with its words, and shows no log`() = runDesktopComposeUiTest(1080, 666) {
        val view = view(); var sent: Ask.Report? = null
        val acts = object : Acts by NoActs {
            override fun ask(what: Ask?) { view.ask = what }
            override fun problem(problem: AppProblem) = ask(Ask.Report(problem))
            override fun reportByHand() = problem(AppProblem("Reported by the owner", "MANUAL", ProblemKind.MANUAL))
            override fun sendReport(report: Ask.Report) { sent = report }
        }
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, acts) } }
        onNodeWithText("Report a problem").performClick(); waitForIdle()
        onNodeWithText("Send").performClick(); waitForIdle(); assertEquals(null, sent) // Not without a word.
        onNode(hasSetTextAction()).performTextInput("The photos stay grey"); onNodeWithText("Say which kind of computer this is").performClick(); waitForIdle()
        for (word in listOf("log", "See what")) assertTrue(onAllNodesWithText(word, substring = true).fetchSemanticsNodes().isEmpty(), word)
        onNodeWithText("Send").performClick(); waitForIdle()
        sent!!.draft.run { assertEquals(listOf<Any>("The photos stay grey", true), listOf(note, withComputer)) }
    }

    /** One click on every page, and back to following the computer when that shows the same. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `light and dark are one click away on every page`() = runDesktopComposeUiTest(1080, 666) {
        val view = view { look = ThemeMode.LIGHT; far.near = emptyList() }; val acts = object : Acts by NoActs { override fun chooseLook(mode: ThemeMode) { view.look = mode } }
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { EnablitApp(view, acts) } }
        for (page in Page.entries) {
            view.page = page; waitForIdle(); onNodeWithContentDescription("Turn it dark").performClick(); waitForIdle(); val dark = view.look
            onNodeWithContentDescription("Turn it light").performClick(); waitForIdle(); assertEquals(setOf(ThemeMode.SYSTEM) + if (dark == ThemeMode.SYSTEM) ThemeMode.LIGHT else ThemeMode.DARK, setOf(dark, view.look), page.name)
        }
    }

    /** The way to report is always in sight, and once: where the screen has a problem to say, its own report is there instead. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `every screen has a way to report a problem`() = runDesktopComposeUiTest(1080, 666) {
        val all = screens.filterValues { it.ask == null && it.phase != Phase.OPENING && it.stage != Stage.Awake }; var shown by mutableStateOf(all.keys.first())
        setContent { CompositionLocalProvider(LocalReduceMotion provides true) { key(shown) { EnablitApp(all.getValue(shown), acts) } } }
        val without = all.keys.filter { name -> shown = name; waitForIdle(); listOf("Report a problem", "Report this problem").all { onAllNodesWithText(it).fetchSemanticsNodes().isEmpty() } }
        assertEquals(emptyList(), without)
    }

    /** The word is drawn once and stays whole for a moment (2.2 s), then goes before the page comes (0.85 s). The screen stays as long as Enablit is still opening. A click ends it early, but not before that. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun `the loading screen shows until Enablit is open`() {
        fun opens(after: Long, click: Boolean = false, check: (Long, Boolean) -> Unit) = runDesktopComposeUiTest(1080, 666) {
            mainClock.autoAdvance = false
            val view = off(Stage.Resting) { phase = Phase.OPENING; welcomed = false }
            setContent { EnablitApp(view, NoActs) }
            for (at in 0L..4_500L step 100) {
                if (at == after) view.phase = Phase.OFF
                val loading = onAllNodes(hasContentDescription("Enablit is starting")).fetchSemanticsNodes().isNotEmpty()
                check(at, loading)
                if (click && at == 200L) onNodeWithContentDescription("Enablit is starting").performClick()
                mainClock.advanceTimeBy(100)
            }
            onNodeWithContentDescription("Turn on my cloud").assertExists()
        }
        opens(after = 100) { at, loading -> if (at <= 2_200) assertTrue(loading, "gone at $at") else if (at >= 3_200) assertTrue(!loading, "still there at $at") }
        opens(after = 3_000) { at, loading -> if (at <= 3_000) assertTrue(loading, "gone at $at") else if (at >= 4_000) assertTrue(!loading, "still there at $at") }
        opens(after = 100, click = true) { at, loading -> if (at >= 1_200) assertTrue(!loading, "still there at $at") }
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

/** A PDF with writing on every page. */
internal fun aPdf(pages: Int): ByteArray = PDDocument().use { pdf ->
    for (n in 1..pages) { val page = PDPage(); pdf.addPage(page)
        PDPageContentStream(pdf, page).use { it.beginText(); it.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 28f); it.newLineAtOffset(72f, 680f); it.showText("Tax 2025, page $n"); it.endText(); it.addRect(72f, 640f, 460f, 4f); it.fill() } }
    ByteArrayOutputStream().also { pdf.save(it) }.toByteArray()
}
