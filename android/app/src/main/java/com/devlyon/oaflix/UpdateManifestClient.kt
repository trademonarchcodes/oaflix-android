package com.devlyon.oaflix

import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.decodeBase64
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/** Both endpoints serve the same official manifest. Never guess a release or its download URL. */
internal object UpdateManifestClient {
    private const val BACKUP = "https://api.github.com/repos/trademonarchcodes/oaflix-android/contents/update.json?ref=main"
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .build()

    fun fetch(onBackup: () -> Unit = {}): ReleaseInfo = fetchFrom(
        listOf(BuildConfig.UPDATE_MANIFEST_URL, BACKUP),
        read = { url ->
            val request = Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "OAFLIX-Android-Updater")
                .header("Cache-Control", "no-cache")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body?.string() ?: throw IOException("Empty update manifest")
            }
        }, onBackup = onBackup
    )

    internal fun fetchFrom(sources: List<String>, read: (String) -> String, onBackup: () -> Unit = {}): ReleaseInfo {
        var failure: Exception? = null
        sources.forEachIndexed { index, source ->
            if (index > 0) onBackup()
            try { return parse(read(source)) }
            catch (error: Exception) { failure = error }
        }
        throw IOException("Could not reach the official update service. Check your connection and tap CHECK FOR UPDATES to retry.", failure)
    }

    internal fun parse(raw: String): ReleaseInfo {
        var json = JsonParser.parseString(raw).asJsonObject
        // The GitHub Contents API returns a base64 envelope.
        if (json.has("content") && json.get("encoding")?.asString == "base64") {
            val decoded = json.get("content").asString.decodeBase64()?.utf8()
                ?: throw IOException("Invalid update manifest encoding")
            json = JsonParser.parseString(decoded).asJsonObject
        }
        val version = json.get("version")?.asString?.removePrefix("v") ?: throw IOException("Missing version")
        if (!version.matches(Regex("""[0-9]+(\.[0-9]+){1,3}""")) ||
            version.split(".").any { it.toIntOrNull() == null }) throw IOException("Invalid version")
        val url = json.get("apkUrl")?.asString ?: throw IOException("Missing APK link")
        val uri = URI(url)
        if (uri.scheme != "https" || uri.host != "github.com" || uri.port != -1 ||
            uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            uri.rawPath != "/trademonarchcodes/oaflix-android/releases/download/v$version/app-release.apk") {
            throw IOException("Invalid official download link")
        }
        val mandatory = json.get("mandatory")?.asString?.toBooleanStrictOrNull() ?: false
        return ReleaseInfo(version, url, mandatory)
    }
}
