package com.devlyon.oaflix

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class OaflixFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        Thread { runCatching { OaflixApi(applicationContext).registerPushToken(token) } }.start()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["app_id"] != "viewer") return
        val settings = getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE)
        if (data["notification_type"] == "new_release" && !settings.getBoolean("notify_releases", true)) return
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return

        val title = data["title"] ?: message.notification?.title ?: "New on OAFLIX"
        val body = data["body"] ?: message.notification?.body ?: "A new update is available."
        val channelId = "oaflix_releases"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channelId, "New releases", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "OAFLIX title announcements"
            })
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("push_movie_id", data["movie_id"])
            putExtra("push_notification_id", data["notification_id"])
            putExtra("push_entity_type", data["entity_type"])
            putExtra("push_entity_id", data["entity_id"])
        }
        val pending = PendingIntent.getActivity(
            this, (data["notification_id"] ?: System.currentTimeMillis().toString()).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify((data["notification_id"] ?: title).hashCode(), notification) }
    }
}
