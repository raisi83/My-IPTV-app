package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.Channel
import com.example.model.EpgErrorKind
import com.example.model.EpgProgramme
import com.example.model.EpgSourceKind
import com.example.model.EpgSourceStatus
import com.example.model.EpgUiState
import com.example.model.EpgUrlList
import com.example.model.LoginSourceMode
import com.example.network.EpgRepository
import com.example.parser.M3uParser
import com.example.storage.EpgCacheStore
import com.example.storage.PlaylistPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class EpgScreenState(
    val manualEpgUrl: String = "",
    val manualEpgUrls: List<String> = emptyList(),
    val manualEpgUrlInput: String = "",
    val playlistEpgUrl: String? = null,
    val epgSourceKind: EpgSourceKind = EpgSourceKind.NONE,
    val epgState: EpgUiState = EpgUiState.Idle,
    val epgByChannelId: Map<String, List<EpgProgramme>> = emptyMap(),
    val showEpgDialog: Boolean = false,
    val loadingCompleted: Int = 0,
    val loadingTotal: Int = 0,
    val sourceStatuses: List<EpgSourceStatus> = emptyList(),
)

class EpgViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PlaylistPreferences(application.applicationContext)
    private val epgCacheStore = EpgCacheStore(application.applicationContext)
    private val epgRepository = EpgRepository(cacheStore = epgCacheStore)

    private val _uiState = MutableStateFlow(EpgScreenState())
    val uiState: StateFlow<EpgScreenState> = _uiState.asStateFlow()

    private val _nowEpochMs = MutableStateFlow(System.currentTimeMillis())
    val nowEpochMs: StateFlow<Long> = _nowEpochMs.asStateFlow()

    private val manualEpgReady = CompletableDeferred<Unit>()
    private var epgJob: Job? = null
    private var currentChannels: List<Channel> = emptyList()
    private var currentSourceMode: LoginSourceMode? = null
    private var hasLoadedPlaylist: Boolean = false
    private var lastHandledLoadVersion: Long = 0L

    init {
        viewModelScope.launch {
            try {
                val savedUrls = preferences.manualEpgUrls.first()
                _uiState.update { state ->
                    state.copy(
                        manualEpgUrl = savedUrls.firstOrNull().orEmpty(),
                        manualEpgUrls = savedUrls,
                        manualEpgUrlInput = "",
                    )
                }
            } finally {
                manualEpgReady.complete(Unit)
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
    }

    /**
     * Called by the UI layer when a playlist finishes loading.
     * Guarded by [loadVersion] so Activity recreation (e.g. locale switch) does not re-fetch EPG.
     */
    fun onPlaylistReady(
        channels: List<Channel>,
        playlistEpgUrl: String?,
        sourceMode: LoginSourceMode,
        loadVersion: Long,
        forceRefresh: Boolean = false,
    ) {
        if (loadVersion > 0L && loadVersion == lastHandledLoadVersion) return
        if (loadVersion > 0L) lastHandledLoadVersion = loadVersion

        currentChannels = channels
        currentSourceMode = sourceMode
        hasLoadedPlaylist = true

        _uiState.update {
            it.copy(
                playlistEpgUrl = playlistEpgUrl,
                epgByChannelId = emptyMap(),
                sourceStatuses = emptyList(),
            )
        }

        viewModelScope.launch {
            val urlToPersist = if (sourceMode == LoginSourceMode.XTREAM) null else playlistEpgUrl
            preferences.savePlaylistEpgUrl(urlToPersist)
            loadEpgForCurrentPlaylist(forceRefreshAll = forceRefresh)
        }
    }

    fun openEpgDialog() {
        _uiState.update {
            it.copy(
                showEpgDialog = true,
                manualEpgUrlInput = "",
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

    /**
     * Adds one or more comma/newline-separated valid EPG URLs to the saved list
     * and loads only the newly added URL(s) from the network (keeping existing URLs cached).
     */
    fun saveAndLoadManualEpgUrl() {
        val raw = _uiState.value.manualEpgUrlInput.trim()
        if (raw.isEmpty()) {
            if (_uiState.value.manualEpgUrls.isNotEmpty() || !_uiState.value.playlistEpgUrl.isNullOrBlank()) {
                loadEpgForCurrentPlaylist(forceRefreshAll = true)
            }
            return
        }

        val candidates = EpgUrlList.splitCandidates(raw)
        val validCandidates = candidates.filter { M3uParser.isValidHttpUrl(it) }
        if (validCandidates.isEmpty() || validCandidates.size != candidates.size) {
            _uiState.update {
                it.copy(epgState = EpgUiState.Error(EpgErrorKind.INVALID_URL))
            }
            return
        }

        viewModelScope.launch {
            manualEpgReady.await()
            val existing = _uiState.value.manualEpgUrls
            val existingSet = existing.toHashSet()
            val combined = EpgUrlList.normalize(existing + validCandidates)
            val newlyAdded = combined.filter { it !in existingSet }.toSet()

            preferences.saveManualEpgUrls(combined)
            _uiState.update {
                it.copy(
                    manualEpgUrl = combined.firstOrNull().orEmpty(),
                    manualEpgUrls = combined,
                    manualEpgUrlInput = "",
                    epgSourceKind = if (combined.isNotEmpty()) EpgSourceKind.MANUAL else it.epgSourceKind,
                    epgState = if (!hasLoadedPlaylist) EpgUiState.Idle else it.epgState,
                )
            }
            loadEpgForCurrentPlaylist(
                forceRefreshAll = false,
                forceRefreshUrls = newlyAdded,
            )
        }
    }

    /**
     * Removes a single saved manual EPG URL and rebuilds the guide from per-URL disk caches
     * so remaining links do not need to be downloaded again.
     */
    fun removeManualEpgUrl(urlToRemove: String) {
        viewModelScope.launch {
            manualEpgReady.await()
            val updated = _uiState.value.manualEpgUrls.filterNot { it == urlToRemove }
            preferences.saveManualEpgUrls(updated)
            _uiState.update {
                it.copy(
                    manualEpgUrl = updated.firstOrNull().orEmpty(),
                    manualEpgUrls = updated,
                    sourceStatuses = it.sourceStatuses.filterNot { s -> s.url == urlToRemove },
                    epgByChannelId = emptyMap(),
                )
            }
            loadEpgForCurrentPlaylist(forceRefreshAll = false)
        }
    }

    fun clearSavedManualEpgUrl() {
        viewModelScope.launch {
            manualEpgReady.await()
            preferences.saveManualEpgUrls(emptyList())
            _uiState.update {
                it.copy(
                    manualEpgUrl = "",
                    manualEpgUrls = emptyList(),
                    manualEpgUrlInput = "",
                    sourceStatuses = emptyList(),
                    epgByChannelId = emptyMap(),
                )
            }
            loadEpgForCurrentPlaylist(forceRefreshAll = false)
        }
    }

    fun refreshEpg() {
        loadEpgForCurrentPlaylist(forceRefreshAll = true)
    }

    fun clearEpgCache() {
        epgJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            epgCacheStore.clear()
        }
        _uiState.update {
            it.copy(
                epgByChannelId = emptyMap(),
                epgState = EpgUiState.Idle,
                loadingCompleted = 0,
                loadingTotal = 0,
                sourceStatuses = emptyList(),
            )
        }
    }

    /** Re-reads saved EPG URLs after a backup restore and refreshes guide data if a playlist is loaded. */
    fun reloadAfterBackupRestore() {
        epgJob?.cancel()
        viewModelScope.launch {
            manualEpgReady.await()
            val savedManualUrls = preferences.manualEpgUrls.first()
            val savedPlaylist = preferences.playlistEpgUrl.first().takeIf { it.isNotBlank() }
            _uiState.update {
                it.copy(
                    manualEpgUrl = savedManualUrls.firstOrNull().orEmpty(),
                    manualEpgUrls = savedManualUrls,
                    manualEpgUrlInput = "",
                    playlistEpgUrl = savedPlaylist ?: it.playlistEpgUrl,
                    sourceStatuses = emptyList(),
                    epgByChannelId = emptyMap(),
                )
            }
            if (hasLoadedPlaylist) {
                loadEpgForCurrentPlaylist(forceRefreshAll = true)
            }
        }
    }

    private fun resolveActiveEpgSources(state: EpgScreenState): Pair<List<String>, EpgSourceKind> {
        val manualUrls = EpgUrlList.normalize(state.manualEpgUrls)
        if (manualUrls.isNotEmpty()) {
            return manualUrls to EpgSourceKind.MANUAL
        }
        val autoUrl = state.playlistEpgUrl?.trim().orEmpty()
        if (autoUrl.isNotEmpty()) {
            val kind = if (currentSourceMode == LoginSourceMode.XTREAM) {
                EpgSourceKind.XTREAM
            } else {
                EpgSourceKind.PLAYLIST_HEADER
            }
            return listOf(autoUrl) to kind
        }
        return emptyList<String>() to EpgSourceKind.NONE
    }

    private fun loadEpgForCurrentPlaylist(
        forceRefreshAll: Boolean,
        forceRefreshUrls: Set<String> = emptySet(),
    ) {
        if (!hasLoadedPlaylist) return
        val channels = currentChannels

        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            manualEpgReady.await()
            val (epgUrls, sourceKind) = resolveActiveEpgSources(_uiState.value)

            if (epgUrls.isEmpty()) {
                _uiState.update {
                    it.copy(
                        epgSourceKind = EpgSourceKind.NONE,
                        epgState = EpgUiState.Idle,
                        epgByChannelId = emptyMap(),
                        loadingCompleted = 0,
                        loadingTotal = 0,
                        sourceStatuses = emptyList(),
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    epgSourceKind = sourceKind,
                    epgState = EpgUiState.Loading,
                    loadingCompleted = 0,
                    loadingTotal = epgUrls.size,
                )
            }

            val result = epgRepository.loadMultipleEpg(
                epgUrls = epgUrls,
                channels = channels,
                forceRefreshAll = forceRefreshAll,
                forceRefreshUrls = forceRefreshUrls,
                onProgress = { progress ->
                    _uiState.update { state ->
                        if (progress.mergedProgrammes != null) {
                            _nowEpochMs.value = System.currentTimeMillis()
                        }
                        state.copy(
                            epgSourceKind = sourceKind,
                            loadingCompleted = progress.completedSources,
                            loadingTotal = progress.totalSources,
                            sourceStatuses = progress.sourceStatuses,
                            epgByChannelId = progress.mergedProgrammes ?: state.epgByChannelId,
                        )
                    }
                },
            )

            _nowEpochMs.value = System.currentTimeMillis()
            if (result.totalProgrammes > 0) {
                _uiState.update {
                    it.copy(
                        epgSourceKind = sourceKind,
                        epgByChannelId = result.programmesByChannelId,
                        sourceStatuses = result.sourceStatuses,
                        loadingCompleted = epgUrls.size,
                        loadingTotal = epgUrls.size,
                        epgState = EpgUiState.Loaded(
                            channelCount = result.programmesByChannelId.size,
                            programmeCount = result.totalProgrammes,
                            updatedAtMs = result.fetchedAtMs,
                            fromCache = result.allFromCache,
                            activeSourceCount = result.activeSourceCount,
                            failedSourceCount = result.failedSourceCount,
                        ),
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        epgSourceKind = sourceKind,
                        epgByChannelId = emptyMap(),
                        sourceStatuses = result.sourceStatuses,
                        loadingCompleted = epgUrls.size,
                        loadingTotal = epgUrls.size,
                        epgState = EpgUiState.Error(result.firstErrorKind ?: EpgErrorKind.EMPTY_GUIDE),
                    )
                }
            }
        }
    }
}
