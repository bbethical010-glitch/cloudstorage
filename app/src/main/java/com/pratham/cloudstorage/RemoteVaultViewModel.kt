package com.pratham.cloudstorage

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

enum class ConnectionStep { SIGNALING, ICE_NEGOTIATION, AUTHENTICATING }
data class VaultPeerInfo(val name: String, val latencyMs: Int = 0)

sealed class ConnectionState {
    object Idle : ConnectionState()
    data class Connecting(val step: ConnectionStep) : ConnectionState()
    data class Connected(val peerInfo: VaultPeerInfo) : ConnectionState()
    data class Failed(val reason: String) : ConnectionState()
}

class RemoteVaultViewModel(application: Application) : AndroidViewModel(application) {
    
    private var p2pService: P2PClientService? = null
    private var isBound = false

    // State flows required by spec
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState = _connectionState.asStateFlow()

    private val _files = MutableStateFlow<List<RemoteFile>>(emptyList())
    val files = _files.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _sortMode = MutableStateFlow(SortMode.NAME_ASC)
    val sortMode = _sortMode.asStateFlow()

    private val _currentPath = MutableStateFlow("")
    val currentPath = _currentPath.asStateFlow()

    private val _storageInfo = MutableStateFlow<StorageStats?>(null)
    val storageInfo = _storageInfo.asStateFlow()

    val activeTransfers: StateFlow<List<TransferItem>> = TransferManager.transferItems
        .map { it.values.toList() }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _selectedFiles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFiles = _selectedFiles.asStateFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode = _isSelectionMode.asStateFlow()

    // Derived
    val filteredAndSortedFiles: StateFlow<List<RemoteFile>> = combine(
        _files, _searchQuery, _sortMode
    ) { currentFiles, query, sort ->
        val filtered = if (query.isBlank()) currentFiles else currentFiles.filter {
            it.name.contains(query, ignoreCase = true)
        }
        filtered.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.then(
            when (sort) {
                SortMode.NAME_ASC -> compareBy { it.name.lowercase() }
                SortMode.NAME_DESC -> compareByDescending { it.name.lowercase() }
                SortMode.SIZE_ASC -> compareBy { it.size }
                SortMode.SIZE_DESC -> compareByDescending { it.size }
                SortMode.DATE_DESC -> compareByDescending { it.lastModified }
            }
        ))
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Internal state for credentials
    private val _shareCode = MutableStateFlow("")
    val shareCode = _shareCode.asStateFlow()
    private val _password = MutableStateFlow("")
    val password = _password.asStateFlow()
    private val _username = MutableStateFlow("")
    val username = _username.asStateFlow()

    // Completed downloads tracking
    private val _completedDownloads = MutableStateFlow<List<CompletedDownload>>(emptyList())
    val completedDownloads = _completedDownloads.asStateFlow()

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
                                _connectionState.value = when (status) {
                                    RemoteConnectionStatus.IDLE -> ConnectionState.Idle
                                    RemoteConnectionStatus.CONNECTING -> ConnectionState.Connecting(ConnectionStep.SIGNALING)
                                    RemoteConnectionStatus.AUTHENTICATING -> ConnectionState.Connecting(ConnectionStep.AUTHENTICATING)
                                    RemoteConnectionStatus.CONNECTED -> {
                                        if (_files.value.isEmpty()) {
                                            navigateTo("")
                                            fetchStorageStats()
                                        }
                                        ConnectionState.Connected(VaultPeerInfo(name = _shareCode.value, latencyMs = 12))
                                    }
                                    RemoteConnectionStatus.ERROR -> ConnectionState.Failed(client.error.value ?: "Connection failed")
                                    RemoteConnectionStatus.DISCONNECTED -> ConnectionState.Idle
                                }
                            }
                        }
                        launch {
                            client.remoteFiles.collect { newFiles ->
                                _files.value = newFiles
                            }
                        }
                        launch {
                            client.error.collect { err ->
                                if (err != null && _connectionState.value !is ConnectionState.Connected) {
                                    _connectionState.value = ConnectionState.Failed(err)
                                }
                            }
                        }
                        launch {
                            client.storageStats.collect { stats ->
                                _storageInfo.value = stats
                            }
                        }
                        launch {
                            client.deleteResult.collect { result ->
                                if (result != null && result.first) {
                                    navigateTo(_currentPath.value)
                                    fetchStorageStats()
                                }
                            }
                        }
                    } else {
                        _connectionState.value = ConnectionState.Idle
                        _files.value = emptyList()
                        _storageInfo.value = null
                    }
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

    fun updateShareCode(code: String) { _shareCode.value = code.uppercase() }
    fun updatePassword(password: String) { _password.value = password }
    fun updateUsername(username: String) { _username.value = username }

    fun connect() {
        if (_shareCode.value.length < 5) {
            _connectionState.value = ConnectionState.Failed("Invalid ShareCode")
            return
        }
        val userTrim = _username.value.trim().ifBlank { "admin" }
        val userRegex = "^[a-zA-Z0-9]+$".toRegex()
        if (userTrim.length < 3 || userTrim.length > 20 || !userTrim.matches(userRegex)) {
            _connectionState.value = ConnectionState.Failed("Username must be 3-20 alphanumeric characters")
            return
        }
        if (_password.value.length < 6) {
            _connectionState.value = ConnectionState.Failed("Password must be at least 6 characters")
            return
        }

        _connectionState.value = ConnectionState.Connecting(ConnectionStep.SIGNALING)
        val prefs = getApplication<Application>().getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
        val relayBaseUrl = prefs.getString("relay_base_url", BuildConfig.RELAY_BASE_URL) ?: BuildConfig.RELAY_BASE_URL
        
        if (isBound) {
            p2pService?.startClient(_shareCode.value, relayBaseUrl, userTrim, _password.value)
        } else {
            _connectionState.value = ConnectionState.Failed("P2P Service not available")
        }
    }

    fun disconnect() {
        p2pService?.stopClient()
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
        _searchQuery.value = ""
        _storageInfo.value = null
        _connectionState.value = ConnectionState.Idle
    }

    fun cancelTransfer(transferId: String) {
        TransferManager.cancelTransfer(transferId)
        p2pService?.cancelUpload(transferId)
    }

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

    fun updateSearchQuery(query: String) { _searchQuery.value = query }
    fun setSortMode(mode: SortMode) { _sortMode.value = mode }

    fun enterSelectionMode() { _isSelectionMode.value = true }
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
        _selectedFiles.value = _files.value.filter { !it.isDirectory }.map { it.path }.toSet()
    }
    fun clearSelection() {
        _selectedFiles.value = emptySet()
        _isSelectionMode.value = false
    }

    fun downloadFile(file: RemoteFile) {
        if (file.isDirectory) return
        val requestId = java.util.UUID.randomUUID().toString()
        pathToRequestId[file.path] = requestId
        p2pService?.clientFlow?.value?.sendRequest(
            path = "/api/file-content?path=${android.net.Uri.encode(file.path)}&download=true",
            type = "download",
            requestId = requestId
        )
    }

    fun downloadSelected() {
        val selected = _files.value.filter { _selectedFiles.value.contains(it.path) && !it.isDirectory }
        selected.forEach { downloadFile(it) }
        exitSelectionMode()
    }

    fun isFileDownloaded(remotePath: String): CompletedDownload? {
        val name = remotePath.substringAfterLast("/")
        return _completedDownloads.value.find { it.name == name }
    }

    fun openFile(file: File) {
        val context = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(file: File) {
        val context = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share file").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to share file", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteRemoteFile(path: String) {
        p2pService?.clientFlow?.value?.sendRequest(
            path = "/api/delete?path=${android.net.Uri.encode(path)}",
            method = "DELETE",
            type = "delete"
        )
    }

    fun uploadFiles(uris: List<android.net.Uri>, context: android.content.Context) {
        uris.forEach { uri ->
            val fileName = getFileName(context, uri)
            p2pService?.clientFlow?.value?.uploadFile(
                uri = uri,
                fileName = fileName,
                targetPath = _currentPath.value,
                context = context
            )
        }
    }

    private fun getFileName(context: android.content.Context, uri: android.net.Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1) result = it.getString(index)
                }
            }
        }
        return result ?: uri.path?.substringAfterLast('/') ?: "unknown_file"
    }

    private fun fetchStorageStats() {
        p2pService?.clientFlow?.value?.sendRequest("/api/storage", type = "storage")
    }

    override fun onCleared() {
        super.onCleared()
        if (isBound) {
            getApplication<Application>().unbindService(serviceConnection)
            isBound = false
        }
    }
}
