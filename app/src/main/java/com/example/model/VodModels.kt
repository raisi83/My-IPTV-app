package com.example.model

enum class HomeSection {
    LIVE,
    MOVIES,
    SERIES,
}

data class VodCategory(
    val id: String,
    val name: String,
)

data class MovieItem(
    val id: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val rating: String?,
    val year: String?,
    val containerExtension: String,
)

data class MovieDetails(
    val id: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val description: String?,
    val year: String?,
    val rating: String?,
    val duration: String?,
    val genre: String?,
    val director: String?,
    val containerExtension: String,
)

data class SeriesItem(
    val id: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val rating: String?,
    val year: String?,
    val plot: String?,
)

data class SeriesEpisode(
    val id: String,
    val seriesId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val description: String?,
    val duration: String?,
    val durationSecs: Long?,
    val posterUrl: String?,
    val containerExtension: String,
)

data class SeriesSeason(
    val seasonNumber: Int,
    val name: String?,
    val episodes: List<SeriesEpisode>,
)

data class SeriesDetails(
    val id: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val description: String?,
    val year: String?,
    val rating: String?,
    val genre: String?,
    val seasons: List<SeriesSeason>,
)

enum class VodContentType(val storageValue: String) {
    MOVIE("movie"),
    EPISODE("episode"),
    ;

    companion object {
        fun fromStorage(raw: String?): VodContentType =
            entries.firstOrNull { it.storageValue == raw } ?: MOVIE
    }
}

/**
 * Saved playback progress keyed by content ID per Xtream account.
 * Never holds stream URLs or credentials.
 */
data class VodProgressEntry(
    val contentType: VodContentType,
    val contentId: String,
    val title: String,
    val posterUrl: String?,
    val containerExtension: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    val completed: Boolean = false,
    val seriesId: String? = null,
    val seriesTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
) {
    val progressKey: String
        get() = progressKeyFor(contentType, contentId, seriesId)

    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val isResumable: Boolean
        get() = !completed && positionMs >= RESUME_MIN_MS && (durationMs <= 0L || fraction < COMPLETED_THRESHOLD)

    companion object {
        const val RESUME_MIN_MS = 10_000L
        const val COMPLETED_THRESHOLD = 0.95f

        fun progressKeyFor(
            contentType: VodContentType,
            contentId: String,
            seriesId: String? = null,
        ): String = when (contentType) {
            VodContentType.MOVIE -> "movie:$contentId"
            VodContentType.EPISODE -> "episode:${seriesId.orEmpty()}:$contentId"
        }
    }
}

/**
 * Active VOD playback request. [streamUrl] is built on demand in memory and
 * redacted in [toString] so tokenized URLs are never accidentally logged.
 */
data class VodPlaybackRequest(
    val contentType: VodContentType,
    val contentId: String,
    val title: String,
    val subtitle: String?,
    val posterUrl: String?,
    val streamUrl: String,
    val containerExtension: String,
    val startPositionMs: Long = 0L,
    val seriesId: String? = null,
    val seriesTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val nextEpisode: SeriesEpisode? = null,
) {
    val progressKey: String
        get() = VodProgressEntry.progressKeyFor(contentType, contentId, seriesId)

    override fun toString(): String =
        "VodPlaybackRequest(type=$contentType, id=$contentId, streamUrl=***)"
}

enum class MediaTrackKind {
    AUDIO,
    SUBTITLE,
}

data class MediaTrackOption(
    val id: String,
    val kind: MediaTrackKind,
    val label: String,
    val language: String? = null,
    val isSelected: Boolean = false,
    // ExoPlayer metadata (ignored by mpv)
    val groupIndex: Int = -1,
    val trackIndex: Int = -1,
    // mpv track numeric id (ignored by ExoPlayer)
    val mpvTrackId: Int = -1,
)

enum class VodErrorKind {
    NETWORK,
    EMPTY,
    INVALID_RESPONSE,
}

sealed interface VodLoadState<out T> {
    data object Idle : VodLoadState<Nothing>
    data object Loading : VodLoadState<Nothing>
    data class Loaded<T>(val data: T) : VodLoadState<T>
    data class Error(val kind: VodErrorKind) : VodLoadState<Nothing>
}
