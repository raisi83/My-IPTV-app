package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.EpgErrorKind
import com.example.model.EpgSourceKind
import com.example.model.EpgUiState
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.PlaylistErrorKind
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistUiState
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.network.EpgLoadResult
import com.example.network.EpgRepository
import com.example.network.PlaylistRepository
import com.example.network.XtreamApiClient
import com.example.parser.M3uParser
import com.example.storage.EpgCacheStore
import com.example.storage.LocaleHelper
import com.example.storage.PlaylistPreferences
import com.example.storage.XtreamCredentialsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PlaylistPreferences(application.applicationContext)
    private val repository = PlaylistRepository(preferences = preferences)
    private val xtreamStore = XtreamCredentialsStore(application.applicationContext)
    private val xtreamClient = XtreamApiClient()
    private val epgCacheStore = EpgCacheStore(application.applicationContext)
    private val epgRepository = EpgRepository(cacheStore = epgCacheStore)

    private val _uiState = MutableStateFlow(
        MainUiState(appLanguage = LocaleHelper.getSavedLanguage(application.applicationContext))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _nowEpochMs = MutableStateFlow(System.currentTimeMillis())
    val nowEpochMs: StateFlow<Long> = _nowEpochMs.asStateFlow()

    private var loadJob: Job? = null
    private var epgJob: Job? = null

    init {
        viewModelScope.launch {
            val savedUrl = repository.lastPlaylistUrlFlow.first()
            val savedManualEpgUrl = preferences.manualEpgUrl.first()
            val savedMode = preferences.lastSourceMode.first()
            val savedXtream = withContext(Dispatchers.IO) { xtreamStore.load() }
            _uiState.update { state ->
                state.copy(
                    sourceMode = savedMode,
                    lastSavedUrl = savedUrl,
                    manualEpgUrl = savedManualEpgUrl,
                    manualEpgUrlInput = savedManualEpgUrl,
                    urlInput = if (state.urlInput.isBlank() && savedUrl.isNotBlank()) savedUrl else state.urlInput,
                    xtreamServerUrl = if (state.xtreamServerUrl.isBlank() && savedXtream != null) {
                        savedXtream.serverUrl
                    } else {
                        state.xtreamServerUrl
                    },
                    xtreamUsername = if (state.xtreamUsername.isBlank() && savedXtream != null) {
                        savedXtream.username
                    } else {
                        state.xtreamUsername
                    },
                    xtreamPassword = if (state.xtreamPassword.isBlank() && savedXtream != null) {
                        savedXtream.password
                    } else {
                        state.xtreamPassword
                    },
                    hasSavedXtreamCredentials = savedXtream != null,
                )
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                if (_uiState.value.epgByChannelId.isNotEmpty()) {
                    _nowEpochMs.value = System.currentTimeMillis()
                }
            }
        }
        viewModelScope.launch {
            preferences.migrateFavorites()
            val loadedChannels = _uiState
                .map { (it.playlistState as? PlaylistUiState.Loaded)?.channels }
                .distinctUntilChanged()
            combine(preferences.favoriteStreamUrls, loadedChannels) { keys, channels ->
                channels.orEmpty()
                    .filter { preferences.favoriteKey(it.streamUrl) in keys }
                    .map { it.streamUrl }
                    .toSet()
            }.flowOn(Dispatchers.Default).collect { favorites ->
                _uiState.update { state ->
                    val loaded = state.playlistState as? PlaylistUiState.Loaded
                    val hasAnyFavorite = loaded?.channels?.any { it.streamUrl in favorites } == true
                    val nextSelectedGroup = if (loaded != null && state.selectedGroup == FAVORITES_GROUP_KEY && !hasAnyFavorite) {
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

    fun selectSourceMode(mode: LoginSourceMode) {
        _uiState.update {
            it.copy(
                sourceMode = mode,
                playlistState = if (it.playlistState is PlaylistUiState.Error) {
                    PlaylistUiState.Idle
                } else {
                    it.playlistState
                },
            )
        }
    }

    fun onXtreamServerUrlChange(value: String) {
        _uiState.update { it.copy(xtreamServerUrl = value) }
    }

    fun onXtreamUsernameChange(value: String) {
        _uiState.update { it.copy(xtreamUsername = value) }
    }

    fun onXtreamPasswordChange(value: String) {
        _uiState.update { it.copy(xtreamPassword = value) }
    }

    fun clearSavedXtreamCredentials() {
        viewModelScope.launch(Dispatchers.IO) {
            xtreamStore.clear()
        }
        _uiState.update {
            it.copy(
                xtreamServerUrl = "",
                xtreamUsername = "",
                xtreamPassword = "",
                hasSavedXtreamCredentials = false,
            )
        }
    }

    fun onUrlInputChange(newUrl: String) {
        _uiState.update { it.copy(urlInput = newUrl) }
    }

    fun clearUrlInput() {
        _uiState.update { it.copy(urlInput = "") }
    }

    fun openChangeUrlSheet() {
        _uiState.update { state ->
            val currentLoadedUrl = if (state.loadedSourceMode == LoginSourceMode.M3U_URL) {
                (state.playlistState as? PlaylistUiState.Loaded)?.playlistUrl
            } else {
                null
            }
            state.copy(
                showChangeUrlSheet = true,
                sourceMode = state.loadedSourceMode ?: state.sourceMode,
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
                    preferences.saveLastSourceMode(LoginSourceMode.M3U_URL)
                    preferences.savePlaylistEpgUrl(result.epgUrl)
                    _uiState.update {
                        it.copy(
                            sourceMode = LoginSourceMode.M3U_URL,
                            loadedSourceMode = LoginSourceMode.M3U_URL,
                            lastSavedUrl = result.playlistUrl,
                            urlInput = result.playlistUrl,
                            playlistEpgUrl = result.epgUrl,
                            selectedGroup = null,
                            searchQuery = "",
                            collapsedGroups = emptySet(),
                            epgByChannelId = emptyMap(),
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = result.channels,
                                groups = result.groups,
                                epgUrl = result.epgUrl,
                            ),
                        )
                    }
                    loadEpgForCurrentPlaylist(forceRefresh = false)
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

                is PlaylistLoadResult.XtreamError -> Unit
            }
        }
    }

    fun loginXtream() {
        val snapshot = _uiState.value
        val serverUrl = snapshot.xtreamServerUrl.trim().trimEnd('/')
        val username = snapshot.xtreamUsername.trim()
        val password = snapshot.xtreamPassword

        val missingLogin = username.isEmpty() || password.isEmpty()
        if (!M3uParser.isValidHttpUrl(serverUrl) || missingLogin) {
            _uiState.update {
                it.copy(
                    xtreamServerUrl = serverUrl,
                    xtreamUsername = username,
                    showChangeUrlSheet = false,
                    playlistState = PlaylistUiState.Error(
                        kind = if (M3uParser.isValidHttpUrl(serverUrl)) {
                            PlaylistErrorKind.XTREAM_WRONG_CREDENTIALS
                        } else {
                            PlaylistErrorKind.INVALID_URL
                        },
                        attemptedUrl = "",
                    ),
                )
            }
            return
        }

        val credentials = XtreamCredentials(
            serverUrl = serverUrl,
            username = username,
            password = password,
        )

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    sourceMode = LoginSourceMode.XTREAM,
                    xtreamServerUrl = serverUrl,
                    xtreamUsername = username,
                    showChangeUrlSheet = false,
                    playlistState = PlaylistUiState.Loading(url = ""),
                )
            }

            when (val result = xtreamClient.loadLiveChannels(credentials)) {
                is PlaylistLoadResult.Success -> {
                    val savedOk = withContext(Dispatchers.IO) { xtreamStore.save(credentials) }
                    preferences.saveLastSourceMode(LoginSourceMode.XTREAM)
                    preferences.savePlaylistEpgUrl(null)
                    _uiState.update {
                        it.copy(
                            sourceMode = LoginSourceMode.XTREAM,
                            loadedSourceMode = LoginSourceMode.XTREAM,
                            hasSavedXtreamCredentials = savedOk || it.hasSavedXtreamCredentials,
                            playlistEpgUrl = result.epgUrl,
                            selectedGroup = null,
                            searchQuery = "",
                            collapsedGroups = emptySet(),
                            epgByChannelId = emptyMap(),
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = result.channels,
                                groups = result.groups,
                                epgUrl = result.epgUrl,
                            ),
                        )
                    }
                    loadEpgForCurrentPlaylist(forceRefresh = false)
                }

                is PlaylistLoadResult.InvalidUrl -> {
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = PlaylistErrorKind.INVALID_URL,
                                attemptedUrl = "",
                            ),
                        )
                    }
                }

                is PlaylistLoadResult.EmptyPlaylist -> {
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = PlaylistErrorKind.EMPTY_PLAYLIST,
                                attemptedUrl = "",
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
                                detail = null,
                                attemptedUrl = "",
                            ),
                        )
                    }
                }

                is PlaylistLoadResult.XtreamError -> {
                    val errorKind = when (result.kind) {
                        XtreamAuthErrorKind.WRONG_CREDENTIALS -> PlaylistErrorKind.XTREAM_WRONG_CREDENTIALS
                        XtreamAuthErrorKind.EXPIRED_ACCOUNT -> PlaylistErrorKind.XTREAM_EXPIRED_ACCOUNT
                        XtreamAuthErrorKind.SERVER_UNREACHABLE -> PlaylistErrorKind.XTREAM_SERVER_UNREACHABLE
                    }
                    _uiState.update {
                        it.copy(
                            playlistState = PlaylistUiState.Error(
                                kind = errorKind,
                                attemptedUrl = "",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun reloadCurrentPlaylist() {
        val state = _uiState.value
        val activeMode = if (state.playlistState is PlaylistUiState.Loaded) {
            state.loadedSourceMode ?: state.sourceMode
        } else {
            state.sourceMode
        }
        if (activeMode == LoginSourceMode.XTREAM) {
            loginXtream()
            return
        }
        val url = when (val playlistState = state.playlistState) {
            is PlaylistUiState.Loaded -> playlistState.playlistUrl
            is PlaylistUiState.Error -> playlistState.attemptedUrl
            is PlaylistUiState.Loading -> playlistState.url
            PlaylistUiState.Idle -> state.urlInput
        }
        if (url.isNotBlank()) {
            loadPlaylist(url)
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(playlistState = PlaylistUiState.Idle) }
    }

    fun openEpgDialog() {
        _uiState.update {
            it.copy(
                showEpgDialog = true,
                manualEpgUrlInput = it.manualEpgUrl,
            )
        }
    }

    fun dismissEpgDialog() {
        _uiState.update { it.copy(showEpgDialog = false) }
    }

    fun onManualEpgUrlInputChange(value: String) {
        _uiState.update { it.copy(manualEpgUrlInput = value) }
    }

    fun clearManualEpgUrlInput() {
        _uiState.update { it.copy(manualEpgUrlInput = "") }
    }

    fun saveAndLoadManualEpgUrl() {
        val raw = _uiState.value.manualEpgUrlInput.trim()
        if (raw.isNotEmpty() && !M3uParser.isValidHttpUrl(raw)) {
            _uiState.update {
                it.copy(epgState = EpgUiState.Error(EpgErrorKind.INVALID_URL))
            }
            return
        }
        viewModelScope.launch {
            preferences.saveManualEpgUrl(raw)
            _uiState.update {
                it.copy(
                    manualEpgUrl = raw,
                    manualEpgUrlInput = raw,
                    epgSourceKind = if (raw.isNotEmpty()) EpgSourceKind.MANUAL else it.epgSourceKind,
                    epgState = if (it.playlistState !is PlaylistUiState.Loaded) {
                        EpgUiState.Idle
                    } else {
                        it.epgState
                    },
                )
            }
            loadEpgForCurrentPlaylist(forceRefresh = true)
        }
    }

    fun clearSavedManualEpgUrl() {
        viewModelScope.launch {
            preferences.saveManualEpgUrl("")
            _uiState.update {
                it.copy(
                    manualEpgUrl = "",
                    manualEpgUrlInput = "",
                    epgByChannelId = emptyMap(),
                )
            }
            loadEpgForCurrentPlaylist(forceRefresh = false)
        }
    }

    fun refreshEpg() {
        loadEpgForCurrentPlaylist(forceRefresh = true)
    }

    private fun resolveActiveEpgSource(state: MainUiState): Pair<String?, EpgSourceKind> {
        val manual = state.manualEpgUrl.trim()
        if (manual.isNotEmpty()) {
            return manual to EpgSourceKind.MANUAL
        }
        val autoUrl = state.playlistEpgUrl?.trim().orEmpty()
        if (autoUrl.isNotEmpty()) {
            val kind = if (state.loadedSourceMode == LoginSourceMode.XTREAM) {
                EpgSourceKind.XTREAM
            } else {
                EpgSourceKind.PLAYLIST_HEADER
            }
            return autoUrl to kind
        }
        return null to EpgSourceKind.NONE
    }

    private fun loadEpgForCurrentPlaylist(forceRefresh: Boolean) {
        val state = _uiState.value
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return
        val (epgUrl, sourceKind) = resolveActiveEpgSource(state)

        epgJob?.cancel()
        if (epgUrl.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    epgSourceKind = EpgSourceKind.NONE,
                    epgState = EpgUiState.Idle,
                    epgByChannelId = emptyMap(),
                )
            }
            return
        }

        epgJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    epgSourceKind = sourceKind,
                    epgState = EpgUiState.Loading,
                )
            }

            when (val result = epgRepository.loadEpg(epgUrl, loaded.channels, forceRefresh = forceRefresh)) {
                is EpgLoadResult.Success -> {
                    _nowEpochMs.value = System.currentTimeMillis()
                    _uiState.update {
                        it.copy(
                            epgSourceKind = sourceKind,
                            epgByChannelId = result.programmesByChannelId,
                            epgState = EpgUiState.Loaded(
                                channelCount = result.programmesByChannelId.size,
                                programmeCount = result.totalProgrammes,
                                updatedAtMs = result.fetchedAtMs,
                                fromCache = result.fromCache,
                            ),
                        )
                    }
                }

                is EpgLoadResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            epgSourceKind = sourceKind,
                            epgState = EpgUiState.Error(result.kind),
                        )
                    }
                }
            }
        }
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
