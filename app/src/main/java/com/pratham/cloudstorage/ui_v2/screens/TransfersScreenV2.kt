package com.pratham.cloudstorage.ui_v2.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/**
 * Activity (G3f): files moving now, then what finished. Same parameters and callbacks as before; stopping a
 * transfer still asks first.
 */
@Composable
fun TransfersScreenV2(
    snapshot: TransferSnapshot,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = GraphiteTheme.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cancelTargetId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Activity", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })
                Text(
                    when (snapshot.active.size) {
                        0 -> "Nothing moving right now"
                        1 -> "1 file moving"
                        else -> "${snapshot.active.size} files moving"
                    },
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2
                )
            }
        }

        // An if/else, not an early `return@Column`: this Compose compiler mis-tracks an early return from an inline
        // layout lambda, and the empty list crashed the whole app (and the node with it) on opening this tab.
        if (snapshot.items.isEmpty()) {
            GEmptyState(
                icon = Lucide.ArrowDownUp,
                title = "Nothing yet",
                message = "Files moving to or from your drive show up here while they move."
            )
        } else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (snapshot.active.isNotEmpty()) {
                item { Text("Moving now", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() }) }
                items(snapshot.active, key = { it.id }) { item ->
                    ActiveRow(item, now, reduceMotion, onStop = { cancelTargetId = item.id })
                }
            }
            if (snapshot.history.isNotEmpty()) {
                // Completed, failed, stopped and unconfirmed items alike (S12: no blanket "completed").
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Finished", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
                        GTextLink("Clear list", { confirmClear = true })
                    }
                }
                snapshot.history.firstOrNull { it.status.isProblem }?.let { latest ->
                    item {
                        Column {
                            Text("Something didn't finish. If it keeps happening, tell us about it.", style = EnablitTypographyV2.bodySmall, color = c.text2)
                            // The newest one; the log has them all.
                            ReportProblemLink(AppProblem("Files didn't finish",
                                "TRANSFER ${latest.status} ${if (latest.isDownload) "DOWNLOAD" else "UPLOAD"} ${latest.source} http=${latest.responseStatus ?: "none"}"))
                        }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface)
                            .border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(GraphiteRadius.Card))
                    ) {
                        snapshot.history.forEachIndexed { i, item ->
                            if (i > 0) GDivider()
                            FinishedRow(item)
                        }
                    }
                }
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
            title = "Clear the finished list?",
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

@Composable
private fun ActiveRow(item: TransferItem, now: Long, reduceMotion: Boolean, onStop: () -> Unit) {
    val c = GraphiteTheme.colors
    val status = item.status.toGStatus(item.isDownload)
    val progress = if (item.totalBytes > 0L) (item.bytesTransferred.toFloat() / item.totalBytes).coerceIn(0f, 1f) else null
    val speed = item.recentSpeed(now)
    GCard(lift = GLift.Card) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.filename, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${transferBytes(item.bytesTransferred)} of ${if (item.totalBytes > 0) transferBytes(item.totalBytes) else "unknown size"}" +
                        if (speed > 0) " · ${transferBytes(speed)}/s" else "",
                    style = GraphiteType.technical,
                    color = c.text2
                )
            }
            GIconButton(Lucide.X, "Stop ${if (item.savingHere) "saving" else "sending"} ${item.filename}", onStop, outlined = true)
        }
        GProgressBar(progress, status.progressTone(), Modifier.padding(top = 10.dp, bottom = 8.dp), reduceMotion = reduceMotion, height = 18.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val caption = transferProgressCaption(item.bytesTransferred, item.totalBytes)
            // "42% done" is drawn as a big "42%"; TalkBack still hears the whole phrase.
            Text(
                caption.removeSuffix(" done"),
                style = if (item.totalBytes > 0) GraphiteType.figure else EnablitTypographyV2.labelMedium,
                color = c.text,
                modifier = Modifier.weight(1f).semantics { contentDescription = caption }
            )
            GStatusBadge(status, label = item.plainLabel, solid = status == GStatus.Uploading)
        }
    }
}

/** Ended by itself without arriving. Stopping one by hand is not a problem, and a paused one goes on later. */
private val TransferStatus.isProblem get() = this == TransferStatus.FAILED || this == TransferStatus.INTERRUPTED || this == TransferStatus.NEEDS_REVIEW

@Composable
private fun FinishedRow(item: TransferItem) {
    val c = GraphiteTheme.colors
    val label = item.plainLabel
    // Short words sit at the end of the row. A sentence, or large text, goes under the file details at full width.
    val badgeAtEnd = label.length <= 14 && LocalDensity.current.fontScale <= 1.15f
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(if (item.isDownload) Lucide.ArrowDown else Lucide.ArrowUp, contentDescription = if (item.isDownload) "Download" else "Upload", tint = c.text)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.filename, style = EnablitTypographyV2.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(transferBytes(item.totalBytes), style = GraphiteType.technical, color = c.text2)
            if (!badgeAtEnd) GStatusBadge(item.status.toGStatus(item.isDownload), label = label)
        }
        if (badgeAtEnd) GStatusBadge(item.status.toGStatus(item.isDownload), label = label)
    }
}
