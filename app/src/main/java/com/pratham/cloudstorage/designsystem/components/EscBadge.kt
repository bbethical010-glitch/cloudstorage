package com.pratham.cloudstorage.designsystem.components

import com.pratham.cloudstorage.ui.theme.VaultdropColors


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Typography

// Badge sizes
enum class BadgeSize { ExtraSmall, Small, Medium, Large }

// Badge status types (semantic)
enum class BadgeStatus { Success, Warning, Error, Info, Default }

/**
 * ESC Badge Component - Neo-Brutalist Style
 * Small status indicators following MotherDuck design system
 */
@Composable
fun EscBadge(
    modifier: Modifier = Modifier,
    badgeColor: Color = DesignColor.Accent,
    textColor: Color = DesignColor.TextPrimary,
    size: BadgeSize = BadgeSize.Small,
    showBorder: Boolean = true,
    borderColor: Color = DesignColor.Border,
    padded: Boolean = true,
    content: @Composable () -> Unit
) {
    val horizontalPadding = when (size) {
        BadgeSize.ExtraSmall -> Spacing.`1`
        BadgeSize.Small -> Spacing.`2`
        BadgeSize.Medium -> Spacing.`3`
        BadgeSize.Large -> Spacing.`4`
    }

    val verticalPadding = when (size) {
        BadgeSize.ExtraSmall -> Spacing.`0-5`
        BadgeSize.Small -> Spacing.`1`
        BadgeSize.Medium -> Spacing.`1-5`
        BadgeSize.Large -> Spacing.`2`
    }

    Box(
        modifier = modifier
            .background(
                color = badgeColor,
                shape = RoundedCornerShape(Radius.XS)
            )
            .border(
                width = if (showBorder) 1.dp else 0.dp,
                color = if (showBorder) borderColor else Color.Transparent,
                shape = RoundedCornerShape(Radius.XS)
            )
            .padding(
                horizontal = if (padded) horizontalPadding else 0.dp,
                vertical = if (padded) verticalPadding else 0.dp
            )
    ) {
        Box(
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

// Badge variants
@Composable
fun EscStatusBadge(
    modifier: Modifier = Modifier,
    status: BadgeStatus,
    label: String
) {
    val (color, textColor) = when (status) {
        BadgeStatus.Success -> Pair(DesignColor.Success, VaultdropColors.CharcoalInk)
        BadgeStatus.Warning -> Pair(DesignColor.Warning, Color.Black)
        BadgeStatus.Error -> Pair(DesignColor.Error, VaultdropColors.CharcoalInk)
        BadgeStatus.Info -> Pair(DesignColor.Info, Color.Black)
        BadgeStatus.Default -> Pair(DesignColor.Accent, Color.Black)
    }

    EscBadge(
        modifier = modifier,
        badgeColor = color,
        textColor = textColor,
        padded = true
    ) {
        Text(text = label)
    }
}