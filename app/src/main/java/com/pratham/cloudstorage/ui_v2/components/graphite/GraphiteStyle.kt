package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Hard-shadow depths of the soft neo-brutalist look. Buttons sit lowest, dialogs and the cloud card highest. */
object GLift {
    val Button = 3.dp
    val Card = 4.dp
    val Dialog = 5.dp
}

/**
 * A solid offset shadow (no blur). It reserves its own room at the end and bottom, so nothing clips it and
 * neighbours never touch it. Put it before `.clip()`: a clip would cut the shadow off.
 */
fun Modifier.hardShadow(color: Color, depth: Dp, radius: Dp): Modifier = this
    .padding(end = depth, bottom = depth)
    .drawBehind {
        val d = depth.toPx()
        drawRoundRect(color, topLeft = Offset(d, d), size = size, cornerRadius = CornerRadius(radius.toPx()))
    }

/** Keyboard focus ring just outside a control's own outline, so focus, outline and error never look alike. */
internal fun Modifier.focusRing(focused: Boolean, color: Color, radius: Dp): Modifier = if (!focused) this else drawBehind {
    val w = 2.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(-w / 2, -w / 2),
        size = Size(size.width + w, size.height + w),
        cornerRadius = CornerRadius(radius.toPx() + w / 2),
        style = Stroke(w)
    )
}

/** Small outlined square with an icon: file types, dialogs, problems and list rows all use it. */
@Composable
fun GIconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 42.dp) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.size(size).clip(shape).background(tint).border(GraphiteStroke.Emphasis, c.outline, shape),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = c.text, modifier = Modifier.size(size * 0.48f)) }
}

/** Outlined check square (a done step, a ticked box). [fill] is the colour when checked. */
@Composable
internal fun GCheckSquare(checked: Boolean, modifier: Modifier = Modifier, fill: Color, mark: Color, outline: Color = GraphiteTheme.colors.outline) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier.size(24.dp).clip(shape).background(if (checked) fill else c.surface).border(GraphiteStroke.Emphasis, outline, shape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(com.pratham.cloudstorage.ui_v2.icons.Lucide.Check, contentDescription = null, tint = mark, modifier = Modifier.size(16.dp))
    }
}

/** Underlined text action for quiet, secondary choices ("Clear list"). Full 48 dp target. */
@Composable
fun GTextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = EnablitTypographyV2.labelLarge,
            color = c.text,
            maxLines = 1,
            modifier = Modifier.drawBehind {
                val w = 2.dp.toPx()
                drawLine(c.outline, Offset(0f, size.height + w / 2), Offset(size.width, size.height + w / 2), w)
            }
        )
    }
}

/** Folder colours in turn, so neighbours differ (same order as the web console). */
fun GraphiteColors.folderTint(index: Int): Color = when (index.mod(4)) {
    0 -> tintMustard
    1 -> tintBlue
    2 -> tintRed
    else -> tintGreen
}

/** A folder: a card with a small tab on its top edge. */
internal object GFolderShape : Shape {
    val TabHeight = 10.dp

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val tab = TabHeight.toPx()
        val r = CornerRadius(GraphiteRadius.Card.toPx())
        val tabR = CornerRadius(5.dp.toPx())
        val start = 12.dp.toPx()
        val width = 72.dp.toPx().coerceAtMost(size.width - 2 * start)
        val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - width
        val card = Path().apply { addRoundRect(RoundRect(Rect(0f, tab, size.width, size.height), r)) }
        val ear = Path().apply {
            addRoundRect(RoundRect(Rect(left, 0f, left + width, tab * 2), topLeft = tabR, topRight = tabR, bottomRight = CornerRadius.Zero, bottomLeft = CornerRadius.Zero))
        }
        Outline.Generic(Path().apply { op(card, ear, PathOperation.Union) })
    }
}

/**
 * One row of a long list that must look like a single outlined card. Lazy rows can't share a parent border, so
 * each draws its own part of it: the first has the top edge, the last the bottom edge, the rest only the sides.
 */
fun Modifier.listCardSegment(colors: GraphiteColors, first: Boolean, last: Boolean): Modifier {
    val r = GraphiteRadius.Card
    val top = if (first) r else 0.dp
    val bottom = if (last) r else 0.dp
    return this
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .background(colors.surface)
        .drawWithContent {
            drawContent()
            val w = GraphiteStroke.Emphasis.toPx()
            val past = r.toPx() * 2
            val from = if (first) w / 2 else -past
            val to = if (last) size.height - w / 2 else size.height + past
            if (!last) {
                val line = GraphiteStroke.Hairline.toPx()
                drawLine(colors.divider, Offset(w, size.height - line / 2), Offset(size.width - w, size.height - line / 2), line)
            }
            drawRoundRect(
                colors.outline,
                topLeft = Offset(w / 2, from),
                size = Size(size.width - w, to - from),
                cornerRadius = CornerRadius(r.toPx() - w / 2),
                style = Stroke(w)
            )
        }
}
