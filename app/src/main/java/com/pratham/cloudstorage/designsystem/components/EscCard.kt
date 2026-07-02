package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Divider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Borders
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import com.pratham.cloudstorage.designsystem.neoBrutalistShadow

/**
 * ESC Card Component - Neo-Brutalist Style
 * Follows MotherDuck design system with solid surfaces and hard offset shadow
 */
@Composable
fun EscCard(
    modifier: Modifier = Modifier,
    elevation: Int = 1, // 0 is flat, > 0 gives neo-brutalist shadow
    contentPadding: Dp = Spacing.`4`,
    showDivider: Boolean = false,
    dividerColor: Color = DesignColor.Border,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val cardColor = DesignColor.Surface
    val borderColor = DesignColor.Border

    var baseModifier = modifier
    
    if (elevation > 0) {
        baseModifier = baseModifier.neoBrutalistShadow()
    }
    
    baseModifier = baseModifier
        .background(
            color = cardColor,
            shape = RoundedCornerShape(Radius.MD)
        )
        .border(
            width = 1.dp,
            color = borderColor,
            shape = RoundedCornerShape(Radius.MD)
        )

    // Handle clickable state
    val clickableModifier = if (onClick != null) {
        baseModifier.clickable { onClick() }
    } else {
        baseModifier
    }

    val contentContainer = Column(
        modifier = Modifier
            .padding(contentPadding)
    ) {
        content()
    }

    // Add divider if requested
    val contentWithDivider = if (showDivider) {
        Column(modifier = Modifier) {
            contentContainer
            Divider(
                color = dividerColor,
                thickness = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.`2`)
            )
        }
    } else {
        contentContainer
    }

    // Layout
    Box(
        modifier = clickableModifier
    ) {
        contentWithDivider
    }
}

// Card variants
@Composable
fun EscElevatedCard(
    modifier: Modifier = Modifier,
    elevation: Int = 2,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = elevation,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun EscOutlinedCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = 0, // Flat but with border
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun EscFlatCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = 0,
        contentPadding = contentPadding,
        content = content
    )
}