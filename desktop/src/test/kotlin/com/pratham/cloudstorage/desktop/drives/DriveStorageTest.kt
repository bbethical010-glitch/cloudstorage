package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.BinItemNotFoundException
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.SearchQuery
import com.pratham.cloudstorage.StorageNotAnsweringException
import com.pratham.cloudstorage.StorageRefusal
import com.pratham.cloudstorage.resolveFilePath
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What only a computer's file system does: links, junctions, its own clutter, and names it bends. */
class DriveStorageTest {
    @get:Rule val temporary = TemporaryFolder()
    private val drives = mutableListOf<TestDrive>()
    @After fun stop() = drives.forEach { it.scope.cancel() }
    private fun drive(fileSystem: String = "APFS", folder: String = "") = TestDrive(temporary.newFolder(), fileSystem, folder).also { drives += it; it.check() }
    private fun path(raw: String) = CanonicalStoragePath.parse(raw)
    private fun DriveStorage.names(folder: String = "") = list(folderId(folder)!!).map { it.name }.toSet()
    private val id = "0123456789abcdef0123456789abcdef"

    /** A link on macOS, a junction on Windows (which needs no special rights and says it is an ordinary folder). */
    private fun link(from: File, to: File) {
        if (DriveNames.onWindows) assertEquals(0, ProcessBuilder("cmd", "/c", "mklink", "/J", from.path, to.path).start().waitFor())
        else Files.createSymbolicLink(from.toPath(), to.toPath())
    }

    /** Windows refuses while the search is reading the folder, so it is tried for a moment. */
    private fun move(from: File, to: File) {
        val until = System.currentTimeMillis() + 5_000
        while (!from.renameTo(to)) { assertTrue(System.currentTimeMillis() < until, "$from could not be moved"); Thread.sleep(20) }
        drives.forEach { it.swaps++ }
    }

    @Test fun aLinkIsNeverFollowedListedOrServed() {
        val drive = drive(); val storage = drive.storage
        val outside = File(drive.mount.parentFile, "Private papers").apply { mkdir() }
        File(outside, "secret.txt").writeText("secret"); File(drive.mount, "Real").mkdir(); File(drive.mount, "Real/a.txt").writeText("a")
        link(File(drive.mount, "Way out"), outside); link(File(drive.mount, "Real/Loop"), drive.mount); link(File(drive.mount, "Other name"), File(drive.mount, "Real"))
        assertEquals(setOf("Real"), storage.names()); assertEquals(setOf("a.txt"), storage.names("Real"))
        for (way in listOf("Way out", "Way out/secret.txt", "Real/Loop", "Real/Loop/Real/a.txt", "Other name/a.txt")) {
            assertNull(storage.entry(path(way)), way); assertNull(storage.input(path(way)), way); assertNull(resolveFilePath(storage.root()!!, way), way)
        }
        assertNull(storage.folderId("Way out")); assertNull(storage.stage(path("Way out"), "new.txt")); assertFalse(storage.mkdir(path("Way out/New")))
        assertEquals(StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE, storage.refusal(path("Way out/new.txt"), 1))
        assertEquals(listOf("secret.txt"), outside.list()!!.toList())
    }

    @Test fun erasingAFolderLeavesWhatItsLinksPointTo() {
        val drive = drive()
        val outside = File(drive.mount.parentFile, "Family photos").apply { mkdir() }; File(outside, "wedding.jpg").writeText("only copy")
        File(drive.mount, "Old/Deep").mkdirs(); File(drive.mount, "Old/Deep/a.txt").writeText("a")
        link(File(drive.mount, "Old/Deep/Way out"), outside)
        assertTrue(drive.storage.moveIntoBin(path("Old"), id)); assertTrue(drive.storage.erase(id))
        assertFalse(File(drive.mount, ".trash/$id").exists())
        assertEquals("only copy", File(outside, "wedding.jpg").readText())
    }

    @Test fun theComputersOwnFoldersStayOffline() {
        val drive = drive(); val storage = drive.storage
        for (name in listOf(".Trashes/501", ".Spotlight-V100", "System Volume Information", "\$RECYCLE.BIN/S-1-5")) File(drive.mount, name).mkdirs()
        File(drive.mount, ".Trashes/501/deleted.txt").writeText("deleted on the Mac"); File(drive.mount, "Docs/System Volume Information").mkdirs()
        assertEquals(setOf("Docs"), storage.names())
        assertNull(storage.input(path(".Trashes/501/deleted.txt"))); assertNull(storage.entry(path(".trashes/501/deleted.txt")))
        assertNull(storage.root()!!.createFolder("\$Recycle.Bin")); assertEquals(StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE, storage.refusal(path(".fseventsd/x"), 1))
        assertEquals(setOf("System Volume Information"), storage.names("Docs"), "an ordinary folder further down")
    }

    @Test fun whatMacosWritesBesideAFileIsNotShown() {
        val drive = drive(); val storage = drive.storage
        for (name in listOf("a.txt", "._a.txt", "._alone.txt", ".DS_Store", "Thumbs.db", ".hidden")) File(drive.mount, name).writeText(name)
        assertEquals(setOf("a.txt", "._alone.txt", ".hidden"), storage.names())
        assertEquals(setOf("a.txt", "._alone.txt", ".DS_Store", "Thumbs.db", ".hidden"), storage.root()!!.children().map { it.name }.toSet())
    }

    @Test fun aNameInAnotherSpellingIsTakenAndSaysSo() {
        val drive = drive(); val storage = drive.storage
        File(drive.mount, "Photos").mkdir(); File(drive.mount, "Photos/Sun.jpg").writeText("sun")
        assumeTrue("needs a drive that ignores case", File(drive.mount, "photos/SUN.JPG").exists())
        assertEquals(StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE, storage.refusal(path("Photos/sun.JPG"), 1))
        assertEquals(StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE, storage.refusal(path("photos/new.jpg"), 1))
        assertNull(storage.refusal(path("Photos/new.jpg"), 1)); assertNull(storage.refusal(path("Photos/New/Deep/new.jpg"), 1))
        assertNull(storage.stage(path("Photos"), "SUN.jpg")); assertFalse(storage.mkdir(path("PHOTOS"))); assertNull(storage.root()!!.createFolder("photos"))
        assertTrue("sun.JPG" in storage.childNames(path("Photos"))!!, "put back beside it, it needs another name")
        // Changing only the spelling is a real rename.
        assertTrue(storage.rename(path("Photos/Sun.jpg"), path("Photos/sun.jpg")))
        assertEquals(listOf("sun.jpg"), File(drive.mount, "Photos").list()!!.toList()); assertEquals("sun", File(drive.mount, "Photos/sun.jpg").readText())
        assertTrue(storage.root()!!.child("Photos")!!.renameTo("photos")); assertEquals(setOf("photos"), storage.names())
    }

    /** Browsers on a Mac send "é" as two letters. */
    @Test fun anAccentedNameIsOneNameHoweverItIsWritten() {
        assumeTrue(System.getProperty("os.name").startsWith("Mac"))
        val storage = drive().storage; val two = "cafe\u0301.txt"; val one = "caf\u00e9.txt"
        val staged = storage.stage(path(""), two)!!; staged.output.use { it.write(1) }; assertTrue(staged.commit())
        assertNotNull(storage.entry(path(two))); assertNotNull(storage.entry(path(one))); assertNotNull(resolveFilePath(storage.root()!!, two))
        assertEquals(setOf(one), storage.names()); assertNull(storage.stage(path(""), one))
    }

    @Test fun aFileThatCanNeverFitIsRefusedBeforeItIsSent() {
        val fat = drive("MS-DOS FAT32").storage; val fourGb = 4L * 1024 * 1024 * 1024
        assertEquals(StorageRefusal.FILE_TOO_BIG_FOR_DRIVE, fat.refusal(path("film.mkv"), fourGb))
        assertTrue(fat.refusal(path("film.mkv"), fourGb - 1).let { it == null || it == StorageRefusal.DRIVE_FULL })
        assertEquals(StorageRefusal.DRIVE_FULL, drive("ExFAT").storage.refusal(path("film.mkv"), Long.MAX_VALUE))
        assertNull(drive("ExFAT").storage.refusal(path("film.mkv"), 1))
    }

    @Test fun namesAWindowsComputerCannotOpenAreRefusedOnSharedDrives() {
        val bad = listOf("CON", "nul.txt", "com1.log", "LPT\u00B9", "a:b.txt", "what?.txt", "dot.", "space ", "a\u0007b", "x".repeat(256))
        for (name in bad) assertFalse(DriveNames.windowsHolds(name), name)
        for (name in listOf("CONcert.txt", "a.CON", "com10", ".hidden", "naïve – file.txt", "x".repeat(255))) assertTrue(DriveNames.windowsHolds(name), name)
        for (name in bad) for (system in listOf("MS-DOS FAT32", "ExFAT", "NTFS")) assertFalse(DriveNames.canCreate(name, system, windows = false), "$name on $system")
        assertTrue(DriveNames.canCreate("what?.txt", "APFS", windows = false)); assertFalse(DriveNames.canCreate("what?.txt", "APFS", windows = true))
        // What reaches a reserved folder by another name on Windows must not even be looked up there.
        for (name in listOf(".trash ", ".trash.", ".trash::\$INDEX_ALLOCATION", "CON")) assertFalse(DriveNames.canLookUp(name, windows = true), name)
        val storage = drive("ExFAT").storage
        assertEquals(StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE, storage.refusal(path("New/what?.txt"), 1))
        assertNull(storage.root()!!.createFolder("CON")); assertNull(storage.stage(path(""), "dot."))
    }

    @Test fun onlyTheChosenFolderIsOnline() {
        val work = temporary.newFolder(); File(work, "PEN/Shared/Trip").mkdirs(); File(work, "PEN/Mine").mkdirs(); File(work, "PEN/Mine/a.txt").writeText("mine")
        val drive = TestDrive(work, folder = "Shared").also { drives += it; it.check() }
        assertEquals(setOf("Trip"), drive.storage.names()); assertNull(drive.storage.entry(path("Mine/a.txt")))
        assertTrue(drive.storage.moveIntoBin(path("Trip"), id)); assertTrue(File(work, "PEN/Shared/.trash/$id/Trip").isDirectory)
    }

    @Test fun addressesSayNothingAboutThisComputer() {
        val drive = drive(); File(drive.mount, "Photos").mkdir()
        val shown = drive.storage.list(drive.storage.folderId("")!!).single().id + drive.storage.folderId("Photos") + drive.storage.rootId
        assertFalse(drive.mount.path in shown); assertEquals("drive:/Photosdrive:/Photosdrive:pen-1/", shown)
    }

    @Test fun aPulledDriveIsAnErrorEverywhereAndNeverAnEmptyOne() {
        val drive = drive(); val storage = drive.storage
        File(drive.mount, "a.txt").writeText("a"); File(drive.mount, "Photos").mkdir()
        val kept = storage.bin.moveToBin("a.txt", null, null)
        val root = storage.root()!!; val photos = storage.folderId("Photos")!!
        val away = File(drive.mount.parentFile, "away"); move(drive.mount, away)
        // The computer keeps an empty folder of that name, as macOS sometimes does.
        drive.mount.mkdir(); drive.plugged = emptyList(); Thread.sleep(60)
        assertFalse(storage.available()); assertNull(storage.root()); assertEquals("DRIVE_UNPLUGGED", storage.unavailableCode)
        val asks: List<Pair<String, () -> Unit>> = listOf(
            "list" to { storage.list(photos) }, "find" to { storage.folderId("Photos") }, "children" to { root.children() }, "entry" to { storage.entry(path("a.txt")) },
            "read" to { storage.input(path("a.txt")) }, "names" to { storage.childNames(path("")) }, "folder" to { storage.mkdir(path("New")) },
            "stage" to { storage.stage(path(""), "new.txt") }, "erase" to { storage.erase(kept.id) }, "bins" to { storage.binFolders() },
            "refusal" to { storage.refusal(path("b.txt"), 1) }, "bin" to { storage.moveIntoBin(path("Photos"), id) })
        for ((what, ask) in asks) assertFailsWith<StorageNotAnsweringException>(what) { ask() }
        assertFailsWith<StorageNotAnsweringException> { storage.bin.purgeExpired() }
        assertEquals(listOf(kept.id), storage.bin.entries().map { it.id }, "the Bin still knows what is on the drive")
        assertEquals(emptyList(), drive.mount.list()!!.toList(), "nothing was written to the computer's own disk")
        assertEquals(0L, storage.capacity().totalBytes)

        drive.check(); assertEquals(DriveState.UNPLUGGED, drive.hosting.state.value)
        // Back under another path: the same drive, the same Bin.
        drive.info = drive.info.copy(mountPoint = away.path); drive.plugged = null; drive.check()
        assertTrue(storage.available()); assertEquals("a.txt", storage.bin.entries().single().name)
        assertTrue(storage.restore(kept.id, "a.txt", path(""), "a.txt")); assertEquals("a", File(away, "a.txt").readText())
        assertFailsWith<BinItemNotFoundException> { storage.bin.moveToBin("nothing", null, null) }
    }

    @Test fun anUploadCutOffByAPulledDriveLeavesNoFileAndIsTidiedUp() {
        assumeTrue("Windows can't move a folder with an open file; RealVolumeTest pulls a real volume there", !DriveNames.onWindows)
        val drive = drive(); val storage = drive.storage
        val staged = storage.stage(path(""), "film.mp4")!!; staged.output.write(ByteArray(100_000))
        val away = File(drive.mount.parentFile, "away"); move(drive.mount, away); drive.plugged = emptyList(); drive.check()
        assertFailsWith<StorageNotAnsweringException> { staged.commit { true } }
        staged.abort() // Not a failure of the upload: it can be finished once the drive is back.
        assertEquals(1, away.list()!!.size); assertTrue(away.list()!!.single().startsWith(".partial_share_"))
        drive.info = drive.info.copy(mountPoint = away.path); drive.plugged = null; drive.check()
        val until = System.currentTimeMillis() + 5_000
        while (away.list()!!.isNotEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
        assertEquals(emptyList(), away.list()!!.toList())
        val again = storage.stage(path(""), "film.mp4")!!; again.output.use { it.write(1) }; storage.tidyUp()
        assertTrue(again.commit { true }, "tidying up leaves running uploads alone"); assertEquals(1L, File(away, "film.mp4").length())
    }

    @Test fun afterACrashTheJournalCanStillThrowAwayTheHiddenFile() {
        val drive = drive(); val storage = drive.storage
        val identity = storage.stage(path(""), "film.mp4")!!.identity!!
        val restarted = DriveHosting(DriveChoice("pen-1", "", "Pen drive"), drive.data, drive.scope, drive.mutex, { DriveLook(listOf(drive.info)) }).apply { check() }.storage
        assertFalse(restarted.discardStaged("drive:other/\n.partial_share_x", path("film.mp4"))); assertFalse(restarted.discardStaged(drive.storage.rootId + "\na.txt", path("film.mp4")))
        File(drive.mount, "film.mp4").writeText("complete after all"); assertFalse(restarted.discardStaged(identity, path("film.mp4")))
        File(drive.mount, "film.mp4").delete()
        assertTrue(restarted.discardStaged(identity, path("film.mp4"))); assertEquals(emptyList(), drive.mount.list()!!.toList())
    }

    /** Seen once in a full run: tidying up took the file away between two looks at it. It is "not there", not an error. */
    @Test fun aFileThatGoesAwayWhileItIsLookedAtIsNotThere() {
        assumeTrue("The second look is only taken off Windows, where a file being deleted answers \"access denied\" instead", !DriveNames.onWindows)
        val drive = drive(); val file = File(drive.mount, "a.txt"); val until = System.nanoTime() + 1_500_000_000
        val other = kotlin.concurrent.thread { while (System.nanoTime() < until) { file.writeText("x"); file.delete() } }
        try { while (System.nanoTime() < until) drive.storage.entry(path("a.txt")) } finally { other.join() }
    }

    @Test fun anotherDriveInTheSamePlaceIsNotServed() {
        val drive = drive(); File(drive.mount, "mine.txt").writeText("mine")
        val other = File(drive.mount.parentFile, "other").apply { mkdir() }; File(other, "theirs.txt").writeText("theirs")
        move(drive.mount, File(drive.mount.parentFile, "away")); move(other, drive.mount)
        drive.plugged = listOf(drive.info.copy(id = "pen-2")); Thread.sleep(60)
        assertFalse(drive.storage.available()); drive.check()
        assertEquals(DriveState.UNPLUGGED, drive.hosting.state.value)
        assertFailsWith<StorageNotAnsweringException> { drive.storage.input(path("theirs.txt")) }
    }

    @Test fun searchFindsFilesButNotTheBinAndStopsPolitelyOnAHugeDrive() = runBlocking {
        val drive = drive(); val storage = drive.storage
        for (name in listOf("Trip/beach.jpg", "Trip/Deep/BEACH2.jpg", ".trash/$id/beach3.jpg", "notes.txt")) File(drive.mount, name).apply { parentFile.mkdirs(); writeText("x") }
        drive.hosting.search.buildIndex()
        assertEquals(setOf("Trip/beach.jpg", "Trip/Deep/BEACH2.jpg"), drive.hosting.search.search(SearchQuery("beach")) { true }.first.map { it.path }.toSet())
        assertTrue(drive.hosting.search.complete)
        val small = DriveSearch(storage, drive.scope, maxFiles = 1); small.buildIndex()
        assertEquals(listOf("notes.txt"), small.recent(10) { true }.map { it.path }); assertFalse(small.complete)
        // A pulled drive keeps the list it had.
        drive.plugged = emptyList(); move(drive.mount, File(drive.mount.parentFile, "away")); drive.hosting.search.buildIndex()
        assertEquals(2, drive.hosting.search.search(SearchQuery("beach")) { true }.second)
    }

    @Test fun aReadCutOffByAPulledOrEjectedDriveFails() {
        val drive = drive(); File(drive.mount, "film.mp4").writeBytes(ByteArray(1_000_000))
        val reading = drive.storage.input(path("film.mp4"))!!; assertEquals(0, reading.read())
        drive.storage.closeFiles(10)
        assertFailsWith<IOException> { reading.read(ByteArray(10)) }
    }
}
