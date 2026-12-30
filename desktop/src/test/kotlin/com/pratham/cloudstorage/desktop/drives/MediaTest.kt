package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.desktop.app.Player
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** iPhone photos, films and songs, with the programs the app brings along. */
class MediaTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun sample(name: String) = Base64.getMimeDecoder().decode(MediaTest::class.java.getResource("/check.$name.txt")!!.readText())
    private fun file(name: String, bytes: ByteArray) = File(temporary.root, name).apply { writeBytes(bytes) }.toPath()
    private fun until(what: String, seconds: Int = 20, met: () -> Boolean) { val end = System.nanoTime() + seconds * 1_000_000_000L; while (!met()) { assertTrue(System.nanoTime() < end, what); Thread.sleep(20) } }

    @Test fun `an iPhone photo stands upright, under whatever name`() {
        assertTrue(Media.isPhoto("IMG_1.HEIC") && Pictures.canShow("IMG_1.HEIC") && !Media.isPhoto("a.jpg"))
        for (name in listOf("IMG_1.HEIC", "sent by a phone.jpg", "ü ’ 写真.heic", "-Z.heic")) {
            val path = file(name, sample("heic"))
            val seen = path.toFile().inputStream().use { Pictures.read(name, it, 48) { path } }
            assertEquals(32 to 48, seen.width to seen.height, name)
            assertTrue(seen.getRGB(16, 10).let { (it shr 16 and 0xff) > (it and 0xff) } && seen.getRGB(16, 38).let { (it shr 16 and 0xff) < (it and 0xff) }, name)
        }
        assertEquals(64, Media.photo(file("a.heic", sample("heic")), 2_000).width, "never larger than it is")
        assertTrue(temporary.root.list()!!.none { it.endsWith(".tmp") })
    }

    @Test fun `a photo with another name inside is still read`() {
        val png = java.io.ByteArrayOutputStream().also { ImageIO.write(java.awt.image.BufferedImage(30, 20, 1), "png", it) }.toByteArray()
        assertEquals(30, Pictures.read("a.heic", png.inputStream(), 100) { error("not asked") }.width)
    }

    @Test fun `a film says what it is and gives a small picture`() {
        val film = file("a.mp4", sample("mp4"))
        Media.facts(film).let { assertEquals(64 to 48, it.width to it.height); assertTrue(it.sound && it.seconds in 1.3..1.8, "$it") }
        assertEquals(32, ImageIO.read(Media.still(film, 32).inputStream()).width)
        assertEquals(1280 to 720, Media.inside(3840, 2160, 1280, 800)); assertEquals(64 to 48, Media.inside(64, 48, 1280, 800)); assertEquals(450 to 800, Media.inside(1080, 1920, 1280, 800))
    }

    /** An MP3 of a few silent moments, with [cover] inside it as music programs write it. */
    private fun song(cover: ByteArray?): ByteArray {
        fun size(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
        val picture = cover?.let { byteArrayOf(0) + "image/png".toByteArray() + byteArrayOf(0, 3, 0) + it }
        val frame = picture?.let { "APIC".toByteArray() + size(it.size) + byteArrayOf(0, 0) + it } ?: ByteArray(0)
        val moment = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64) + ByteArray(413)
        return "ID3".toByteArray() + byteArrayOf(4, 0, 0) + size(frame.size) + frame + (1..40).fold(ByteArray(0)) { all, _ -> all + moment }
    }
    @Test fun `a song shows the cover inside it`() = runBlocking {
        val png = java.io.ByteArrayOutputStream().also { ImageIO.write(java.awt.image.BufferedImage(300, 300, 1), "png", it) }.toByteArray()
        assertEquals(100, ImageIO.read(Media.cover(file("a.mp3", song(png)), 100).inputStream()).width)
        assertFailsWith<IOException> { Media.cover(file("plain.mp3", song(null)), 100) }
        val drive = TestDrive(temporary.newFolder()); drive.check()
        try {
            File(drive.mount, "a.mp3").writeBytes(song(png)); File(drive.mount, "plain.mp3").writeBytes(song(null))
            assertNotNull(drive.storage.root()!!.child("a.mp3")!!.thumbnail(100)); assertEquals(null, drive.storage.root()!!.child("plain.mp3")!!.thumbnail(100))
        } finally { drive.scope.cancel() }
    }

    @Test fun `a file that isn't what it says opens nothing else`() {
        val other = file("secret.mp4", sample("mp4"))
        for (bytes in listOf("#EXTM3U\n#EXTINF:1,\nfile:$other\n".toByteArray(), "ffconcat version 1.0\nfile '$other'\n".toByteArray(), "no film at all".toByteArray(), ByteArray(0), sample("mp4").copyOf(700))) {
            val film = file("bad.mp4", bytes)
            assertFailsWith<IOException> { Media.facts(film) }; assertFailsWith<IOException> { Media.still(film, 100) }
        }
        for (bytes in listOf(sample("heic").copyOf(200), "no".toByteArray())) assertFailsWith<IOException> { Media.photo(file("bad.heic", bytes), 100) }
        assertFailsWith<IOException> { Media.facts(File(temporary.root, "gone.mp4").toPath()) }
    }

    @Test fun `it plays to its end, stops, and goes elsewhere`() {
        Player(file("a.mp4", sample("mp4"))).use { player ->
            player.play(); until("a picture") { player.picture != null }; assertTrue(player.playing)
            until("the end") { !player.playing }; assertTrue(!player.broken && player.at > 1.2, "at ${player.at}")
            player.seek(0.5); until("the picture there") { player.at in 0.4..0.7 }; Thread.sleep(300); assertTrue(player.at < 0.7 && !player.playing, "it stays at ${player.at}")
            player.play(); until("on from there") { player.at > 0.9 }; player.pause(); Thread.sleep(150); val stopped = player.at; Thread.sleep(300); assertEquals(stopped, player.at)
            player.play(); until("the end again") { !player.playing }; player.play(); until("from the start") { player.at < 0.8 && player.playing }
        }
    }

    @Test fun `a drive is let go of while a film from it is open`() = runBlocking {
        val drive = TestDrive(temporary.newFolder()); drive.check()
        try {
            File(drive.mount, "a.mp4").writeBytes(sample("mp4"))
            assertNotNull(drive.storage.root()!!.child("a.mp4")!!.thumbnail(100))
            val open = Media.pictures(drive.storage.onThisComputer(CanonicalStoragePath.parse("a.mp4"))!!, 0.0, 1280, 960, 30); assertTrue(open.out.read() >= 0)
            assertEquals(EjectResult.SAFE_TO_UNPLUG, drive.hosting.eject()); assertTrue(open.ended())
        } finally { drive.scope.cancel() }
    }
}
