package com.example.storage

import android.content.Context
import com.example.model.VodContentType
import com.example.model.VodProgressEntry
import com.example.model.XtreamCredentials
import com.example.util.AppLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Stores VOD resume progress ("Continue watching") locally per Xtream account.
 * Account filenames are SHA-256 hashes and items are identified solely by content ID.
 * Stream URLs and credentials are never stored.
 */
class VodProgressStore(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    fun computeAccountKey(credentials: XtreamCredentials): String {
        val normalized = "xtream:${credentials.serverUrl.trim().trimEnd('/')}|${credentials.username.trim()}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun loadAll(accountKey: String): Map<String, VodProgressEntry> {
        val file = fileFor(accountKey) ?: return emptyMap()
        if (!file.exists()) return emptyMap()
        return try {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            val result = LinkedHashMap<String, VodProgressEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val contentId = obj.optString(KEY_CONTENT_ID).trim()
                if (contentId.isEmpty()) continue
                val contentType = VodContentType.fromStorage(obj.optString(KEY_CONTENT_TYPE))
                val entry = VodProgressEntry(
                    contentType = contentType,
                    contentId = contentId,
                    title = obj.optString(KEY_TITLE).ifBlank { contentId },
                    posterUrl = obj.optString(KEY_POSTER_URL).takeIf { it.isNotBlank() && isSafePosterUrl(it) },
                    containerExtension = obj.optString(KEY_EXTENSION).ifBlank { "mp4" },
                    positionMs = obj.optLong(KEY_POSITION_MS, 0L).coerceAtLeast(0L),
                    durationMs = obj.optLong(KEY_DURATION_MS, 0L).coerceAtLeast(0L),
                    updatedAtMs = obj.optLong(KEY_UPDATED_AT_MS, 0L).coerceAtLeast(0L),
                    completed = obj.optBoolean(KEY_COMPLETED, false),
                    seriesId = obj.optString(KEY_SERIES_ID).takeIf { it.isNotBlank() },
                    seriesTitle = obj.optString(KEY_SERIES_TITLE).takeIf { it.isNotBlank() },
                    seasonNumber = obj.optInt(KEY_SEASON_NUMBER, -1).takeIf { it >= 0 },
                    episodeNumber = obj.optInt(KEY_EPISODE_NUMBER, -1).takeIf { it >= 0 },
                )
                result[entry.progressKey] = entry
            }
            result
        } catch (e: Exception) {
            AppLogger.w("VodProgressStore", "Failed to load VOD progress", e)
            emptyMap()
        }
    }

    fun saveAll(accountKey: String, entries: Map<String, VodProgressEntry>): Boolean {
        val file = fileFor(accountKey) ?: return false
        val bounded = entries.values
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_ENTRIES)
        if (bounded.isEmpty()) {
            return clear(accountKey)
        }
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            val array = JSONArray()
            for (entry in bounded) {
                val safePoster = entry.posterUrl?.takeIf { isSafePosterUrl(it) }
                array.put(
                    JSONObject().apply {
                        put(KEY_CONTENT_TYPE, entry.contentType.storageValue)
                        put(KEY_CONTENT_ID, entry.contentId)
                        put(KEY_TITLE, entry.title)
                        if (safePoster != null) put(KEY_POSTER_URL, safePoster)
                        put(KEY_EXTENSION, entry.containerExtension)
                        put(KEY_POSITION_MS, entry.positionMs.coerceAtLeast(0L))
                        put(KEY_DURATION_MS, entry.durationMs.coerceAtLeast(0L))
                        put(KEY_UPDATED_AT_MS, entry.updatedAtMs.coerceAtLeast(0L))
                        put(KEY_COMPLETED, entry.completed)
                        entry.seriesId?.let { put(KEY_SERIES_ID, it) }
                        entry.seriesTitle?.let { put(KEY_SERIES_TITLE, it) }
                        entry.seasonNumber?.let { put(KEY_SEASON_NUMBER, it) }
                        entry.episodeNumber?.let { put(KEY_EPISODE_NUMBER, it) }
                    }
                )
            }
            tempFile.writeText(array.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tempFile.renameTo(file)
        } catch (e: Exception) {
            AppLogger.w("VodProgressStore", "Failed to save VOD progress", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clear(accountKey: String): Boolean {
        val file = fileFor(accountKey) ?: return false
        val tempFile = File(baseDir, "${file.name}.tmp")
        runCatching { tempFile.delete() }
        return !file.exists() || runCatching { file.delete() }.getOrDefault(false)
    }

    /** Lists all stored VOD progress files keyed by validated SHA-256 account key. */
    fun listAllRaw(): Map<String, String> {
        if (!baseDir.exists() || !baseDir.isDirectory) return emptyMap()
        val files = baseDir.listFiles() ?: return emptyMap()
        return buildMap {
            for (file in files) {
                if (!file.isFile || !file.name.endsWith(".json")) continue
                val key = file.name.removeSuffix(".json")
                if (!SHA256_HEX_REGEX.matches(key)) continue
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                put(key, text)
            }
        }
    }

    /** Atomically writes a validated JSON array progress file for [accountKey]. */
    fun writeRaw(accountKey: String, jsonText: String): Boolean {
        val file = fileFor(accountKey) ?: return false
        if (runCatching { JSONArray(jsonText) }.isFailure) return false
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            tempFile.writeText(jsonText, Charsets.UTF_8)
            if (file.exists()) file.delete()
            tempFile.renameTo(file)
        } catch (e: Exception) {
            AppLogger.w("VodProgressStore", "Failed to write raw VOD progress", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clearAll() {
        if (!baseDir.exists() || !baseDir.isDirectory) return
        baseDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".json") || file.name.endsWith(".tmp"))) {
                runCatching { file.delete() }
            }
        }
    }

    private fun isSafePosterUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        // Never persist URLs that carry embedded credentials or playback tokens in query/path
        if (lower.contains("password=") || lower.contains("username=") ||
            lower.contains("/movie/") || lower.contains("/series/") || lower.contains("/live/")
        ) {
            return false
        }
        return true
    }

    private fun fileFor(accountKey: String): File? {
        if (!SHA256_HEX_REGEX.matches(accountKey)) return null
        val candidate = File(baseDir, "$accountKey.json")
        return try {
            val baseCanonical = baseDir.canonicalPath + File.separator
            val fileCanonical = candidate.canonicalPath
            if (fileCanonical.startsWith(baseCanonical)) candidate else null
        } catch (e: Exception) {
            AppLogger.w("VodProgressStore", "Failed to resolve VOD progress file path", e)
            null
        }
    }

    companion object {
        private const val DIR_NAME = "vod_progress"
        private const val MAX_ENTRIES = 250
        private const val KEY_CONTENT_TYPE = "content_type"
        private const val KEY_CONTENT_ID = "content_id"
        private const val KEY_TITLE = "title"
        private const val KEY_POSTER_URL = "poster_url"
        private const val KEY_EXTENSION = "ext"
        private const val KEY_POSITION_MS = "position_ms"
        private const val KEY_DURATION_MS = "duration_ms"
        private const val KEY_UPDATED_AT_MS = "updated_at_ms"
        private const val KEY_COMPLETED = "completed"
        private const val KEY_SERIES_ID = "series_id"
        private const val KEY_SERIES_TITLE = "series_title"
        private const val KEY_SEASON_NUMBER = "season_number"
        private const val KEY_EPISODE_NUMBER = "episode_number"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}
