package com.devlyon.oaflix

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

data class OfflineEntry(
    val movie: Movie,
    val downloadId: Long,
    val filePath: String,
    val createdAt: Long,
    val expiresAt: Long = 0L,
    val status: String = "Queued",
    val progress: Int = 0,
    val progressKnown: Boolean = false,
    val assetPaths: Map<String, String>? = emptyMap(),
    val error: String? = null
)

/**
 * OAFLIX-managed downloads. All media is stored under noBackupFilesDir and is
 * never exposed through Android's public Downloads collection or media gallery.
 */
class OfflineDownloadManager(context: Context) {
    private val app = context.applicationContext
    private val legacyManager = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val prefs = app.getSharedPreferences("oaflix_offline", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<OfflineEntry>>() {}.type
    private val root = File(app.noBackupFilesDir, "oaflix_offline")
    private val cancelled = mutableMapOf<String, AtomicBoolean>()

    private fun read(): MutableList<OfflineEntry> =
        runCatching { gson.fromJson<List<OfflineEntry>>(prefs.getString("entries", "[]"), type)?.toMutableList() }
            .getOrNull() ?: mutableListOf()

    private fun write(entries: List<OfflineEntry>) {
        check(prefs.edit().putString("entries", gson.toJson(entries)).commit()) {
            "Could not save OAFLIX download information."
        }
    }

    @Synchronized
    private fun update(movieId: String, transform: (OfflineEntry) -> OfflineEntry) {
        val entries = read()
        val index = entries.indexOfFirst { it.movie.id == movieId }
        if (index < 0) return
        entries[index] = transform(entries[index])
        write(entries)
    }

    /**
     * assets keys: feature, brand, recap, intro, subtitle:<storage-path>,
     * audio:<storage-path>. Every URL is a short-lived signed URL obtained
     * before this method is called; playback uses only the saved local files.
     */
    @Synchronized
    fun enqueue(movie: Movie, assets: Map<String, String>): String {
        if (assets["feature"].isNullOrBlank()) return "This title is not available to download yet."
        if (assets.values.any { it.isBlank() }) return "A required playback file is unavailable. Please retry."
        val entries = read()
        if (entries.any { it.movie.id == movie.id }) return "This title is already in your downloads."
        if (!root.exists() && !root.mkdirs()) return "OAFLIX could not prepare private download storage."
        val folder = File(root, safeName(movie.id))
        if (folder.exists()) folder.deleteRecursively()
        if (!folder.mkdirs()) return "OAFLIX could not create a private download folder."
        val id = System.currentTimeMillis()
        val feature = File(folder, "feature.mp4")
        val entry = OfflineEntry(
            movie = movie,
            downloadId = id,
            filePath = feature.absolutePath,
            createdAt = id,
            status = "Queued",
            progress = 0,
            progressKnown = true
        )
        entries.add(entry)
        write(entries)
        val stop = AtomicBoolean(false)
        cancelled[movie.id] = stop
        Thread({
            try {
                update(movie.id) { it.copy(status = "Downloading", progress = 0, error = null) }
                val local = linkedMapOf<String, String>()
                val items = assets.entries.toList()
                items.forEachIndexed { index, (key, url) ->
                    if (stop.get() || !folder.exists()) throw InterruptedException("Download cancelled.")
                    val target = File(folder, assetFileName(index, key))
                    download(url, target, stop) { assetPercent ->
                        val overall = (((index * 100f) + assetPercent) / items.size).toInt().coerceIn(0, 99)
                        update(movie.id) { it.copy(status = "Downloading", progress = overall, progressKnown = true) }
                    }
                    if (!target.isFile || target.length() <= 0L) {
                        throw java.io.IOException("A playback file downloaded empty.")
                    }
                    local[key] = target.absolutePath
                }
                if (stop.get()) throw InterruptedException("Download cancelled.")
                // Publish the manifest only after every asset has been downloaded and checked.
                update(movie.id) {
                    it.copy(
                        assetPaths = local,
                        status = "Ready",
                        progress = 100,
                        progressKnown = true,
                        error = null,
                        filePath = local["feature"].orEmpty()
                    )
                }
            } catch (cancel: InterruptedException) {
                folder.deleteRecursively()
                synchronized(this) {
                    val entriesNow = read().filterNot { it.movie.id == movie.id }
                    write(entriesNow)
                }
            } catch (failure: Exception) {
                update(movie.id) {
                    it.copy(status = "Failed", progressKnown = true,
                        error = failure.message ?: "Download failed. Please try again.")
                }
                folder.deleteRecursively()
            } finally {
                synchronized(this) { cancelled.remove(movie.id) }
            }
        }, "oaflix-download-${movie.id.take(8)}").apply { isDaemon = true; start() }
        return "Download added. OAFLIX will save the complete playback package privately in the app."
    }

    private fun download(url: String, destination: File, stop: AtomicBoolean, onProgress: (Int) -> Unit) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            requestMethod = "GET"
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw java.io.IOException("Could not download a playback file (HTTP ${connection.responseCode}).")
            }
            val total = connection.contentLengthLong
            val temporary = File(destination.parentFile, destination.name + ".part")
            var received = 0L
            connection.inputStream.buffered().use { input ->
                FileOutputStream(temporary).buffered().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        if (stop.get()) throw InterruptedException("Download cancelled.")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        if (total > 0L) onProgress((received * 100L / total).toInt().coerceIn(0, 99))
                    }
                    output.flush()
                }
            }
            if (received <= 0L || (total > 0L && received != total)) {
                throw java.io.IOException("A playback file was incomplete.")
            }
            if (destination.exists()) destination.delete()
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            onProgress(100)
        } finally {
            connection.disconnect()
        }
    }

    private fun assetFileName(index: Int, key: String): String {
        val lower = key.lowercase()
        val extension = when {
            lower.startsWith("subtitle:") && lower.contains(".vtt") -> "vtt"
            lower.startsWith("subtitle:") && lower.contains(".ass") -> "ass"
            lower.startsWith("subtitle:") -> "srt"
            lower.startsWith("audio:") && (lower.contains(".mp3") || lower.contains(".mp4")) -> "mp3"
            lower.startsWith("audio:") -> "m4a"
            else -> "mp4"
        }
        val prefix = when (lower) {
            "feature" -> "feature"
            "brand" -> "brand-intro"
            "recap" -> "recap"
            "intro" -> "video-intro"
            else -> "asset-$index"
        }
        return "$prefix.$extension"
    }

    private fun safeName(value: String) = value.replace(Regex("[^A-Za-z0-9_-]"), "_").take(100)

    @Synchronized
    fun list(): List<OfflineEntry> {
        val entries = read()
        val updated = entries.map { entry ->
            val paths = entry.assetPaths.orEmpty()
            val privatePath = entry.filePath.startsWith(root.absolutePath)
            if (!privatePath && paths.isEmpty()) {
                // Retire old DownloadManager records and remove their old app-external
                // media files. New downloads are always stored in private internal files.
                runCatching { legacyManager.remove(entry.downloadId) }
                runCatching { File(entry.filePath).delete() }
                val replacementPath = File(File(root, safeName(entry.movie.id)), "feature.mp4").absolutePath
                return@map entry.copy(
                    filePath = replacementPath,
                    status = "Needs re-download",
                    progress = 0,
                    progressKnown = true,
                    error = "This older download was stored outside OAFLIX. Download it again to save it privately."
                )
            }
            when {
                entry.status == "Ready" -> {
                    val complete = paths.isNotEmpty() &&
                        paths.values.all { path -> File(path).isFile && File(path).length() > 0L } &&
                        paths.containsKey("feature")
                    if (!complete) entry.copy(status = "Needs re-download", progress = 0, progressKnown = true)
                    else entry
                }
                !privatePath && paths.isEmpty() ->
                    entry.copy(status = "Needs re-download", progress = 0, progressKnown = true,
                        error = "This older download was stored outside OAFLIX. Download it again to save it privately.")
                privatePath && entry.status in setOf("Downloading", "Queued") && paths.isEmpty() && !cancelled.containsKey(entry.movie.id) ->
                    entry.copy(status = "Interrupted — remove and retry", progress = 0, progressKnown = true,
                        error = "The download was interrupted before its complete package was saved.")
                else -> entry
            }
        }
        if (updated != entries) write(updated)
        return updated
    }

    @Synchronized
    fun localUri(movieId: String): Uri? {
        val entry = list().firstOrNull { it.movie.id == movieId && it.status == "Ready" } ?: return null
        val path = entry.assetPaths?.get("feature") ?: return null
        val file = File(path)
        return if (file.isFile && file.length() > 0L) Uri.fromFile(file) else null
    }

    @Synchronized
    fun assetUri(movieId: String, key: String): Uri? {
        val entry = list().firstOrNull { it.movie.id == movieId && it.status == "Ready" } ?: return null
        val file = entry.assetPaths?.get(key)?.let(::File) ?: return null
        return if (file.isFile && file.length() > 0L) Uri.fromFile(file) else null
    }

    @Synchronized
    fun remove(movieId: String) {
        cancelled[movieId]?.set(true)
        val target = read().firstOrNull { it.movie.id == movieId } ?: return
        File(root, safeName(movieId)).deleteRecursively()
        write(read().filterNot { it.movie.id == movieId })
    }

    @Synchronized
    fun clearAll() {
        cancelled.values.forEach { it.set(true) }
        cancelled.clear()
        root.deleteRecursively()
        write(emptyList())
    }
}
