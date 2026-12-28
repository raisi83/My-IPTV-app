package com.example.subtitles

import android.content.Context
import com.example.network.HttpClientProvider
import com.example.storage.UrlCipher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

data class SubtitleResult(val fileId: Long, val title: String, val release: String, val downloads: Int)

/** The user's own OpenSubtitles key and optional account, stored encrypted. */
class SubtitleAccount(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("online_subtitles", Context.MODE_PRIVATE)

    var apiKey: String
        get() = read("key")
        set(value) = write("key", value)
    var username: String
        get() = read("user")
        set(value) = write("user", value)
    var password: String
        get() = read("password")
        set(value) = write("password", value)

    private fun read(name: String): String =
        prefs.getString(name, null)?.let { runCatching { UrlCipher.decrypt(it) }.getOrNull() }.orEmpty()

    private fun write(name: String, value: String) {
        val stored = if (value.isBlank()) null else UrlCipher.encrypt(value.trim())
        prefs.edit().putString(name, stored).apply()
    }
}

/** Blocking calls to api.opensubtitles.com; run them off the main thread. */
class OpenSubtitlesClient(private val account: SubtitleAccount) {
    private var token: String? = null

    fun search(query: String, language: String): List<SubtitleResult> {
        // The API expects lowercase parameters in alphabetical order.
        val url = "$BASE/subtitles".toHttpUrl().newBuilder()
            .addQueryParameter("languages", language)
            .addQueryParameter("query", query.trim().lowercase())
            .build()
        val data = JSONObject(execute(request(url.toString()).build())).getJSONArray("data")
        return (0 until data.length()).mapNotNull { i ->
            val attributes = data.getJSONObject(i).getJSONObject("attributes")
            val file = attributes.optJSONArray("files")?.optJSONObject(0) ?: return@mapNotNull null
            val feature = attributes.optJSONObject("feature_details")
            SubtitleResult(
                fileId = file.getLong("file_id"),
                title = feature?.optString("movie_name").orEmpty(),
                release = attributes.optString("release"),
                downloads = attributes.optInt("download_count"),
            )
        }
    }

    fun download(fileId: Long): List<SubtitleCue> {
        login()
        val body = JSONObject().put("file_id", fileId).toString().toRequestBody(JSON)
        val link = JSONObject(execute(request("$BASE/download").post(body).build())).getString("link")
        val text = execute(Request.Builder().url(link).header("User-Agent", AGENT).build())
        return SrtParser.parse(text)
    }

    /** Optional: a free account raises the daily download limit. */
    private fun login() {
        if (token != null || account.username.isBlank() || account.password.isBlank()) return
        val body = JSONObject()
            .put("username", account.username)
            .put("password", account.password)
            .toString().toRequestBody(JSON)
        token = JSONObject(execute(request("$BASE/login").post(body).build())).optString("token")
            .ifBlank { null }
    }

    private fun request(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
            .header("Api-Key", account.apiKey)
            .header("User-Agent", AGENT)
            .header("Accept", "application/json")
        token?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private fun execute(request: Request): String =
        HttpClientProvider.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string().orEmpty()
        }

    private companion object {
        const val BASE = "https://api.opensubtitles.com/api/v1"
        const val AGENT = "MyIPTV v1.0"
        val JSON = "application/json".toMediaType()
    }
}
