package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.NodeSecurity
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val windows = System.getProperty("os.name").startsWith("Windows")
    private val file get() = temporary.root.toPath().resolve("store.json")

    @Test fun everyTypeComesBackAsItWas() {
        assertTrue(FileStore(file).edit().putString("s", "héllo \"\n🙂").putInt("i", 7).putLong("l", Long.MAX_VALUE).putBoolean("b", true).putString("gone", "x").commit())
        assertTrue(FileStore(file).edit().remove("gone").putString("none", null).commit())
        val again = FileStore(file)
        assertEquals("héllo \"\n🙂", again.getString("s", null)); assertEquals(7, again.getInt("i", 0))
        assertEquals(Long.MAX_VALUE, again.getLong("l", 0)); assertTrue(again.getBoolean("b", false))
        assertFalse(again.contains("gone")); assertFalse(again.contains("none")); assertEquals("d", again.getString("none", "d"))
        // As on the phone: asking for the wrong type is a mistake, not a default.
        assertFailsWith<ClassCastException> { again.getInt("s", 0) }
    }

    @Test fun aDamagedFileIsReportedAndLeftAsItIs() {
        for (broken in listOf("", "{", "[]", """{"version":2,"values":{}}""", """{"version":1}""", """{"version":1,"values":{"a":{"string":"x"""")) {
            Files.write(file, broken.toByteArray())
            val store = FileStore(file)
            assertFailsWith<StoreDamaged>(broken) { store.usable() }
            assertFailsWith<StoreDamaged>(broken) { store.getString("a", null) }
            assertFalse(store.edit().putString("a", "b").commit(), broken)
            // What must not happen: the owner's account replaced by an empty one.
            assertFailsWith<Exception>(broken) { NodeSecurity.establishLocalOwner(store, "owner", "a long password") }
            assertEquals(broken, String(Files.readAllBytes(file)))
            store.clear()
            NodeSecurity.resetLocalOwner(store)
            assertNull(store.usable().getString("a", null))
        }
    }

    @Test fun aSaveThatFailsSaysSoAndChangesNothing() {
        assumeFalse("folder permissions work differently on Windows", windows)
        val store = FileStore(file); assertTrue(store.edit().putString("a", "1").commit())
        val folder = file.parent; val before = Files.getPosixFilePermissions(folder)
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-x------"))
        try { assertFalse(store.edit().putString("a", "2").commit()) } finally { Files.setPosixFilePermissions(folder, before) }
        assertEquals("1", store.getString("a", null)); assertEquals("1", FileStore(file).getString("a", null))
        assertTrue(store.edit().putString("a", "3").commit()); assertEquals("3", FileStore(file).getString("a", null))
    }

    @Test fun aSaveWaitsForAProgramThatHoldsTheFile() {
        assumeTrue("only Windows keeps a file from being replaced while it is open", windows)
        val store = FileStore(file); assertTrue(store.edit().putString("a", "1").commit())
        // Opened without the right to delete, as other Windows programs do; Java's own ways of opening give it.
        val held = java.io.RandomAccessFile(file.toFile(), "r")
        val release = Thread { Thread.sleep(150); held.close() }.apply { start() }
        assertTrue(store.edit().putString("a", "2").commit()); release.join()
        assertEquals("2", FileStore(file).getString("a", null))
    }

    @Test fun onlyThisAccountMayReadIt() {
        assumeFalse("inherited from %LOCALAPPDATA% on Windows", windows)
        val folder = temporary.root.toPath().resolve("data").also { Files.createDirectory(it, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwxr-xr-x"))) }
        PrivateFiles.folder(folder)
        assertTrue(FileStore(folder.resolve("s.json")).edit().putInt("a", 1).commit())
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(folder)))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(folder.resolve("s.json"))))
        assertEquals(1, filesIn(folder).size, "no temporary file is left")
    }
}
