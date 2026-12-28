package com.pratham.cloudstorage

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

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
