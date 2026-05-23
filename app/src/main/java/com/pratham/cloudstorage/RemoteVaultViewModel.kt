package com.pratham.cloudstorage

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Base64

/**
 * ViewModel for the Remote Vault screen.
 * Handles signaling, WebRTC connection state, remote file browsing,
 * search, sort, multi-select, download history, open/share, delete, and upload.
 */
class RemoteVaultViewModel(application: Application) : AndroidViewModel(application) {
    
    private var p2pService: P2PClientService? = null
    private var isBound = false

    // --- Connection state ---
    private val _connectionStatus = MutableStateFlow(RemoteConnectionStatus.IDLE)
    val connectionStatus = _connectionStatus.asStateFlow()

    private val _currentPath = MutableStateFlow("")
    val currentPath = _currentPath.asStateFlow()

    private val _remoteFiles = MutableStateFlow<List<RemoteFile>>(emptyList())
    val remoteFiles = _remoteFiles.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _shareCode = MutableStateFlow("")
    val shareCode = _shareCode.asStateFlow()

    private val _password = MutableStateFlow("")
    val password = _password.asStateFlow()

    private val _username = MutableStateFlow("")
    val username = _username.asStateFlow()

    // --- Download progress ---
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress = _downloadProgress.asStateFlow()

    // --- Completed downloads ---
    private val _completedDownloads = MutableStateFlow<List<CompletedDownload>>(emptyList())
    val completedDownloads = _completedDownloads.asStateFlow()

    // --- Search ---
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    // --- Sort ---
    private val _sortMode = MutableStateFlow(SortMode.NAME_ASC)
    val sortMode = _sortMode.asStateFlow()

    // --- Storage stats ---
    private val _storageStats = MutableStateFlow<StorageStats?>(null)
    val storageStats = _storageStats.asStateFlow()

    // --- Multi-select ---
    private val _selectedFiles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFiles = _selectedFiles.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode = _isSelectionMode.asStateFlow()

    // --- Request ID to file path mapping ---
    private val pathToRequestId = mutableMapOf<String, String>()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as P2PClientService.LocalBinder
            p2pService = binder.getService()
            isBound = true
            
            viewModelScope.launch {
                p2pService?.clientFlow?.collect { client ->
                    if (client != null) {
                        launch {
                            client.connectionStatus.collect { status ->
                                _connectionStatus.value = status
                                if (status == RemoteConnectionStatus.CONNECTED && _remoteFiles.value.isEmpty()) {
                                    navigateTo("")
                                    fetchStorageStats()
                                }
                            }
                        }
                        launch {
                            client.remoteFiles.collect { files ->
                                _remoteFiles.value = files
                            }
                        }
                        launch {
                            client.error.collect { clientError ->
                                if (clientError != null) {
                                    _error.value = clientError
                                }
                            }
                        }
                        launch {
                            client.storageStats.collect { stats ->
                                if (stats != null) {
                                    _storageStats.value = stats
                                }
                            }
                        }
                        launch {
                            client.deleteResult.collect { result ->
                                if (result != null) {
                                    if (result.first) {
                                        // Delete succeeded — refresh
                                        navigateTo(_currentPath.value)
                                        fetchStorageStats()
                                    }
                                }
                            }
                        }
                    } else {
                        _connectionStatus.value = RemoteConnectionStatus.IDLE
                        _remoteFiles.value = emptyList()
                        _storageStats.value = null
                    }
                }
            }
            
            viewModelScope.launch {
                p2pService?.downloadProgress?.collect { progress ->
                    _downloadProgress.value = progress
                }
            }

            viewModelScope.launch {
                p2pService?.completedDownloads?.collect { downloads ->
                    _completedDownloads.value = downloads
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            p2pService = null
            isBound = false
        }
    }

    init {
        val intent = Intent(application, P2PClientService::class.java)
        application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    // ═══════════════════════════════════════════════════════════════════
    // CONNECTION
    // ═══════════════════════════════════════════════════════════════════

    fun updateShareCode(code: String) {
        _shareCode.value = code.uppercase()
    }

    fun updatePassword(password: String) {
        _password.value = password
    }

    fun updateUsername(username: String) {
        _username.value = username
    }

    fun connect() {
        val code = _shareCode.value
        val password = _password.value
        val username = _username.value
        if (code.length < 5) {
            _error.value = "Invalid ShareCode"
            return
        }
        if (password.isBlank()) {
            _error.value = "Password is required"
            return
        }

        _error.value = null
        val relayUrl = BuildConfig.RELAY_BASE_URL

        if (isBound) {
            p2pService?.startClient(code, relayUrl, username.ifBlank { "admin" }, password)
        } else {
            _error.value = "P2P Service not available"
        }
    }

    fun disconnect() {
        p2pService?.stopClient()
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
        _searchQuery.value = ""
        _storageStats.value = null
    }

    // ═══════════════════════════════════════════════════════════════════
    // FILE NAVIGATION
    // ═══════════════════════════════════════════════════════════════════

    fun navigateTo(path: String) {
        _currentPath.value = path
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
        p2pService?.clientFlow?.value?.sendRequest("/api/files?path=$path", type = "files")
    }

    fun refresh() {
        navigateTo(_currentPath.value)
        fetchStorageStats()
    }

    // ═══════════════════════════════════════════════════════════════════
    // SEARCH & SORT
    // ═══════════════════════════════════════════════════════════════════

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
    }

    // ═══════════════════════════════════════════════════════════════════
    // MULTI-SELECT
    // ═══════════════════════════════════════════════════════════════════

    fun enterSelectionMode() {
        _isSelectionMode.value = true
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedFiles.value = emptySet()
    }

    fun toggleFileSelection(path: String) {
        val current = _selectedFiles.value.toMutableSet()
        if (current.contains(path)) current.remove(path) else current.add(path)
        _selectedFiles.value = current
        if (current.isEmpty()) _isSelectionMode.value = false
    }

    fun selectAll() {
        _selectedFiles.value = _remoteFiles.value.filter { !it.isDirectory }.map { it.path }.toSet()
    }

    fun clearSelection() {
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
    }

    // ═══════════════════════════════════════════════════════════════════
    // DOWNLOAD
    // ═══════════════════════════════════════════════════════════════════

    fun downloadFile(file: RemoteFile) {
        if (file.isDirectory) return
        val requestId = java.util.UUID.randomUUID().toString()
        pathToRequestId[file.path] = requestId
        p2pService?.clientFlow?.value?.sendRequest(
            path = "/api/download?path=${file.path}",
            type = "download",
            requestId = requestId
        )
    }

    fun downloadSelected() {
        val files = _remoteFiles.value.filter { _selectedFiles.value.contains(it.path) && !it.isDirectory }
        files.forEach { downloadFile(it) }
        exitSelectionMode()
    }

    fun getFileProgress(path: String): Float? {
        val reqId = pathToRequestId[path] ?: return null
        return _downloadProgress.value[reqId]
    }

    fun isFileDownloaded(remotePath: String): CompletedDownload? {
        val name = remotePath.substringAfterLast("/")
        return _completedDownloads.value.find { it.name == name }
    }

    // ═══════════════════════════════════════════════════════════════════
    // OPEN / SHARE
    // ═══════════════════════════════════════════════════════════════════

    fun openFile(file: File) {
        val context = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e("RemoteVault", "Failed to open file: ${e.message}", e)
            Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(file: File) {
        val context = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share file").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            Log.e("RemoteVault", "Failed to share file: ${e.message}", e)
            Toast.makeText(context, "Failed to share file", Toast.LENGTH_SHORT).show()
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    // DELETE
    // ═══════════════════════════════════════════════════════════════════

    fun deleteRemoteFile(path: String) {
        val bodyJson = com.google.gson.Gson().toJson(mapOf("path" to path))
        val bodyB64 = Base64.getEncoder().encodeToString(bodyJson.toByteArray(Charsets.UTF_8))
        
        p2pService?.clientFlow?.value?.sendRequest(
            path = "/api/delete",
            method = "POST",
            type = "delete",
            headers = mapOf("Content-Type" to "application/json"),
            bodyBase64 = bodyB64
        )
    }

    fun uploadFile(uri: android.net.Uri, context: android.content.Context) {
        val cr = context.contentResolver
        var fileName = "uploaded_file"
        cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx != -1) {
                    fileName = cursor.getString(idx)
                }
            }
        }
        
        val currentPath = _currentPath.value
        p2pService?.clientFlow?.value?.uploadFile(uri, fileName, currentPath, context)
    }

    // ═══════════════════════════════════════════════════════════════════
    // STORAGE STATS
    // ═══════════════════════════════════════════════════════════════════

    private fun fetchStorageStats() {
        p2pService?.clientFlow?.value?.sendRequest("/api/storage", type = "storage")
    }

    // ═══════════════════════════════════════════════════════════════════
    // UTILITY
    // ═══════════════════════════════════════════════════════════════════

    fun clearError() {
        _error.value = null
    }

    override fun onCleared() {
        super.onCleared()
        if (isBound) {
            getApplication<Application>().unbindService(serviceConnection)
            isBound = false
        }
    }
}
