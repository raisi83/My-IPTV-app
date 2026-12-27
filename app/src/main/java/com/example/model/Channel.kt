package com.example.model

enum class StreamType {
    HLS,
    MPEG_TS,
    UNKNOWN,
}

enum class PlaylistNetworkErrorKind {
    HTTP_STATUS,
    FILE_TOO_LARGE,
    UNKNOWN_HOST,
    TIMEOUT,
    IO_ERROR,
}

data class Channel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val groupTitle: String,
    val streamType: StreamType,
    val fallbackIndex: Int? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val tvArchiveDurationDays: Int = 0,
    val qualityVariants: List<ChannelQualityVariant> = emptyList(),
)

data class ChannelGroup(
    val title: String,
    val channels: List<Channel>,
)

sealed interface PlaylistLoadResult {
    data class Success(
        val playlistUrl: String,
        val channels: List<Channel>,
        val groups: List<ChannelGroup>,
        val epgUrl: String? = null,
        val fromCache: Boolean = false,
    ) : PlaylistLoadResult

    data object InvalidUrl : PlaylistLoadResult

    data object EmptyPlaylist : PlaylistLoadResult

    data class NetworkError(
        val kind: PlaylistNetworkErrorKind,
        val httpCode: Int? = null,
        val httpMessage: String? = null,
        val detail: String? = null,
    ) : PlaylistLoadResult

    data class XtreamError(
        val kind: XtreamAuthErrorKind,
    ) : PlaylistLoadResult
}
