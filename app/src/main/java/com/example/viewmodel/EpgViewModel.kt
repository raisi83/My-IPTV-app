package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.Channel
import com.example.model.EpgErrorKind
import com.example.model.EpgProgramme
import com.example.model.EpgSourceKind
import com.example.model.EpgUiState
import com.example.model.LoginSourceMode
import com.example.network.EpgLoadResult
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
    val manualEpgUrlInput: String = "",
    val playlistEpgUrl: String? = null,
    val epgSourceKind: EpgSourceKind = EpgSourceKind.NONE,
    val epgState: EpgUiState = EpgUiState.Idle,
    val epgByChannelId: Map<String, List<EpgProgramme>> = emptyMap(),
    val showEpgDialog: Boolean = false,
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
                val savedManualEpgUrl = preferences.manualEpgUrl.first()
                _uiState.update { state ->
                    state.copy(
                        manualEpgUrl = savedManualEpgUrl,
                        manualEpgUrlInput = savedManualEpgUrl,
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
            )
        }

        viewModelScope.launch {
            val urlToPersist = if (sourceMode == LoginSourceMode.XTREAM) null else playlistEpgUrl
            preferences.savePlaylistEpgUrl(urlToPersist)
            loadEpgForCurrentPlaylist(forceRefresh = forceRefresh)
        }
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
            manualEpgReady.await()
            preferences.saveManualEpgUrl(raw)
            _uiState.update {
                it.copy(
                    manualEpgUrl = raw,
                    manualEpgUrlInput = raw,
                    epgSourceKind = if (raw.isNotEmpty()) EpgSourceKind.MANUAL else it.epgSourceKind,
                    epgState = if (!hasLoadedPlaylist) {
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
            manualEpgReady.await()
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

    fun clearEpgCache() {
        epgJob?.cancel()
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

    /** Re-reads saved EPG URLs after a backup restore and refreshes guide data if a playlist is loaded. */
    fun reloadAfterBackupRestore() {
        epgJob?.cancel()
        viewModelScope.launch {
            manualEpgReady.await()
            val savedManual = preferences.manualEpgUrl.first()
            val savedPlaylist = preferences.playlistEpgUrl.first().takeIf { it.isNotBlank() }
            _uiState.update {
                it.copy(
                    manualEpgUrl = savedManual,
                    manualEpgUrlInput = savedManual,
                    playlistEpgUrl = savedPlaylist ?: it.playlistEpgUrl,
                    epgByChannelId = emptyMap(),
                )
            }
            if (hasLoadedPlaylist) {
                loadEpgForCurrentPlaylist(forceRefresh = true)
            }
        }
    }

    private fun resolveActiveEpgSource(state: EpgScreenState): Pair<String?, EpgSourceKind> {
        val manual = state.manualEpgUrl.trim()
        if (manual.isNotEmpty()) {
            return manual to EpgSourceKind.MANUAL
        }
        val autoUrl = state.playlistEpgUrl?.trim().orEmpty()
        if (autoUrl.isNotEmpty()) {
            val kind = if (currentSourceMode == LoginSourceMode.XTREAM) {
                EpgSourceKind.XTREAM
            } else {
                EpgSourceKind.PLAYLIST_HEADER
            }
            return autoUrl to kind
        }
        return null to EpgSourceKind.NONE
    }

    private fun loadEpgForCurrentPlaylist(forceRefresh: Boolean) {
        if (!hasLoadedPlaylist) return
        val channels = currentChannels

        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            manualEpgReady.await()
            val (epgUrl, sourceKind) = resolveActiveEpgSource(_uiState.value)

            if (epgUrl.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        epgSourceKind = EpgSourceKind.NONE,
                        epgState = EpgUiState.Idle,
                        epgByChannelId = emptyMap(),
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    epgSourceKind = sourceKind,
                    epgState = EpgUiState.Loading,
                )
            }

            when (val result = epgRepository.loadEpg(epgUrl, channels, forceRefresh = forceRefresh)) {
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
}
