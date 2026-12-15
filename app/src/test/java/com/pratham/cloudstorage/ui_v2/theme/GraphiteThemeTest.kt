package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Graphite Signal (G0) guarantees: every token pair meets WCAG AA in both themes, both themes define the same
 * roles, the Material scheme uses the Graphite roles, and the live UI never paints raw or old-kit colours.
 */
class GraphiteThemeTest {

    private fun contrast(a: Color, b: Color): Double {
        val x = a.luminance().toDouble()
        val y = b.luminance().toDouble()
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    @Test
    fun everyContrastPairPassesInBothThemes() {
        assertTrue("contrast pairs are generated from the token file", GraphiteContrastPairs.size >= 20)
        val failures = mutableListOf<String>()
        for ((theme, colors) in listOf("light" to GraphiteLightColors, "dark" to GraphiteDarkColors)) {
            for (pair in GraphiteContrastPairs) {
                val ratio = contrast(pair.fg(colors), pair.bg(colors))
                if (ratio < pair.min) failures += "$theme ${pair.name}: ${"%.2f".format(ratio)} < ${pair.min}"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun themesAreIndependentNotInverted() {
        assertTrue(!GraphiteLightColors.isDark && GraphiteDarkColors.isDark)
        // Dark mode is graphite, never pure black, and its surfaces step up in lightness.
        assertTrue(GraphiteDarkColors.bg != Color.Black)
        val steps = listOf(GraphiteDarkColors.bg, GraphiteDarkColors.surface, GraphiteDarkColors.surface2, GraphiteDarkColors.surface3)
        steps.zipWithNext().forEach { (a, b) -> assertTrue("dark surfaces must step up", b.luminance() > a.luminance()) }
        // Dark primary buttons use dark text (white on #F06457 is only 3.15:1).
        assertEquals(GraphiteDarkColors.bg, GraphiteDarkColors.onPrimary)
    }

    @Test
    fun materialSchemeUsesGraphiteRoles() {
        for (c in listOf(GraphiteLightColors, GraphiteDarkColors)) {
            val scheme = graphiteColorScheme(c)
            assertEquals(c.primary, scheme.primary)
            assertEquals(c.onPrimary, scheme.onPrimary)
            assertEquals(c.bg, scheme.background)
            assertEquals(c.surface, scheme.surface)
            assertEquals(c.text, scheme.onSurface)
            assertEquals(c.error, scheme.error)
            assertEquals(c.controlBorder, scheme.outline)
            assertEquals(Color.Transparent, scheme.surfaceTint)
        }
    }

    @Test
    fun liveUiUsesThemeRolesOnly() {
        val root = listOf(File("src/main/java/com/pratham/cloudstorage"), File("app/src/main/java/com/pratham/cloudstorage"))
            .first { it.exists() }
        val live = root.resolve("ui_v2").walkTopDown().filter { it.extension == "kt" && it.parentFile?.name != "theme" }.toList() +
            listOf(root.resolve("MainActivity.kt"), root.resolve("DiagnosticsScreen.kt"))
        val banned = Regex(
            "Color\\(0x|\\bColor\\.(White|Black|Red|Green|Blue|Yellow|Gray|DarkGray|LightGray|Cyan|Magenta)\\b|" +
                "\\b(CharcoalV2|CharcoalMutedV2|CharcoalSubtleV2|CanvasV2|SurfaceContainer\\w*V2|EnablitYellow\\w*V2|FlameRed\\w*V2|" +
                "ElectricBlue\\w*V2|FreshMintV2|WarningAmberV2|AlertRedV2|SpaceGroteskV2|LocalEnablitColors|shadowColor|shadowOffset)\\b|" +
                "\\bIcons\\.(Default|Filled|Outlined|Rounded|AutoMirrored)\\b|" +
                // G3g: the live UI never falls back to the legacy kit's theme or components.
                "com\\.pratham\\.cloudstorage\\.ui\\.(theme|components)\\."
        )
        val hits = live.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                if (banned.containsMatchIn(line) && "graphite-allow" !in line) "${file.name}:${i + 1}: ${line.trim()}" else null
            }
        }
        assertTrue("Raw or old-kit colours in the live UI:\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun noTextBelowTwelveSp() {
        val root = listOf(File("src/main/java/com/pratham/cloudstorage/ui_v2"), File("app/src/main/java/com/pratham/cloudstorage/ui_v2"))
            .first { it.exists() }
        val small = Regex("fontSize\\s*=\\s*(\\d+(?:\\.\\d+)?)\\.sp")
        val hits = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                small.findAll(line).firstOrNull { it.groupValues[1].toDouble() < 12.0 }?.let { "${file.name}:${i + 1}" }
            }
        }.toList()
        assertTrue("Text below 12 sp:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
