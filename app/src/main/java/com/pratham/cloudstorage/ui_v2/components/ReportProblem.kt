package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.CrashRecorder
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.ProblemReports
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCheckboxRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val REPORT_LABEL = "Report this problem"

/** The log goes along with every report. It isn't shown, but it is said. */
internal const val WHAT_GOES_ALONG = "Technical details from the app go along, so we can find the cause. Your file names, name and passwords are never in them."

/** Goes with every error on screen (docs/production/PROBLEM_REPORTS.md). Showing it also notes the error in the log. */
@Composable
fun ReportProblemLink(problem: AppProblem, modifier: Modifier = Modifier) {
    LaunchedEffect(problem.code) { ProblemReporter.shown(problem) }
    GTextLink(REPORT_LABEL, { ProblemReporter.ask(problem) }, modifier)
}

/**
 * This phone's record wasn't deleted. One problem for everybody, wherever it is said: a report must not tell an adult who
 * asked for it from a cloud for someone under 18 (docs/production/UNDER_18.md).
 */
internal val RECORD_NOT_DELETED = AppProblem("Couldn't delete this phone's record", "SERVICE_FORGET", screen = "What Enablit shares")

/** An error said in a line of text, inside a form or a dialog where a card would be too much. */
@Composable
fun ProblemText(text: String, problem: AppProblem, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(text, style = EnablitTypographyV2.bodySmall, color = GraphiteTheme.colors.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        ReportProblemLink(problem)
    }
}

/** The report sheet and the question after a crash. Once, over the whole app, so they also work where the app is closed off. */
@Composable
fun ProblemReportHost() {
    val context = LocalContext.current
    val stage by ProblemReporter.stage.collectAsState()
    stage?.let { now ->
        GBottomSheet(onDismiss = ProblemReporter::close, title = if (now.byHand) "Report a problem" else REPORT_LABEL) { ProblemReportSheet(now) }
    }

    var crash by remember { mutableStateOf<AppProblem?>(null) }
    LaunchedEffect(Unit) {
        val found = withContext(Dispatchers.IO) { CrashRecorder.unseen(context) } ?: return@LaunchedEffect
        delay(CRASH_QUESTION_DELAY_MS) // After the start-up screen.
        crash = found
    }
    crash?.let { problem ->
        val answered = { CrashRecorder.markSeen(context); crash = null }
        GDialog(
            title = problem.title,
            message = "Sorry about that. Send a report, and we can find out why and fix it.",
            confirmLabel = "Report it",
            dismissLabel = "Not now",
            onConfirm = { answered(); ProblemReporter.ask(problem) },
            onDismiss = answered,
            icon = Lucide.Bug,
        )
    }
}

private val ProblemReporter.Stage.byHand: Boolean get() = this is ProblemReporter.Stage.Sending && byHand || this is ProblemReporter.Stage.Done && byHand

@Composable
internal fun ProblemReportSheet(stage: ProblemReporter.Stage) {
    val context = LocalContext.current
    val c = GraphiteTheme.colors
    if (stage is ProblemReporter.Stage.Done) { ReportEnd(stage); return }

    if (stage.byHand) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(24.dp), color = c.text)
            Text("Sending your report…", style = EnablitTypographyV2.bodyLarge, color = c.text)
        }
        return
    }

    val problem = when (stage) {
        is ProblemReporter.Stage.Writing -> stage.problem
        is ProblemReporter.Stage.Sending -> stage.problem
        is ProblemReporter.Stage.Done -> return
    }
    val sending = stage is ProblemReporter.Stage.Sending
    var note by rememberSaveable { mutableStateOf("") }
    var withDevice by rememberSaveable { mutableStateOf(ControlPlane.shareDeviceDetails(context)) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (problem.kind == ProblemKind.MANUAL) "Tell us what went wrong, in your own words."
            else "“${problem.title}”",
            style = EnablitTypographyV2.bodyMedium, color = c.text2
        )
        GTextField(
            value = note,
            onValueChange = { note = it.take(ProblemReports.NOTE_LIMIT) },
            label = if (problem.kind == ProblemKind.MANUAL) "What went wrong?" else "What were you doing? (optional)",
            singleLine = false,
            enabled = !sending,
        )
        GCheckboxRow("Include this phone's maker and model", withDevice, { withDevice = it }, enabled = !sending)
        Text(
            WHAT_GOES_ALONG,
            style = EnablitTypographyV2.bodySmall, color = c.text2
        )
        GButton(
            "Send report", { ProblemReporter.send(context, note, withDevice) },
            style = GButtonStyle.Primary, loading = sending, fullWidth = true,
            enabled = problem.kind != ProblemKind.MANUAL || note.isNotBlank(),
        )
    }
}

@Composable
private fun ReportEnd(done: ProblemReporter.Stage.Done) {
    val c = GraphiteTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val reference = done.report.reference
    Text(
        when (done.outcome) {
            ProblemReports.Outcome.SENT -> "Thank you, we have your report."
            ProblemReports.Outcome.SAVED -> "Your report is saved. It goes out by itself once this phone can reach us."
            ProblemReports.Outcome.FAILED -> "The report couldn't be sent. Copy it, and send it to us another way."
        },
        style = EnablitTypographyV2.bodyLarge, color = c.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    if (done.outcome != ProblemReports.Outcome.FAILED) {
        Text("Its number is $reference. Mention it if you write to us about this. You find it again under More, Your reports.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
    }
    GButton("Done", ProblemReporter::close, style = GButtonStyle.Primary, fullWidth = true)
    // Only what couldn't go out: a saved one needs nothing from them.
    if (done.outcome == ProblemReports.Outcome.FAILED) {
        GButton(if (copied) "Copied" else "Copy report", { clipboard.setText(AnnotatedString(done.report.readable())); copied = true },
            style = GButtonStyle.Tertiary, icon = Lucide.Copy, fullWidth = true)
    }
}

private const val CRASH_QUESTION_DELAY_MS = 2_500L
