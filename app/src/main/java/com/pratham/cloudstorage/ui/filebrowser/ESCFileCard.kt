package com.pratham.cloudstorage.ui.filebrowser

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.components.EscCard
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * File Card Component - Displays a file in the file browser
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESCFileCard(
    fileName: String,
    fileSize: Long?,
    mimeType: String?,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isImage = mimeType?.startsWith("image/") == true
    val isVideo = mimeType?.startsWith("video/") == true
    val isAudio = mimeType?.startsWith("audio/") == true
    val isPdf = mimeType == "application/pdf"

    // Determine file icon based on MIME type
    val icon = when {
        isImage -> Icons.Default.Photo
        isVideo -> Icons.Default.VideoLibrary
        isAudio -> Icons.Default.MusicNote
        isPdf -> Icons.Default.PictureAsPdf
        else -> Icons.Default.InsertDriveFile
    }

    // Determine file color based on type
    val fileColor = when {
        isImage -> Color(0xFF0284C7) // Blue
        isVideo -> Color(0xFFDB2777) // Pink
        isAudio -> VaultdropColors.SkyCrayon // Purple
        isPdf -> Color(0xFFDC2626) // Red
        else -> Color(0xFF6FC2FF) // Primary (Sky crayon)
    }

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

    EscCard(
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
            .clickable { onClick() },
        elevation = 0, // Neo-brutalist: no elevation, use border and shadow instead
        contentPadding = 0.dp // We'll handle padding manually
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .size(80.dp)
                .padding(vertical = 12.dp, horizontal = 8.dp)
        ) {
            // File icon background
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = fileColor.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(2.dp)
                    )
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "File icon",
                    tint = fileColor,
                    modifier = Modifier.size(24.dp).align(Alignment.Center)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // File name
            Text(
                text = fileName,
                fontSize = Typography.textSM,
                fontWeight = Typography.fontWeightMedium,
                color = DesignColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .width(64.dp)
                    .align(Alignment.Start)
            )

            // File size (if available)
            if (fileSize != null && fileSize > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatFileSize(fileSize),
                    fontSize = Typography.textXS,
                    color = DesignColor.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(64.dp)
                        .align(Alignment.Start)
                )
            }
        }
    }
}

/**
 * Formats file size into human-readable format (e.g., 1.2 KB, 3.4 MB)
 */
private fun formatFileSize(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var size = bytes.toDouble()
    var unitIndex = 0

    while (size >= 1024 && unitIndex < units.size - 1) {
        size /= 1024
        unitIndex++
    }

    return String.format("%.1f %s", size, units[unitIndex])
}