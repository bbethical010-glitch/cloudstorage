package com.pratham.cloudstorage.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.ui.components.ESCButton
import com.pratham.cloudstorage.ui.components.ESCCard
import com.pratham.cloudstorage.ui.theme.DestructiveRed
import com.pratham.cloudstorage.ui.theme.PremiumGold
import com.pratham.cloudstorage.viewmodels.NodeViewModel
import com.pratham.cloudstorage.ui.theme.SuccessGreen

@Composable
fun DashboardScreen(
    viewModel: NodeViewModel,
    onNavigateToBrowser: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Dashboard",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (uiState.isRunning) "Node Online" else "Node Offline",
                    color = if (uiState.isRunning) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onNavigateToSettings) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Server Toggle Card
        ESCCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("Server Engine", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                ESCButton(
                    text = if (uiState.isStarting) "Starting..." else if (uiState.isRunning) "Stop Node" else "Start Node",
                    onClick = { viewModel.toggleServer() },
                    icon = if (uiState.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                    containerColor = if (uiState.isRunning) DestructiveRed else PremiumGold,
                    enabled = !uiState.isStarting,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Storage Overview
        ESCCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Storage Status", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(uiState.storageRootName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(16.dp))
                // Progress Bar mock
                LinearProgressIndicator(
                    progress = if (uiState.totalBytes > 0) (uiState.usedBytes.toFloat() / uiState.totalBytes.toFloat()) else 0f,
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${formatBytes(uiState.usedBytes)} used", style = MaterialTheme.typography.bodySmall)
                    Text("${formatBytes(uiState.totalBytes - uiState.usedBytes)} free", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Metrics Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ESCCard(modifier = Modifier.weight(1f)) {
                Column {
                    Text("Network", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.pingMs?.let { "$it ms" } ?: if (uiState.tunnelStatus == TunnelStatus.Connected) "<10 ms" else "N/A",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text("Latency", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ESCCard(modifier = Modifier.weight(1f)) {
                Column {
                    Text("Active Peers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.activePeersCount.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text("Connected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes == 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var i = 0
    while (value > 1024 && i < units.size - 1) {
        value /= 1024
        i++
    }
    return String.format(java.util.Locale.US, "%.1f %s", value, units[i])
}
