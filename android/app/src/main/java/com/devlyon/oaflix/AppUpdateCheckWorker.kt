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
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Periodically checks the public release manifest even when the Viewer app is not open. */
class AppUpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(BuildConfig.UPDATE_MANIFEST_URL)
                .header("User-Agent", "OAFLIX-Android-Background-Updater")
                .header("Cache-Control", "no-cache, no-store")
                .header("Pragma", "no-cache").build()
            val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
            val json = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext Result.retry()
                Gson().fromJson(response.body?.string() ?: return@withContext Result.retry(), Map::class.java)
            }
            val version = json["version"]?.toString()?.removePrefix("v") ?: return@withContext Result.retry()
            val url = json["apkUrl"]?.toString() ?: return@withContext Result.retry()
            val uri = Uri.parse(url)
            if (!version.matches(Regex("""[0-9]+(\.[0-9]+){1,3}""")) || uri.scheme != "https" || uri.host != "github.com" || !uri.path.orEmpty().contains("/releases/download/")) return@withContext Result.failure()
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
            manager.createNotificationChannel(NotificationChannel("oaflix_account", "Account and app updates", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Important OAFLIX account information and app updates" })
        }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_app_updates", true)
        }
        val pending = PendingIntent.getActivity(applicationContext, 80340, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, "oaflix_account")
            .setSmallIcon(R.drawable.ic_stat_oaflix)
            .setContentTitle("OAFLIX " + version + " update available")
            .setContentText("A new official version is ready. Tap to review and update OAFLIX.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("A new official version is ready. Open App Updates in OAFLIX to download it."))
            .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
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
