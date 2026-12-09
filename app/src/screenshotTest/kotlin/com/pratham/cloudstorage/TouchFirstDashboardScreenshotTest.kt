package com.pratham.cloudstorage

import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2

@PreviewTest
@Preview(
    name = "Dashboard idle",
    showBackground = true,
    widthDp = 412,
    heightDp = 915
)
@androidx.compose.runtime.Composable
fun touchFirstDashboardIdleScreenshot() {
    EnablitThemeV2 {
        HomeScreenV2(
            isNodeRunning = false,
            isNodeStarting = false,
            tunnelStatus = "Offline",
            shareCode = "842910",
            folderUri = null,
            cpu = "2%",
            memory = "142 MB",
            speed = "0 KB/s",
            recentEvents = emptyList(),
            onToggleNode = {},
            onSelectFolder = {},
            onCopyCode = {},
            onShareInvite = { _, _ -> },
            onNavigateToFiles = {},
            onNavigateToTransfers = {},
            onNavigateToShared = {},
            onNavigateToVault = {}
        )
    }
}

