package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val REPORT_LABEL = "Report this problem"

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
        GBottomSheet(onDismiss = ProblemReporter::close, title = REPORT_LABEL) { ProblemReportSheet(now) }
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

@Composable
internal fun ProblemReportSheet(stage: ProblemReporter.Stage) {
    val context = LocalContext.current
    val c = GraphiteTheme.colors
    if (stage is ProblemReporter.Stage.Done) { ReportEnd(stage); return }

    val problem = when (stage) {
        is ProblemReporter.Stage.Writing -> stage.problem
        is ProblemReporter.Stage.Sending -> stage.problem
        is ProblemReporter.Stage.Done -> return
    }
    val sending = stage is ProblemReporter.Stage.Sending
    val id = (stage as? ProblemReporter.Stage.Writing)?.id
    var note by rememberSaveable { mutableStateOf("") }
    var withDevice by rememberSaveable { mutableStateOf(ControlPlane.shareDeviceDetails(context)) }
    var showing by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (problem.kind == ProblemKind.MANUAL) "Tell us what went wrong. The recent log goes along, so we can see what happened."
            else "“${problem.title}”. The recent log goes along, so we can see what happened and fix it.",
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
            "Your name, passwords, file names and phone code are not in it.",
            style = EnablitTypographyV2.bodySmall, color = c.text2
        )
        GTextLink(if (showing) "Hide what's sent" else "See what's sent", { showing = !showing })
        if (showing && id != null) {
            val text by produceState("", id, note, withDevice) {
                value = withContext(Dispatchers.IO) { ProblemReports.compose(context, problem, note, withDevice, id).readable() }
            }
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2),
                contentPadding = PaddingValues(12.dp)
            ) { items(text.lines()) { Text(it, style = GraphiteType.code, color = c.text) } }
        }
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
        Text("Its reference is $reference. Mention it if you write to us about this.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
    }
    GButton("Done", ProblemReporter::close, style = GButtonStyle.Primary, fullWidth = true)
    if (done.outcome != ProblemReports.Outcome.SENT) {
        GButton(if (copied) "Copied" else "Copy report", { clipboard.setText(AnnotatedString(done.report.readable())); copied = true },
            style = GButtonStyle.Tertiary, icon = Lucide.Copy, fullWidth = true)
    }
}

private const val CRASH_QUESTION_DELAY_MS = 2_500L
