package com.pratham.cloudstorage.desktop.host

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InDownloadsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val folder by lazy { File(temporary.root.canonicalFile, "Downloads") }
    private fun save(name: String, text: String): String? = InDownloads(folder.toPath(), name, text.length.toLong()).run { open().use { it.write(text.toByteArray()) }; keep(); place }
    private fun seen() = folder.list().orEmpty().toSet()

    @Test fun `a file shows only when it is whole, and replaces nothing`() {
        val film = InDownloads(folder.toPath(), "film.mp4", 4)
        film.open().use { it.write(1); assertTrue(seen().single().startsWith(InDownloads.HIDDEN)); assertNull(film.place) }
        File(folder, "film.mp4").writeText("mine")
        film.keep()
        assertEquals(setOf("film.mp4", "film (2).mp4"), seen()); assertEquals("mine", File(folder, "film.mp4").readText()); assertEquals(File(folder, "film (2).mp4").path, film.place)
        val stopped = InDownloads(folder.toPath(), "other.txt", 1); stopped.open().close(); stopped.drop(); assertEquals(2, seen().size)
        assertFailsWith<IOException> { InDownloads(folder.toPath(), "huge.bin", Long.MAX_VALUE).open() }; assertEquals(2, seen().size)
    }

    /** The name comes from another device, which may be someone else's. */
    @Test fun `no name leads out of the folder or hides the file`() {
        for (name in listOf("../../evil.sh", "/etc/passwd", "..", ".", "", ".bashrc", "a/b\\c", "line\nbreak", "photo\u202Egpj.exe")) {
            val place = File(save(name, "x")!!)
            assertEquals(folder, place.parentFile, name); assertTrue(!place.name.startsWith(".") && place.name.none { it.isISOControl() || it == '\u202E' }, place.name)
        }
        assertEquals(listOf(folder.name), temporary.root.list()!!.toList())
    }

    @Test fun `names this computer can't hold are changed, the others stay as they are`() {
        assertEquals("Ünïcode – ok (1).pdf", InDownloads.nameHere("Ünïcode – ok (1).pdf", windows = true))
        assertEquals("_CON.txt", InDownloads.nameHere("CON.txt", windows = true)); assertEquals("CON.txt", InDownloads.nameHere("CON.txt", windows = false))
        assertEquals("a_b_.txt", InDownloads.nameHere("a:b?.txt", windows = true)); assertEquals("a_b?.txt", InDownloads.nameHere("a:b?.txt", windows = false))
        assertEquals("notes", InDownloads.nameHere("notes. . ", windows = true)); assertEquals("File", InDownloads.nameHere("  ", windows = true)); assertEquals("File", InDownloads.nameHere("", windows = false))
        val long = InDownloads.nameHere("😀".repeat(120) + ".jpeg", windows = false)
        assertTrue(long.endsWith("😀.jpeg") && long.toByteArray().size <= 230, long)
    }

    @Test fun `what an earlier crash left goes, what is under way stays`() {
        folder.mkdirs()
        val old = File(folder, "${InDownloads.HIDDEN}old${InDownloads.PART}").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }
        val now = File(folder, "${InDownloads.HIDDEN}now${InDownloads.PART}").apply { writeText("x") }
        save("a.txt", "a"); assertTrue(!old.exists() && now.exists())
    }

    @Test fun `a copy counts while it is there and whole`() {
        val place = save("a.txt", "four")!!
        assertEquals(place, InDownloads.stillThere(place, 4)?.toString()); assertNull(InDownloads.stillThere(place, 5)); assertNull(InDownloads.stillThere(null, 4))
        File(place).delete(); assertNull(InDownloads.stillThere(place, 4)); assertNull(InDownloads.stillThere("a\u0000b", 4))
    }
}
