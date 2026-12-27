package com.devlyon.oaflix

import android.content.Context
import androidx.media3.common.MediaItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class ViewerOpeningUrls(val brand: String? = null, val recap: String? = null, val intro: String? = null) {
    fun mediaItems(): List<MediaItem> = listOf(
        ViewerPlaybackPolicy.BRAND to brand, ViewerPlaybackPolicy.RECAP to recap, ViewerPlaybackPolicy.CREATOR to intro
    ).mapNotNull { (id, url) ->
        url?.takeIf { it.isNotBlank() }?.let { MediaItem.Builder().setMediaId(id).setUri(it).build() }
    }
}
internal data class ViewerPlaybackUrls(val feature: String?, val openings: ViewerOpeningUrls, val subtitle: String?)

class OaflixApi(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("oaflix_session", Context.MODE_PRIVATE)
    private val resumePrefs = context.getSharedPreferences("oaflix_resume_bookmarks", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).build()
    private val base = BuildConfig.SUPABASE_URL
    private val key = BuildConfig.SUPABASE_KEY
    // Multiple API instances share the same persisted session and refresh token.
    private companion object { val sessionLock = Any() }
    fun hasSession() = !prefs.getString("access_token", null).isNullOrBlank()

    private fun request(path: String, token: String? = null): Request.Builder =
        Request.Builder().url("${base}${path}").header("apikey", key).apply {
            AuthPolicy.authorization(token)?.let { header("Authorization", it) }
        }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (request.url.encodedPath.startsWith("/auth/v1/")) {
                    val code = runCatching {
                        val data = gson.fromJson(body, Map::class.java)
                        (data["error_code"] as? String) ?: (data["code"] as? String)
                    }.getOrNull()
                    throw AuthRequestException(response.code, code, AuthPolicy.message(response.code, code))
                }
                val message = try {
                    val data = gson.fromJson(body, Map::class.java)
                    data["msg"]?.toString() ?: data["message"]?.toString()
                        ?: data["error_description"]?.toString() ?: data["error"]?.toString()
                } catch (_: Exception) { null }
                throw IOException(message ?: "MANIFEST connection error (${response.code}).")
            }
            return body
        }
    }

    private fun saveSession(data: Map<*, *>) {
        val token = (data["access_token"] as? String)?.takeIf { it.isNotBlank() } ?: throw IOException("Invalid MANIFEST session response. Please retry.")
        val refresh = (data["refresh_token"] as? String)?.takeIf { it.isNotBlank() } ?: throw IOException("Invalid MANIFEST session response. Please retry.")
        val expiresIn = (data["expires_in"] as? Number)?.toLong() ?: 3600L
        val expiresAt = (data["expires_at"] as? Number)?.toLong() ?: (System.currentTimeMillis() / 1000 + expiresIn)
        if (!prefs.edit().putString("access_token", token)
            .putString("refresh_token", refresh)
            .putLong("expires_at", expiresAt)
            .commit()) {
            throw IOException("Could not save your MANIFEST session. Please retry.")
        }
    }

    fun signIn(email: String, password: String) = synchronized(sessionLock) {
        val body = gson.toJson(mapOf("email" to email.trim(), "password" to password))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/auth/v1/token?grant_type=password").post(body).build())
        saveSession(gson.fromJson(json, Map::class.java))
    }

    fun requestPasswordReset(email: String) {
        val body = gson.toJson(mapOf("email" to email)).toRequestBody("application/json".toMediaType())
        val redirect = java.net.URLEncoder.encode("https://oaflix.pages.dev/auth.html?mode=signin", "UTF-8")
        execute(request("/auth/v1/recover?redirect_to=$redirect").post(body).build())
    }

    fun signUp(email: String, password: String): String = synchronized(sessionLock) {
        val body = gson.toJson(mapOf("email" to email, "password" to password))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/auth/v1/signup").post(body).build())
        val data = gson.fromJson(json, Map::class.java)
        if (data["access_token"] != null) {
            saveSession(data)
            return@synchronized "Your account is ready. Welcome to MANIFEST!"
        }
        "Account created. Check your email to confirm your address, then sign in."
    }

    private fun refreshSession() {
        val refresh = prefs.getString("refresh_token", null) ?: throw IOException("Your session expired. Please sign in again.")
        val body = gson.toJson(mapOf("refresh_token" to refresh)).toRequestBody("application/json".toMediaType())
        try {
            val json = execute(request("/auth/v1/token?grant_type=refresh_token").post(body).build())
            saveSession(gson.fromJson(json, Map::class.java))
        } catch (e: AuthRequestException) {
            if (AuthPolicy.isRejectedRefresh(e.status, e.code)) {
                prefs.edit().remove("access_token").remove("refresh_token").remove("expires_at").commit()
                throw IOException("Your session expired. Please sign in again.")
            }
            throw e
        }
    }


    fun currentUserEmail(): String? {
        val token = validAccessToken()
        val json = execute(request("/auth/v1/user", token).get().build())
        return gson.fromJson(json, Map::class.java)["email"]?.toString()
    }
    fun currentUserDetails(): Map<String, String> {
        val token = validAccessToken()
        val user = gson.fromJson(execute(request("/auth/v1/user", token).get().build()), Map::class.java)
        val id = user["id"]?.toString() ?: throw IOException("Could not identify your account.")
        val path = "/rest/v1/profiles?select=display_name,avatar_url&user_id=eq.$id"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        val profile = rows.firstOrNull().orEmpty()
        return mapOf(
            "id" to id,
            "email" to (user["email"]?.toString() ?: ""),
            "created_at" to (user["created_at"]?.toString() ?: ""),
            "display_name" to (profile["display_name"]?.toString() ?: ""),
            "avatar_url" to (profile["avatar_url"]?.toString() ?: "")
        )
    }

    fun saveProfile(displayName: String, avatarUrl: String?) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val row = mutableMapOf<String, Any?>("user_id" to userId, "display_name" to displayName.trim())
        if (avatarUrl != null) row["avatar_url"] = avatarUrl
        val body = gson.toJson(row).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/profiles?on_conflict=user_id", token).post(body)
            .header("Prefer", "resolution=merge-duplicates,return=minimal").build())
    }

    fun uploadProfileAvatar(context: Context, uri: android.net.Uri): String {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val bitmap = try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                ) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    val scale = minOf(1f, 768f / maxOf(width, height).toFloat())
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1)
                    )
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, bounds)
                } ?: throw IOException("Could not read the selected photo.")
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    throw IOException("Choose a valid JPG, PNG or WebP image.")
                }
                var sampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 768) sampleSize *= 2
                val options = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, options)
                } ?: throw IOException("Could not read the selected photo.")
            }
        } catch (e: Exception) {
            throw IOException(e.message?.takeIf { it.isNotBlank() }
                ?: "MANIFEST couldn't process that photo. Please choose another image.")
        } ?: throw IOException("MANIFEST couldn't process that photo. Please choose another image.")

        val bytes = try {
            java.io.ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, output)) {
                    throw IOException("Could not prepare the photo for upload.")
                }
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
        if (bytes.isEmpty()) throw IOException("The selected photo is empty. Please choose another image.")
        if (bytes.size > 4 * 1024 * 1024) {
            throw IOException("That photo is too large after processing. Please choose another image.")
        }

        val path = "$userId/${java.util.UUID.randomUUID()}.jpg"
        val upload = Request.Builder().url("$base/storage/v1/object/profile-avatars/$path")
            .header("apikey", key)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "image/jpeg")
            .header("Cache-Control", "3600")
            .header("x-upsert", "false")
            .put(bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        execute(upload)
        return "$base/storage/v1/object/public/profile-avatars/$path"
    }

    fun changeEmail(currentPassword: String, newEmail: String) {
        val email = currentUserEmail() ?: throw IOException("Account email unavailable.")
        signIn(email, currentPassword)
        val body = gson.toJson(mapOf("email" to newEmail.trim())).toRequestBody("application/json".toMediaType())
        execute(request("/auth/v1/user", validAccessToken()).put(body).build())
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        val email = currentUserEmail() ?: throw IOException("Account email unavailable.")
        signIn(email, currentPassword)
        val body = gson.toJson(mapOf("password" to newPassword)).toRequestBody("application/json".toMediaType())
        execute(request("/auth/v1/user", validAccessToken()).put(body).build())
    }

    fun reauthenticate(password: String) {
        val email = currentUserEmail() ?: throw IOException("Account email unavailable.")
        signIn(email, password)
    }
    fun deleteAccount(currentPassword: String) {
        reauthenticate(currentPassword)
        val token = validAccessToken()
        val body = "{}".toRequestBody("application/json".toMediaType())
        execute(request("/functions/v1/delete-account", token).post(body).build())
        localResumeUserId()?.let { forgetLocalBookmarks(it) }
        signOut()
    }

    fun registerPushToken(fcmToken: String) {
        if (fcmToken.isBlank()) return
        val access = validAccessToken()
        val userId = currentUserId(access)
        val registerBody = gson.toJson(mapOf("p_app_id" to "viewer", "p_fcm_token" to fcmToken))
            .toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/rpc/register_push_device_token", access).post(registerBody).build())
        prefs.edit().putString("fcm_token", fcmToken).apply()

        val settings = appContext.getSharedPreferences("oaflix_viewer_settings", Context.MODE_PRIVATE)
        listOf(
            "new_releases" to settings.getBoolean("notify_releases", true),
            "account" to settings.getBoolean("notify_account", true),
            "downloads" to settings.getBoolean("notify_downloads", true)
        ).forEach { (category, enabled) ->
            val preferenceBody = gson.toJson(mapOf(
                "user_id" to userId,
                "app_id" to "viewer",
                "category" to category,
                "enabled" to enabled,
                "updated_at" to java.time.Instant.now().toString()
            )).toRequestBody("application/json".toMediaType())
            execute(request("/rest/v1/push_notification_preferences?on_conflict=user_id,app_id,category", access).post(preferenceBody)
                .header("Prefer", "resolution=ignore-duplicates,return=minimal").build())
        }
        val remoteRows: List<Map<String, Any?>> = gson.fromJson(
            execute(request("/rest/v1/push_notification_preferences?select=category,enabled&user_id=eq.$userId&app_id=eq.viewer", access).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type
        )
        val editor = settings.edit()
        remoteRows.forEach { row ->
            val enabled = row["enabled"] as? Boolean ?: return@forEach
            when (row["category"]?.toString()) {
                "new_releases" -> editor.putBoolean("notify_releases", enabled)
                "account" -> editor.putBoolean("notify_account", enabled)
                "downloads" -> editor.putBoolean("notify_downloads", enabled)
            }
        }
        editor.apply()
    }

    fun setPushPreference(category: String, enabled: Boolean) {
        val access = validAccessToken()
        val userId = currentUserId(access)
        val body = gson.toJson(mapOf(
            "user_id" to userId,
            "app_id" to "viewer",
            "category" to category,
            "enabled" to enabled,
            "updated_at" to java.time.Instant.now().toString()
        )).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/push_notification_preferences?on_conflict=user_id,app_id,category", access).post(body)
            .header("Prefer", "resolution=merge-duplicates,return=minimal").build())
    }

    private fun unregisterPushToken() {
        val fcmToken = prefs.getString("fcm_token", null) ?: return
        val access = prefs.getString("access_token", null) ?: return
        runCatching {
            val userId = currentUserId(access)
            val encoded = java.net.URLEncoder.encode(fcmToken, "UTF-8")
            execute(request("/rest/v1/push_device_tokens?app_id=eq.viewer&user_id=eq.$userId&fcm_token=eq.$encoded", access)
                .delete().header("Prefer", "return=minimal").build())
        }
        prefs.edit().remove("fcm_token").apply()
    }

    fun signOut(): Unit = synchronized(sessionLock) {
        unregisterPushToken()
        prefs.edit().clear().apply()
        runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken() }
        Unit
    }

    private fun validAccessToken(): String = synchronized(sessionLock) {
        val expiresAt = prefs.getLong("expires_at", 0L)
        if (expiresAt > 0 && expiresAt <= System.currentTimeMillis() / 1000 + 60) refreshSession()
        prefs.getString("access_token", null) ?: throw IOException("Please sign in again.")
    }

    private fun currentUserId(token: String): String {
        val json = execute(request("/auth/v1/user", token).get().build())
        return gson.fromJson(json, Map::class.java)["id"]?.toString()
            ?: throw IOException("Could not identify your MANIFEST account.")
    }

    fun likedMovieIds(): Set<String> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/movie_likes?select=movie_id&user_id=eq.$userId"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.mapNotNull { it["movie_id"]?.toString() }.toSet()
    }

    fun reminderMovieIds(): Set<String> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/movie_reminders?select=movie_id&user_id=eq.$userId"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.mapNotNull { it["movie_id"]?.toString() }.toSet()
    }

    fun setMovieReminder(movieId: String, enabled: Boolean) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        if (enabled) {
            val body = gson.toJson(mapOf("movie_id" to movieId, "user_id" to userId))
                .toRequestBody("application/json".toMediaType())
            execute(request("/rest/v1/movie_reminders?on_conflict=movie_id,user_id", token).post(body)
                .header("Prefer", "resolution=ignore-duplicates,return=minimal").build())
        } else {
            execute(request("/rest/v1/movie_reminders?movie_id=eq.$movieId&user_id=eq.$userId", token)
                .delete().header("Prefer", "return=minimal").build())
        }
    }

    fun recordMovieView(movieId: String) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf("movie_id" to movieId, "user_id" to userId))
            .toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/movie_views", token).post(body)
            .header("Prefer", "return=minimal").build())
    }

    fun removeMovieViews(movieId: String) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        execute(request("/rest/v1/movie_views?user_id=eq.$userId&movie_id=eq.$movieId", token).delete().build())
        execute(request("/rest/v1/watch_progress?user_id=eq.$userId&movie_id=eq.$movieId", token).delete().build())
        forgetLocalBookmarks(userId, movieId)
    }

    fun clearMovieViews() {
        val token = validAccessToken()
        val userId = currentUserId(token)
        execute(request("/rest/v1/movie_views?user_id=eq.$userId", token).delete().build())
        execute(request("/rest/v1/watch_progress?user_id=eq.$userId", token).delete().build())
        forgetLocalBookmarks(userId)
    }

    fun viewedMovieIds(): List<String> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/movie_views?select=movie_id&user_id=eq.$userId&order=created_at.desc"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.mapNotNull { it["movie_id"]?.toString() }.distinct()
    }
    fun viewedMovieDates(): Map<String, String> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/movie_views?select=movie_id,created_at&user_id=eq.$userId&order=created_at.desc"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.distinctBy { it["movie_id"]?.toString() }.mapNotNull { row ->
            val id = row["movie_id"]?.toString() ?: return@mapNotNull null
            val date = row["created_at"]?.toString() ?: return@mapNotNull null
            id to date
        }.toMap()
    }

    fun shortEngagement(movieId: String): Pair<Long, Boolean> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val moviePath = "/rest/v1/movies?select=likes_count&id=eq.$movieId"
        val movieRows: List<Map<String, Any?>> = gson.fromJson(
            execute(request(moviePath, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type
        )
        val count = (movieRows.firstOrNull()?.get("likes_count") as? Number)?.toLong() ?: 0L
        val likedPath = "/rest/v1/movie_likes?select=movie_id&movie_id=eq.$movieId&user_id=eq.$userId"
        val likedRows: List<Map<String, Any?>> = gson.fromJson(
            execute(request(likedPath, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type
        )
        return count to likedRows.isNotEmpty()
    }

    fun recordShortTapLike(movieId: String) {
        val email = currentUserEmail()
        if (!email.equals("trademonarchofficial@gmail.com", ignoreCase = true)) {
            throw IOException("Repeated-tap likes are only enabled for the MANIFEST owner account.")
        }
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf("movie_id" to movieId, "user_id" to userId))
            .toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/short_like_events", token).post(body)
            .header("Prefer", "return=minimal").build())
    }

    fun shortComments(movieId: String): List<Map<String, String>> {
        val token = validAccessToken()
        val path = "/rest/v1/short_comments?select=id,user_id,author_name,author_avatar_url,body,created_at&movie_id=eq.$movieId&order=created_at.desc&limit=100"
        val rows: List<Map<String, Any?>> = gson.fromJson(
            execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type
        )
        return rows.map { row -> row.mapValues { it.value?.toString().orEmpty() } }
    }

    fun postShortComment(movieId: String, comment: String) {
        val bodyText = comment.trim()
        if (bodyText.isBlank()) throw IOException("Write a comment first.")
        if (bodyText.length > 1000) throw IOException("Comments must be 1,000 characters or fewer.")
        val token = validAccessToken()
        val userId = currentUserId(token)
        val profile = currentUserDetails()
        val row = mapOf(
            "movie_id" to movieId,
            "user_id" to userId,
            "author_name" to profile["display_name"].orEmpty().ifBlank { "Manifest Cinema" },
            "author_avatar_url" to profile["avatar_url"].orEmpty().ifBlank { null },
            "body" to bodyText
        )
        val requestBody = gson.toJson(row).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/short_comments", token).post(requestBody)
            .header("Prefer", "return=minimal").build())
    }

    fun deleteShortComment(commentId: String) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/short_comments?id=eq.$commentId&user_id=eq.$userId"
        execute(request(path, token).delete().header("Prefer", "return=minimal").build())
    }

    fun setMovieLiked(movieId: String, liked: Boolean) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/movie_likes?movie_id=eq.$movieId&user_id=eq.$userId"
        val call = if (liked) {
            val body = gson.toJson(mapOf("movie_id" to movieId, "user_id" to userId))
                .toRequestBody("application/json".toMediaType())
            request("/rest/v1/movie_likes", token).post(body)
                .header("Prefer", "return=minimal").build()
        } else request(path, token).delete().build()
        execute(call)
    }

    // The JWT subject scopes private, on-device storage only. Server requests still
    // authenticate through validAccessToken/currentUserId and the existing RLS.
    internal fun localOnboardingAccountId(): String? = localResumeUserId()

    private fun localResumeUserId(): String? = runCatching {
        val payload = prefs.getString("access_token", null)?.split('.')?.getOrNull(1) ?: return null
        val json = String(android.util.Base64.decode(payload, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP), Charsets.UTF_8)
        org.json.JSONObject(json).optString("sub").takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun localBookmarks(userId: String): Map<String, ViewerPlaybackPolicy.Bookmark> {
        val prefix = "$userId/"
        return resumePrefs.all.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix) || value !is String) return@mapNotNull null
            val bookmark = runCatching { gson.fromJson(value, ViewerPlaybackPolicy.Bookmark::class.java) }.getOrNull()
                ?: return@mapNotNull null
            key.removePrefix(prefix) to bookmark
        }.toMap()
    }

    internal fun cachedPlaybackCursor(movieId: String): ViewerPlaybackPolicy.Cursor? {
        val userId = localResumeUserId() ?: return null
        return localBookmarks(userId)[movieId]?.takeUnless { it.completed }?.cursor
    }

    internal fun localWatchPositions(): Map<String, Long> {
        val userId = localResumeUserId() ?: return emptyMap()
        return localBookmarks(userId).mapNotNull { (id, bookmark) ->
            if (bookmark.completed) null else id to bookmark.historyMarker
        }.toMap()
    }

    internal fun cachePlaybackBookmark(movieId: String, bookmark: ViewerPlaybackPolicy.Bookmark) {
        val userId = localResumeUserId() ?: return
        resumePrefs.edit().putString("$userId/$movieId", gson.toJson(bookmark)).apply()
    }

    private fun forgetLocalBookmarks(userId: String, movieId: String? = null) {
        val editor = resumePrefs.edit()
        if (movieId != null) editor.remove("$userId/$movieId")
        else resumePrefs.all.keys.filter { it.startsWith("$userId/") }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun saveWatchProgress(movieId: String, positionMs: Long, durationMs: Long, savedAtMs: Long = System.currentTimeMillis()) {
        if (positionMs < 0 || durationMs < 0) return
        val token = validAccessToken()
        val userId = currentUserId(token)
        if (ViewerPlaybackPolicy.isFinished(positionMs, durationMs)) {
            execute(request("/rest/v1/watch_progress?movie_id=eq.$movieId&user_id=eq.$userId", token).delete().build())
            return
        }
        val body = gson.toJson(mapOf(
            "user_id" to userId, "movie_id" to movieId,
            "position_ms" to positionMs, "duration_ms" to durationMs,
            "updated_at" to java.time.Instant.ofEpochMilli(savedAtMs).toString()
        )).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/watch_progress?on_conflict=user_id,movie_id", token)
            .post(body).header("Prefer", "resolution=merge-duplicates,return=minimal").build())
    }

    // Only a short-lived, same-session cache of signed URLs; never download a second video.
    private data class WarmUrls(val token: String, val created: Long, val urls: Map<String, String>)
    @Volatile private var warmUrls: WarmUrls? = null

    fun signedMediaUrl(path: String): String {
        val token = validAccessToken()
        val cached = warmUrls
        if (cached != null && cached.token == token &&
            android.os.SystemClock.elapsedRealtime() - cached.created < 120_000L) {
            cached.urls[path.trim('/')]?.let { return it }
        }
        return signedStorageUrl(path, token, 21600)
    }

    internal fun warmNextPlayback(movie: Movie) {
        val token = validAccessToken()
        val paths = listOfNotNull(movie.videoPath, movie.brandIntroVideoPath, movie.recapVideoPath, movie.introVideoPath) +
            movie.playbackSources.map { it.path } + movie.audioTracks.map { it.path } + movie.subtitles.map { it.path }
        val urls = signedStorageUrls(paths, token)
        warmUrls = WarmUrls(token, android.os.SystemClock.elapsedRealtime(), urls)
    }

    internal fun preparePlaybackUrls(movie: Movie, trailer: Boolean, featurePath: String?, offlineUrl: String?,
                                     subtitlePath: String?, offlineOpenings: ViewerOpeningUrls? = null,
                                     offlineSubtitle: String? = null): ViewerPlaybackUrls {
        // A complete offline package is entirely local: do not refresh auth or sign
        // any URL while the device is disconnected or the account session has expired.
        if (!trailer && !offlineUrl.isNullOrBlank()) {
            return ViewerPlaybackUrls(
                feature = offlineUrl,
                openings = offlineOpenings ?: ViewerOpeningUrls(),
                subtitle = offlineSubtitle
            )
        }

        fun signed(path: String?): String? = path?.takeIf { it.isNotBlank() }?.let { signedMediaUrl(it) }
        fun optional(path: String?): String? = runCatching { signed(path) }.getOrNull()
        val feature = if (trailer) signed(featurePath) ?: movie.trailer else signed(featurePath) ?: movie.video
        val openings = if (trailer || movie.contentType == "short_clip") ViewerOpeningUrls() else
            ViewerOpeningUrls(signed(movie.brandIntroVideoPath), optional(movie.recapVideoPath), optional(movie.introVideoPath))
        return ViewerPlaybackUrls(feature, openings, optional(subtitlePath))
    }

    fun offlineAssetUrls(movie: Movie): Map<String, String> {
        val featurePath = movie.playbackSources.maxByOrNull { it.height }?.path
            ?.takeIf { it.isNotBlank() } ?: movie.videoPath
        val pathKeys = linkedMapOf<String, String>()
        featurePath?.takeIf { it.isNotBlank() }?.let { pathKeys["feature"] = it }
        movie.brandIntroVideoPath?.takeIf { it.isNotBlank() }?.let { pathKeys["brand"] = it }
        movie.recapVideoPath?.takeIf { it.isNotBlank() }?.let { pathKeys["recap"] = it }
        movie.introVideoPath?.takeIf { it.isNotBlank() }?.let { pathKeys["intro"] = it }
        movie.subtitles.forEach { track -> pathKeys["subtitle:${track.path}"] = track.path }
        movie.audioTracks.forEach { track -> pathKeys["audio:${track.path}"] = track.path }

        val token = validAccessToken()
        val signed = signedStorageUrls(pathKeys.values.toList(), token, 604800)
        val result = linkedMapOf<String, String>()
        pathKeys.forEach { (key, path) ->
            signed[path]?.takeIf { it.isNotBlank() }?.let { result[key] = it }
        }
        if (result["feature"].isNullOrBlank()) {
            movie.video?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?.let { result["feature"] = it }
        }
        if (result["feature"].isNullOrBlank()) {
            throw IOException("This title's main video is not available to download.")
        }
        return result
    }

    fun watchProgress(): Map<String, Long> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/watch_progress?select=movie_id,position_ms,duration_ms,updated_at&user_id=eq.$userId&order=updated_at.desc"
        val rows: List<Map<String, Any?>> = gson.fromJson(execute(request(path, token).get().build()),
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        val remote = rows.mapNotNull { row ->
            val id = row["movie_id"]?.toString() ?: return@mapNotNull null
            val position = (row["position_ms"] as? Number)?.toLong() ?: 0L
            val duration = (row["duration_ms"] as? Number)?.toLong() ?: 0L
            val updated = runCatching { java.time.OffsetDateTime.parse(row["updated_at"]?.toString()).toInstant().toEpochMilli() }.getOrDefault(0L)
            id to ViewerPlaybackPolicy.Bookmark(ViewerPlaybackPolicy.Cursor(ViewerPlaybackPolicy.FEATURE, position), duration, updated,
                position <= 0L || ViewerPlaybackPolicy.isFinished(position, duration))
        }.toMap().toMutableMap()
        // Retain exact on-device bookmarks (including opening clips) when a server
        // write was delayed or failed. A newer remote feature bookmark wins.
        localBookmarks(userId).forEach { (id, local) ->
            val fromServer = remote[id]
            if (fromServer == null || local.savedAtMs >= fromServer.savedAtMs) remote[id] = local
            else if (localBookmarks(userId)[id] == local) forgetLocalBookmarks(userId, id)
        }
        return remote.mapNotNull { (id, bookmark) ->
            if (bookmark.completed) null else id to bookmark.historyMarker
        }.toMap()
    }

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

    private fun signedStorageUrls(paths: List<String>, token: String, expiresIn: Int = 21600): Map<String, String> {
        val unique = paths.map { it.trim('/') }.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return emptyMap()
        val body = gson.toJson(mapOf("expiresIn" to expiresIn, "paths" to unique))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/storage/v1/object/sign/oaflix-media", token).post(body).build())
        val rows: List<Map<String, Any?>> = gson.fromJson(json,
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.mapNotNull { row ->
            val path = row["path"]?.toString() ?: return@mapNotNull null
            val signed = row["signedURL"]?.toString() ?: return@mapNotNull null
            path to if (signed.startsWith("https://") || signed.startsWith("http://")) signed
                else "${base}/storage/v1/${signed.trimStart('/')}"
        }.toMap()
    }

    fun recordMovieDownload(movieId: String, downloadId: Long) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf("user_id" to userId, "movie_id" to movieId, "download_id" to downloadId))
            .toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/movie_downloads?on_conflict=user_id,download_id", token).post(body)
            .header("Prefer", "resolution=ignore-duplicates,return=minimal").build())
    }

    fun submitViewerFeedback(category: String, subject: String, message: String) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf(
            "user_id" to userId, "category" to category, "subject" to subject.trim(),
            "message" to message.trim()
        )).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/viewer_feedback", token).post(body)
            .header("Prefer", "return=minimal").build())
    }

    fun submitCreatorApplication(
        name: String, whatsapp: String, phone: String, email: String, introduction: String,
        creatorType: String, portfolioUrl: String
    ) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf(
            "user_id" to userId, "applicant_name" to name.trim(),
            "whatsapp_number" to whatsapp.trim().ifBlank { null },
            "phone_number" to phone.trim().ifBlank { null },
            "email" to email.trim().ifBlank { null },
            "introduction" to introduction.trim().ifBlank { null },
            "creator_type" to creatorType,
            "portfolio_url" to portfolioUrl.trim().ifBlank { null }
        )).toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/creator_applications", token).post(body)
            .header("Prefer", "return=minimal").build())
    }

    fun notificationPosterUrl(movieId: String): String? {
        if (!movieId.matches(Regex("^[0-9a-fA-F-]{36}$"))) return null
        val token = validAccessToken()
        val raw = execute(request("/rest/v1/movies?id=eq.$movieId&select=poster_path,poster_url&is_published=eq.true&moderation_status=eq.approved&archived_at=is.null&limit=1", token).get().build())
        val rows: List<Map<String, Any?>> = gson.fromJson(raw, object : TypeToken<List<Map<String, Any?>>>() {}.type)
        val row = rows.firstOrNull() ?: return null
        val path = row["poster_path"]?.toString()?.takeIf { it.isNotBlank() } ?: return row["poster_url"]?.toString()
        return signedStorageUrls(listOf(path), token)[path]
    }

    fun releaseNotifications(): List<ViewerNotification> {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val path = "/rest/v1/viewer_notifications?select=id,movie_id,title,body,created_at,read_at&user_id=eq.$userId&order=created_at.desc&limit=100"
        val json = execute(request(path, token).get().build())
        val rows: List<Map<String, Any?>> = gson.fromJson(json,
            object : TypeToken<List<Map<String, Any?>>>() {}.type)
        return rows.mapNotNull { row ->
            val id = row["id"]?.toString() ?: return@mapNotNull null
            val created = row["created_at"]?.toString()?.let {
                runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
            } ?: System.currentTimeMillis()
            ViewerNotification(id, row["title"]?.toString() ?: "New on MANIFEST",
                row["body"]?.toString() ?: "A new title is available to watch.", created,
                !row["read_at"].toString().isNullOrBlank() && row["read_at"].toString() != "null",
                row["movie_id"]?.toString())
        }
    }

    fun markReleaseNotificationRead(id: String) {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = mapOf("read_at" to java.time.Instant.now().toString())
            .let { gson.toJson(it) }.toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/viewer_notifications?id=eq.$id&user_id=eq.$userId", token).patch(body)
            .header("Prefer", "return=minimal").build())
    }

    fun markAllReleaseNotificationsRead() {
        val token = validAccessToken()
        val userId = currentUserId(token)
        val body = gson.toJson(mapOf("read_at" to java.time.Instant.now().toString()))
            .toRequestBody("application/json".toMediaType())
        execute(request("/rest/v1/viewer_notifications?user_id=eq.$userId&read_at=is.null", token).patch(body)
            .header("Prefer", "return=minimal").build())
    }

    fun movies(): List<Movie> {
        val token = validAccessToken()
        // Keep the catalogue query flat and resolve parent series explicitly.
        // This avoids a fragile self-embedded movies relationship in PostgREST.
        val path = "/rest/v1/movies?select=id,title,synopsis,content_warnings,poster_url,poster_path,backdrop_path,video_url,video_path,release_date,backdrop_url,genres,director,producer,runtime_minutes,content_rating,cast_names,is_featured,is_published,moderation_status,trailer_path,playback_sources,subtitle_tracks,audio_tracks,intro_start_seconds,intro_end_seconds,intro_id,recap_start_seconds,recap_end_seconds,recap_id,content_type,parent_content_id,season_number,episode_number,part_number,episode_title&is_published=eq.true&moderation_status=eq.approved&order=created_at.desc"
        val json = execute(request(path, token).get().build())
        val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
        val publishedRows: List<Map<String, Any?>> = gson.fromJson(json, type)

        // Admin-featured series are public promotional catalogue entries even before publication.
        // Keep this query metadata-only: never fetch unpublished episode/video paths for the hero.
        val featuredSeriesPath = "/rest/v1/movies?select=id,title,synopsis,poster_url,poster_path,backdrop_path,backdrop_url,genres,director,producer,runtime_minutes,content_rating,cast_names,is_featured,content_type,release_date,is_published,moderation_status&is_featured=eq.true&content_type=in.(movie,series)&order=created_at.desc"
        val featuredSeriesJson = execute(request(featuredSeriesPath, token).get().build())
        val featuredSeriesRows: List<Map<String, Any?>> = gson.fromJson(featuredSeriesJson, type)
        val rows: List<Map<String, Any?>> = (publishedRows + featuredSeriesRows).distinctBy { it["id"]?.toString() }
        val parentIds = rows
            .filter { it["content_type"]?.toString() == "episode" }
            .mapNotNull { it["parent_content_id"]?.toString() }
            .distinct()
        val parentRows = if (parentIds.isEmpty()) emptyList() else {
            val parentPath = "/rest/v1/movies?select=id,content_type,release_date,is_published,moderation_status&id=in.(${parentIds.joinToString(",")})"
            val parentJson = execute(request(parentPath, token).get().build())
            gson.fromJson<List<Map<String, Any?>>>(parentJson, type)
        }
        val parentsById = parentRows.mapNotNull { parent ->
            parent["id"]?.toString()?.let { it to parent }
        }.toMap()
        val introType = object : TypeToken<List<Map<String, Any?>>>() {}.type
        val introJson = execute(request("/rest/v1/video_intros?select=id,intro_kind,storage_path,is_default,created_at&is_active=eq.true&order=created_at.desc", token).get().build())
        val introRows: List<Map<String, Any?>> = gson.fromJson(introJson, introType)
        val introsById = introRows.mapNotNull { item -> item["id"]?.toString()?.let { it to item } }.toMap()
        val defaultBrandIntro = introRows.firstOrNull { it["is_default"] == true && it["intro_kind"] == "brand" }
        val storagePaths = rows.flatMap { row ->
            val rawVideo = row["video_url"]?.toString().orEmpty()
            val chosenPublisherIntro = row["intro_id"]?.toString()?.let { introsById[it] }
                ?.takeIf { it["intro_kind"]?.toString() != "brand" }
            val chosenRecap = row["recap_id"]?.toString()?.let { introsById[it] }
                ?.takeIf { it["intro_kind"]?.toString() == "recap" }
            val renditionPaths = (row["playback_sources"] as? List<*>)?.mapNotNull { source ->
                (source as? Map<*, *>)?.get("path")?.toString()?.takeIf { it.isNotBlank() }
            }.orEmpty()
            val subtitlePaths = (row["subtitle_tracks"] as? List<*>)?.mapNotNull { track ->
                (track as? Map<*, *>)?.get("path")?.toString()?.takeIf { it.isNotBlank() }
            }.orEmpty()
            val audioPaths = (row["audio_tracks"] as? List<*>)?.mapNotNull { track ->
                (track as? Map<*, *>)?.get("path")?.toString()?.takeIf { it.isNotBlank() }
            }.orEmpty()
            listOf(
                row["poster_path"]?.toString().orEmpty(),
                row["backdrop_path"]?.toString().orEmpty(),
                row["trailer_path"]?.toString().orEmpty(),
                row["video_path"]?.toString().orEmpty(),
                defaultBrandIntro?.get("storage_path")?.toString().orEmpty(),
                chosenPublisherIntro?.get("storage_path")?.toString().orEmpty(),
                chosenRecap?.get("storage_path")?.toString().orEmpty(),
                *renditionPaths.toTypedArray(),
                *subtitlePaths.toTypedArray(),
                *audioPaths.toTypedArray(),
                rawVideo.takeIf {
                    row["video_path"]?.toString().isNullOrBlank() &&
                        it.isNotBlank() && !it.startsWith("http://") && !it.startsWith("https://")
                }.orEmpty()
            )
        }
        val signedUrls = signedStorageUrls(storagePaths, token)
        return rows.mapNotNull { row ->
            val id = row["id"]?.toString() ?: return@mapNotNull null
            val posterPath = row["poster_path"]?.toString().orEmpty()
            val poster = posterPath.takeIf { it.isNotBlank() }?.let { signedUrls[it] }
                ?: row["poster_url"]?.toString()?.takeIf { it.isNotBlank() }
            val videoPath = row["video_path"]?.toString().orEmpty()
            val rawVideo = row["video_url"]?.toString().orEmpty()
            val releaseDate = row["release_date"]?.toString()
            val ownReleaseEmbargoed = releaseDate?.let {
                runCatching { java.time.OffsetDateTime.parse(it).isAfter(java.time.OffsetDateTime.now()) }
                    .getOrDefault(false)
            } ?: false
            val seriesParent = row["parent_content_id"]?.toString()?.let { parentsById[it] }
            val parentReleaseDate = seriesParent?.get("release_date")?.toString()
            val parentReleaseEmbargoed = parentReleaseDate?.let {
                runCatching { java.time.OffsetDateTime.parse(it).isAfter(java.time.OffsetDateTime.now()) }
                    .getOrDefault(false)
            } ?: false
            val episodeParentUnavailable = row["content_type"]?.toString() == "episode" && (
                seriesParent == null ||
                    seriesParent["content_type"]?.toString() != "series" ||
                    seriesParent["is_published"] != true ||
                    seriesParent["moderation_status"]?.toString() != "approved" ||
                    parentReleaseEmbargoed
                )
            val isAdminFeaturedTitle = (row["content_type"]?.toString() == "movie" || row["content_type"]?.toString() == "series") && row["is_featured"] == true
            val isUnpublished = row["is_published"] == false || row["moderation_status"]?.toString() != "approved"
            // Featured unreleased titles remain visible as promotional cards, but are never playable.
            val isEmbargoed = ownReleaseEmbargoed || episodeParentUnavailable || (isAdminFeaturedTitle && isUnpublished)
            val trailerPath = row["trailer_path"]?.toString().orEmpty()
            val trailer = if (trailerPath.isNotBlank()) signedUrls[trailerPath] else null
            val chosenPublisherIntro = row["intro_id"]?.toString()?.let { introsById[it] }
                ?.takeIf { it["intro_kind"]?.toString() != "brand" }
            val brandIntroVideoPath = defaultBrandIntro?.get("storage_path")?.toString().orEmpty()
            // Older publishers could select a recap through intro_id. Preserve that asset and label it correctly.
            val selectedRecap = row["recap_id"]?.toString()?.let { introsById[it] }
                ?.takeIf { it["intro_kind"]?.toString() == "recap" }
                ?: chosenPublisherIntro?.takeIf { it["intro_kind"]?.toString() == "recap" }
            val introVideoPath = chosenPublisherIntro?.takeUnless { it["intro_kind"]?.toString() == "recap" }
                ?.get("storage_path")?.toString().orEmpty()
            val recapVideoPath = selectedRecap?.get("storage_path")?.toString().orEmpty()
            val video = if (isEmbargoed) null else when {
                videoPath.isNotBlank() -> signedUrls[videoPath]
                rawVideo.startsWith("https://") || rawVideo.startsWith("http://") -> rawVideo
                rawVideo.isNotBlank() -> signedUrls[rawVideo]
                else -> null
            }

            val genres = ViewerGenres.unique((row["genres"] as? List<*>)?.mapNotNull { it as? String }.orEmpty())
            val contentWarnings = (row["content_warnings"] as? List<*>)?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }.orEmpty()
            val cast = (row["cast_names"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
            val playbackSources = (row["playback_sources"] as? List<*>)?.mapNotNull { item ->
                val source = item as? Map<*, *> ?: return@mapNotNull null
                val sourcePath = source["path"]?.toString() ?: return@mapNotNull null
                PlaybackRendition(
                    source["label"]?.toString() ?: "Video",
                    (source["height"] as? Number)?.toInt() ?: 0,
                    sourcePath,
                    source["default"] as? Boolean ?: false
                )
            }.orEmpty()
            val subtitles = (row["subtitle_tracks"] as? List<*>)?.mapNotNull { item ->
                val track = item as? Map<*, *> ?: return@mapNotNull null
                val trackPath = track["path"]?.toString() ?: return@mapNotNull null
                ViewerSubtitle(
                    track["label"]?.toString() ?: "Subtitles",
                    track["language"]?.toString() ?: "en",
                    trackPath
                )
            }.orEmpty()
            val audioTracks = (row["audio_tracks"] as? List<*>)?.mapNotNull { item ->
                val track = item as? Map<*, *> ?: return@mapNotNull null
                val trackPath = track["path"]?.toString() ?: return@mapNotNull null
                ViewerAudioTrack(
                    track["label"]?.toString() ?: "Audio",
                    track["language"]?.toString() ?: "en",
                    trackPath
                )
            }.orEmpty()
            Movie(
                id, row["title"]?.toString() ?: "Untitled", row["synopsis"]?.toString(), poster, video,
                backdrop = row["backdrop_path"]?.toString()?.takeIf { it.isNotBlank() }?.let { signedUrls[it] } ?: row["backdrop_url"]?.toString(), genres = genres,
                director = row["director"]?.toString(), producer = row["producer"]?.toString(),
                runtimeMinutes = (row["runtime_minutes"] as? Number)?.toInt(),
                contentRating = row["content_rating"]?.toString(), contentWarnings = contentWarnings, cast = cast,
                featured = row["is_featured"] as? Boolean ?: false,
                videoPath = videoPath.takeIf { it.isNotBlank() },
                trailer = trailer,
                trailerPath = trailerPath.takeIf { it.isNotBlank() },
                playbackSources = playbackSources,
                subtitles = subtitles,
                audioTracks = audioTracks,
                introStartSeconds = (row["intro_start_seconds"] as? Number)?.toInt(),
                introEndSeconds = (row["intro_end_seconds"] as? Number)?.toInt(),
                recapStartSeconds = (row["recap_start_seconds"] as? Number)?.toInt(),
                recapEndSeconds = (row["recap_end_seconds"] as? Number)?.toInt(),
                recapVideoPath = recapVideoPath.takeIf { it.isNotBlank() && row["content_type"]?.toString() != "series" },
                brandIntroVideoPath = brandIntroVideoPath.takeIf { it.isNotBlank() && row["content_type"]?.toString() != "series" },
                introVideoPath = introVideoPath.takeIf { it.isNotBlank() && row["content_type"]?.toString() != "series" },
                contentType = row["content_type"]?.toString() ?: "movie",
                parentContentId = row["parent_content_id"]?.toString(),
                seasonNumber = (row["season_number"] as? Number)?.toInt(),
                episodeNumber = (row["episode_number"] as? Number)?.toInt(),
                partNumber = (row["part_number"] as? Number)?.toInt(),
                episodeTitle = row["episode_title"]?.toString(),
                isAvailable = !isEmbargoed,
                releaseDate = releaseDate,
                isTrailerAvailable = !isUnpublished && !episodeParentUnavailable && trailerPath.isNotBlank()
            )
        }

    }
}