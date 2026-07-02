package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import com.pratham.cloudstorage.ui.theme.VaultdropColors
import com.pratham.cloudstorage.ui.theme.VaultdropTypography

/**
 * ESC Button Component - Neo-Brutalist Style
 */
@Composable
fun EscButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    text: String,
    icon: androidx.compose.ui.layout.ContentScale? = null,
    iconContent: @Composable (() -> Unit)? = null,
    isLoading: Boolean = false,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Medium
) {
    // Background: SkyCrayon (primary), CoralSketch (destructive), ChalkGray (secondary)
    val backgroundColor = when {
        !enabled -> VaultdropColors.PencilGray.copy(alpha = 0.5f)
        variant == ButtonVariant.Primary -> VaultdropColors.SkyCrayon
        variant == ButtonVariant.Destructive -> VaultdropColors.CoralSketch
        variant == ButtonVariant.Secondary -> VaultdropColors.ChalkGray
        variant == ButtonVariant.Ghost -> Color.Transparent
        variant == ButtonVariant.Outline -> VaultdropColors.FrostWhite
        else -> VaultdropColors.SkyCrayon
    }

    // Text Color: CharcoalInk (for all buttons, NO white text!)
    val contentColor = VaultdropColors.CharcoalInk

    var buttonModifier = modifier
        .border(
            width = 1.dp,
            color = VaultdropColors.CharcoalInk,
            shape = RoundedCornerShape(2.dp)
        )

    Button(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = buttonModifier,
        shape = RoundedCornerShape(2.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = contentColor,
            disabledContainerColor = VaultdropColors.PencilGray.copy(alpha = 0.5f),
            disabledContentColor = VaultdropColors.CharcoalInk
        )
    ) {
        if (iconContent != null) {
            iconContent()
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = text, style = VaultdropTypography.labelSmall)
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