package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*
import kotlinx.coroutines.delay

/**
 * Screen 15: Enablit Transfers & Activity Screen.
 * Live peer transfer queue, segmented progress meters, cancel operations,
 * and persistent transfer journal history.
 */
@Composable
fun TransfersScreenV2(
    snapshot: TransferSnapshot,
    onCancelTransfer: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cancelTargetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "TRANSFERS & ACTIVITY",
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (snapshot.active.isNotEmpty()) "${snapshot.active.size} active transfers" else "No active transfers",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
            }

            if (snapshot.history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Text(
                        text = "CLEAR HISTORY",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text2,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ── Active Transfers Section ──────────────────────────────────────
        if (snapshot.items.isEmpty()) {
            BrutalistCard(
                backgroundColor = GraphiteTheme.colors.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.SyncAlt,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.text2,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "NO TRANSFERS YET",
                        style = EnablitTypographyV2.labelMedium,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Live download and upload progress will appear here in real time.",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Active items
                if (snapshot.active.isNotEmpty()) {
                    item {
                        Text(
                            text = "IN PROGRESS // LIVE",
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text2,
                            letterSpacing = 1.sp
                        )
                    }

                    items(snapshot.active, key = { it.id }) { item ->
                        val progress = if (item.totalBytes > 0L) {
                            (item.bytesTransferred.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        BrutalistCard(
                            backgroundColor = GraphiteTheme.colors.surface,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(GraphiteRadius.Button))
                                                .background(if (!item.isDownload) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.infoBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (!item.isDownload) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                                contentDescription = null,
                                                tint = GraphiteTheme.colors.text,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.filename,
                                                style = EnablitTypographyV2.labelMedium,
                                                color = GraphiteTheme.colors.text,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${transferBytes(item.bytesTransferred)} / ${transferBytes(item.totalBytes)}",
                                                style = EnablitTypographyV2.bodySmall,
                                                fontFamily = PlexMonoV2,
                                                color = GraphiteTheme.colors.text2
                                            )
                                        }
                                    }

                                    IconButton(onClick = { cancelTargetId = item.id }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Cancel",
                                            tint = GraphiteTheme.colors.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Brutalist Progress Bar
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .background(GraphiteTheme.colors.surface3)
                                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progress)
                                            .background(if (item.isDownload) GraphiteTheme.colors.info else GraphiteTheme.colors.primary)
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = com.pratham.cloudstorage.transferProgressCaption(item.bytesTransferred, item.totalBytes),
                                        style = EnablitTypographyV2.labelSmall,
                                        fontFamily = PlexMonoV2,
                                        color = GraphiteTheme.colors.text2
                                    )
                                    Text(
                                        text = item.status.label.uppercase(),
                                        style = EnablitTypographyV2.labelSmall,
                                        fontFamily = PlexMonoV2,
                                        color = GraphiteTheme.colors.text2,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // History items
                if (snapshot.history.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            // Holds completed, failed, cancelled and needs-review items (S12: no blanket "completed").
                            text = "FINISHED TRANSFERS",
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text2,
                            letterSpacing = 1.sp
                        )
                    }

                    items(snapshot.history, key = { it.id }) { item ->
                        BrutalistCard(
                            backgroundColor = GraphiteTheme.colors.surface2,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(GraphiteRadius.Button))
                                            .background(if (item.status == TransferStatus.COMPLETED) GraphiteTheme.colors.successBg else GraphiteTheme.colors.errorBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (item.status == TransferStatus.COMPLETED) Icons.Filled.Check else Icons.Filled.ErrorOutline,
                                            contentDescription = null,
                                            tint = if (item.status == TransferStatus.COMPLETED) GraphiteTheme.colors.success else GraphiteTheme.colors.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.filename,
                                            style = EnablitTypographyV2.bodySmall,
                                            color = GraphiteTheme.colors.text,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = transferBytes(item.totalBytes),
                                            style = EnablitTypographyV2.bodySmall,
                                            color = GraphiteTheme.colors.text2
                                        )
                                    }
                                }

                                BrutalistBadge(
                                    text = item.status.name,
                                    backgroundColor = if (item.status == TransferStatus.COMPLETED) GraphiteTheme.colors.surface3 else GraphiteTheme.colors.errorBg,
                                    textColor = if (item.status == TransferStatus.COMPLETED) GraphiteTheme.colors.text else GraphiteTheme.colors.error
                                )
                            }
                        }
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
            containerColor = GraphiteTheme.colors.surface,
            shape = androidx.compose.ui.graphics.RectangleShape,
            modifier = Modifier.border(GraphiteStroke.Hairline, GraphiteTheme.colors.border),
            title = {
                Text("CANCEL TRANSFER?", style = EnablitTypographyV2.titleLarge, fontWeight = FontWeight.Bold, color = GraphiteTheme.colors.error)
            },
            text = {
                Text(
                    text = "Are you sure you want to stop transferring '${targetItem?.filename ?: "this file"}'?",
                    style = EnablitTypographyV2.bodyMedium,
                    color = GraphiteTheme.colors.text
                )
            },
            confirmButton = {
                BrutalistButton(
                    text = "STOP TRANSFER",
                    onClick = {
                        onCancelTransfer(targetId)
                        cancelTargetId = null
                    },
                    backgroundColor = GraphiteTheme.colors.errorFill,
                    textColor = GraphiteTheme.colors.onError,
                )
            },
            dismissButton = {
                TextButton(onClick = { cancelTargetId = null }) {
                    Text("RESUME", style = EnablitTypographyV2.labelSmall, color = GraphiteTheme.colors.text)
                }
            }
        )
    }
}
