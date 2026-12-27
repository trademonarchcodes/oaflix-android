package com.devlyon.oaflix

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Periodically checks the public release manifest even when the Viewer app is not open. */
class AppUpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val release = UpdateManifestClient.fetch()
            val version = release.version
            if (compareVersions(version, BuildConfig.VERSION_NAME) > 0) {
                val prefs = applicationContext.getSharedPreferences("oaflix_app_update_alerts", Context.MODE_PRIVATE)
                if (prefs.getString("last_notified_version", "") != version) {
                    if (notifyUpdate(version)) prefs.edit().putString("last_notified_version", version).apply()
                }
            }
            Result.success()
        } catch (_: Exception) { Result.retry() }
    }

    private fun notifyUpdate(version: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("oaflix_account_v2", "Account and app updates", NotificationManager.IMPORTANCE_HIGH).apply { description = "Important MANIFEST account information and app updates" })
        }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_app_updates", true)
        }
        val pending = PendingIntent.getActivity(applicationContext, 80340, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, "oaflix_account_v2")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MANIFEST " + version + " update available")
            .setContentText("A new official version is ready. Tap to review and update MANIFEST.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("A new official version is ready. Open App Updates in MANIFEST to download it."))
            .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        return runCatching { NotificationManagerCompat.from(applicationContext).notify(80340, notification); true }.getOrDefault(false)
    }

    private fun compareVersions(a: String, b: String): Int {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val result = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
            if (result != 0) return result
        }
        return 0
    }

    companion object {
        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("oaflix-background-update-check", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
