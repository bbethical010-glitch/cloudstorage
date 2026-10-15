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
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun NativeFilesScreen(
    selectedUri: Uri?,
    onSelectFolder: () -> Unit,
    onScanDocument: () -> Unit,
    onScanQr: () -> Unit,
    onExit: () -> Unit,
    model: NativeFilesViewModel = viewModel()
) {
    val controller = model.controller
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(selectedUri) { controller.refresh() }

    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) controller.refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    BackHandler {
        if (state.working) controller.reportFailure("An operation is in progress. Wait for it to finish.")
        else if (state.selected.isNotEmpty() || state.path.segments.isNotEmpty()) controller.up()
        else onExit()
    }

    NativeFilesContent(
        state = state,
        onSelectFolder = onSelectFolder,
        onScanDocument = onScanDocument,
        onScanQr = onScanQr,
        onRefresh = { controller.refresh() },
        onUp = controller::up,
        onNavigate = controller::navigate,
        onSelect = controller::select,
        onClearSelection = controller::clearSelection,
        onCreate = controller::create,
        onRename = controller::rename,
        onDelete = controller::deleteSelected
    ) { entry ->
        controller.open(entry) { uri, type ->
            try {
                val target = Uri.parse(uri)
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(target, type)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = ClipData.newRawUri("Selected file", target)
                })
            } catch (_: Exception) {
                controller.reportFailure("Could not open this file. Install an app that supports its type.")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun NativeFilesContent(
    state: NativeFilesState,
    onSelectFolder: () -> Unit,
    onScanDocument: () -> Unit,
    onScanQr: () -> Unit,
    onRefresh: () -> Unit,
    onUp: () -> Unit,
    onNavigate: (NativeFileEntry) -> Unit,
    onSelect: (NativeFileEntry) -> Unit,
    onClearSelection: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (NativeFileEntry, String) -> Unit,
    onDelete: () -> Unit,
    onOpen: (NativeFileEntry) -> Unit
) {
    var naming by remember { mutableStateOf(false) }
    var renameEntry by remember { mutableStateOf<NativeFileEntry?>(null) }
    var name by remember { mutableStateOf("") }
    var deleteConfirmation by remember { mutableStateOf(false) }

    val selected = state.folder?.entries.orEmpty().filter { it.path.relative in state.selected }
    val busy = state.loading || state.working
    val scroll = rememberLazyListState()

    LaunchedEffect(state.path) { scroll.scrollToItem(0) }
    LaunchedEffect(state.folder) { naming = false; renameEntry = null; deleteConfirmation = false }

    LazyColumn(
        state = scroll,
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Your Files",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (state.path.segments.isEmpty()) "Your Folder" else state.path.relative,
                    style = MaterialTheme.typography.titleMedium,
                    color = Midnight,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Stored on this phone • Always accessible locally",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }

        // Action Toolbar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.path.segments.isNotEmpty() || selected.isNotEmpty()) {
                        ESCSecondaryButton(
                            text = "Back",
                            onClick = onUp,
                            enabled = !busy
                        )
                    }
                    ESCSecondaryButton(
                        text = "Refresh",
                        onClick = onRefresh,
                        enabled = !busy,
                        icon = Icons.Filled.Refresh
                    )
                    ESCSecondaryButton(
                        text = "Change Folder",
                        onClick = onSelectFolder,
                        enabled = !busy
                    )
                    if (state.folder?.document?.canCreate == true) {
                        ESCButton(
                            text = "New Folder",
                            onClick = { name = ""; renameEntry = null; naming = true },
                            enabled = !busy,
                            icon = Icons.Filled.CreateNewFolder
                        )
                    }
                }

                // Selection Actions Bar
                if (selected.isNotEmpty()) {
                    ESCCard(
                        backgroundColor = IceBlue.copy(alpha = 0.5f),
                        borderColor = IceBlueDark,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selected.size} selected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Midnight
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (selected.size == 1 && selected.single().document.canRename) {
                                    ESCGhostButton(
                                        text = "Rename",
                                        onClick = {
                                            renameEntry = selected.single()
                                            name = selected.single().document.name
                                            naming = true
                                        },
                                        enabled = !busy
                                    )
                                }
                                if (selected.all { it.document.canDelete }) {
                                    ESCGhostButton(
                                        text = "Delete",
                                        onClick = { deleteConfirmation = true },
                                        enabled = !busy,
                                        textColor = AlertRed
                                    )
                                }
                                ESCGhostButton(
                                    text = "Deselect",
                                    onClick = onClearSelection,
                                    enabled = !busy
                                )
                            }
                        }
                    }
                }

                // Error or Message banners
                state.message?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
                state.error?.let {
                    Text(
                        text = it,
                        color = AlertRed,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics {
                            contentDescription = "Error: $it"
                        }
                    )
                }

                // Progress Bar when busy
                if (busy) {
                    ESCProgressBar(progress = 0.6f)
                    Text(
                        text = if (state.working) "Applying change…" else "Loading files…",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }
            }
        }

        // Empty State
        if (!busy && state.folder != null && state.folder.entries.isEmpty()) {
            item {
                ESCEmptyState(
                    title = "This folder is empty",
                    description = "Add files from your computer or phone to see them here.",
                    icon = Icons.Filled.Folder,
                    actionText = if (state.folder.document.canCreate) "Create a Folder" else null,
                    onAction = if (state.folder.document.canCreate) {
                        { name = ""; renameEntry = null; naming = true }
                    } else null
                )
            }
        }

        // File List Items
        items(state.folder?.entries.orEmpty(), key = { it.path.relative }) { entry ->
            val isSelected = entry.path.relative in state.selected

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressFeedback()
                    .combinedClickable(
                        enabled = !busy,
                        onClick = {
                            if (selected.isNotEmpty()) onSelect(entry)
                            else if (entry.document.directory) onNavigate(entry)
                            else onOpen(entry)
                        },
                        onLongClick = { onSelect(entry) }
                    ),
                shape = RoundedCornerShape(ESCRadius.Medium),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) IceBlue else Surface
                ),
                border = BorderStroke(1.dp, if (isSelected) Midnight else BorderDefault),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isSelected,
                        enabled = !busy,
                        onCheckedChange = { onSelect(entry) },
                        modifier = Modifier.semantics { contentDescription = "Select ${entry.document.name}" },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Midnight,
                            uncheckedColor = InkSubtle
                        )
                    )

                    val isVault = entry.document.directory && entry.document.name == "SecureVault"
                    val displayName = if (isVault) "Private Vault" else entry.document.name

                    // Bauhaus File Icon Box
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(ESCRadius.Small))
                            .background(
                                if (isVault) CoralFlame.copy(alpha = 0.15f)
                                else if (entry.document.directory) IceBlue
                                else BorderLight
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isVault) Icons.Filled.Lock else if (entry.document.directory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (isVault) CoralFlame else if (entry.document.directory) Midnight else InkSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isVault) {
                                ESCRolePill(roleLabel = "Encrypted", backgroundColor = CoralFlame.copy(alpha = 0.2f), textColor = CoralFlame)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isVault) "Protected personal vault" else if (entry.document.directory) "Folder" else entry.document.size?.let { transferBytes(it) } ?: "Size unavailable",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                }
            }
        }

        // Tools Item at bottom
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Shortcuts",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ESCSecondaryButton(
                    text = "Scan Document",
                    onClick = onScanDocument,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
                ESCSecondaryButton(
                    text = "Scan QR",
                    onClick = onScanQr,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // New Folder / Rename Dialog
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = {
                Text(
                    text = if (renameEntry == null) "New Folder" else "Rename Item",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Save",
                    enabled = name.isNotBlank() && !busy,
                    onClick = {
                        val entry = renameEntry
                        if (entry == null) onCreate(name) else onRename(entry, name)
                        naming = false
                    }
                )
            },
            dismissButton = {
                ESCGhostButton(
                    text = "Cancel",
                    onClick = { naming = false }
                )
            },
            shape = RoundedCornerShape(ESCRadius.Large),
            containerColor = Surface
        )
    }

    // Delete Confirmation Dialog
    if (deleteConfirmation) {
        AlertDialog(
            onDismissRequest = { deleteConfirmation = false },
            title = {
                Text(
                    text = "Delete ${selected.size} item(s)?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This permanently deletes these files from your phone. This action cannot be undone.\n\n" +
                        selected.take(4).joinToString("\n") { "• " + it.document.name },
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Delete",
                    backgroundColor = AlertRed,
                    enabled = !busy && selected.isNotEmpty(),
                    onClick = {
                        deleteConfirmation = false
                        onDelete()
                    }
                )
            },
            dismissButton = {
                ESCGhostButton(
                    text = "Cancel",
                    onClick = { deleteConfirmation = false }
                )
            },
            shape = RoundedCornerShape(ESCRadius.Large),
            containerColor = Surface
        )
    }
}
