package com.pratham.cloudstorage.ui.filebrowser

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Context Menu Component - Displays context-aware actions on long press
 * Similar to right-click context menu on desktop or long-press menu on mobile
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESCContextMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    actions: List<Pair<String, String>>, // List of (actionName, iconKey) pairs
    onActionClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!visible || actions.isEmpty()) return

    // Simple popup that appears at top-left for now
    // In a full implementation, this would be positioned based on anchor
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x00000000)) // Transparent background for touch outside
            .clickable { onDismiss() }
    ) {
        // Menu content
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .width(200.dp)
                .padding(16.dp)
                .offset(y = 20.dp) // Offset from top
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((56 * actions.size + 12).dp) // 56dp per item + 12dp padding
                    .background(
                        color = VaultdropColors.CharcoalInk,
                        shape = RoundedCornerShape(2.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = VaultdropColors.CharcoalInk,
                        shape = RoundedCornerShape(2.dp)
                    )
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    itemsIndexed(items = actions) { index, (actionName, iconKey) ->
                        // Map icon key to actual Icon vector
                        val icon = when (iconKey) {
                            "share" -> Icons.Default.Share
                            "delete" -> Icons.Default.Delete
                            "rename" -> Icons.Default.Edit
                            "move" -> Icons.Default.Folder
                            "copy" -> Icons.Default.ContentCopy
                            "properties" -> Icons.Default.FileCopy
                            "compress" -> Icons.Default.FilePresent
                            else -> Icons.Default.MoreVert // Default fallback
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onActionClick?.invoke(actionName)
                                    onDismiss()
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = actionName,
                                tint = DesignColor.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = actionName,
                                fontSize = Typography.textSM,
                                color = DesignColor.TextPrimary
                            )

                            Spacer(modifier = Modifier.weight(1f))
                        }

                        // Divider between items (except last)
                        if (index != actions.lastIndex) {
                            Divider(
                                color = Color(0xFFE9ECEF),
                                thickness = 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}