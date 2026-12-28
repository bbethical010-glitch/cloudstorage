package com.pratham.cloudstorage.ui_v2.components.graphite

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
 * Graphite text field: label above, 2 dp outline; a focus ring around it when focused, a red outline with a
 * message when [error] is set, dashed when disabled. The label is the field's accessible name; with
 * [showLabel] off (search) it shows inside the empty field instead.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun GTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    showLabel: Boolean = true,
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    /** The height of an empty field that takes several lines. */
    minLines: Int = 1,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    /** Set in a dialog that asks for just this: typing can begin at once, with this part of [value] selected. */
    typeAtOnce: TextRange? = null,
) {
    val c = GraphiteTheme.colors
    var typed by remember { mutableStateOf(TextFieldValue(value, typeAtOnce ?: TextRange.Zero)) }
    val focus = remember { FocusRequester() }
    if (typeAtOnce != null) {
        val window = LocalWindowInfo.current
        val keyboard = LocalSoftwareKeyboardController.current
        // The keyboard only comes to a window that is in front. A dialog isn't yet when it is first drawn, and it can take
        // more than a second on a busy screen: the field is chosen by then, so the keyboard has to be asked for.
        LaunchedEffect(Unit) {
            val front = snapshotFlow { window.isWindowFocused }
            withTimeoutOrNull(1_000) { front.first { it } }
            focus.requestFocus()
            front.first { it }
            withFrameNanos {} // The field takes text from the next frame on.
            keyboard?.show()
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(GraphiteRadius.Input)
    val borderColor = if (error != null) c.error else c.outline
    val hintText = placeholder ?: label.takeIf { !showLabel }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showLabel) Text(label, style = EnablitTypographyV2.labelMedium, color = if (enabled) c.text else c.textDisabled)
        BasicTextField(
            value = if (typed.text == value) typed else typed.copy(text = value),
            onValueChange = { typed = it; if (it.text != value) onValueChange(it.text) },
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = EnablitTypographyV2.bodyMedium.copy(color = if (enabled) c.text else c.textDisabled),
            cursorBrush = SolidColor(c.primary),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .focusRing(focused, c.focus, GraphiteRadius.Input)
                        .clip(shape)
                        .background(if (enabled) c.surface else c.surface3)
                        .then(
                            if (enabled) Modifier.border(GraphiteStroke.Emphasis, borderColor, shape)
                            else Modifier.dashedBorder(c.border, GraphiteStroke.Hairline, GraphiteRadius.Input)
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, tint = c.text, modifier = Modifier.size(18.dp))
                    Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        if (value.isEmpty() && hintText != null) {
                            Text(hintText, style = EnablitTypographyV2.bodyMedium, color = c.text2)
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
                checkedBorderColor = c.outline,
                uncheckedThumbColor = c.outline,
                uncheckedTrackColor = c.surface2,
                uncheckedBorderColor = c.outline,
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
        GCheckSquare(
            checked,
            fill = if (enabled) c.secondary else c.surface3,
            mark = if (enabled) c.onSecondary else c.textDisabled,
            outline = if (enabled) c.outline else c.border
        )
        Text(label, style = EnablitTypographyV2.bodyMedium, color = if (enabled) c.text else c.textDisabled)
    }
}

/** Single choice from a few options, joined in one outlined bar; mustard marks the choice. Reads as a radio group. */
@Composable
fun <T> GSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Four choices don't fit side by side at large text: words would break, so they stand in pairs.
    if (options.size > 3 && LocalDensity.current.fontScale > 1.3f) Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { SegmentRow(it, selected, onSelect, Modifier) }
    } else SegmentRow(options, selected, onSelect, modifier)
}

@Composable
private fun <T> SegmentRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Button)
    Row(
        // Intrinsic height: when one label wraps at large text, the others and the dividers grow with it.
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(shape).background(c.surface)
            .border(GraphiteStroke.Emphasis, c.outline, shape).selectableGroup()
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            if (index > 0) Box(Modifier.width(GraphiteStroke.Emphasis).fillMaxHeight().background(c.outline))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .background(if (isSelected) c.secondary else c.surface)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = EnablitTypographyV2.labelLarge, color = if (isSelected) c.onSecondary else c.text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
