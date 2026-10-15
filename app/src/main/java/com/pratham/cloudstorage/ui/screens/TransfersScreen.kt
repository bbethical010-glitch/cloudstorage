package com.pratham.cloudstorage.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun TransfersScreen(
    snapshot: TransferSnapshot,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var cancelTargetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp16)
    ) {
        // ── Top Header ─────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Transfers",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink
                )
                Text(
                    text = if (snapshot.active.isNotEmpty()) "${snapshot.active.size} active transfers" else "No active transfers",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            if (snapshot.history.isNotEmpty()) {
                ESCButton(
                    text = "Clear History",
                    onClick = onClearHistory,
                    variant = ESCButtonVariant.Ghost
                )
            }
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

        if (snapshot.items.isEmpty()) {
            ESCEmptyState(
                title = "No transfers yet",
                description = "When you or a connected friend uploads or downloads files, live progress will appear here.",
                icon = Icons.Filled.SwapVert
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp12)
            ) {
                // Active Section
                if (snapshot.active.isNotEmpty()) {
                    item {
                        Text(
                            text = "Active & In Progress",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier.padding(vertical = ESCSpacing.Sp4)
                        )
                    }
                    items(snapshot.active, key = { it.id }) { item ->
                        ActiveTransferCard(
                            item = item,
                            now = now,
                            onCancel = { cancelTargetId = item.id }
                        )
                    }
                }

                // History Section
                if (snapshot.history.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
                        Text(
                            text = "Completed & Past Transfers",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier.padding(vertical = ESCSpacing.Sp4)
                        )
                    }
                    items(snapshot.history, key = { it.id }) { item ->
                        HistoryTransferRow(item = item)
                    }
                }
            }
        }
    }

    // Cancel confirmation dialog
    if (cancelTargetId != null) {
        val targetId = cancelTargetId!!
        val targetItem = snapshot.active.firstOrNull { it.id == targetId }
        AlertDialog(
            onDismissRequest = { cancelTargetId = null },
            containerColor = Surface,
            shape = RoundedCornerShape(ESCRadius.Large),
            title = {
                Text("Cancel Transfer?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Ink)
            },
            text = {
                Text(
                    text = "Are you sure you want to stop transferring \"${targetItem?.filename ?: "this file"}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Stop Transfer",
                    onClick = {
                        onCancelTransfer(targetId)
                        cancelTargetId = null
                    },
                    variant = ESCButtonVariant.Danger
                )
            },
            dismissButton = {
                ESCButton(
                    text = "Keep Going",
                    onClick = { cancelTargetId = null },
                    variant = ESCButtonVariant.Ghost
                )
            }
        )
    }
}

@Composable
private fun ActiveTransferCard(
    item: TransferItem,
    now: Long,
    onCancel: () -> Unit
) {
    val speed = item.recentSpeed(now)
    val progress = if (item.totalBytes > 0) item.bytesTransferred.toFloat() / item.totalBytes.toFloat() else 0f

    ESCCard(
        backgroundColor = Surface,
        radius = ESCRadius.Large
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(IceBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isDownload) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                    contentDescription = null,
                    tint = Midnight,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(ESCSpacing.Sp12))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.filename,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                Text(
                    text = if (item.isDownload) "Downloading" else "Uploading",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            if (item.canCancel) {
                ESCIconButton(
                    icon = Icons.Filled.Close,
                    contentDescription = "Cancel transfer",
                    onClick = onCancel,
                    tint = AlertRed
                )
            }
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

        ESCProgressBar(progress = progress)

        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${transferBytes(item.bytesTransferred)} of ${transferBytes(item.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = InkSecondary
            )
            Text(
                text = if (speed > 0) "${transferBytes(speed)}/s" else "Connecting…",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Midnight
            )
        }
    }
}

@Composable
private fun HistoryTransferRow(item: TransferItem) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ESCRadius.Medium),
        color = Surface,
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = ESCSpacing.Sp16, vertical = ESCSpacing.Sp12),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        when (item.status) {
                            TransferStatus.COMPLETED -> FreshMint.copy(alpha = 0.2f)
                            TransferStatus.FAILED, TransferStatus.CANCELLED -> AlertRed.copy(alpha = 0.15f)
                            else -> BorderLight
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.status) {
                        TransferStatus.COMPLETED -> Icons.Filled.Check
                        TransferStatus.FAILED, TransferStatus.CANCELLED -> Icons.Filled.Close
                        else -> Icons.Filled.Info
                    },
                    contentDescription = null,
                    tint = when (item.status) {
                        TransferStatus.COMPLETED -> FreshMint
                        TransferStatus.FAILED, TransferStatus.CANCELLED -> AlertRed
                        else -> InkSecondary
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(ESCSpacing.Sp12))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.filename,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                Text(
                    text = "${item.status.label} • ${transferBytes(item.bytesTransferred)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }
    }
}
