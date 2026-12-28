package com.pratham.cloudstorage.ui_v2.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.FileLink
import com.pratham.cloudstorage.LinkMade
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileTypeIcon
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.files.whenAdded
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import kotlinx.coroutines.launch

/** "3 days left". Rounded up, except that nothing is said to last longer than it does by more than that. */
internal fun linkLeft(until: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = (until - now) / 60_000
    val days = Math.round(minutes / 1440.0); val hours = Math.round(minutes / 60.0)
    return when {
        minutes <= 0 -> "ended"
        minutes < 60 -> "less than an hour left"
        hours < 24 -> if (hours == 1L) "1 hour left" else "$hours hours left"
        else -> if (days <= 1L) "1 day left" else "$days days left"
    }
}

private val LINK_HOURS = listOf(1 to "1 hour", 24 to "1 day", 168 to "7 days")

@Composable
private fun EntryIcon(entry: NativeFileEntry) = GFileTypeIcon(fileTypeClassOf(entry.document.directory, entry.document.mimeType, entry.document.name))

/** Which file: one of the newest, or any other of this phone's drive. */
@Composable
internal fun PickFileSheet(library: PhoneLibraryState, actions: PhoneFilesActions, onPick: (NativeFileEntry) -> Unit, onDismiss: () -> Unit) {
    val c = GraphiteTheme.colors
    var newest by remember { mutableStateOf(!library.recent.isNullOrEmpty()) }
    var path by remember { mutableStateOf(CanonicalStoragePath.parse("")) }
    var shown by remember { mutableStateOf<Result<List<NativeFileEntry>>?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(path, tries, newest) { if (!newest) { shown = null; shown = actions.inside(path) } }
    GBottomSheet(onDismiss, "Share a file") {
        Text("Choose the file. Whoever gets its link sees only this file.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        GSegmented(listOf(true to "Newest", false to "All files"), newest, { newest = it })
        if (!newest && path.segments.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            GIconButton(Lucide.ArrowLeft, "Go up a folder", { path = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/")) })
            Text(path.segments.last(), style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        }
        val files = if (newest) library.recent?.take(30)?.let { Result.success(it) } else shown
        val inside = files?.getOrNull()
        when {
            files == null -> Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = "Reading the folder" }, color = c.text) }
            inside == null -> GErrorCard(GErrorLevel.Nudge, "Can't show this folder", files.exceptionOrNull()?.message ?: "Try again.", AppProblem("Can't show this folder", "SHARE_PICK"), fixLabel = "Try again", onFix = { tries++ })
            inside.isEmpty() -> Text(if (newest) "No files on your drive yet." else "Nothing in this folder.", style = EnablitTypographyV2.bodyMedium, color = c.text2, modifier = Modifier.padding(vertical = 24.dp))
            else -> GListCard(Modifier.weight(1f, fill = false)) { LazyColumn {
                itemsIndexed(inside, key = { _, entry -> entry.path.relative }) { index, entry ->
                    if (index > 0) GDivider()
                    val document = entry.document
                    GListRow(document.name, if (document.directory) null else "${transferBytes(document.size ?: 0)} · ${whenAdded(document.modified)}", leading = { EntryIcon(entry) }, arrow = document.directory,
                        onClick = { if (document.directory) path = entry.path else onPick(entry) }, onClickLabel = if (document.directory) "Open folder" else "Share this file")
                }
            } }
        }
    }
}

/** How long the link works; then the link, to send. */
@Composable
internal fun ShareFileSheet(file: NativeFileEntry, cloudOn: Boolean, starting: Boolean, onTurnOn: () -> Unit, onMake: suspend (NativeFileEntry, Int) -> LinkMade, onDismiss: () -> Unit) {
    val c = GraphiteTheme.colors
    val scope = rememberCoroutineScope()
    var hours by remember { mutableStateOf(24) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LinkMade?>(null) }
    val made = result as? LinkMade.Yes
    if (made != null) FileLinkSheet(made.link, "Your link is ready", null, onDismiss)
    else GBottomSheet(onDismiss, "Share “${file.document.name}”") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Anyone with the link can open this file, and nothing else.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            Text("How long does the link work?", style = EnablitTypographyV2.titleSmall, color = c.text)
            GSegmented(LINK_HOURS, hours, { hours = it })
            (result as? LinkMade.No)?.let { ProblemText(it.why, it.problem) }
            if (cloudOn) GButton("Make a link", { working = true; scope.launch { try { result = onMake(file, hours) } finally { working = false } } },
                Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Link, enabled = !working, loading = working, fullWidth = true)
            else {
                Text("Links work while your cloud is on.", style = EnablitTypographyV2.bodyMedium, color = c.text)
                GButton(if (starting) "Turning on…" else "Turn on my cloud", onTurnOn, Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Power, enabled = !starting, loading = starting, fullWidth = true)
            }
        }
    }
}

/** One link: send it, copy it, or end it. */
@Composable
internal fun FileLinkSheet(link: FileLink, title: String, onStop: (() -> Unit)?, onDismiss: () -> Unit) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    GBottomSheet(onDismiss, title) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GListCard { GListRow(link.name, "Anyone with the link · ${linkLeft(link.expiresAt)}", leading = { GFileTypeIcon(fileTypeClassOf(link.directory, null, link.name)) }) }
            Text("It works while your cloud is on.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            val copy = { clipboard.setText(AnnotatedString(link.url)); copied = true }
            GButton("Send link", {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link.url)
                try { context.startActivity(Intent.createChooser(send, "Send the link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: ActivityNotFoundException) { DebugEventLogger.failure("LINK_SEND", e); copy() }
            }, Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
            GButton(if (copied) "Copied" else "Copy link", copy, icon = Lucide.Copy, fullWidth = true)
            if (onStop != null) GButton("Stop this link", { onStop(); onDismiss() }, style = GButtonStyle.QuietDestructive, icon = Lucide.Link2Off, fullWidth = true)
        }
    }
}
