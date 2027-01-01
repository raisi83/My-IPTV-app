package com.example.model

/** Single programme entry parsed from an XMLTV guide (kept only within the next 24h window). */
data class EpgProgramme(
    val title: String,
    val startMs: Long,
    val stopMs: Long,
)

/** Resolved current and next programmes for a channel at a given timestamp. */
data class EpgNowNext(
    val current: EpgProgramme? = null,
    val next: EpgProgramme? = null,
    val progress: Float = 0f,
) {
    val hasAny: Boolean get() = current != null || next != null

    companion object {
        fun compute(programmes: List<EpgProgramme>?, nowMs: Long): EpgNowNext? {
            if (programmes.isNullOrEmpty()) return null
            var current: EpgProgramme? = null
            var next: EpgProgramme? = null

            for (programme in programmes) {
                if (programme.stopMs <= nowMs) continue
                if (current == null && programme.startMs <= nowMs) {
                    current = programme
                } else if (next == null && programme.startMs >= (current?.stopMs ?: nowMs)) {
                    next = programme
                    break
                }
            }

            if (current == null && next == null) return null

            val progress = if (current != null) {
                val duration = (current.stopMs - current.startMs).coerceAtLeast(1L)
                ((nowMs - current.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            return EpgNowNext(
                current = current,
                next = next,
                progress = progress,
            )
        }
    }
}

enum class EpgSourceKind {
    NONE,
    MANUAL,
    PLAYLIST_HEADER,
    XTREAM,
}

enum class EpgErrorKind {
    INVALID_URL,
    EMPTY_GUIDE,
    FILE_TOO_LARGE,
    NETWORK_ERROR,
    PARSE_ERROR,
}

sealed interface EpgUiState {
    data object Idle : EpgUiState
    data object Loading : EpgUiState
    data class Loaded(
        val channelCount: Int,
        val programmeCount: Int,
        val updatedAtMs: Long,
        val fromCache: Boolean,
        val activeSourceCount: Int = 1,
        val failedSourceCount: Int = 0,
    ) : EpgUiState

    data class Error(
        val kind: EpgErrorKind,
    ) : EpgUiState
}

enum class EpgSourceStatusKind {
    IDLE,
    LOADING,
    LOADED,
    ERROR,
    SKIPPED,
}

data class EpgSourceStatus(
    val url: String,
    val kind: EpgSourceStatusKind,
    val channelCount: Int = 0,
    val programmeCount: Int = 0,
    val fromCache: Boolean = false,
    val errorKind: EpgErrorKind? = null,
)

/**
 * Helpers for storing, deduplicating, parsing, and safely displaying multiple EPG URLs.
 * Never logs raw URLs or reveals query credentials in UI labels.
 */
object EpgUrlList {
    const val MAX_MANUAL_URLS = 8
    private val SPLIT_REGEX = Regex("[\\r\\n,;\\s]+")
    private val SENSITIVE_QUERY_KEYS = setOf(
        "password", "pass", "pwd", "p",
        "user", "username", "u",
        "token", "access_token", "api_key", "apikey", "key",
        "auth", "secret", "sig", "mac", "sid", "session",
    )

    /** Splits pasted or typed input containing one or more URLs separated by newlines, commas, semicolons, or whitespace. */
    fun splitCandidates(raw: String): List<String> = raw
        .trim()
        .split(SPLIT_REGEX)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    /** Deduplicates and caps a list of URLs, preserving order. */
    fun normalize(urls: List<String>, maxCount: Int = MAX_MANUAL_URLS): List<String> {
        val seen = LinkedHashSet<String>()
        for (url in urls) {
            val trimmed = url.trim()
            if (trimmed.isNotEmpty()) {
                seen.add(trimmed)
                if (seen.size >= maxCount) break
            }
        }
        return seen.toList()
    }

    /** Encodes URLs as newline-separated text for encrypted storage. */
    fun encode(urls: List<String>): String = normalize(urls).joinToString("\n")

    /** Decodes newline-separated (or single legacy) EPG URL storage into a clean ordered list. */
    fun decode(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return normalize(raw.lineSequence().toList())
    }

    /**
     * Returns a compact, credential-safe display label (host + path) for TV and phone lists.
     * Query parameters with sensitive keys are masked so secrets never appear on screen.
     */
    fun formatDisplayLabel(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val uri = java.net.URI(trimmed)
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return sanitizeFallbackUrl(trimmed).take(48)
            val path = uri.rawPath.orEmpty()
            val query = uri.rawQuery
            val suffix = if (query.isNullOrBlank()) {
                ""
            } else {
                val hasSensitive = query.split('&').any { pair ->
                    val key = pair.substringBefore('=').lowercase(java.util.Locale.ROOT)
                    key in SENSITIVE_QUERY_KEYS
                }
                if (hasSensitive) "?•••" else "?${query.take(24)}"
            }
            val label = "$host$path$suffix"
            if (label.length > 56) label.take(55) + "…" else label
        } catch (_: Exception) {
            sanitizeFallbackUrl(trimmed).take(48)
        }
    }

    private fun sanitizeFallbackUrl(raw: String): String {
        val withoutScheme = raw.substringAfter("://")
        val beforeQuery = withoutScheme.substringBefore('?').substringBefore('#')
        val authority = beforeQuery.substringBefore('/').substringAfterLast('@')
        val path = if ('/' in beforeQuery) "/${beforeQuery.substringAfter('/')}" else ""
        return "$authority$path"
    }
}
