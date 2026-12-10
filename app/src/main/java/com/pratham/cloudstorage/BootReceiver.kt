package com.pratham.cloudstorage

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Restarts the ServerService after device boot if the node was previously running.
 * Reads persisted state from SharedPreferences to determine whether auto-start is needed.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        CrashRecorder.install(context)

        val prefs = context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
        val wasRunning = prefs.getBoolean("node_was_running", false)
        val savedUri = prefs.getString("selected_uri", null)
        val shareCode = runCatching { NodeIdentity.getOrCreate(context).nodeId }.getOrNull()
        val relayBaseUrl = prefs.getString("relay_base_url", null)
        val authPrefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)

        val storagePermissionGranted = savedUri?.let { rawUri ->
            runCatching {
                context.contentResolver.persistedUriPermissions.any { permission ->
                    permission.uri == Uri.parse(rawUri) && permission.isReadPermission && permission.isWritePermission
                }
            }.getOrDefault(false)
        } ?: false
        val decision = AndroidLifecyclePolicy.evaluateBootStart(
            wasRequestedRunning = wasRunning,
            ownerReady = NodeSecurity.canServe(authPrefs),
            storageUriPresent = !savedUri.isNullOrBlank(),
            storagePermissionGranted = storagePermissionGranted,
            identityAvailable = !shareCode.isNullOrBlank(),
            notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        )
        if (!decision.shouldStart) {
            Log.i(TAG, "Skipping boot recovery: ${decision.reason}")
            return
        }

        Log.d(TAG, "Boot detected — restarting node service")

        val startIntent = Intent(context, ServerService::class.java).apply {
            action = ServerService.ACTION_START_SERVER
            putExtra(ServerService.EXTRA_URI, savedUri)
            putExtra(ServerService.EXTRA_SHARE_CODE, shareCode)
            putExtra(ServerService.EXTRA_RELAY_BASE_URL, relayBaseUrl.orEmpty())
        }

        try {
            ContextCompat.startForegroundService(context, startIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restart node service on boot", e)
        }
    }
}
