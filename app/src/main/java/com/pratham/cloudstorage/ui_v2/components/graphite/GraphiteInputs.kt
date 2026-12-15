package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Dashed outline used for disabled controls, so disabled never relies on faded colour alone. */
internal fun Modifier.dashedBorder(color: Color, width: Dp, radius: Dp): Modifier = drawBehind {
    val px = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = androidx.compose.ui.geometry.Offset(px / 2, px / 2),
        size = androidx.compose.ui.geometry.Size(size.width - px, size.height - px),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * density, 4f * density)))
    )
}

/**
 * Graphite text field: label above, 5 dp radius, 1 dp control border; 2 dp primary when focused, 2 dp error
 * with a message when [error] is set, dashed when disabled. The label is the field's accessible name.
 */
@Composable
fun GTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val c = GraphiteTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(GraphiteRadius.Input)
    val borderWidth = if (focused || error != null) GraphiteStroke.Emphasis else GraphiteStroke.Hairline
    val borderColor = when {
        error != null -> c.error
        focused -> c.primary
        else -> c.controlBorder
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = EnablitTypographyV2.labelMedium, color = if (enabled) c.text else c.textDisabled)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = EnablitTypographyV2.bodyMedium.copy(color = if (enabled) c.text else c.textDisabled),
            cursorBrush = SolidColor(c.primary),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .background(if (enabled) c.surface else c.surface3)
                        .then(
                            if (enabled) Modifier.border(borderWidth, borderColor, shape)
                            else Modifier.dashedBorder(c.border, GraphiteStroke.Hairline, GraphiteRadius.Input)
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, tint = c.text2, modifier = Modifier.size(18.dp))
                    Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = EnablitTypographyV2.bodyMedium, color = c.text3)
                        }
                        inner()
                    }
                    trailing?.invoke()
                }
            }
        )
        when {
            error != null -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Lucide.CircleAlert, contentDescription = null, tint = c.error, modifier = Modifier.size(14.dp))
                Text(error, style = EnablitTypographyV2.bodySmall, color = c.error)
            }
            helper != null -> Text(helper, style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
    }
}

/** A labelled switch row. The whole row toggles (48 dp target) and TalkBack reads it as one switch. */
@Composable
fun GSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val c = GraphiteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = EnablitTypographyV2.bodyLarge, color = if (enabled) c.text else c.textDisabled)
            if (description != null) Text(description, style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onPrimary,
                checkedTrackColor = c.primary,
                checkedBorderColor = c.primary,
                uncheckedThumbColor = c.controlBorder,
                uncheckedTrackColor = c.surface2,
                uncheckedBorderColor = c.controlBorder,
                disabledCheckedTrackColor = c.surface3,
                disabledUncheckedTrackColor = c.surface3,
            )
        )
    }
}

/** A labelled checkbox row; the whole row is the 48 dp target. */
@Composable
fun GCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = GraphiteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = c.primary,
                uncheckedColor = c.controlBorder,
                checkmarkColor = c.onPrimary,
                disabledCheckedColor = c.surface3,
                disabledUncheckedColor = c.border,
            )
        )
        Text(label, style = EnablitTypographyV2.bodyMedium, color = if (enabled) c.text else c.textDisabled)
    }
}

/** Single choice from a few options (for example Light / Dark / System). Reads as a radio group. */
@Composable
fun <T> GSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Button)
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(if (isSelected) c.primarySubtle else c.surface)
                    .border(
                        if (isSelected) GraphiteStroke.Emphasis else GraphiteStroke.Hairline,
                        if (isSelected) c.primary else c.controlBorder,
                        shape
                    )
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = EnablitTypographyV2.labelLarge, color = if (isSelected) c.primaryText else c.text)
            }
        }
    }
}
