package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.desktop.drives.SmallPictures
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf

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
    Field(null, view.words, acts::search, Modifier.fillMaxWidth(), hint = "Search your files", size = 15.5f, icon = Lucide.Search, pad = PaddingValues(14.dp, 11.dp)) {
        if (view.words.isNotEmpty()) Btn("Clear", { acts.search("") }, kind = BtnKind.LINK, size = 14.5f, pad = PaddingValues(4.dp, 0.dp))
    }
    val shown = view.files
    if (view.choosing) ChosenBar(view, acts, listing?.files.orEmpty().filter { !it.gone }) { files ->
        Btn("Move", { acts.ask(Ask.Move(files)) }, icon = Lucide.FolderInput, enabled = files.isNotEmpty())
        Btn("Move to Bin", { if (files.size == 1) acts.toBin(files) else acts.ask(Ask.ToBin(files)) }, icon = Lucide.Trash2, enabled = files.isNotEmpty())
    } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Segments(Kind.entries.map { it.says }, view.kind.ordinal) { acts.filter(Kind.entries[it]) }
        Gap(); ListTools(view, acts, sorts = !view.kind.ordered)
    }
    if (shown is Loaded.Failed) { CouldNotShow("Your files didn’t come up", shown.problem, acts, acts::reload); return@PageBody }
    if (listing == null) { AMoment(); return@PageBody }
    if (listing.files.isEmpty()) {
        if (view.words.isBlank() && view.kind == Kind.FAVORITES) Nothing(Lucide.Star, "No favorites yet", "Open the menu of a file or folder and choose “Add to Favorites”. You find it here then, and in your browser.")
        else Nothing(Lucide.Search, "Nothing found", if (view.words.isBlank()) "There are none on your drive." else "Try fewer letters, or another word.")
        return@PageBody
    }
    // Back to the top in another folder.
    key(view.folder, view.kind, view.order) {
        FileList(listing.files, view, acts, null, { view.counts(it.path)?.let(Words::files) }, { acts.openFolder(it.path) }, { acts.ask(Ask.FileMenu(it)) }, { file ->
            val from = LocalCloud.parentOf(file.path)
            listOfNotNull(Words.size(file.size), Words.day(file.changedAt), if (looking && from.isNotEmpty()) "in $from" else null).joinToString(" · ")
        }, { file ->
            if (file.gone) Btn("Remove", { acts.favorite(file, false) })
            else {
                if (file.path in view.favorites) Ic(Lucide.Star, 17.dp, c.text2)
                Btn("Share", { acts.ask(Ask.ShareFile(file)) }, icon = Lucide.Link)
            }
        }) {
            if (listing.total > listing.files.size) wide("more") {
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Say("The first ${listing.files.size} of ${String.format(java.util.Locale.US, "%,d", listing.total)}", 14.5f)
                    if (listing.files.size < 500) Btn("Show more", acts::more) else Say("Search to find the others.", 14.5f)
                }
            }
        }
    }
}

private fun sortedBy(order: ListOrder) = when (order) { ListOrder.NAME -> "By name"; ListOrder.NEWEST -> "Newest first"; ListOrder.LARGEST -> "Largest first" }

/** In which order, as rows or as pictures, and choosing several. The same here and on other devices. */
@Composable
internal fun RowScope.ListTools(view: View, acts: Acts, sorts: Boolean = true) {
    if (sorts) Btn(sortedBy(view.order), { acts.ask(Ask.Sort) }, icon = Lucide.ArrowDownUp)
    IconBtn(if (view.asPictures) Lucide.List else Lucide.LayoutGrid, if (view.asPictures) "Show as a list" else "Show as pictures", { acts.showPictures(!view.asPictures) })
    IconBtn(Lucide.ListChecks, "Choose several", { acts.choosing(true) })
}

/** While several files are chosen: how many, and what can be done with them. */
@Composable
internal fun ChosenBar(view: View, acts: Acts, all: List<CloudFile>, does: @Composable RowScope.(List<CloudFile>) -> Unit) {
    val chosen = view.chosen
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Head(if (chosen.isEmpty()) "Click what you want to choose" else "${chosen.size} chosen", 17f, Modifier.weight(1f), maxLines = 1)
        if (chosen.size < all.size) Btn("Choose all", { acts.chooseAll(all) }, kind = BtnKind.LINK)
        does(chosen)
        Btn("Done", { acts.choosing(false) })
    }
}

/** Folders, then files as rows or as pictures. With Ctrl or Command held, a click chooses. [device]: null is this computer. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ColumnScope.FileList(all: List<CloudFile>, view: View, acts: Acts, device: DeviceCard?, inFolder: (CloudFile) -> String?, openFolder: (CloudFile) -> Unit, menu: (CloudFile) -> Unit,
                                  line: (CloudFile) -> String, end: @Composable RowScope.(CloudFile) -> Unit, after: LazyGridScope.() -> Unit = {}) {
    val c = GraphiteTheme.colors
    val (folders, files) = remember(all) { all.partition { it.isFolder } }
    val state = rememberLazyGridState(); val keys = LocalWindowInfo.current
    fun press(file: CloudFile, go: () -> Unit) { if (file.gone) return; if (view.choosing || keys.keyboardModifiers.let { it.isCtrlPressed || it.isMetaPressed }) acts.choose(file) else go() }
    fun mark(file: CloudFile): Boolean? = if (view.choosing) view.chosen.any { it.path == file.path } else null
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), state, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(folders, { _, folder -> "folder:${folder.path}" }) { n, folder ->
                FolderCard(folder.name, inFolder(folder), c.tint(n), Modifier.padding(top = 2.dp, bottom = if (n / 4 == (folders.size - 1) / 4) 18.dp else 9.dp), chosen = mark(folder)) { press(folder) { openFolder(folder) } }
            }
            if (view.asPictures) items(files, { it.path }) { file -> PictureCard(file, device, acts, mark(file), line(file), { press(file) { acts.open(file, all, device) } }) { menu(file) } }
            else files.forEachIndexed { n, file -> wide(file.path) { Slice(n == 0, n == files.lastIndex) {
                ListRow(57.dp, selected = mark(file) == true, onClick = if (file.gone) null else ({ press(file) { acts.open(file, all, device) } })) {
                    mark(file)?.let { Mark(it) }
                    SmallTile(file, device, acts); TwoLines(file.name, if (file.gone) "Not on your drive any more" else line(file))
                    if (!view.choosing) { end(file); if (!file.gone) IconBtn(Lucide.EllipsisVertical, "More for ${file.name}", { menu(file) }) }
                }
            } } }
            after()
        }
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().offset(16.dp))
    }
}

/** The photo itself, small; null while it isn't there, and for everything that has none. */
@Composable
private fun small(file: CloudFile, device: DeviceCard?, acts: Acts): ImageBitmap? {
    val may = !file.isFolder && !file.gone && if (device == null) SmallPictures.can(file.name) else fileTypeClassOf(false, null, file.name) in setOf(FileTypeClass.IMAGE, FileTypeClass.VIDEO, FileTypeClass.PDF, FileTypeClass.AUDIO)
    if (!may) return null
    val got by produceState<ImageBitmap?>(null, file.path, file.size, file.changedAt, device?.id) { value = acts.small(file, device) }
    return got
}

/** The top of a page says what it is; of everything else the middle does. */
private fun coverPart(file: CloudFile) = if (fileTypeClassOf(false, null, file.name) == FileTypeClass.PDF) Alignment.TopCenter else Alignment.Center

@Composable
private fun SmallTile(file: CloudFile, device: DeviceCard?, acts: Acts) {
    val picture = small(file, device, acts); val shape = RoundedCornerShape(6.dp)
    if (picture == null) FileTile(file.name, false) else Image(picture, null, Modifier.size(42.dp).clip(shape).border(outlined(), shape), alignment = coverPart(file), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
}

@Composable
private fun PictureCard(file: CloudFile, device: DeviceCard?, acts: Acts, chosen: Boolean?, line: String, open: () -> Unit, menu: () -> Unit) {
    val c = GraphiteTheme.colors; val shape = RoundedCornerShape(8.dp)
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState(); val picture = small(file, device, acts)
    Column(Modifier.padding(bottom = 14.dp).focusLine(source, 8.dp).clip(shape).background(if (chosen == true) c.tintMustard else if (hover) c.surface2 else c.surface).border(outlined(), shape).press(source, enabled = !file.gone, onClick = open)) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3).padding(start = Line, top = Line, end = Line).background(c.surface2), Alignment.Center) {
            if (picture != null) Image(picture, null, Modifier.fillMaxSize(), alignment = coverPart(file), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium) else FileTile(file.name, false, 56.dp)
            if (chosen != null) Box(Modifier.align(Alignment.TopStart).padding(9.dp)) { Mark(chosen) }
        }
        Box(Modifier.fillMaxWidth().height(Line).background(c.outline))
        Row(Modifier.padding(12.dp, 8.dp, 6.dp, 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            TwoLines(file.name, if (file.gone) "Not here any more" else line.substringBefore(" · in "), 15f)
            if (chosen == null) { val dots = remember { MutableInteractionSource() }
                Box(Modifier.focusLine(dots, 6.dp).press(dots, onClick = menu).semantics { contentDescription = "More for ${file.name}" }.padding(6.dp)) { Ic(Lucide.EllipsisVertical, 18.dp) } }
        }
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

/** The files here come from this computer's own cloud, which is off. */
@Composable
private fun ColumnScope.Off(view: View, acts: Acts) { val look = lookOf(view.stage, view); val rests = view.stage == Stage.Ready || view.stage == Stage.Resting
    Big(if (view.stage.problem == null) Lucide.Folder else Lucide.CloudOff, if (view.stage.problem == null) GraphiteTheme.colors.tintMustard else GraphiteTheme.colors.tintRed,
        if (rests) "Your cloud is off" else look.title, if (rests) "Turn it on to see your files here, and to open them from anywhere." else look.line) { WhileOff(view, acts, drive = true, centered = true) } }

@Composable
private fun ColumnScope.Gone(view: View, acts: Acts) = if (view.face == Face.OFF) Off(view, acts) else if (view.face == Face.REMOVED || view.face == Face.ALMOST_REMOVED)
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
