package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.theme.VaultdropColors
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class ChallengerUiPolishVerificationTest {

    private fun getLuminance(r: Int, g: Int, b: Int): Double {
        val rs = r / 255.0
        val gs = g / 255.0
        val bs = b / 255.0

        val rL = if (rs <= 0.04045) rs / 12.92 else ((rs + 0.055) / 1.055).pow(2.4)
        val gL = if (gs <= 0.04045) gs / 12.92 else ((gs + 0.055) / 1.055).pow(2.4)
        val bL = if (bs <= 0.04045) bs / 12.92 else ((bs + 0.055) / 1.055).pow(2.4)

        return 0.2126 * rL + 0.7152 * gL + 0.0722 * bL
    }

    private fun getContrastRatio(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Double {
        val l1 = getLuminance(r1, g1, b1)
        val l2 = getLuminance(r2, g2, b2)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun testSelectionBarContrastRatios() {
        // CharcoalInk: #2C2825 (44, 40, 37)
        // FrostWhite: #F2EFE9 (242, 239, 233)
        // SkyCrayon: #6FC2FF (111, 194, 255)

        val charcoalR = 44
        val charcoalG = 40
        val charcoalB = 37

        val whiteR = 242
        val whiteG = 239
        val whiteB = 233

        val skyR = 111
        val skyG = 194
        val skyB = 255

        val whiteOnCharcoalContrast = getContrastRatio(whiteR, whiteG, whiteB, charcoalR, charcoalG, charcoalB)
        println("White on Charcoal contrast: $whiteOnCharcoalContrast")
        assertTrue("FrostWhite on CharcoalInk contrast ratio should exceed 7.0 (WCAG AAA)", whiteOnCharcoalContrast >= 7.0)

        val skyOnCharcoalContrast = getContrastRatio(skyR, skyG, skyB, charcoalR, charcoalG, charcoalB)
        println("Sky Crayon on Charcoal contrast: $skyOnCharcoalContrast")
        assertTrue("SkyCrayon on CharcoalInk contrast ratio should exceed 4.5 (WCAG AA)", skyOnCharcoalContrast >= 4.5)
    }

    @Test
    fun testContextMenuContrastRatios() {
        // Popup background: FrostWhite #F2EFE9 (242, 239, 233)
        // Popup text & icons: CharcoalInk #2C2825 (44, 40, 37)
        val contrast = getContrastRatio(242, 239, 233, 44, 40, 37)
        println("ContextMenu text on surface contrast: $contrast")
        assertTrue("ContextMenu contrast ratio should exceed 7.0 (WCAG AAA)", contrast >= 7.0)
    }

    @Test
    fun testNavigationBarContrastRatios() {
        // Navigation bar container: CreamPaper #FAF8F5 (250, 248, 245)
        // Icons and Text: CharcoalInk #2C2825 (44, 40, 37)
        val contrast = getContrastRatio(250, 248, 245, 44, 40, 37)
        println("Nav bar CharcoalInk on CreamPaper contrast: $contrast")
        assertTrue("Navigation bar contrast ratio should exceed 7.0 (WCAG AAA)", contrast >= 7.0)
    }

    @Test
    fun testButtonContrastRatiosInWebUI() {
        // Sky Crayon #6FC2FF (111, 194, 255) button background
        // Charcoal Ink #2C2825 (44, 40, 37) text
        val charcoalOnSkyContrast = getContrastRatio(111, 194, 255, 44, 40, 37)
        println("CharcoalInk text on SkyCrayon button contrast: $charcoalOnSkyContrast")
        assertTrue("CharcoalInk text on SkyCrayon CTA button contrast ratio should exceed 4.5 (WCAG AA)", charcoalOnSkyContrast >= 4.5)
    }

    @Test
    fun testESCDesignSystemContrastRatios() {
        // ESC Theme unified tokens:
        // Canvas: #FFFFEB (255, 255, 235)
        // DarkChambers: #1A1A1A (26, 26, 26)
        // PrimaryCTA: #F0D7FF (240, 215, 255)
        // Success: #034F46 (3, 79, 70)
        // Warning: #FFA946 (255, 169, 70)

        // 1. DarkChambers on Canvas (Body / Heading text on Cream background)
        val textOnCanvas = getContrastRatio(255, 255, 235, 26, 26, 26)
        println("ESC DarkChambers on Canvas contrast: $textOnCanvas")
        assertTrue("DarkChambers on Canvas contrast ratio must exceed 7.0 (WCAG AAA)", textOnCanvas >= 7.0)

        // 2. DarkChambers on PrimaryCTA (Button text on Soft Lavender)
        val textOnPrimaryCta = getContrastRatio(240, 215, 255, 26, 26, 26)
        println("ESC DarkChambers on PrimaryCTA contrast: $textOnPrimaryCta")
        assertTrue("DarkChambers on PrimaryCTA contrast ratio must exceed 7.0 (WCAG AAA)", textOnPrimaryCta >= 7.0)

        // 3. Canvas on Success (Status badge text on Deep Pine Teal)
        val canvasOnSuccess = getContrastRatio(255, 255, 235, 3, 79, 70)
        println("ESC Canvas on Success contrast: $canvasOnSuccess")
        assertTrue("Canvas on Success contrast ratio must exceed 7.0 (WCAG AAA)", canvasOnSuccess >= 7.0)

        // 4. DarkChambers on Warning (Alert text on Amber)
        val textOnWarning = getContrastRatio(255, 169, 70, 26, 26, 26)
        println("ESC DarkChambers on Warning contrast: $textOnWarning")
        assertTrue("DarkChambers on Warning contrast ratio must exceed 7.0 (WCAG AAA)", textOnWarning >= 7.0)
    }
}
