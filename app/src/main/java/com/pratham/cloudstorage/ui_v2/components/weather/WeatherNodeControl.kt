package com.pratham.cloudstorage.ui_v2.components.weather

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Home's core control (P2): the weather shows the cloud's real state, and the whole card is the start/stop
 * button, exactly as the bonfire was (same callback, same TalkBack action: "start your cloud" / "stop your cloud").
 */
@Composable
fun WeatherNodeControl(
    weather: WeatherState,
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    val hint = when {
        isNodeStarting -> "Starting your cloud…"
        isNodeRunning -> "Tap to stop your cloud"
        else -> "Tap to start your cloud"
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(GraphiteStroke.Hairline, c.border, shape)
            .clickable(
                role = Role.Button,
                // TalkBack: "Double-tap to stop your cloud" instead of only reading the status text.
                onClickLabel = if (isNodeRunning) "stop your cloud" else "start your cloud",
                onClick = onToggle
            )
            .padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WeatherElement(weather, size = 152.dp)
        Text(
            weather.line,
            style = EnablitTypographyV2.headlineMedium,
            color = c.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(hint, style = EnablitTypographyV2.bodyMedium, color = c.text2, textAlign = TextAlign.Center)
    }
}

/** Whether the phone has a network with internet (live). Used for the "No internet" weather and relay guidance. */
@Composable
fun rememberDeviceOnline(): Boolean {
    if (LocalInspectionMode.current) return true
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
