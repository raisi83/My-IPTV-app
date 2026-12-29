package com.example.storage

import android.content.Context
import com.example.model.Channel
import com.example.model.ChannelMultiSourceConfig
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.model.StreamSourceProbeResult
import com.example.model.StreamSourceStats
import com.example.parser.M3uParser
import com.example.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Independent per-channel multi-source store.
 * Each channel is saved in its own SHA-256 keyed JSON file under `filesDir/channel_sources/`,
 * and every URL is encrypted via [UrlCipher] so plaintext credentials never touch disk.
 */
class ChannelSourceStore internal constructor(
    private val baseDir: File,
    private val encryptUrl: (String) -> String? = UrlCipher::encrypt,
    private val decryptUrl: (String) -> String = UrlCipher::decrypt,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        baseDir = File(context.applicationContext.filesDir, DIR_NAME),
    )

    private val lock = Any()
    private val memoryCache = HashMap<String, ChannelMultiSourceConfig>()
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun load(channel: Channel): ChannelMultiSourceConfig {
        val key = StreamSourceDefaults.computeChannelKey(channel.streamUrl)
        return loadByKey(key, channel.name, channel.streamUrl)
    }

    fun loadByKey(
        channelKey: String,
        fallbackName: String = "",
        fallbackDefaultUrl: String = "",
    ): ChannelMultiSourceConfig = synchronized(lock) {
        memoryCache[channelKey]?.let { return it }
        val file = fileForKey(channelKey)
        if (file == null || !file.exists()) {
            return ChannelMultiSourceConfig(
                channelKey = channelKey,
                channelName = fallbackName,
                defaultStreamUrl = fallbackDefaultUrl.trim(),
            )
        }
        val loaded = readConfigLocked(file, channelKey)
            ?: ChannelMultiSourceConfig(
                channelKey = channelKey,
                channelName = fallbackName,
                defaultStreamUrl = fallbackDefaultUrl.trim(),
            )
        val merged = loaded.copy(
            channelName = loaded.channelName.ifBlank { fallbackName },
            defaultStreamUrl = loaded.defaultStreamUrl.ifBlank { fallbackDefaultUrl.trim() },
        )
        memoryCache[channelKey] = merged
        merged
    }

    fun getAllSources(channel: Channel): List<StreamSourceEntry> {
        val config = load(channel)
        return StreamSourceDefaults.buildAllSources(channel, config)
    }

    fun getPlaybackOrder(channel: Channel): List<StreamSourceEntry> {
        val config = load(channel)
        val all = StreamSourceDefaults.buildAllSources(channel, config)
        return StreamSourceDefaults.buildPlaybackOrder(all, config.lastSuccessfulSourceId)
    }

    fun addSource(
        channel: Channel,
        rawUrl: String,
        label: String = "",
        priority: StreamSourcePriority = StreamSourcePriority.BACKUP,
        qualityHint: String? = null,
    ): Result<ChannelMultiSourceConfig> {
        val trimmedUrl = rawUrl.trim()
        if (!M3uParser.isValidHttpUrl(trimmedUrl)) {
            return Result.failure(IllegalArgumentException("INVALID_URL"))
        }
        val current = load(channel)
        if (current.customSources.size >= StreamSourceDefaults.MAX_CUSTOM_SOURCES_PER_CHANNEL) {
            return Result.failure(IllegalStateException("MAX_SOURCES_REACHED"))
        }
        val duplicateDefault = trimmedUrl == channel.streamUrl.trim()
        val duplicateCustom = current.customSources.any { it.url.trim() == trimmedUrl }
        if (duplicateDefault || duplicateCustom) {
            return Result.failure(IllegalArgumentException("DUPLICATE_URL"))
        }
        val entry = StreamSourceEntry(
            id = "src_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            url = trimmedUrl,
            label = label.trim().take(60),
            priority = priority,
            qualityHint = qualityHint?.trim()?.take(20)?.takeIf { it.isNotEmpty() },
            isPlaylistDefault = false,
        )
        val updated = current.copy(
            channelName = channel.name,
            defaultStreamUrl = channel.streamUrl.trim(),
            customSources = current.customSources + entry,
        )
        return if (saveConfig(updated)) {
            Result.success(updated)
        } else {
            Result.failure(IllegalStateException("SAVE_FAILED"))
        }
    }

    fun updateSourcePriority(
        channel: Channel,
        sourceId: String,
        priority: StreamSourcePriority,
    ): ChannelMultiSourceConfig {
        val current = load(channel)
        val updatedList = current.customSources.map { entry ->
            if (entry.id == sourceId) entry.copy(priority = priority) else entry
        }
        val updated = current.copy(
            channelName = channel.name,
            defaultStreamUrl = channel.streamUrl.trim(),
            customSources = updatedList,
        )
        saveConfig(updated)
        return updated
    }

    fun removeSource(channel: Channel, sourceId: String): ChannelMultiSourceConfig {
        val current = load(channel)
        val updatedList = current.customSources.filterNot { it.id == sourceId }
        val updatedStats = current.statsBySourceId - sourceId
        val updatedLast = current.lastSuccessfulSourceId?.takeUnless { it == sourceId }
        val updated = current.copy(
            channelName = channel.name,
            defaultStreamUrl = channel.streamUrl.trim(),
            customSources = updatedList,
            lastSuccessfulSourceId = updatedLast,
            statsBySourceId = updatedStats,
        )
        saveConfig(updated)
        return updated
    }

    fun recordSuccess(
        channel: Channel,
        sourceId: String,
        latencyMs: Long? = null,
        detectedQuality: String? = null,
    ) {
        val now = clockMs()
        updateConfig(channel) { current ->
            val prev = current.statsBySourceId[sourceId] ?: StreamSourceStats()
            val health = if (latencyMs != null && latencyMs >= StreamSourceDefaults.SLOW_LATENCY_THRESHOLD_MS) {
                StreamSourceHealth.SLOW
            } else {
                StreamSourceHealth.ONLINE
            }
            val nextStats = prev.copy(
                status = health,
                lastLatencyMs = latencyMs ?: prev.lastLatencyMs,
                detectedQuality = detectedQuality?.takeIf { it.isNotBlank() } ?: prev.detectedQuality,
                lastErrorCode = null,
                lastCheckedMs = now,
                lastSuccessMs = now,
            )
            current.copy(
                channelName = channel.name,
                defaultStreamUrl = channel.streamUrl.trim(),
                lastSuccessfulSourceId = sourceId,
                statsBySourceId = current.statsBySourceId + (sourceId to nextStats),
            )
        }
    }

    fun recordFailure(
        channel: Channel,
        sourceId: String,
        status: StreamSourceHealth = StreamSourceHealth.ERROR,
        errorCode: Int? = null,
        latencyMs: Long? = null,
    ) {
        val now = clockMs()
        updateConfig(channel) { current ->
            val prev = current.statsBySourceId[sourceId] ?: StreamSourceStats()
            val nextStats = prev.copy(
                status = status,
                lastLatencyMs = latencyMs ?: prev.lastLatencyMs,
                failureCount = prev.failureCount + 1,
                lastErrorCode = errorCode,
                lastCheckedMs = now,
            )
            current.copy(
                channelName = channel.name,
                defaultStreamUrl = channel.streamUrl.trim(),
                statsBySourceId = current.statsBySourceId + (sourceId to nextStats),
            )
        }
    }

    fun recordProbeResult(channel: Channel, result: StreamSourceProbeResult) {
        recordProbeResultByKey(
            channelKey = StreamSourceDefaults.computeChannelKey(channel.streamUrl),
            channelName = channel.name,
            defaultStreamUrl = channel.streamUrl,
            result = result,
        )
    }

    fun recordProbeResultByKey(
        channelKey: String,
        channelName: String,
        defaultStreamUrl: String,
        result: StreamSourceProbeResult,
    ) {
        val now = if (result.checkedAtMs > 0L) result.checkedAtMs else clockMs()
        synchronized(lock) {
            val current = loadByKey(channelKey, channelName, defaultStreamUrl)
            val prev = current.statsBySourceId[result.sourceId] ?: StreamSourceStats()
            val isFailure = result.status == StreamSourceHealth.OFFLINE || result.status == StreamSourceHealth.ERROR
            val nextStats = prev.copy(
                status = result.status,
                lastLatencyMs = result.latencyMs ?: prev.lastLatencyMs,
                detectedQuality = result.detectedQuality?.takeIf { it.isNotBlank() } ?: prev.detectedQuality,
                failureCount = if (isFailure) prev.failureCount + 1 else prev.failureCount,
                lastErrorCode = if (isFailure) result.httpStatusCode else null,
                lastCheckedMs = now,
                lastSuccessMs = if (!isFailure && result.status != StreamSourceHealth.UNKNOWN) now else prev.lastSuccessMs,
            )
            val updated = current.copy(
                channelName = current.channelName.ifBlank { channelName },
                defaultStreamUrl = current.defaultStreamUrl.ifBlank { defaultStreamUrl.trim() },
                statsBySourceId = current.statsBySourceId + (result.sourceId to nextStats),
            )
            saveConfigLocked(updated)
        }
        _revision.value++
    }

    /** Returns all channels that currently have persisted multi-source configs or stats. */
    fun listAllConfigs(): List<ChannelMultiSourceConfig> = synchronized(lock) {
        if (!baseDir.exists() || !baseDir.isDirectory) return emptyList()
        val files = baseDir.listFiles() ?: return emptyList()
        buildList {
            for (file in files) {
                if (!file.isFile || !file.name.endsWith(".json")) continue
                val key = file.name.removeSuffix(".json")
                if (!SHA256_HEX_REGEX.matches(key)) continue
                val cfg = memoryCache[key] ?: readConfigLocked(file, key)?.also { memoryCache[key] = it }
                if (cfg != null) add(cfg)
            }
        }.sortedBy { it.channelName.lowercase() }
    }

    /** Lists only channels where the user explicitly added backup/emergency URLs. */
    fun listConfiguredMultiSourceChannels(): List<ChannelMultiSourceConfig> {
        return listAllConfigs().filter { it.customSources.isNotEmpty() }
    }

    fun saveConfig(config: ChannelMultiSourceConfig): Boolean {
        val ok = synchronized(lock) { saveConfigLocked(config) }
        if (ok) _revision.value++
        return ok
    }

    private fun updateConfig(
        channel: Channel,
        transform: (ChannelMultiSourceConfig) -> ChannelMultiSourceConfig,
    ) {
        val saved = synchronized(lock) {
            val current = load(channel)
            val next = transform(current)
            saveConfigLocked(next)
        }
        if (saved) _revision.value++
    }

    private fun saveConfigLocked(config: ChannelMultiSourceConfig): Boolean {
        val file = fileForKey(config.channelKey) ?: return false
        val hasMeaningfulData = config.customSources.isNotEmpty() ||
            config.lastSuccessfulSourceId != null ||
            config.statsBySourceId.isNotEmpty()
        if (!hasMeaningfulData) {
            memoryCache.remove(config.channelKey)
            return !file.exists() || runCatching { file.delete() }.getOrDefault(false)
        }
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            val encryptedDefault = if (config.defaultStreamUrl.isNotBlank()) {
                encryptUrl(config.defaultStreamUrl.trim()) ?: return false
            } else {
                ""
            }
            val sourcesArray = JSONArray()
            for (entry in config.customSources) {
                val encUrl = encryptUrl(entry.url.trim()) ?: continue
                sourcesArray.put(
                    JSONObject().apply {
                        put(KEY_ID, entry.id)
                        put(KEY_URL, encUrl)
                        put(KEY_LABEL, entry.label)
                        put(KEY_PRIORITY, entry.priority.storageValue)
                        if (!entry.qualityHint.isNullOrBlank()) {
                            put(KEY_QUALITY_HINT, entry.qualityHint)
                        }
                    }
                )
            }
            val statsObj = JSONObject()
            for ((sourceId, stat) in config.statsBySourceId) {
                statsObj.put(
                    sourceId,
                    JSONObject().apply {
                        put(KEY_STATUS, stat.status.storageValue)
                        stat.lastLatencyMs?.let { put(KEY_LATENCY_MS, it) }
                        stat.detectedQuality?.let { put(KEY_DETECTED_QUALITY, it) }
                        put(KEY_FAILURE_COUNT, stat.failureCount)
                        stat.lastErrorCode?.let { put(KEY_LAST_ERROR_CODE, it) }
                        put(KEY_LAST_CHECKED_MS, stat.lastCheckedMs)
                        put(KEY_LAST_SUCCESS_MS, stat.lastSuccessMs)
                    }
                )
            }
            val root = JSONObject().apply {
                put(KEY_VERSION, 1)
                put(KEY_CHANNEL_NAME, config.channelName)
                if (encryptedDefault.isNotEmpty()) put(KEY_DEFAULT_URL, encryptedDefault)
                put(KEY_SOURCES, sourcesArray)
                config.lastSuccessfulSourceId?.let { put(KEY_LAST_SUCCESS_ID, it) }
                put(KEY_STATS, statsObj)
            }
            tempFile.writeText(root.toString(), Charsets.UTF_8)
            val replaced = replaceFileSafely(tempFile, file)
            if (replaced) {
                memoryCache[config.channelKey] = config
            }
            replaced
        } catch (e: Exception) {
            AppLogger.e("ChannelSourceStore", "Failed to save channel sources", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    private fun readConfigLocked(file: File, channelKey: String): ChannelMultiSourceConfig? = try {
        val json = JSONObject(file.readText(Charsets.UTF_8))
        val channelName = json.optString(KEY_CHANNEL_NAME, "")
        val rawDefaultUrl = json.optString(KEY_DEFAULT_URL, "")
        val defaultUrl = if (rawDefaultUrl.isNotEmpty()) decryptUrl(rawDefaultUrl) else ""

        val sources = buildList {
            val arr = json.optJSONArray(KEY_SOURCES)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString(KEY_ID, "").takeIf { it.isNotBlank() } ?: continue
                    val encUrl = obj.optString(KEY_URL, "").takeIf { it.isNotBlank() } ?: continue
                    val url = decryptUrl(encUrl).trim()
                    if (url.isEmpty() || !M3uParser.isValidHttpUrl(url)) continue
                    add(
                        StreamSourceEntry(
                            id = id,
                            url = url,
                            label = obj.optString(KEY_LABEL, ""),
                            priority = StreamSourcePriority.fromStorage(obj.optString(KEY_PRIORITY, "")),
                            qualityHint = obj.optString(KEY_QUALITY_HINT, "").takeIf { it.isNotBlank() },
                            isPlaylistDefault = false,
                        )
                    )
                }
            }
        }

        val stats = buildMap {
            val obj = json.optJSONObject(KEY_STATS)
            if (obj != null) {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val st = obj.optJSONObject(id) ?: continue
                    put(
                        id,
                        StreamSourceStats(
                            status = StreamSourceHealth.fromStorage(st.optString(KEY_STATUS, "")),
                            lastLatencyMs = if (st.has(KEY_LATENCY_MS)) st.optLong(KEY_LATENCY_MS) else null,
                            detectedQuality = st.optString(KEY_DETECTED_QUALITY, "").takeIf { it.isNotBlank() },
                            failureCount = st.optInt(KEY_FAILURE_COUNT, 0).coerceAtLeast(0),
                            lastErrorCode = if (st.has(KEY_LAST_ERROR_CODE)) st.optInt(KEY_LAST_ERROR_CODE) else null,
                            lastCheckedMs = st.optLong(KEY_LAST_CHECKED_MS, 0L),
                            lastSuccessMs = st.optLong(KEY_LAST_SUCCESS_MS, 0L),
                        )
                    )
                }
            }
        }

        val lastSuccessId = json.optString(KEY_LAST_SUCCESS_ID, "").takeIf { it.isNotBlank() }
        ChannelMultiSourceConfig(
            channelKey = channelKey,
            channelName = channelName,
            defaultStreamUrl = defaultUrl,
            customSources = sources,
            lastSuccessfulSourceId = lastSuccessId,
            statsBySourceId = stats,
        )
    } catch (e: Exception) {
        AppLogger.w("ChannelSourceStore", "Failed to read channel sources", e)
        null
    }

    private fun replaceFileSafely(tempFile: File, targetFile: File): Boolean {
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.renameTo(targetFile)) return true
        return try {
            tempFile.copyTo(targetFile, overwrite = true)
            runCatching { tempFile.delete() }
            true
        } catch (e: Exception) {
            AppLogger.e("ChannelSourceStore", "Failed to replace channel source file", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    private fun fileForKey(channelKey: String): File? {
        if (!SHA256_HEX_REGEX.matches(channelKey)) return null
        val candidate = File(baseDir, "$channelKey.json")
        return try {
            val baseCanonical = baseDir.canonicalPath + File.separator
            val fileCanonical = candidate.canonicalPath
            if (fileCanonical.startsWith(baseCanonical)) candidate else null
        } catch (e: Exception) {
            AppLogger.w("ChannelSourceStore", "Invalid channel source path", e)
            null
        }
    }

    companion object {
        private const val DIR_NAME = "channel_sources"
        private const val KEY_VERSION = "v"
        private const val KEY_CHANNEL_NAME = "name"
        private const val KEY_DEFAULT_URL = "default_url"
        private const val KEY_SOURCES = "sources"
        private const val KEY_ID = "id"
        private const val KEY_URL = "url"
        private const val KEY_LABEL = "label"
        private const val KEY_PRIORITY = "priority"
        private const val KEY_QUALITY_HINT = "quality_hint"
        private const val KEY_LAST_SUCCESS_ID = "last_success_id"
        private const val KEY_STATS = "stats"
        private const val KEY_STATUS = "status"
        private const val KEY_LATENCY_MS = "latency_ms"
        private const val KEY_DETECTED_QUALITY = "quality"
        private const val KEY_FAILURE_COUNT = "failures"
        private const val KEY_LAST_ERROR_CODE = "error_code"
        private const val KEY_LAST_CHECKED_MS = "checked_ms"
        private const val KEY_LAST_SUCCESS_MS = "success_ms"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}
