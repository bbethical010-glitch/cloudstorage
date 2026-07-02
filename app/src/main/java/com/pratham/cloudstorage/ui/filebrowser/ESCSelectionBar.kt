package com.pratham.cloudstorage.ui.filebrowser

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Selection Bar Component - Shows selected items count and bulk actions
 * Appears at bottom when items are selected in file browser
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESCSelectionBar(
    selectedCount: Int,
    onSelectAllClick: () -> Unit,
    onClearSelection: () -> Unit,
    onActionClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (selectedCount == 0) return // Don't show when nothing selected

    // Define available actions
    val actions = listOf(
        Pair("Share", "share"),
        Pair("Move", "move"),
        Pair("Copy", "copy"),
        Pair("Delete", "delete")
    )

    Column(
        modifier = modifier
            .background(
                color = VaultdropColors.CharcoalInk,
                shape = RectangleShape
            )
            .border(
                width = 1.dp,
                color = VaultdropColors.CharcoalInk,
                shape = RectangleShape
            )
    ) {
        // Header with count and select all
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.`4`, vertical = Spacing.`1`)
        ) {
            Text(
                text = "$selectedCount selected",
                fontSize = Typography.textSM,
                fontWeight = Typography.fontWeightMedium,
                color = DesignColor.TextPrimary
            )

            Spacer(modifier = Modifier.weight(1f))

            TextButton(
                onClick = onSelectAllClick,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Text(
                    text = "Select all",
                    fontSize = Typography.textXS,
                    color = DesignColor.Primary
                )
            }
        }

        // Divider
        Divider(
            color = Color(0xFFE9ECEF),
            thickness = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.`2`)
        )

        // Action buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.`3`, vertical = Spacing.`2`)
        ) {
            // Clear selection button
            TextButton(
                onClick = onClearSelection
            ) {
                Text(
                    text = "Clear selection",
                    fontSize = Typography.textXS,
                    color = DesignColor.TextSecondary
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Action buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                actions.forEach { (actionName, iconKey) ->
                    // Map icon key to actual Icon vector
                    val icon = when (iconKey) {
                        "share" -> Icons.Default.Share
                        "move" -> Icons.Default.Folder
                        "copy" -> Icons.Default.ContentCopy
                        "delete" -> Icons.Default.Delete
                        else -> Icons.Default.MoreVert
                    }

                    IconButton(
                        onClick = { onActionClick?.invoke(actionName) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = actionName,
                            tint = DesignColor.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}