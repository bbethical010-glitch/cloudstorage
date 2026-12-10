package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.ui.semantics.Role
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 09-inspired: Enablit File Browser Screen.
 * Full SAF file browser with folder navigation, brutalist file cards,
 * create/rename/delete modals, and search filtering.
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
    var searchQuery by remember { mutableStateOf("") }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var deleteTarget by remember { mutableStateOf<NativeDocument?>(null) }

    // Android back handler for folder hierarchy navigation
    BackHandler(enabled = state.path.relative.isNotBlank()) {
        val parentRelative = state.path.relative.substringBeforeLast('/', "").ifEmpty { "" }
        onNavigate(CanonicalStoragePath.parse(parentRelative))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── Top Header Strip ──────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.path.relative.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(SurfaceContainerLowestV2)
                            .border(2.dp, CharcoalV2)
                            .clickable(role = Role.Button, onClickLabel = "go to the parent folder") {
                                val parentRelative = state.path.relative.substringBeforeLast('/', "").ifEmpty { "" }
                                onNavigate(CanonicalStoragePath.parse(parentRelative))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = CharcoalV2
                        )
                    }
                }

                Column {
                    Text(
                        text = "MY FILES",
                        style = EnablitTypographyV2.titleLarge,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.path.relative.isBlank()) "Root / SecureVault" else state.path.relative,
                        style = EnablitTypographyV2.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = CharcoalMutedV2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(EnablitYellowV2)
                        .border(2.dp, CharcoalV2)
                        .clickable(role = Role.Button) { showCreateFolderDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CreateNewFolder,
                        contentDescription = "New Folder",
                        tint = CharcoalV2,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(SurfaceContainerLowestV2)
                            .border(2.dp, CharcoalV2)
                            .clickable(role = Role.Button, onClick = onUploadFile)
                            .semantics { contentDescription = "Upload a file" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = "Upload",
                        tint = CharcoalV2,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(SurfaceContainerLowestV2)
                            .border(2.dp, CharcoalV2)
                            .clickable(role = Role.Button, onClick = onRefresh)
                            .semantics { contentDescription = "Refresh files" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        tint = CharcoalV2,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // ── Search Bar ────────────────────────────────────────────────────
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search files in this directory...", style = EnablitTypographyV2.bodySmall) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = CharcoalV2
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CharcoalV2,
                unfocusedBorderColor = CharcoalV2,
                focusedContainerColor = SurfaceContainerLowestV2,
                unfocusedContainerColor = SurfaceContainerLowestV2
            )
        )

        // ── Main Content Area ─────────────────────────────────────────────
        if (folderUri == null) {
            BrutalistCard(
                backgroundColor = SurfaceContainerLowestV2,
                shadowOffset = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOff,
                        contentDescription = null,
                        tint = FlameRedV2,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "NO STORAGE SELECTED",
                        style = EnablitTypographyV2.titleMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Select a folder on your phone or plug in a USB drive to begin browsing and hosting files.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    BrutalistButton(
                        text = "CHOOSE STORAGE FOLDER",
                        onClick = onSelectStorageFolder,
                        backgroundColor = EnablitYellowV2,
                        textColor = CharcoalV2,
                        shadowColor = CharcoalV2
                    )
                }
            }
        } else if (state.error != null) {
            BrutalistCard(
                backgroundColor = SurfaceContainerLowestV2,
                shadowColor = FlameRedV2,
                shadowOffset = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "File listing error",
                        tint = FlameRedV2,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "FILES UNAVAILABLE",
                        style = EnablitTypographyV2.titleMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.error,
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    BrutalistButton(
                        text = "REFRESH FILES",
                        onClick = onRefresh,
                        backgroundColor = EnablitYellowV2,
                        textColor = CharcoalV2,
                        shadowColor = CharcoalV2,
                        icon = Icons.Filled.Refresh
                    )
                }
            }
        } else if (state.loading) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .background(SurfaceContainerV2)
                            .border(2.dp, CharcoalV2)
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
                BrutalistCard(
                    backgroundColor = SurfaceContainerLowestV2,
                    shadowOffset = 3.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = CharcoalMutedV2,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "NO MATCHING FILES" else "FOLDER IS EMPTY",
                            style = EnablitTypographyV2.labelMedium,
                            color = CharcoalV2,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "Try another search term" else "Tap Upload or New Folder above to add files.",
                            style = EnablitTypographyV2.bodySmall,
                            color = CharcoalMutedV2
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredEntries, key = { it.document.id }) { entry ->
                        val doc = entry.document
                        BrutalistCard(
                            backgroundColor = SurfaceContainerLowestV2,
                            shadowOffset = 2.dp,
                            onClick = {
                                if (doc.directory) {
                                    onNavigate(entry.path)
                                } else {
                                    // S11: a file tap opens the file (rename has its own button).
                                    onOpen(entry)
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(
                                                if (doc.directory) EnablitYellowV2
                                                else if (doc.mimeType.startsWith("image")) ElectricBlueContainerV2
                                                else SurfaceContainerV2
                                            )
                                            .border(1.5.dp, CharcoalV2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = getFileIcon(doc),
                                            contentDescription = null,
                                            tint = CharcoalV2,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.name,
                                            style = EnablitTypographyV2.labelMedium,
                                            color = CharcoalV2,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (doc.directory) "Directory" else transferBytes(doc.size ?: 0L),
                                            style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                            color = CharcoalMutedV2
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = { renameTarget = doc }) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Rename",
                                            tint = CharcoalMutedV2,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { deleteTarget = doc }) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete",
                                            tint = FlameRedV2,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Create Folder Modal ───────────────────────────────────────────────
    if (showCreateFolderDialog) {
        var folderNameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = SurfaceContainerLowestV2,
            shape = androidx.compose.ui.graphics.RectangleShape,
            modifier = Modifier.border(2.dp, CharcoalV2),
            title = {
                Text("NEW FOLDER", style = EnablitTypographyV2.titleLarge, fontWeight = FontWeight.Bold, color = CharcoalV2)
            },
            text = {
                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = { folderNameInput = it },
                    label = { Text("Folder Name", style = EnablitTypographyV2.labelSmall) },
                    placeholder = { Text("e.g. Invoices") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CharcoalV2,
                        unfocusedBorderColor = OutlineVariantV2
                    )
                )
            },
            confirmButton = {
                BrutalistButton(
                    text = "CREATE",
                    onClick = {
                        if (folderNameInput.isNotBlank()) {
                            onCreateFolder(folderNameInput.trim())
                            showCreateFolderDialog = false
                        }
                    },
                    backgroundColor = EnablitYellowV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    enabled = folderNameInput.isNotBlank()
                )
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("CANCEL", style = EnablitTypographyV2.labelSmall, color = CharcoalV2)
                }
            }
        )
    }

    // ── Rename Modal ──────────────────────────────────────────────────────
    if (renameTarget != null) {
        val target = renameTarget!!
        var newNameInput by remember { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = SurfaceContainerLowestV2,
            shape = androidx.compose.ui.graphics.RectangleShape,
            modifier = Modifier.border(2.dp, CharcoalV2),
            title = {
                Text("RENAME ITEM", style = EnablitTypographyV2.titleLarge, fontWeight = FontWeight.Bold, color = CharcoalV2)
            },
            text = {
                OutlinedTextField(
                    value = newNameInput,
                    onValueChange = { newNameInput = it },
                    label = { Text("New Name", style = EnablitTypographyV2.labelSmall) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CharcoalV2,
                        unfocusedBorderColor = OutlineVariantV2
                    )
                )
            },
            confirmButton = {
                BrutalistButton(
                    text = "RENAME",
                    onClick = {
                        if (newNameInput.isNotBlank() && newNameInput != target.name) {
                            onRename(target, newNameInput.trim())
                        }
                        renameTarget = null
                    },
                    backgroundColor = EnablitYellowV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    enabled = newNameInput.isNotBlank()
                )
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("CANCEL", style = EnablitTypographyV2.labelSmall, color = CharcoalV2)
                }
            }
        )
    }

    // ── Delete Confirmation Modal ─────────────────────────────────────────
    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SurfaceContainerLowestV2,
            shape = androidx.compose.ui.graphics.RectangleShape,
            modifier = Modifier.border(2.dp, CharcoalV2),
            title = {
                Text("PERMANENTLY DELETE?", style = EnablitTypographyV2.titleLarge, fontWeight = FontWeight.Bold, color = FlameRedV2)
            },
            text = {
                Text(
                    text = "Are you sure you want to delete '${target.name}'? This cannot be undone.",
                    style = EnablitTypographyV2.bodyMedium,
                    color = CharcoalV2
                )
            },
            confirmButton = {
                BrutalistButton(
                    text = "DELETE",
                    onClick = {
                        onDelete(target)
                        deleteTarget = null
                    },
                    backgroundColor = FlameRedV2,
                    textColor = Color.White,
                    shadowColor = CharcoalV2
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("CANCEL", style = EnablitTypographyV2.labelSmall, color = CharcoalV2)
                }
            }
        )
    }
}

private fun getFileIcon(doc: NativeDocument): ImageVector {
    if (doc.directory) return Icons.Filled.Folder
    val mime = doc.mimeType.lowercase()
    val name = doc.name.lowercase()
    return when {
        mime.startsWith("image/") || name.endsWith(".jpg") || name.endsWith(".png") || name.endsWith(".raw") -> Icons.Filled.Image
        mime.startsWith("video/") || name.endsWith(".mp4") || name.endsWith(".mov") -> Icons.Filled.VideoFile
        mime.startsWith("audio/") || name.endsWith(".mp3") || name.endsWith(".wav") -> Icons.Filled.Audiotrack
        mime.contains("pdf") || name.endsWith(".pdf") -> Icons.Filled.PictureAsPdf
        mime.contains("zip") || mime.contains("tar") || name.endsWith(".zip") -> Icons.Filled.Archive
        else -> Icons.Filled.Description
    }
}
