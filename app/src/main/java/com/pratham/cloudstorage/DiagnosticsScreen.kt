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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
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
            clipboard.setPrimaryClip(ClipData.newPlainText("Enablit diagnostics", report()))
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

/** [device] adds the maker and model; [events] is the part of the log to include. */
internal fun captureDiagnosticReport(context: Context, device: Boolean = true, events: List<String> = DebugEventLogger.events.value): String {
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
    return DiagnosticReport.create(listOfNotNull(
        "App" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}",
        "Android" to "${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}",
        if (device) "Device" to "${Build.MANUFACTURER} ${Build.MODEL}" else null,
        "Process log started (UTC)" to DebugEventLogger.processStartedAt,
        "Network" to network,
        "Configured relay origin" to DiagnosticRedactor.endpoint(prefs.getString(MainActivity.PREF_RELAY_BASE_URL, BuildConfig.RELAY_BASE_URL).orEmpty()),
        "Tunnel status (service)" to ServerService.tunnelStatusFlow.value.name,
        "Node requested running (preference, not liveness)" to prefs.getBoolean("node_was_running", false).toString(),
        "Owner ready" to runCatching { NodeSecurity.canServe(context.nodeAuthStore()) }.getOrDefault(false).toString(),
        "Storage selected" to (root != null).toString(),
        "Storage read/write grant" to grant.toString()
    ), RelayDiagnostics.state.value, events,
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
    }, model::clear, onSend = { ProblemReporter.ask(AppProblem("Written by hand", "MANUAL", ProblemKind.MANUAL)) })
}

/**
 * "Report a problem" (G3g, Graphite). Same view model and the same redacted report: copy it, save it as a file, or
 * clear and reproduce. The live event lines are technical by nature, so they sit below the plain explanation.
 */
@Composable
internal fun DiagnosticsContent(
    events: List<String>, status: String, message: String, busy: Boolean,
    onBack: () -> Unit, onCopy: () -> Unit, onDownload: () -> Unit, onClear: () -> Unit, onSend: () -> Unit
) {
    val c = com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme.colors
    val type = com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.bg).statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton(
                    com.pratham.cloudstorage.ui_v2.icons.Lucide.ArrowLeft, "Back to More", onBack, tint = c.text
                )
                Text("Report a problem", style = type.headlineSmall, color = c.text, modifier = Modifier.semantics { heading() })
            }
            Text(
                "Make the problem happen again, then send a report. Every error in the app also has its own “Report this " +
                    "problem”. Passwords, sign-in details and file names are never included.",
                style = type.bodyMedium,
                color = c.text2
            )
        }
        item {
            com.pratham.cloudstorage.ui_v2.components.graphite.GCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.pratham.cloudstorage.ui_v2.components.graphite.GButton(
                        "Send a report", onSend,
                        style = com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle.Primary,
                        icon = com.pratham.cloudstorage.ui_v2.icons.Lucide.Bug, fullWidth = true
                    )
                    com.pratham.cloudstorage.ui_v2.components.graphite.GButton(
                        "Copy logs", onCopy,
                        icon = com.pratham.cloudstorage.ui_v2.icons.Lucide.Copy, fullWidth = true
                    )
                    com.pratham.cloudstorage.ui_v2.components.graphite.GButton(
                        if (busy) "Saving…" else "Download logs", onDownload,
                        icon = com.pratham.cloudstorage.ui_v2.icons.Lucide.Download, enabled = !busy, loading = busy, fullWidth = true
                    )
                    com.pratham.cloudstorage.ui_v2.components.graphite.GButton(
                        "Clear logs", onClear,
                        style = com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle.Tertiary,
                        enabled = !busy, fullWidth = true
                    )
                    if (message.isNotBlank()) {
                        Text(message, style = type.bodySmall, color = c.text2, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            }
        }
        item {
            Text("What happened recently", style = type.titleSmall, color = c.text, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            Text(
                "Newest first, ${events.size} of 200. This list resets when the app closes, so send or copy it first. Connection: $status",
                style = type.bodySmall,
                color = c.text2
            )
        }
        if (events.isEmpty()) item {
            Text("Nothing yet. Go back to Home and turn your cloud on.", style = type.bodyMedium, color = c.text2)
        }
        items(events.asReversed(), key = { it }) { line ->
            Text(
                line,
                style = com.pratham.cloudstorage.ui_v2.theme.GraphiteType.code,
                color = c.text,
                modifier = Modifier.fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius.Input))
                    .background(c.surface)
                    .padding(10.dp)
            )
        }
    }
}
