package com.pratham.cloudstorage

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.pratham.cloudstorage.ui.theme.ESCTheme

class NativeTransfersScreenshotTest {
    @PreviewTest
    @Preview(name = "Transfers mixed outcomes", widthDp = 360, heightDp = 900, fontScale = 1.3f)
    @Composable
    fun mixedOutcomes() {
        ESCTheme {
            NativeTransfersContent(TransferSnapshot(listOf(
                TransferItem("fixture-waiting", "Sample upload.txt", 100, 100, false, 0,
                    TransferSource.HOST_API, TransferStatus.WAITING, canCancel = true),
                TransferItem("fixture-interrupted", "Sample download.bin", 65_536, -1, true, 0,
                    TransferSource.WEBRTC, TransferStatus.INTERRUPTED)
            )), "ACTIVE", "Reconnecting", {}, {})
        }
    }
}
