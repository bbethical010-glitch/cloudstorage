package com.pratham.cloudstorage.ui_v2

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P1 "simple on the surface" guard for the native UI (REDESIGN_PLAN): text people read uses plain words, sentence
 * case and no forced capitals. Screens not yet rebuilt in G3 are listed in [EXEMPT]; the list must be empty when G3
 * ends, and an exempt file that is already clean fails the test so the list only ever shrinks.
 */
class P1WordingGuardTest {

    private val exempt = setOf(
        "HomeScreenV2.kt", "SharedAccessControlScreenV2.kt", "SettingsScreenV2.kt", "StorageDisconnectedScreenV2.kt",
        "FilesScreenV2.kt", "AppWalkthroughOverlayV2.kt", "RemoteScreenV2.kt", "TransfersScreenV2.kt",
        "QrScannerPairingScreenV2.kt", "OnboardingScreenV2.kt", "InitialStorageSetupSheetV2.kt", "UsersScreenV2.kt",
        "LaunchingAnimationScreenV2.kt", "QrCodeModalV2.kt", "ControlPrivacyCardV2.kt", "BrutalistCards.kt",
        "AutoLaunchCardV2.kt", "BackgroundAccessCardV2.kt", "OperationErrorCardV2.kt", "DiagnosticsScreen.kt",
        "DashboardSkeletonV2.kt", "MainAppContainerV2.kt", "RelayIssueCardV2.kt",
    )

    private val uiString = Regex(
        "(?:\\bText\\(\\s*|\\b(?:text|title|label|message|why|contentDescription|placeholder|helper|error|line|badge|" +
            "actionLabel|fixLabel|confirmLabel|dismissLabel|onClickLabel|nextLabel|secondaryLabel)\\s*=\\s*)\"((?:[^\"\\\\]|\\\\.)*)\""
    )
    private val bannedWords = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate)\\b", RegexOption.IGNORE_CASE)
    private val bannedAcronyms = Regex("\\b(TURN|P2P|SAF|URI)\\b")
    private val allowedCaps = Regex("\\bOK\\b|Wi-Fi|USB|PDF|QR")

    private fun violations(file: File): List<String> {
        val text = file.readText()
        val found = mutableListOf<String>()
        text.lines().forEachIndexed { i, line -> if (".uppercase()" in line) found += "${file.name}:${i + 1} .uppercase()" }
        uiString.findAll(text).forEach { m ->
            val s = m.groupValues[1]
            val line = text.substring(0, m.range.first).count { it == '\n' } + 1
            if (bannedWords.containsMatchIn(s) || bannedAcronyms.containsMatchIn(s)) found += "${file.name}:$line banned word: \"$s\""
            if (Regex("[A-Z]{4,}").containsMatchIn(allowedCaps.replace(s, ""))) found += "${file.name}:$line ALL CAPS: \"$s\""
        }
        return found
    }

    private fun uiFiles(): List<File> {
        val root = listOf(File("src/main/java/com/pratham/cloudstorage"), File("app/src/main/java/com/pratham/cloudstorage")).first { it.exists() }
        return root.resolve("ui_v2").walkTopDown()
            .filter { it.extension == "kt" && it.parentFile?.name !in setOf("theme", "icons", "copy") }
            .toList() + root.resolve("DiagnosticsScreen.kt")
    }

    @Test fun rebuiltScreensUsePlainWords() {
        val failures = uiFiles().filter { it.name !in exempt }.flatMap(::violations)
        assertTrue("P1 wording problems:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun exemptionListOnlyShrinks() {
        val names = uiFiles().associateBy { it.name }
        val stale = exempt.filter { name -> names[name]?.let { violations(it).isEmpty() } ?: true }
        assertTrue("Remove these from the P1 exemption list (clean or deleted): $stale", stale.isEmpty())
    }
}
