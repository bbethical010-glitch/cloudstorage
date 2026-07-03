package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.theme.VaultdropColors
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Empirical Verification & Adversarial Test Harness for Milestone 3 UI Polish & Cream Paper Styling
 */
class Milestone3UIPolishVerificationTest {

    // Helper to calculate WCAG Relative Luminance
    private fun relativeLuminance(color: Color): Double {
        fun transform(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = transform(color.red)
        val g = transform(color.green)
        val b = transform(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    // Helper to calculate Contrast Ratio between two Compose Colors
    private fun contrastRatio(color1: Color, color2: Color): Double {
        val l1 = relativeLuminance(color1)
        val l2 = relativeLuminance(color2)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun verifyCreamPaperPaletteContrastRatios() {
        val creamPaper = VaultdropColors.CreamPaper // 0xFFFAF8F5
        val charcoalInk = VaultdropColors.CharcoalInk // 0xFF2C2825
        val graphite = VaultdropColors.Graphite // 0xFF8C857B
        val frostWhite = VaultdropColors.FrostWhite // 0xFFF2EFE9

        val textContrastOnCream = contrastRatio(charcoalInk, creamPaper)
        println("Empirical Contrast Ratio (CharcoalInk on CreamPaper): $textContrastOnCream")
        assertTrue("Primary text on CreamPaper must meet WCAG AAA (>= 7.0)", textContrastOnCream >= 7.0)

        val textContrastOnFrost = contrastRatio(charcoalInk, frostWhite)
        println("Empirical Contrast Ratio (CharcoalInk on FrostWhite): $textContrastOnFrost")
        assertTrue("Primary text on FrostWhite must meet WCAG AAA (>= 7.0)", textContrastOnFrost >= 7.0)
    }

    @Test
    fun verifyBottomNavigationBarThemeCompliance() {
        val mainActivityFile = File("src/main/java/com/pratham/cloudstorage/MainActivity.kt")
        assertTrue("MainActivity.kt must exist", mainActivityFile.exists())
        val content = mainActivityFile.readText()

        assertTrue("NavigationBar should use CreamPaper container color", content.contains("containerColor = VaultdropColors.CreamPaper"))
        assertTrue("NavigationBar should use CharcoalInk content color", content.contains("contentColor = VaultdropColors.CharcoalInk"))
        assertTrue("NavigationBar items should use CharcoalInk selected text color", content.contains("selectedTextColor = VaultdropColors.CharcoalInk"))
    }

    @Test
    fun detectHardcodedNonCreamPaperColorsInTransferCenter() {
        val file = File("src/main/java/com/pratham/cloudstorage/TransferCenterScreen.kt")
        assertTrue("TransferCenterScreen.kt must exist", file.exists())
        val content = file.readText()

        val violations = mutableListOf<String>()
        if (content.contains("Color(0xFFF5F5F5)")) violations.add("Hardcoded background Color(0xFFF5F5F5) in tabs")
        if (content.contains("Color(0xFFE3F2FD)")) violations.add("Hardcoded selected tab background Color(0xFFE3F2FD)")
        if (content.contains("Color(0xFF1976D2)")) violations.add("Hardcoded selected tab icon/text Color(0xFF1976D2)")
        if (content.contains("Color(0xFF757575)")) violations.add("Hardcoded unselected tab color Color(0xFF757575)")

        println("TransferCenterScreen hardcoded color violations count: ${violations.size}")
        violations.forEach { println(" - Violation: $it") }

        // Empirical assertion surface findings
        assertFalse("TransferCenterScreen should not contain non-Cream Paper hardcoded colors: $violations", violations.isNotEmpty())
    }

    @Test
    fun detectHardcodedNonCreamPaperColorsInTransferCard() {
        val file = File("src/main/java/com/pratham/cloudstorage/ESCTransferCard.kt")
        assertTrue("ESCTransferCard.kt must exist", file.exists())
        val content = file.readText()

        val violations = mutableListOf<String>()
        if (content.contains("Color(0xFFE8F5E9)")) violations.add("Hardcoded success bg Color(0xFFE8F5E9)")
        if (content.contains("Color(0xFFFFEBEE)")) violations.add("Hardcoded error bg Color(0xFFFFEBEE)")
        if (content.contains("Color(0xFFE3F2FD)")) violations.add("Hardcoded in-progress bg Color(0xFFE3F2FD)")
        if (content.contains("Color(0xFFEF5350)")) violations.add("Hardcoded error border Color(0xFFEF5350)")
        if (content.contains("Color(0xFF2196F3)")) violations.add("Hardcoded progress bar fill Color(0xFF2196F3)")

        println("ESCTransferCard hardcoded color violations count: ${violations.size}")
        violations.forEach { println(" - Violation: $it") }

        assertFalse("ESCTransferCard should not contain hardcoded Material 2 colors: $violations", violations.isNotEmpty())
    }

    @Test
    fun verifyTransferHistoryFilenameEllipsisHandling() {
        val file = File("src/main/java/com/pratham/cloudstorage/ESCTransferCard.kt")
        val content = file.readText()

        val historyItemIndex = content.indexOf("fun ESCTransferHistoryItem")
        assertTrue("ESCTransferHistoryItem must be defined", historyItemIndex != -1)
        val historyContent = content.substring(historyItemIndex)

        val hasEllipsis = historyContent.contains("TextOverflow.Ellipsis")
        val hasMaxLines = historyContent.contains("maxLines")

        println("ESCTransferHistoryItem has overflow ellipsis: $hasEllipsis, has maxLines: $hasMaxLines")
        assertTrue("ESCTransferHistoryItem should specify maxLines and TextOverflow.Ellipsis for long filenames", hasEllipsis && hasMaxLines)
    }

    @Test
    fun verifyShareDialogButtonRowWrapping() {
        val file = File("src/main/java/com/pratham/cloudstorage/ShareLinkDialog.kt")
        val content = file.readText()

        val confirmButtonIndex = content.indexOf("confirmButton = {")
        assertTrue("confirmButton in ShareLinkDialog must exist", confirmButtonIndex != -1)
        val confirmContent = content.substring(confirmButtonIndex, confirmButtonIndex + 600)

        val hasFlowRow = confirmContent.contains("FlowRow") || confirmContent.contains("Column")
        println("ShareLinkDialog confirmButton layout handles wrapping (FlowRow/Column): $hasFlowRow")

        assertTrue("ShareLinkDialog confirmButton row should support wrapping (FlowRow or multi-line arrangement) to avoid clipping long button labels", hasFlowRow)
    }

    @Test
    fun verifyBreadcrumbHorizontalScroll() {
        val file = File("src/main/java/com/pratham/cloudstorage/ui/filebrowser/ESBreadcrumb.kt")
        val content = file.readText()

        val hasHorizontalScroll = content.contains("horizontalScroll")
        println("ESBreadcrumb has horizontalScroll: $hasHorizontalScroll")
        assertTrue("ESBreadcrumb must contain horizontalScroll for deep path navigation", hasHorizontalScroll)
    }
}
