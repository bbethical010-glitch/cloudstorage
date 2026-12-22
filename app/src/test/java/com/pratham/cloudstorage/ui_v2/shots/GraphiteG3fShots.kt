package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.RemoteClientSnapshot
import com.pratham.cloudstorage.RemoteConnectionStatus
import com.pratham.cloudstorage.RemoteFile
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import com.pratham.cloudstorage.ui_v2.screens.QrScannerPairingScreenV2
import com.pratham.cloudstorage.ui_v2.screens.RemoteScreenV2
import com.pratham.cloudstorage.ui_v2.screens.SharedAccessControlScreenV2
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3f review shots, both themes (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class GraphiteG3fShots {
    @get:org.junit.Rule val still = StillAnimations()

    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g3/f_${name}_${mode.name.lowercase()}.png") { EnablitThemeV2(themeMode = mode) { content() } }
        }
    }
    private val now = System.currentTimeMillis()
    private val root = CanonicalStoragePath.parse("")
    private fun doc(id: String, name: String, dir: Boolean = false, size: Long = 0, mime: String = "application/octet-stream", ago: Long = 0) =
        NativeFileEntry(root.child(name), NativeDocument(id, name, dir, size, now - ago, mime, canRename = true, canDelete = true))

    @Test fun screens() {
        shot("files") {
            FilesScreenV2(
                state = NativeFilesState(path = root, folder = NativeFolder(root, NativeDocument("root", "Storage", true), listOf(
                    doc("1", "Photos", dir = true), doc("2", "SecureVault", dir = true),
                    doc("3", "Resume.pdf", size = 188_000, mime = "application/pdf", ago = 86_400_000),
                    doc("4", "beach.jpg", size = 2_400_000, mime = "image/jpeg"),
                    doc("5", "Notes.txt", size = 2_048, mime = "text/plain", ago = 9 * 86_400_000L)))),
                folderUri = Uri.parse("content://x/tree/primary%3ADocs"),
                onNavigate = {}, onRefresh = {}, onCreateFolder = {}, onRename = { _, _ -> }, onDelete = {}, onOpen = {},
                onSelectStorageFolder = {}, onUploadFile = {}, onBack = {})
        }
        shot("activity") {
            TransfersScreenV2(TransferSnapshot(listOf(
                TransferItem("a", "holiday.mov", 62_000_000, 140_000_000, false, now, status = TransferStatus.ACTIVE, speedBps = 1_800_000),
                TransferItem("b", "Resume.pdf", 188_000, 188_000, false, now, status = TransferStatus.COMPLETED),
                TransferItem("c", "big.zip", 10_000_000, 90_000_000, true, now, status = TransferStatus.INTERRUPTED),
                TransferItem("d", "notes.txt", 2_048, 2_048, false, now, status = TransferStatus.NEEDS_REVIEW))), onCancelTransfer = {}, onClearHistory = {})
        }
        shot("activity_2x") {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                TransfersScreenV2(TransferSnapshot(listOf(
                    TransferItem("a", "holiday.mov", 62_000_000, 140_000_000, false, now, status = TransferStatus.ACTIVE, speedBps = 1_800_000),
                    TransferItem("c", "big.zip", 10_000_000, 90_000_000, true, now, status = TransferStatus.INTERRUPTED),
                    TransferItem("d", "notes.txt", 2_048, 2_048, false, now, status = TransferStatus.NEEDS_REVIEW))), onCancelTransfer = {}, onClearHistory = {})
            }
        }
        shot("sharing") {
            SharedAccessControlScreenV2(shareCode = "7KQ29F4M", onCopyCode = {}, consoleUrl = "https://enablit.onrender.com/#/c/7KQ29F4M",
                onShareInvite = { _, _ -> }, currentFolderPath = "Docs/Enablit", onManageUsers = {})
        }
        shot("remote") {
            RemoteScreenV2(RemoteClientSnapshot(error = "HTTP 401 unauthorized"), onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshFiles = {}, onBack = {})
        }
        shot("remote_connected") {
            RemoteScreenV2(RemoteClientSnapshot(status = RemoteConnectionStatus.CONNECTED, files = listOf(
                RemoteFile("1", "Photos", "Photos", true), RemoteFile("2", "Song.mp3", "Song.mp3", false, 4_100_000, now, "audio/mpeg"))),
                onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshFiles = {}, onBack = {})
        }
        shot("pairing") { QrScannerPairingScreenV2(onScanQr = {}, onManualConnect = {}, onClose = {}) }
    }
}
