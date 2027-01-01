package com.example.model

import java.net.URI
import java.security.MessageDigest

enum class StreamSourcePriority(val storageValue: String, val sortOrder: Int) {
    PRIMARY("primary", 0),
    BACKUP("backup", 1),
    EMERGENCY("emergency", 2),
    ;

    companion object {
        fun fromStorage(raw: String?): StreamSourcePriority {
            return entries.firstOrNull { it.storageValue == raw } ?: BACKUP
        }
    }
}

enum class StreamSourceHealth(val storageValue: String) {
    UNKNOWN("unknown"),
    TESTING("testing"),
    ONLINE("online"),
    SLOW("slow"),
    OFFLINE("offline"),
    ERROR("error"),
    ;

    companion object {
        fun fromStorage(raw: String?): StreamSourceHealth {
            return entries.firstOrNull { it.storageValue == raw } ?: UNKNOWN
        }
    }
}

data class StreamSourceEntry(
    val id: String,
    val url: String,
    val label: String = "",
    val priority: StreamSourcePriority = StreamSourcePriority.BACKUP,
    val qualityHint: String? = null,
    val isPlaylistDefault: Boolean = false,
)

data class StreamSourceStats(
    val status: StreamSourceHealth = StreamSourceHealth.UNKNOWN,
    val lastLatencyMs: Long? = null,
    val detectedQuality: String? = null,
    val failureCount: Int = 0,
    val lastErrorCode: Int? = null,
    val lastCheckedMs: Long = 0L,
    val lastSuccessMs: Long = 0L,
)

data class ChannelMultiSourceConfig(
    val channelKey: String,
    val channelName: String = "",
    val defaultStreamUrl: String = "",
    val customSources: List<StreamSourceEntry> = emptyList(),
    val lastSuccessfulSourceId: String? = null,
    val statsBySourceId: Map<String, StreamSourceStats> = emptyMap(),
)

data class StreamSourceProbeResult(
    val sourceId: String,
    val status: StreamSourceHealth,
    val latencyMs: Long?,
    val detectedQuality: String? = null,
    val httpStatusCode: Int? = null,
    val checkedAtMs: Long = 0L,
)

object StreamSourceDefaults {
    const val PLAYLIST_DEFAULT_ID = "default_primary"
    const val MAX_CUSTOM_SOURCES_PER_CHANNEL = 10
    const val SLOW_LATENCY_THRESHOLD_MS = 2_000L

    fun computeChannelKey(streamUrl: String): String {
        val normalized = streamUrl.trim()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /**
     * Combines the channel's own stream URL (always present as Primary default) with
     * only the user-approved custom URLs saved for this channel.
     */
    fun buildAllSources(
        channel: Channel,
        config: ChannelMultiSourceConfig?,
    ): List<StreamSourceEntry> = buildAllSources(
        defaultStreamUrl = channel.streamUrl,
        defaultQualityHint = channel.activeQualityLabel(),
        config = config,
    )

    fun buildAllSources(
        defaultStreamUrl: String,
        defaultQualityHint: String? = null,
        config: ChannelMultiSourceConfig?,
    ): List<StreamSourceEntry> {
        val normalizedDefault = defaultStreamUrl.trim()
        val defaultEntry = StreamSourceEntry(
            id = PLAYLIST_DEFAULT_ID,
            url = normalizedDefault,
            label = "",
            priority = StreamSourcePriority.PRIMARY,
            qualityHint = defaultQualityHint,
            isPlaylistDefault = true,
        )
        val extras = config?.customSources
            ?.filter { it.url.isNotBlank() && it.id != PLAYLIST_DEFAULT_ID && it.url.trim() != normalizedDefault }
            .orEmpty()
            .sortedBy { it.priority.sortOrder }
        return listOf(defaultEntry) + extras
    }

    /**
     * Returns playback attempt order: the last known working server first (when valid),
     * then remaining sources sorted by Primary -> Backup -> Emergency.
     */
    fun buildPlaybackOrder(
        sources: List<StreamSourceEntry>,
        lastSuccessfulSourceId: String?,
    ): List<StreamSourceEntry> {
        if (sources.size <= 1) return sources
        val sortedByPriority = sources.sortedWith(
            compareBy<StreamSourceEntry> { it.priority.sortOrder }
                .thenBy { if (it.isPlaylistDefault) 0 else 1 }
        )
        if (lastSuccessfulSourceId.isNullOrBlank()) return sortedByPriority
        val preferred = sortedByPriority.firstOrNull { it.id == lastSuccessfulSourceId } ?: return sortedByPriority
        return listOf(preferred) + sortedByPriority.filterNot { it.id == preferred.id }
    }

    /** Masks sensitive query parameters and credentials before showing a URL in UI. */
    fun maskUrlForDisplay(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "http"
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return sanitizeFallbackUrl(trimmed).take(48)
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val path = uri.rawPath.orEmpty()
            val shortPath = when {
                path.isBlank() || path == "/" -> ""
                path.length <= 28 -> path
                else -> "/…/${path.substringAfterLast('/')}"
            }
            val querySuffix = if (!uri.rawQuery.isNullOrBlank()) "?…" else ""
            "$scheme://$host$portPart$shortPath$querySuffix"
        } catch (_: Exception) {
            sanitizeFallbackUrl(trimmed).take(48)
        }
    }

    private fun sanitizeFallbackUrl(raw: String): String {
        val hasScheme = "://" in raw
        val scheme = if (hasScheme) raw.substringBefore("://").lowercase() else ""
        val withoutScheme = if (hasScheme) raw.substringAfter("://") else raw
        val beforeQuery = withoutScheme.substringBefore('?').substringBefore('#')
        val authority = beforeQuery.substringBefore('/').substringAfterLast('@')
        val path = if ('/' in beforeQuery) "/${beforeQuery.substringAfter('/')}" else ""
        val querySuffix = if ('?' in withoutScheme) "?…" else ""
        val prefix = if (scheme == "http" || scheme == "https") "$scheme://" else ""
        return "$prefix$authority$path$querySuffix"
    }

    /** Returns only host/port for safe diagnostic logging without leaking paths or secrets. */
    fun hostForLog(rawUrl: String): String = try {
        val uri = URI(rawUrl.trim())
        val host = uri.host?.takeIf { it.isNotBlank() } ?: "unknown"
        if (uri.port > 0) "$host:${uri.port}" else host
    } catch (_: Exception) {
        "unknown"
    }

    fun formatDisplayLabel(source: StreamSourceEntry, defaultLabel: String): String {
        val trimmedLabel = source.label.trim()
        if (trimmedLabel.isNotEmpty()) return trimmedLabel
        val masked = maskUrlForDisplay(source.url)
        return if (source.isPlaylistDefault) {
            if (masked.isNotEmpty()) "$defaultLabel ($masked)" else defaultLabel
        } else {
            masked.ifEmpty { source.id }
        }
    }

    fun formatQualityLabel(entry: StreamSourceEntry, stats: StreamSourceStats?): String? {
        return stats?.detectedQuality?.takeIf { it.isNotBlank() }
            ?: entry.qualityHint?.takeIf { it.isNotBlank() }
    }

    fun resolutionToQualityLabel(width: Int, height: Int): String? {
        val maxDim = maxOf(width, height)
        val minDim = minOf(width, height)
        return when {
            width <= 0 || height <= 0 -> null
            maxDim >= 3600 || minDim >= 2000 -> "4K"
            maxDim >= 1800 || minDim >= 1000 -> "1080p"
            maxDim >= 1200 || minDim >= 700 -> "720p"
            minDim >= 500 -> "576p"
            minDim >= 400 -> "480p"
            else -> "${width}x${height}"
        }
    }
}
