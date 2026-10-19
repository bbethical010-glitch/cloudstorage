package com.pratham.cloudstorage.ui_v2.screens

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
            .background(CanvasV2)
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
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (snapshot.active.isNotEmpty()) "${snapshot.active.size} active transfers" else "No active transfers",
                    style = EnablitTypographyV2.bodySmall,
                    color = CharcoalMutedV2
                )
            }

            if (snapshot.history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Text(
                        text = "CLEAR HISTORY",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalMutedV2,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ── Active Transfers Section ──────────────────────────────────────
        if (snapshot.items.isEmpty()) {
            BrutalistCard(
                backgroundColor = SurfaceContainerLowestV2,
                shadowOffset = 3.dp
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
                        tint = CharcoalMutedV2,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "NO TRANSFERS YET",
                        style = EnablitTypographyV2.labelMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Live download and upload progress will appear here in real time.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2,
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
                            color = CharcoalMutedV2,
                            letterSpacing = 1.sp
                        )
                    }

                    items(snapshot.active, key = { it.id }) { item ->
                        val progress = if (item.totalBytes > 0L) {
                            (item.bytesTransferred.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        BrutalistCard(
                            backgroundColor = SurfaceContainerLowestV2,
                            shadowColor = CharcoalV2,
                            shadowOffset = 3.dp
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
                                                .background(if (!item.isDownload) EnablitYellowV2 else ElectricBlueContainerV2)
                                                .border(1.5.dp, CharcoalV2),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (!item.isDownload) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                                contentDescription = null,
                                                tint = CharcoalV2,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.filename,
                                                style = EnablitTypographyV2.labelMedium,
                                                color = CharcoalV2,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${transferBytes(item.bytesTransferred)} / ${transferBytes(item.totalBytes)}",
                                                style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                                fontFamily = FontFamily.Monospace,
                                                color = CharcoalMutedV2
                                            )
                                        }
                                    }

                                    IconButton(onClick = { cancelTargetId = item.id }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Cancel",
                                            tint = FlameRedV2,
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
                                        .background(SurfaceContainerHighestV2)
                                        .border(1.5.dp, CharcoalV2)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progress)
                                            .background(EnablitYellowV2)
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val awaitingCompletion = item.totalBytes >= 0 && item.bytesTransferred >= item.totalBytes
                                    Text(
                                        text = if (awaitingCompletion) "AWAITING COMPLETION CONFIRMATION" else "${(progress * 100).toInt()}% IN PROGRESS",
                                        style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                                        fontFamily = FontFamily.Monospace,
                                        color = CharcoalMutedV2
                                    )
                                    Text(
                                        text = item.status.label.uppercase(),
                                        style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                                        fontFamily = FontFamily.Monospace,
                                        color = CharcoalMutedV2,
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
                            text = "COMPLETED TRANSFERS",
                            style = EnablitTypographyV2.labelSmall,
                            color = CharcoalMutedV2,
                            letterSpacing = 1.sp
                        )
                    }

                    items(snapshot.history, key = { it.id }) { item ->
                        BrutalistCard(
                            backgroundColor = SurfaceContainerLowV2,
                            shadowOffset = 2.dp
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
                                            .background(if (item.status == TransferStatus.COMPLETED) FreshMintV2 else FlameRedV2)
                                            .border(1.dp, CharcoalV2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (item.status == TransferStatus.COMPLETED) Icons.Filled.Check else Icons.Filled.ErrorOutline,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.filename,
                                            style = EnablitTypographyV2.bodySmall,
                                            color = CharcoalV2,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = transferBytes(item.totalBytes),
                                            style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                            color = CharcoalMutedV2
                                        )
                                    }
                                }

                                BrutalistBadge(
                                    text = item.status.name,
                                    backgroundColor = if (item.status == TransferStatus.COMPLETED) SurfaceContainerHighestV2 else FlameRedContainerV2,
                                    textColor = if (item.status == TransferStatus.COMPLETED) CharcoalV2 else FlameRedV2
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
            containerColor = SurfaceContainerLowestV2,
            shape = androidx.compose.ui.graphics.RectangleShape,
            modifier = Modifier.border(2.dp, CharcoalV2),
            title = {
                Text("CANCEL TRANSFER?", style = EnablitTypographyV2.titleLarge, fontWeight = FontWeight.Bold, color = FlameRedV2)
            },
            text = {
                Text(
                    text = "Are you sure you want to stop transferring '${targetItem?.filename ?: "this file"}'?",
                    style = EnablitTypographyV2.bodyMedium,
                    color = CharcoalV2
                )
            },
            confirmButton = {
                BrutalistButton(
                    text = "STOP TRANSFER",
                    onClick = {
                        onCancelTransfer(targetId)
                        cancelTargetId = null
                    },
                    backgroundColor = FlameRedV2,
                    textColor = Color.White,
                    shadowColor = CharcoalV2
                )
            },
            dismissButton = {
                TextButton(onClick = { cancelTargetId = null }) {
                    Text("RESUME", style = EnablitTypographyV2.labelSmall, color = CharcoalV2)
                }
            }
        )
    }
}
