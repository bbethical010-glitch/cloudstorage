package com.pratham.cloudstorage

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
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    val transferHistory by TransferManager.transferHistory.collectAsState()

    AnimatedVisibility(
        visible = transferState != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier.padding(16.dp).fillMaxWidth()
    ) {
        if (transferState == null) return@AnimatedVisibility

        Card(
            modifier = Modifier.fillMaxWidth().animateContentSize(spring(stiffness = Spring.StiffnessMedium)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = VaultTheme.BgSurface),
            elevation = CardDefaults.cardElevation(8.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (isExpanded) {
                    // Header for Expanded state
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Active Transfers (${transferItems.size})", color = VaultTheme.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { isExpanded = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.ExpandMore, null, tint = VaultTheme.TextMuted)
                        }
                    }

                    Divider(color = VaultTheme.BorderDefault)

                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                        items(transferItems.values.toList().take(10), key = { it.id }) { item ->
                            TransferItemRow(item)
                        }
                    }
                } else {
                    // Collapsed Pill
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { isExpanded = true }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NeonCircularProgress(
                            progress = transferState.progress,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val activeName = transferItems.values.firstOrNull()?.filename ?: transferHistory.firstOrNull()?.filename ?: "Transferring..."
                            Text(activeName, color = VaultTheme.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(if (transferState.isComplete) "Complete" else "Transferring...", color = if (transferState.isComplete) VaultTheme.AccentGreen else VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${(transferState.progress * 100).toInt()}%", color = VaultTheme.TextPrimary, fontSize = 14.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                            Text(formatSpeed(transferState.speedBps), color = VaultTheme.TextMuted, fontSize = 10.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferItemRow(item: TransferItem) {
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
                tint = if (progress >= 1f) VaultTheme.AccentGreen else VaultTheme.TextMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.filename, color = VaultTheme.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                val animatedProgress by animateFloatAsState(progress)
                LinearProgressIndicator(
                    progress = animatedProgress,
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (progress >= 1f) VaultTheme.AccentGreen else VaultTheme.AccentBlue,
                    trackColor = VaultTheme.BorderDefault
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(formatBytes(item.bytesTransferred) + " / " + formatBytes(item.totalBytes), color = VaultTheme.TextMuted, fontSize = 10.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                    Spacer(Modifier.weight(1f))
                    if (progress >= 1f) {
                        Text("Complete", color = VaultTheme.AccentGreen, fontSize = 10.sp, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                    }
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
