package com.devlyon.oaflix

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class OaflixApi(context: Context) {
    private val prefs = context.getSharedPreferences("oaflix_session", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).build()
    private val base = BuildConfig.SUPABASE_URL
    private val key = BuildConfig.SUPABASE_KEY
    fun hasSession() = !prefs.getString("access_token", null).isNullOrBlank()

    private fun request(path: String, token: String? = null): Request.Builder =
        Request.Builder().url("${base}${path}").header("apikey", key)
            .header("Authorization", "Bearer ${token ?: key}")

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = try {
                    val data = gson.fromJson(body, Map::class.java)
                    data["msg"]?.toString() ?: data["message"]?.toString()
                        ?: data["error_description"]?.toString() ?: data["error"]?.toString()
                } catch (_: Exception) { null }
                throw IOException(message ?: "OAFLIX connection error (${response.code}).")
            }
            return body
        }
    }

    private fun saveSession(data: Map<*, *>) {
        val token = data["access_token"]?.toString() ?: throw IOException("No session returned.")
        val expiresIn = (data["expires_in"] as? Number)?.toLong() ?: 3600L
        prefs.edit().putString("access_token", token)
            .putString("refresh_token", data["refresh_token"]?.toString())
            .putLong("expires_at", System.currentTimeMillis() / 1000 + expiresIn)
            .apply()
    }

    fun signIn(email: String, password: String) {
        val body = gson.toJson(mapOf("email" to email, "password" to password))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/auth/v1/token?grant_type=password").post(body).build())
        saveSession(gson.fromJson(json, Map::class.java))
    }

    fun requestPasswordReset(email: String) {
        val body = gson.toJson(mapOf("email" to email)).toRequestBody("application/json".toMediaType())
        val redirect = java.net.URLEncoder.encode("https://oaflix.pages.dev/auth.html?mode=signin", "UTF-8")
        execute(request("/auth/v1/recover?redirect_to=$redirect").post(body).build())
    }

    fun signUp(email: String, password: String): String {
        val body = gson.toJson(mapOf("email" to email, "password" to password))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/auth/v1/signup").post(body).build())
        val data = gson.fromJson(json, Map::class.java)
        if (data["access_token"] != null) {
            saveSession(data)
            return "Your account is ready. Welcome to OAFLIX!"
        }
        return "Account created. Check your email to confirm your address, then sign in."
    }

    private fun refreshSession() {
        val refresh = prefs.getString("refresh_token", null) ?: throw IOException("Your session expired. Please sign in again.")
        val body = gson.toJson(mapOf("refresh_token" to refresh)).toRequestBody("application/json".toMediaType())
        try {
            val json = execute(request("/auth/v1/token?grant_type=refresh_token").post(body).build())
            saveSession(gson.fromJson(json, Map::class.java))
        } catch (e: Exception) {
            signOut()
            throw IOException("Your session expired. Please sign in again.")
        }
    }

    fun currentRole(): String {
        val token = prefs.getString("access_token", null) ?: return "viewer"
        val userJson = execute(request("/auth/v1/user", token).get().build())
        val user = gson.fromJson(userJson, Map::class.java)
        val userId = user["id"]?.toString() ?: return "viewer"
        val rolesJson = execute(request("/rest/v1/user_roles?select=role&user_id=eq.$userId", token).get().build())
        val roles = gson.fromJson(rolesJson, List::class.java)
        val row = roles.firstOrNull() as? Map<*, *>
        return row?.get("role")?.toString()?.lowercase() ?: "viewer"
    }

    fun signOut() { prefs.edit().clear().apply() }

    private fun signedStorageUrl(path: String, token: String, expiresIn: Int = 21600): String {
        val encodedPath = path.trim('/').split('/').joinToString("/") {
            java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val body = gson.toJson(mapOf("expiresIn" to expiresIn))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/storage/v1/object/sign/oaflix-media/$encodedPath", token).post(body).build())
        val data = gson.fromJson(json, Map::class.java)
        val signed = data["signedURL"]?.toString() ?: throw IOException("Could not prepare this video for playback.")
        return if (signed.startsWith("https://") || signed.startsWith("http://")) signed
            else "${base}/storage/v1/${signed.trimStart('/')}"
    }

    fun movies(): List<Movie> {
        val expiresAt = prefs.getLong("expires_at", 0L)
        if (expiresAt > 0 && expiresAt <= System.currentTimeMillis() / 1000 + 60) refreshSession()
        val token = prefs.getString("access_token", null) ?: throw IOException("Please sign in again.")
        val path = "/rest/v1/movies?select=id,title,synopsis,poster_url,poster_path,video_url,video_path,release_date&is_published=eq.true&moderation_status=eq.approved&order=created_at.desc"
        val json = execute(request(path, token).get().build())
        val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
        val rows: List<Map<String, Any?>> = gson.fromJson(json, type)
        return rows.mapNotNull { row ->
            val id = row["id"]?.toString() ?: return@mapNotNull null
            val posterPath = row["poster_path"]?.toString().orEmpty()
            val poster = if (posterPath.isNotBlank()) runCatching { signedStorageUrl(posterPath, token) }.getOrNull()
                else row["poster_url"]?.toString()
            val videoPath = row["video_path"]?.toString().orEmpty()
            val rawVideo = row["video_url"]?.toString().orEmpty()
            val releaseDate = row["release_date"]?.toString()
            val isEmbargoed = releaseDate?.let {
                runCatching { java.time.OffsetDateTime.parse(it).isAfter(java.time.OffsetDateTime.now()) }
                    .getOrDefault(false)
            } ?: false
            val video = if (isEmbargoed) null else when {
                videoPath.isNotBlank() -> runCatching { signedStorageUrl(videoPath, token) }.getOrNull()
                rawVideo.startsWith("https://") || rawVideo.startsWith("http://") -> rawVideo
                rawVideo.isNotBlank() -> runCatching { signedStorageUrl(rawVideo, token) }.getOrNull()
                else -> null
            }
            Movie(id, row["title"]?.toString() ?: "Untitled", row["synopsis"]?.toString(), poster, video)
        }
    }
}