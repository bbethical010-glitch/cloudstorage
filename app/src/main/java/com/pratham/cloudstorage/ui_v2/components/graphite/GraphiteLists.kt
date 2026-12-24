package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Rows that belong together, in one outlined card. Put a [GDivider] between them. */
@Composable
fun GListCard(modifier: Modifier = Modifier, tint: Color = GraphiteTheme.colors.surface, lift: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Column(
        modifier.fillMaxWidth().then(if (lift) Modifier.hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Card) else Modifier)
            .clip(shape).background(tint).border(GraphiteStroke.Emphasis, c.outline, shape),
        content = content
    )
}

/**
 * One row of a [GListCard]: what it is, one line about it, and at most one thing at the end. A row that opens
 * something shows an arrow, unless [trailing] is there instead.
 */
@Composable
fun GListRow(
    title: String,
    line: String?,
    modifier: Modifier = Modifier,
    /** A plain icon; [leading] is for a tile or a picture. */
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    /** A dot before [line] that says the same in colour. */
    dot: Color? = null,
    lineColor: Color = GraphiteTheme.colors.text2,
    lineMax: Int = 2,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    arrow: Boolean = onClick != null,
    /** Outside the part that [onClick] covers, so it can be pressed by itself. */
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
                .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (leading != null) leading()
            else if (icon != null) Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = c.text, modifier = Modifier.size(24.dp)) }
            Column(Modifier.weight(1f)) {
                Text(title, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (line != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                    Text(line, style = EnablitTypographyV2.bodySmall, color = lineColor, maxLines = lineMax, overflow = TextOverflow.Ellipsis)
                }
            }
            if (arrow && trailing == null) Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
        }
        trailing?.invoke()
    }
}

/** The name of a page opened from another one, with the way back. */
@Composable
fun GPageTitle(title: String, back: String, onBack: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    GIconButton(Lucide.ArrowLeft, back, onBack)
    Text(title, style = EnablitTypographyV2.headlineMedium, color = GraphiteTheme.colors.text, modifier = Modifier.weight(1f).semantics { heading() })
}

data class GChoice(val icon: ImageVector, val label: String, val line: String? = null, val danger: Boolean = false, val act: () -> Unit)

/** What can be done, one choice per row. Goes in a [GBottomSheet], which closes first. */
@Composable
fun GChoices(choices: List<GChoice>, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    GListCard(modifier) {
        choices.forEachIndexed { index, choice ->
            if (index > 0) GDivider()
            // Red marks what takes something away, as in GMenu.
            val ink = if (choice.danger) c.primaryText else c.text
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onDismiss(); choice.act() }.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(choice.icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(choice.label, style = EnablitTypographyV2.titleMedium, color = ink)
                    if (choice.line != null) Text(choice.line, style = EnablitTypographyV2.bodySmall, color = c.text2)
                }
            }
        }
    }
}

/** How full something is. Unlike [GProgressBar] nothing is going on, so it is read as a picture. */
@Composable
fun GMeter(part: Float, description: String, modifier: Modifier = Modifier, fill: Color = GraphiteTheme.colors.text) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Box(modifier.fillMaxWidth().height(12.dp).clip(shape).background(c.surface2).border(GraphiteStroke.Emphasis, c.outline, shape).clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0.02f, 1f)).background(fill))
    }
}
