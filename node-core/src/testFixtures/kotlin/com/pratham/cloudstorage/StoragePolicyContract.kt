package com.pratham.cloudstorage

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What every host's storage must do, whatever is behind it: SAF on the phone (`SafStoragePolicyTest` in `:app`), a drive
 * on a Mac or Windows computer (`DriveStoragePolicyTest` in `:desktop`). The routes rely on exactly this.
 */
abstract class StoragePolicyContract {
    /** The real folder behind the storage, to look at what happened. */
    abstract val folder: File
    abstract val host: HostStorage
    abstract val files: OfflineStorage
    abstract val binStorage: BinStorage

    protected fun path(raw: String) = CanonicalStoragePath.parse(raw)
    protected fun put(name: String, text: String = name) = File(folder, name).apply { parentFile.mkdirs(); writeText(text) }
    private fun text(name: String) = File(folder, name).readText()
    private val id = "0123456789abcdef0123456789abcdef"

    @Test fun listsNamesSizesAndKinds() {
        put("Photos/sun.jpg", "12345"); put("Photos/Trip/a.txt", "a")
        val rows = host.list(host.folderId("Photos")!!).associateBy { it.name }
        assertEquals(setOf("sun.jpg", "Trip"), rows.keys)
        assertEquals(5L, rows.getValue("sun.jpg").size)
        assertEquals(false to true, rows.getValue("sun.jpg").isDirectory to rows.getValue("Trip").isDirectory)
        assertEquals("image/jpeg", rows.getValue("sun.jpg").mimeType)
        assertEquals(setOf("sun.jpg", "Trip"), files.children(path("Photos")).map { it.name }.toSet())
        assertEquals("Photos/sun.jpg", files.entry(path("Photos/sun.jpg"))!!.path)
        val node = resolveFilePath(host.root()!!, "Photos/sun.jpg")!!
        assertEquals(listOf(true, false, 5L), listOf(node.isFile, node.isDirectory, node.size))
        assertEquals("12345", node.input()!!.use { it.reader().readText() })
        assertEquals("12345", files.input(path("Photos/sun.jpg"))!!.use { it.reader().readText() })
    }

    @Test fun whatIsNotThereIsNull() {
        put("Photos/sun.jpg")
        assertNull(host.folderId("Nowhere")); assertNull(files.entry(path("Photos/moon.jpg"))); assertNull(files.input(path("Photos/moon.jpg")))
        assertNull(binStorage.item(path("Photos/moon.jpg"))); assertNull(binStorage.childNames(path("Nowhere")))
        assertNull(resolveFilePath(host.root()!!, "Photos/moon.jpg"))
        assertNull(files.input(path("Photos")), "a folder has no contents to read")
    }

    /** The role checks saw one name, so the storage may not answer for another. */
    @Test fun namesAreExact() {
        put("Photos/Sun.jpg")
        for (other in listOf("photos/Sun.jpg", "Photos/sun.jpg", "PHOTOS/SUN.JPG")) {
            assertNull(resolveFilePath(host.root()!!, other), other)
            assertNull(files.entry(path(other)), other); assertNull(files.input(path(other)), other)
        }
        assertNull(host.folderId("photos"))
    }

    @Test fun nothingLeadsOutOfTheFolder() {
        val outside = File(folder.parentFile, "outside.txt").apply { writeText("not on the drive") }
        for (bad in listOf("../outside.txt", "a/../../outside.txt", "..\\outside.txt")) assertFailsWith<IllegalArgumentException>(bad) { path(bad) }
        val root = host.root()!!
        for (bad in listOf("..", ".", "../outside.txt")) {
            assertNull(root.child(bad)?.takeIf { it.isFile && it.exists() }, bad)
        }
        assertNull(host.folderId("../"))
        assertEquals("not on the drive", outside.readText())
    }

    @Test fun aFileAppearsOnlyWhenItIsComplete() {
        File(folder, "Inbox").mkdir()
        val staged = assertNotNull(files.stage(path("Inbox"), "film.mp4"))
        staged.output.use { it.write("whole film".toByteArray()) }
        assertFalse(File(folder, "Inbox/film.mp4").exists())
        for (row in host.list(host.folderId("Inbox")!!)) {
            assertFalse(StorageAccessPolicy.canAccess("OWNER", "owner", "Inbox/${row.name}"), "${row.name} is shown before it is complete")
        }
        assertEquals("whole film", staged.input()!!.use { it.reader().readText() })
        assertTrue(staged.commit { true })
        assertEquals("whole film", text("Inbox/film.mp4"))
        assertEquals(listOf("film.mp4"), File(folder, "Inbox").list()!!.filter { !it.startsWith("._") })
    }

    @Test fun aGivenUpFileLeavesNothing() {
        File(folder, "Inbox").mkdir()
        val staged = files.stage(path("Inbox"), "film.mp4")!!
        staged.output.write(1); staged.abort()
        assertEquals(emptyList(), File(folder, "Inbox").list()!!.toList())
    }

    @Test fun aNewFileNeverReplacesOne() {
        put("Inbox/film.mp4", "old")
        assertNull(files.stage(path("Inbox"), "film.mp4"))
        val staged = files.stage(path("Inbox"), "other.mp4")!!
        staged.output.use { it.write("new".toByteArray()) }
        put("Inbox/other.mp4", "came first")
        assertFalse(staged.commit { true }); staged.abort()
        assertEquals("came first", text("Inbox/other.mp4"))
        assertEquals(setOf("film.mp4", "other.mp4"), File(folder, "Inbox").list()!!.filter { !it.startsWith("._") }.toSet())
    }

    @Test fun losingPermissionAtTheLastMomentPublishesNothing() {
        File(folder, "Inbox").mkdir()
        val staged = files.stage(path("Inbox"), "film.mp4")!!
        staged.output.use { it.write(1) }
        assertFailsWith<StorageDeniedException> { staged.commit { false } }
        staged.abort()
        assertEquals(emptyList(), File(folder, "Inbox").list()!!.toList())
    }

    @Test fun foldersAreMadeOnceAndRenamed() {
        assertTrue(files.mkdir(path("New"))); assertFalse(files.mkdir(path("New")))
        assertNotNull(host.root()!!.createFolder("Second")); assertTrue(File(folder, "Second").isDirectory)
        put("New/a.txt", "a"); put("taken.txt", "taken")
        assertTrue(files.rename(path("New/a.txt"), path("New/b.txt"))); assertEquals("a", text("New/b.txt"))
        assertFalse(files.rename(path("New"), path("Second"))); assertTrue(File(folder, "New/b.txt").exists())
        assertFalse(files.rename(path("New/b.txt"), path("b.txt")), "a rename stays in its folder")
        assertTrue(host.root()!!.child("New")!!.renameTo("Newer")); assertEquals("a", text("Newer/b.txt"))
    }

    @Test fun aMoveKeepsTheContents() {
        put("From/a.txt", "a"); File(folder, "To").mkdir()
        val root = host.root()!!; val from = root.child("From")!!
        assertTrue(from.child("a.txt")!!.moveTo(from, root.child("To")!!))
        assertEquals("a", text("To/a.txt")); assertFalse(File(folder, "From/a.txt").exists())
    }

    @Test fun theBinTakesGivesBackAndErases() {
        put("Trip/day1/a.txt", "a"); put("Trip/day1/b.txt", "b")
        assertEquals(BinStorage.Item("day1", true, 0L), binStorage.item(path("Trip/day1")))
        assertTrue(binStorage.moveIntoBin(path("Trip/day1"), id))
        assertFalse(File(folder, "Trip/day1").exists()); assertEquals("b", text(".trash/$id/day1/b.txt"))
        assertEquals(listOf(id), binStorage.binFolders().map { it.first })
        assertTrue(File(folder, "Trip").delete() || File(folder, "Trip").list()!!.all { it.startsWith("._") })
        assertTrue(binStorage.restore(id, "day1", path("Trip"), "day1 (restored)"))
        assertEquals("a", text("Trip/day1 (restored)/a.txt"))
        assertTrue(binStorage.erase(id)); assertFalse(File(folder, ".trash/$id").exists())
        assertTrue(binStorage.erase(id), "already gone")
        assertTrue(File(folder, "Trip/day1 (restored)/b.txt").exists())
        assertFalse(binStorage.moveIntoBin(path("Trip/nothing"), id))
    }

    @Test fun anEarlierBinIsUsedInItsOwnSpelling() {
        put(".Trash/kept.txt", "from an older app"); put("a.txt", "a")
        assertTrue(binStorage.moveIntoBin(path("a.txt"), id))
        assertEquals(listOf(".Trash"), folder.list()!!.filter { it.equals(".trash", ignoreCase = true) })
        assertEquals("from an older app", text(".Trash/kept.txt")); assertEquals("a", text(".Trash/$id/a.txt"))
    }

    @Test fun everythingIsNamedByTheChosenFolder() {
        assertTrue(host.rootId.isNotBlank()); assertTrue(host.available()); assertNotNull(host.root())
        assertEquals("application/pdf", host.mimeTypeForExtension("pdf") ?: "application/pdf")
    }
}
