package com.pratham.cloudstorage

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/** Survives rotation and keeps an export alive when navigating back to the node. */
class DiagnosticsViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    val choosingFile = savedState.getStateFlow("choosingFile", false)

    fun report(): String = captureDiagnosticReport(getApplication())

    fun copy() {
        runCatching {
            val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Easy Storage diagnostics", report()))
        }.onSuccess { _message.value = "Logs copied. Paste them into your support message." }
            .onFailure {
                DebugEventLogger.failure("LOG_COPY", it)
                _message.value = "Could not copy logs. Try Download logs."
            }
    }

    fun prepareDownload(): String {
        savedState["pendingReport"] = report()
        savedState["choosingFile"] = true
        _message.value = "Choose Downloads or another folder, then tap Save."
        return "easy-storage-logs-${Instant.now().toEpochMilli()}.txt"
    }

    fun pickerFailed(error: Throwable) {
        savedState["choosingFile"] = false
        savedState.remove<String>("pendingReport")
        DebugEventLogger.failure("LOG_SAVE_PICKER", error)
        _message.value = "Could not open the file picker. You can use Copy logs instead."
    }

    fun save(uri: Uri?) {
        savedState["choosingFile"] = false
        val snapshot = savedState.remove<String>("pendingReport")
        if (uri == null) {
            _message.value = "Download cancelled. Your captured logs are still available."
            return
        }
        if (snapshot == null) {
            _message.value = "The export snapshot expired. Tap Download logs again."
            return
        }
        _busy.value = true
        _message.value = "Saving logs…"
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    DiagnosticReport.write(snapshot) {
                        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    }
                }
                _message.value = "Logs saved to your chosen location. Attach the .txt file to your message."
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                DebugEventLogger.failure("LOG_SAVE", error)
                _message.value = "Could not save logs (${error.javaClass.simpleName}). Try another folder or Copy logs."
            } finally {
                _busy.value = false
            }
        }
    }

    fun clear() {
        DebugEventLogger.clear()
        RelayDiagnostics.clear()
        DebugEventLogger.log("DIAGNOSTICS_CLEARED reproduce_the_issue_now")
        _message.value = "Logs cleared. Return Home, reproduce the issue, then copy or download."
    }
}

internal fun captureDiagnosticReport(context: Context): String {
    val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
    val root = prefs.getString(MainActivity.PREF_SELECTED_URI, null)
    val grant = runCatching {
        root != null && context.contentResolver.persistedUriPermissions.any {
            it.uri.toString() == root && it.isReadPermission && it.isWritePermission
        }
    }.getOrDefault(false)
    val network = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        if (caps == null) "no active network" else {
            val transports = listOf(
                NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
                NetworkCapabilities.TRANSPORT_CELLULAR to "cellular",
                NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
                NetworkCapabilities.TRANSPORT_VPN to "VPN"
            ).filter { caps.hasTransport(it.first) }.joinToString("+") { it.second }
            "${transports.ifBlank { "other" }} validated=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)} metered=${manager.isActiveNetworkMetered}"
        }
    }.getOrDefault("network snapshot unavailable")
    return DiagnosticReport.create(listOf(
        "App" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}",
        "Android" to "${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}",
        "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Process log started (UTC)" to DebugEventLogger.processStartedAt,
        "Network" to network,
        "Configured relay origin" to DiagnosticRedactor.endpoint(prefs.getString(MainActivity.PREF_RELAY_BASE_URL, BuildConfig.RELAY_BASE_URL).orEmpty()),
        "Tunnel status (service)" to ServerService.tunnelStatusFlow.value.name,
        "Node requested running (preference, not liveness)" to prefs.getBoolean("node_was_running", false).toString(),
        "Owner ready" to runCatching { NodeSecurity.canServe(context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)) }.getOrDefault(false).toString(),
        "Storage selected" to (root != null).toString(),
        "Storage read/write grant" to grant.toString()
    ), RelayDiagnostics.state.value, DebugEventLogger.events.value,
        crashes = listOfNotNull(CrashRecorder.lastCrash(context)) + CrashRecorder.recentExits(context))
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit, model: DiagnosticsViewModel = viewModel()) {
    val events by DebugEventLogger.events.collectAsState()
    val status by ServerService.tunnelStatusFlow.collectAsState()
    val message by model.message.collectAsState()
    val busy by model.busy.collectAsState()
    val choosingFile by model.choosingFile.collectAsState()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), model::save)
    BackHandler(onBack = onBack)
    DiagnosticsContent(events, status.name, message, busy || choosingFile, onBack, model::copy, {
        try { launcher.launch(model.prepareDownload()) } catch (error: Exception) { model.pickerFailed(error) }
    }, model::clear)
}

@Composable
internal fun DiagnosticsContent(
    events: List<String>, status: String, message: String, busy: Boolean,
    onBack: () -> Unit, onCopy: () -> Unit, onDownload: () -> Unit, onClear: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = com.pratham.cloudstorage.ui.theme.Canvas) {
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                TextButton(onClick = onBack) {
                    Text("← Back", color = com.pratham.cloudstorage.ui.theme.Midnight, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Logs & Diagnostics",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = com.pratham.cloudstorage.ui.theme.Ink
                )
                Spacer(Modifier.height(4.dp))
                Text("Live capture • Connection: $status", style = MaterialTheme.typography.titleSmall, color = com.pratham.cloudstorage.ui.theme.InkSecondary)
                Spacer(Modifier.height(4.dp))
                Text("Reproduce the problem, then copy or download this report. It includes device and connection stages. Credentials and file details are never included.", style = MaterialTheme.typography.bodyMedium, color = com.pratham.cloudstorage.ui.theme.InkSecondary)
            }
            item {
                com.pratham.cloudstorage.ui.components.ESCCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        com.pratham.cloudstorage.ui.components.ESCButton(
                            text = "Copy logs",
                            onClick = onCopy,
                            modifier = Modifier.fillMaxWidth()
                        )
                        com.pratham.cloudstorage.ui.components.ESCSecondaryButton(
                            text = if (busy) "Export in progress…" else "Download logs (.txt)",
                            onClick = onDownload,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                        com.pratham.cloudstorage.ui.components.ESCGhostButton(
                            text = "Clear logs",
                            onClick = onClear,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (message.isNotBlank()) {
                            Text(message, style = MaterialTheme.typography.bodyMedium, color = com.pratham.cloudstorage.ui.theme.Midnight)
                        }
                    }
                }
            }
            item {
                Text("Recent Events (${events.size}/200)", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = com.pratham.cloudstorage.ui.theme.Ink)
                Text("Newest first. Logs stay through navigation, but reset when the app process exits. Export before closing the app.", style = MaterialTheme.typography.bodySmall, color = com.pratham.cloudstorage.ui.theme.InkSecondary)
            }
            if (events.isEmpty()) item {
                com.pratham.cloudstorage.ui.components.ESCCard {
                    Text("No events yet. Return Home and start Your Cloud.", style = MaterialTheme.typography.bodyMedium, color = com.pratham.cloudstorage.ui.theme.InkSecondary)
                }
            }
            items(events.asReversed(), key = { it }) { line ->
                Card(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui.theme.ESCRadius.Small),
                    colors = CardDefaults.cardColors(containerColor = com.pratham.cloudstorage.ui.theme.Surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, com.pratham.cloudstorage.ui.theme.BorderLight),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = com.pratham.cloudstorage.ui.theme.Ink, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }
}
