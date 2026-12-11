package com.pratham.cloudstorage

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Push notifications from the control backend (FCM). The backend sends notification messages on the
 * "cloud_status" channel: Android shows them itself while the app is in the background; this service
 * shows them while it is in the foreground, and reports token changes with a check-in.
 */
class PushMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        ControlPlane.onNewPushToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val notification = message.notification ?: return
        val kind = message.data["kind"].orEmpty()
        DebugEventLogger.log("PUSH_RECEIVED kind=${kind.ifBlank { "none" }}")
        PushNotifications.show(
            applicationContext,
            title = notification.title ?: "Easy Storage Cloud",
            body = notification.body.orEmpty(),
            tag = kind.ifBlank { "control" }
        )
    }
}

object PushNotifications {
    const val CHANNEL_ID = "cloud_status"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Cloud status", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts when your cloud stops running, and notices from the service"
            }
        )
    }

    fun show(context: Context, title: String, body: String, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            tag.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val built = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title.take(100))
            .setContentText(body.take(300))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(300)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(tag, 7_001, built) }
    }
}
