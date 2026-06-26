package com.pratham.cloudstorage.ui.filebrowser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

/**
 * ViewModel for the File Browser screen
 * Manages state for file browsing operations
 */
class FileBrowserViewModel(application: Application) : AndroidViewModel(application) {

    // UI State
    private val _uiState = MutableStateFlow(UiState.ViewMode.GRID)
    val uiState: StateFlow<UiState.ViewMode> = _uiState.asStateFlow()

    private val _files = MutableStateFlow<List<FileItem>>(emptyList())
    val files: StateFlow<List<FileItem>> = _files.asStateFlow()

    private val _currentPath = MutableStateFlow<String>("/")
    val currentPath: StateFlow<String> = _currentPath.asStateFlow()

    private val _selectedFiles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFiles: StateFlow<Set<String>> = _selectedFiles.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortMode = MutableStateFlow(SortBy.NAME_ASC)
    val sortMode: StateFlow<SortBy> = _sortMode.asStateFlow()

    // Combined state for filtered/sorted files
    val filteredAndSortedFiles: StateFlow<List<FileItem>> = combine(
        _files,
        _searchQuery,
        _sortMode
    ) { files: List<FileItem>, query: String, sortBy: SortBy ->
        val filtered = if (query.isBlank()) files else
            files.filter { it.name.contains(query, ignoreCase = true) }
        filtered.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy {
            when (sortBy) {
                SortBy.NAME_ASC -> { it.name.lowercase() }
                SortBy.NAME_DESC -> { it.name.lowercase() }
                SortBy.SIZE_ASC -> { it.size.toString() }
                SortBy.SIZE_DESC -> { it.size.toString() }
                SortBy.DATE_ASC -> { it.lastModified.toString() }
                SortBy.DATE_DESC -> { it.lastModified.toString() }
            }
        })
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    init {
        // Load initial data (mock data for now)
        loadMockData()
    }

    fun onNavigateTo(path: String) {
        _currentPath.value = if (path.endsWith("/")) path else "$path/"
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
        loadMockData() // In real impl, this would load actual data
    }

    fun onNavigateUp() {
        val current = _currentPath.value
        if (current != "/") {
            val parent = current.substringBeforeLast("/") ?: "/"
            _currentPath.value = if (parent.endsWith("/")) parent else "$parent/"
            _selectedFiles.value = emptySet()
            _isSelectionMode.value = false
            loadMockData()
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onSortModeChanged(mode: SortBy) {
        _sortMode.value = mode
    }

    fun onViewModeChanged(mode: UiState.ViewMode) {
        _uiState.value = mode
    }

    fun onItemClick(file: FileItem) {
        if (file.isDirectory) {
            onNavigateTo("${_currentPath.value}${file.name}/")
        } else {
            // Open file with appropriate intent
            // TODO: Implement actual file opening
        }
    }

    fun onItemLongClick(file: FileItem) {
        if (!isSelectionMode.value) {
            enterSelectionMode()
            toggleSelection(file)
        } else {
            toggleSelection(file)
        }
    }

    fun toggleSelection(file: FileItem) {
        val current = _selectedFiles.value.toMutableSet()
        val path = "${_currentPath.value}${file.name}"
        if (file.isDirectory) {
            // For directories, include trailing slash
            val dirPath = "$path/"
            if (current.contains(dirPath)) {
                current.remove(dirPath)
            } else {
                current.add(dirPath)
            }
        } else {
            if (current.contains(path)) {
                current.remove(path)
            } else {
                current.add(path)
            }
        }
        _selectedFiles.value = current
        _isSelectionMode.value = current.isNotEmpty()
    }

    fun selectAll() {
        val selectableItems = _files.value.filter { !it.isDirectory }

        _selectedFiles.value = selectableItems.map { "${_currentPath.value}${it.name}" }.toSet()
        _isSelectionMode.value = true
    }

    fun clearSelection() {
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
    }

    fun enterSelectionMode() {
        _isSelectionMode.value = true
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedFiles.value = emptySet()
    }

    // Mock data for demonstration
    private fun loadMockData() {
        viewModelScope.launch {
            // Simulate loading delay
            // delay(500)

            // Mock data - in real implementation, this would come from actual file system
            val mockFiles = listOf(
                FileItem(
                    name = "Documents",
                    isDirectory = true,
                    size = 0,
                    lastModified = System.currentTimeMillis() - 86400000,
                    mimeType = "application/vnd.google-apps.folder"
                ),
                FileItem(
                    name = "Photos",
                    isDirectory = true,
                    size = 0,
                    lastModified = System.currentTimeMillis() - 172800000,
                    mimeType = "application/vnd.google-apps.folder"
                ),
                FileItem(
                    name = "vacation_photo.jpg",
                    isDirectory = false,
                    size = 2457600,
                    lastModified = System.currentTimeMillis() - 3600000,
                    mimeType = "image/jpeg"
                ),
                FileItem(
                    name = "project_proposal.pdf",
                    isDirectory = false,
                    size = 1024000,
                    lastModified = System.currentTimeMillis() - 7200000,
                    mimeType = "application/pdf"
                ),
                FileItem(
                    name = "notes.txt",
                    isDirectory = false,
                    size = 2048,
                    lastModified = System.currentTimeMillis() - 1800000,
                    mimeType = "text/plain"
                ),
                FileItem(
                    name = "spreadsheet.xlsx",
                    isDirectory = false,
                    size = 512000,
                    lastModified = System.currentTimeMillis() - 14400000,
                    mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                ),
                FileItem(
                    name = "presentation.pptx",
                    isDirectory = false,
                    size = 2048000,
                    lastModified = System.currentTimeMillis() - 28800000,
                    mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                ),
                FileItem(
                    name = "archive.zip",
                    isDirectory = false,
                    size = 10240000,
                    lastModified = System.currentTimeMillis() - 43200000,
                    mimeType = "application/zip"
                )
            )

            _files.value = mockFiles
            _currentPath.value = "/storage/emulated/0/"
        }
    }

    // Data class for file items
    data class FileItem(
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long,
        val mimeType: String
    )

    enum class SortBy {
        NAME_ASC, NAME_DESC, SIZE_ASC, SIZE_DESC, DATE_ASC, DATE_DESC
    }

    // UI State container
    data class UiState(
        val viewMode: ViewMode = ViewMode.GRID
    ) {
        enum class ViewMode { GRID, LIST }
    }
}