package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pratham.cloudstorage.BackgroundAccess
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.AlertRedV2
import com.pratham.cloudstorage.ui_v2.theme.CharcoalV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitYellowV2
import com.pratham.cloudstorage.ui_v2.theme.FlameRedV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowestV2

/**
 * Shown while the node runs but Android may still pause the app in the background.
 * Device evidence (2026-12-07, vivo / Android 16): without the exemption the app was frozen
 * with the screen off, its wake lock was disabled, and the relay tunnel dropped.
 */
@Composable
fun BackgroundAccessCardV2(isNodeRunning: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val exempt = remember { mutableStateOf(BackgroundAccess.isExempt(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exempt.value = BackgroundAccess.isExempt(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (!isNodeRunning || exempt.value) return

    BrutalistCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = SurfaceContainerLowestV2,
        shadowColor = FlameRedV2,
        shadowOffset = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(imageVector = Icons.Filled.BatteryAlert, contentDescription = null, tint = AlertRedV2)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "ALLOW BACKGROUND ACTIVITY", color = CharcoalV2, fontWeight = FontWeight.Bold)
                    Text(
                        text = "This phone can pause the app soon after you leave it or the screen turns off, " +
                            "which disconnects remote access and fails uploads. Open battery settings and set " +
                            "Easy Storage Cloud to “Unrestricted” (on some phones: “Don’t optimize”). " +
                            "Turning on “Allow background usage” alone is not enough.",
                        color = CharcoalV2
                    )
                }
            }
            BrutalistButton(
                text = "OPEN BATTERY SETTINGS",
                onClick = { BackgroundAccess.openSettings(context) },
                backgroundColor = EnablitYellowV2,
                textColor = CharcoalV2,
                shadowColor = CharcoalV2,
                icon = Icons.Filled.Settings,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
