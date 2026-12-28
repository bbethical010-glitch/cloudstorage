package com.pratham.cloudstorage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Turns the cloud back on when it was on before the process ended: an app update, a crash or the system closing the
 * app. Turning it off by hand clears "node_was_running", so that is respected. The same checks as after a reboot apply.
 */
internal object NodeAutoStart {
    fun startIfWanted(context: Context, reason: String): Boolean {
        val prefs = context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
        if (ServerService.isServiceRunning || !prefs.getBoolean("node_was_running", false)) return false
        if (!context.setupAgreement().mayRunCloud) return false
        val savedUri = prefs.getString("selected_uri", null)
        val shareCode = runCatching { NodeIdentity.getOrCreate(context).nodeId }.getOrNull()
        val decision = AndroidLifecyclePolicy.evaluateBootStart(
            wasRequestedRunning = true,
            ownerReady = runCatching { NodeSecurity.canServe(context.nodeAuthStore()) }.getOrDefault(false),
            storageUriPresent = !savedUri.isNullOrBlank(),
            storagePermissionGranted = runCatching {
                context.contentResolver.persistedUriPermissions.any { it.uri == Uri.parse(savedUri) && it.isReadPermission && it.isWritePermission }
            }.getOrDefault(false),
            identityAvailable = !shareCode.isNullOrBlank(),
            notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        )
        DebugEventLogger.log("NODE_AUTO_START cause=$reason decision=${decision.reason}")
        if (!decision.shouldStart) return false
        return try {
            ContextCompat.startForegroundService(context, Intent(context, ServerService::class.java).apply {
                action = ServerService.ACTION_START_SERVER
                putExtra(ServerService.EXTRA_URI, savedUri)
                putExtra(ServerService.EXTRA_SHARE_CODE, shareCode)
                putExtra(ServerService.EXTRA_RELAY_BASE_URL, prefs.getString("relay_base_url", null).orEmpty())
            })
            true
        } catch (error: Exception) {
            DebugEventLogger.failure("NODE_AUTO_START", error)
            false
        }
    }
}
