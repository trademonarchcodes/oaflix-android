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

enum class UpdateState { IDLE, CHECKING, CHECK_FAILED, AVAILABLE, REQUIRED_AVAILABLE, DOWNLOADING, READY_TO_INSTALL, INSTALLING }

data class ReleaseInfo(val version: String, val apkUrl: String, val mandatory: Boolean = false)

class UpdateManager(
    private val context: Context,
    private val onStatus: (String, UpdateState, UpdateDownloadProgress?) -> Unit
) {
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
    private var checking = false
    private var checkGeneration = 0L
    private var checkTimeout: Runnable? = null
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

    private fun finishCheck(token: Long, value: String, state: UpdateState,
                            applyResult: (() -> Unit)? = null) {
        main.post {
            if (!checking || token != checkGeneration) return@post
            checking = false
            checkTimeout?.let(main::removeCallbacks)
            checkTimeout = null
            if (queuedId >= 0L || pendingInstallUri != null) return@post
            applyResult?.invoke()
            onStatus(value, state, null)
        }
    }

    fun checkForUpdates(forceRefresh: Boolean = false) {
        // Startup, sign-in and manual checks share one request. Never replace download progress.
        if (queuedId >= 0L || pendingInstallUri != null || checking) return
        if (!playInstall && !forceRefresh) availableRelease?.let { cached ->
            checkStatus(if (cached.mandatory) "A required MANIFEST ${cached.version} update must be installed."
                else "MANIFEST ${cached.version} is available. Tap UPDATE to download it.",
                if (cached.mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE)
            return
        }
        checking = true
        val token = ++checkGeneration
        val errorMessage = "Could not reach the official update service. Check your connection and tap CHECK FOR UPDATES to retry."
        val deadline = Runnable { finishCheck(token, errorMessage, UpdateState.CHECK_FAILED) }
        checkTimeout = deadline
        main.postDelayed(deadline, 18_000L)
        if (playInstall) {
            checkStatus("Checking Google Play for MANIFEST updates…", UpdateState.CHECKING)
            playUpdates.appUpdateInfo
                .addOnSuccessListener { info ->
                    when (info.updateAvailability()) {
                        UpdateAvailability.UPDATE_AVAILABLE -> {
                            val urgent = info.updatePriority() >= 4
                            finishCheck(token,
                                if (urgent) "A critical MANIFEST update is ready from Google Play." else "A new MANIFEST version is available on Google Play.",
                                if (urgent) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE
                            ) { playUpdateInfo = info }
                        }
                        UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                            finishCheck(token, "Google Play is already updating MANIFEST. Follow the update screen to finish.", UpdateState.DOWNLOADING) { playUpdateInfo = info }
                        else -> finishCheck(token, "You're using the latest MANIFEST version from Google Play.", UpdateState.IDLE) { playUpdateInfo = info }
                    }
                }
                .addOnFailureListener {
                    finishCheck(token, "Google Play could not check for updates. Tap CHECK FOR UPDATES to try again.", UpdateState.CHECK_FAILED)
                }
            return
        }
        checkStatus("Checking the official MANIFEST release…", UpdateState.CHECKING)
        Thread {
            try {
                val release = UpdateManifestClient.fetch {
                    main.post {
                        if (checking && checkGeneration == token && queuedId < 0L)
                            onStatus("Trying the backup update source…", UpdateState.CHECKING, null)
                    }
                }
                if (compareVersions(release.version, BuildConfig.VERSION_NAME) <= 0) {
                    finishCheck(token, "You're using the latest MANIFEST version.", UpdateState.IDLE) { availableRelease = null }
                } else {
                    finishCheck(token, if (release.mandatory) "A required MANIFEST ${release.version} update must be installed." else
                        "MANIFEST ${release.version} is available. Tap UPDATE to download it.",
                        if (release.mandatory) UpdateState.REQUIRED_AVAILABLE else UpdateState.AVAILABLE) { availableRelease = release }
                }
            } catch (_: Exception) {
                finishCheck(token, errorMessage, UpdateState.CHECK_FAILED)
            }
        }.start()
    }

    fun downloadUpdate() {
        if (playInstall) {
            val activity = context as? Activity
            val info = playUpdateInfo
            if (activity == null) {
                status("Open MANIFEST normally to start the Google Play update.", UpdateState.AVAILABLE)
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
                status("Google Play is preparing the MANIFEST update…", UpdateState.DOWNLOADING)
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
                .setTitle("MANIFEST ${release.version}")
                .setDescription("Downloading the official MANIFEST update")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "MANIFEST-${release.version}-update.apk")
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
            DownloadManager.STATUS_PENDING -> "Waiting to download MANIFEST"
            else -> "Downloading MANIFEST"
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
            status("Allow MANIFEST to install updates in Android settings, then return to App Updates and tap INSTALL UPDATE.", UpdateState.READY_TO_INSTALL, lastProgress)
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
        checking = false
        checkGeneration++
        checkTimeout?.let(main::removeCallbacks)
        checkTimeout = null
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
