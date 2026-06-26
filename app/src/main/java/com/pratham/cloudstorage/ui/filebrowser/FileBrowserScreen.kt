package com.pratham.cloudstorage.ui.filebrowser

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.R
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import com.pratham.cloudstorage.ui.sharing.ShareLink
import com.pratham.cloudstorage.ui.sharing.ShareLinkDialog
import com.pratham.cloudstorage.ui.sharing.ShareLinkViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Date

/**
 * File Browser Screen - Main interface for browsing files and folders
 * Uses ESC design system with neo-brutalist styling
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    viewModel: FileBrowserViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val files by viewModel.files.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val isSelectionMode by viewModel.isSelectionMode.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortMode by viewModel.sortMode.collectAsState()

    // ViewModel for sharing
    val shareViewModel: ShareLinkViewModel = viewModel()

    // State for the share dialog
    var showShareDialog by remember { mutableStateOf(false) }
    var sharingFileName by remember { mutableStateOf("") }
    var sharingFilePath by remember { mutableStateOf("") }
    val context = LocalContext.current

    // Main content with padding
    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        // Toolbar with search and sort
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .background(
                    color = Color(0xFFF8F9FA),
                    shape = RoundedCornerShape(4.dp)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back button
            IconButton(
                onClick = { viewModel.onNavigateUp() },
                enabled = currentPath != "/"
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Go up",
                    tint = DesignColor.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Current path
            Text(
                text = currentPath,
                fontSize = Typography.textSM,
                color = DesignColor.TextPrimary,
                modifier = Modifier
                    .weight(1f),
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Search field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChanged(it) },
                label = { Text("Search") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = DesignColor.TextSecondary
                    )
                },
                modifier = Modifier
                    .width(200.dp)
                    .height(40.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Sort dropdown (simplified as a button for now)
            IconButton(
                onClick = { /* TODO: Show sort options dialog */ }
            ) {
                Icon(
                    imageVector = Icons.Default.Sort,
                    contentDescription = "Sort",
                    tint = DesignColor.TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Files/Grid area
        when (uiState) {
            FileBrowserViewModel.UiState.ViewMode.GRID -> {
                // Grid view
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = files,
                        key = { it.name + it.isDirectory + it.lastModified }
                    ) { file ->
                        when (file.isDirectory) {
                            true -> ESCFolderCard(
                                folderName = file.name,
                                itemCount = null,
                                isSelected = selectedFiles.contains("${currentPath}/${file.name}"),
                                onClick = { viewModel.onItemClick(file) }
                            )
                            false -> ESCFileCard(
                                fileName = file.name,
                                fileSize = file.size,
                                mimeType = file.mimeType,
                                isSelected = selectedFiles.contains("${currentPath}/${file.name}"),
                                onClick = { viewModel.onItemClick(file) }
                            )
                        }
                    }
                }
            }
            FileBrowserViewModel.UiState.ViewMode.LIST -> {
                // List view
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                ) {
                    items(
                        items = files,
                        key = { it.name + it.isDirectory + it.lastModified }
                    ) { file ->
                        FileListItem(
                            file = file,
                            isSelected = selectedFiles.contains("${currentPath}/${file.name}"),
                            onClick = { viewModel.onItemClick(file) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Selection bar (shown when items are selected)
        if (isSelectionMode && selectedFiles.isNotEmpty()) {
            ESCSelectionBar(
                selectedCount = selectedFiles.size,
                onSelectAllClick = { viewModel.selectAll() },
                onClearSelection = { viewModel.clearSelection() },
                onActionClick = { action ->
                    // Handle bulk actions
                    when (action) {
                        "delete" -> { /* TODO: Show delete confirmation */ }
                        "share" -> {
                            // Handle share action
                            if (selectedFiles.size == 1) {
                                // Get the selected file's path
                                val selectedPath = selectedFiles.firstOrNull() ?: return@ESCSelectionBar
                                // Find the file in the files list
                                val selectedFile = files.firstOrNull {
                                    "${currentPath}${it.name}" == selectedPath
                                }
                                if (selectedFile != null) {
                                    // Set the sharing file info and show the dialog
                                    sharingFileName = selectedFile.name
                                    sharingFilePath = "${currentPath}${selectedFile.name}"
                                    showShareDialog = true
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Could not find file details",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                // Clear selection after sharing
                                viewModel.clearSelection()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Select only one item to share",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        "move" -> { /* TODO: Move selected files */ }
                        "copy" -> { /* TODO: Copy selected files */ }
                    }
                }
            )
        }

        // Share dialog
        if (showShareDialog) {
            ShareLinkDialog(
                onDismiss = {
                    showShareDialog = false
                    sharingFileName = ""
                    sharingFilePath = ""
                },
                initialName = sharingFileName,
                initialPath = sharingFilePath,
                initialExpirationDate = null, // No expiration by default
                initialPasswordProtected = false,
                initialPermission = ShareLink.Permission.VIEWER,
                onSave = { name, path, expirationDate, passwordProtected, permission ->
                    // Create new share
                    shareViewModel.createShare(
                        name = name,
                        filePath = path,
                        expirationDate = expirationDate,
                        passwordProtected = passwordProtected,
                        permission = permission
                    )
                    Toast.makeText(
                        context,
                        "Share created for $name",
                        Toast.LENGTH_SHORT
                    ).show()
                    showShareDialog = false
                    sharingFileName = ""
                    sharingFilePath = ""
                }
            )
        }
    }
}

@Composable
fun FileListItem(
    file: FileBrowserViewModel.FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clickable { onClick() }
    ) {
        Icon(
            imageVector = if (file.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
            contentDescription = null,
            tint = if (file.isDirectory) DesignColor.Primary else DesignColor.TextSecondary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = file.name,
            color = DesignColor.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}