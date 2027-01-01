package com.example.subtitles

import android.content.Context
import com.example.network.HttpClientProvider
import com.example.storage.UrlCipher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
        if (value.isBlank()) {
            prefs.edit().remove(name).apply()
            return
        }
        // Keep the existing saved value if Keystore encryption is temporarily unavailable.
        val stored = UrlCipher.encrypt(value.trim()) ?: return
        prefs.edit().putString(name, stored).apply()
    }
}

/** Blocking calls to api.opensubtitles.com; run them off the main thread. */
class OpenSubtitlesClient(private val account: SubtitleAccount) {
    @Volatile
    private var token: String? = null
    private val authLock = Any()

    fun search(query: String, language: String): List<SubtitleResult> {
        // The API expects lowercase parameters in alphabetical order.
        val url = "$BASE/subtitles".toHttpUrl().newBuilder()
            .addQueryParameter("languages", language)
            .addQueryParameter("query", query.trim().lowercase())
            .build()
        val data = JSONObject(execute(request(url.toString()).build(), MAX_API_BYTES)).getJSONArray("data")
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
        login(forceRefresh = false)
        val link = try {
            requestDownloadLink(fileId)
        } catch (e: HttpStatusException) {
            if (e.code == 401 && hasCredentials()) {
                synchronized(authLock) { token = null }
                login(forceRefresh = true)
                requestDownloadLink(fileId)
            } else {
                throw e
            }
        }
        val parsedLink = link.toHttpUrlOrNull()
        if (parsedLink == null || parsedLink.scheme != "https") {
            throw IOException("Invalid subtitle download URL")
        }
        val text = execute(
            Request.Builder().url(parsedLink).header("User-Agent", AGENT).build(),
            MAX_SUBTITLE_BYTES,
        )
        return SrtParser.parse(text)
    }

    private fun requestDownloadLink(fileId: Long): String {
        val body = JSONObject().put("file_id", fileId).toString().toRequestBody(JSON)
        val json = execute(request("$BASE/download").post(body).build(), MAX_API_BYTES)
        return JSONObject(json).getString("link").trim()
    }

    private fun hasCredentials(): Boolean =
        account.username.isNotBlank() && account.password.isNotBlank()

    /** Optional: a free account raises the daily download limit. */
    private fun login(forceRefresh: Boolean) {
        if (!hasCredentials()) return
        synchronized(authLock) {
            if (!forceRefresh && token != null) return
            val body = JSONObject()
                .put("username", account.username)
                .put("password", account.password)
                .toString().toRequestBody(JSON)
            val response = execute(request("$BASE/login").post(body).build(), MAX_API_BYTES)
            token = JSONObject(response).optString("token").ifBlank { null }
        }
    }

    private fun request(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
            .header("Api-Key", account.apiKey)
            .header("User-Agent", AGENT)
            .header("Accept", "application/json")
        token?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private fun execute(request: Request, maxBytes: Long): String =
        HttpClientProvider.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpStatusException(response.code)
            val body = response.body ?: return ""
            if (body.contentLength() > maxBytes) throw IOException("Response too large")
            val bytes = body.source().use { source ->
                source.request(maxBytes + 1)
                if (source.buffer.size > maxBytes) throw IOException("Response too large")
                source.readByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        }

    private class HttpStatusException(val code: Int) : IOException("HTTP $code")

    private companion object {
        const val BASE = "https://api.opensubtitles.com/api/v1"
        const val AGENT = "MyIPTV v1.0"
        const val MAX_API_BYTES = 2L * 1024L * 1024L
        const val MAX_SUBTITLE_BYTES = 5L * 1024L * 1024L
        val JSON = "application/json".toMediaType()
    }
}
