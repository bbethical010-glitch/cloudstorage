package com.pratham.cloudstorage.viewmodels

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ServerService
import com.pratham.cloudstorage.TunnelStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class NodeUiState(
    val isRunning: Boolean = false,
    val isStarting: Boolean = false,
    val shareCode: String = "",
    val tunnelStatus: TunnelStatus = TunnelStatus.Offline,
    val activePeersCount: Int = 0,
    val relayBaseUrl: String = "",
    val publicUrl: String = "",
    val storageRootName: String = "No Folder Selected",
    val usedBytes: Long = 0,
    val totalBytes: Long = 0,
    val pingMs: Long? = null,
    val healthCpu: String = "0%",
    val healthMem: String = "0 MB",
    val healthIo: String = "Idle"
)

class NodeViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("easystorage_prefs", Context.MODE_PRIVATE)
    
    private val _uiState = MutableStateFlow(NodeUiState())
    val uiState: StateFlow<NodeUiState> = _uiState.asStateFlow()

    init {
        // Init initial values from prefs
        val savedCode = prefs.getString("share_code", null) ?: generateCode().also {
            prefs.edit().putString("share_code", it).apply()
        }
        val relayUrl = prefs.getString("relay_base_url", BuildConfig.RELAY_BASE_URL) ?: BuildConfig.RELAY_BASE_URL
        
        _uiState.update { it.copy(
            shareCode = savedCode,
            relayBaseUrl = relayUrl,
            publicUrl = "$relayUrl/node/$savedCode",
            storageRootName = resolveFolderName(prefs.getString("selected_uri", null))
        ) }

        // Start polling health metrics and observing ServerService
        observeServer()
        pollHealthMetrics()
    }

    private fun observeServer() {
        viewModelScope.launch {
            // Tunnel Status
            launch {
                ServerService.tunnelStatusFlow.collect { status ->
                    _uiState.update { it.copy(tunnelStatus = status, isRunning = ServerService.isServiceRunning) }
                }
            }
            // Peers
            launch {
                ServerService.connectedPeersFlow.collect { peers ->
                    _uiState.update { it.copy(activePeersCount = peers.size) }
                }
            }
            // Ping
            launch {
                ServerService.relayPingMsFlow.collect { ping ->
                    _uiState.update { it.copy(pingMs = ping) }
                }
            }
        }
    }

    private fun pollHealthMetrics() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (true) {
                if (ServerService.isServiceRunning) {
                    // Update storage stats
                    val uriStr = prefs.getString("selected_uri", null)
                    if (uriStr != null) {
                        try {
                            val uri = Uri.parse(uriStr)
                            val docFile = DocumentFile.fromTreeUri(getApplication(), uri)
                            if (docFile != null && docFile.exists()) {
                                // Simplified fast check for demo, real calculation takes longer
                                _uiState.update { it.copy(usedBytes = 100 * 1024 * 1024, totalBytes = 500 * 1024 * 1024 * 1024L) }
                            }
                        } catch (e: Exception) {}
                    }
                }
                _uiState.update { it.copy(isRunning = ServerService.isServiceRunning) }
                delay(2000)
            }
        }
    }

    fun toggleServer() {
        val isRunning = ServerService.isServiceRunning
        val intent = Intent(getApplication(), ServerService::class.java)
        if (isRunning) {
            _uiState.update { it.copy(isRunning = false) }
            getApplication<Application>().stopService(intent)
        } else {
            _uiState.update { it.copy(isStarting = true) }
            getApplication<Application>().startForegroundService(intent)
            viewModelScope.launch {
                delay(1000)
                _uiState.update { it.copy(isStarting = false, isRunning = true) }
            }
        }
    }

    fun updateStorageUri(uri: Uri) {
        prefs.edit().putString("selected_uri", uri.toString()).apply()
        _uiState.update { it.copy(storageRootName = resolveFolderName(uri.toString())) }
    }

    private fun resolveFolderName(uriStr: String?): String {
        if (uriStr == null) return "No Folder Selected"
        return try {
            val doc = DocumentFile.fromTreeUri(getApplication(), Uri.parse(uriStr))
            doc?.name ?: "Unknown"
        } catch (e: Exception) {
            "Error"
        }
    }

    private fun generateCode(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return (1..6).map { chars.random() }.joinToString("")
    }
}
