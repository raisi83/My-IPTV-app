package com.example.ui

import com.example.data.AppLanguage
import com.example.data.Channel
import com.example.data.ChannelGroup
import com.example.data.PlaylistNetworkErrorKind

sealed interface PlaylistUiState {
    data object Idle : PlaylistUiState
    data class Loading(val url: String) : PlaylistUiState
    data class Loaded(
        val playlistUrl: String,
        val channels: List<Channel>,
        val groups: List<ChannelGroup>,
    ) : PlaylistUiState

    data class Error(
        val kind: PlaylistErrorKind,
        val networkErrorKind: PlaylistNetworkErrorKind? = null,
        val httpCode: Int? = null,
        val httpMessage: String? = null,
        val detail: String? = null,
        val attemptedUrl: String,
    ) : PlaylistUiState
}

enum class PlaylistErrorKind {
    INVALID_URL,
    EMPTY_PLAYLIST,
    NETWORK_ERROR,
}

data class MainUiState(
    val urlInput: String = "",
    val lastSavedUrl: String = "",
    val playlistState: PlaylistUiState = PlaylistUiState.Idle,
    val selectedGroup: String? = null,
    val searchQuery: String = "",
    val collapsedGroups: Set<String> = emptySet(),
    val activeChannel: Channel? = null,
    val lastFocusedChannelId: String? = null,
    val restoreChannelFocus: Boolean = false,
    val showChangeUrlSheet: Boolean = false,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val showLanguageDialog: Boolean = false,
)
