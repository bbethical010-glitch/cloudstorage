package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2
import com.pratham.cloudstorage.ui_v2.screens.SetupFlowV2
import com.pratham.cloudstorage.ui_v2.screens.SettingsScreenV2
import com.pratham.cloudstorage.ui_v2.screens.StorageDisconnectedScreenV2
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Review screenshots for the Graphite Signal phases, both themes. Opt-in only:
 *   ./gradlew :app:testDebugUnitTest -PgraphiteShots
 * Images: app/build/outputs/roborazzi/. These are for owner review, not a pixel gate.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h1500dp-xxhdpi")
class GraphiteG0Shots {
    @get:org.junit.Rule val still = StillAnimations()


    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g0/${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) { content() }
            }
        }
    }

    @Test fun home() {
        for (running in listOf(false, true)) {
            shot(if (running) "home_on" else "home_off") {
                HomeScreenV2(
                    isNodeRunning = running, isNodeStarting = false,
                    tunnelStatus = if (running) "Connected" else "Offline", shareCode = "842910",
                    consoleUrl = if (running) "https://relay.example/node/demo" else null,
                    folderUri = null, cpu = "2%", memory = "142 MB", speed = "0 KB/s", recentEvents = emptyList(),
                    onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> },
                    onNavigateToFiles = {}, onNavigateToTransfers = {}, onNavigateToShared = {}, onNavigateToVault = {}
                )
            }
        }
    }

    @Test fun settings() = shot("settings") {
        SettingsScreenV2(
            guestAccessEnabled = false, memoryMode = "Balanced", relayBaseUrl = "https://relay.example",
            onToggleGuestAccess = {}, onSetMemoryMode = {}, themeMode = ThemeMode.SYSTEM, onSetThemeMode = {},
            onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {},
            onOpenNotificationSettings = {}, onManageUsers = {}
        )
    }

    @Test fun transfers() = shot("transfers") {
        TransfersScreenV2(
            snapshot = TransferSnapshot(listOf(
                TransferItem("up", "trip-photos.zip", 268_800_000, 640_000_000, false, 0, status = TransferStatus.ACTIVE),
                TransferItem("down", "Q4-report.pdf", 1_700_000, 2_400_000, true, 0, status = TransferStatus.ACTIVE),
                TransferItem("done", "IMG_2048.jpg", 5_100_000, 5_100_000, false, 0, status = TransferStatus.COMPLETED),
                TransferItem("fail", "site-walkthrough.mp4", 259_600_000, 412_000_000, false, 0, status = TransferStatus.FAILED)
            )),
            onCancelTransfer = {}, onClearHistory = {}
        )
    }

    @Test fun setup() = shot("setup") {
        SetupFlowV2(folderUri = null, hasPasswordSet = false, onSelectFolder = {}, onSetPassword = { _, _ -> }, onComplete = {})
    }

    @Test fun folderMissing() = shot("folder_missing") {
        StorageDisconnectedScreenV2(onSelectFolder = {}, onRetry = {})
    }
}
