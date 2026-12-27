package com.pratham.cloudstorage.ui_v2.components.weather

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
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
import com.pratham.cloudstorage.ui_v2.components.graphite.GLift
import com.pratham.cloudstorage.ui_v2.components.graphite.hardShadow
import com.pratham.cloudstorage.ui_v2.screens.weatherPlace
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/**
 * Home's core control (P2): the weather shows the cloud's real state, and the whole card is the start/stop
 * button, exactly as the bonfire was (same callback, TalkBack action: "turn your cloud on" / "turn your cloud off").
 */
@Composable
fun WeatherNodeControl(
    weather: WeatherState,
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /** Overrides the state's own hint (Home passes live progress while files move). */
    hint: String? = null,
) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Dialog)
    val shownHint = hint ?: weather.hint
    // The whole hero toggles the cloud. When the hint talks about something else (reconnecting, Wi-Fi only…),
    // still say what a tap does, so a tap never turns the cloud off by surprise.
    val tapCue = when {
        isNodeStarting || weather == WeatherState.On || weather == WeatherState.Off -> null
        isNodeRunning -> "Tap to turn it off"
        else -> "Tap to turn it on"
    }
    // Press feedback on the same frame as the touch: the card sinks into its shadow and the phone ticks, so a tap is felt
    // before the cloud's state changes (the state itself follows at once too; see NodeToggleFeedback).
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val sink by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 60 else 120),
        label = "cloud-press",
    )
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hardShadow(c.hardShadow, GLift.Dialog, GraphiteRadius.Dialog)
            .graphicsLayer { translationX = sink * GLift.Dialog.toPx(); translationY = sink * GLift.Dialog.toPx() }
            .clip(shape)
            .background(when { weather == WeatherState.NoFolder -> c.tintRed; isNodeRunning || isNodeStarting -> c.tintBlue; else -> c.surface })
            .border(GraphiteStroke.Emphasis, c.outline, shape)
            .clickable(
                interactionSource = interaction,
                indication = rememberRipple(color = c.primary),
                role = Role.Button,
                // TalkBack: "Double-tap to turn your cloud off" instead of only reading the status text.
                onClickLabel = if (isNodeRunning) "turn your cloud off" else "turn your cloud on",
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onToggle()
                }
            )
            .heightIn(min = 132.dp)
            .padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WeatherElement(weather, Modifier.weatherPlace(), size = 108.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(weather.line, style = EnablitTypographyV2.titleLarge, color = c.text, modifier = Modifier.semantics { heading() })
            Text(shownHint, style = EnablitTypographyV2.bodyMedium, color = c.text)
            if (tapCue != null) Text(tapCue, style = EnablitTypographyV2.labelMedium, color = c.text)
        }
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
