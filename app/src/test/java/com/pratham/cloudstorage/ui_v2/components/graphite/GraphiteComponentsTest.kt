package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteDarkColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteLightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** G1: component colour logic, status mapping and the icon set, checked without rendering. */
class GraphiteComponentsTest {
    private val themes = listOf("light" to GraphiteLightColors, "dark" to GraphiteDarkColors)

    private fun ratio(a: Color, b: Color): Double {
        val x = a.luminance().toDouble(); val y = b.luminance().toDouble()
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    @Test
    fun everyTransferStatusMapsToAStatusWithAWord() {
        for (status in TransferStatus.entries) for (download in listOf(true, false)) {
            val g = status.toGStatus(download)
            assertTrue("$status has a label", g.defaultLabel().isNotBlank())
        }
        assertEquals(GStatus.Uploading, TransferStatus.ACTIVE.toGStatus(isDownload = false))
        assertEquals(GStatus.Downloading, TransferStatus.ACTIVE.toGStatus(isDownload = true))
        listOf(TransferStatus.WAITING, TransferStatus.VERIFYING).forEach {
            assertEquals(GStatus.Uploading, it.toGStatus(isDownload = false)); assertEquals(GStatus.Downloading, it.toGStatus(isDownload = true))
        }
        assertEquals(GStatus.Failed, TransferStatus.INTERRUPTED.toGStatus(false))
        assertEquals(GStatus.Warning, TransferStatus.NEEDS_REVIEW.toGStatus(false))
        assertEquals(GProgressTone.Upload, GStatus.Uploading.progressTone())
        assertEquals(GProgressTone.Download, GStatus.Downloading.progressTone())
    }

    @Test
    fun statusBadgesMeetTextContrastInBothThemes() {
        val failures = mutableListOf<String>()
        for ((name, c) in themes) for (s in GStatus.entries) {
            val style = c.statusStyle(s)
            val r = ratio(style.content, style.container)
            if (r < 4.5) failures += "$name $s ${"%.2f".format(r)}"
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

    @Test
    fun enabledButtonsMeetTextContrastInBothThemes() {
        val failures = mutableListOf<String>()
        for ((name, c) in themes) for (style in GButtonStyle.entries) for (pressed in listOf(false, true)) {
            val col = c.buttonColors(style, pressed, enabled = true)
            val background = if (col.container.alpha == 0f) c.surface else col.container
            val r = ratio(col.content, background)
            if (r < 4.5) failures += "$name $style pressed=$pressed ${"%.2f".format(r)}"
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

    @Test
    fun redIsReservedForPrimaryAndDestructive() {
        for ((_, c) in themes) for (style in GButtonStyle.entries) {
            val container = c.buttonColors(style, pressed = false, enabled = true).container
            val red = container == c.primary || container == c.errorFill
            assertEquals("$style red fill", style == GButtonStyle.Primary || style == GButtonStyle.Destructive, red)
        }
    }

    @Test
    fun everyIconParsesAndEveryMappedNameExists() {
        val all = Lucide.all
        assertTrue(all.size >= 100)
        all.forEach { (name, vector) -> assertTrue("$name has paths", vector.root.size > 0) }
        val map = listOf(File("../design/icons/icon-map.json"), File("design/icons/icon-map.json")).first { it.exists() }.readText()
        val android = Regex("\"android\"\\s*:\\s*\\{([^}]*)}").find(map)!!.groupValues[1]
        Regex("\"[A-Za-z]+\"\\s*:\\s*\"([a-z0-9-]+)\"").findAll(android).forEach {
            assertTrue("missing icon ${it.groupValues[1]}", it.groupValues[1] in all)
        }
    }

    @Suppress("unused") private fun touch(c: GraphiteColors) = c
}
