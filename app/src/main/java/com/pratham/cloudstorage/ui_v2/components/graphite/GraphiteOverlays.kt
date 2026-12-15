package com.pratham.cloudstorage.ui_v2.components.graphite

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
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
 * Confirmation dialog: clear title and one-line description, actions separated below. [destructive] uses the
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
                .shadow(16.dp, shape, ambientColor = c.scrimShadow, spotColor = c.scrimShadow)
                .clip(shape)
                .background(c.surfaceRaised)
                .border(GraphiteStroke.Hairline, c.border, shape)
                .semantics { paneTitle = title }
        ) {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(if (destructive) c.errorBg else c.surface2),
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, contentDescription = null, tint = if (destructive) c.error else c.text, modifier = Modifier.size(18.dp)) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
                    Text(message, style = EnablitTypographyV2.bodyMedium, color = c.text2)
                    content?.invoke(this)
                }
            }
            GDivider()
            Row(
                Modifier.fillMaxWidth().background(c.surface2).padding(horizontal = 16.dp, vertical = 8.dp),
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
        modifier = modifier.background(c.surfaceRaised).border(GraphiteStroke.Hairline, c.border, RoundedCornerShape(GraphiteRadius.Card))
    ) {
        @Composable
        fun item(it: GMenuItem) = DropdownMenuItem(
            text = { Text(it.label, style = EnablitTypographyV2.bodyMedium) },
            onClick = { onDismiss(); it.onClick() },
            enabled = it.enabled,
            leadingIcon = it.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
            colors = MenuDefaults.itemColors(
                textColor = if (it.destructive) c.error else c.text,
                leadingIconColor = if (it.destructive) c.error else c.text2,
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

/** Notification card (used as the snackbar body). Announced politely; the left bar repeats the status in colour. */
@Composable
fun GToast(
    kind: GToastKind,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    val (accent, icon) = when (kind) {
        GToastKind.Success -> c.success to Lucide.CircleCheck
        GToastKind.Error -> c.error to Lucide.CircleX
        GToastKind.Info -> c.info to Lucide.Info
    }
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp, shape, ambientColor = c.scrimShadow, spotColor = c.scrimShadow)
            .clip(shape)
            .background(c.surfaceRaised)
            .border(GraphiteStroke.Hairline, c.border, shape)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).heightIn(min = 56.dp).background(accent))
        Row(
            Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
                if (message != null) Text(message, style = EnablitTypographyV2.bodySmall, color = c.text2)
            }
            if (actionLabel != null && onAction != null) GButton(actionLabel, onAction, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
        }
    }
}

/** Bottom sheet with the Graphite surface, 12 dp top corners and a drag handle. */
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
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(c.borderStrong))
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
            .shadow(12.dp, shape, ambientColor = c.scrimShadow, spotColor = c.scrimShadow)
            .clip(shape)
            .background(c.text)
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stepLabel, style = EnablitTypographyV2.labelSmall, color = c.bg.copy(alpha = 0.8f))
        Text(title, style = EnablitTypographyV2.titleMedium, color = c.bg, modifier = Modifier.semantics { heading() })
        Text(message, style = EnablitTypographyV2.bodyMedium, color = c.bg)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(GraphiteRadius.Button))
                    .clickable(role = Role.Button, onClick = onSkip).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) { Text(skipLabel, style = EnablitTypographyV2.labelLarge, color = c.bg) }
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(GraphiteRadius.Button)).background(c.bg)
                    .clickable(role = Role.Button, onClick = onNext).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) { Text(nextLabel, style = EnablitTypographyV2.labelLarge, color = c.text) }
        }
    }
}

internal const val NAV_LABEL_MAX_FONT_SCALE = 1.2f

data class GNavItem<T>(val key: T, val label: String, val icon: ImageVector, val badgeCount: Int = 0)

/**
 * Bottom navigation: neutral bar, the active item in the primary tint (spec: restrained primary for active
 * navigation). Each item is a 48 dp tab with its label always visible.
 */
@Composable
fun <T> GNavBar(items: List<GNavItem<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    Column(modifier.fillMaxWidth().background(c.surface)) {
        GDivider()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            items.forEach { item ->
                val isSelected = item.key == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(GraphiteRadius.Card))
                        .selectable(selected = isSelected, role = Role.Tab) { onSelect(item.key) }
                        .semantics { if (item.badgeCount > 0) stateDescription = "${item.badgeCount} active" }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(GraphiteRadius.Card))
                            .background(if (isSelected) c.primarySubtle else c.surface)
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(item.icon, contentDescription = null, tint = if (isSelected) c.primaryText else c.text2, modifier = Modifier.size(22.dp))
                        if (item.badgeCount > 0) {
                            Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(c.primary))
                        }
                    }
                    // Five labels share a 360 dp bar: past 1.2x text they would be cut mid-word, so the label stops
                    // growing there (the icon and TalkBack still name the tab; the rest of the app scales fully).
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(NAV_LABEL_MAX_FONT_SCALE))) {
                        Text(
                            item.label,
                            style = EnablitTypographyV2.labelSmall,
                            color = if (isSelected) c.primaryText else c.text2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
