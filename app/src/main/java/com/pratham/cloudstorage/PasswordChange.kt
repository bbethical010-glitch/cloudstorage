package com.pratham.cloudstorage

import android.content.Context
import android.content.Intent
import com.pratham.cloudstorage.ui_v2.screens.PasswordChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A new password for the owner on this phone (docs/production/PHONE_LAYOUT.md). The cloud is off meanwhile, and on again after if it was. */
object PasswordChange {
    /** [now] is the old password; null when whoever holds the phone just unlocked it ([unlocked]). [cameBack]: the cloud is on its way again. */
    suspend fun run(context: Context, now: String?, next: String, unlocked: Boolean, cameBack: (Boolean) -> Unit = {}): PasswordChanged {
        val accounts = context.nodeAuthStore()
        if (now == null && !unlocked) return PasswordChanged.WrongNow
        if (now != null && !withContext(Dispatchers.IO) { OwnerPassword.matches(accounts, now) }) return PasswordChanged.WrongNow
        val status = UploadNotificationManager.nodeStatus
        withTimeoutOrNull(30_000) { while (status.value == NodeStatus.STARTING || status.value == NodeStatus.STOPPING) delay(50) }
        val wasOn = ServerService.isServiceRunning
        val open = accounts.getBoolean("guest_access_enabled", false)
        return try {
            if (wasOn) {
                context.stopService(Intent(context, ServerService::class.java))
                // Stopped means that its port is free too, for the start that follows.
                withTimeoutOrNull(15_000) { while (ServerService.isServiceRunning || status.value == NodeStatus.STOPPING) delay(50) } ?: throw IllegalStateException("The cloud didn't turn off")
            }
            withContext(Dispatchers.IO) { OwnerPassword.set(accounts, next) }
            DebugEventLogger.log("PASSWORD_CHANGED")
            PasswordChanged.Yes(open && !accounts.getBoolean("guest_access_enabled", false))
        } catch (error: Exception) {
            DebugEventLogger.failure("PASSWORD_CHANGE", error)
            PasswordChanged.No(AppProblem("The new password wasn't saved", "PASSWORD_CHANGE ${error.javaClass.simpleName}"))
        } finally {
            if (wasOn && !ServerService.isServiceRunning) {
                // Stopping it cleared this. Nobody turned it off.
                context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean("node_was_running", true).commit()
                cameBack(NodeAutoStart.startIfWanted(context, "password_changed"))
            }
        }
    }
}
