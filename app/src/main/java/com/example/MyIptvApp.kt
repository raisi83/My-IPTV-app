package com.example

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.BufferMode
import com.example.model.EpgNowNext
import com.example.model.HomeSection
import com.example.model.LoginSourceMode
import com.example.model.PlaylistUiState
import com.example.model.VodContentType
import com.example.model.VodProgressEntry
import com.example.ui.player.MpvPlayerScreen
import com.example.ui.player.PlayerScreen
import com.example.ui.playlist.ChangePlaylistUrlOverlay
import com.example.ui.playlist.LanguagePickerDialog
import com.example.ui.playlist.PlaylistScreen
import com.example.ui.playlist.rememberIsTvDevice
import com.example.ui.vod.MovieDetailsScreen
import com.example.ui.vod.SeriesDetailsScreen
import com.example.ui.vod.VodLibraryScreen
import com.example.ui.vod.VodMpvPlayerScreen
import com.example.ui.vod.VodPlayerScreen
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.VodViewModel

@Composable
fun MyIptvApp(
    viewModel: MainViewModel = viewModel(),
    vodViewModel: VodViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val nowEpochMs by viewModel.nowEpochMs.collectAsStateWithLifecycle()
    val xtreamCredentials by viewModel.activeXtreamCredentials.collectAsStateWithLifecycle()
    val vodState by vodViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTvDevice = rememberIsTvDevice()
    val activeChannel = state.activeChannel
    val enginePrefs = remember { context.getSharedPreferences("player_engine", Context.MODE_PRIVATE) }
    var useMpv by remember { mutableStateOf(enginePrefs.getBoolean("use_mpv", false)) }
    var bufferMode by remember {
        mutableStateOf(BufferMode.fromStorage(enginePrefs.getString("buffer_mode", null)))
    }
    fun selectMpv(value: Boolean) {
        useMpv = value
        enginePrefs.edit().putBoolean("use_mpv", value).apply()
    }
    fun selectBufferMode(mode: BufferMode) {
        bufferMode = mode
        enginePrefs.edit().putString("buffer_mode", mode.storageValue).apply()
    }
    fun readClipboardUrl(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    LaunchedEffect(xtreamCredentials) {
        vodViewModel.bindAccount(xtreamCredentials)
    }

    val isXtreamLoaded = state.loadedSourceMode == LoginSourceMode.XTREAM &&
        state.playlistState is PlaylistUiState.Loaded
    val activeVodPlayback = vodState.activePlayback

    if (activeVodPlayback != null && isXtreamLoaded) {
        key(bufferMode, activeVodPlayback.contentId) {
            if (useMpv) {
                VodMpvPlayerScreen(
                    request = activeVodPlayback,
                    bufferMode = bufferMode,
                    onSelectBufferMode = { mode, pos ->
                        vodViewModel.updatePlaybackStartPosition(pos)
                        selectBufferMode(mode)
                    },
                    onUseExoPlayer = { pos ->
                        vodViewModel.updatePlaybackStartPosition(pos)
                        selectMpv(false)
                    },
                    onSaveProgress = vodViewModel::savePlaybackProgress,
                    onPlayNextEpisode = activeVodPlayback.nextEpisode?.let { { vodViewModel.playNextEpisode() } },
                    onBack = vodViewModel::closePlayback,
                )
            } else {
                VodPlayerScreen(
                    request = activeVodPlayback,
                    bufferMode = bufferMode,
                    onSelectBufferMode = { mode, pos ->
                        vodViewModel.updatePlaybackStartPosition(pos)
                        selectBufferMode(mode)
                    },
                    onUseMpv = { pos ->
                        vodViewModel.updatePlaybackStartPosition(pos)
                        selectMpv(true)
                    },
                    onSaveProgress = vodViewModel::savePlaybackProgress,
                    onPlayNextEpisode = activeVodPlayback.nextEpisode?.let { { vodViewModel.playNextEpisode() } },
                    onBack = vodViewModel::closePlayback,
                )
            }
        }
    } else if (activeChannel != null) {
        val loaded = state.playlistState as? PlaylistUiState.Loaded
        val canZap = (loaded?.channels?.size ?: 0) > 1
        val activeEpg = remember(state.epgByChannelId, activeChannel.id, nowEpochMs) {
            EpgNowNext.compute(state.epgByChannelId[activeChannel.id], nowEpochMs)
        }
        key(bufferMode) {
            if (useMpv) {
                MpvPlayerScreen(
                    channel = activeChannel,
                    canZapChannels = canZap,
                    onPreviousChannel = viewModel::playPreviousChannel,
                    onNextChannel = viewModel::playNextChannel,
                    onBack = viewModel::closePlayer,
                    onUseExoPlayer = { selectMpv(false) },
                    bufferMode = bufferMode,
                    onSelectBufferMode = ::selectBufferMode,
                    epgNowNext = activeEpg,
                )
            } else PlayerScreen(
                channel = activeChannel,
                onUseMpv = { selectMpv(true) },
                canZapChannels = canZap,
                onPreviousChannel = viewModel::playPreviousChannel,
                onNextChannel = viewModel::playNextChannel,
                onBack = viewModel::closePlayer,
                bufferMode = bufferMode,
                onSelectBufferMode = ::selectBufferMode,
                epgNowNext = activeEpg,
            )
        }
    } else if (isXtreamLoaded && vodState.activeSection != HomeSection.LIVE) {
        val selectedMovie = vodState.selectedMovie
        val selectedSeries = vodState.selectedSeries
        if (selectedMovie != null) {
            val savedProgress = vodState.progressByKey[
                VodProgressEntry.progressKeyFor(VodContentType.MOVIE, selectedMovie.id)
            ]
            MovieDetailsScreen(
                movie = selectedMovie,
                detailsState = vodState.movieDetailsState,
                savedProgress = savedProgress,
                onPlay = vodViewModel::playMovie,
                onBack = vodViewModel::closeDetails,
            )
        } else if (selectedSeries != null) {
            SeriesDetailsScreen(
                series = selectedSeries,
                detailsState = vodState.seriesDetailsState,
                selectedSeasonNumber = vodState.selectedSeasonNumber,
                progressByKey = vodState.progressByKey,
                onSelectSeason = vodViewModel::selectSeason,
                onPlayEpisode = vodViewModel::playEpisode,
                onRetry = { vodViewModel.openSeriesDetails(selectedSeries) },
                onBack = vodViewModel::closeDetails,
            )
        } else {
            VodLibraryScreen(
                vodState = vodState,
                onSelectSection = vodViewModel::selectSection,
                onOpenChangeSource = viewModel::openChangeUrlSheet,
                onOpenLanguageDialog = viewModel::openLanguageDialog,
                onRetryCategories = {
                    if (vodState.activeSection == HomeSection.MOVIES) {
                        vodViewModel.loadMovieCategories()
                    } else {
                        vodViewModel.loadSeriesCategories()
                    }
                },
                onSelectCategory = { catId ->
                    if (vodState.activeSection == HomeSection.MOVIES) {
                        vodViewModel.selectMovieCategory(catId)
                    } else {
                        vodViewModel.selectSeriesCategory(catId)
                    }
                },
                onRefreshCategory = { catId ->
                    if (vodState.activeSection == HomeSection.MOVIES) {
                        vodViewModel.selectMovieCategory(catId, forceRefresh = true)
                    } else {
                        vodViewModel.selectSeriesCategory(catId, forceRefresh = true)
                    }
                },
                onSearchQueryChange = { q ->
                    if (vodState.activeSection == HomeSection.MOVIES) {
                        vodViewModel.onMovieSearchQueryChange(q)
                    } else {
                        vodViewModel.onSeriesSearchQueryChange(q)
                    }
                },
                onMovieClick = vodViewModel::openMovieDetails,
                onSeriesClick = vodViewModel::openSeriesDetails,
                onResumeEntry = vodViewModel::resumeFromContinueWatching,
            )
        }

        if (state.showChangeUrlSheet) {
            ChangePlaylistUrlOverlay(
                isTvLayout = isTvDevice,
                sourceMode = state.sourceMode,
                urlInput = state.urlInput,
                xtreamServerUrl = state.xtreamServerUrl,
                xtreamUsername = state.xtreamUsername,
                xtreamPassword = state.xtreamPassword,
                onSelectSourceMode = viewModel::selectSourceMode,
                onUrlChange = viewModel::onUrlInputChange,
                onClearUrl = viewModel::clearUrlInput,
                onPasteUrl = { readClipboardUrl()?.let(viewModel::onUrlInputChange) },
                onLoadPlaylist = {
                    vodViewModel.selectSection(HomeSection.LIVE)
                    viewModel.loadPlaylist()
                },
                onXtreamServerUrlChange = viewModel::onXtreamServerUrlChange,
                onXtreamUsernameChange = viewModel::onXtreamUsernameChange,
                onXtreamPasswordChange = viewModel::onXtreamPasswordChange,
                onPasteXtreamServer = { readClipboardUrl()?.let(viewModel::onXtreamServerUrlChange) },
                onLoginXtream = {
                    vodViewModel.selectSection(HomeSection.LIVE)
                    viewModel.loginXtream()
                },
                onDismiss = viewModel::dismissChangeUrlSheet,
            )
        }

        if (state.showLanguageDialog) {
            LanguagePickerDialog(
                selectedLanguage = state.appLanguage,
                onSelectLanguage = { language ->
                    if (viewModel.selectLanguage(language)) {
                        context.findActivityOrNull()?.recreate()
                    }
                },
                onDismiss = viewModel::dismissLanguageDialog,
            )
        }
    } else {
        PlaylistScreen(
            state = state,
            nowEpochMs = nowEpochMs,
            activeSection = vodState.activeSection,
            showHomeSections = isXtreamLoaded,
            onSelectSection = vodViewModel::selectSection,
            onSelectSourceMode = viewModel::selectSourceMode,
            onUrlChange = viewModel::onUrlInputChange,
            onClearUrl = viewModel::clearUrlInput,
            onLoadPlaylist = { viewModel.loadPlaylist() },
            onXtreamServerUrlChange = viewModel::onXtreamServerUrlChange,
            onXtreamUsernameChange = viewModel::onXtreamUsernameChange,
            onXtreamPasswordChange = viewModel::onXtreamPasswordChange,
            onLoginXtream = viewModel::loginXtream,
            onClearSavedXtream = viewModel::clearSavedXtreamCredentials,
            onReload = viewModel::reloadCurrentPlaylist,
            onDismissError = viewModel::dismissError,
            onOpenEpgDialog = viewModel::openEpgDialog,
            onDismissEpgDialog = viewModel::dismissEpgDialog,
            onManualEpgUrlInputChange = viewModel::onManualEpgUrlInputChange,
            onClearManualEpgUrlInput = viewModel::clearManualEpgUrlInput,
            onSaveAndLoadManualEpgUrl = viewModel::saveAndLoadManualEpgUrl,
            onClearSavedManualEpgUrl = viewModel::clearSavedManualEpgUrl,
            onRefreshEpg = viewModel::refreshEpg,
            onOpenChangeUrlSheet = viewModel::openChangeUrlSheet,
            onDismissChangeUrlSheet = viewModel::dismissChangeUrlSheet,
            onOpenLanguageDialog = viewModel::openLanguageDialog,
            onDismissLanguageDialog = viewModel::dismissLanguageDialog,
            onSelectLanguage = { language ->
                if (viewModel.selectLanguage(language)) {
                    context.findActivityOrNull()?.recreate()
                }
            },
            onGroupSelected = viewModel::onGroupSelected,
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onClearFilters = viewModel::clearFilters,
            onToggleGroupCollapsed = viewModel::toggleGroupCollapsed,
            onChannelClick = viewModel::openChannel,
            onToggleFavorite = viewModel::toggleFavorite,
            onOpenChannelMenu = viewModel::openChannelMenu,
            onDismissChannelMenu = viewModel::dismissChannelMenu,
            onOpenCategoryMenu = viewModel::openCategoryMenu,
            onDismissCategoryMenu = viewModel::dismissCategoryMenu,
            onOpenMoveToCategoryDialog = viewModel::openMoveToCategoryDialog,
            onDismissMoveToCategoryDialog = viewModel::dismissMoveToCategoryDialog,
            onMoveChannelToCategory = viewModel::moveChannelToCategory,
            onStartMoveChannel = viewModel::startMoveChannel,
            onStartMoveCategory = viewModel::startMoveCategory,
            onMoveActiveItem = viewModel::moveActiveItem,
            onConfirmMove = viewModel::confirmMove,
            onCancelMove = viewModel::cancelMove,
            onHideChannel = viewModel::hideChannel,
            onUnhideChannel = viewModel::unhideChannel,
            onHideCategory = viewModel::hideCategory,
            onUnhideCategory = viewModel::unhideCategory,
            onOpenLayoutSettingsDialog = viewModel::openLayoutSettingsDialog,
            onDismissLayoutSettingsDialog = viewModel::dismissLayoutSettingsDialog,
            onResetPlaylistLayout = viewModel::resetPlaylistLayout,
            onChannelFocusRestored = viewModel::onChannelFocusRestored,
        )
    }
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}
