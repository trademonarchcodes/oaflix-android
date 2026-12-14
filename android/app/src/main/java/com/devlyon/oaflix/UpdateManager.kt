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

enum class UpdateState { IDLE, CHECKING, AVAILABLE, DOWNLOADING, INSTALLING }

data class ReleaseInfo(val version: String, val apkUrl: String)

class UpdateManager(
    private val context: Context,
    private val onStatus: (String, UpdateState) -> Unit
) {
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val downloads = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private var queuedId = -1L
    private var availableRelease: ReleaseInfo? = null
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null

    private fun status(value: String, state: UpdateState) =
        main.post { onStatus(value, state) }

    fun checkForUpdates() {
        if (availableRelease != null) {
            status("OAFLIX ${availableRelease!!.version} is ready to update.", UpdateState.AVAILABLE)
            return
        }
        status("Checking the official OAFLIX release…", UpdateState.CHECKING)
        Thread {
            try {
                val request = Request.Builder().url(BuildConfig.UPDATE_MANIFEST_URL)
                    .header("Accept", "application/vnd.github+json").build()
                val release = http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Could not check releases. Please try again.")
                    Gson().fromJson(response.body!!.string(), Map::class.java)
                }
                val tag = release["tag_name"]?.toString()?.removePrefix("v") ?: "0"
                val assetList = release["assets"] as? List<*> ?: emptyList<Any>()
                val apk = assetList.mapNotNull { it as? Map<*, *> }
                    .firstOrNull { it["name"]?.toString()?.endsWith(".apk", true) == true }
                val url = apk?.get("browser_download_url")?.toString()
                if (apk == null || url.isNullOrBlank()) {
                    status("No installable update is published yet.", UpdateState.IDLE)
                } else if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) {
                    availableRelease = null
                    status("You're using the latest OAFLIX version.", UpdateState.IDLE)
                } else {
                    availableRelease = ReleaseInfo(tag, url)
                    status("OAFLIX $tag is available. Tap UPDATE to install it.", UpdateState.AVAILABLE)
                }
            } catch (e: Exception) {
                status(e.message ?: "Update check failed. Please try again.", UpdateState.IDLE)
            }
        }.start()
    }

    fun downloadUpdate() {
        val release = availableRelease ?: run {
            checkForUpdates()
            return
        }
        status("Downloading OAFLIX ${release.version}…", UpdateState.DOWNLOADING)
        try {
            val request = DownloadManager.Request(Uri.parse(release.apkUrl))
                .setTitle("OAFLIX update")
                .setDescription("Downloading OAFLIX ${release.version}")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "OAFLIX-update.apk")
            queuedId = downloads.enqueue(request)
        } catch (e: Exception) {
            status(e.message ?: "Could not start the update download. Please try again.", UpdateState.AVAILABLE)
        }
    }

    fun register() {
        if (receiver != null) return
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != queuedId) return
                val uri = downloads.getUriForDownloadedFile(queuedId) ?: run {
                    status("The update download failed. Tap UPDATE to retry.", UpdateState.AVAILABLE)
                    return
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    status("Allow OAFLIX to install updates, then tap UPDATE again.", UpdateState.AVAILABLE)
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                }
                status("Update downloaded. Opening Android's secure installer…", UpdateState.INSTALLING)
                val install = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(install)
            }
        }
        ContextCompat.registerReceiver(context, receiver!!,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregister() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }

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
