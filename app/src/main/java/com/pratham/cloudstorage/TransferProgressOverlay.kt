package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.theme.VaultdropColors


import com.pratham.cloudstorage.designsystem.components.EscCard

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun TransferProgressOverlay(
    transferState: TransferState?,
    transferItems: Map<String, TransferItem>,
    onCancelTransfer: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(transferState, transferItems) {
        if (transferState != null && (transferState.progress < 1f || transferItems.isNotEmpty())) {
            isVisible = true
        } else if (transferState != null && transferState.progress >= 1f) {
            delay(3000)
            isVisible = false
        } else {
            isVisible = false
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier.padding(16.dp).fillMaxWidth()
    ) {
        if (transferState == null) return@AnimatedVisibility

        EscCard(elevation = 0, 
            modifier = Modifier.fillMaxWidth().animateContentSize(spring(stiffness = Spring.StiffnessMedium))
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (isExpanded) {
                    // Header for Expanded state
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Active Transfers (${transferItems.size})", color = VaultdropColors.CharcoalInk, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { isExpanded = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.ExpandMore, null, tint = VaultdropColors.Graphite)
                        }
                    }

                    Divider(color = VaultTheme.BorderDefault)

                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                        items(transferItems.values.toList().take(10), key = { it.id }) { item ->
                            TransferItemRow(item, onCancelTransfer)
                        }
                    }
                } else {
                    // Collapsed Pill
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { isExpanded = true }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val animatedProgress by animateFloatAsState(transferState.progress)
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp).padding(end = 8.dp)) {
                            CircularProgressIndicator(progress = animatedProgress, modifier = Modifier.size(28.dp), color = VaultdropColors.SkyCrayon, trackColor = VaultTheme.BorderDefault, strokeWidth = 3.dp)
                            Text("${transferState.percent}%", fontSize = 9.sp, color = VaultdropColors.CharcoalInk, fontWeight = FontWeight.Bold)
                        }
                        
                        Column(Modifier.weight(1f)) {
                            val activeName = transferItems.values.firstOrNull()?.filename ?: "Transferring..."
                            Text(activeName, color = VaultdropColors.CharcoalInk, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatSpeed(transferState.speedBps), color = VaultdropColors.Graphite, fontSize = 12.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                        }
                        
                        Icon(Icons.Rounded.ExpandMore, null, tint = VaultdropColors.Graphite)
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferItemRow(item: TransferItem, onCancelTransfer: ((String) -> Unit)? = null) {
    val progress = if (item.totalBytes > 0) item.bytesTransferred.toFloat() / item.totalBytes else 0f
    var isVisible by remember { mutableStateOf(true) }

    LaunchedEffect(progress) {
        if (progress >= 1f) {
            delay(1500)
            isVisible = false
        }
    }

    AnimatedVisibility(visible = isVisible) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (!item.isDownload) Icons.Rounded.Upload else Icons.Rounded.Download,
                null,
                tint = if (progress >= 1f) VaultdropColors.MintSketch else VaultdropColors.Graphite,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.filename, color = VaultdropColors.CharcoalInk, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                val animatedProgress by animateFloatAsState(progress)
                LinearProgressIndicator(
                    progress = animatedProgress,
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (progress >= 1f) VaultdropColors.MintSketch else VaultdropColors.SkyCrayon,
                    trackColor = VaultTheme.BorderDefault
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(formatBytes(item.bytesTransferred) + " / " + formatBytes(item.totalBytes), color = VaultdropColors.Graphite, fontSize = 10.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                    Spacer(Modifier.weight(1f))
                    if (progress >= 1f) {
                        Text("Complete", color = VaultdropColors.MintSketch, fontSize = 10.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                    }
                }
            }
            if (progress < 1f && onCancelTransfer != null) {
                IconButton(onClick = { onCancelTransfer(item.id) }, modifier = Modifier.size(24.dp).padding(start = 8.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = VaultdropColors.Graphite)
                }
            }
        }
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec < 1024) return "$bytesPerSec B/s"
    if (bytesPerSec < 1024 * 1024) return "${bytesPerSec / 1024} KB/s"
    return String.format("%.1f MB/s", bytesPerSec / (1024f * 1024f))
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return "${bytes / 1024} KB"
    if (bytes < 1024 * 1024 * 1024) return String.format("%.1f MB", bytes / (1024f * 1024f))
    return String.format("%.1f GB", bytes / (1024f * 1024f * 1024f))
}
