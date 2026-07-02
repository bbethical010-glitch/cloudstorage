package com.pratham.cloudstorage.ui.transfercenter

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferItem
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.HourglassEmpty
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Typography
import com.pratham.cloudstorage.designsystem.Spacing

/**
 * Transfer Card Component - Displays transfer details with action buttons
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESCTransferCard(
    item: TransferItem,
    isUpload: Boolean = true,
    onCancelClick: () -> Unit = {},
    onRetryClick: () -> Unit = {},
    onPauseClick: () -> Unit = {},
    onResumeClick: () -> Unit = {},
    onDetailClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    isSelected: Boolean = false
) {
    val progress = if (item.totalBytes > 0) item.bytesTransferred.toFloat() / item.totalBytes else 0f
    val isComplete = progress >= 1.0f
    val isFailed = /* TODO: Determine if failed */ false
    val isPaused = /* TODO: Determine if paused */ false

    // Card background color based on selection state
    val cardColor = if (isSelected) {
        Color(0x336FC2FF) // Primary with 20% opacity
    } else {
        Color.Transparent
    }

    // Card border color based on selection state
    val borderColor = if (isSelected) {
        DesignColor.Primary
    } else {
        VaultdropColors.CharcoalInk // Border color from design system
    }

    // Card content padding
    val contentPadding = if (isSelected) Spacing.`2` else Spacing.`0`

    // Import the EscCard from the design system
    com.pratham.cloudstorage.designsystem.components.EscCard(
        modifier = modifier
            .padding(horizontal = contentPadding, vertical = (if (isSelected) Spacing.`1` else 0.dp))
            .background(
                color = cardColor,
                shape = RoundedCornerShape(2.dp)
            )
            .border(
                width = if (isSelected) 2.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(2.dp)
            )
            .clickable { onDetailClick() },
        elevation = 0, // Neo-brutalist: no elevation, use border and shadow instead
        contentPadding = 0.dp // We'll handle padding manually
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .size(80.dp)
                .padding(vertical = 12.dp, horizontal = 8.dp)
        ) {
            // Icon container
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = Color(0xFF6FC2FF).copy(alpha = 0.1f), // Primary tint, very light
                        shape = RoundedCornerShape(2.dp)
                    )
            ) {
                Icon(
                    imageVector = if (isUpload) Icons.Default.Upload else Icons.Default.Download,
                    contentDescription = if (isUpload) "Upload file" else "Download file",
                    tint = if (isUpload) DesignColor.Primary else DesignColor.Accent,
                    modifier = Modifier.size(24.dp).align(Alignment.Center)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // File name
            Text(
                text = item.filename,
                fontSize = Typography.textSM,
                fontWeight = FontWeight.Medium,
                color = DesignColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .width(64.dp)
                    .align(Alignment.Start)
            )

            // Progress info or status
            if (!isComplete) {
                Spacer(modifier = Modifier.height(2.dp))
                // Progress text
                Text(
                    text = "${(progress * 100).toInt()}%",
                    fontSize = Typography.textXS,
                    color = DesignColor.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(64.dp)
                        .align(Alignment.Start)
                )

                // Mini progress bar
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Background track
                    Box(
                        modifier = Modifier
                            .width(50.dp)
                            .height(2.dp)
                            .background(
                            color = VaultdropColors.PencilGray,
                            shape = RoundedCornerShape(2.dp)
                        )
                    ) {
                        // Progress fill
                        Box(
                            modifier = Modifier
                                .width((progress * 50).dp)
                                .height(2.dp)
                                .background(
                                    color = if (isUpload) Color(0xFF2196F3) else VaultdropColors.MintSketch,
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Size info
                    Text(
                        text = "${formatBytesForDisplay(item.bytesTransferred)} / ${formatBytesForDisplay(item.totalBytes)}",
                        fontSize = Typography.textXS,
                        color = DesignColor.TextSecondary
                    )
                }
            } else {
                // Completed status
                Spacer(modifier = Modifier.height(2.dp))
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Transfer completed",
                    tint = VaultdropColors.MintSketch,
                    modifier = Modifier.size(16.dp)
                )

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Completed",
                    fontSize = Typography.textXS,
                    color = VaultdropColors.MintSketch,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(64.dp)
                        .align(Alignment.Start)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Action buttons
            Row(
                horizontalArrangement = Arrangement.End
            ) {
                if (!isComplete) {
                    // Pause/Resume button
                    TextButton(
                        onClick = { if (isPaused) onResumeClick() else onPauseClick() },
                        enabled = true
                    ) {
                        Text(
                            text = if (isPaused) "Resume" else "Pause",
                            fontSize = Typography.textXS,
                            color = DesignColor.TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))
                }

                // Retry button (only for failed transfers)
                if (isFailed) {
                    TextButton(
                        onClick = onRetryClick,
                        enabled = true
                    ) {
                        Text(
                            text = "Retry",
                            fontSize = Typography.textXS,
                            color = DesignColor.TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))
                }

                // Cancel button
                TextButton(
                    onClick = onCancelClick,
                    enabled = !isComplete
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = Typography.textXS,
                        color = DesignColor.TextSecondary
                    )
                }
            }
        }
    }
}

/**
 * Transfer History Item Component - Displays completed/failed transfers in history
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESCTransferHistoryItem(
    item: TransferItem,
    onRetryClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isCompleted = item.bytesTransferred >= item.totalBytes
    val isFailed = /* TODO: Determine if failed */ false

    // Background color based on status
    val bgColor = if (isCompleted && !isFailed) {
        Color(0xFFE8F5E9) // Light green
    } else if (isFailed) {
        Color(0xFFFFEBEE) // Light red
    } else {
        Color(0xFFE3F2FD) // Light blue (in progress)
    }

    // Border color based on status
    val borderColor = if (isCompleted && !isFailed) {
        VaultdropColors.MintSketch // Green
    } else if (isFailed) {
        Color(0xFFEF5350) // Red
    } else {
        Color(0xFF2196F3) // Blue
    }

    // Icon based on status
    val icon = when {
        isCompleted && !isFailed -> Icons.Default.CheckCircle
        isFailed -> Icons.Default.Replay
        else -> Icons.Default.HourglassEmpty
    }

    // Icon tint color
    val iconTint = when {
        isCompleted && !isFailed -> VaultdropColors.MintSketch // Green
        isFailed -> Color(0xFFEF5350) // Red
        else -> Color(0xFF2196F3) // Blue
    }

    // Import the EscCard from the design system
    com.pratham.cloudstorage.designsystem.components.EscCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.`2`, horizontal = 0.dp)
            .background(
                color = bgColor,
                shape = RoundedCornerShape(2.dp)
            )
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(2.dp)
            ),
        elevation = 0
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = Spacing.`3`, vertical = Spacing.`2`)
        ) {
            // Status icon
            Icon(
                imageVector = icon,
                contentDescription = when {
                    isCompleted && !isFailed -> "Completed"
                    isFailed -> "Failed"
                    else -> "In Progress"
                },
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(Spacing.`2`))

            // Main info column
            Column(
                modifier = Modifier.weight(1f)
            ) {
                // Filename
                Text(
                    text = item.filename,
                    fontSize = Typography.textSM,
                    fontWeight = FontWeight.Medium,
                    color = DesignColor.TextPrimary
                )

                // Details
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${if (item.isDownload) "Downloaded" else "Uploaded"} • ${formatBytesForDisplay(item.totalBytes)}",
                        fontSize = Typography.textXS,
                        color = DesignColor.TextSecondary
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    // Timestamp or duration placeholder
                    Text(
                        text = "Just now", // TODO: Replace with actual timestamp
                        fontSize = Typography.textXS,
                        color = DesignColor.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(Spacing.`2`))

            // Action column
            Column(
                horizontalAlignment = Alignment.End
            ) {
                // Retry button for failed transfers
                if (isFailed) {
                    TextButton(
                        onClick = onRetryClick,
                        enabled = true
                    ) {
                        Text(
                            text = "Retry",
                            fontSize = Typography.textXS,
                            color = DesignColor.TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

/**
 * Format bytes to human readable format
 */
private fun formatBytesForDisplay(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}