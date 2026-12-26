package com.pratham.cloudstorage.ui_v2

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that every error on screen can be reported (docs/production/PROBLEM_REPORTS.md). `GErrorCard`, `ProblemCard`
 * and an error `GToast` ask for the problem to report, so leaving it out doesn't compile. This finds the ways around them.
 */
class ErrorsCanBeReportedTest {
    private val root = listOf(File("src/main/java/com/pratham/cloudstorage"), File("app/src/main/java/com/pratham/cloudstorage")).first { it.exists() }
    /** `ui/` and `NativeFilesScreen` are the screens from before the redesign, which nothing opens any more. */
    private val sources = root.walkTopDown().filter { it.extension == "kt" && it.parentFile.path != root.resolve("ui/screens").path && it.name != "NativeFilesScreen.kt" }.toList()

    /** Toasts can't be reported, so they only bring good news and hints. */
    private val toasts = setOf(
        "Saved to your folder", "Password set successfully", "One moment, your cloud is still turning on or off", "Relay Endpoint Updated",
        "Everyone is signed out. Set a new name and password to finish.", "That's this phone's own code. Scan the code shown on the other phone.",
        "That's this phone's own link. Use the one from the other device.",
        "toastText", "if (enabled) \"Guest Access Enabled\" else \"Guest Access Disabled\"", "Memory Mode: \$mode",
    )
    private val toast = Regex("Toast\\.makeText\\(\\s*[^,]+,\\s*(.+?),\\s*(?:android\\.widget\\.)?Toast\\.LENGTH", RegexOption.DOT_MATCHES_ALL)

    @Test fun toastsNeverSayThatSomethingFailed() {
        val calls = sources.sumOf { Regex("Toast\\.makeText\\(").findAll(it.readText()).count() }
        val found = sources.flatMap { file -> toast.findAll(file.readText()).map { file.name to it.groupValues[1].trim().removeSurrounding("\"") } }
        assertEquals("a toast this test can't read", calls, found.size)
        val unknown = found.filter { it.second !in toasts }
        assertTrue("Say failures with reportOperationFailure, ProblemCard or ProblemText, which can be reported. " +
            "If it is good news or a hint, add it to the list: $unknown", unknown.isEmpty())
    }

    /** Red text outside the shared parts is an error said by hand. */
    @Test fun errorsInLinesOfTextUseProblemText() {
        val red = Regex("(?:colors|\\bc)\\.error\\b")
        val byHand = sources.filter { it.parentFile.name !in setOf("graphite", "theme") && it.name != "ReportProblem.kt" }
            .flatMap { file -> file.readLines().mapIndexedNotNull { i, line -> if (red.containsMatchIn(line)) "${file.name}:${i + 1}" else null } }
        assertTrue("Use ProblemText, so it can be reported: $byHand", byHand.isEmpty())
    }

    /** A card without a report is a tip or a notice. A new one is a decision, made here. */
    @Test fun onlyTipsAndNoticesHaveNoReport() {
        val without = sources.filter { it.path.contains("ui_v2") }.filter { file -> file.readText().contains(Regex("problem = null")) }.map { it.name }.sorted()
        val positional = Regex("(?:GErrorCard|ProblemCard|GToast)\\([^)]*[(,]\\s*null\\s*[,)]")
        assertTrue("write problem = null by name", sources.none { positional.containsMatchIn(it.readText()) })
        assertEquals(listOf("AutoLaunchCardV2.kt", "BackgroundAccessCardV2.kt", "ControlNoticeCardV2.kt", "StorageDisconnectedScreenV2.kt"), without)
    }
}
