package com.pratham.cloudstorage.viewmodels

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FileItem(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("easystorage_prefs", Context.MODE_PRIVATE)
    
    private val _files = MutableStateFlow<List<FileItem>>(emptyList())
    val files: StateFlow<List<FileItem>> = _files.asStateFlow()

    private val _currentPath = MutableStateFlow<String>("Root")
    val currentPath: StateFlow<String> = _currentPath.asStateFlow()

    private var currentDirUri: Uri? = null

    init {
        loadRoot()
    }

    fun loadRoot() {
        val rootStr = prefs.getString("selected_uri", null)
        if (rootStr != null) {
            val rootUri = Uri.parse(rootStr)
            loadDirectory(rootUri, "Root")
        }
    }

    fun loadDirectory(uri: Uri, label: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                currentDirUri = uri
                val dir = DocumentFile.fromTreeUri(getApplication(), uri) ?: return@launch
                
                if (label != null) {
                    _currentPath.value = label
                } else {
                    _currentPath.value = dir.name ?: "Unknown"
                }

                val list = dir.listFiles().map {
                    FileItem(
                        uri = it.uri,
                        name = it.name ?: "Unknown",
                        isDirectory = it.isDirectory,
                        size = it.length(),
                        lastModified = it.lastModified()
                    )
                }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))

                _files.value = list
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
