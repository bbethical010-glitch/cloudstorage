package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.InterV2

/*
 * The parts every page is made of, at the sizes of docs/design/redesign/v2/desktop-final.html. The phone's own parts
 * are bigger (for fingers) and say "tap".
 */

val Line = 2.dp

@Composable fun outlined() = BorderStroke(Line, GraphiteTheme.colors.outline)

/** The solid shadow under what can be pressed. It takes no room, as in the mock-up; pressing moves the thing onto it. */
@Composable
fun Modifier.lifted(depth: Dp, radius: Dp, pressed: Boolean = false): Modifier {
    val shadow = GraphiteTheme.colors.hardShadow
    return graphicsLayer { if (pressed) { translationX = depth.toPx(); translationY = depth.toPx() } }.drawBehind {
        if (!pressed) drawRoundRect(shadow, Offset(depth.toPx(), depth.toPx()), size, CornerRadius(radius.toPx()))
    }
}

/** Only for the keyboard: a mouse click needs no ring. */
@Composable
fun Modifier.focusLine(source: MutableInteractionSource, radius: Dp): Modifier {
    val focused by source.collectIsFocusedAsState()
    if (!focused || LocalInputModeManager.current.inputMode != InputMode.Keyboard) return this
    val color = GraphiteTheme.colors.focus
    return drawBehind {
        val gap = 3.5.dp.toPx()
        drawRoundRect(color, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), CornerRadius(radius.toPx() + gap), Stroke(3.dp.toPx()))
    }
}

/** A click with a hand cursor, no ripple, and the mock-up's hover. */
@Composable
fun Modifier.press(source: MutableInteractionSource, enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier =
    pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default).hoverable(source, enabled).clickable(source, null, enabled, role = role, onClick = onClick)

/** Clicks stop here instead of reaching what lies underneath. Not a `clickable`, which a screen reader would read as one big button. */
fun Modifier.stopsClicks(): Modifier = pointerInput(Unit) {}

/** For a button that comes where another one was just clicked: a double-click must not answer it unseen. */
@Composable
fun notAtOnce(onClick: () -> Unit): () -> Unit { val since = remember { System.nanoTime() }; return { if (System.nanoTime() - since > 500_000_000) onClick() } }

enum class BtnKind { PLAIN, PRIMARY, LINK }

@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.PLAIN, icon: ImageVector? = null, big: Boolean = false,
        enabled: Boolean = true, size: Float = if (big) 18.5f else 16f, pad: PaddingValues? = null, wide: Boolean = false, color: Color? = null, /** For people who can't see it, when the word alone says too little. */ says: String? = null) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState(); val pressed by source.collectIsPressedAsState()
    if (kind == BtnKind.LINK) {
        Row(modifier.focusLine(source, 6.dp).press(source, enabled, onClick = onClick).then(if (says != null) Modifier.semantics { contentDescription = says } else Modifier).alpha(if (enabled) 1f else .45f).padding(pad ?: PaddingValues(8.dp, 8.dp))) {
            Say(text, if (size == 16f) 15.5f else size, color = color ?: if (hover) c.text else c.info, weight = FontWeight.Medium, underline = true, maxLines = 1)
        }
        return
    }
    val primary = kind == BtnKind.PRIMARY
    val shape = RoundedCornerShape(6.dp)
    val fill = when { primary && hover -> c.primaryHover; primary -> c.primary; hover -> c.surface2; else -> c.surface }
    CompositionLocalProvider(LocalContentColor provides if (primary) c.onPrimary else c.text) {
        Row(modifier.focusLine(source, 6.dp).alpha(if (enabled) 1f else .45f).then(if (primary) Modifier.lifted(3.dp, 6.dp, pressed) else Modifier)
            .clip(shape).background(fill).border(outlined(), shape).press(source, enabled, onClick = onClick)
            .padding(pad ?: if (big) PaddingValues(28.dp, 13.dp) else PaddingValues(18.dp, 10.dp)),
            Arrangement.spacedBy(9.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (icon != null) Ic(icon, if (big) 20.dp else 17.dp)
            Head(text, size, line = 1.45f, maxLines = 1)
        }
    }
}

/** A button that is only a picture; [says] is for people who can't see it. */
/** What a button without words is for, said when the pointer rests on it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Hint(says: String, modifier: Modifier, button: @Composable () -> Unit) {
    val c = GraphiteTheme.colors
    androidx.compose.foundation.TooltipArea({ Say(says, 14f, Modifier.clip(RoundedCornerShape(5.dp)).background(c.text).padding(10.dp, 5.dp), c.bg) }, modifier, content = button)
}

@Composable
fun IconBtn(icon: ImageVector, says: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(6.dp)
    Hint(says, modifier) {
        Box(Modifier.focusLine(source, 6.dp).clip(shape).background(if (hover) c.surface2 else c.surface).border(outlined(), shape).press(source, onClick = onClick)
            .semantics { contentDescription = says }.padding(11.dp, 11.dp)) { Ic(icon, 18.dp) }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, fill: Color = GraphiteTheme.colors.surface, pad: PaddingValues = PaddingValues(20.dp, 18.dp),
         gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.clip(shape).background(fill).border(outlined(), shape).padding(pad), Arrangement.spacedBy(gap), content = content)
}

@Composable
fun Tile(icon: ImageVector, fill: Color = GraphiteTheme.colors.tintMustard, size: Dp = 42.dp) {
    val shape = RoundedCornerShape(if (size < 36.dp) 5.dp else 6.dp)
    Box(Modifier.size(size).clip(shape).background(fill).border(outlined(), shape), Alignment.Center) { Ic(icon, size * .5f) }
}

@Composable
fun Avatar(name: String, fill: Color) = Box(Modifier.size(38.dp).clip(CircleShape).background(fill).border(outlined(), CircleShape), Alignment.Center) {
    Head(name.trim().take(1).uppercase().ifEmpty { "?" }, 16f)
}

/** One outlined list; lines between its rows. Give it rows made with [ListRow]. */
@Composable
fun Rows(items: List<@Composable () -> Unit>, modifier: Modifier = Modifier, fill: Boolean = false) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(c.surface).border(outlined(), shape).padding(Line)) {
        items.forEachIndexed { index, item ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
            Box(if (fill) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth(), Alignment.CenterStart) { item() }
        }
    }
}

@Composable
fun ListRow(min: Dp = 63.dp, pad: Dp = 18.dp, gap: Dp = 14.dp, selected: Boolean = false, fade: Boolean = false, says: String? = null, role: Role = Role.Button,
            onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    val fill = when { selected -> c.tintMustard; hover && onClick != null -> c.surface2; else -> Color.Transparent }
    Row(Modifier.fillMaxWidth().background(fill).then(if (onClick != null) Modifier.press(source, role = role, onClick = onClick).rowFocus(source) else Modifier)
        .then(if (says != null) Modifier.semantics { contentDescription = says } else Modifier)
        .then(if (role == Role.RadioButton) Modifier.semantics { this.selected = selected } else Modifier)
        .alpha(if (fade) .6f else 1f).heightIn(min = min).padding(pad, 7.dp), Arrangement.spacedBy(gap), Alignment.CenterVertically, content)
}

/** Rows fill their list, so the ring is inside. */
@Composable
private fun Modifier.rowFocus(source: MutableInteractionSource): Modifier {
    val focused by source.collectIsFocusedAsState()
    return if (focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard) border(3.dp, GraphiteTheme.colors.focus, RoundedCornerShape(6.dp)) else this
}

@Composable
fun RowScope.TwoLines(title: String, sub: String? = null, size: Float = 17f, color: Color = ink) = Column(Modifier.weight(1f)) {
    Head(title, size, color = color, maxLines = 1)
    if (!sub.isNullOrEmpty()) Say(sub, 14.5f, maxLines = 2)
}

@Composable
fun Fill(part: Float, modifier: Modifier = Modifier, color: Color = GraphiteTheme.colors.secondary) {
    val c = GraphiteTheme.colors
    Box(modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(c.surface).border(outlined(), RoundedCornerShape(7.dp))) {
        val share = part.coerceIn(0f, 1f)
        if (share > 0f) Box(Modifier.fillMaxWidth(share).fillMaxHeight().padding(vertical = Line).background(color)) {
            if (share < 1f) Box(Modifier.align(Alignment.CenterEnd).width(Line).fillMaxHeight().background(c.outline))
        }
    }
}

/** Only the picture: the row or button around it is what gets pressed. */
@Composable
fun SwitchArt(on: Boolean, small: Boolean = false) {
    val c = GraphiteTheme.colors
    val width = if (small) 40.dp else 50.dp; val height = if (small) 24.dp else 29.dp; val knob = if (small) 14.dp else 19.dp
    Box(Modifier.size(width, height).clip(CircleShape).background(if (on) c.secondary else c.surface3).border(outlined(), CircleShape)) {
        Box(Modifier.offset(if (on) width - knob - 5.dp else 5.dp, (height - knob) / 2).size(knob).clip(CircleShape).background(if (on) c.onSecondary else c.text))
    }
}

@Composable
fun Segments(names: List<String>, chosen: Int, modifier: Modifier = Modifier, even: Boolean = false, onChoose: (Int) -> Unit) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Row(modifier.clip(shape).background(c.surface).border(outlined(), shape).height(45.dp)) {
        names.forEachIndexed { index, name ->
            if (index > 0) Box(Modifier.width(Line).fillMaxHeight().background(c.outline))
            val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
            val on = index == chosen
            Box((if (even) Modifier.weight(1f) else Modifier).fillMaxHeight().background(when { on -> c.secondary; hover -> c.surface2; else -> Color.Transparent })
                .press(source, role = Role.RadioButton) { onChoose(index) }.rowFocus(source).semantics { selected = on }.padding(horizontal = 15.dp), Alignment.Center) {
                Head(name, 15.5f, color = if (on) c.onSecondary else c.text, maxLines = 1)
            }
        }
    }
}

/** The box that says whether something is chosen; what it sits in is what gets pressed. */
@Composable
fun Mark(on: Boolean) {
    val c = GraphiteTheme.colors; val shape = RoundedCornerShape(5.dp)
    Box(Modifier.size(22.dp).clip(shape).background(if (on) c.secondary else c.surface).border(outlined(), shape), Alignment.Center) { if (on) Ic(Lucide.Check, 15.dp, c.onSecondary) }
}

@Composable
fun Dot(color: Color) = Box(Modifier.size(11.dp).clip(CircleShape).background(color))

@Composable
fun Radio(on: Boolean) {
    val c = GraphiteTheme.colors
    Box(Modifier.size(20.dp).clip(CircleShape).background(c.surface).border(if (on) 6.dp else 2.dp, if (on) c.outline else c.controlBorder, CircleShape))
}

/** A place to type, with its name above it. [end] sits inside on the right ("Hide"). */
@Composable
fun Field(label: String?, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hidden: Boolean = false, hint: String = "", lines: Int = 1, limit: Int = 256,
          size: Float = 17.5f, icon: ImageVector? = null, pad: PaddingValues = PaddingValues(14.dp, 12.dp), onEnter: () -> Unit = {}, end: @Composable () -> Unit = {}) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        if (label != null) Head(label, 16f)
        BasicTextField(value, { onChange((if (lines == 1) it.replace("\n", "") else it).take(limit)) },
            Modifier.fillMaxWidth().semantics { contentDescription = label ?: hint }, singleLine = lines == 1, minLines = lines, maxLines = lines, interactionSource = source,
            textStyle = TextStyle(fontFamily = InterV2, fontSize = size.sp, lineHeight = (size * 1.45f).sp, color = c.text), cursorBrush = SolidColor(c.text),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None, keyboardActions = KeyboardActions { onEnter() },
        ) { inner ->
            Row(Modifier.clip(shape).background(c.surface).border(if (focused) 3.dp else Line, if (focused) c.focus else c.outline, shape).padding(pad),
                Arrangement.spacedBy(9.dp), if (lines == 1) Alignment.CenterVertically else Alignment.Top) {
                if (icon != null) Ic(icon, 18.dp)
                Box(Modifier.weight(1f)) { if (value.isEmpty() && hint.isNotEmpty()) Say(hint, size, maxLines = lines); inner() }
                end()
            }
        }
    }
}

/** The dashed frame of a place that waits for something. */
@Composable
fun Dashed(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = GraphiteTheme.colors
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(c.surface).drawBehind {
        val w = Line.toPx()
        drawRoundRect(c.outline, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(8.dp.toPx()),
            Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
    }, content = content)
}

/** A done step has a tick, the one being done is mustard, the others show their number. */
@Composable
fun StepMark(done: Boolean, now: Boolean, number: String, size: Dp = 30.dp) {
    val c = GraphiteTheme.colors
    Box(Modifier.size(size).clip(CircleShape).background(when { done -> c.tintGreen; now -> c.secondary; else -> c.surface }).border(outlined(), CircleShape), Alignment.Center) {
        if (done) Ic(Lucide.Check, size * .57f) else Head(number, size.value / 2, color = if (now) c.onSecondary else c.text)
    }
}

/** A folder: a card with a tab on its top edge. */
@Composable
fun FolderCard(name: String, sub: String?, fill: Color, modifier: Modifier = Modifier, enabled: Boolean = true, tall: Boolean = false, chosen: Boolean? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    val shape: Shape = RoundedCornerShape(0.dp, 6.dp, 6.dp, 6.dp)
    Box(modifier.padding(top = 9.dp).focusLine(source, 6.dp)) {
        Box(Modifier.offset(0.dp, (-9).dp).size(64.dp, 11.dp).clip(RoundedCornerShape(5.dp, 5.dp)).background(fill).border(outlined(), RoundedCornerShape(5.dp, 5.dp)))
        val c = GraphiteTheme.colors
        Column(Modifier.fillMaxWidth().then(if (tall) Modifier.fillMaxHeight() else Modifier).clip(shape).background(fill).background(if (hover && enabled) c.text.copy(alpha = .05f) else Color.Transparent)
            .border(outlined(), shape).press(source, enabled, onClick = onClick).padding(15.dp, 13.dp), Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) { Head(name, 17.5f, Modifier.weight(1f), maxLines = 1, line = 1.35f); if (chosen != null) Mark(chosen) }
            Say(sub ?: " ", 14.5f, color = c.text, maxLines = 1)
        }
        Box(Modifier.offset(Line, 0.dp).size(60.dp, Line).background(fill)) // Opens the tab into the card.
    }
}
