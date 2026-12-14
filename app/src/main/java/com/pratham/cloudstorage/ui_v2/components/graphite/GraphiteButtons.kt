package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Graphite button styles. Use [Primary] for the screen's one main action only (red is rare); [Signal] (mustard)
 * sparingly for emphasis; [Destructive] for deleting files, revoking access and removing links.
 */
enum class GButtonStyle { Primary, Secondary, Tertiary, Signal, Destructive, QuietDestructive }

enum class GButtonSize(val height: Dp, val horizontalPadding: Dp) {
    /** 48 dp: full touch target. */
    Regular(48.dp, 16.dp),
    /** 40 dp visual, still a 48 dp touch target. */
    Small(40.dp, 12.dp)
}

internal data class GButtonColors(val container: Color, val content: Color, val border: Color?)

internal fun GraphiteColors.buttonColors(style: GButtonStyle, pressed: Boolean, enabled: Boolean): GButtonColors {
    if (!enabled) return GButtonColors(surface3, textDisabled, border)
    return when (style) {
        GButtonStyle.Primary -> GButtonColors(if (pressed) primaryPressed else primary, onPrimary, null)
        GButtonStyle.Secondary -> GButtonColors(if (pressed) surface2 else surface, text, controlBorder)
        GButtonStyle.Tertiary -> GButtonColors(if (pressed) surface2 else Color.Transparent, text2, null)
        GButtonStyle.Signal -> GButtonColors(if (pressed) secondaryHover else secondary, onSecondary, null)
        GButtonStyle.Destructive -> GButtonColors(errorFill, onError, null)
        GButtonStyle.QuietDestructive -> GButtonColors(if (pressed) errorBg else Color.Transparent, error, error)
    }
}

/**
 * Graphite button. Labels are sentence case. While [loading] the label stays and the button is not clickable;
 * a disabled button keeps a visible border so it does not rely on faded colour alone.
 */
@Composable
fun GButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: GButtonStyle = GButtonStyle.Secondary,
    size: GButtonSize = GButtonSize.Regular,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    /** Stretch to the available width (for example the main action at the bottom of a card). */
    fullWidth: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val c = GraphiteTheme.colors
    val colors = c.buttonColors(style, pressed, enabled)
    val shape = RoundedCornerShape(GraphiteRadius.Button)
    // The outer box is the 48 dp touch target; the inner row is the visible button.
    Box(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .sizeIn(minHeight = 48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { if (loading) stateDescription = "Working" },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = size.height)
                .clip(shape)
                .background(colors.container)
                .then(
                    when {
                        !enabled -> Modifier.dashedBorder(c.border, GraphiteStroke.Hairline, GraphiteRadius.Button)
                        colors.border != null -> Modifier.border(BorderStroke(GraphiteStroke.Hairline, colors.border), shape)
                        else -> Modifier
                    }
                )
                .then(if (focused) Modifier.border(BorderStroke(GraphiteStroke.Emphasis, c.focus), shape) else Modifier)
                .padding(horizontal = size.horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                loading -> CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = colors.content,
                    strokeWidth = 2.dp
                )
                icon != null -> Icon(icon, contentDescription = null, tint = colors.content, modifier = Modifier.size(18.dp))
            }
            Text(
                text = text,
                style = if (size == GButtonSize.Small) EnablitTypographyV2.labelMedium else EnablitTypographyV2.labelLarge,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Icon-only button. [contentDescription] is required: it is the button's TalkBack name. */
@Composable
fun GIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = GraphiteTheme.colors.text2,
    enabled: Boolean = true,
) {
    val c = GraphiteTheme.colors
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(GraphiteRadius.Button))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = if (enabled) tint else c.textDisabled, modifier = Modifier.size(22.dp))
    }
}
