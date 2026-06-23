package com.pratham.cloudstorage.ui.dashboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.Layout
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R
import com.pratham.cloudstorage.designsystem.components.EscButton
import com.pratham.cloudstorage.designsystem.components.EscCard
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Main Dashboard Screen for Easy Storage Cloud
 * Neo-brutalist design using ESCCard and ESCButton components
 */
@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier
) {
    // Main content with padding
    Column(
        modifier = modifier
            .padding(Spacing.`4`.dp)
            .fillMaxSize()
    ) {
        // Title
        Text(
            text = "Easy Storage Cloud",
            style = Typography.textLG,
            modifier = Modifier
                .padding(bottom = Spacing.`6`.dp)
        )

        // Storage Overview Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`.dp)
        ) {
            Column {
                Text(
                    text = "Storage Overview",
                    style = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`.dp)
                )

                // Usage indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.`3`.dp)
                ) {
                    // Used storage bar
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .background(
                                color = Color(0xFFE0E0E0), // Light gray background
                                shape = RoundedCornerShape(4.dp)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(62f.dp) // 62% used for demo
                                .height(8.dp)
                                .background(
                                    color = Color(0xFF4CAF50), // Green for used
                                    shape = RoundedCornerShape(4.dp)
                                )
                        )
                    }

                    Spacer(modifier = Modifier.width(Spacing.`2`.dp))

                    // Text details
                    Column {
                        Text(
                            text = "Used: 12.4 GB / 128 GB",
                            style = Typography.textSM
                        )
                        Text(
                            text = "Free: 115.6 GB",
                            style = Typography.textSM,
                            color = Color(0xFF666666)
                        )
                    }
                }
            }
        }

        // Connected Devices Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`.dp)
        ) {
            Column {
                Text(
                    text = "Connected Devices",
                    style = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`.dp)
                )

                // Divider
                androidx.compose.foundation.Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )

                // Device items
                DeviceStatusItem(
                    device = DeviceStatus("Android Node", true, "Online", "2 min ago")
                )
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )
                DeviceStatusItem(
                    device = DeviceStatus("Relay Server", true, "Connected", "5 min ago")
                )
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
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
                .padding(bottom = Spacing.`4`.dp)
        ) {
            Column {
                Text(
                    text = "Transfer Center",
                    style = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`.dp)
                )

                // Divider
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )

                // Transfer items
                TransferItemItem(
                    transfer = TransferItem("Upload", "documents.pdf", 75, true)
                )
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )
                TransferItemItem(
                    transfer = TransferItem("Download", "video.mp4", 45, false)
                )
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )
                TransferItemItem(
                    transfer = TransferItem("Upload", "photos.zip", 30, true)
                )

                // Quick transfer actions
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .padding(top = Spacing.`2`.dp)
                ) {
                    EscButton(
                        onClick = { /* TODO: Show transfer history */ },
                        text = "View All",
                        size = EscButton.ButtonSize.Small
                    )
                }
            }
        }

        // Activity Feed Card
        EscCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`.dp)
        ) {
            Column {
                Text(
                    text = "Activity Feed",
                    style = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`.dp)
                )

                // Divider
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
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
                            color = Color(0xFFEEEEEE),
                            thickness = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = Spacing.`0-5`.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .padding(top = Spacing.`2`.dp)
                ) {
                    EscButton(
                        onClick = { /* TODO: Show full activity log */ },
                        text = "See All",
                        size = EscButton.ButtonSize.Small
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
                    style = Typography.textBase,
                    modifier = Modifier
                        .padding(bottom = Spacing.`2`.dp)
                )

                // Divider
                Divider(
                    color = Color(0xFFEEEEEE),
                    thickness = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.`1`.dp)
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .padding(horizontal = Spacing.`3`.dp)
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

/**
 * Data class for device status
 */
data class DeviceStatus(
    val name: String,
    val isOnline: Boolean,
    val status: String,
    val lastSeen: String
)

/**
 * Data class for transfer items
 */
data class TransferItem(
    val type: String, // Upload or Download
    val fileName: String,
    val progress: Int, // 0-100
    val isActive: Boolean
)

/**
 * Data class for activity items
 */
data class ActivityItem(
    val action: String,
    val details: String,
    val timeAgo: String
)

/**
 * Composable for displaying device status item
 */
@Composable
private fun DeviceStatusItem(device: DeviceStatus) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.`2`.dp, horizontal = Spacing.`3`.dp)
    ) {
        // Status indicator
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    color = if (device.isOnline) Color(0xFF4CAF50) else Color(0xFFF44336), // Green/Red
                    shape = RoundedCornerShape(50.dp)
                )
        )

        Spacer(modifier = Modifier.width(Spacing.`2`.dp))

        Column {
            Text(
                text = device.name,
                style = Typography.textSM
            )
            Text(
                text = "${device.status} • ${device.lastSeen}",
                style = Typography.textXS,
                color = Color(0xFF666666)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Online/Offline badge
        Text(
            text = if (device.isOnline) "Online" else "Offline",
            style = Typography.textXS,
            color = if (device.isOnline) Color(0xFF4CAF50) else Color(0xFF666666),
            modifier = Modifier
                .padding(horizontal = Spacing.`2`.dp, vertical = Spacing.`0-5`.dp)
                .background(
                    color = if (device.isOnline) Color(0xFFE8F5E9) else Color(0xFFFFEBEE),
                    shape = RoundedCornerShape(4.dp)
                )
        )
    }
}

/**
 * Composable for displaying transfer item
 */
@Composable
private fun TransferItemItem(transfer: TransferItem) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.`2`.dp, horizontal = Spacing.`3`.dp)
    ) {
        // Icon
        Icon(
            imageVector = if (transfer.type == "Upload") Icons.Default.UploadFile else Icons.Default.DownloadFile,
            contentDescription = "${transfer.type} transfer",
            tint = if (transfer.isActive) Color(0xFF2196F3) else Color(0xFF9E9E9E),
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.width(Spacing.`2`.dp))

        // File info
        Column {
            Text(
                text = transfer.fileName,
                style = Typography.textSM
            )
            Text(
                text = "${transfer.type}ing",
                style = Typography.textXS,
                color = Color(0xFF666666)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Progress bar and percentage
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Progress bar
            Box(
                modifier = Modifier
                    .width(60.dp)
                    .height(6.dp)
                    .background(
                        color = Color(0xFFE0E0E0),
                        shape = RoundedCornerShape(3.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .width((transfer.progress / 100f) * 60.dp)
                        .height(6.dp)
                        .background(
                            color = if (transfer.isActive) Color(0xFF2196F3) else Color(0xFFBDBDBD),
                            shape = RoundedCornerShape(3.dp)
                        )
                )
            }

            Spacer(modifier = Modifier.width(Spacing.`1`.dp))

            // Percentage text
            Text(
                text = "${transfer.progress}%",
                style = Typography.textXS,
                color = Color(0xFF424242)
            )
        }
    }
}

/**
 * Composable for displaying activity item
 */
@Composable
private fun ActivityItemItem(activity: ActivityItem) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.`2`.dp, horizontal = Spacing.`3`.dp)
    ) {
        // Action icon
        Icon(
            imageVector = when (activity.action) {
                "Upload" -> Icons.Default.UploadFile
                "Download" -> Icons.Default.DownloadFile
                "Share Link" -> Icons.Default.Link
                "Folder Created" -> Icons.Default.CreateNewFolder
                else -> Icons.Default.FilePresent
            },
            contentDescription = "${activity.action} activity",
            tint = Color(0xFF666666),
            modifier = Modifier.size(18.dp)
        )

        Spacer(modifier = Modifier.width(Spacing.`2`.dp))

        Column {
            Text(
                text = activity.details,
                style = Typography.textSM
            )
            Text(
                text = activity.timeAgo,
                style = Typography.textXS,
                color = Color(0xFF9E9E9E)
            )
        }
    }
}

/**
 * Composable for quick action buttons
 */
@Composable
private fun ActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .size(64.dp)
    ) {
        // Container for the action
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(
                    color = Color(0xFFF5F5F5),
                    shape = RoundedCornerShape(8.dp)
                )
                .border(
                    width = 1.dp,
                    color = Color(0xFFE0E0E0),
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "$label action",
                tint = Color(0xFF424242),
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = label,
            style = Typography.textXS,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
        )
    }
}