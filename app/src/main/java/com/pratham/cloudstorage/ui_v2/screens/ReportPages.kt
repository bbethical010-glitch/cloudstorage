package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.ProblemReports
import com.pratham.cloudstorage.ui_v2.components.WHAT_GOES_ALONG
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The reports made on this phone, newest first; null while they are read. */
@Composable
internal fun rememberReports(): List<MadeReport>? {
    val context = LocalContext.current
    val changes by ProblemReports.changes.collectAsState()
    return produceState<List<MadeReport>?>(null, changes) { value = withContext(Dispatchers.IO) { ProblemReports.history(context).all() } }.value
}

/** "3 sent", "2 sent, 1 waiting for internet", or null without any. */
internal fun reportsLine(reports: List<MadeReport>): String? = listOf(MadeReport.State.SENT to "sent", MadeReport.State.WAITING to "waiting for internet", MadeReport.State.NOT_SENT to "not sent")
    .mapNotNull { (state, word) -> reports.count { it.state == state }.takeIf { it > 0 }?.let { "$it $word" } }.joinToString(", ").ifEmpty { null }

/** The person's own words come first: that is how they know it again. */
internal val MadeReport.said: String get() = note?.lines()?.firstOrNull { it.isNotBlank() } ?: title

internal fun reportDay(at: Long, now: Long = System.currentTimeMillis()): String {
    val start = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    if (at >= start.timeInMillis) return "today ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))}"
    start.add(Calendar.DAY_OF_YEAR, -1)
    return if (at >= start.timeInMillis) "yesterday" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
}
private fun MadeReport.how() = when (state) { MadeReport.State.SENT -> "Sent"; MadeReport.State.WAITING -> "Waiting for internet"; MadeReport.State.NOT_SENT -> "Not sent" }

/** Report a problem: a few words and one button. The log goes along without being shown. */
@Composable
fun ReportPage(onReports: () -> Unit, onBack: () -> Unit, reports: List<MadeReport>? = rememberReports()) = Page(MorePage.Report, onBack) {
    val context = LocalContext.current
    val stage by ProblemReporter.stage.collectAsState()
    var note by rememberSaveable { mutableStateOf("") }
    val sending = stage is ProblemReporter.Stage.Sending
    // Kept until it is safe, so a report that couldn't be sent can be tried again.
    LaunchedEffect(stage) { val end = stage; if (end is ProblemReporter.Stage.Done && end.byHand && end.outcome != ProblemReports.Outcome.FAILED) note = "" }
    Words("Tell us what went wrong, in your own words.")
    GTextField(note, { note = it.take(ProblemReports.NOTE_LIMIT) }, "What went wrong?", singleLine = false, minLines = 5, enabled = !sending)
    GButton("Send report", { ProblemReporter.sendByHand(context, note) }, Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, enabled = note.isNotBlank() && !sending, loading = sending, fullWidth = true)
    Words(WHAT_GOES_ALONG)
    GListCard { GListRow("Your reports", reports?.let(::reportsLine) ?: "None so far", icon = Lucide.FileText, onClick = onReports) }
}

/** Your reports: everything reported from this phone, with the number to mention. */
@Composable
fun YourReportsPage(onNew: () -> Unit, onBack: () -> Unit, reports: List<MadeReport>? = rememberReports(), nowMs: Long = System.currentTimeMillis()) = Page(MorePage.Reports, onBack) {
    var open by remember { mutableStateOf<MadeReport?>(null) }
    if (reports != null && reports.isEmpty()) GEmptyState(Lucide.FileText, "No reports yet", "When you report a problem, it shows up here with its number.")
    else if (reports != null) {
        val (week, earlier) = reports.partition { nowMs - it.at < 7 * 86_400_000L }
        listOf("This week" to week, "Earlier" to earlier).filter { it.second.isNotEmpty() }.forEach { (title, some) ->
            GSectionHeader(title)
            GListCard { some.forEachIndexed { index, one ->
                if (index > 0) GDivider()
                GListRow(one.said, "${one.how()} · ${reportDay(one.at, nowMs)} · ${one.reference}", lineMax = 2, onClick = { open = one }, onClickLabel = "Read it")
            } }
        }
        Words("Kept on this phone only. Tap one to read what you wrote and copy its number.")
    }
    GButton("Report something new", onNew, icon = Lucide.Bug, fullWidth = true)

    open?.let { one -> GBottomSheet({ open = null }, one.title) {
        val clipboard = LocalClipboardManager.current
        var copied by remember { mutableStateOf(false) }
        Text("${one.how()} · ${reportDay(one.at, nowMs)}", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
        one.note?.let { SelectionContainer { Text(it, style = EnablitTypographyV2.bodyLarge, color = GraphiteTheme.colors.text) } }
        Text("Its number is ${one.reference}. Mention it if you write to us about this.", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
        GButton(if (copied) "Copied" else "Copy number", { clipboard.setText(AnnotatedString(one.reference)); copied = true }, icon = Lucide.Copy, fullWidth = true)
    } }
}
