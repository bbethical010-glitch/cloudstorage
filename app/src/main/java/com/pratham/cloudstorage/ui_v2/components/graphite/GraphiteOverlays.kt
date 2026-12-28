package com.pratham.cloudstorage.ui_v2.components.graphite

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** 1 dp divider in the theme's divider colour. */
@Composable
fun GDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(GraphiteStroke.Hairline).background(GraphiteTheme.colors.divider))
}

/**
 * Confirmation dialog: big title, one-line description, actions below, on a 5 dp hard shadow. [destructive] uses the
 * error style for the confirm action (delete, revoke, remove link). Dismissing never confirms.
 */
@Composable
fun GDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    icon: ImageVector? = null,
    confirmLoading: Boolean = false,
    /** Off until the form inside is valid (the button says so instead of failing after a tap). */
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Dialog)
    Dialog(onDismissRequest = { if (!confirmLoading) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .hardShadow(c.hardShadow, GLift.Dialog, GraphiteRadius.Dialog)
                .clip(shape)
                .background(c.surface)
                .border(GraphiteStroke.Emphasis, c.outline, shape)
                .semantics { paneTitle = title }
        ) {
            // On a small phone with its keyboard open this part scrolls, and the buttons below stay in sight.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) GIconTile(icon, if (destructive) c.tintRed else c.tintBlue, size = 40.dp)
                    Text(title, style = EnablitTypographyV2.headlineSmall, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
                }
                Text(message, style = EnablitTypographyV2.bodyLarge, color = c.text2)
                content?.invoke(this)
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 17.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GButton(dismissLabel, onDismiss, style = GButtonStyle.Secondary, enabled = !confirmLoading)
                GButton(
                    confirmLabel, onConfirm,
                    style = if (destructive) GButtonStyle.Destructive else GButtonStyle.Primary,
                    icon = if (destructive) icon else null,
                    enabled = confirmEnabled,
                    loading = confirmLoading
                )
            }
        }
    }
}

data class GMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** Context menu. Destructive items are red and come last, after a divider. */
@Composable
fun GMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<GMenuItem>, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val (danger, normal) = items.partition { it.destructive }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier.background(c.surfaceRaised).border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(GraphiteRadius.Button))
    ) {
        @Composable
        fun item(it: GMenuItem) = DropdownMenuItem(
            text = { Text(it.label, style = EnablitTypographyV2.bodyMedium) },
            onClick = { onDismiss(); it.onClick() },
            enabled = it.enabled,
            leadingIcon = it.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
            colors = MenuDefaults.itemColors(
                textColor = if (it.destructive) c.error else c.text,
                leadingIconColor = if (it.destructive) c.error else c.text,
                disabledTextColor = c.textDisabled,
                disabledLeadingIconColor = c.textDisabled,
            ),
            modifier = Modifier.heightIn(min = 48.dp)
        )
        normal.forEach { item(it) }
        if (danger.isNotEmpty() && normal.isNotEmpty()) GDivider(Modifier.padding(vertical = 4.dp))
        danger.forEach { item(it) }
    }
}

enum class GToastKind { Success, Error, Info }

/** Notification card (used as the snackbar body). Announced politely; the tinted tile repeats the status in colour. */
@Composable
fun GToast(
    kind: GToastKind,
    title: String,
    /** What to report; null only when nothing went wrong, or when [onAction] leads to where it can be reported. */
    problem: AppProblem?,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    val (tint, icon) = when (kind) {
        GToastKind.Success -> c.tintGreen to Lucide.CircleCheck
        GToastKind.Error -> c.tintRed to Lucide.CircleX
        GToastKind.Info -> c.tintBlue to Lucide.Info
    }
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Card)
            .clip(shape)
            .background(c.surface)
            .border(GraphiteStroke.Emphasis, c.outline, shape)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GIconTile(icon, tint, size = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
                if (message != null) Text(message, style = EnablitTypographyV2.bodySmall, color = c.text2)
                if (problem != null) ReportProblemLink(problem)
            }
            if (actionLabel != null && onAction != null) GButton(actionLabel, onAction, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
        }
    }
}

/** Bottom sheet with an outlined edge, 12 dp top corners and a drag handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GBottomSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = GraphiteTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surfaceRaised,
        contentColor = c.text,
        scrimColor = c.overlay,
        shape = RoundedCornerShape(topStart = GraphiteRadius.Sheet, topEnd = GraphiteRadius.Sheet),
        dragHandle = {
            Box(
                Modifier.fillMaxWidth().height(24.dp).drawBehind {
                    // The sheet offers no border of its own. This one starts at the handle and runs past the bottom,
                    // where the sheet's shape cuts it, so only the top and sides show.
                    val w = GraphiteStroke.Emphasis.toPx()
                    drawRoundRect(
                        c.outline, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height * 400),
                        cornerRadius = CornerRadius(GraphiteRadius.Sheet.toPx() - w / 2), style = Stroke(w)
                    )
                },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(width = 40.dp, height = 4.dp).clip(CircleShape).background(c.outline)) }
        }
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) Text(title, style = EnablitTypographyV2.titleLarge, color = c.text, modifier = Modifier.semantics { heading() })
            content()
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Coach mark for the mission tour (P3). Points at real UI (positioning is the caller's job); always offers
 * "Skip tour" so it never traps the user.
 */
@Composable
fun GCoachMark(
    title: String,
    message: String,
    step: Int,
    total: Int,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    nextLabel: String = if (step >= total) "Done" else "Next",
    stepLabel: String = "Step $step of $total",
    skipLabel: String = "Skip tour",
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Dialog)
    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Dialog)
            .clip(shape)
            .background(c.secondary)
            .border(GraphiteStroke.Emphasis, c.outline, shape)
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stepLabel, style = EnablitTypographyV2.labelSmall, color = c.onSecondary)
        Text(title, style = EnablitTypographyV2.titleMedium, color = c.onSecondary, modifier = Modifier.semantics { heading() })
        Text(message, style = EnablitTypographyV2.bodyMedium, color = c.onSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(GraphiteRadius.Button))
                    .clickable(role = Role.Button, onClick = onSkip).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) { Text(skipLabel, style = EnablitTypographyV2.labelLarge, color = c.onSecondary) }
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(GraphiteRadius.Button)).background(c.surface)
                    .border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(GraphiteRadius.Button))
                    .clickable(role = Role.Button, onClick = onNext).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) { Text(nextLabel, style = EnablitTypographyV2.labelLarge, color = c.text) }
        }
    }
}

internal const val NAV_LABEL_MAX_FONT_SCALE = 1.2f

data class GNavItem<T>(val key: T, val label: String, val icon: ImageVector, val badgeCount: Int = 0)

/**
 * Bottom navigation: a bar with an outlined top edge; the active tab is an outlined mustard block. Each tab is
 * 56 dp tall with its label always visible.
 */
@Composable
fun <T> GNavBar(items: List<GNavItem<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, /** For the tab with this number. */ each: (Int) -> Modifier = { Modifier }) {
    val c = GraphiteTheme.colors
    val tabShape = RoundedCornerShape(GraphiteRadius.Button)
    Column(modifier.fillMaxWidth().background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(GraphiteStroke.Emphasis).background(c.outline))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items.forEachIndexed { n, item ->
                val isSelected = item.key == selected
                val ink = if (isSelected) c.onSecondary else c.text
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(each(n))
                        .heightIn(min = 56.dp)
                        .clip(tabShape)
                        .then(if (isSelected) Modifier.background(c.secondary).border(GraphiteStroke.Emphasis, c.outline, tabShape) else Modifier)
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(item.key) }
                        .semantics { if (item.badgeCount > 0) stateDescription = "${item.badgeCount} active" }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Icon(item.icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                        if (item.badgeCount > 0) {
                            // Outlined, so the red dot stays visible on the mustard tab too.
                            Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp).size(10.dp).clip(CircleShape).background(c.primary).border(1.5.dp, ink, CircleShape))
                        }
                    }
                    // Five labels share a 360 dp bar: past 1.2x text they would be cut mid-word, so the label stops
                    // growing there (the icon and TalkBack still name the tab; the rest of the app scales fully).
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(NAV_LABEL_MAX_FONT_SCALE))) {
                        Text(
                            item.label,
                            style = EnablitTypographyV2.labelMedium,
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
