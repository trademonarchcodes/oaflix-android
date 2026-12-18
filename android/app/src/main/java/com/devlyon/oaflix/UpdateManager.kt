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

enum class UpdateState { IDLE, CHECKING, AVAILABLE, REQUIRED_AVAILABLE, DOWNLOADING, READY_TO_INSTALL, INSTALLING }

data class ReleaseInfo(val version: String, val apkUrl: String, val mandatory: Boolean = false)

class UpdateManager(
    private val context: Context,
    private val onStatus: (String, UpdateState, UpdateDownloadProgress?) -> Unit
) {
    private val http = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()
    private val downloads = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val updatePrefs = context.getSharedPreferences("oaflix_updater_download", Context.MODE_PRIVATE)
    @Volatile private var queuedId = -1L
    @Volatile private var availableRelease: ReleaseInfo? = null
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var progressTask: Runnable? = null
    private var pendingInstallUri: Uri? = null
    private var lastProgress: UpdateDownloadProgress? = null
    private var installerOpened = false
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

    private fun status(value: String, state: UpdateState, progress: UpdateDownloadProgress? = null) =
        main.post { onStatus(value, state, progress) }

    private fun checkStatus(value: String, state: UpdateState) =
        main.post { if (queuedId < 0L) onStatus(value, state, null) }

    fun checkForUpdates(forceRefresh: Boolean = false) {
        // A refresh or sign-in must not replace a running download's real progress.
        if (queuedId >= 0L || pendingInstallUri != null) return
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
            checkStatus(if (availableRelease!!.mandatory) "A required OAFLIX ${availableRelease!!.version} update must be installed." else "OAFLIX ${availableRelease!!.version} is available. Tap UPDATE to install it.", if (availableRelease!!.mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE)
            return
        }
        checkStatus("Checking the official OAFLIX release…", UpdateState.CHECKING)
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
                    checkStatus("You're using the latest OAFLIX version.", UpdateState.IDLE)
                } else {
                    availableRelease = ReleaseInfo(tag, url, mandatory)
                    checkStatus(if (mandatory) "A required OAFLIX $tag update must be installed." else "OAFLIX $tag is available. Tap UPDATE to download it.",
                        if (mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE)
                }
            } catch (e: Exception) {
                checkStatus(e.message ?: "Update check failed. Please try again.", UpdateState.IDLE)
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
        if (queuedId >= 0L) {
            if (refreshDownload(autoOpen = true)) startProgressUpdates()
            return
        }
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
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "OAFLIX-${release.version}-update.apk")
            queuedId = downloads.enqueue(request)
            updatePrefs.edit().putLong("download_id", queuedId).putString("version", release.version)
                .putString("apk_url", release.apkUrl).putBoolean("mandatory", release.mandatory).apply()
            lastProgress = null
            status("Waiting for the download size…", UpdateState.DOWNLOADING)
            startProgressUpdates()
        } catch (e: Exception) {
            status(e.message ?: "Could not start the update download. Please try again.", UpdateState.AVAILABLE)
        }
    }

    private data class DownloadSnapshot(val state: Int, val progress: UpdateDownloadProgress)

    private fun readDownloadSnapshot(): DownloadSnapshot? =
        downloads.query(DownloadManager.Query().setFilterById(queuedId))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val state = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val bytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            DownloadSnapshot(state, UpdateDownloadProgress(bytes, total, state == DownloadManager.STATUS_SUCCESSFUL))
        }

    private fun clearTrackedDownload(removeFile: Boolean) {
        val id = queuedId
        queuedId = -1L
        if (removeFile && id >= 0L) runCatching { downloads.remove(id) }
        updatePrefs.edit().clear().apply()
        pendingInstallUri = null
        lastProgress = null
        installerOpened = false
        progressTask?.let(main::removeCallbacks)
        progressTask = null
    }

    // Both the receiver and poller use the actual DownloadManager status and byte counts.
    private fun refreshDownload(autoOpen: Boolean): Boolean {
        if (queuedId < 0L) return false
        val snapshot = try { readDownloadSnapshot() } catch (_: Exception) {
            status("Waiting for Android download status…", UpdateState.DOWNLOADING, lastProgress)
            return true
        }
        if (snapshot == null || snapshot.state == DownloadManager.STATUS_FAILED) {
            clearTrackedDownload(removeFile = true)
            status("The update download did not complete. Tap UPDATE to retry.", UpdateState.AVAILABLE)
            return false
        }
        lastProgress = snapshot.progress
        if (snapshot.state == DownloadManager.STATUS_SUCCESSFUL) {
            val uri = runCatching { downloads.getUriForDownloadedFile(queuedId) }.getOrNull()
            if (uri == null) {
                clearTrackedDownload(removeFile = true)
                status("The downloaded APK could not be opened. Tap UPDATE to retry.", UpdateState.AVAILABLE)
            } else {
                pendingInstallUri = uri
                if (autoOpen && !installerOpened && context is androidx.lifecycle.LifecycleOwner &&
                    context.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) openInstaller(uri)
                else if (!installerOpened) status("Download complete. Tap INSTALL UPDATE to continue.", UpdateState.READY_TO_INSTALL, lastProgress)
            }
            return false
        }
        val label = when (snapshot.state) {
            DownloadManager.STATUS_PAUSED -> "Download paused — waiting to resume"
            DownloadManager.STATUS_PENDING -> "Waiting to download OAFLIX"
            else -> "Downloading OAFLIX"
        }
        status("$label…", UpdateState.DOWNLOADING, snapshot.progress)
        return true
    }

    private fun startProgressUpdates() {
        progressTask?.let(main::removeCallbacks)
        val task = object : Runnable {
            override fun run() {
                if (refreshDownload(autoOpen = true)) main.postDelayed(this, 500)
                else if (progressTask === this) progressTask = null
            }
        }
        progressTask = task
        main.post(task)
    }

    fun onForeground() {
        if (playInstall || queuedId < 0L) return
        installerOpened = false
        if (refreshDownload(autoOpen = false) && progressTask == null) startProgressUpdates()
    }

    private fun openInstaller(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingInstallUri = uri
            status("Allow OAFLIX to install updates in Android settings, then return to App Updates and tap INSTALL UPDATE.", UpdateState.READY_TO_INSTALL, lastProgress)
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        status("Update downloaded. Opening Android's secure installer…", UpdateState.INSTALLING, lastProgress)
        val install = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(install) }.onSuccess { installerOpened = true }.onFailure {
            status("Download complete. Tap INSTALL UPDATE to try opening the installer again.", UpdateState.READY_TO_INSTALL, lastProgress)
        }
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
        val savedId = updatePrefs.getLong("download_id", -1L)
        val savedVersion = updatePrefs.getString("version", "").orEmpty()
        val savedUrl = updatePrefs.getString("apk_url", "").orEmpty()
        if (savedId >= 0L && compareVersions(savedVersion, BuildConfig.VERSION_NAME) > 0) {
            queuedId = savedId
            availableRelease = ReleaseInfo(savedVersion, savedUrl, updatePrefs.getBoolean("mandatory", false))
        } else if (savedId >= 0L) {
            queuedId = savedId
            clearTrackedDownload(removeFile = true)
        }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != queuedId) return
                progressTask?.let(main::removeCallbacks)
                progressTask = null
                if (refreshDownload(autoOpen = true)) startProgressUpdates()
            }
        }
        ContextCompat.registerReceiver(context, receiver!!,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (queuedId >= 0L && refreshDownload(autoOpen = false)) startProgressUpdates()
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
