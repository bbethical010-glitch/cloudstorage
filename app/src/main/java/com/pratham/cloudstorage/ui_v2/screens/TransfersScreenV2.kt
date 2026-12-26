package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.listCardSegment
import com.pratham.cloudstorage.ui_v2.copy.deviceRows
import com.pratham.cloudstorage.ui_v2.copy.historyRows
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.platform.LocalContext
import java.util.Date
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.transferProgressCaption
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GLift
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatusBadge
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.components.graphite.progressTone
import com.pratham.cloudstorage.ui_v2.components.graphite.toGStatus
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plain words for each transfer state (P1). The enum's own labels stay for logs and notifications; S12 still
 * holds: nothing reads "done" unless the phone confirmed it. While a file is moving it reads only "Uploading" or
 * "Downloading" (owner request 2026-12-22): the brief waits between chunks and the final check used to flash
 * "Waiting for the other side" and "Checking it arrived safely", which looked like trouble.
 */
internal fun TransferStatus.plainLabel(isDownload: Boolean): String = when (this) {
    TransferStatus.ACTIVE, TransferStatus.WAITING, TransferStatus.VERIFYING -> if (isDownload) "Downloading" else "Uploading"
    TransferStatus.CANCEL_REQUESTED -> "Stopping…"
    TransferStatus.COMPLETED -> "Done"
    TransferStatus.FAILED -> "Didn't finish"
    TransferStatus.CANCELLED -> "Stopped"
    TransferStatus.INTERRUPTED -> "Interrupted. Send it again."
    TransferStatus.NEEDS_REVIEW -> "Not sure it finished. Check the file."
    TransferStatus.PAUSED -> "Paused. Send it again to finish."
}

/** The person on this phone is saving it here from another device; nobody has to send it. */
private val TransferItem.savingHere get() = isDownload && source == TransferSource.OTHER_DEVICE
internal val TransferItem.plainLabel: String get() = if (savingHere && status == TransferStatus.INTERRUPTED) "Interrupted. Save it again." else status.plainLabel(isDownload)

/** "About 3 minutes left", or null while that isn't known. */
internal fun TransferItem.timeLeft(now: Long): String? = if (totalBytes > 0) timeLeft(totalBytes - bytesTransferred, steadySpeed(now)) else null

/** "About 3 minutes left", once the speed says something. */
internal fun timeLeft(bytesLeft: Long, speed: Long): String? {
    if (speed <= 0 || bytesLeft <= 0) return null
    val minutes = (bytesLeft / speed + 59) / 60
    return when {
        bytesLeft / speed < 45 -> "Less than a minute left"
        minutes <= 1 -> "About a minute left"
        minutes < 90 -> "About $minutes minutes left"
        else -> "About ${(minutes + 30) / 60} hours left"
    }
}

/**
 * Activity: what is moving now, what didn't get through, and then who did what with the files, day by day. Stopping a
 * transfer asks first.
 */
@Composable
fun TransfersScreenV2(
    snapshot: TransferSnapshot,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
    /** What happened on this phone's drive, newest first. */
    events: List<AuditEvent> = emptyList(),
    /** What the owner is called in [events]. */
    owner: String? = null,
) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cancelTargetId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var allUnfinished by rememberSaveable { mutableStateOf(false) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    // What arrived is in the history; here is only what did not.
    val unfinished = remember(snapshot) { snapshot.history.filter { it.status != TransferStatus.COMPLETED } }
    val today = friendlyDay(now, now)
    val days = remember(snapshot.history, events, owner, today) {
        (historyRows(events, owner) + deviceRows(snapshot.history)).sortedByDescending { it.at }.groupBy { friendlyDay(it.at) }.toList()
    }
    // The list stays with the row that was on top, so a new transfer would appear above it, out of sight with its Stop
    // button (phone test 2026-12-26). Whoever is at the top sees it; whoever reads further down isn't pulled away.
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val atTop = Snapshot.withoutReadObservation { list.firstVisibleItemIndex == 0 } // Read here: the list below moves it.
    DisposableEffect(snapshot.active.map { it.id }, unfinished.firstOrNull()?.id) {
        if (atTop) scope.launch { list.scrollToItem(0) }
        onDispose {}
    }
    val clock = remember { android.text.format.DateFormat.getTimeFormat(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Activity", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })

        // An if/else, not an early `return@Column`: this Compose compiler mis-tracks an early return from an inline
        // layout lambda, and the empty list crashed the whole app (and the node with it) on opening this tab.
        if (snapshot.active.isEmpty() && unfinished.isEmpty() && days.isEmpty()) {
            GEmptyState(
                icon = Lucide.ArrowDownUp,
                title = "Nothing yet",
                message = "Files show up here while they move. After that you see who added, opened or changed what."
            )
        } else LazyColumn(Modifier.fillMaxSize(), list) {
            if (snapshot.active.isNotEmpty()) {
                item(key = "moving") { GSectionHeader("Moving now", Modifier.padding(bottom = 6.dp)) }
                items(snapshot.active, key = { "active:" + it.id }) { item ->
                    ActiveRow(item, now, reduceMotion, Modifier.padding(bottom = 12.dp, end = 4.dp), onStop = { cancelTargetId = item.id })
                }
            }
            if (unfinished.isNotEmpty()) {
                item(key = "unfinished") { GSectionHeader("Didn't finish", Modifier.padding(bottom = 6.dp), trailing = { GTextLink("Clear list", { confirmClear = true }) }) }
                val newest = unfinished.firstOrNull { it.status.isProblem }
                // A long list would push the history out of sight. One more than the limit isn't worth a tap.
                val folded = unfinished.size > UNFINISHED_SHOWN + 1
                val shown = if (folded && !allUnfinished) unfinished.take(UNFINISHED_SHOWN) else unfinished
                itemsIndexed(shown, key = { _, item -> "unfinished:" + item.id }) { i, item ->
                    GListRow(item.filename, item.plainLabel, Modifier.listCardSegment(c, i == 0, i == shown.lastIndex && newest == null && !folded),
                        leading = { GIconTile(if (item.status.isProblem) Lucide.TriangleAlert else Lucide.CirclePause, if (item.status.isProblem) c.tintRed else c.tintMustard) })
                }
                if (folded) item(key = "all-unfinished") {
                    Box(Modifier.fillMaxWidth().listCardSegment(c, first = false, last = newest == null), contentAlignment = Alignment.Center) {
                        GTextLink(if (allUnfinished) "Show fewer" else "Show all ${unfinished.size}", { allUnfinished = !allUnfinished })
                    }
                }
                if (newest != null) item(key = "report") {
                    // The newest one; the log has them all.
                    Box(Modifier.fillMaxWidth().listCardSegment(c, first = false, last = true), contentAlignment = Alignment.Center) {
                        ReportProblemLink(AppProblem("Files didn't finish",
                            "TRANSFER ${newest.status} ${if (newest.isDownload) "DOWNLOAD" else "UPLOAD"} ${newest.source} http=${newest.responseStatus ?: "none"}"))
                    }
                }
                item(key = "unfinished-end") { Spacer(Modifier.height(12.dp)) }
            }
            days.forEach { (day, rows) ->
                item(key = "day:$day") { GSectionHeader(day, Modifier.padding(bottom = 6.dp)) }
                itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
                    GListRow(row.title, listOfNotNull(row.place, clock.format(Date(row.at))).joinToString(" · "), Modifier.listCardSegment(c, i == 0, i == rows.lastIndex), icon = row.icon)
                }
                item(key = "end:$day") { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    cancelTargetId?.let { id ->
        val target = snapshot.active.firstOrNull { it.id == id }
        GDialog(
            title = "Stop ${if (target?.savingHere == true) "saving" else "sending"} “${target?.filename ?: "this file"}”?",
            message = "The part that already arrived is thrown away. You can ${if (target?.savingHere == true) "save" else "send"} it again later.",
            confirmLabel = "Stop",
            dismissLabel = "Keep going",
            onConfirm = {
                onCancelTransfer(id)
                cancelTargetId = null
            },
            onDismiss = { cancelTargetId = null },
            destructive = true,
            icon = Lucide.CirclePause,
        )
    }
    if (confirmClear) {
        GDialog(
            title = "Clear this list?",
            message = "This only clears the list. Your files stay where they are.",
            confirmLabel = "Clear list",
            onConfirm = {
                onClearHistory()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

private const val UNFINISHED_SHOWN = 3

@Composable
private fun ActiveRow(item: TransferItem, now: Long, reduceMotion: Boolean, modifier: Modifier, onStop: () -> Unit) {
    val c = GraphiteTheme.colors
    val status = item.status.toGStatus(item.isDownload)
    val progress = if (item.totalBytes > 0L) (item.bytesTransferred.toFloat() / item.totalBytes).coerceIn(0f, 1f) else null
    val speed = item.recentSpeed(now)
    GCard(modifier, contentPadding = 12.dp, lift = GLift.Card) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(if (item.isDownload) Lucide.Download else Lucide.Upload, if (item.isDownload) c.tintBlue else c.tintRed)
            Column(Modifier.weight(1f)) {
                Text(item.filename, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${item.plainLabel} · ${transferBytes(item.bytesTransferred)} of ${if (item.totalBytes > 0) transferBytes(item.totalBytes) else "unknown size"}",
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2
                )
            }
            GIconButton(Lucide.X, "Stop ${if (item.savingHere) "saving" else "sending"} ${item.filename}", onStop)
        }
        GProgressBar(progress, status.progressTone(), Modifier.padding(top = 10.dp, bottom = 8.dp), reduceMotion = reduceMotion)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val caption = transferProgressCaption(item.bytesTransferred, item.totalBytes)
            // "42% done" is drawn as "42%"; TalkBack still hears the whole phrase.
            Text(
                caption.removeSuffix(" done"),
                style = EnablitTypographyV2.titleSmall,
                color = c.text,
                modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = caption }
            )
            val pace = listOfNotNull(if (speed > 0) "${transferBytes(speed)}/s" else null, item.timeLeft(now)).joinToString(" · ")
            if (pace.isNotEmpty()) Text(pace, style = EnablitTypographyV2.bodySmall, color = c.text2, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/** Ended by itself without arriving. Stopping one by hand is not a problem, and a paused one goes on later. */
private val TransferStatus.isProblem get() = this == TransferStatus.FAILED || this == TransferStatus.INTERRUPTED || this == TransferStatus.NEEDS_REVIEW
