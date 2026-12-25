package com.example.viewmodel

import java.io.File
import com.example.storage.XtreamListCache
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.ChannelQualityVariant
import com.example.model.ChannelSortMode
import com.example.model.EpgErrorKind
import com.example.model.EpgSourceKind
import com.example.model.EpgUiState
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.MoveTarget
import com.example.model.PlaylistErrorKind
import com.example.model.PlaylistLayout
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistUiState
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.model.matchesFavorite
import com.example.model.withSelectedVariant
import com.example.network.EpgLoadResult
import com.example.network.EpgRepository
import com.example.network.PlaylistRepository
import com.example.network.XtreamApiClient
import com.example.parser.ChannelMerger
import com.example.parser.M3uParser
import com.example.storage.EpgCacheStore
import com.example.storage.LocaleHelper
import com.example.storage.PlaylistLayoutStore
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
    private val xtreamListCache = XtreamListCache(File(application.cacheDir, "xtream_live"))
    private val xtreamClient = XtreamApiClient(listCache = xtreamListCache)
    private val epgCacheStore = EpgCacheStore(application.applicationContext)
    private val epgRepository = EpgRepository(cacheStore = epgCacheStore)
    private val layoutStore = PlaylistLayoutStore(application.applicationContext)

    private val _uiState = MutableStateFlow(
        MainUiState(
            appLanguage = LocaleHelper.getSavedLanguage(application.applicationContext),
            isAutoSigningIn = true,
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _nowEpochMs = MutableStateFlow(System.currentTimeMillis())
    val nowEpochMs: StateFlow<Long> = _nowEpochMs.asStateFlow()

    private val _activeXtreamCredentials = MutableStateFlow<XtreamCredentials?>(null)
    val activeXtreamCredentials: StateFlow<XtreamCredentials?> = _activeXtreamCredentials.asStateFlow()

    private var loadJob: Job? = null
    private var epgJob: Job? = null
    private var currentPlaylistKey: String? = null
    private var rawChannels: List<Channel> = emptyList()
    private var currentLayout: PlaylistLayout = PlaylistLayout()
    private var moveOriginalLayout: PlaylistLayout? = null

    init {
        viewModelScope.launch {
            val savedUrl = repository.lastPlaylistUrlFlow.first()
            val savedManualEpgUrl = preferences.manualEpgUrl.first()
            val savedMode = preferences.lastSourceMode.first()
            val savedMergeMode = preferences.channelMergeMode.first()
            val savedXtream = withContext(Dispatchers.IO) { xtreamStore.load() }
            _uiState.update { state ->
                state.copy(
                    sourceMode = savedMode,
                    channelMergeMode = savedMergeMode,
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
            autoSignIn(savedMode, savedUrl, hasXtream = savedXtream != null)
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
                buildSet {
                    channels.orEmpty().forEach { channel ->
                        if (preferences.favoriteKey(channel.streamUrl) in keys) {
                            add(channel.streamUrl)
                        }
                        channel.qualityVariants.forEach { variant ->
                            if (preferences.favoriteKey(variant.channel.streamUrl) in keys) {
                                add(variant.channel.streamUrl)
                            }
                        }
                    }
                }
            }.flowOn(Dispatchers.Default).collect { favorites ->
                _uiState.update { state ->
                    val loaded = state.playlistState as? PlaylistUiState.Loaded
                    val hasAnyFavorite = loaded?.channels?.any { it.matchesFavorite(favorites) } == true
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

    /** Opens the last used source at startup. On failure the login form shows the error. */
    private fun autoSignIn(mode: LoginSourceMode, savedUrl: String, hasXtream: Boolean) {
        if (loadJob == null) {
            if (mode == LoginSourceMode.XTREAM && hasXtream) {
                signInXtream(useCache = true)
            } else if (mode == LoginSourceMode.M3U_URL && savedUrl.isNotBlank()) {
                loadPlaylist(savedUrl)
            }
        }
        val job = loadJob
        if (job == null) {
            _uiState.update { it.copy(isAutoSigningIn = false) }
        } else {
            job.invokeOnCompletion { _uiState.update { it.copy(isAutoSigningIn = false) } }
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
            xtreamListCache.clear()
        }
        _activeXtreamCredentials.value = null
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
                    val playlistKey = layoutStore.computePlaylistKey(
                        sourceMode = LoginSourceMode.M3U_URL,
                        playlistUrl = result.playlistUrl,
                    )
                    val loadedLayout = withContext(Dispatchers.IO) {
                        layoutStore.load(playlistKey)
                    }
                    val mergeMode = _uiState.value.channelMergeMode
                    val (applied, mergedGroups, mergedChannels) = withContext(Dispatchers.Default) {
                        val layoutApplied = loadedLayout.applyTo(result.channels, preferences::favoriteKey)
                        val groups = ChannelMerger.mergeGroups(layoutApplied.visibleGroups, mergeMode)
                        val channels = groups.flatMap { it.channels }
                        Triple(layoutApplied, groups, channels)
                    }
                    currentPlaylistKey = playlistKey
                    rawChannels = result.channels
                    currentLayout = loadedLayout
                    moveOriginalLayout = null
                    _activeXtreamCredentials.value = null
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
                            visibleCategories = applied.visibleCategories,
                            hiddenCategories = applied.hiddenCategories,
                            hiddenChannels = applied.hiddenChannels,
                            hasCustomLayout = loadedLayout.isCustomized,
                            showLayoutSettingsDialog = false,
                            activeMoveTarget = null,
                            channelMenuTarget = null,
                            categoryMenuTarget = null,
                            moveToCategoryTarget = null,
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = mergedChannels,
                                groups = mergedGroups,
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

    fun loginXtream() = signInXtream(useCache = false)

    private fun signInXtream(useCache: Boolean) {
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

            val fromCache = useCache && withContext(Dispatchers.IO) { xtreamListCache.has(credentials) }
            when (val result = xtreamClient.loadLiveChannels(credentials, useCache)) {
                is PlaylistLoadResult.Success -> {
                    val savedOk = withContext(Dispatchers.IO) { xtreamStore.save(credentials) }
                    preferences.saveLastSourceMode(LoginSourceMode.XTREAM)
                    preferences.savePlaylistEpgUrl(null)
                    val playlistKey = layoutStore.computePlaylistKey(
                        sourceMode = LoginSourceMode.XTREAM,
                        playlistUrl = "${result.playlistUrl}|${credentials.username}",
                    )
                    val loadedLayout = withContext(Dispatchers.IO) {
                        layoutStore.load(playlistKey)
                    }
                    val mergeMode = _uiState.value.channelMergeMode
                    val (applied, mergedGroups, mergedChannels) = withContext(Dispatchers.Default) {
                        val layoutApplied = loadedLayout.applyTo(result.channels, preferences::favoriteKey)
                        val groups = ChannelMerger.mergeGroups(layoutApplied.visibleGroups, mergeMode)
                        val channels = groups.flatMap { it.channels }
                        Triple(layoutApplied, groups, channels)
                    }
                    currentPlaylistKey = playlistKey
                    rawChannels = result.channels
                    currentLayout = loadedLayout
                    moveOriginalLayout = null
                    _activeXtreamCredentials.value = credentials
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
                            visibleCategories = applied.visibleCategories,
                            hiddenCategories = applied.hiddenCategories,
                            hiddenChannels = applied.hiddenChannels,
                            hasCustomLayout = loadedLayout.isCustomized,
                            showLayoutSettingsDialog = false,
                            activeMoveTarget = null,
                            channelMenuTarget = null,
                            categoryMenuTarget = null,
                            moveToCategoryTarget = null,
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = mergedChannels,
                                groups = mergedGroups,
                                epgUrl = result.epgUrl,
                            ),
                        )
                    }
                    loadEpgForCurrentPlaylist(forceRefresh = false)
                    if (fromCache) {
                        viewModelScope.launch { xtreamClient.refreshCache(credentials) }
                    }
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
        val currentFavs = _uiState.value.favoriteStreamUrls
        val matchedUrls = buildList {
            if (channel.streamUrl in currentFavs) add(channel.streamUrl)
            channel.qualityVariants.forEach { variant ->
                if (variant.channel.streamUrl in currentFavs && variant.channel.streamUrl !in this) {
                    add(variant.channel.streamUrl)
                }
            }
        }
        viewModelScope.launch {
            if (matchedUrls.isEmpty()) {
                preferences.toggleFavorite(channel.streamUrl)
            } else {
                matchedUrls.forEach { preferences.toggleFavorite(it) }
            }
        }
    }

    fun openChannelMenu(channel: Channel) {
        if (_uiState.value.activeMoveTarget != null) return
        _uiState.update {
            it.copy(
                channelMenuTarget = channel,
                categoryMenuTarget = null,
            )
        }
    }

    fun dismissChannelMenu() {
        _uiState.update { it.copy(channelMenuTarget = null) }
    }

    fun openCategoryMenu(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || _uiState.value.activeMoveTarget != null) return
        _uiState.update {
            it.copy(
                categoryMenuTarget = groupTitle,
                channelMenuTarget = null,
            )
        }
    }

    fun dismissCategoryMenu() {
        _uiState.update { it.copy(categoryMenuTarget = null) }
    }

    fun openMoveToCategoryDialog(channel: Channel) {
        _uiState.update {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = channel,
            )
        }
    }

    fun dismissMoveToCategoryDialog() {
        _uiState.update { it.copy(moveToCategoryTarget = null) }
    }

    fun startMoveChannel(channel: Channel) {
        val hash = preferences.favoriteKey(channel.streamUrl)
        moveOriginalLayout = currentLayout
        _uiState.update {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.ChannelMove(
                    channelId = channel.id,
                    channelHash = hash,
                    groupTitle = channel.groupTitle,
                ),
            )
        }
    }

    fun startMoveCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        moveOriginalLayout = currentLayout
        _uiState.update {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.CategoryMove(groupTitle = groupTitle),
            )
        }
    }

    fun moveActiveItem(delta: Int) {
        if (delta == 0) return
        val state = _uiState.value
        val target = state.activeMoveTarget ?: return
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return

        val nextLayout = when (target) {
            is MoveTarget.ChannelMove -> {
                val group = loaded.groups.firstOrNull { it.title == target.groupTitle } ?: return
                PlaylistLayoutHelper.moveChannel(
                    layout = currentLayout,
                    visibleChannelsInGroup = group.channels,
                    hashOf = preferences::favoriteKey,
                    channelHash = target.channelHash,
                    groupTitle = target.groupTitle,
                    delta = delta,
                )
            }

            is MoveTarget.CategoryMove -> {
                PlaylistLayoutHelper.moveCategory(
                    layout = currentLayout,
                    visibleCategories = state.visibleCategories,
                    groupTitle = target.groupTitle,
                    delta = delta,
                )
            }
        }
        if (nextLayout != currentLayout) {
            currentLayout = nextLayout
            applyCurrentLayout()
        }
    }

    fun moveActiveItemToEdge(toTop: Boolean) {
        val state = _uiState.value
        val target = state.activeMoveTarget ?: return
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return

        val nextLayout = when (target) {
            is MoveTarget.ChannelMove -> {
                val group = loaded.groups.firstOrNull { it.title == target.groupTitle } ?: return
                PlaylistLayoutHelper.moveChannelToEdge(
                    layout = currentLayout,
                    visibleChannelsInGroup = group.channels,
                    hashOf = preferences::favoriteKey,
                    channelHash = target.channelHash,
                    groupTitle = target.groupTitle,
                    toTop = toTop,
                )
            }

            is MoveTarget.CategoryMove -> {
                PlaylistLayoutHelper.moveCategoryToEdge(
                    layout = currentLayout,
                    visibleCategories = state.visibleCategories,
                    groupTitle = target.groupTitle,
                    toTop = toTop,
                )
            }
        }
        if (nextLayout != currentLayout) {
            currentLayout = nextLayout
            applyCurrentLayout()
        }
    }

    fun confirmMove() {
        if (_uiState.value.activeMoveTarget == null) return
        val layoutToSave = currentLayout
        moveOriginalLayout = null
        _uiState.update { it.copy(activeMoveTarget = null) }
        persistLayout(layoutToSave)
    }

    fun cancelMove() {
        val original = moveOriginalLayout
        moveOriginalLayout = null
        if (original != null && original != currentLayout) {
            currentLayout = original
            applyCurrentLayout { it.copy(activeMoveTarget = null) }
        } else {
            _uiState.update { it.copy(activeMoveTarget = null) }
        }
    }

    fun hideChannel(channel: Channel) {
        val hash = preferences.favoriteKey(channel.streamUrl)
        val nextLayout = PlaylistLayoutHelper.hideChannel(currentLayout, hash)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(channelMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun unhideChannel(channelHash: String) {
        val nextLayout = PlaylistLayoutHelper.unhideChannel(currentLayout, channelHash)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun hideCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        val nextLayout = PlaylistLayoutHelper.hideCategory(currentLayout, groupTitle)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(categoryMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun unhideCategory(groupTitle: String) {
        val nextLayout = PlaylistLayoutHelper.unhideCategory(currentLayout, groupTitle)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun moveChannelToCategory(channel: Channel, targetGroup: String) {
        if (targetGroup == FAVORITES_GROUP_KEY || targetGroup.isBlank() || targetGroup == channel.groupTitle) {
            _uiState.update { it.copy(moveToCategoryTarget = null) }
            return
        }
        val hash = preferences.favoriteKey(channel.streamUrl)
        val loaded = _uiState.value.playlistState as? PlaylistUiState.Loaded
        val currentTargetHashes = loaded?.groups
            ?.firstOrNull { it.title == targetGroup }
            ?.channels
            ?.map { preferences.favoriteKey(it.streamUrl) }
            .orEmpty()
        val nextLayout = PlaylistLayoutHelper.moveChannelToCategory(
            layout = currentLayout,
            channelHash = hash,
            fromGroup = channel.groupTitle,
            toGroup = targetGroup,
            currentTargetHashes = currentTargetHashes,
        )
        currentLayout = nextLayout
        applyCurrentLayout {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        persistLayout(nextLayout)
    }

    fun openCreateCategoryDialog() {
        _uiState.update { it.copy(showCreateCategoryDialog = true) }
    }

    fun dismissCreateCategoryDialog() {
        _uiState.update { it.copy(showCreateCategoryDialog = false) }
    }

    fun createCategory(rawName: String) {
        val nextLayout = PlaylistLayoutHelper.createCategory(
            layout = currentLayout,
            rawName = rawName,
            existingCategories = _uiState.value.visibleCategories,
        )
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(showCreateCategoryDialog = false) }
        persistLayout(nextLayout)
    }

    fun createCategoryAndMoveChannel(channel: Channel, rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || trimmed == FAVORITES_GROUP_KEY) {
            _uiState.update { it.copy(moveToCategoryTarget = null) }
            return
        }
        val hash = preferences.favoriteKey(channel.streamUrl)
        val created = PlaylistLayoutHelper.createCategory(
            layout = currentLayout,
            rawName = trimmed,
            existingCategories = _uiState.value.visibleCategories,
        )
        val loaded = _uiState.value.playlistState as? PlaylistUiState.Loaded
        val targetHashes = loaded?.groups
            ?.firstOrNull { it.title == trimmed }
            ?.channels
            ?.map { preferences.favoriteKey(it.streamUrl) }
            .orEmpty()
        val moved = PlaylistLayoutHelper.moveChannelToCategory(
            layout = created,
            channelHash = hash,
            fromGroup = channel.groupTitle,
            toGroup = trimmed,
            currentTargetHashes = targetHashes,
        )
        currentLayout = moved
        applyCurrentLayout {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        persistLayout(moved)
    }

    fun deleteCustomCategory(groupTitle: String) {
        val nextLayout = PlaylistLayoutHelper.deleteCustomCategory(currentLayout, groupTitle)
        if (nextLayout == currentLayout) {
            _uiState.update { it.copy(categoryMenuTarget = null) }
            return
        }
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(categoryMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun openRenameCategoryDialog(groupTitle: String) {
        _uiState.update {
            it.copy(
                categoryMenuTarget = null,
                renameCategoryTarget = groupTitle,
            )
        }
    }

    fun dismissRenameCategoryDialog() {
        _uiState.update { it.copy(renameCategoryTarget = null) }
    }

    fun renameCategory(groupTitle: String, rawNewName: String) {
        val nextLayout = PlaylistLayoutHelper.renameCategory(currentLayout, groupTitle, rawNewName)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(renameCategoryTarget = null) }
        persistLayout(nextLayout)
    }

    fun openRenameChannelDialog(channel: Channel) {
        _uiState.update {
            it.copy(
                channelMenuTarget = null,
                renameChannelTarget = channel,
            )
        }
    }

    fun dismissRenameChannelDialog() {
        _uiState.update { it.copy(renameChannelTarget = null) }
    }

    fun renameChannel(channel: Channel, rawNewName: String) {
        val hash = preferences.favoriteKey(channel.streamUrl)
        val nextLayout = PlaylistLayoutHelper.renameChannel(currentLayout, hash, rawNewName)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(renameChannelTarget = null) }
        persistLayout(nextLayout)
    }

    fun setGroupSortMode(mode: GroupSortMode) {
        val nextLayout = PlaylistLayoutHelper.setGroupSortMode(currentLayout, mode)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun setChannelSortMode(mode: ChannelSortMode) {
        val nextLayout = PlaylistLayoutHelper.setChannelSortMode(currentLayout, mode)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun setRemoveNamePrefixes(enabled: Boolean) {
        val nextLayout = PlaylistLayoutHelper.setRemoveNamePrefixes(currentLayout, enabled)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun clearEpgCache() {
        viewModelScope.launch(Dispatchers.IO) {
            epgCacheStore.clear()
        }
        _uiState.update {
            it.copy(
                epgByChannelId = emptyMap(),
                epgState = EpgUiState.Idle,
            )
        }
    }

    fun openLayoutSettingsDialog() {
        _uiState.update { it.copy(showLayoutSettingsDialog = true) }
    }

    fun dismissLayoutSettingsDialog() {
        _uiState.update { it.copy(showLayoutSettingsDialog = false) }
    }

    fun setChannelMergeMode(mode: ChannelMergeMode) {
        if (_uiState.value.channelMergeMode == mode) return
        viewModelScope.launch {
            preferences.saveChannelMergeMode(mode)
        }
        _uiState.update {
            it.copy(
                channelMergeMode = mode,
                manualQualityTarget = null,
            )
        }
        if (rawChannels.isNotEmpty()) {
            applyCurrentLayout()
        }
    }

    fun resetPlaylistLayout() {
        val key = currentPlaylistKey
        moveOriginalLayout = null
        currentLayout = PlaylistLayout()
        applyCurrentLayout {
            it.copy(
                showLayoutSettingsDialog = false,
                activeMoveTarget = null,
                channelMenuTarget = null,
                categoryMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        if (key != null) {
            viewModelScope.launch(Dispatchers.IO) {
                layoutStore.clear(key)
            }
        }
    }

    private fun applyCurrentLayout(extraTransform: (MainUiState) -> MainUiState = { it }) {
        val applied = currentLayout.applyTo(rawChannels, preferences::favoriteKey)
        val mergeMode = _uiState.value.channelMergeMode
        val mergedGroups: List<ChannelGroup> = ChannelMerger.mergeGroups(applied.visibleGroups, mergeMode)
        val mergedChannels: List<Channel> = mergedGroups.flatMap { it.channels }
        _uiState.update { state ->
            val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@update extraTransform(state)
            val nextSelectedGroup = when {
                state.selectedGroup == null -> null
                state.selectedGroup == FAVORITES_GROUP_KEY -> FAVORITES_GROUP_KEY
                state.selectedGroup in applied.visibleCategories -> state.selectedGroup
                else -> null
            }
            val updated = state.copy(
                selectedGroup = nextSelectedGroup,
                visibleCategories = applied.visibleCategories,
                hiddenCategories = applied.hiddenCategories,
                hiddenChannels = applied.hiddenChannels,
                hasCustomLayout = currentLayout.isCustomized,
                customCategories = currentLayout.customCategories.toSet(),
                categoryRenames = currentLayout.categoryRenames,
                channelSortMode = currentLayout.channelSortMode,
                groupSortMode = currentLayout.groupSortMode,
                removeNamePrefixes = currentLayout.removeNamePrefixes,
                playlistState = loaded.copy(
                    channels = mergedChannels,
                    groups = mergedGroups,
                ),
            )
            extraTransform(updated)
        }
    }

    private fun persistLayout(layout: PlaylistLayout) {
        val key = currentPlaylistKey ?: return
        viewModelScope.launch(Dispatchers.IO) {
            layoutStore.save(key, layout)
        }
    }

    fun openChannel(channel: Channel) {
        val mergeMode = _uiState.value.channelMergeMode
        if (mergeMode == ChannelMergeMode.MANUAL && channel.qualityVariants.size >= 2) {
            _uiState.update {
                it.copy(
                    manualQualityTarget = channel,
                    lastFocusedChannelId = channel.id,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                activeChannel = channel,
                manualQualityTarget = null,
                lastFocusedChannelId = channel.id,
                restoreChannelFocus = false,
            )
        }
    }

    fun selectQualityAndPlay(channel: Channel, variant: ChannelQualityVariant) {
        val selected = channel.withSelectedVariant(variant)
        _uiState.update {
            it.copy(
                activeChannel = selected,
                manualQualityTarget = null,
                lastFocusedChannelId = channel.id,
                restoreChannelFocus = false,
            )
        }
    }

    fun dismissManualQualityDialog() {
        _uiState.update { it.copy(manualQualityTarget = null) }
    }

    fun switchActiveChannelQuality(variant: ChannelQualityVariant) {
        _uiState.update { state ->
            val current = state.activeChannel ?: return@update state
            state.copy(activeChannel = current.withSelectedVariant(variant))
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
                    FAVORITES_GROUP_KEY -> channel.matchesFavorite(favoriteStreamUrls)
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
