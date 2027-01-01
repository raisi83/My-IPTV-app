package com.example.model

sealed interface PlaylistUiState {
    data object Idle : PlaylistUiState
    data class Loading(val url: String) : PlaylistUiState
    data class Loaded(
        val playlistUrl: String,
        val channels: List<Channel>,
        val groups: List<ChannelGroup>,
        val epgUrl: String? = null,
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
    XTREAM_WRONG_CREDENTIALS,
    XTREAM_EXPIRED_ACCOUNT,
    XTREAM_SERVER_UNREACHABLE,
}

const val FAVORITES_GROUP_KEY = "__favorites__"

data class MainUiState(
    val sourceMode: LoginSourceMode = LoginSourceMode.M3U_URL,
    val loadedSourceMode: LoginSourceMode? = null,
    val urlInput: String = "",
    val lastSavedUrl: String = "",
    val xtreamServerUrl: String = "",
    val xtreamUsername: String = "",
    val xtreamPassword: String = "",
    val hasSavedXtreamCredentials: Boolean = false,
    val playlistState: PlaylistUiState = PlaylistUiState.Idle,
    /** True while startup is signing in with the saved account or playlist. */
    val isAutoSigningIn: Boolean = false,
    val selectedGroup: String? = null,
    val searchQuery: String = "",
    val collapsedGroups: Set<String> = emptySet(),
    val favoriteStreamUrls: Set<String> = emptySet(),
    val favoriteOrderedUrls: List<String> = emptyList(),
    val activeChannel: Channel? = null,
    val lastFocusedChannelId: String? = null,
    val restoreChannelFocus: Boolean = false,
    val showChangeUrlSheet: Boolean = false,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val showLanguageDialog: Boolean = false,
    val playlistLoadVersion: Long = 0L,
    val visibleCategories: List<String> = emptyList(),
    val hiddenCategories: List<HiddenCategoryItem> = emptyList(),
    val hiddenChannels: List<HiddenChannelItem> = emptyList(),
    val hasCustomLayout: Boolean = false,
    val showLayoutSettingsDialog: Boolean = false,
    val activeMoveTarget: MoveTarget? = null,
    val channelMenuTarget: Channel? = null,
    val categoryMenuTarget: String? = null,
    val moveToCategoryTarget: Channel? = null,
    val channelMergeMode: ChannelMergeMode = ChannelMergeMode.OFF,
    val manualQualityTarget: Channel? = null,
    val customCategories: Set<String> = emptySet(),
    val categoryRenames: Map<String, String> = emptyMap(),
    val channelSortMode: ChannelSortMode = ChannelSortMode.DEFAULT,
    val groupSortMode: GroupSortMode = GroupSortMode.DEFAULT,
    val removeNamePrefixes: Boolean = false,
    val showCreateCategoryDialog: Boolean = false,
    val renameCategoryTarget: String? = null,
    val renameChannelTarget: Channel? = null,
    val selectedChannelPriorities: Map<String, Int> = emptyMap(),
    val selectedCategoryPriorities: Map<String, Int> = emptyMap(),
    val selectedItemCount: Int = 0,
    val selectedChannelCount: Int = 0,
    val selectedCategoryCount: Int = 0,
    val hasSelectedChannelsInCurrentGroup: Boolean = false,
    val isBatchMoveToCategoryOpen: Boolean = false,
    val isManagementMode: Boolean = false,
    val channelPlayerEngineById: Map<String, ChannelPlayerEngine> = emptyMap(),
    val categoryPlayerEngines: Map<String, ChannelPlayerEngine> = emptyMap(),
    val showBatchEngineDialog: Boolean = false,
    val engineDialogTargetChannel: Channel? = null,
    val engineDialogTargetCategory: String? = null,
    val showConfirmDeleteDialog: Boolean = false,
    val pendingDeleteCount: Int = 0,
    val showBatchSortDialog: Boolean = false,
)
