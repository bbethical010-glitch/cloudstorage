package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.designsystem.Border
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Motion
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Shadows
import com.pratham.cloudstorage.designsystem.Typography

/**
 * ESC Button Component - Neo-Brutalist Style
 * Follows MotherDuck design system with hard offset shadow and solid surfaces
 */
@Composable
fun EscButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    text: String,
    icon: androidx.compose.ui.layout.ContentScale? = null,
    iconContent: @androidx.compose.ui.Composable (() -> Unit)? = null,
    isLoading: Boolean = false,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Medium
) {
    // Calculate colors based on variant and state
    val backgroundColor = when {
        !enabled -> DesignColor.Surface.copy(alpha = 0.1f)
        variant == ButtonVariant.Primary -> if (isLoading) DesignColor.Primary.copy(alpha = 0.7f) else DesignColor.Primary
        else -> when (variant) {
            ButtonVariant.Secondary -> DesignColor.Surface
            ButtonVariant.Ghost -> Color.Transparent
            ButtonVariant.Outline -> DesignColor.Surface
            ButtonVariant.Destructive -> DesignColor.Error
        }
    }

    val contentColor = when {
        !enabled -> DesignColor.onSurface.copy(alpha = 0.3f)
        variant == ButtonVariant.Primary -> DesignColor.onPrimary
        variant == ButtonVariant.Secondary -> DesignColor.onSurface
        variant == ButtonVariant.Ghost -> DesignColor.onSurface
        variant == ButtonVariant.Outline -> when (variant) {
            ButtonVariant.Primary -> DesignColor.onPrimary
            ButtonVariant.Secondary -> DesignColor.onSurface
            ButtonVariant.Destructive -> DesignColor.onError
            else -> DesignColor.onSurface
        }
        variant == ButtonVariant.Destructive -> DesignColor.onError
        else -> DesignColor.onSurface
    }

    val borderColor = when {
        !enabled -> when {
            !enabled -> Color.Transparent
            else -> DesignColor.onSurface.copy(alpha = 0.1f)
        }
        else -> when (variant) {
            ButtonVariant.Primary -> DesignColor.Primary
            ButtonVariant.Secondary -> DesignColor.Border.Color
            ButtonVariant.Ghost -> DesignColor.Border.Color
            ButtonVariant.Outline -> when (variant) {
                ButtonVariant.Primary -> DesignColor.Primary
                ButtonVariant.Secondary -> DesignColor.Border.Color
                ButtonVariant.Destructive -> DesignColor.Error
                else -> DesignColor.Border.Color
            }
            ButtonVariant.Destructive -> DesignColor.Error
        }
    }

    val borderWidth = when {
        variant in listOf(ButtonVariant.Ghost, ButtonVariant.Text) -> 0.dp
        else -> 1.dp
    }

    val horizontalPadding = when (size) {
        ButtonSize.Small -> Spacing.`3`
        ButtonSize.Medium -> Spacing.`4`
        ButtonSize.Large -> Spacing.`5`
    }

    val verticalPadding = when (size) {
        ButtonSize.Small -> Spacing.`2`
        ButtonSize.Medium -> Spacing.`3`
        ButtonSize.Large -> Spacing.`4`
    }

    val fontSize = when (size) {
        ButtonSize.Small -> Typography.textSM
        ButtonSize.Medium -> Typography.textBase
        ButtonSize.Large -> Typography.textLG
    }

    val iconSize = when (size) {
        ButtonSize.Small -> 18.dp
        ButtonSize.Medium -> 20.dp
        ButtonSize.Large -> 24.dp
    }

    val iconSpacing = when (size) {
        ButtonSize.Small -> Spacing.`2`
        ButtonSize.Medium -> Spacing.`3`
        ButtonSize.Large -> Spacing.`4`
    }

    val minWidth = when (size) {
        ButtonSize.Small -> 64.dp
        ButtonSize.Medium -> 80.dp
        ButtonSize.Large -> 96.dp
    }

    // Neo-brutalist shadow (hard offset)
    val shadow = if (enabled && variant != ButtonVariant.Ghost) """
        ${Shadows.Inset}
        ${Shadows.MD}
    """.trim() else Shadows.None

    androidx.compose.foundation.layout.Button(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = modifier
            .background(backgroundColor, shape = RoundedCornerShape(Radius.MD))
            .border(borderWidth, borderColor, RoundedCornerShape(Radius.MD))
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            .size(minWidth = minWidth)
            .drawShadow(
                color = DesignColor.TextPrimary.copy(alpha = 0.25f),
                elevation = 4.dp,
                shape = RoundedCornerShape(Radius.MD)
            )
            // Note: For true neon brutalist shadow, we'd need custom drawing
            // This uses elevation as approximation
    ) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.ui.layout.Arrangement.spacedBy(iconSpacing),
            modifier = Modifier
                .wrapContentWidth()
                // .width(Width.Intrinsic.Max) // Would use intrinsic width if available
        ) {
            if (iconContent != null) {
                androidx.compose.foundation.layout.IconButton(
                    onClick = { /* icon click handled separately if needed */ },
                    enabled = enabled
                ) {
                    iconContent()
                }
                .size(iconSize)
            }

            androidx.compose.foundation.layout.Text(
                text = text,
                color = contentColor,
                fontSize = fontSize,
                fontWeight = Typography.fontWeightMedium,
                style = androidx.compose.material3.Typography.bodySmall
            )

            if (isLoading) {
                androidx.compose.foundation.layout.CircularProgressIndicator(
                    color = contentColor,
                    strokeWidth = 2.dp,
                    size = 20.dp
                )
                    .size(20.dp)
                    .padding(start = 4.dp)
            }
        }
    }
}

enum class ButtonVariant {
    Primary,
    Secondary,
    Ghost,
    Outline,
    Destructive
}

enum class ButtonSize {
    Small,
    Medium,
    Large
}