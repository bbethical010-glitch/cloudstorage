package com.pratham.cloudstorage.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun FilesScreen(
    state: NativeFilesState,
    folderUri: Uri?,
    onNavigate: (CanonicalStoragePath) -> Unit,
    onRefresh: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (NativeDocument, String) -> Unit,
    onDelete: (NativeDocument) -> Unit,
    onSelectStorageFolder: () -> Unit,
    onUploadFile: () -> Unit,
    onBack: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var deleteTarget by remember { mutableStateOf<NativeDocument?>(null) }

    // Handle back button to go up directory hierarchy
    BackHandler(enabled = state.path.relative.isNotBlank()) {
        val parentRelative = state.path.relative.substringBeforeLast('/', "").ifEmpty { "" }
        onNavigate(CanonicalStoragePath.parse(parentRelative))
    }

    Scaffold(
        containerColor = Canvas,
        floatingActionButton = {
            if (folderUri != null) {
                ESCFloatingActionButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "Add files or folder",
                    label = "Add",
                    onClick = { showCreateFolderDialog = true }
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp16)
        ) {
            // ── Top Header ─────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.path.relative.isNotBlank()) {
                        ESCIconButton(
                            icon = Icons.Filled.ArrowBack,
                            contentDescription = "Go back",
                            onClick = {
                                val parentRelative = state.path.relative.substringBeforeLast('/', "").ifEmpty { "" }
                                onNavigate(CanonicalStoragePath.parse(parentRelative))
                            }
                        )
                        Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                    }
                    Column {
                        Text(
                            text = "Your Files",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Ink
                        )
                        Text(
                            text = if (state.path.relative.isBlank()) "Root folder" else state.path.relative,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row {
                    ESCIconButton(
                        icon = Icons.Filled.UploadFile,
                        contentDescription = "Upload file",
                        onClick = onUploadFile
                    )
                    Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                    ESCIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh files",
                        onClick = onRefresh
                    )
                }
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            // ── Search Bar ─────────────────────────────────────────────
            ESCSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search files in this folder…"
            )

            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            // ── Content Area ───────────────────────────────────────────
            if (folderUri == null) {
                ESCEmptyState(
                    title = "No folder selected",
                    description = "Choose a folder on your phone to store and share your photos, documents and receipts.",
                    icon = Icons.Filled.CreateNewFolder,
                    actionText = "Choose Folder",
                    onActionClick = onSelectStorageFolder
                )
            } else if (state.loading) {
                Column(verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp12)) {
                    repeat(5) {
                        ESCSkeleton(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                        )
                    }
                }
            } else {
                val entries = state.folder?.entries.orEmpty()
                val filteredEntries = if (searchQuery.isBlank()) {
                    entries
                } else {
                    entries.filter { it.document.name.contains(searchQuery, ignoreCase = true) }
                }

                if (filteredEntries.isEmpty()) {
                    ESCEmptyState(
                        title = if (searchQuery.isNotBlank()) "No matching files" else "This folder is empty",
                        description = if (searchQuery.isNotBlank()) "Try searching for a different name." else "Tap Add to upload photos, documents or create a new subfolder.",
                        icon = Icons.Filled.FolderOpen,
                        actionText = if (searchQuery.isBlank()) "Upload File" else null,
                        onActionClick = if (searchQuery.isBlank()) onUploadFile else null
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
                    ) {
                        items(filteredEntries, key = { it.document.id }) { entry ->
                            val doc = entry.document
                            FileItemRow(
                                document = doc,
                                onClick = {
                                    if (doc.directory) {
                                        onNavigate(entry.path)
                                    } else {
                                        // Open detail action
                                        renameTarget = doc
                                    }
                                },
                                onRename = { renameTarget = doc },
                                onDelete = { deleteTarget = doc }
                            )
                        }
                    }
                }
            }
        }
    }

    // ── Dialogs ────────────────────────────────────────────────────────
    if (showCreateFolderDialog) {
        var folderNameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = Surface,
            shape = RoundedCornerShape(ESCRadius.Large),
            title = {
                Text("New Folder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Ink)
            },
            text = {
                ESCTextField(
                    value = folderNameInput,
                    onValueChange = { folderNameInput = it },
                    label = "Folder name",
                    placeholder = "e.g. Vacation Photos"
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Create",
                    onClick = {
                        if (folderNameInput.isNotBlank()) {
                            onCreateFolder(folderNameInput.trim())
                            showCreateFolderDialog = false
                        }
                    },
                    enabled = folderNameInput.isNotBlank()
                )
            },
            dismissButton = {
                ESCButton(
                    text = "Cancel",
                    onClick = { showCreateFolderDialog = false },
                    variant = ESCButtonVariant.Ghost
                )
            }
        )
    }

    if (renameTarget != null) {
        val target = renameTarget!!
        var renameInput by remember { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = Surface,
            shape = RoundedCornerShape(ESCRadius.Large),
            title = {
                Text("Rename", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Ink)
            },
            text = {
                ESCTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = "New name"
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Save",
                    onClick = {
                        if (renameInput.isNotBlank() && renameInput != target.name) {
                            onRename(target, renameInput.trim())
                            renameTarget = null
                        }
                    },
                    enabled = renameInput.isNotBlank()
                )
            },
            dismissButton = {
                ESCButton(
                    text = "Cancel",
                    onClick = { renameTarget = null },
                    variant = ESCButtonVariant.Ghost
                )
            }
        )
    }

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = Surface,
            shape = RoundedCornerShape(ESCRadius.Large),
            title = {
                Text("Delete ${if (target.directory) "Folder" else "File"}?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Ink)
            },
            text = {
                Text(
                    text = "Are you sure you want to delete \"${target.name}\"? This action cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            },
            confirmButton = {
                ESCButton(
                    text = "Delete",
                    onClick = {
                        onDelete(target)
                        deleteTarget = null
                    },
                    variant = ESCButtonVariant.Danger
                )
            },
            dismissButton = {
                ESCButton(
                    text = "Cancel",
                    onClick = { deleteTarget = null },
                    variant = ESCButtonVariant.Ghost
                )
            }
        )
    }
}

@Composable
private fun FileItemRow(
    document: NativeDocument,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(ESCRadius.Medium),
        color = Surface,
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = ESCSpacing.Sp16, vertical = ESCSpacing.Sp12),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (document.directory) Amber.copy(alpha = 0.2f) else IceBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        document.directory -> Icons.Filled.Folder
                        document.mimeType.startsWith("image/") -> Icons.Filled.Image
                        document.mimeType.startsWith("video/") -> Icons.Filled.Movie
                        document.mimeType.startsWith("audio/") -> Icons.Filled.MusicNote
                        document.mimeType == "application/pdf" -> Icons.Filled.Description
                        else -> Icons.Filled.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = if (document.directory) Amber else Midnight,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(ESCSpacing.Sp16))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                Text(
                    text = if (document.directory) "Folder" else document.size?.let { transferBytes(it) } ?: "File",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "File actions",
                        tint = InkSecondary
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            showMenu = false
                            onRename()
                        },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = AlertRed) },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = AlertRed) }
                    )
                }
            }
        }
    }
}
