package com.pratham.cloudstorage

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.NotificationManagerCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.pratham.cloudstorage.ui.theme.ESCTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class NativeTransfersInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun uiAndSystemNotificationShareCancellationAndCompletionState() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Grant the runtime permission ourselves so CI emulators can run this test. Only when it is
            // missing: some OEMs (OnePlus "permission monitoring") refuse shell grants even if already granted.
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        org.junit.Assume.assumeTrue(
            "Enable notifications for the disposable host install before running this test",
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        )
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val id = "instrumented-${UUID.randomUUID()}"
        var requests = 0
        compose.runOnIdle {
            UploadNotificationManager(context)
            TransferManager.startTransfer(id, "Synthetic transfer.txt", 100, false, cancel = { requests++ })
            TransferManager.updateProgress(id, 100)
        }
        compose.setContent {
            val state by TransferManager.snapshot.collectAsState()
            ESCTheme { NativeTransfersContent(state, "STOPPED", "Offline", TransferManager::requestCancellation, {}) }
        }
        try {
            compose.onNodeWithText("Awaiting completion confirmation").assertExists()
            compose.waitUntil(5000) { manager.activeNotifications.any { it.tag == "native-transfer:$id" && it.isOngoing } }
            compose.onNodeWithText("Cancel transfer").performScrollTo().performClick()
            compose.onNodeWithText("Request cancellation").performClick()
            compose.runOnIdle {
                assertEquals(1, requests)
                assertEquals(TransferStatus.CANCEL_REQUESTED, TransferManager.snapshot.value.items.single { it.id == id }.status)
                TransferManager.cancelTransfer(id) // Producer acknowledgement, separate from the UI request.
            }
            compose.onNodeWithText("Cancelled").assertExists()
            try {
                compose.waitUntil(5000) { manager.activeNotifications.any {
                    it.tag == "native-transfer:$id" && !it.isOngoing && it.notification.extras.getString(Notification.EXTRA_TITLE)?.contains("Cancelled") == true
                } }
            } catch (error: Throwable) {
                val observed = manager.activeNotifications.joinToString { notification ->
                    "tag=${notification.tag}, id=${notification.id}, ongoing=${notification.isOngoing}, title=${notification.notification.extras.getString(Notification.EXTRA_TITLE)}"
                }
                throw AssertionError(
                    "Terminal notification missing for $id; snapshot=${TransferManager.snapshot.value}; observed=[$observed]",
                    error
                )
            }
        } finally { TransferManager.cancelTransfer(id); manager.cancel("native-transfer:$id", 0) }
    }
}
