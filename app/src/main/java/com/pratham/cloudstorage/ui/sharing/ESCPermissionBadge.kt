package com.pratham.cloudstorage.ui.sharing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.Shape
import com.pratham.cloudstorage.designsystem.Typography
import com.pratham.cloudstorage.ui.sharing.ShareLink

/**
 * Component to display permission level with color coding and accessibility support.
 */
@Composable
fun ESCPermissionBadge(
    permission: ShareLink.Permission,
    modifier: Modifier = Modifier,
    isSelectable: Boolean = false
) {
    val (backgroundColor, textColor) = when (permission) {
        ShareLink.Permission.VIEWER -> Pair(
            Color.PermissionViewerBackground,
            Color.PermissionViewerText
        )
        ShareLink.Permission.CONTRIBUTOR -> Pair(
            Color.PermissionContributorBackground,
            Color.PermissionContributorText
        )
        ShareLink.Permission.MANAGER -> Pair(
            Color.PermissionManagerBackground,
            Color.PermissionManagerText
        )
        ShareLink.Permission.OWNER -> Pair(
            Color.PermissionOwnerBackground,
            Color.PermissionOwnerText
        )
    }

    val text = when (permission) {
        ShareLink.Permission.VIEWER -> "Viewer"
        ShareLink.Permission.CONTRIBUTOR -> "Contributor"
        ShareLink.Permission.MANAGER -> "Manager"
        ShareLink.Permission.OWNER -> "Owner"
    }

    var selected by remember { mutableStateOf(false) }

    val enhancedModifier = modifier
        .then(
            if (isSelectable) {
                Modifier.clickable { selected = !selected }
            } else {
                Modifier
            }
        )
        .padding(horizontal = 8.dp, vertical = 4.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = enhancedModifier
            .background(backgroundColor, Shape.SM)
    ) {
        Text(
            text = text,
            fontSize = Typography.textSM,
            color = textColor,
            modifier = Modifier.semantics {
                this.contentDescription = "$text permission level"
                if (isSelectable) {
                    this.stateDescription = if (selected) "Selected" else "Not selected"
                }
            }
        )
    }
}