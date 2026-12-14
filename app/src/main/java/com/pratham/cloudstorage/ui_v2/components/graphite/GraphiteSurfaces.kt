package com.pratham.cloudstorage.ui_v2.components.graphite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType
import com.pratham.cloudstorage.ui_v2.theme.fileTypeColor

/** Graphite card: theme surface, 1 dp border, 6 dp radius, no shadow. Selected cards use the primary tint. */
@Composable
fun GCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    contentPadding: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.primarySubtle else c.surface)
            .border(if (selected) GraphiteStroke.Emphasis else GraphiteStroke.Hairline, if (selected) c.primary else c.border, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .semantics { if (onClick != null) this.selected = selected }
            .padding(contentPadding),
        content = content
    )
}

/** Section title for a group of rows or cards. Sentence case; announced as a heading. */
@Composable
fun GSectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = EnablitTypographyV2.titleMedium,
            color = GraphiteTheme.colors.text,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        trailing?.invoke()
    }
}

/** Small tinted square holding a file-type icon. File type shows only here, never as a row colour. */
@Composable
fun GFileTypeIcon(type: FileTypeClass, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val c = GraphiteTheme.colors
    val tint = c.fileTypeColor(type)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(GraphiteRadius.Button))
            .background(tint.copy(alpha = if (c.isDark) 0.16f else 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(fileTypeIcon(type), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

fun fileTypeIcon(type: FileTypeClass): ImageVector = when (type) {
    FileTypeClass.FOLDER -> Lucide.Folder
    FileTypeClass.PDF -> Lucide.FileText
    FileTypeClass.IMAGE -> Lucide.Image
    FileTypeClass.VIDEO -> Lucide.Film
    FileTypeClass.AUDIO -> Lucide.AudioLines
    FileTypeClass.ARCHIVE -> Lucide.FileArchive
    FileTypeClass.DOCUMENT -> Lucide.FileType
    FileTypeClass.CODE -> Lucide.FileCode
    FileTypeClass.OTHER -> Lucide.File
}

/**
 * File row: type icon, name (truncated, full name read by TalkBack), mono size and date, optional shared badge
 * and a "More" button. Neutral background; selection uses the primary tint and a left bar.
 */
@Composable
fun GFileRow(
    name: String,
    type: FileTypeClass,
    sizeText: String,
    modifiedText: String,
    modifier: Modifier = Modifier,
    shared: Boolean = false,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    onToggleSelected: ((Boolean) -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (selected) c.primarySubtle else c.surface)
            .then(
                when {
                    onToggleSelected != null -> Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = onToggleSelected)
                    onClick != null -> Modifier.clickable(role = Role.Button, onClickLabel = "Open", onClick = onClick)
                    else -> Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).heightIn(min = 56.dp).background(if (selected) c.primary else c.surface.copy(alpha = 0f)))
        Row(
            Modifier.weight(1f).padding(start = 9.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GFileTypeIcon(type)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = EnablitTypographyV2.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$sizeText · $modifiedText", style = GraphiteType.technical, color = c.text2, maxLines = 1)
            }
            if (shared) GStatusBadge(GStatus.Shared)
        }
        if (onMore != null) GIconButton(Lucide.EllipsisVertical, contentDescription = "More for $name", onClick = onMore)
    }
}

/** Folder card: mustard folder icon on a neutral surface; selected uses the primary tint. */
@Composable
fun GFolderCard(
    name: String,
    meta: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val c = GraphiteTheme.colors
    GCard(modifier = modifier, selected = selected, onClick = onClick, onClickLabel = "Open folder", contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Lucide.Folder, contentDescription = null, tint = c.folderInk, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = EnablitTypographyV2.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = GraphiteType.technical, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Empty state: one icon, a title, one line, then at most one main and one secondary action. */
@Composable
fun GEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface2), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = c.text2, modifier = Modifier.size(28.dp))
        }
        Text(title, style = EnablitTypographyV2.titleMedium, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(message, style = EnablitTypographyV2.bodyMedium, color = c.text2, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            GButton(actionLabel, onAction, style = GButtonStyle.Primary, modifier = Modifier.padding(top = 8.dp))
        }
        if (secondaryLabel != null && onSecondary != null) {
            GButton(secondaryLabel, onSecondary, style = GButtonStyle.Tertiary)
        }
    }
}
