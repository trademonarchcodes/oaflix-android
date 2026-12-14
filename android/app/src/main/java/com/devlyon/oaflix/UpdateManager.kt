package com.devlyon.oaflix

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ReleaseInfo(val version: String, val apkUrl: String)

class UpdateManager(private val context: Context, private val onMessage: (String) -> Unit) {
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val downloads = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private var queuedId = -1L
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private fun message(value: String) = main.post { onMessage(value) }

    fun checkAndDownload() {
        Thread {
            try {
                val request = Request.Builder().url(BuildConfig.UPDATE_MANIFEST_URL)
                    .header("Accept", "application/vnd.github+json").build()
                val release = http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Could not check releases.")
                    Gson().fromJson(response.body!!.string(), Map::class.java)
                }
                val tag = release["tag_name"]?.toString()?.removePrefix("v") ?: "0"
                val assetList = release["assets"] as? List<*> ?: emptyList<Any>()
                val apk = assetList.mapNotNull { it as? Map<*, *> }
                    .firstOrNull { it["name"]?.toString()?.endsWith(".apk", true) == true }
                val url = apk?.get("browser_download_url")?.toString()
                if (apk == null || url.isNullOrBlank()) {
                    message("You're on OAFLIX ${BuildConfig.VERSION_NAME}. No installable update is published yet.")
                } else if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) {
                    message("You're using the latest OAFLIX version.")
                } else {
                    message("OAFLIX $tag is available. Downloading update…")
                    val req = DownloadManager.Request(Uri.parse(url))
                        .setTitle("OAFLIX update")
                        .setDescription("Downloading OAFLIX $tag")
                        .setMimeType("application/vnd.android.package-archive")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "OAFLIX-update.apk")
                    queuedId = downloads.enqueue(req)
                }
            } catch (e: Exception) {
                message(e.message ?: "Update check failed. Please try again.")
            }
        }.start()
    }

    fun register() {
        if (receiver != null) return
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != queuedId) return
                val uri = downloads.getUriForDownloadedFile(queuedId) ?: run {
                    message("The update download failed. Please retry.")
                    return
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    message("Allow OAFLIX to install updates, then tap Check for updates again.")
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                }
                message("Update downloaded. Opening Android installer…")
                val install = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(install)
            }
        }
        ContextCompat.registerReceiver(context, receiver!!,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregister() { receiver?.let { runCatching { context.unregisterReceiver(it) } }; receiver = null }

    private fun compareVersions(a: String, b: String): Int {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return 0
    }
}
