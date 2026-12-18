package com.devlyon.oaflix

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.database.Cursor
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

data class OfflineEntry(
    val movie: Movie,
    val downloadId: Long,
    val filePath: String,
    val createdAt: Long,
    val expiresAt: Long = 0L,
    val status: String = "Queued",
    val progress: Int = 0,
    val progressKnown: Boolean = false
)

class OfflineDownloadManager(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val prefs = app.getSharedPreferences("oaflix_offline", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<OfflineEntry>>() {}.type

    private fun read(): MutableList<OfflineEntry> =
        runCatching { gson.fromJson<List<OfflineEntry>>(prefs.getString("entries", "[]"), type)?.toMutableList() }
            .getOrNull() ?: mutableListOf()

    private fun write(entries: List<OfflineEntry>) {
        prefs.edit().putString("entries", gson.toJson(entries)).apply()
    }

    @Synchronized
    fun enqueue(movie: Movie, url: String): String {
        if (url.isBlank()) return "This title is not available to download yet."
        val entries = read()
        if (entries.any { it.movie.id == movie.id }) return "This title is already in your downloads."
        val volumes = app.getExternalFilesDirs(Environment.DIRECTORY_MOVIES)
            .filterNotNull().filter { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
        val wantsSd = prefs.getString("download_storage", "Phone Storage") == "SD Card"
        val dir = if (wantsSd) volumes.firstOrNull { Environment.isExternalStorageRemovable(it) }
            else volumes.firstOrNull { !Environment.isExternalStorageRemovable(it) }
        if (dir == null) return if (wantsSd) "SD card is unavailable. Choose Phone Storage in App Settings." else "Phone storage is unavailable."
        val folder = File(dir, "OAFLIX").apply { mkdirs() }
        val file = File(folder, "${movie.id}.mp4")
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(movie.title)
            .setDescription("Downloading for offline viewing")
            .setMimeType("video/mp4")
            .setAllowedOverMetered(!app.getSharedPreferences("oaflix_viewer_settings", Context.MODE_PRIVATE).getBoolean("wifi_only", true))
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(file))
        val id = manager.enqueue(request)
        entries.add(OfflineEntry(movie, id, file.absolutePath, System.currentTimeMillis()))
        write(entries)
        return "Download added. It will be available here when complete."
    }

    @Synchronized
    fun list(): List<OfflineEntry> {
        val now = System.currentTimeMillis()
        val kept = mutableListOf<OfflineEntry>()
        val result = mutableListOf<OfflineEntry>()
        read().forEach { entry ->
            val cursor: Cursor? = manager.query(DownloadManager.Query().setFilterById(entry.downloadId))
            var status = "Queued"
            var progress = 0
            var progressKnown = false
            var exists = false
            var completedAt = 0L
            cursor?.use {
                if (it.moveToFirst()) {
                    exists = true
                    val state = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val reasonIndex = it.getColumnIndex(DownloadManager.COLUMN_REASON)
                    val reason = if (reasonIndex >= 0) it.getInt(reasonIndex) else 0
                    if (state == DownloadManager.STATUS_SUCCESSFUL) {
                        completedAt = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP))
                    }
                    val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    val actualProgress = UpdateDownloadProgress(downloaded, total, state == DownloadManager.STATUS_SUCCESSFUL)
                    progressKnown = actualProgress.percent != null
                    progress = actualProgress.percent ?: 0
                    status = when {
                        state == DownloadManager.STATUS_SUCCESSFUL -> "Ready"
                        state == DownloadManager.STATUS_FAILED -> "Failed"
                        state == DownloadManager.STATUS_RUNNING -> "Downloading"
                        state == DownloadManager.STATUS_PAUSED && reason == DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi"
                        state == DownloadManager.STATUS_PAUSED && reason == DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for network"
                        state == DownloadManager.STATUS_PAUSED -> "Paused"
                        state == DownloadManager.STATUS_PENDING -> "Queued • Waiting to start"
                        else -> "Queued"
                    }
                }
            }
            if (!exists || status == "Failed") {
                File(entry.filePath).delete()
                manager.remove(entry.downloadId)
            } else if (status == "Ready") {
                val expiry = if (entry.expiresAt == 0L) {
                    (if (completedAt > 0L) completedAt else now) + 7L * 24 * 60 * 60 * 1000
                } else entry.expiresAt
                if (now >= expiry) {
                    File(entry.filePath).delete()
                    manager.remove(entry.downloadId)
                } else {
                    val updated = entry.copy(expiresAt = expiry, status = status, progress = 100, progressKnown = true)
                    kept.add(updated); result.add(updated)
                }
            } else {
                val updated = entry.copy(status = status, progress = progress, progressKnown = progressKnown)
                kept.add(updated); result.add(updated)
            }
        }
        write(kept)
        return result
    }

    @Synchronized
    fun localUri(movieId: String): Uri? {
        val entry = list().firstOrNull { it.movie.id == movieId && it.status == "Ready" } ?: return null
        return manager.getUriForDownloadedFile(entry.downloadId)
    }

    @Synchronized
    fun remove(movieId: String) {
        val entries = read()
        val target = entries.firstOrNull { it.movie.id == movieId } ?: return
        manager.remove(target.downloadId)
        File(target.filePath).delete()
        write(entries.filterNot { it.movie.id == movieId })
    }
    @Synchronized
    fun clearAll() {
        read().forEach { entry ->
            manager.remove(entry.downloadId)
            File(entry.filePath).delete()
        }
        write(emptyList())
    }
}
