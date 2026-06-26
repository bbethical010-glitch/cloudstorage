package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment

/**
 * ESC Divider Component - Neo-Brutalist Style
 * Simple horizontal/vertical separator following MotherDuck design system
 */
@Composable
fun EscDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = DesignColor.Border,
    vertical: Boolean = false,
    startIndent: Dp = 0.dp,
    endIndent: Dp = 0.dp
) {
    if (vertical) {
        Spacer(
            modifier = modifier
                .width(thickness)
                .fillMaxHeight()
                .background(color)
                .padding(
                    start = startIndent,
                    end = endIndent
                )
        )
    } else {
        Spacer(
            modifier = modifier
                .height(thickness)
                .fillMaxWidth()
                .background(color)
                .padding(
                    start = startIndent,
                    end = endIndent
                )
        )
    }
}

/**
 * Divider with text (for section headers)
 */
@Composable
fun EscSectionDivider(
    modifier: Modifier = Modifier,
    text: String,
    color: Color = DesignColor.Border,
    textColor: Color = DesignColor.TextSecondary,
    thickness: Dp = 1.dp,
    height: Dp = 24.dp
) {
    Row(
        modifier = modifier
            .height(height)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left line
        Spacer(
            modifier = Modifier
                .weight(1f)
                .height(thickness)
                .background(color)
        )

        // Text
        Spacer(modifier = Modifier.width(Spacing.`2`))
        Text(
            text = text,
            color = textColor,
            fontSize = Typography.textSM,
            fontWeight = Typography.fontWeightMedium
        )
        Spacer(modifier = Modifier.width(Spacing.`2`))

        // Right line
        Spacer(
            modifier = Modifier
                .weight(1f)
                .height(thickness)
                .background(color)
        )
    }
}

// Convenience functions
@Composable
fun EscHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = DesignColor.Border
) = EscDivider(
    modifier = modifier,
    thickness = thickness,
    color = color,
    vertical = false
)

@Composable
fun EscVerticalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = DesignColor.Border
) = EscDivider(
    modifier = modifier,
    thickness = thickness,
    color = color,
    vertical = true
)