package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.transferProgressCaption
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatusBadge
import com.pratham.cloudstorage.ui_v2.components.graphite.progressTone
import com.pratham.cloudstorage.ui_v2.components.graphite.toGStatus
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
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
                Text("Activity", style = EnablitTypographyV2.headlineSmall, color = c.text, modifier = Modifier.semantics { heading() })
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
            if (snapshot.history.isNotEmpty()) GButton("Clear list", { confirmClear = true }, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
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
                item { Text("Moving now", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() }) }
                items(snapshot.active, key = { it.id }) { item ->
                    ActiveRow(item, now, reduceMotion, onStop = { cancelTargetId = item.id })
                }
            }
            if (snapshot.history.isNotEmpty()) {
                // Completed, failed, stopped and unconfirmed items alike (S12: no blanket "completed").
                item {
                    Text("Finished", style = EnablitTypographyV2.titleSmall, color = c.text,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() })
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface)) {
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
            title = "Stop sending “${target?.filename ?: "this file"}”?",
            message = "The part that already arrived is thrown away. You can send it again later.",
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
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (item.isDownload) Lucide.ArrowDown else Lucide.ArrowUp, contentDescription = null, tint = c.text2)
            Column(Modifier.weight(1f)) {
                Text(item.filename, style = EnablitTypographyV2.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${transferBytes(item.bytesTransferred)} of ${if (item.totalBytes > 0) transferBytes(item.totalBytes) else "unknown size"}" +
                        if (speed > 0) " · ${transferBytes(speed)}/s" else "",
                    style = GraphiteType.technical,
                    color = c.text2
                )
            }
            GIconButton(Lucide.X, "Stop sending ${item.filename}", onStop)
        }
        GProgressBar(progress, status.progressTone(), reduceMotion = reduceMotion)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(transferProgressCaption(item.bytesTransferred, item.totalBytes), style = EnablitTypographyV2.labelMedium, color = c.text2, modifier = Modifier.weight(1f))
            GStatusBadge(status, label = item.status.plainLabel(item.isDownload))
        }
    }
}

@Composable
private fun FinishedRow(item: TransferItem) {
    val c = GraphiteTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(if (item.isDownload) Lucide.ArrowDown else Lucide.ArrowUp, contentDescription = if (item.isDownload) "Download" else "Upload", tint = c.text2)
        // The status sits under the file details so it keeps the full width at large text sizes.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.filename, style = EnablitTypographyV2.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(transferBytes(item.totalBytes), style = GraphiteType.technical, color = c.text2)
            GStatusBadge(item.status.toGStatus(item.isDownload), label = item.status.plainLabel(item.isDownload))
        }
    }
}
