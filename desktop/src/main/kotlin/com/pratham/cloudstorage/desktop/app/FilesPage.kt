package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** One row of a long outlined list that is only made while it is on screen. */
@Composable
internal fun Slice(first: Boolean, last: Boolean, content: @Composable () -> Unit) {
    val c = GraphiteTheme.colors
    val r = 8.dp
    val shape = RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(c.surface).drawWithContent {
        drawContent()
        val w = Line.toPx(); val round = r.toPx()
        // A frame that is higher than the row where the list goes on; only the row's part of it shows.
        val top = if (first) w / 2 else -round * 2; val bottom = if (last) size.height - w / 2 else size.height + round * 2
        clipRect { drawRoundRect(c.outline, Offset(w / 2, top), Size(size.width - w, bottom - top), CornerRadius(round - w / 2), Stroke(w)) }
        if (!last) drawLine(c.divider, Offset(w, size.height - .5.dp.toPx()), Offset(size.width - w, size.height - .5.dp.toPx()), 1.dp.toPx())
    }) { content() }
}

internal fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
fun FilesPage(view: View, acts: Acts) = if (view.far.device != null) DevicePage(view, acts) else PageBody(scroll = false) {
    val c = GraphiteTheme.colors
    val here = view.face.driveHere
    val inside = view.folder.isNotEmpty()
    val name = view.folder.substringAfterLast('/')
    val listing = view.files.orNull
    val looking = view.words.isNotBlank() || view.kind != Kind.ALL
    PageHead(if (inside) name else "Files", when {
        !here -> "On ${view.drive.name}"
        inside -> listOfNotNull(view.counts(view.folder)?.let(Words::files), "in " + LocalCloud.parentOf(view.folder).ifEmpty { "Files" }.replace("/", " / ")).joinToString(" · ")
        else -> "Drop files anywhere here to add them."
    }, if (inside && here) ({ acts.openFolder(LocalCloud.parentOf(view.folder)) }) else null) {
        if (view.far.devices.isEmpty() && !inside) Btn("Open another device", { acts.ask(FarAsk.Add) }, icon = Lucide.Laptop)
        if (here) {
            if (!inside) Btn("Bin", { acts.go(Page.BIN) }, icon = Lucide.Trash2)
            Btn("New folder", { acts.ask(Ask.NewFolder) }, icon = Lucide.FolderPlus)
            Btn("Add files", acts::pickFiles, kind = BtnKind.PRIMARY, icon = Lucide.Plus)
            if (inside) IconBtn(Lucide.EllipsisVertical, "More for $name", { acts.ask(Ask.FileMenu(CloudFile(name, view.folder, true, 0, 0))) })
        }
    }
    if (!inside && view.far.devices.isNotEmpty()) Places(view, acts)
    if (!here) { Gone(view, acts); return@PageBody }
    if (listing != null && listing.files.isEmpty() && !looking) { EmptyFolder(inside, acts); return@PageBody }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Field(null, view.words, acts::search, Modifier.weight(1f), hint = "Search your files", size = 15.5f, icon = Lucide.Search, pad = PaddingValues(14.dp, 11.dp)) {
            if (view.words.isNotEmpty()) Btn("Clear", { acts.search("") }, kind = BtnKind.LINK, size = 14.5f, pad = PaddingValues(4.dp, 0.dp))
        }
        Segments(listOf("All", "Photos", "Documents"), view.kind.ordinal) { acts.filter(Kind.entries[it]) }
    }
    val shown = view.files
    if (shown is Loaded.Failed) { CouldNotShow("Your files didn’t come up", shown.problem, acts, acts::reload); return@PageBody }
    if (listing == null) { AMoment(); return@PageBody }
    if (listing.files.isEmpty()) { Nothing(Lucide.Search, "Nothing found", if (view.words.isBlank()) "There are none on your drive." else "Try fewer letters, or another word."); return@PageBody }
    val (folders, files) = listing.files.partition { it.isFolder }
    // Back to the top in another folder.
    key(view.folder, view.kind) {
        val state = rememberLazyGridState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), state, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                itemsIndexed(folders, { _, folder -> folder.path }) { n, folder ->
                    FolderCard(folder.name, view.counts(folder.path)?.let(Words::files), c.tint(n), Modifier.padding(top = 2.dp, bottom = if (n / 4 == (folders.size - 1) / 4) 18.dp else 9.dp)) { acts.openFolder(folder.path) }
                }
                files.forEachIndexed { n, file ->
                    wide(file.path) { Slice(n == 0, n == files.lastIndex) { FileRow(file, looking, acts) } }
                }
                if (listing.total > listing.files.size) wide("more") {
                    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Say("The first ${listing.files.size} of ${String.format(java.util.Locale.US, "%,d", listing.total)}", 14.5f)
                        if (listing.files.size < 500) Btn("Show more", acts::more) else Say("Search to find the others.", 14.5f)
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().offset(16.dp))
        }
    }
}

@Composable
private fun FileRow(file: CloudFile, found: Boolean, acts: Acts) {
    val from = LocalCloud.parentOf(file.path)
    val says = listOfNotNull(Words.size(file.size), Words.day(file.changedAt), if (found && from.isNotEmpty()) "in $from" else null).joinToString(" · ")
    ListRow(57.dp, onClick = { acts.openFile(file) }) {
        FileTile(file.name, false); TwoLines(file.name, says)
        Btn("Share", { acts.ask(Ask.ShareFile(file)) }, icon = Lucide.Link)
        IconBtn(Lucide.EllipsisVertical, "More for ${file.name}", { acts.ask(Ask.FileMenu(file)) })
    }
}

@Composable
private fun ColumnScope.Big(icon: androidx.compose.ui.graphics.vector.ImageVector, fill: Color, title: String, line: String, acts: @Composable () -> Unit) = Dashed(Modifier.fillMaxWidth().weight(1f)) {
    Column(Modifier.align(Alignment.Center).padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Tile(icon, fill, 76.dp); Head(title, 27f, weight = FontWeight.Bold, align = TextAlign.Center); Say(line, 16f, Modifier.widthIn(max = 430.dp), align = TextAlign.Center); acts()
    }
}

@Composable
private fun ColumnScope.EmptyFolder(inside: Boolean, acts: Acts) =
    Big(Lucide.ArrowUp, GraphiteTheme.colors.tintMustard, if (inside) "Nothing in here yet" else "Your drive is empty", "Drop files here, or add them from your phone. They’re saved on your drive.") { Btn("Add files", acts::pickFiles, kind = BtnKind.PRIMARY, icon = Lucide.Plus) }

@Composable
private fun ColumnScope.Gone(view: View, acts: Acts) = if (view.face == Face.REMOVED || view.face == Face.ALMOST_REMOVED)
    Big(Lucide.HardDrive, GraphiteTheme.colors.tintMustard, "You removed ${view.drive.name}", "Your files are safe on it. Plug it in again and they show up here.") { Btn("Use another drive", { acts.ask(Ask.AnotherDrive) }) }
else Big(Lucide.HardDrive, GraphiteTheme.colors.tintRed, "Can’t open your drive right now",
    "That doesn’t mean it’s empty. " + when (view.face) { Face.NOT_ALLOWED -> "Your computer isn’t letting Enablit use it."; Face.FOLDER_GONE -> "Put the folder back and your files show up here."; else -> "Plug it back in and your files show up here." }) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (view.face == Face.NOT_ALLOWED) Btn("Open settings", acts::allowInSystem) else Btn("Use another drive", { acts.ask(Ask.AnotherDrive) })
        ReportLink(acts, AppProblem("The files can't be shown", "FILES_${view.face}", screen = "files"))
    }
}

@Composable
fun Nothing(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String) = Dashed(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(24.dp, 22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { Tile(icon, GraphiteTheme.colors.surface2); Column { Head(title, 19f); Say(line, 14.5f) } }
}

@Composable
fun BinPage(view: View, acts: Acts) = PageBody {
    val here = view.face.driveHere; val bin = view.bin
    val items = bin.orNull.orEmpty()
    PageHead("Bin", "Deleted files wait here for 30 days, then they’re gone for good.", { acts.go(Page.FILES) }) {
        if (here && items.isNotEmpty()) Btn("Empty the Bin", { acts.ask(Ask.EmptyBin(items.size)) })
    }
    when {
        !here -> Gone(view, acts)
        bin is Loaded.Failed -> CouldNotShow("The Bin didn’t come up", bin.problem, acts) { acts.go(Page.BIN) }
        bin is Loaded.Loading -> AMoment()
        items.isEmpty() -> Nothing(Lucide.Trash2, "Nothing in the Bin", "Files you delete show up here, so you can put them back.")
        else -> Rows(items.map { item -> { ListRow {
            FileTile(item.name, item.isFolder); TwoLines(item.name, "From ${item.from.ifEmpty { "Files" }} · ${Words.until(item.expiresAt)}"); Btn("Put back", { acts.putBack(item) })
        } } })
    }
}
