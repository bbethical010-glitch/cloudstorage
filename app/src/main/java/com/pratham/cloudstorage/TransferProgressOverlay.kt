package com.pratham.cloudstorage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ──────────────────────────────────────────────────────────────────────────────
// Transfer Progress Overlay — Floating Compose Component for Live Transfer Stats
//
// Displays real-time transfer progress for uploads/downloads initiated from
// the Web Console (via WebRTC/Relay) or locally. Shows collapsed pill at bottom
// of screen, expandable to per-file detail view.
// ──────────────────────────────────────────────────────────────────────────────

@Composable
fun TransferProgressOverlay(
    transferState: TransferState?,
    transferItems: Map<String, TransferItem>,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    // Auto-collapse when transfers complete
    LaunchedEffect(transferState?.isComplete) {
        if (transferState?.isComplete == true) {
            isExpanded = false
        }
    }

    AnimatedVisibility(
        visible = transferState != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (transferState != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column {
                    // Collapsed header — always visible
                    TransferHeader(
                        state = transferState,
                        isExpanded = isExpanded,
                        onToggle = { isExpanded = !isExpanded }
                    )

                    // Progress bar
                    val animatedProgress by animateFloatAsState(
                        targetValue = transferState.progress.coerceIn(0f, 1f),
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 100),
                        label = "transfer_progress"
                    )
                    LinearProgressIndicator(
                        progress = animatedProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = if (transferState.isComplete)
                            MaterialTheme.colorScheme.tertiary
                        else
                            MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )

                    // Expanded detail view
                    AnimatedVisibility(
                        visible = isExpanded && transferItems.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        TransferDetailList(items = transferItems.values.toList())
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferHeader(
    state: TransferState,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Direction icon
        Icon(
            imageVector = if (state.isComplete) Icons.Filled.CheckCircle
            else if (state.isDownload) Icons.Filled.ArrowDownward
            else Icons.Filled.ArrowUpward,
            contentDescription = null,
            tint = if (state.isComplete) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )

        Spacer(Modifier.width(10.dp))

        // Primary filename + status
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (state.isComplete) "Transfer Complete"
                else state.primaryFileName.ifEmpty { "Transferring…" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!state.isComplete && state.activeFiles > 1) {
                Text(
                    text = "${state.activeFiles} files active",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Percentage
        Text(
            text = "${state.percent}%",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (state.isComplete) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.primary
        )

        // Speed
        if (!state.isComplete && state.speedBps > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = overlayFormatSpeed(state.speedBps),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.width(4.dp))

        // Expand/collapse
        Icon(
            imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun TransferDetailList(items: List<TransferItem>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Divider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        items.sortedByDescending { it.totalBytes }.take(10).forEach { item ->
            TransferItemRow(item = item)
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun TransferItemRow(item: TransferItem) {
    val progress = if (item.totalBytes > 0) {
        (item.bytesTransferred.toFloat() / item.totalBytes).coerceIn(0f, 1f)
    } else 0f

    val isComplete = item.bytesTransferred >= item.totalBytes

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (item.isDownload) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
            contentDescription = null,
            tint = if (isComplete) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )

        Spacer(Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.filename,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(2.dp))

            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp)),
                color = if (isComplete) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        Spacer(Modifier.width(8.dp))

        Text(
            text = "${overlayFormatBytes(item.bytesTransferred)} / ${overlayFormatBytes(item.totalBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
    }
}

// ── Formatting Helpers (prefixed to avoid conflicts with MainActivity) ───────

private fun overlayFormatSpeed(bytesPerSec: Long): String {
    return when {
        bytesPerSec < 1024 -> "$bytesPerSec B/s"
        bytesPerSec < 1024 * 1024 -> "${bytesPerSec / 1024} KB/s"
        else -> "${"%.1f".format(bytesPerSec / (1024.0 * 1024.0))} MB/s"
    }
}

private fun overlayFormatBytes(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${"%.1f".format(bytes / 1024.0)} KB"
        bytes < 1024 * 1024 * 1024 -> "${"%.1f".format(bytes / (1024.0 * 1024.0))} MB"
        else -> "${"%.2f".format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
    }
}
