package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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

    ProblemCard(copy = NoticeKind.BATTERY.problem(), modifier = modifier.fillMaxWidth())
}
