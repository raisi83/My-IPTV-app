package com.example.viewmodel

import com.example.storage.CategoryFilterStore
import java.io.File
import com.example.storage.XtreamListCache
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.ChannelMergeMode
import com.example.model.ChannelPlayerEngine
import com.example.model.ChannelQualityVariant
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.MovePlacement
import com.example.model.MoveTarget
import com.example.model.PlaylistErrorKind
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistUiState
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.model.favoriteOrderIndex
import com.example.model.matchesFavorite
import com.example.model.withSelectedVariant
import com.example.network.PlaylistRepository
import com.example.network.XtreamApiClient
import com.example.parser.M3uParser
import com.example.storage.LocaleHelper
import com.example.storage.M3uListCache
import com.example.storage.PlaylistLayoutStore
import com.example.storage.PlaylistPreferences
import com.example.storage.XtreamCredentialsStore
import com.example.util.StartupTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

private const val CACHE_REFRESH_DELAY_MS = 15_000L

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PlaylistPreferences(application.applicationContext)
    private val repository = PlaylistRepository(
        preferences = preferences,
        listCache = M3uListCache(File(application.cacheDir, "m3u")),
    )
    private val xtreamStore = XtreamCredentialsStore(application.applicationContext)
    private val xtreamListCache = XtreamListCache(File(application.cacheDir, "xtream_live"))
    private val xtreamClient = XtreamApiClient(
        listCache = xtreamListCache,
        categoryFilter = CategoryFilterStore(application.applicationContext),
    )
    private val layoutStore = PlaylistLayoutStore(application.applicationContext)

    private val _uiState = MutableStateFlow(
        MainUiState(
            appLanguage = LocaleHelper.getSavedLanguage(application.applicationContext),
            isAutoSigningIn = true,
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val layoutController = ChannelLayoutController(
        layoutStore = layoutStore,
        scope = viewModelScope,
        hashOf = preferences::favoriteKey,
        readState = { _uiState.value },
        updateState = { transform -> _uiState.update(transform) },
        saveMergeMode = preferences::saveChannelMergeMode,
    )

    private val _activeXtreamCredentials = MutableStateFlow<XtreamCredentials?>(null)
    val activeXtreamCredentials: StateFlow<XtreamCredentials?> = _activeXtreamCredentials.asStateFlow()

    private var loadJob: Job? = null
    private var moveOriginalFavoriteUrls: List<String>? = null
    private var moveOriginalFavoriteKeys: List<String>? = null
    @Volatile
    private var latestFavoriteOrderKeys: List<String> = emptyList()

    init {
        StartupTiming.markAppStartIfUnset()
        viewModelScope.launch {
            val prefsStartNs = StartupTiming.startMs()
            val savedUrl = repository.lastPlaylistUrlFlow.first()
            val savedMode = preferences.lastSourceMode.first()
            val savedMergeMode = preferences.channelMergeMode.first()
            val savedXtream = withContext(Dispatchers.IO) { xtreamStore.load() }
            StartupTiming.log(
                stage = "prefs_and_credentials",
                durationMs = StartupTiming.elapsedMs(prefsStartNs),
                details = "mode=${savedMode.name}, merge=${savedMergeMode.name}, hasXtream=${savedXtream != null}",
            )
            _uiState.update { state ->
                state.copy(
                    sourceMode = savedMode,
                    channelMergeMode = savedMergeMode,
                    lastSavedUrl = savedUrl,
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
            preferences.migrateFavorites()
            val loadedChannels = _uiState
                .map { (it.playlistState as? PlaylistUiState.Loaded)?.channels }
                .distinctUntilChanged()
            combine(preferences.favoriteOrderKeys, loadedChannels) { orderedKeys, channels ->
                latestFavoriteOrderKeys = orderedKeys
                if (orderedKeys.isEmpty() || channels.isNullOrEmpty()) return@combine emptyList<String>()
                val urlsByHash = HashMap<String, MutableList<String>>(channels.size)
                channels.forEach { channel ->
                    urlsByHash.getOrPut(preferences.favoriteKey(channel.streamUrl)) { mutableListOf() }
                        .add(channel.streamUrl)
                    channel.qualityVariants.forEach { variant ->
                        val vUrl = variant.channel.streamUrl
                        urlsByHash.getOrPut(preferences.favoriteKey(vUrl)) { mutableListOf() }
                            .add(vUrl)
                    }
                }
                val orderedUrls = LinkedHashSet<String>(orderedKeys.size)
                orderedKeys.forEach { key ->
                    urlsByHash[key]?.forEach { url -> orderedUrls.add(url) }
                }
                orderedUrls.toList()
            }.flowOn(Dispatchers.Default).collect { orderedFavorites ->
                _uiState.update { state ->
                    val activeFavMove = (state.activeMoveTarget as? MoveTarget.ChannelMove)?.isFavorites == true
                    if (activeFavMove) {
                        return@update state
                    }
                    val favSet = orderedFavorites.toSet()
                    val loaded = state.playlistState as? PlaylistUiState.Loaded
                    val hasAnyFavorite = loaded?.channels?.any { it.matchesFavorite(favSet) } == true
                    val nextSelectedGroup = if (loaded != null && state.selectedGroup == FAVORITES_GROUP_KEY && !hasAnyFavorite) {
                        null
                    } else {
                        state.selectedGroup
                    }
                    state.copy(
                        favoriteStreamUrls = favSet,
                        favoriteOrderedUrls = orderedFavorites,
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
                loadPlaylist(savedUrl, useCache = true)
            }
        }
        val job = loadJob
        if (job == null) {
            _uiState.update { it.copy(isAutoSigningIn = false) }
        } else {
            job.invokeOnCompletion { _uiState.update { it.copy(isAutoSigningIn = false) } }
        }
    }

    /**
     * Re-reads persisted playlists, Xtream credentials, merge mode, language, and layouts
     * after a backup or safety-snapshot restore.
     */
    fun reloadAfterBackupRestore(reloadPlaylist: Boolean) {
        viewModelScope.launch {
            val savedUrl = repository.lastPlaylistUrlFlow.first()
            val savedMode = preferences.lastSourceMode.first()
            val savedMergeMode = preferences.channelMergeMode.first()
            val savedXtream = withContext(Dispatchers.IO) { xtreamStore.load() }
            val savedLang = LocaleHelper.getSavedLanguage(getApplication())

            _uiState.update { state ->
                state.copy(
                    appLanguage = savedLang,
                    sourceMode = savedMode,
                    channelMergeMode = savedMergeMode,
                    lastSavedUrl = savedUrl,
                    urlInput = savedUrl,
                    xtreamServerUrl = savedXtream?.serverUrl.orEmpty(),
                    xtreamUsername = savedXtream?.username.orEmpty(),
                    xtreamPassword = savedXtream?.password.orEmpty(),
                    hasSavedXtreamCredentials = savedXtream != null,
                )
            }
            if (reloadPlaylist) {
                if (savedMode == LoginSourceMode.XTREAM && savedXtream != null) {
                    signInXtream(useCache = false)
                } else if (savedMode == LoginSourceMode.M3U_URL && savedUrl.isNotBlank()) {
                    loadPlaylist(savedUrl)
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

    fun loadPlaylist(overrideUrl: String? = null, useCache: Boolean = false) {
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

            when (val result = repository.fetchAndParsePlaylist(rawUrl, useCache)) {
                is PlaylistLoadResult.Success -> {
                    preferences.saveLastSourceMode(LoginSourceMode.M3U_URL)
                    val applied = layoutController.loadAndApplyPlaylist(
                        sourceMode = LoginSourceMode.M3U_URL,
                        playlistKeySource = result.playlistUrl,
                        channels = result.channels,
                        mergeMode = _uiState.value.channelMergeMode,
                    )
                    _activeXtreamCredentials.value = null
                    _uiState.update {
                        it.copy(
                            sourceMode = LoginSourceMode.M3U_URL,
                            loadedSourceMode = LoginSourceMode.M3U_URL,
                            lastSavedUrl = result.playlistUrl,
                            urlInput = result.playlistUrl,
                            selectedGroup = null,
                            searchQuery = "",
                            collapsedGroups = emptySet(),
                            playlistLoadVersion = it.playlistLoadVersion + 1L,
                            visibleCategories = applied.visibleCategories,
                            hiddenCategories = applied.hiddenCategories,
                            hiddenChannels = applied.hiddenChannels,
                            hasCustomLayout = applied.hasCustomLayout,
                            customCategories = applied.customCategories,
                            categoryRenames = applied.categoryRenames,
                            channelSortMode = applied.channelSortMode,
                            groupSortMode = applied.groupSortMode,
                            removeNamePrefixes = applied.removeNamePrefixes,
                            showLayoutSettingsDialog = false,
                            activeMoveTarget = null,
                            channelMenuTarget = null,
                            categoryMenuTarget = null,
                            moveToCategoryTarget = null,
                            selectedChannelPriorities = applied.selectedChannelPriorities,
                            selectedCategoryPriorities = applied.selectedCategoryPriorities,
                            selectedItemCount = applied.selectedItemCount,
                            selectedChannelCount = applied.selectedChannelCount,
                            selectedCategoryCount = applied.selectedCategoryCount,
                            channelPlayerEngineById = applied.channelPlayerEngineById,
                            categoryPlayerEngines = applied.categoryPlayerEngines,
                            hasSelectedChannelsInCurrentGroup = false,
                            isBatchMoveToCategoryOpen = false,
                            showBatchEngineDialog = false,
                            engineDialogTargetChannel = null,
                            engineDialogTargetCategory = null,
                            showConfirmDeleteDialog = false,
                            pendingDeleteCount = 0,
                            showBatchSortDialog = false,
                            isManagementMode = false,
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = applied.mergedChannels,
                                groups = applied.mergedGroups,
                                epgUrl = result.epgUrl,
                            ),
                        )
                    }
                    if (result.fromCache) {
                        viewModelScope.launch { repository.refreshCache(result.playlistUrl) }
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

                is PlaylistLoadResult.XtreamError -> Unit
            }
        }
    }

    fun loginXtream() = signInXtream(useCache = false)

    /** Rebuilds the list from the cache after the category choice changed. */
    fun applyCategoryFilter() = signInXtream(useCache = true)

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
                    val applied = layoutController.loadAndApplyPlaylist(
                        sourceMode = LoginSourceMode.XTREAM,
                        playlistKeySource = "${result.playlistUrl}|${credentials.username}",
                        channels = result.channels,
                        mergeMode = _uiState.value.channelMergeMode,
                    )
                    _activeXtreamCredentials.value = credentials
                    val publishStartNs = StartupTiming.startMs()
                    _uiState.update {
                        it.copy(
                            sourceMode = LoginSourceMode.XTREAM,
                            loadedSourceMode = LoginSourceMode.XTREAM,
                            hasSavedXtreamCredentials = savedOk || it.hasSavedXtreamCredentials,
                            selectedGroup = null,
                            searchQuery = "",
                            collapsedGroups = emptySet(),
                            playlistLoadVersion = it.playlistLoadVersion + 1L,
                            visibleCategories = applied.visibleCategories,
                            hiddenCategories = applied.hiddenCategories,
                            hiddenChannels = applied.hiddenChannels,
                            hasCustomLayout = applied.hasCustomLayout,
                            customCategories = applied.customCategories,
                            categoryRenames = applied.categoryRenames,
                            channelSortMode = applied.channelSortMode,
                            groupSortMode = applied.groupSortMode,
                            removeNamePrefixes = applied.removeNamePrefixes,
                            showLayoutSettingsDialog = false,
                            activeMoveTarget = null,
                            channelMenuTarget = null,
                            categoryMenuTarget = null,
                            moveToCategoryTarget = null,
                            selectedChannelPriorities = applied.selectedChannelPriorities,
                            selectedCategoryPriorities = applied.selectedCategoryPriorities,
                            selectedItemCount = applied.selectedItemCount,
                            selectedChannelCount = applied.selectedChannelCount,
                            selectedCategoryCount = applied.selectedCategoryCount,
                            channelPlayerEngineById = applied.channelPlayerEngineById,
                            categoryPlayerEngines = applied.categoryPlayerEngines,
                            hasSelectedChannelsInCurrentGroup = false,
                            isBatchMoveToCategoryOpen = false,
                            showBatchEngineDialog = false,
                            engineDialogTargetChannel = null,
                            engineDialogTargetCategory = null,
                            showConfirmDeleteDialog = false,
                            pendingDeleteCount = 0,
                            showBatchSortDialog = false,
                            isManagementMode = false,
                            playlistState = PlaylistUiState.Loaded(
                                playlistUrl = result.playlistUrl,
                                channels = applied.mergedChannels,
                                groups = applied.mergedGroups,
                                epgUrl = result.epgUrl,
                            ),
                        )
                    }
                    StartupTiming.log(
                        stage = "state_published",
                        durationMs = StartupTiming.elapsedMs(publishStartNs),
                    )
                    if (fromCache) {
                        viewModelScope.launch {
                            delay(CACHE_REFRESH_DELAY_MS)
                            xtreamClient.refreshCache(credentials)
                        }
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

    fun onGroupSelected(groupTitle: String?) {
        _uiState.update { it.copy(selectedGroup = groupTitle) }
        layoutController.onActiveGroupChanged(groupTitle)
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
                preferences.addFavoritesInOrder(listOf(channel.streamUrl))
            } else {
                preferences.removeFavorites(matchedUrls)
            }
        }
    }

    fun openChannelMenu(channel: Channel) = layoutController.openChannelMenu(channel)
    fun dismissChannelMenu() = layoutController.dismissChannelMenu()
    fun openCategoryMenu(groupTitle: String) = layoutController.openCategoryMenu(groupTitle)
    fun dismissCategoryMenu() = layoutController.dismissCategoryMenu()
    fun openMoveToCategoryDialog(channel: Channel) = layoutController.openMoveToCategoryDialog(channel)
    fun dismissMoveToCategoryDialog() = layoutController.dismissMoveToCategoryDialog()
    fun startMoveChannel(channel: Channel) {
        clearFavoriteMoveSnapshot()
        layoutController.startMoveChannel(channel)
    }
    fun startMoveFavoriteChannel(channel: Channel) {
        val state = _uiState.value
        moveOriginalFavoriteUrls = state.favoriteOrderedUrls
        moveOriginalFavoriteKeys = latestFavoriteOrderKeys
        _uiState.update {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.ChannelMove(
                    channelId = channel.id,
                    channelHash = preferences.favoriteKey(channel.streamUrl),
                    groupTitle = FAVORITES_GROUP_KEY,
                    isFavorites = true,
                ),
            )
        }
    }
    fun startMoveCategory(groupTitle: String) {
        clearFavoriteMoveSnapshot()
        layoutController.startMoveCategory(groupTitle)
    }
    fun moveActiveItem(delta: Int) {
        val target = _uiState.value.activeMoveTarget
        if ((target as? MoveTarget.ChannelMove)?.isFavorites == true) {
            moveActiveFavorite(target = target, delta = delta, toEdgeTop = null)
        } else {
            layoutController.moveActiveItem(delta)
        }
    }
    fun moveActiveItemToEdge(toTop: Boolean) {
        val target = _uiState.value.activeMoveTarget
        if ((target as? MoveTarget.ChannelMove)?.isFavorites == true) {
            moveActiveFavorite(target = target, delta = null, toEdgeTop = toTop)
        } else {
            layoutController.moveActiveItemToEdge(toTop)
        }
    }
    fun confirmMove() {
        val target = _uiState.value.activeMoveTarget
        if ((target as? MoveTarget.ChannelMove)?.isFavorites == true) {
            val orderedUrls = _uiState.value.favoriteOrderedUrls
            val originalKeys = moveOriginalFavoriteKeys ?: latestFavoriteOrderKeys
            clearFavoriteMoveSnapshot()
            _uiState.update { it.copy(activeMoveTarget = null) }
            val reorderedKeys = buildList {
                val seen = LinkedHashSet<String>(maxOf(orderedUrls.size, originalKeys.size))
                orderedUrls.forEach { seen.add(preferences.favoriteKey(it)) }
                // Preserve any saved favorites that are not present in the currently loaded playlist
                originalKeys.forEach { seen.add(it) }
                addAll(seen)
            }
            latestFavoriteOrderKeys = reorderedKeys
            viewModelScope.launch {
                preferences.saveFavoriteOrder(reorderedKeys)
            }
        } else {
            layoutController.confirmMove()
        }
    }
    fun cancelMove() {
        val target = _uiState.value.activeMoveTarget
        if ((target as? MoveTarget.ChannelMove)?.isFavorites == true) {
            val originalUrls = moveOriginalFavoriteUrls
            val originalKeys = moveOriginalFavoriteKeys
            clearFavoriteMoveSnapshot()
            if (originalKeys != null) {
                latestFavoriteOrderKeys = originalKeys
            }
            _uiState.update { state ->
                if (originalUrls != null) {
                    state.copy(
                        activeMoveTarget = null,
                        favoriteOrderedUrls = originalUrls,
                        favoriteStreamUrls = originalUrls.toSet(),
                    )
                } else {
                    state.copy(activeMoveTarget = null)
                }
            }
        } else {
            layoutController.cancelMove()
        }
    }

    private fun clearFavoriteMoveSnapshot() {
        moveOriginalFavoriteUrls = null
        moveOriginalFavoriteKeys = null
    }

    private fun moveActiveFavorite(
        target: MoveTarget.ChannelMove,
        delta: Int?,
        toEdgeTop: Boolean?,
    ) {
        _uiState.update { state ->
            if (state.activeMoveTarget != target) return@update state
            val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@update state
            val currentFavs = orderedFavoriteChannels(
                channels = loaded.channels,
                favoriteStreamUrls = state.favoriteStreamUrls,
                favoriteOrderedUrls = state.favoriteOrderedUrls,
            )
            val reordered = reorderFavoriteUrlsForMove(
                favoriteChannels = currentFavs,
                currentOrderedUrls = state.favoriteOrderedUrls,
                channelId = target.channelId,
                delta = delta,
                toEdgeTop = toEdgeTop,
            ) ?: return@update state
            state.copy(
                favoriteOrderedUrls = reordered,
                favoriteStreamUrls = reordered.toSet(),
            )
        }
    }
    fun hideChannel(channel: Channel) = layoutController.hideChannel(channel)
    fun unhideChannel(channelHash: String) = layoutController.unhideChannel(channelHash)
    fun hideCategory(groupTitle: String) = layoutController.hideCategory(groupTitle)
    fun unhideCategory(groupTitle: String) = layoutController.unhideCategory(groupTitle)
    fun moveChannelToCategory(
        channel: Channel,
        targetGroup: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) = layoutController.moveChannelToCategory(channel, targetGroup, placement)
    fun openCreateCategoryDialog() = layoutController.openCreateCategoryDialog()
    fun dismissCreateCategoryDialog() = layoutController.dismissCreateCategoryDialog()
    fun createCategory(rawName: String) = layoutController.createCategory(rawName)
    fun createCategoryAndMoveChannel(
        channel: Channel,
        rawName: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) = layoutController.createCategoryAndMoveChannel(channel, rawName, placement)
    fun deleteCustomCategory(groupTitle: String) = layoutController.deleteCustomCategory(groupTitle)
    fun openRenameCategoryDialog(groupTitle: String) = layoutController.openRenameCategoryDialog(groupTitle)
    fun dismissRenameCategoryDialog() = layoutController.dismissRenameCategoryDialog()
    fun renameCategory(groupTitle: String, rawNewName: String) = layoutController.renameCategory(groupTitle, rawNewName)
    fun openRenameChannelDialog(channel: Channel) = layoutController.openRenameChannelDialog(channel)
    fun dismissRenameChannelDialog() = layoutController.dismissRenameChannelDialog()
    fun renameChannel(channel: Channel, rawNewName: String) = layoutController.renameChannel(channel, rawNewName)
    fun setGroupSortMode(mode: GroupSortMode) = layoutController.setGroupSortMode(mode)
    fun setChannelSortMode(mode: ChannelSortMode) = layoutController.setChannelSortMode(mode)
    fun setRemoveNamePrefixes(enabled: Boolean) = layoutController.setRemoveNamePrefixes(enabled)
    fun openLayoutSettingsDialog() = layoutController.openLayoutSettingsDialog()
    fun dismissLayoutSettingsDialog() = layoutController.dismissLayoutSettingsDialog()
    fun setChannelMergeMode(mode: ChannelMergeMode) = layoutController.setChannelMergeMode(mode)
    fun resetPlaylistLayout() = layoutController.resetPlaylistLayout()
    fun toggleManagementMode() = layoutController.toggleManagementMode()
    fun enterManagementMode() = layoutController.enterManagementMode()
    fun exitManagementMode() = layoutController.exitManagementMode()
    fun selectAllForCurrentScope() = layoutController.selectAllForCurrentScope()
    fun invertSelectionForCurrentScope() = layoutController.invertSelectionForCurrentScope()
    fun toggleChannelSelection(channel: Channel) = layoutController.toggleChannelSelection(channel)
    fun toggleCategorySelection(groupTitle: String) = layoutController.toggleCategorySelection(groupTitle)
    fun clearSelection() = layoutController.clearSelection()
    fun openBatchMoveToCategoryDialog() = layoutController.openBatchMoveToCategoryDialog()
    fun dismissBatchMoveToCategoryDialog() = layoutController.dismissBatchMoveToCategoryDialog()
    fun moveSelectedToCategory(targetGroup: String, placement: MovePlacement = MovePlacement.Bottom) =
        layoutController.moveSelectedToCategory(targetGroup, placement)
    fun createCategoryAndMoveSelected(rawName: String, placement: MovePlacement = MovePlacement.Bottom) =
        layoutController.createCategoryAndMoveSelected(rawName, placement)
    fun moveSelectedItems(delta: Int) = layoutController.moveSelectedItems(delta)
    fun moveSelectedItemsToEdge(toTop: Boolean) = layoutController.moveSelectedItemsToEdge(toTop)
    fun hideSelectedItems() = layoutController.hideSelectedItems()
    fun resolveUseMpv(channel: Channel, globalUseMpv: Boolean): Boolean =
        layoutController.resolveUseMpv(channel, globalUseMpv)
    fun channelHashFor(streamUrl: String): String = layoutController.channelHashFor(streamUrl)
    fun openBatchEngineDialog() = layoutController.openBatchEngineDialog()
    fun openChannelEngineDialog(channel: Channel) = layoutController.openChannelEngineDialog(channel)
    fun openCategoryEngineDialog(groupTitle: String) = layoutController.openCategoryEngineDialog(groupTitle)
    fun dismissEngineDialogs() = layoutController.dismissEngineDialogs()
    fun applyEngineToChannel(channel: Channel, engine: ChannelPlayerEngine) =
        layoutController.applyEngineToChannel(channel, engine)
    fun applyEngineToCategory(
        groupTitle: String,
        engine: ChannelPlayerEngine,
        overrideChannelSettings: Boolean,
    ) = layoutController.applyEngineToCategory(groupTitle, engine, overrideChannelSettings)
    fun applyEngineToSelected(engine: ChannelPlayerEngine, overrideChannelSettings: Boolean) =
        layoutController.applyEngineToSelected(engine, overrideChannelSettings)
    fun openConfirmDeleteDialog() = layoutController.openConfirmDeleteDialog()
    fun dismissConfirmDeleteDialog() = layoutController.dismissConfirmDeleteDialog()
    fun confirmPermanentDeleteSelected() = layoutController.confirmPermanentDeleteSelected()
    fun openBatchSortDialog() = layoutController.openBatchSortDialog()
    fun dismissBatchSortDialog() = layoutController.dismissBatchSortDialog()

    fun toggleFavoritesForSelected() {
        viewModelScope.launch {
            val selectedChannels = layoutController.resolveSelectedChannelsForFavorites()
            if (selectedChannels.isEmpty()) return@launch
            val currentFavs = _uiState.value.favoriteStreamUrls
            val allAlreadyFavorite = selectedChannels.all { it.matchesFavorite(currentFavs) }
            if (allAlreadyFavorite) {
                val urlsToRemove = buildList {
                    selectedChannels.forEach { channel ->
                        if (channel.streamUrl in currentFavs) add(channel.streamUrl)
                        channel.qualityVariants.forEach { variant ->
                            if (variant.channel.streamUrl in currentFavs) {
                                add(variant.channel.streamUrl)
                            }
                        }
                    }
                }
                preferences.removeFavorites(urlsToRemove)
            } else {
                val urlsToAdd = selectedChannels
                    .filterNot { it.matchesFavorite(currentFavs) }
                    .map { it.streamUrl }
                preferences.addFavoritesInOrder(urlsToAdd)
            }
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
            _uiState.value.favoriteOrderedUrls,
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
            _uiState.value.favoriteOrderedUrls,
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
        /**
         * Returns only favorited channels ordered by [favoriteOrderedUrls] (selection / manual order).
         * Does NOT mutate or affect the order of regular categories or channels.
         */
        fun orderedFavoriteChannels(
            channels: List<Channel>,
            favoriteStreamUrls: Set<String>,
            favoriteOrderedUrls: List<String> = emptyList(),
        ): List<Channel> {
            val matching = channels.filter { it.matchesFavorite(favoriteStreamUrls) }
            if (favoriteOrderedUrls.isEmpty() || matching.size < 2) return matching
            return matching.withIndex()
                .sortedWith(
                    compareBy<IndexedValue<Channel>>(
                        { it.value.favoriteOrderIndex(favoriteOrderedUrls) },
                        { it.index },
                    )
                )
                .map { it.value }
        }

        /**
         * Moves a single favorited channel within [favoriteChannels] and returns the updated
         * ordered URL list (preserving any favorited URLs not currently in [favoriteChannels]).
         */
        fun reorderFavoriteUrlsForMove(
            favoriteChannels: List<Channel>,
            currentOrderedUrls: List<String>,
            channelId: String,
            delta: Int?,
            toEdgeTop: Boolean?,
        ): List<String>? {
            val currentIdx = favoriteChannels.indexOfFirst { it.id == channelId }
            if (currentIdx == -1 || favoriteChannels.size < 2) return null
            val targetIdx = if (toEdgeTop != null) {
                if (toEdgeTop) 0 else favoriteChannels.lastIndex
            } else {
                (currentIdx + (delta ?: 0)).coerceIn(0, favoriteChannels.lastIndex)
            }
            if (targetIdx == currentIdx) return null
            val reorderedChannels = favoriteChannels.toMutableList().apply {
                val moved = removeAt(currentIdx)
                add(targetIdx, moved)
            }
            val currentSet = currentOrderedUrls.toHashSet()
            val result = LinkedHashSet<String>(currentOrderedUrls.size)
            for (ch in reorderedChannels) {
                val matched = buildList {
                    if (ch.streamUrl in currentSet) add(ch.streamUrl)
                    ch.qualityVariants.forEach { variant ->
                        val url = variant.channel.streamUrl
                        if (url in currentSet) add(url)
                    }
                }.sortedBy { currentOrderedUrls.indexOf(it).let { idx -> if (idx >= 0) idx else Int.MAX_VALUE } }
                result.addAll(matched)
            }
            // Keep any URLs not matched by the currently visible channels in their relative order
            for (url in currentOrderedUrls) {
                result.add(url)
            }
            return result.toList()
        }

        fun filteredChannels(
            channels: List<Channel>,
            selectedGroup: String?,
            searchQuery: String,
            favoriteStreamUrls: Set<String> = emptySet(),
            favoriteOrderedUrls: List<String> = emptyList(),
        ): List<Channel> {
            val query = searchQuery.trim()
            fun matchesQuery(channel: Channel): Boolean = query.isEmpty() ||
                channel.name.contains(query, ignoreCase = true) ||
                channel.groupTitle.contains(query, ignoreCase = true)

            if (selectedGroup == FAVORITES_GROUP_KEY) {
                return orderedFavoriteChannels(
                    channels = channels,
                    favoriteStreamUrls = favoriteStreamUrls,
                    favoriteOrderedUrls = favoriteOrderedUrls,
                ).filter(::matchesQuery)
            }

            return channels.filter { channel ->
                val matchesGroup = selectedGroup == null || channel.groupTitle == selectedGroup
                matchesGroup && matchesQuery(channel)
            }
        }
    }
}
