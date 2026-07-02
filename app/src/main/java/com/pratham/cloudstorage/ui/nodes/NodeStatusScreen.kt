package com.pratham.cloudstorage.ui.nodes

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import com.pratham.cloudstorage.designsystem.components.EscCard

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Node Status Screen for diagnostics and connection information
 */
@Composable
fun NodeStatusScreen(
    onNavigateTo: ((String) -> Unit)? = null
) {
    val context = LocalContext.current

    // Mock data for demonstration - in real app, this would come from RelayTunnelClient
    var isConnected by remember { mutableStateOf(true) }
    var lastSeen by remember { mutableStateOf(System.currentTimeMillis()) }
    var activeSessions by remember { mutableStateOf(0) }
    var uploadSpeed by remember { mutableStateOf("0.0 MB/s") }
    var downloadSpeed by remember { mutableStateOf("0.0 MB/s") }
    var totalTransferred by remember { mutableStateOf("0 GB") }

    // Format timestamp for display
    val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val lastSeenTime = timeFormat.format(Date(lastSeen))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .padding(top = 48.dp)
    ) {
        Text(
            text = "Node Status",
            style = MaterialTheme.typography.displaySmall
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Connection Status Card
        EscCard(elevation = 1, 
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Connection Status",
                    style = MaterialTheme.typography.titleMedium
                )

                Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = "Connection Status",
                        tint = if (isConnected) Color.Green else Color.Red,
                        modifier = Modifier.size(24.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConnected) "Connected" else "Disconnected",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isConnected) Color.Green else Color.Red
                        )

                        Text(
                            text = "Last seen: $lastSeenTime",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Statistics Card
        EscCard(elevation = 1, 
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Transfer Statistics",
                    style = MaterialTheme.typography.titleMedium
                )

                Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                LazyColumn(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(items = listOf(
                        Pair("Upload Speed", uploadSpeed),
                        Pair("Download Speed", downloadSpeed),
                        Pair("Total Transferred", totalTransferred),
                        Pair("Active Sessions", activeSessions.toString())
                    )) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.first,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(0.6f)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = item.second,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(0.4f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Nodes/Peers Card
        EscCard(elevation = 1, 
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Connected Peers",
                    style = MaterialTheme.typography.titleMedium
                )

                Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

                // Placeholder for peer list
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.People,
                        contentDescription = "Peers",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "No peers connected",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = "Share your invite code to connect with others",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Next",
                        tint = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Refresh button
        Button(
            onClick = {
                // Refresh logic would go here
                lastSeen = System.currentTimeMillis()
            },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(48.dp),
            contentPadding = PaddingValues(0.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh",
                tint = VaultdropColors.CharcoalInk,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}