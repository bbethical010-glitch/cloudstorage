package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.theme.*
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AndroidErrorCatalog
import com.pratham.cloudstorage.RelayDiagnostics
import com.pratham.cloudstorage.ServerService
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard

/** Explains why remote access is not working right now; hidden while connected or stopped. */
@Composable
fun RelayIssueCardV2(isNodeRunning: Boolean, modifier: Modifier = Modifier) {
    val status by ServerService.tunnelStatusFlow.collectAsState()
    val diagnostics by RelayDiagnostics.state.collectAsState()
    val online = rememberDeviceOnline()
    val issue = AndroidErrorCatalog.relayIssue(
        nodeRunning = isNodeRunning,
        status = status,
        category = diagnostics.lastExceptionMessage,
        dnsFailed = diagnostics.dnsError.isNotBlank(),
        deviceOnline = online,
    ) ?: return

    BrutalistCard(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        backgroundColor = GraphiteTheme.colors.surface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = Icons.Filled.CloudOff, contentDescription = "Remote access problem", tint = GraphiteTheme.colors.error)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = issue.title.uppercase(), color = GraphiteTheme.colors.text, fontWeight = FontWeight.Bold)
                Text(text = issue.guidance, color = GraphiteTheme.colors.text)
            }
        }
    }
}

@Composable
private fun rememberDeviceOnline(): Boolean {
    val context = LocalContext.current
    val connectivity = remember { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    val online = remember { mutableStateOf(isOnline(connectivity)) }
    DisposableEffect(connectivity) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online.value = isOnline(connectivity) }
            override fun onLost(network: Network) { online.value = isOnline(connectivity) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { online.value = isOnline(connectivity) }
        }
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { connectivity.unregisterNetworkCallback(callback) } }
    }
    return online.value
}

private fun isOnline(connectivity: ConnectivityManager): Boolean = runCatching {
    connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(true)
