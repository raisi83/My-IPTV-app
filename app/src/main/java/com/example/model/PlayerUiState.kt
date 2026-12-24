package com.example.model

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout

enum class PlaybackErrorKind {
    NETWORK,
    TIMEOUT,
    INVALID_SOURCE,
    CODEC,
    INVALID_URL,
    UNKNOWN,
}

data class PlaybackError(
    val kind: PlaybackErrorKind,
    val detail: String,
    val errorCodeName: String? = null,
    val httpStatusCode: Int? = null,
)

enum class VideoResizeMode {
    FIT,
    ZOOM,
    FILL,
    RATIO_16_9,
    ;

    fun next(): VideoResizeMode = when (this) {
        FIT -> ZOOM
        ZOOM -> FILL
        FILL -> RATIO_16_9
        RATIO_16_9 -> FIT
    }

    @OptIn(UnstableApi::class)
    fun toMedia3ResizeMode(): Int = when (this) {
        FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }
}

sealed interface PlaybackStatus {
    data object Idle : PlaybackStatus
    data object Buffering : PlaybackStatus
    data object Playing : PlaybackStatus
    data object Paused : PlaybackStatus
    data object Ended : PlaybackStatus
    data class Error(val error: PlaybackError) : PlaybackStatus
}

enum class BufferMode(
    val storageValue: String,
    val mpvCacheSecs: Int,
    val mpvDemuxerMaxBytes: String,
) {
    LOW(
        storageValue = "low",
        mpvCacheSecs = 5,
        mpvDemuxerMaxBytes = "16MiB",
    ),
    NORMAL(
        storageValue = "normal",
        mpvCacheSecs = 15,
        mpvDemuxerMaxBytes = "32MiB",
    ),
    HIGH(
        storageValue = "high",
        mpvCacheSecs = 45,
        mpvDemuxerMaxBytes = "64MiB",
    ),
    ;

    companion object {
        fun fromStorage(raw: String?): BufferMode {
            return entries.firstOrNull { it.storageValue == raw } ?: NORMAL
        }
    }
}
