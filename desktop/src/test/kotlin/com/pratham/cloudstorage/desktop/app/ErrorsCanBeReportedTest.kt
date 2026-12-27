package com.pratham.cloudstorage.desktop.app

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The owner's rule: every error on screen can be reported there (docs/production/PROBLEM_REPORTS.md). `ReportLink`,
 * `CouldNotShow` and `say` ask for what to report. This finds the ways around them.
 */
class ErrorsCanBeReportedTest {
    private val app = File("src/main/kotlin/com/pratham/cloudstorage/desktop/app")
    private fun text(name: String) = File(app, name).readText()

    /** A toast without a problem brings good news only. */
    @Test fun `toasts that can't be reported never say that something failed`() {
        val said = app.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            Regex("Toast\\((\"[^\"]*\"|\\w+)\\)").findAll(file.readText()).map { it.groupValues[1] } + Regex("carryOut\\(\"\\w+\", \"[^\"]*\", (\"[^\"]*(?:\\\$\\{[^}]*}[^\"]*)?\")").findAll(file.readText()).map { it.groupValues[1] }
        }.toSet()
        val good = setOf("done", "said", "\"Sharing stopped\"", "\"Put back where it was\"", "\"Moved to the Bin\"", "\"Link copied. Send it to anyone.\"", "\"The Bin is empty\"", "\"Saved\"",
            "\"\${person.name} can’t open your drive any more\"", "\"Your password is changed\"", "\"People see the new name now\"", "\"You have a new link\"", "\"Deleted\"", "\"The log is empty\"", "\"Thank you\"", "\"Moved\"", "\"Your new password is set\"", "\"These are in your Downloads folder already\"", "\"Moved to the Bin of \${what.device.name}\"")
        assertTrue((said - good).isEmpty(), "If this is good news, add it to the list; otherwise use say(...): ${said - good}")
        assertTrue("\"Sharing stopped\"" in said, "this test can't read the toasts any more")
    }

    /** Every place that catches a failure logs it, or passes it on to something that does. */
    @Test fun `no failure is swallowed`() {
        val known = setOf(
            "Reports.kt: } catch (_: IOException) { Answer.LATER }", // Its answer is logged where it is used.
            "AppModel.kt: val path = runCatching { CanonicalStoragePath", // A name to type again.
        )
        val silent = app.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val lines = file.readLines()
            lines.withIndex().filter { (_, line) -> Regex("catch \\(\\w+: (Exception|Throwable|IOException|LinkageError)\\)|runCatching").containsMatchIn(line) }.filter { (n, _) ->
                val near = lines.subList(n, minOf(n + 3, lines.size)).joinToString("\n").let { it.substring(maxOf(it.indexOf("runCatching"), 0)) }
                listOf("say(", "saidNo(", "broken(", "DebugEventLogger.").none { it in near }
            }.map { "${file.name}: ${it.value.trim()}" }
        }.filter { found -> known.none { found.startsWith(it) } }.toList()
        assertTrue(silent.isEmpty(), silent.joinToString("\n"))
    }

    /** Red text always comes with its report, also when someone only typed something wrong: it may be the app that is wrong. */
    @Test fun `red text can be reported too`() {
        val red = app.walkTopDown().filter { it.extension == "kt" }.flatMap { file -> file.readLines().filter { Regex("\\bcolors?\\.error\\b|\\bc\\.error\\b").containsMatchIn(it) }.map { "${file.name}: ${it.trim().take(20)}" } }.toList()
        assertEquals(listOf("Frame.kt: Say(wrong.text, 15f,"), red)
        assertTrue("Report this problem" in text("Frame.kt").substringAfter("Say(wrong.text").take(260))
    }

    /** Each state of trouble has a way to report it. */
    @Test fun `every stage of trouble offers a report`() {
        val start = text("StartScreen.kt")
        for (stage in listOf("DriveAway", "FolderGone", "NotAllowed", "NoInternet", "NeedsKey", "DidNotWork")) {
            val at = start.indexOf(Regex("(is )?Stage.$stage -> ")); assertTrue(at > 0, stage)
            assertTrue("Report(acts" in start.substring(at, start.indexOf("\n        ", at + 260).coerceAtLeast(at + 420)), stage)
        }
    }
    private fun String.indexOf(regex: Regex) = regex.find(this)?.range?.first ?: -1
}
