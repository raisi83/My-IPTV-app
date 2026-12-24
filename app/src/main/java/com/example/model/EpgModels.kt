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
    ) : EpgUiState

    data class Error(
        val kind: EpgErrorKind,
    ) : EpgUiState
}
