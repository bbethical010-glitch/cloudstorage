package com.pratham.cloudstorage.ui.filebrowser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Breadcrumb Navigation Component - Displays navigation path in file browser
 * Uses ESC design system with neo-brutalist styling
 */
@Composable
fun ESBreadcrumb(
    paths: List<Pair<String, String>>, // List of (name, path) pairs
    onItemClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (paths.isEmpty()) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .padding(vertical = Spacing.`2`)
    ) {
        paths.forEachIndexed { index, (name, path) ->
            val isLast = index == paths.lastIndex

            if (!isLast) {
                // Clickable breadcrumb item (except last one which is current location)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .clickable { onItemClick?.invoke(path) }
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                        .background(
                            color = Color(0xFFF8F9FA), // Light gray background
                            shape = RoundedCornerShape(2.dp)
                        )
                ) {
                    Text(
                        text = name,
                        fontSize = Typography.textSM,
                        color = DesignColor.TextPrimary
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Next",
                        tint = DesignColor.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                // Current location (non-clickable)
                Text(
                    text = name,
                    fontSize = Typography.textSM,
                    fontWeight = Typography.fontWeightMedium,
                    color = DesignColor.TextPrimary
                )
            }
        }
    }
}