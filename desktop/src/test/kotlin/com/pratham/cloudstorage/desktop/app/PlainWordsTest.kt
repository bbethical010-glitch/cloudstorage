package com.pratham.cloudstorage.desktop.app

import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/** The phone's rule (`P1WordingGuardTest`) for the computer: what people read uses everyday words, and its own, not the phone's. */
class PlainWordsTest {
    private val app = File("src/main/kotlin/com/pratham/cloudstorage/desktop/app")
    private val screens = listOf("StartScreen", "SetupScreen", "HomePage", "LookAround", "FilesPage", "OtherPages", "Dialogs", "Frame", "EnablitApp", "Window", "AppModel", "DevicePage", "DeviceDialogs", "OtherDevices", "Viewer", "Shown", "Tells")
    private val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate|volume|mount(ed)?|eject(ed)?|exFAT|NTFS|P2P|URI|tap)\\b", RegexOption.IGNORE_CASE)
    /** Said to the system or written in the log, or "tap" about the phone in the person's hand. */
    private val notRead = Regex("^[A-Z_]+\\b.*=|^[A-Z_]+ |apple\\.awt|tap the link")

    @Test fun `what people read is plain`() {
        var read = 0
        val found = screens.flatMap { name -> File(app, "$name.kt").readLines().withIndex().filterNot { it.value.trimStart().startsWith("import ") || "DebugEventLogger" in it.value }.flatMap { (n, line) ->
            Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(line.substringBefore(" // ")).map { it.groupValues[1].replace(Regex("\\$\\{[^}]*}|\\$\\w+"), "") }.filter { ' ' in it.trim() && !notRead.containsMatchIn(it) }
                .onEach { read++ }.filter { banned.containsMatchIn(it) || Regex("\\b[A-Z]{4,}\\b").containsMatchIn(it) }.map { "$name.kt:${n + 1} $it" }
        } }
        assertTrue(read > 150, "this test found only $read texts to read")
        assertTrue(found.isEmpty(), found.joinToString("\n"))
    }
}
