package com.pratham.cloudstorage.desktop.drives

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.CRC32
import javax.imageio.ImageIO
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PicturesTest {
    @get:Rule val temporary = TemporaryFolder()

    /** Red on its left half, blue on its right. */
    private fun twoColours(w: Int, h: Int, type: Int = BufferedImage.TYPE_INT_RGB) = BufferedImage(w, h, type).apply {
        createGraphics().run { color = Color.RED; fillRect(0, 0, w / 2, h); color = Color.BLUE; fillRect(w / 2, 0, w - w / 2, h); dispose() }
    }
    private fun bytes(image: BufferedImage, format: String) = ByteArrayOutputStream().also { assertTrue(ImageIO.write(image, format, it)) }.toByteArray()
    private fun read(name: String, bytes: ByteArray, most: Int = 100) = Pictures.read(name, ByteArrayInputStream(bytes), most)
    private fun BufferedImage.at(x: Double, y: Double): String = Color(getRGB((width * x).toInt(), (height * y).toInt())).let {
        when { it.red > 200 && it.blue < 60 && it.green < 60 -> "red"; it.blue > 200 && it.red < 60 -> "blue"; it.red > 240 && it.green > 240 && it.blue > 240 -> "white"; else -> "$it" }
    }

    /** What a phone writes into a photo that was taken with the phone held [turn] way. */
    private fun held(jpeg: ByteArray, turn: Int, little: Boolean): ByteArray {
        val tiff = ByteBuffer.allocate(26).order(if (little) java.nio.ByteOrder.LITTLE_ENDIAN else java.nio.ByteOrder.BIG_ENDIAN)
        tiff.put((if (little) "II" else "MM").toByteArray()).putShort(42).putInt(8).putShort(1).putShort(0x0112).putShort(3).putInt(1).putShort(turn.toShort()).putShort(0).putInt(0)
        val block = "Exif\u0000\u0000".toByteArray() + tiff.array()
        return jpeg.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (block.size + 2).toByte()) + block + jpeg.copyOfRange(2, jpeg.size)
    }

    @Test fun `a photo comes out small and the way the camera was held`() {
        val photo = bytes(twoColours(1600, 800), "jpeg")
        read("a.jpg", photo).let { assertEquals(100 to 50, it.width to it.height); assertEquals("red" to "blue", it.at(.2, .5) to it.at(.8, .5)) }
        for (little in listOf(true, false)) {
            read("a.JPG", held(photo, 6, little)).let { assertEquals(50 to 100, it.width to it.height); assertEquals("red" to "blue", it.at(.5, .2) to it.at(.5, .8)) }
            read("a.jpeg", held(photo, 8, little)).let { assertEquals(50 to 100, it.width to it.height); assertEquals("blue" to "red", it.at(.5, .2) to it.at(.5, .8)) }
            read("a.jpg", held(photo, 3, little)).let { assertEquals(100 to 50, it.width to it.height); assertEquals("blue" to "red", it.at(.2, .5) to it.at(.8, .5)) }
            assertEquals("blue" to "red", read("a.jpg", held(photo, 2, little)).let { it.at(.2, .5) to it.at(.8, .5) })
        }
        assertEquals(40 to 20, read("small.jpg", bytes(twoColours(40, 20), "jpeg")).let { it.width to it.height }, "never larger than it is")
    }

    @Test fun `other formats, and nothing to see through`() {
        for (format in listOf("png", "gif", "bmp", "tiff")) assertEquals("red" to "blue", read("a.$format", bytes(twoColours(300, 200), format)).let { it.at(.2, .5) to it.at(.8, .5) }, format)
        val webp = Image.makeFromEncoded(bytes(twoColours(300, 200), "png")).encodeToData(EncodedImageFormat.WEBP)!!.bytes
        read("a.webp", webp).let { assertEquals(100 to 66, it.width to it.height); assertEquals("red" to "blue", it.at(.2, .5) to it.at(.8, .5)) }
        assertEquals("white", read("a.png", bytes(BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB), "png")).at(.5, .5))
        for (name in listOf("a.svg", "a.pdf", "a", "film.mp4")) assertTrue(!Pictures.canShow(name), name)
    }

    @Test fun `a file that lies about itself costs nothing`() {
        // Says it is 60 000 by 60 000: 14 GB, if anybody believed it.
        val head = ByteBuffer.allocate(17).put("IHDR".toByteArray()).putInt(60_000).putInt(60_000).put(8).put(2).put(0).put(0).put(0).array()
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteBuffer.allocate(4).putInt(13).array() + head + ByteBuffer.allocate(4).putInt(CRC32().apply { update(head) }.value.toInt()).array()
        assertFailsWith<IOException> { read("a.png", png) }
        for (name in listOf("a.jpg", "a.png", "a.webp", "a.gif", "a.bmp", "a.tif")) {
            assertFailsWith<IOException>(name) { read(name, ByteArray(500) { it.toByte() }) }; assertFailsWith<IOException>(name) { read(name, ByteArray(0)) }
        }
    }

    @Test fun `a PDF shows its first page, and one that isn't any shows nothing`() = runBlocking {
        val drive = TestDrive(temporary.newFolder()); drive.check()
        try {
            File(drive.mount, "Tax.pdf").writeBytes(com.pratham.cloudstorage.desktop.app.aPdf(2)); File(drive.mount, "broken.pdf").writeText("%PDF-1.4 and no more"); File(drive.mount, "empty.pdf").createNewFile()
            val root = drive.storage.root()!!
            val page = ImageIO.read(ByteArrayInputStream(assertNotNull(root.child("Tax.pdf")!!.thumbnail(320)))); assertEquals(320, page.height); assertTrue(page.width in 240..255, "${page.width}")
            assertTrue((0 until page.width).any { x -> (0 until page.height).any { y -> page.getRGB(x, y) and 0xff < 0xa0 } }, "it has writing on it")
            for (name in listOf("broken.pdf", "empty.pdf")) assertNull(root.child(name)!!.thumbnail(320), name)
        } finally { drive.scope.cancel() }
    }

    @Test fun `the drive's photos have small pictures and stay free to be removed`() = runBlocking {
        val drive = TestDrive(temporary.newFolder()); drive.check()
        try {
            val photo = File(drive.mount, "a.jpg").apply { writeBytes(bytes(twoColours(1600, 800), "jpeg")) }
            File(drive.mount, "broken.jpg").writeText("no photo at all"); File(drive.mount, "note.txt").writeText("hello"); File(drive.mount, "Folder.jpg").mkdir()
            val root = drive.storage.root()!!
            val small = assertNotNull(root.child("a.jpg")!!.thumbnail(240)); assertEquals(240, ImageIO.read(ByteArrayInputStream(small)).width)
            assertTrue(small === root.child("a.jpg")!!.thumbnail(240), "made once")
            photo.writeBytes(bytes(twoColours(800, 1600), "jpeg")); assertEquals(240, ImageIO.read(ByteArrayInputStream(root.child("a.jpg")!!.thumbnail(240)!!)).height, "another photo under the same name")
            for (name in listOf("broken.jpg", "note.txt", "Folder.jpg")) assertNull(root.child(name)!!.thumbnail(240), name)
            assertTrue(drive.storage.makesThumbnails)
            assertEquals(EjectResult.SAFE_TO_UNPLUG, drive.hosting.eject())
        } finally { drive.scope.cancel() }
    }
}
