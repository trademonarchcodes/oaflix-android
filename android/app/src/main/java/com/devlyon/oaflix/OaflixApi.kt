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
        Request.Builder().url("$base$path").header("apikey", key)
            .header("Authorization", "Bearer ${token ?: key}")

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = try { gson.fromJson(body, Map::class.java)["msg"]?.toString()
                    ?: gson.fromJson(body, Map::class.java)["message"]?.toString() } catch (_: Exception) { null }
                throw IOException(message ?: "OAFLIX connection error (${response.code}).")
            }
            return body
        }
    }

    fun signIn(email: String, password: String) {
        val body = gson.toJson(mapOf("email" to email, "password" to password))
            .toRequestBody("application/json".toMediaType())
        val json = execute(request("/auth/v1/token?grant_type=password").post(body).build())
        val data = gson.fromJson(json, Map::class.java)
        val token = data["access_token"]?.toString() ?: throw IOException("No session returned.")
        prefs.edit().putString("access_token", token).putString("refresh_token", data["refresh_token"]?.toString()).apply()
    }

    fun signOut() { prefs.edit().clear().apply() }

    fun movies(): List<Movie> {
        val token = prefs.getString("access_token", null)
        val path = "/rest/v1/movies?select=id,title,synopsis,poster_url,video_url&is_published=eq.true&order=created_at.desc"
        val json = execute(request(path, token).get().build())
        val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
        val rows: List<Map<String, Any?>> = gson.fromJson(json, type)
        return rows.mapNotNull { row ->
            val id = row["id"]?.toString() ?: return@mapNotNull null
            Movie(id, row["title"]?.toString() ?: "Untitled", row["synopsis"]?.toString(),
                row["poster_url"]?.toString(), row["video_url"]?.toString())
        }
    }
}
