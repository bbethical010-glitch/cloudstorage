package com.pratham.cloudstorage.ui_v2.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import kotlinx.coroutines.delay
import com.pratham.cloudstorage.ui_v2.components.screenFadeThrough
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesErrorKind
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.VaultPathPolicy
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GFolderCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenu
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenuItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.graphite.folderTint
import com.pratham.cloudstorage.ui_v2.components.graphite.listCardSegment
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import java.util.Calendar
import java.util.Locale

/** Type filter (approved mockup T4: All, Photos, Documents). Photos holds videos too, like a camera roll. */
enum class FilesFilter(val label: String) { All("All"), Photos("Photos"), Documents("Documents") }

/** Folders always stay visible so people can still move around while filtering. */
internal fun FilesFilter.accepts(doc: NativeDocument): Boolean {
    if (this == FilesFilter.All || doc.directory) return true
    val type = fileTypeClassOf(false, doc.mimeType, doc.name)
    return when (this) {
        FilesFilter.All -> true
        FilesFilter.Photos -> type == FileTypeClass.IMAGE || type == FileTypeClass.VIDEO
        FilesFilter.Documents -> type == FileTypeClass.PDF || type == FileTypeClass.DOCUMENT
    }
}

/** "Today", "Yesterday" or a short date: people read days, not timestamps. */
internal fun friendlyDay(modified: Long?, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
    if (modified == null || modified <= 0) return "Date unknown"
    val then = Calendar.getInstance().apply { timeInMillis = modified }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val yesterday = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(other: Calendar) = get(Calendar.YEAR) == other.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
    return when {
        then.sameDay(today) -> "Today"
        then.sameDay(yesterday) -> "Yesterday"
        else -> {
            val month = then.getDisplayName(Calendar.MONTH, Calendar.SHORT, locale).orEmpty()
            val day = then.get(Calendar.DAY_OF_MONTH)
            if (then.get(Calendar.YEAR) == today.get(Calendar.YEAR)) "$day $month" else "$day $month ${then.get(Calendar.YEAR)}"
        }
    }
}

/** Plain words for each reason the folder can't be listed (P1/P5). The raw message stays under details. */
internal data class FilesProblem(val title: String, val why: String, val fix: String?)

internal fun filesProblem(kind: NativeFilesErrorKind?): FilesProblem = when (kind) {
    NativeFilesErrorKind.NO_STORAGE_SELECTED -> FilesProblem("No folder chosen yet", "Choose where your files live.", "Choose folder")
    NativeFilesErrorKind.OWNER_NOT_READY -> FilesProblem("Finish setting up first", "Set your name and password, then your files show up here.", null)
    NativeFilesErrorKind.ACCESS_REVOKED -> AndroidErrorKind.STORAGE_ACCESS_LOST.problem().let { FilesProblem(it.title, it.why, "Choose folder again") }
    NativeFilesErrorKind.PROVIDER_UNAVAILABLE -> FilesProblem("Can't open your folder right now", "Your storage isn't answering. That doesn't mean the folder is empty. A USB drive may be busy or unplugged. Try again in a moment.", "Try again")
    NativeFilesErrorKind.STALE_CONTEXT -> FilesProblem("This folder changed", "Something moved while you were looking. Refresh to see the latest.", "Refresh")
    NativeFilesErrorKind.OPERATION_FAILED, null -> FilesProblem("That didn't work", "Try again. If it keeps happening, copy the details for support.", "Try again")
}

/**
 * Files (G3f, approved mockup T4). Same parameters and callbacks as before: a file tap opens the file, a folder
 * tap opens the folder, rename and delete live in each row's "More" menu, and the system back button goes up.
 */
@Composable
fun FilesScreenV2(
    state: NativeFilesState,
    folderUri: Uri?,
    onNavigate: (CanonicalStoragePath) -> Unit,
    onRefresh: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (NativeDocument, String) -> Unit,
    onDelete: (NativeDocument) -> Unit,
    onOpen: (NativeFileEntry) -> Unit,
    onSelectStorageFolder: () -> Unit,
    onUploadFile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = GraphiteTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(FilesFilter.All) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var deleteTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val reduceMotion = rememberReduceMotion()
    val atRoot = state.path.relative.isBlank()
    val parent = CanonicalStoragePath.parse(state.path.relative.substringBeforeLast('/', ""))

    BackHandler(enabled = !atRoot) { onNavigate(parent) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!atRoot) GIconButton(Lucide.ArrowLeft, "Go up a folder", { onNavigate(parent) })
            Column(Modifier.weight(1f)) {
                Text(
                    if (atRoot) "Files" else state.path.segments.last(),
                    style = if (atRoot) EnablitTypographyV2.headlineLarge else EnablitTypographyV2.headlineSmall,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (!atRoot) {
                    Text(
                        (listOf("Files") + state.path.segments.dropLast(1)).joinToString(" / "),
                        style = EnablitTypographyV2.bodySmall,
                        color = c.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            GIconButton(Lucide.FolderPlus, "New folder", { showCreateFolder = true }, outlined = true)
            GIconButton(Lucide.Camera, "Scan a page into this folder", onUploadFile, outlined = true)
            GIconButton(Lucide.RefreshCw, "Refresh", onRefresh, outlined = true)
        }

        GTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = "Search this folder",
            showLabel = false,
            leadingIcon = Lucide.Search,
            trailing = if (searchQuery.isNotEmpty()) ({ GIconButton(Lucide.X, "Clear search", { searchQuery = "" }) }) else null
        )
        GSegmented(FilesFilter.entries.map { it to it.label }, filter, { filter = it })

        // Opening a folder fades through to it (ScreenMotion), as moving between screens does. Each side of the
        // fade draws its own snapshot, so the folder being left never redraws with the next one's half-loaded state;
        // and a quick load shows no loading frame, so the old folder stays until the new one is ready.
        val phase = when { folderUri == null -> 0; state.error != null -> 1; state.loading -> 2; else -> 3 }
        var slowLoad by remember { mutableStateOf(false) }
        LaunchedEffect(state.loading, state.path) {
            slowLoad = false
            if (state.loading) { delay(SLOW_FOLDER_LOAD_MS); slowLoad = true }
        }
        // The last view worth showing: a plain cache (not state); recomposition comes from the file state and slowLoad.
        val settled = remember { arrayOfNulls<FolderView>(1) }
        if (settled[0] == null || phase != 2 || slowLoad) {
            settled[0] = FolderView(state.path.relative, phase, state.folder, state.error, state.errorKind)
        }
        AnimatedContent(
            targetState = settled[0]!!,
            transitionSpec = { screenFadeThrough(reduceMotion) },
            contentKey = { it.path to it.phase },
            modifier = Modifier.fillMaxSize(),
            label = "folder",
        ) { view ->
            val shown = view.phase
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    shown == 0 -> GEmptyState(
                        icon = Lucide.FolderOpen,
                        title = "No folder chosen yet",
                        message = "Choose your drive, or a folder on it or on this phone. That's what you'll see from your laptop.",
                        actionLabel = "Choose a folder",
                        onAction = onSelectStorageFolder
                    )
                    shown == 1 -> {
                        val vault = view.error == VaultPathPolicy.NATIVE_WRITE_MESSAGE
                        val problem = filesProblem(view.errorKind)
                        val fixAction: (() -> Unit)? = when {
                            vault -> null
                            view.errorKind == NativeFilesErrorKind.NO_STORAGE_SELECTED || view.errorKind == NativeFilesErrorKind.ACCESS_REVOKED -> onSelectStorageFolder
                            view.errorKind == NativeFilesErrorKind.OWNER_NOT_READY -> null
                            else -> onRefresh
                        }
                        GErrorCard(
                            level = GErrorLevel.Nudge,
                            title = if (vault) "SecureVault opens in your browser" else problem.title,
                            why = if (vault) view.error ?: problem.why else problem.why,
                            fixLabel = problem.fix?.takeIf { fixAction != null },
                            onFix = fixAction,
                            supportDetails = view.error.takeIf { !vault }
                        )
                    }
                    shown == 2 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(5) {
                            Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface2))
                        }
                    }
                    else -> {
                        val entries = view.folder?.entries.orEmpty()
                            .filter { searchQuery.isBlank() || it.document.name.contains(searchQuery, ignoreCase = true) }
                            .filter { filter.accepts(it.document) }
                        if (entries.isEmpty()) {
                            val filtering = searchQuery.isNotBlank() || filter != FilesFilter.All
                            GEmptyState(
                                icon = if (filtering) Lucide.Search else Lucide.FolderOpen,
                                title = if (filtering) "Nothing matches" else "This folder is empty",
                                message = if (filtering) "Try another word or show all files." else
                                    "Drag files into Enablit on your laptop and they land here.",
                                actionLabel = if (filtering) "Show all files" else "New folder",
                                onAction = if (filtering) ({ searchQuery = ""; filter = FilesFilter.All }) else ({ showCreateFolder = true })
                            )
                        } else {
                            Text(
                                "${entries.size} ${if (entries.size == 1) "item" else "items"}",
                                style = EnablitTypographyV2.labelMedium,
                                color = c.text2
                            )
                            val (folders, files) = remember(entries) { entries.partition { it.document.directory } }
                            val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
                            val folderRows = remember(folders, columns) { folders.chunked(columns) }
                            // The menu both a folder card and a file row open from their "More" button.
                            val menu: @Composable BoxScope.(NativeDocument) -> Unit = { doc ->
                                Box(Modifier.align(Alignment.TopEnd)) {
                                    GMenu(
                                        expanded = menuFor == doc.id,
                                        onDismiss = { menuFor = null },
                                        items = listOf(
                                            GMenuItem("Rename", Lucide.Pencil, onClick = { renameTarget = doc }),
                                            GMenuItem("Delete", Lucide.Trash2, destructive = true, onClick = { deleteTarget = doc }),
                                        )
                                    )
                                }
                            }
                            // Files can arrive while the list is open. The list holds on to its first visible row, which
                            // would leave a new first file hidden above the top; someone further down is not moved.
                            val listState = rememberLazyListState()
                            val wasAtTop = remember(entries) {
                                Snapshot.withoutReadObservation { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                            }
                            LaunchedEffect(entries) { if (wasAtTop) listState.scrollToItem(0) }
                            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 8.dp)) {
                                itemsIndexed(folderRows, key = { _, row -> row.first().document.id }) { rowIndex, row ->
                                    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        row.forEachIndexed { i, entry ->
                                            val doc = entry.document
                                            Box(Modifier.weight(1f)) {
                                                GFolderCard(
                                                    name = doc.name,
                                                    meta = if ((doc.modified ?: 0L) > 0L) friendlyDay(doc.modified) else "Folder",
                                                    tint = c.folderTint(rowIndex * columns + i),
                                                    onMore = { menuFor = doc.id },
                                                    onClick = { onNavigate(entry.path) },
                                                )
                                                menu(doc)
                                            }
                                        }
                                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                                itemsIndexed(files, key = { _, entry -> entry.document.id }) { index, entry ->
                                    val doc = entry.document
                                    Box(Modifier.listCardSegment(c, first = index == 0, last = index == files.lastIndex)) {
                                        GFileRow(
                                            name = doc.name,
                                            type = fileTypeClassOf(false, doc.mimeType, doc.name),
                                            sizeText = transferBytes(doc.size ?: 0L),
                                            modifiedText = friendlyDay(doc.modified),
                                            // S11: a file tap opens the file; a folder tap (above) opens the folder.
                                            onClick = { onOpen(entry) },
                                            onMore = { menuFor = doc.id }
                                        )
                                        menu(doc)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        var name by remember { mutableStateOf("") }
        GDialog(
            title = "New folder",
            message = "Give it a short name you'll recognise.",
            confirmLabel = "Create",
            onConfirm = {
                if (name.isNotBlank()) {
                    onCreateFolder(name.trim())
                    showCreateFolder = false
                }
            },
            onDismiss = { showCreateFolder = false },
            icon = Lucide.FolderPlus,
        ) {
            GTextField(value = name, onValueChange = { name = it }, label = "Folder name", placeholder = "For example, Invoices")
        }
    }

    renameTarget?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        GDialog(
            title = "Rename",
            message = "Pick a new name for “${target.name}”.",
            confirmLabel = "Rename",
            onConfirm = {
                if (name.isNotBlank() && name.trim() != target.name) onRename(target, name.trim())
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
            icon = Lucide.Pencil,
        ) {
            GTextField(value = name, onValueChange = { name = it }, label = "New name")
        }
    }

    deleteTarget?.let { target ->
        GDialog(
            title = "Move “${target.name}” to the Bin?",
            message = if (target.directory) "The folder and everything in it go to the Bin. You can put them back from a browser for 30 days."
                else "It goes to the Bin. You can put it back from a browser for 30 days.",
            confirmLabel = "Move to Bin",
            onConfirm = {
                onDelete(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
            destructive = true,
            icon = Lucide.Trash2,
        )
    }
}

/** A folder load quicker than this shows no loading frame: the old folder stays until the new one is ready. */
private const val SLOW_FOLDER_LOAD_MS = 250L

/** What the Files list is showing, frozen per side of a fade (see the folder AnimatedContent). */
private data class FolderView(
    val path: String,
    val phase: Int,
    val folder: com.pratham.cloudstorage.NativeFolder?,
    val error: String?,
    val errorKind: NativeFilesErrorKind?,
)
