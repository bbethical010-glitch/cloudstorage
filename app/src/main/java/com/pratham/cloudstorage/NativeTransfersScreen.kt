package com.pratham.cloudstorage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*
import kotlinx.coroutines.delay
import java.util.Locale

internal fun transferBytes(bytes: Long): String = when {
    bytes < 0 -> "unknown total"
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f GiB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024))
    bytes >= 1024 -> String.format(Locale.US, "%.1f KiB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
fun NativeTransfersScreen(onExit: () -> Unit) {
    val snapshot by TransferManager.snapshot.collectAsState()
    val node by UploadNotificationManager.nodeStatus.collectAsState()
    val tunnel by ServerService.tunnelStatusFlow.collectAsState()

    BackHandler(onBack = onExit)
    NativeTransfersContent(
        snapshot = snapshot,
        node = node.name,
        relay = tunnel.name,
        onCancel = TransferManager::requestCancellation,
        onClearHistory = TransferManager::clearHistory
    )
}

@Composable
internal fun NativeTransfersContent(
    snapshot: TransferSnapshot,
    node: String,
    relay: String,
    onCancel: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cancelId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    val cancellation = snapshot.active.singleOrNull { it.id == cancelId && it.canCancel }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Transfers",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${snapshot.active.size} active transfer(s)",
                    style = MaterialTheme.typography.titleMedium,
                    color = Midnight,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Live upload and download progress for this phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                snapshot.warning?.let {
                    Text(
                        text = it,
                        color = AlertRed,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // Empty State
        if (snapshot.items.isEmpty()) {
            item {
                ESCEmptyState(
                    title = "No active transfers",
                    description = "Files you send or receive will show their progress and speed here.",
                    icon = Icons.Filled.Send
                )
            }
        }

        // Transfer Items (Active and History)
        items(snapshot.active + snapshot.history, key = { it.id }) { item ->
            ESCCard(
                shape = RoundedCornerShape(ESCRadius.Medium),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.filename,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            modifier = Modifier.weight(1f)
                        )
                        ESCStatusBadge(
                            label = if (item.isDownload) "Download" else "Upload",
                            color = if (item.isDownload) IceBlueDark else FreshMint
                        )
                    }

                    val progressPercent = item.percent?.let { it / 100f } ?: 0f
                    ESCProgressBar(progress = progressPercent)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${transferBytes(item.bytesTransferred)} of ${transferBytes(item.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )

                        if (!item.status.terminal) {
                            val speed = item.recentSpeed(now)
                            Text(
                                text = "${transferBytes(speed)}/s",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Midnight
                            )
                        } else {
                            Text(
                                text = item.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.status == TransferStatus.COMPLETED) FreshMint else AlertRed
                            )
                        }
                    }

                    if (!item.status.terminal && item.canCancel && item.status != TransferStatus.CANCEL_REQUESTED) {
                        ESCGhostButton(
                            text = "Cancel transfer",
                            onClick = { cancelId = item.id },
                            textColor = AlertRed
                        )
                    }
                }
            }
        }

        // History Actions
        if (snapshot.history.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                ESCSecondaryButton(
                    text = "Clear Finished Transfers",
                    onClick = onClearHistory,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Cancel Transfer Confirmation
    if (cancellation != null) {
        AlertDialog(
            onDismissRequest = { cancelId = null },
            title = {
                Text(
                    text = "Cancel transfer?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Stop transferring ${cancellation.filename}? Partially sent or received bytes will be discarded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Cancel Transfer",
                    backgroundColor = AlertRed,
                    onClick = {
                        onCancel(cancellation.id)
                        cancelId = null
                    }
                )
            },
            dismissButton = {
                ESCGhostButton(
                    text = "Keep Transfer",
                    onClick = { cancelId = null }
                )
            },
            shape = RoundedCornerShape(ESCRadius.Large),
            containerColor = Surface
        )
    }
}
