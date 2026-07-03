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
        loadFiles(_currentPath.value)
    }

    fun onNavigateTo(path: String) {
        val nextPath = if (path.endsWith("/")) path else "$path/"
        _currentPath.value = nextPath
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
        loadFiles(nextPath)
    }

    fun onNavigateUp() {
        val current = _currentPath.value
        if (current != "/") {
            val parent = current.trimEnd('/').substringBeforeLast("/", "")
            val nextPath = if (parent.isBlank()) "/" else "$parent/"
            _currentPath.value = nextPath
            _selectedFiles.value = emptySet()
            _isSelectionMode.value = false
            loadFiles(nextPath)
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

    // Connects to actual storage files
    private fun loadFiles(path: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val baseDir = java.io.File(app.getExternalFilesDir(null) ?: app.filesDir, "EasyStorage")
                if (!baseDir.exists()) {
                    baseDir.mkdirs()
                }

                val relativePath = path.trim('/').removePrefix("storage/emulated/0/").trim('/')
                val targetDir = if (relativePath.isBlank()) baseDir else java.io.File(baseDir, relativePath)

                if (targetDir.exists() && targetDir.isDirectory) {
                    val realFiles = targetDir.listFiles()?.map { file ->
                        val mimeType = if (file.isDirectory) "application/vnd.google-apps.folder"
                        else android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension) ?: "application/octet-stream"
                        FileItem(
                            name = file.name,
                            isDirectory = file.isDirectory,
                            size = if (file.isDirectory) 0L else file.length(),
                            lastModified = file.lastModified(),
                            mimeType = mimeType
                        )
                    } ?: emptyList()
                    _files.value = realFiles
                } else {
                    _files.value = emptyList()
                }
            } catch (e: Exception) {
                _files.value = emptyList()
            }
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