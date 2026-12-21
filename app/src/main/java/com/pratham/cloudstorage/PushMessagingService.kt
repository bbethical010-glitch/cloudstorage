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
    override fun onCreate() {
        super.onCreate()
        installAndroidNodeLog()
    }

    override fun onNewToken(token: String) {
        ControlPlane.onNewPushToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val notification = message.notification ?: return
        val kind = message.data["kind"].orEmpty()
        DebugEventLogger.log("PUSH_RECEIVED kind=${kind.ifBlank { "none" }}")
        PushNotifications.show(
            applicationContext,
            title = notification.title ?: "Enablit",
            body = notification.body.orEmpty(),
            tag = message.data["tag"] ?: kind.ifBlank { "control" },
            channelId = if (message.data["channel"] == PushNotifications.ANNOUNCEMENTS_ID) PushNotifications.ANNOUNCEMENTS_ID else PushNotifications.CHANNEL_ID
        )
    }
}

object PushNotifications {
    /** Urgent: your cloud stopped, service alerts. */
    const val CHANNEL_ID = "cloud_status"
    /** Operator announcements; people can mute these without losing alerts. */
    const val ANNOUNCEMENTS_ID = "announcements"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Cloud status", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Alerts when your cloud stops running, and urgent service alerts"
                }
            )
        }
        if (manager.getNotificationChannel(ANNOUNCEMENTS_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(ANNOUNCEMENTS_ID, "Announcements", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "News and notices from the Enablit team"
                }
            )
        }
    }

    fun show(context: Context, title: String, body: String, tag: String, channelId: String = CHANNEL_ID) {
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
        val built = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(if (channelId == CHANNEL_ID) R.drawable.ic_stat_weather_needs else R.drawable.ic_stat_weather_on)
            .setContentTitle(title.take(100))
            .setContentText(body.take(300))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(300)))
            .setPriority(if (channelId == CHANNEL_ID) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(tag, 7_001, built) }
    }
}
