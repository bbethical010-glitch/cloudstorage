package com.pratham.cloudstorage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.theme.ESCColors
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
    NativeTransfersContent(snapshot, node.name, tunnel.name, TransferManager::requestCancellation, TransferManager::clearHistory)
}

@Composable
internal fun NativeTransfersContent(snapshot: TransferSnapshot, node: String, relay: String,
    onCancel: (String) -> Unit, onClearHistory: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cancelId by remember { mutableStateOf<String?>(null) }
    val textColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val cancellation = snapshot.active.singleOrNull { it.id == cancelId && it.canCancel }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Transfers", style = MaterialTheme.typography.headlineSmall)
            Text("Local node: $node • Relay: $relay")
            Text("One row per transfer stage: local API and peer delivery can appear separately. Bytes are handled by this app; sending does not prove the recipient saved a file.", style = MaterialTheme.typography.bodySmall)
            snapshot.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("${snapshot.active.size} pending or active", style = MaterialTheme.typography.titleMedium)
            if (snapshot.items.isEmpty()) Text("No recorded transfers.")
        }
        items(snapshot.active + snapshot.history, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = ESCColors.AppleGlassSurface),
                border = BorderStroke(1.dp, ESCColors.AppleGlassBorder)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.filename, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("${if (item.isDownload) "Download" else "Upload"} • ${item.source.name.replace('_', ' ')}", color = ESCColors.AppleTextSecondary)
                    val label = if (item.status == TransferStatus.ACTIVE && item.totalBytes >= 0 && item.bytesTransferred == item.totalBytes)
                        "Awaiting completion confirmation" else item.status.label
                    Text(label, color = if (item.status == TransferStatus.ACTIVE) ESCColors.AppleSystemBlue else ESCColors.AppleTextSecondary)
                    Text("${transferBytes(item.bytesTransferred)} / ${transferBytes(item.totalBytes)}", color = ESCColors.AppleTextSecondary)
                    if (!item.status.terminal) {
                        if (item.percent != null) LinearProgressIndicator(
                            progress = item.percent!! / 100f,
                            modifier = Modifier.fillMaxWidth(),
                            color = ESCColors.AppleSystemBlue,
                            trackColor = Color(0x22FFFFFF)
                        )
                        else LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ESCColors.AppleSystemBlue,
                            trackColor = Color(0x22FFFFFF)
                        )
                        Text("${transferBytes(item.recentSpeed(now))}/s — recent app-observed rate", color = ESCColors.AppleTextTertiary)
                        if (item.canCancel && item.status != TransferStatus.CANCEL_REQUESTED) {
                            TextButton(colors = ButtonDefaults.textButtonColors(contentColor = ESCColors.AppleSystemRed),
                                onClick = { cancelId = item.id }) { Text("Cancel transfer") }
                        } else if (!item.canCancel) Text("Control this transfer from its originating client.", style = MaterialTheme.typography.bodySmall, color = ESCColors.AppleTextTertiary)
                    }
                }
            }
        }
        if (snapshot.history.isNotEmpty()) item {
            OutlinedButton(colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                onClick = onClearHistory) { Text("Clear finished history") }
            Text("Keeps the latest 100 terminal records. Interrupted work is never automatically replayed.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (cancellation != null) AlertDialog(onDismissRequest = { cancelId = null }, title = { Text("Cancel transfer?") },
        text = { Text("Request cancellation of ${cancellation.filename}. Already written or sent bytes cannot be rolled back.") },
        confirmButton = { TextButton(colors = textColors, onClick = { onCancel(cancellation.id); cancelId = null }) { Text("Request cancellation") } },
        dismissButton = { TextButton(colors = textColors, onClick = { cancelId = null }) { Text("Keep transfer") } })
}
