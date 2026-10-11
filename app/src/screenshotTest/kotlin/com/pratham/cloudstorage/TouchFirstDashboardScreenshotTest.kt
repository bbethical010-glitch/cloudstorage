package com.pratham.cloudstorage

import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.pratham.cloudstorage.ui.theme.ESCTheme

@PreviewTest
@Preview(
    name = "Dashboard idle",
    showBackground = true,
    widthDp = 412,
    heightDp = 915
)
@androidx.compose.runtime.Composable
fun touchFirstDashboardIdleScreenshot() {
    ESCTheme {
        TouchFirstDashboard(
            isNodeRunning = false,
            isNodeStarting = false,
            selectedUri = null,
            shareCode = "PREVIEW-NODE",
            relayBaseUrl = "https://relay.example",
            tunnelStatus = TunnelStatus.Offline.name,
            cpu = "Not sampled",
            memory = "Not sampled",
            ping = "Not measured",
            io = "Not sampled",
            recentEvents = emptyList(),
            guestAccessEnabled = false,
            memoryMode = "Balanced",
            onToggleNode = {},
            onSelectFolder = {},
            onUpdateRelayBaseUrl = {},
            onToggleGuestAccess = {},
            onSetMemoryMode = {},
            onResetPassword = {},
            onShareInvite = {},
            onScanDocument = {},
            onScanQr = {},
            onOpenBattery = {},
            onOpenNotifications = {}
        )
    }
}
