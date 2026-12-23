package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.screens.OperationErrorCardV2
import com.pratham.cloudstorage.ui_v2.screens.StorageDisconnectedScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavItem
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.screens.AppTabV2
import com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3 review shots (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h2400dp-xxhdpi")
class GraphiteG3Shots {
    @get:org.junit.Rule val still = StillAnimations()

    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g3/${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) { content() }
            }
        }
    }

    @Test fun errorSurfaces() = shot("errors") {
        Column(Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OperationErrorCardV2(AndroidOperationErrorV2(AndroidOperationV2.UPLOAD, "java.io.IOException: EIO (synthetic)"), onRetry = {}, onDismiss = {})
            OperationErrorCardV2(AndroidOperationErrorV2(AndroidOperationV2.HOST_START, "no internet: network is unreachable"), onRetry = {}, onDismiss = {})
            ProblemCard(AndroidErrorKind.RELAY_UNREACHABLE.problem(), AppProblem("Waking up", "TEST"), details = "Error · connection_failure")
            ProblemCard(NoticeKind.BATTERY.problem(), null)
            ProblemCard(NoticeKind.UPDATE_REQUIRED.problem(), null)
        }
    }

    @Test fun folderMissing() = shot("folder_missing") { StorageDisconnectedScreenV2(onSelectFolder = {}, onRetry = {}, lastKnownLocation = "Docs/Share") }

    private val events = listOf(
        AuditEvent(actor = "owner", action = AuditAction.LOGIN_SUCCESS, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS),
        AuditEvent(actor = "owner", action = AuditAction.FILE_UPLOAD, path = "Photos/beach.jpg", sizeBytes = 2_400_000, durationMs = 900, status = AuditStatus.SUCCESS),
        AuditEvent(actor = "owner", action = AuditAction.SHARE_CREATED, path = "Photos", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS),
    )

    @Composable private fun HomeWithNav(running: Boolean, weather: WeatherState, fontScale: Float = 1f) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
            Column(Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg)) {
                HomeScreenV2(
                    isNodeRunning = running, isNodeStarting = false, tunnelStatus = when { !running -> "Stopped"; weather == WeatherState.Waiting -> "Connecting"; else -> "Connected" },
                    shareCode = "7KQ29F4M", consoleUrl = if (running) "https://enablit.onrender.com/#/c/7KQ29F4M" else null,
                    folderUri = android.net.Uri.parse("content://x/tree/primary%3ADocs%2FEnablit"),
                    cpu = "12%", memory = "184 MB", speed = "2.4 MB/s", recentEvents = if (running) events else emptyList(),
                    onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> },
                    onNavigateToFiles = {}, onNavigateToTransfers = {}, onNavigateToShared = {}, onNavigateToVault = {},
                    modifier = Modifier.height(if (fontScale > 1f) 1500.dp else 1180.dp), weather = weather,
                )
                GNavBar(AppTabV2.entries.filter { it.inNavBar }.map { GNavItem(it, it.label, it.icon, if (it == AppTabV2.Transfers) 2 else 0) }, AppTabV2.Host, {})
            }
        }
    }

    @Test fun homeOff() = shot("home_off") { HomeWithNav(running = false, weather = WeatherState.Off) }
    @Test fun homeOn() = shot("home_on") { HomeWithNav(running = true, weather = WeatherState.On) }
    @Test fun homeWaitingLargeText() = shot("home_waiting_2x") { HomeWithNav(running = true, weather = WeatherState.Waiting, fontScale = 2f) }
}
