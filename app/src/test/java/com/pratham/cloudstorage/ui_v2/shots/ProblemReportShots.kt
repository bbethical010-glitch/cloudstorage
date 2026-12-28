package com.pratham.cloudstorage.ui_v2.shots

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.FilesNotice
import com.pratham.cloudstorage.MainActivity
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.ProblemReports
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.NoticesV2
import com.pratham.cloudstorage.ui_v2.components.ProblemReportHost
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.REPORT_LABEL
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.screens.OperationErrorCardV2
import com.pratham.cloudstorage.ui_v2.screens.StorageDisconnectedScreenV2
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val NOWHERE = "http://127.0.0.1:1"

/** "Report this problem" and the errors it goes with, on a narrow phone in both themes (opt-in: -PgraphiteShots). */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class ProblemReportShots(private val mode: ThemeMode) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun modes() = listOf(arrayOf<Any>(ThemeMode.LIGHT), arrayOf<Any>(ThemeMode.DARK))
    }

    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val compose = createComposeRule()
    private val problem = AppProblem("Couldn't delete it", "FILES_DELETE OPERATION_FAILED")

    @Before fun offline() { ControlPlane.serviceUrl = NOWHERE; ProblemReporter.close() }
    @After fun online() { ProblemReporter.close(); ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/') }

    private fun picture(name: String) {
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/report/${name}_${mode.name.lowercase()}.png")
    }
    private fun show(content: @Composable () -> Unit) = compose.setContent {
        EnablitThemeV2(themeMode = mode) { Box(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg)) { content() } }
    }

    @Test fun theSheet() {
        show { ProblemReportHost() }
        DebugEventLogger.log("TUNNEL_STATUS Connected")
        ProblemReporter.ask(problem)
        picture("sheet")
        compose.onNodeWithContentDescription("What were you doing? (optional)").performTextInput("I was tidying up the drive.")
        // That the log goes along is said in one sentence. The log itself is ours to read, not theirs.
        compose.onNodeWithText("Technical details from the app go along", substring = true).assertExists()
        compose.onNodeWithText("TUNNEL_STATUS", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Send report").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Your report is saved", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        picture("sheet_saved")
    }

    @Test fun afterACrash() {
        show {
            GDialog("Enablit closed unexpectedly", "Sorry about that. Send a report, and we can find out why and fix it.",
                "Report it", {}, {}, dismissLabel = "Not now", icon = com.pratham.cloudstorage.ui_v2.icons.Lucide.Bug)
        }
        picture("crash")
    }

    @Test fun cards() {
        show {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OperationErrorCardV2(AndroidOperationErrorV2(AndroidOperationV2.QR_SCAN, "This QR code is invalid or unsupported.", why = "Scan the code that Enablit shows on the other phone."), {}, {})
                NoticesV2(FilesNotice(0, true, ""), TransferSnapshot(), {})
                ProblemText("Couldn't save. Leave this screen and come back to load the latest list, then try again.", problem)
            }
        }
        picture("cards")
    }

    @Test fun aFailedFileAction() {
        val notice = androidx.compose.runtime.mutableStateOf<FilesNotice?>(null)
        show { NoticesV2(notice.value, TransferSnapshot(), {}) }
        compose.waitForIdle()
        notice.value = FilesNotice(1, false, "Couldn't delete it", "Your drive isn't answering.", "FILES_DELETE PROVIDER_UNAVAILABLE")
        picture("toast")
        compose.onNodeWithText(REPORT_LABEL).performClick()
        assertEquals("FILES_DELETE PROVIDER_UNAVAILABLE", (ProblemReporter.stage.value as ProblemReporter.Stage.Writing).problem.code)
    }

    @Test fun aChangeUnderWayKeepsAnEarlierErrorInView() {
        val notice = androidx.compose.runtime.mutableStateOf<FilesNotice?>(null)
        val doing = androidx.compose.runtime.mutableStateOf<String?>(null)
        show { NoticesV2(notice.value, TransferSnapshot(), {}, doing = doing.value) }
        compose.waitForIdle()
        notice.value = FilesNotice(1, false, "Couldn't rename it", "A file or folder with that name already exists.", "FILES_RENAME OPERATION_FAILED")
        doing.value = "Moving to the Bin…"
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Moving to the Bin…")).fetchSemanticsNodes().isNotEmpty() }
        picture("doing")
        notice.value = FilesNotice(2, true, "Moved to the Bin", "“notes.txt”, kept there for 30 days.")
        doing.value = null
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Moved to the Bin")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Couldn't rename it").assertExists()
        compose.onNodeWithText(REPORT_LABEL).assertExists()
    }

    @Test fun activity() {
        show {
            TransfersScreenV2(TransferSnapshot(listOf(
                TransferItem("a", "holiday.mov", 62_000_000, 140_000_000, false, 1, status = TransferStatus.INTERRUPTED),
                TransferItem("b", "notes.pdf", 100, 100, false, 1, status = TransferStatus.COMPLETED))), {}, {})
        }
        picture("activity")
    }

    @Test fun homeWithoutTheDrive() {
        show {
            com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2(
                isNodeRunning = true, isNodeStarting = false, tunnelStatus = "Connected", shareCode = "7KQ29F4M", folderUri = Uri.parse("content://x/tree/1A2B%3A"),
                onToggleNode = {}, onSelectFolder = {}, onCopyCode = {},
                onShareInvite = { _, _ -> error("nobody is invited here") }, onOpenFiles = {},
                weather = com.pratham.cloudstorage.ui_v2.components.weather.WeatherState.NoFolder)
        }
        picture("home_no_drive")
        compose.onNodeWithText(REPORT_LABEL).performScrollTo().performClick()
        assertEquals("STORAGE_GONE", (ProblemReporter.stage.value as ProblemReporter.Stage.Writing).problem.code)
    }

    @Test fun storageGone() { show { StorageDisconnectedScreenV2({}, {}) }; picture("storage_gone") }

    @Test fun reportPage() {
        show { com.pratham.cloudstorage.ui_v2.screens.ReportPage({}, {}, ReportSamples.all) }
        picture("page")
    }
    @Test fun aWrittenReport() {
        show { com.pratham.cloudstorage.ui_v2.screens.ReportPage({}, {}, emptyList()) }
        compose.onNodeWithContentDescription("What went wrong?").performTextInput("It was slow.\nThen it stopped."); picture("page_written")
    }
    /** The narrowest phones have room for the title, light or dark, search and Add. */
    @Test fun filesOnANarrowPhone() { show { PhoneSamples.Files(com.pratham.cloudstorage.ui_v2.screens.FilesTab.All) }; picture("files_narrow") }
    @Test fun yourReports() {
        show { com.pratham.cloudstorage.ui_v2.screens.YourReportsPage({}, {}, ReportSamples.all, ReportSamples.NOW) }
        picture("yours")
        compose.onNodeWithText("The upload stopped", substring = true).performClick(); picture("yours_open")
        compose.onNodeWithText("Copy number").assertExists()
    }
    @Test fun noReportsYet() { show { com.pratham.cloudstorage.ui_v2.screens.YourReportsPage({}, {}, emptyList(), ReportSamples.NOW) }; picture("yours_none") }
}

/** From an error in the real app to a report, without internet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class ProblemReportInTheAppTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun offline() { ControlPlane.serviceUrl = NOWHERE; ProblemReporter.close() }
    @After fun online() { ProblemReporter.close(); ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/') }

    private fun waitFor(text: String) = rule.waitUntil(20_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun forgetControlState(minimum: Long) {
        app.getSharedPreferences("control_plane", Context.MODE_PRIVATE).edit().putLong("min_app_version_code", minimum).commit()
        ControlPlane::class.java.getDeclaredField("stateFlowInternal").apply { isAccessible = true }
            .let { @Suppress("UNCHECKED_CAST") (it.get(ControlPlane) as MutableStateFlow<ControlState?>).value = null }
    }

    @Test fun anErrorDuringSetupCanBeReported() {
        forgetControlState(0)
        val wrongLink = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("https://example.org/join/nothing"))
        ActivityScenario.launch<MainActivity>(wrongLink).use {
            waitFor(REPORT_LABEL)
            // The start-up screen lies over the card for a moment and takes the taps until it is gone.
            rule.waitUntil(20_000) {
                rule.onNodeWithText(REPORT_LABEL).performClick()
                ProblemReporter.stage.value != null
            }
            waitFor("Send report")
            rule.onNodeWithText("Send report").performScrollTo().performClick()
            waitFor("Your report is saved")
        }
        val saved = ProblemReports.waiting(app).single().readText()
        assertTrue(saved, saved.contains("\"code\":\"QR_SCAN ") && saved.contains("\"screen\":\"Setup\"") && saved.contains("PROBLEM_SHOWN"))
        assertTrue("the link itself stays on the phone", "example.org/join" !in saved)
    }

    /** Where the rest of the app is closed off, a crash of the last run can still be reported. */
    @Test fun aCrashCanBeReportedFromTheUpdateScreen() {
        forgetControlState(BuildConfig.VERSION_CODE + 1L)
        app.getSharedPreferences("problem_reports", Context.MODE_PRIVATE).edit().putLong("crash_seen_at", 1).commit()
        File(app.filesDir, "last_crash.txt").writeText("ERROR uncaught cause[0]=java.lang.IllegalStateException at=com.pratham.cloudstorage.X.y:1")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Time for a quick update")
            waitFor("Enablit closed unexpectedly")
            rule.onNodeWithText("Report it").performClick()
            waitFor("Send report")
            assertEquals("java.lang.IllegalStateException at com.pratham.cloudstorage.X.y", (ProblemReporter.stage.value as ProblemReporter.Stage.Writing).problem.code)
        }
    }
}
