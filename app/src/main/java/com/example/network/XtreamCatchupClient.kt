package com.example.network

import android.util.Base64
import com.example.model.XtreamCredentials
import com.example.parser.M3uParser
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CatchupProgramme(
    val id: String,
    val title: String,
    val description: String?,
    val startMs: Long,
    val stopMs: Long,
) {
    val durationMinutes: Int
        get() = (((stopMs - startMs) / 60_000L).toInt()).coerceAtLeast(1)
}

sealed interface CatchupResult {
    data class Success(val programmes: List<CatchupProgramme>) : CatchupResult
    data object Empty : CatchupResult
    data object Error : CatchupResult
}

/**
 * Fetches archived Catch-up TV programmes via Xtream player_api.php (get_simple_data_table)
 * and builds timeshift URLs strictly in memory. Never logs credentials or stream URLs.
 */
class XtreamCatchupClient(
    private val httpClient: OkHttpClient = HttpClientProvider.client,
) {
    suspend fun fetchCatchupListings(
        credentials: XtreamCredentials,
        streamId: String,
        archiveDays: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): CatchupResult {
        val cleanId = streamId.removePrefix("xtream_").trim()
        if (cleanId.isEmpty() || cleanId.contains("/")) return CatchupResult.Error
        val baseUrl = validateBaseUrl(credentials) ?: return CatchupResult.Error
        val url = baseUrl.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .addQueryParameter("action", "get_simple_data_table")
            .addQueryParameter("stream_id", cleanId)
            .build()

        val body = withContext(Dispatchers.IO) { fetchJson(url) } ?: return CatchupResult.Error
        val items = withContext(Dispatchers.Default) {
            parseListings(body, archiveDays, nowMs)
        }
        return if (items.isEmpty()) CatchupResult.Empty else CatchupResult.Success(items)
    }

    /**
     * Builds an Xtream timeshift stream URL on demand in memory. Never log or persist this value.
     */
    fun buildTimeshiftUrl(
        credentials: XtreamCredentials,
        streamId: String,
        startEpochMs: Long,
        durationMinutes: Int,
    ): String? {
        val cleanId = streamId.removePrefix("xtream_").trim()
        if (cleanId.isEmpty() || cleanId.contains("/")) return null
        val baseUrl = validateBaseUrl(credentials) ?: return null
        val safeMinutes = durationMinutes.coerceIn(1, 24 * 60)
        val formattedStart = TIMESHIFT_FORMATTER.format(
            Instant.ofEpochMilli(startEpochMs).atZone(ZoneOffset.UTC)
        )
        return baseUrl.newBuilder()
            .addPathSegment("timeshift")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment(safeMinutes.toString())
            .addPathSegment(formattedStart)
            .addPathSegment("$cleanId.ts")
            .build()
            .toString()
    }

    internal fun parseListings(
        body: String,
        archiveDays: Int,
        nowMs: Long,
    ): List<CatchupProgramme> {
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamCatchupClient", "Failed to parse catch-up listings JSON", e)
            return emptyList()
        }
        val array = root.optJSONArray("epg_listings") ?: return emptyList()
        val earliestMs = if (archiveDays > 0) {
            nowMs - archiveDays.toLong() * 86_400_000L
        } else {
            nowMs - 7L * 86_400_000L
        }
        val result = ArrayList<CatchupProgramme>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val startSec = obj.optString("start_timestamp").trim().toLongOrNull() ?: continue
            val stopSec = obj.optString("stop_timestamp").trim().toLongOrNull() ?: continue
            val startMs = startSec * 1000L
            val stopMs = stopSec * 1000L
            if (stopMs <= startMs) continue
            val hasArchiveFlag = obj.optInt("has_archive", 0) == 1 ||
                obj.optString("has_archive").trim() == "1"
            // Only keep finished past programmes within the archive window
            if (startMs >= nowMs) continue
            if (!hasArchiveFlag && startMs < earliestMs) continue
            val rawTitle = obj.optString("title").trim()
            val title = decodeMaybeBase64(rawTitle).ifBlank { continue }
            val rawDesc = obj.optString("description").trim()
            val desc = decodeMaybeBase64(rawDesc).takeIf { it.isNotBlank() }
            val id = obj.optString("id").trim().ifBlank { "${startSec}_$stopSec" }
            result.add(
                CatchupProgramme(
                    id = id,
                    title = title,
                    description = desc,
                    startMs = startMs,
                    stopMs = stopMs,
                )
            )
        }
        return result.sortedByDescending { it.startMs }
    }

    private fun decodeMaybeBase64(raw: String): String {
        if (raw.isEmpty()) return ""
        return try {
            val decoded = Base64.decode(raw, Base64.DEFAULT)
            val text = String(decoded, Charsets.UTF_8).trim()
            if (text.isNotEmpty() && text.none { it.code < 9 || (it.code in 14..31) }) {
                text
            } else {
                raw
            }
        } catch (e: Exception) {
            AppLogger.d("XtreamCatchupClient", "Value was not Base64-encoded (${e.javaClass.simpleName})")
            raw
        }
    }

    private fun validateBaseUrl(credentials: XtreamCredentials): HttpUrl? {
        val normalized = credentials.serverUrl.trim().trimEnd('/')
        if (!M3uParser.isValidHttpUrl(normalized)) return null
        if (credentials.username.isBlank() || credentials.password.isBlank()) return null
        return normalized.toHttpUrlOrNull()
    }

    private fun fetchJson(url: HttpUrl): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Accept", "application/json, */*")
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > MAX_BYTES) return null
                val bytes = body.source().use { source ->
                    source.request(MAX_BYTES + 1)
                    if (source.buffer.size > MAX_BYTES) return null
                    source.readByteArray()
                }
                bytes.toString(Charsets.UTF_8)
            }
        } catch (e: IOException) {
            AppLogger.w("XtreamCatchupClient", "Catch-up API request I/O error", e)
            null
        } catch (e: Exception) {
            AppLogger.w("XtreamCatchupClient", "Catch-up API request failed", e)
            null
        }
    }

    companion object {
        private const val MAX_BYTES = 5L * 1024L * 1024L
        private val TIMESHIFT_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm", Locale.US)
    }
}
