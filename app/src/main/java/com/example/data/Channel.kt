package com.example.data

enum class StreamType {
    HLS,
    MPEG_TS,
    UNKNOWN,
}

data class Channel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val groupTitle: String,
    val streamType: StreamType,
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
    ) : PlaylistLoadResult

    data object InvalidUrl : PlaylistLoadResult

    data object EmptyPlaylist : PlaylistLoadResult

    data class NetworkError(
        val message: String,
        val httpCode: Int? = null,
    ) : PlaylistLoadResult
}
