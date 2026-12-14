package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.theme.*

/*
 * G0 (Graphite Signal): the existing card/button/badge APIs restyled to the Graphite kit. No hard shadows,
 * 1 dp borders, 4–6 dp radii, theme-aware colours. G1 replaces these with the full component set.
 */

/** A surface card: theme surface, 1 dp border, 6 dp radius. */
@Composable
fun BrutalistCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = GraphiteTheme.colors.surface,
    borderColor: Color = GraphiteTheme.colors.border,
    shape: Shape = RoundedCornerShape(GraphiteRadius.Card),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .clip(shape)
            .background(backgroundColor)
            .border(BorderStroke(GraphiteStroke.Hairline, borderColor), shape)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
            ),
        content = content
    )
}

/**
 * A button. Defaults to the secondary style (surface, control edge). Pass primary colours only for the
 * screen's one main action (Graphite rule: red is rare).
 */
@Composable
fun BrutalistButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    backgroundColor: Color = GraphiteTheme.colors.surface,
    textColor: Color = GraphiteTheme.colors.text,
    // Filled buttons need no visible edge; buttons on a neutral surface get the 3:1 control edge.
    borderColor: Color = if (backgroundColor == GraphiteTheme.colors.surface || backgroundColor == GraphiteTheme.colors.bg ||
        backgroundColor == Color.Transparent) GraphiteTheme.colors.controlBorder else backgroundColor,
    shape: Shape = RoundedCornerShape(GraphiteRadius.Button),
    enabled: Boolean = true
) {
    val colors = GraphiteTheme.colors
    val contentColor = if (enabled) textColor else colors.textDisabled
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (enabled) backgroundColor else colors.surface3)
            .border(BorderStroke(GraphiteStroke.Hairline, if (enabled) borderColor else colors.border), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text.uppercase(),
            style = EnablitTypographyV2.labelLarge,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp
        )
    }
}

/** Segmented progress meter for setup steps. */
@Composable
fun SegmentedStepMeter(
    stepCount: Int,
    currentStep: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = GraphiteTheme.colors.primary,
    inactiveColor: Color = GraphiteTheme.colors.surface3
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (i in 0 until stepCount) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i <= currentStep) activeColor else inactiveColor)
            )
        }
    }
}

/** A small status tag. Defaults to the neutral style. */
@Composable
fun BrutalistBadge(
    text: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = GraphiteTheme.colors.surface2,
    textColor: Color = GraphiteTheme.colors.text
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(GraphiteRadius.Button))
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text.uppercase(),
            style = EnablitTypographyV2.labelSmall,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp
        )
    }
}
