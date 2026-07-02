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
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.neoBrutalistShadow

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
    // Ignoring icon and iconContent for now, but keeping the parameters to match the expected API
    icon: androidx.compose.ui.layout.ContentScale? = null,
    iconContent: @Composable (() -> Unit)? = null,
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
            else -> DesignColor.Surface // default fallback
        }
    }

    val contentColor = when {
        !enabled -> DesignColor.TextPrimary.copy(alpha = 0.3f)
        variant == ButtonVariant.Primary -> DesignColor.TextPrimary
        variant == ButtonVariant.Secondary -> DesignColor.TextPrimary
        variant == ButtonVariant.Ghost -> DesignColor.TextPrimary
        variant == ButtonVariant.Outline -> DesignColor.TextPrimary
        variant == ButtonVariant.Destructive -> DesignColor.TextInverse
        else -> DesignColor.TextPrimary
    }

    var buttonModifier = modifier
    
    // Add shadow and border for neo-brutalist style
    if (variant != ButtonVariant.Ghost) {
        buttonModifier = buttonModifier
            .neoBrutalistShadow()
            .border(
                width = 1.dp,
                color = DesignColor.Border,
                shape = RoundedCornerShape(Radius.MD)
            )
    }

    Button(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = buttonModifier,
        shape = RoundedCornerShape(Radius.MD),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = contentColor
        )
    ) {
        Text(text = text)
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