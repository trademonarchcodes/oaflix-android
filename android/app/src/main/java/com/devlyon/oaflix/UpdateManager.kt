package com.devlyon.oaflix

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class UpdateState { IDLE, CHECKING, AVAILABLE, REQUIRED_AVAILABLE, DOWNLOADING, INSTALLING }

data class ReleaseInfo(val version: String, val apkUrl: String, val mandatory: Boolean = false)

class UpdateManager(
    private val context: Context,
    private val onStatus: (String, UpdateState) -> Unit
) {
    private val http = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()
    private val downloads = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private var queuedId = -1L
    private var availableRelease: ReleaseInfo? = null
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var progressTask: Runnable? = null
    private var pendingInstallUri: Uri? = null
    @Suppress("DEPRECATION")
    private val playInstall: Boolean by lazy {
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName == "com.android.vending"
            else context.packageManager.getInstallerPackageName(context.packageName) == "com.android.vending"
        }.getOrDefault(false)
    }
    private val playUpdates: AppUpdateManager by lazy { AppUpdateManagerFactory.create(context) }
    private var playUpdateInfo: AppUpdateInfo? = null
    private val playUpdateRequestCode = 8406

    private fun status(value: String, state: UpdateState) =
        main.post { onStatus(value, state) }

    fun checkForUpdates(forceRefresh: Boolean = false) {
        if (playInstall) {
            status("Checking Google Play for OAFLIX updates…", UpdateState.CHECKING)
            playUpdates.appUpdateInfo
                .addOnSuccessListener { info ->
                    playUpdateInfo = info
                    when (info.updateAvailability()) {
                        UpdateAvailability.UPDATE_AVAILABLE -> {
                            val urgent = info.updatePriority() >= 4
                            status(
                                if (urgent) "A critical OAFLIX update is ready from Google Play." else "A new OAFLIX version is available on Google Play.",
                                if (urgent) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE
                            )
                        }
                        UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                            status("Google Play is already updating OAFLIX. Follow the update screen to finish.", UpdateState.DOWNLOADING)
                        else -> status("You're using the latest OAFLIX version from Google Play.", UpdateState.IDLE)
                    }
                }
                .addOnFailureListener { error ->
                    status(error.message ?: "Google Play could not check for updates. Please try again.", UpdateState.IDLE)
                }
            return
        }
        if (!forceRefresh && availableRelease != null) {
            status(if (availableRelease!!.mandatory) "A required OAFLIX ${availableRelease!!.version} update must be installed." else "OAFLIX ${availableRelease!!.version} is available. Tap UPDATE to install it.", if (availableRelease!!.mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE)
            return
        }
        status("Checking the official OAFLIX release…", UpdateState.CHECKING)
        Thread {
            try {
                val request = Request.Builder().url(BuildConfig.UPDATE_MANIFEST_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "OAFLIX-Android-Updater")
                    .header("Cache-Control", "no-cache, no-store")
                    .header("Pragma", "no-cache")
                    .build()
                val release = http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Could not check the OAFLIX update manifest (HTTP ${response.code}). Please try again.")
                    Gson().fromJson(response.body?.string() ?: error("Empty update manifest."), Map::class.java)
                }
                val tag = release["version"]?.toString()?.removePrefix("v")
                    ?: error("The update manifest has no version.")
                if (!tag.matches(Regex("""[0-9]+(\.[0-9]+){1,3}"""))) error("The update manifest version is invalid.")
                val url = release["apkUrl"]?.toString()
                    ?: error("The update manifest has no APK download link.")
                val mandatory = release["mandatory"]?.toString()?.toBooleanStrictOrNull() ?: false
                val parsed = Uri.parse(url)
                if (parsed.scheme != "https" || parsed.host != "github.com" ||
                    !parsed.path.orEmpty().contains("/releases/download/")) {
                    error("The release APK link did not pass the security check.")
                }
                if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) {
                    availableRelease = null
                    status("You're using the latest OAFLIX version.", UpdateState.IDLE)
                } else {
                    availableRelease = ReleaseInfo(tag, url, mandatory)
                    status(if (mandatory) "A required OAFLIX $tag update must be installed." else "OAFLIX $tag is available. Tap UPDATE to download it.",
                        if (mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE)
                }
            } catch (e: Exception) {
                status(e.message ?: "Update check failed. Please try again.", UpdateState.IDLE)
            }
        }.start()
    }

    fun downloadUpdate() {
        if (playInstall) {
            val activity = context as? Activity
            val info = playUpdateInfo
            if (activity == null) {
                status("Open OAFLIX normally to start the Google Play update.", UpdateState.AVAILABLE)
                return
            }
            if (info == null) {
                checkForUpdates(true)
                return
            }
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                playUpdates.startUpdateFlowForResult(info, AppUpdateType.IMMEDIATE, activity, playUpdateRequestCode)
                return
            }
            if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE ||
                !info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                status("Google Play does not currently offer an installable update for this device.", UpdateState.IDLE)
                return
            }
            runCatching {
                playUpdates.startUpdateFlowForResult(info, AppUpdateType.IMMEDIATE, activity, playUpdateRequestCode)
                status("Google Play is preparing the OAFLIX update…", UpdateState.DOWNLOADING)
            }.onFailure {
                status(it.message ?: "Google Play could not start the update. Please try again.", UpdateState.AVAILABLE)
            }
            return
        }
        if (pendingInstallUri != null) { installPendingUpdate(); return }
        val release = availableRelease ?: run {
            checkForUpdates()
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(release.apkUrl))
                .setTitle("OAFLIX ${release.version}")
                .setDescription("Downloading the official OAFLIX update")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "OAFLIX-update.apk")
            queuedId = downloads.enqueue(request)
            status("Downloading OAFLIX ${release.version}… 0%", UpdateState.DOWNLOADING)
            startProgressUpdates()
        } catch (e: Exception) {
            status(e.message ?: "Could not start the update download. Please try again.", UpdateState.AVAILABLE)
        }
    }

    private fun startProgressUpdates() {
        progressTask?.let(main::removeCallbacks)
        val task = object : Runnable {
            override fun run() {
                if (queuedId < 0) return
                val query = DownloadManager.Query().setFilterById(queuedId)
                downloads.query(query)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val downloadedIndex = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        val totalIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val state = if (statusIndex >= 0) cursor.getInt(statusIndex) else -1
                        val done = if (downloadedIndex >= 0) cursor.getLong(downloadedIndex) else 0L
                        val total = if (totalIndex >= 0) cursor.getLong(totalIndex) else -1L
                        if (state == DownloadManager.STATUS_FAILED) {
                            queuedId = -1L
                            status("The update download failed. Check your connection and try again.", UpdateState.AVAILABLE)
                            return
                        }
                        if (state == DownloadManager.STATUS_SUCCESSFUL) return
                        val percent = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 99) else -1
                        status(if (percent >= 0) "Downloading OAFLIX… $percent%" else "Downloading OAFLIX…", UpdateState.DOWNLOADING)
                    }
                }
                main.postDelayed(this, 600)
            }
        }
        progressTask = task
        main.post(task)
    }

    private fun openInstaller(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingInstallUri = uri
            status("Allow OAFLIX to install updates in Android settings, then return to App Updates and tap INSTALL.", UpdateState.AVAILABLE)
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        status("Update downloaded. Opening Android's secure installer…", UpdateState.INSTALLING)
        val install = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(install)
        pendingInstallUri = null
    }

    fun installPendingUpdate() {
        if (playInstall) {
            downloadUpdate()
            return
        }
        val uri = pendingInstallUri ?: downloads.getUriForDownloadedFile(queuedId) ?: return
        openInstaller(uri)
    }

    fun register() {
        if (playInstall) {
            playUpdates.appUpdateInfo.addOnSuccessListener { info ->
                if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    (context as? Activity)?.let { playUpdates.startUpdateFlowForResult(info, AppUpdateType.IMMEDIATE, it, playUpdateRequestCode) }
                }
            }
            return
        }
        if (receiver != null) return
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != queuedId) return
                progressTask?.let(main::removeCallbacks)
                val query = DownloadManager.Query().setFilterById(queuedId)
                val uri = downloads.getUriForDownloadedFile(queuedId)
                val successful = downloads.query(query)?.use { cursor ->
                    cursor.moveToFirst() && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL
                } ?: false
                if (!successful || uri == null) {
                    status("The update download failed. Tap UPDATE to retry.", UpdateState.AVAILABLE)
                    return
                }
                openInstaller(uri)
            }
        }
        ContextCompat.registerReceiver(context, receiver!!,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregister() {
        progressTask?.let(main::removeCallbacks)
        progressTask = null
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
