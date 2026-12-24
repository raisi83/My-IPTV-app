package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.MainUiState
import com.example.model.PlaylistErrorKind
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistUiState
import com.example.network.PlaylistRepository
import com.example.parser.M3uParser
import com.example.storage.LocaleHelper
import com.example.storage.PlaylistPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PlaylistPreferences(application.applicationContext)
    private val repository = PlaylistRepository(preferences = preferences)

    private val _uiState = MutableStateFlow(
        MainUiState(appLanguage = LocaleHelper.getSavedLanguage(application.applicationContext))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val savedUrl = repository.lastPlaylistUrlFlow.first()
            if (savedUrl.isNotBlank()) {
                _uiState.update { state ->
                    state.copy(
                        lastSavedUrl = savedUrl,
                        urlInput = if (state.urlInput.isBlank()) savedUrl else state.urlInput,
                    )
                }
            }
        }
        viewModelScope.launch {
            preferences.favoriteStreamUrls.collect { favorites ->
                _uiState.update { state ->
                    val loaded = state.playlistState as? PlaylistUiState.Loaded
                    val hasAnyFavorite = loaded?.channels?.any { it.streamUrl in favorites } == true
                    val nextSelectedGroup = if (state.selectedGroup == FAVORITES_GROUP_KEY && !hasAnyFavorite) {
                        null
                    } else {
                        state.selectedGroup
                    }
                    state.copy(
                        favoriteStreamUrls = favorites,
                        selectedGroup = nextSelectedGroup,
                    )
                }
            }
        }
    }

    fun openLanguageDialog() {
        _uiState.update { it.copy(showLanguageDialog = true) }
    }

    fun dismissLanguageDialog() {
        _uiState.update { it.copy(showLanguageDialog = false) }
    }

    /**
     * Saves the chosen app language synchronously. Returns true when the language changed
     * and the hosting Activity should recreate to apply the new locale immediately.
     */
    fun selectLanguage(language: AppLanguage): Boolean {
        val current = _uiState.value.appLanguage
        LocaleHelper.saveLanguageSync(getApplication(), language)
        _uiState.update {
            it.copy(
                appLanguage = language,
                showLanguageDialog = false,
            )
        }
        return current != language
    }

    fun onUrlInputChange(newUrl: String) {
        _uiState.update { it.copy(urlInput = newUrl) }
    }

    fun clearUrlInput() {
        _uiState.update { it.copy(urlInput = "") }
    }

    fun openChangeUrlSheet() {
        _uiState.update { state ->
            val currentLoadedUrl = (state.playlistState as? PlaylistUiState.Loaded)?.playlistUrl
            state.copy(
                showChangeUrlSheet = true,
                urlInput = currentLoadedUrl ?: state.urlInput,
            )
        }
    }

    fun dismissChangeUrlSheet() {
        _uiState.update { it.copy(showChangeUrlSheet = false) }
    }

    fun loadPlaylist(overrideUrl: String? = null) {
        val rawUrl = (overrideUrl ?: _uiState.value.urlInput).trim()
        if (!M3uParser.isValidHttpUrl(rawUrl)) {
            _uiState.update {
                it.copy(
                    urlInput = rawUrl,
                    showChangeUrlSheet = false,
                    playlistState = PlaylistUiState.Error(
                        kind = PlaylistErrorKind.INVALID_URL,
                        attemptedUrl = rawUrl,
                    ),
                )
            }
            return
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    urlInput = rawUrl,
                    showChangeUrlSheet = false,
                    playlistState = PlaylistUiState.Loading(rawUrl),
                )
            }

            when (val result = repository.fetchAndParsePlaylist(rawUrl)) {
                is PlaylistLoadResult.Success -> {
                    _uiState.update {
                        it.copy(
                            lastSavedUrl = result.playlistUrl,
                            urlInput = result.playlistUrl,
                            selectedGroup = null,
                            searchQuery = "",
                            collapsedGroups = emptySet(),
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = result.channels,
                                groups = result.groups,
                            ),
                        )
                    }
                }

                is PlaylistLoadResult.InvalidUrl -> {
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = PlaylistErrorKind.INVALID_URL,
                                attemptedUrl = rawUrl,
                            ),
                        )
                    }
                }

                is PlaylistLoadResult.EmptyPlaylist -> {
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = PlaylistErrorKind.EMPTY_PLAYLIST,
                                attemptedUrl = rawUrl,
                            ),
                        )
                    }
                }

                is PlaylistLoadResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = PlaylistErrorKind.NETWORK_ERROR,
                                networkErrorKind = result.kind,
                                httpCode = result.httpCode,
                                httpMessage = result.httpMessage,
                                detail = result.detail,
                                attemptedUrl = rawUrl,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun reloadCurrentPlaylist() {
        val url = when (val state = _uiState.value.playlistState) {
            is PlaylistUiState.Loaded -> state.playlistUrl
            is PlaylistUiState.Error -> state.attemptedUrl
            is PlaylistUiState.Loading -> state.url
            PlaylistUiState.Idle -> _uiState.value.urlInput
        }
        if (url.isNotBlank()) {
            loadPlaylist(url)
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(playlistState = PlaylistUiState.Idle) }
    }

    fun onGroupSelected(groupTitle: String?) {
        _uiState.update { it.copy(selectedGroup = groupTitle) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearFilters() {
        _uiState.update { it.copy(selectedGroup = null, searchQuery = "") }
    }

    fun toggleGroupCollapsed(groupTitle: String) {
        _uiState.update { state ->
            val updated = state.collapsedGroups.toMutableSet()
            if (!updated.add(groupTitle)) {
                updated.remove(groupTitle)
            }
            state.copy(collapsedGroups = updated)
        }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch {
            preferences.toggleFavorite(channel.streamUrl)
        }
    }

    fun openChannel(channel: Channel) {
        _uiState.update {
            it.copy(
                activeChannel = channel,
                lastFocusedChannelId = channel.id,
                restoreChannelFocus = false,
            )
        }
    }

    fun closePlayer() {
        _uiState.update {
            it.copy(
                lastFocusedChannelId = it.activeChannel?.id ?: it.lastFocusedChannelId,
                activeChannel = null,
                restoreChannelFocus = true,
            )
        }
    }

    fun onChannelFocusRestored() {
        _uiState.update { it.copy(restoreChannelFocus = false) }
    }

    fun playNextChannel() {
        val loaded = _uiState.value.playlistState as? PlaylistUiState.Loaded ?: return
        val current = _uiState.value.activeChannel ?: return
        val list = filteredChannels(
            loaded.channels,
            _uiState.value.selectedGroup,
            _uiState.value.searchQuery,
            _uiState.value.favoriteStreamUrls,
        ).ifEmpty { loaded.channels }
        if (list.isEmpty()) return
        val currentIndex = list.indexOfFirst { it.id == current.id }
        val nextIndex = if (currentIndex == -1) 0 else (currentIndex + 1) % list.size
        val nextChannel = list[nextIndex]
        _uiState.update {
            it.copy(
                activeChannel = nextChannel,
                lastFocusedChannelId = nextChannel.id,
            )
        }
    }

    fun playPreviousChannel() {
        val loaded = _uiState.value.playlistState as? PlaylistUiState.Loaded ?: return
        val current = _uiState.value.activeChannel ?: return
        val list = filteredChannels(
            loaded.channels,
            _uiState.value.selectedGroup,
            _uiState.value.searchQuery,
            _uiState.value.favoriteStreamUrls,
        ).ifEmpty { loaded.channels }
        if (list.isEmpty()) return
        val currentIndex = list.indexOfFirst { it.id == current.id }
        val prevIndex = if (currentIndex <= 0) list.lastIndex else currentIndex - 1
        val prevChannel = list[prevIndex]
        _uiState.update {
            it.copy(
                activeChannel = prevChannel,
                lastFocusedChannelId = prevChannel.id,
            )
        }
    }

    companion object {
        fun filteredChannels(
            channels: List<Channel>,
            selectedGroup: String?,
            searchQuery: String,
            favoriteStreamUrls: Set<String> = emptySet(),
        ): List<Channel> {
            val query = searchQuery.trim()
            return channels.filter { channel ->
                val matchesGroup = when (selectedGroup) {
                    null -> true
                    FAVORITES_GROUP_KEY -> channel.streamUrl in favoriteStreamUrls
                    else -> channel.groupTitle == selectedGroup
                }
                val matchesQuery = query.isEmpty() ||
                    channel.name.contains(query, ignoreCase = true) ||
                    channel.groupTitle.contains(query, ignoreCase = true)
                matchesGroup && matchesQuery
            }
        }
    }
}
