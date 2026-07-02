package com.pratham.cloudstorage.ui.dashboard

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R
import com.pratham.cloudstorage.designsystem.components.EscButton
import com.pratham.cloudstorage.designsystem.components.EscCard
import com.pratham.cloudstorage.designsystem.components.ButtonSize
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

// Data classes for dashboard items
private data class DeviceStatus(val name: String, val isOnline: Boolean, val status: String, val lastSeen: String)
private data class TransferItem(val type: String, val fileName: String, val progress: Int, val isActive: Boolean)
private data class ActivityItem(val type: String, val fileName: String, val timeAgo: String)

/**
 * Main Dashboard Screen for Easy Storage Cloud
 * Neo-brutalist design using ESCCard and ESCButton components
 */
@Composable
fun DashboardScreen(
    onNavigateToTransferCenter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Main content with padding
    Column(
        modifier = modifier
            .padding(Spacing.`4`)
            .fillMaxSize()
    ) {
        // Title
        Text(
            text = "Easy Storage Cloud",
            fontSize = Typography.textLG,
            modifier = Modifier
                .padding(bottom = Spacing.`6`)
        )

        // Storage Overview Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`)
        ) {
            Column {
                Text(
                    text = "Storage Overview",
                    fontSize = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`)
                )

                // Usage indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.`3`)
                ) {
                    // Used storage bar
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .background(
                                color = VaultdropColors.PencilGray, // Light gray background
                                shape = RoundedCornerShape(2.dp)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.62f) // 62% used for demo
                                .height(8.dp)
                                .background(
                                    color = VaultdropColors.MintSketch, // Green for used
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                    }

                    Spacer(modifier = Modifier.width(Spacing.`2`))

                    // Text details
                    Column {
                        Text(
                            text = "Used: 12.4 GB / 128 GB",
                            fontSize = Typography.textSM
                        )
                        Text(
                            text = "Free: 115.6 GB",
                            fontSize = Typography.textSM,
                            color = VaultdropColors.Graphite
                        )
                    }
                }
            }
        }

        // Connected Devices Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`)
        ) {
            Column {
                Text(
                    text = "Connected Devices",
                    fontSize = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`)
                )

                // Divider
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )

                // Device items
                DeviceStatusItem(
                    device = DeviceStatus("Android Node", true, "Online", "2 min ago")
                )
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )
                DeviceStatusItem(
                    device = DeviceStatus("Relay Server", true, "Connected", "5 min ago")
                )
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )
                DeviceStatusItem(
                    device = DeviceStatus("Web Browser", false, "Offline", "1 hour ago")
                )
            }
        }

        // Transfer Center Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`)
                .clickable { onNavigateToTransferCenter() }
        ) {
            Column {
                Text(
                    text = "Transfer Center",
                    fontSize = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`)
                )

                // Divider
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )

                // Transfer items
                TransferItemItem(
                    transfer = TransferItem("Upload", "documents.pdf", 75, true)
                )
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )
                TransferItemItem(
                    transfer = TransferItem("Download", "video.mp4", 50, false)
                )
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )
                TransferItemItem(
                    transfer = TransferItem("Upload", "photos.zip", 30, true)
                )

                // Quick transfer actions
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .padding(top = Spacing.`2`)
                ) {
                    EscButton(
                        onClick = { /* TODO: Show transfer history */ },
                        text = "View All",
                        size = ButtonSize.Small
                    )
                }
            }
        }

        // Activity Feed Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`)
        ) {
            Column {
                Text(
                    text = "Activity Feed",
                    fontSize = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`)
                )

                // Divider
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )

                // Activity items
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                ) {
                    items(
                        items = listOf(
                            ActivityItem("Upload", "project_final.zip", "Just now"),
                            ActivityItem("Download", "movie_trailer.mp4", "2 min ago"),
                            ActivityItem("Share Link", "vacation_photos", "5 min ago"),
                            ActivityItem("Folder Created", "Backup", "10 min ago")
                        )
                    ) { activity ->
                        ActivityItemItem(activity = activity)
                        Divider(
                            color = VaultdropColors.CharcoalInk,
                            thickness = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = Spacing.xxs)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .padding(top = Spacing.`2`)
                ) {
                    EscButton(
                        onClick = { /* TODO: Show full activity log */ },
                        text = "See All",
                        size = ButtonSize.Small
                    )
                }
            }
        }

        // Quick Actions Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "Quick Actions",
                    fontSize = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`)
                )

                // Divider
                Divider(
                    color = VaultdropColors.CharcoalInk,
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`)
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.`3`)
                ) {
                    ActionButton(
                        icon = Icons.Default.Add,
                        label = "Upload",
                        onClick = { /* TODO: Open file picker */ }
                    )
                    ActionButton(
                        icon = Icons.Default.CreateNewFolder,
                        label = "Folder",
                        onClick = { /* TODO: Create folder dialog */ }
                    )
                    ActionButton(
                        icon = Icons.Default.Link,
                        label = "Share",
                        onClick = { /* TODO: Generate share link */ }
                    )
                    ActionButton(
                        icon = Icons.Default.Refresh,
                        label = "Refresh",
                        onClick = { /* TODO: Refresh data */ }
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceStatusItem(device: DeviceStatus) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (device.isOnline) VaultdropColors.MintSketch else VaultdropColors.PencilGray,
                    shape = RoundedCornerShape(2.dp)
                )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = device.name, fontSize = Typography.textSM)
            Text(text = device.status, fontSize = Typography.textXS, color = VaultdropColors.Graphite)
        }
        Text(text = device.lastSeen, fontSize = Typography.textXS, color = VaultdropColors.PencilGray)
    }
}

@Composable
private fun TransferItemItem(transfer: TransferItem) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = transfer.fileName, fontSize = Typography.textSM)
            Text(text = "${transfer.type} • ${transfer.progress}%", fontSize = Typography.textXS, color = VaultdropColors.Graphite)
        }
        if (transfer.isActive) {
            Text(text = "Active", fontSize = Typography.textXS, color = VaultdropColors.MintSketch)
        }
    }
}

@Composable
private fun ActivityItemItem(activity: ActivityItem) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = activity.fileName, fontSize = Typography.textSM)
            Text(text = activity.type, fontSize = Typography.textXS, color = VaultdropColors.Graphite)
        }
        Text(text = activity.timeAgo, fontSize = Typography.textXS, color = VaultdropColors.PencilGray)
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable { onClick() }
            .padding(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, fontSize = Typography.textXS)
    }
}