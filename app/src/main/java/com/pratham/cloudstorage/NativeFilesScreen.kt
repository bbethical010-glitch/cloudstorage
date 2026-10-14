package com.pratham.cloudstorage

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pratham.cloudstorage.ui.theme.ESCColors

@Composable
fun NativeFilesScreen(
    selectedUri: Uri?, onSelectFolder: () -> Unit, onScanDocument: () -> Unit,
    onScanQr: () -> Unit, onExit: () -> Unit, model: NativeFilesViewModel = viewModel()
) {
    val controller = model.controller
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(selectedUri) { controller.refresh() }
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) controller.refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler {
        if (state.working) controller.reportFailure("An operation is in progress. Wait for its result before leaving.")
        else if (state.selected.isNotEmpty() || state.path.segments.isNotEmpty()) controller.up()
        else onExit()
    }
    NativeFilesContent(state, onSelectFolder, onScanDocument, onScanQr, { controller.refresh() },
        controller::up, controller::navigate, controller::select, controller::clearSelection,
        controller::create, controller::rename, controller::deleteSelected) { entry ->
        controller.open(entry) { uri, type ->
            try {
                val target = Uri.parse(uri)
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(target, type)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = ClipData.newRawUri("Selected file", target)
                })
            } catch (_: Exception) {
                controller.reportFailure("Could not open this file. Install an app that supports its type, or refresh its storage permission.")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun NativeFilesContent(
    state: NativeFilesState,
    onSelectFolder: () -> Unit, onScanDocument: () -> Unit, onScanQr: () -> Unit,
    onRefresh: () -> Unit, onUp: () -> Unit, onNavigate: (NativeFileEntry) -> Unit,
    onSelect: (NativeFileEntry) -> Unit, onClearSelection: () -> Unit,
    onCreate: (String) -> Unit, onRename: (NativeFileEntry, String) -> Unit,
    onDelete: () -> Unit, onOpen: (NativeFileEntry) -> Unit
) {
    var naming by remember { mutableStateOf(false) }
    var renameEntry by remember { mutableStateOf<NativeFileEntry?>(null) }
    var name by remember { mutableStateOf("") }
    var deleteConfirmation by remember { mutableStateOf(false) }
    val selected = state.folder?.entries.orEmpty().filter { it.path.relative in state.selected }
    val busy = state.loading || state.working
    // The existing theme's pale primary is a fill color, not legible text on its surface.
    val outlinedColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    val textColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    val scroll = rememberLazyListState()
    LaunchedEffect(state.path) { scroll.scrollToItem(0) }
    // A changed root, refresh, or owner cannot leave a confirmation pointed at stale selection.
    LaunchedEffect(state.folder) { naming = false; renameEntry = null; deleteConfirmation = false }

    LazyColumn(state = scroll, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Files", style = MaterialTheme.typography.headlineSmall)
            Text(if (state.path.segments.isEmpty()) "Selected folder" else state.path.relative,
                style = MaterialTheme.typography.bodyMedium)
            Text("Files on this device • Sharing service can be stopped", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onUp, colors = outlinedColors, enabled = !busy && (state.path.segments.isNotEmpty() || selected.isNotEmpty())) { Text("Up") }
                OutlinedButton(onClick = onRefresh, colors = outlinedColors, enabled = !busy) { Text("Refresh") }
            }
            OutlinedButton(onClick = onSelectFolder, colors = outlinedColors) { Text("Choose folder") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { name = ""; renameEntry = null; naming = true },
                    enabled = !busy && state.folder?.document?.canCreate == true) { Text("New folder") }
            }
            if (selected.isNotEmpty()) {
                Text("${selected.size} selected")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onClearSelection, colors = textColors, enabled = !busy) { Text("Clear") }
                    TextButton(colors = textColors, onClick = { renameEntry = selected.single(); name = selected.single().document.name; naming = true },
                        enabled = !busy && selected.size == 1 && selected.single().document.canRename) { Text("Rename") }
                    TextButton(colors = textColors, onClick = { deleteConfirmation = true },
                        enabled = !busy && selected.all { it.document.canDelete }) { Text("Delete") }
                }
            }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics {
                contentDescription = "File operation error: $it"
            }) }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(if (state.working) "Applying operation…" else "Loading files…")
            }
        }
        if (!busy && state.folder != null && state.folder.entries.isEmpty()) item { Text("This folder is empty.") }
        items(state.folder?.entries.orEmpty(), key = { it.path.relative }) { entry ->
            val isSelected = entry.path.relative in state.selected
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        enabled = !busy,
                        onClick = { if (selected.isNotEmpty()) onSelect(entry) else if (entry.document.directory) onNavigate(entry) else onOpen(entry) },
                        onLongClick = { onSelect(entry) }
                    ),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = if (isSelected) ESCColors.AppleGlassCardHover else ESCColors.AppleGlassSurface),
                border = BorderStroke(1.dp, if (isSelected) ESCColors.AppleSystemBlue else ESCColors.AppleGlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isSelected,
                        enabled = !busy,
                        onCheckedChange = { onSelect(entry) },
                        modifier = Modifier.semantics { contentDescription = "Select ${entry.document.name}" },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ESCColors.AppleSystemBlue,
                            uncheckedColor = ESCColors.AppleTextSecondary
                        )
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (entry.document.directory) ESCColors.AppleSystemBlue.copy(alpha = 0.16f)
                                else ESCColors.AppleGlassCard
                            ),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (entry.document.directory) Icons.Filled.Folder else Icons.Filled.Storage,
                            contentDescription = null,
                            tint = if (entry.document.directory) ESCColors.AppleSystemBlue else ESCColors.AppleTextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.document.name, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
                        Text(
                            if (entry.document.directory) "Folder" else entry.document.size?.let { "$it bytes" } ?: "Size unavailable",
                            style = MaterialTheme.typography.bodySmall,
                            color = ESCColors.AppleTextSecondary
                        )
                        Text(
                            if (selected.isNotEmpty()) "Tap to select or deselect" else if (entry.document.directory) "Tap to browse" else "Tap to open",
                            style = MaterialTheme.typography.bodySmall,
                            color = ESCColors.AppleTextTertiary
                        )
                    }
                }
            }
        }
        item {
            Text("Tools", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onScanDocument, colors = outlinedColors, enabled = !busy) { Text("Scan Doc") }
                OutlinedButton(onClick = onScanQr, colors = outlinedColors, enabled = !busy) { Text("Scan QR") }
            }
        }
    }
    if (naming) AlertDialog(onDismissRequest = { naming = false }, title = { Text(if (renameEntry == null) "New folder" else "Rename item") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(colors = textColors, enabled = name.isNotBlank() && !busy, onClick = {
            val entry = renameEntry
            if (entry == null) onCreate(name) else onRename(entry, name)
            naming = false
        }) { Text("Save") } }, dismissButton = { TextButton(colors = textColors, onClick = { naming = false }) { Text("Cancel") } })
    if (deleteConfirmation) AlertDialog(onDismissRequest = { deleteConfirmation = false }, title = { Text("Delete ${selected.size} item(s)?") },
        text = { Text("This permanently deletes the selected files and folder contents. It cannot be undone.\n\n" +
            selected.take(5).joinToString("\n") { it.document.name }) },
        confirmButton = { TextButton(colors = textColors, enabled = !busy && selected.isNotEmpty(), onClick = { deleteConfirmation = false; onDelete() }) { Text("Delete permanently") } },
        dismissButton = { TextButton(colors = textColors, onClick = { deleteConfirmation = false }) { Text("Cancel") } })
}
