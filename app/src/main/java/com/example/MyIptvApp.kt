package com.example

import com.example.subtitles.OnlineSubtitleHost
import com.example.ui.tv.CategoryFilterDialog
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppLanguage
import com.example.model.AppearanceSettings
import com.example.model.BackupSection
import com.example.model.BrightnessSettings
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.ChannelMergeMode
import com.example.model.ChannelPlayerEngine
import com.example.model.DiagnosticSnapshot
import com.example.model.EpgNowNext
import com.example.model.HomeSection
import com.example.model.LoginSourceMode
import com.example.model.PlaybackSettings
import com.example.model.PlaylistUiState
import com.example.model.VodContentType
import com.example.model.VodPlaybackRequest
import com.example.model.VodProgressEntry
import java.security.MessageDigest
import com.example.ui.player.BufferSettingsDialog
import com.example.ui.player.CatchupDialog
import com.example.ui.player.MpvPlayerScreen
import com.example.ui.player.MultiViewScreen
import com.example.ui.player.PlayerScreen
import com.example.ui.playlist.ChangePlaylistUrlOverlay
import com.example.ui.playlist.LanguagePickerDialog
import com.example.ui.playlist.PlaylistScreen
import com.example.ui.playlist.rememberIsTvDevice
import com.example.storage.AppearancePreferences
import com.example.storage.BrightnessPreferences
import com.example.storage.ChannelSourceStore
import com.example.storage.PlaybackPreferences
import com.example.ui.theme.MyIptvTheme
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.BackupRestoreDialog
import com.example.ui.tv.BrightnessActions
import com.example.ui.tv.LocalBrightnessActions
import com.example.ui.tv.LocalBrightnessSettings
import com.example.ui.tv.TestAllServersDialog
import com.example.ui.tv.TvAboutDialog
import com.example.ui.tv.TvAppearanceDialog
import com.example.ui.tv.TvEpgGridScreen
import com.example.ui.tv.TvPlaybackSettingsDialog
import com.example.ui.vod.MovieDetailsScreen
import com.example.ui.vod.SeriesDetailsScreen
import com.example.ui.vod.VodLibraryScreen
import com.example.ui.vod.VodMpvPlayerScreen
import com.example.ui.vod.VodPlayerScreen
import com.example.util.StartupTiming
import com.example.viewmodel.EpgViewModel
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.VodViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val EPG_STARTUP_DELAY_MS = 4_000L

@Composable
fun MyIptvApp(
    viewModel: MainViewModel = viewModel(),
    vodViewModel: VodViewModel = viewModel(),
    epgViewModel: EpgViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val epgState by epgViewModel.uiState.collectAsStateWithLifecycle()
    val nowEpochMs by epgViewModel.nowEpochMs.collectAsStateWithLifecycle()
    val xtreamCredentials by viewModel.activeXtreamCredentials.collectAsStateWithLifecycle()
    val vodState by vodViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTvDevice = rememberIsTvDevice()
    val activeChannel = state.activeChannel
    val playbackPrefs = remember { PlaybackPreferences(context) }
    var playbackSettings by remember { mutableStateOf(playbackPrefs.load()) }
    var livePreviewEnabled by remember {
        mutableStateOf(playbackPrefs.isLivePreviewEnabled())
    }
    var useMpv by remember { mutableStateOf(playbackSettings.useMpv) }
    var bufferMode by remember { mutableStateOf(playbackSettings.bufferMode) }
    val appearancePrefs = remember { AppearancePreferences(context) }
    var appearanceSettings by remember { mutableStateOf(appearancePrefs.load()) }
    val brightnessScope = rememberCoroutineScope()
    val brightnessPrefs = remember(context) { BrightnessPreferences(context) }
    val brightnessSettings by brightnessPrefs.settings.collectAsStateWithLifecycle(
        initialValue = BrightnessSettings.DEFAULT,
    )
    var showBrightnessDialog by remember { mutableStateOf(false) }
    val brightnessActions = remember(brightnessPrefs, brightnessScope) {
        BrightnessActions(
            onSetBrightness = { percent ->
                brightnessScope.launch { brightnessPrefs.saveBrightness(percent) }
            },
            onToggleNightMode = {
                brightnessScope.launch {
                    brightnessPrefs.toggleNightMode()
                }
            },
            onResetDefault = {
                brightnessScope.launch { brightnessPrefs.save(BrightnessSettings.DEFAULT) }
            },
        )
    }
    var showMultiView by remember { mutableStateOf(false) }
    var showEpgGrid by remember { mutableStateOf(false) }
    var showTvBufferDialog by remember { mutableStateOf(false) }
    var showPlaybackDialog by remember { mutableStateOf(false) }
    var showCategoryFilter by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showBackupRestoreDialog by remember { mutableStateOf(false) }
    var showTestAllServersDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val channelSourceStore = remember(context) { ChannelSourceStore(context.applicationContext) }
    var didAutoStartChannel by remember { mutableStateOf(false) }
    var catchupDialogChannel by remember { mutableStateOf<Channel?>(null) }
    var activeCatchupPlayback by remember { mutableStateOf<VodPlaybackRequest?>(null) }
    fun updateAppearance(next: AppearanceSettings) {
        appearanceSettings = next
        appearancePrefs.save(next)
    }
    fun updatePlayback(next: PlaybackSettings) {
        playbackSettings = next
        useMpv = next.useMpv
        bufferMode = next.bufferMode
        playbackPrefs.save(next)
    }
    fun toggleLivePreview() {
        val next = !livePreviewEnabled
        livePreviewEnabled = next
        playbackPrefs.setLivePreviewEnabled(next)
    }
    fun selectMpv(value: Boolean) {
        updatePlayback(playbackSettings.copy(useMpv = value))
    }
    fun selectBufferMode(mode: BufferMode) {
        updatePlayback(playbackSettings.copy(bufferMode = mode))
    }
    fun readClipboardUrl(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    LaunchedEffect(xtreamCredentials) {
        vodViewModel.bindAccount(xtreamCredentials)
    }

    val loadedPlaylist = state.playlistState as? PlaylistUiState.Loaded
    val startupReport by StartupTiming.report.collectAsStateWithLifecycle()
    LaunchedEffect(loadedPlaylist != null) {
        val loaded = loadedPlaylist ?: return@LaunchedEffect
        withFrameNanos { }
        StartupTiming.logFirstLoadedFrame(
            channelCount = loaded.channels.size,
            groupCount = loaded.groups.size,
            fallbackSourceType = if (state.loadedSourceMode == LoginSourceMode.XTREAM) "Xtream" else "M3U",
            buildType = BuildConfig.BUILD_TYPE,
        )
    }
    LaunchedEffect(state.playlistLoadVersion) {
        val loaded = loadedPlaylist ?: return@LaunchedEffect
        val mode = state.loadedSourceMode ?: return@LaunchedEffect
        if (state.playlistLoadVersion > 0L) {
            // Keep the guide from competing with the first screen for the CPU.
            if (state.playlistLoadVersion == 1L) delay(EPG_STARTUP_DELAY_MS)
            epgViewModel.onPlaylistReady(
                channels = loaded.channels,
                playlistEpgUrl = loaded.epgUrl,
                sourceMode = mode,
                loadVersion = state.playlistLoadVersion,
            )
        }
    }

    // Store only a SHA-256 hash of the last played channel URL (never plaintext)
    LaunchedEffect(activeChannel?.streamUrl) {
        val url = activeChannel?.streamUrl ?: return@LaunchedEffect
        playbackPrefs.setLastChannelHash(sha256Hex(url))
    }

    val isXtreamLoaded = state.loadedSourceMode == LoginSourceMode.XTREAM &&
        state.playlistState is PlaylistUiState.Loaded
    val activeVodPlayback = vodState.activePlayback
    val loadedChannels = (state.playlistState as? PlaylistUiState.Loaded)?.channels.orEmpty()

    // Honor "Start on last channel at launch" once when playlist first loads
    LaunchedEffect(loadedChannels.size, playbackSettings.startOnLastChannel) {
        if (!didAutoStartChannel && playbackSettings.startOnLastChannel && loadedChannels.isNotEmpty() && activeChannel == null) {
            didAutoStartChannel = true
            val savedHash = playbackPrefs.getLastChannelHash()
            val target = savedHash?.let { h -> loadedChannels.firstOrNull { sha256Hex(it.streamUrl) == h } }
                ?: loadedChannels.firstOrNull()
            if (target != null) {
                viewModel.openChannel(target)
            }
        }
    }

    MyIptvTheme(appearance = appearanceSettings) {
    CompositionLocalProvider(
        LocalBrightnessSettings provides brightnessSettings,
        LocalBrightnessActions provides brightnessActions,
    ) {
    if (activeCatchupPlayback != null) {
        val catchupReq = activeCatchupPlayback!!
        key(bufferMode, catchupReq.contentId, useMpv) {
            if (useMpv) {
                VodMpvPlayerScreen(
                    request = catchupReq,
                    bufferMode = bufferMode,
                    onSelectBufferMode = { mode, pos ->
                        activeCatchupPlayback = catchupReq.copy(startPositionMs = pos)
                        selectBufferMode(mode)
                    },
                    onUseExoPlayer = { pos ->
                        activeCatchupPlayback = catchupReq.copy(startPositionMs = pos)
                        selectMpv(false)
                    },
                    onSaveProgress = { _, _, _, _ -> },
                    onPlayNextEpisode = null,
                    onBack = { activeCatchupPlayback = null },
                    defaultResizeMode = playbackSettings.defaultResizeMode,
                    preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                    preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                    mpvDeinterlace = playbackSettings.mpvDeinterlace,
                    mpvHwDecode = playbackSettings.mpvHwDecode,
                )
            } else {
                VodPlayerScreen(
                    request = catchupReq,
                    bufferMode = bufferMode,
                    onSelectBufferMode = { mode, pos ->
                        activeCatchupPlayback = catchupReq.copy(startPositionMs = pos)
                        selectBufferMode(mode)
                    },
                    onUseMpv = { pos ->
                        activeCatchupPlayback = catchupReq.copy(startPositionMs = pos)
                        selectMpv(true)
                    },
                    onSaveProgress = { _, _, _, _ -> },
                    onPlayNextEpisode = null,
                    onBack = { activeCatchupPlayback = null },
                    defaultResizeMode = playbackSettings.defaultResizeMode,
                    preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                    preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                    decoderFallbackEnabled = playbackSettings.decoderFallbackEnabled,
                )
            }
        }
    } else if (showMultiView && loadedChannels.isNotEmpty()) {
        MultiViewScreen(
            allChannels = loadedChannels,
            initialChannel = activeChannel ?: loadedChannels.firstOrNull(),
            onOpenFullscreen = { ch ->
                showMultiView = false
                viewModel.openChannel(ch)
            },
            onBack = { showMultiView = false },
        )
    } else if (activeVodPlayback != null && isXtreamLoaded) {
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
                    defaultResizeMode = playbackSettings.defaultResizeMode,
                    preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                    preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                    mpvDeinterlace = playbackSettings.mpvDeinterlace,
                    mpvHwDecode = playbackSettings.mpvHwDecode,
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
                    defaultResizeMode = playbackSettings.defaultResizeMode,
                    preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                    preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                    decoderFallbackEnabled = playbackSettings.decoderFallbackEnabled,
                )
            }
        }
    } else if (activeChannel != null) {
        val loaded = state.playlistState as? PlaylistUiState.Loaded
        val canZap = (loaded?.channels?.size ?: 0) > 1
        val activeEpg = remember(epgState.epgByChannelId, activeChannel.id, nowEpochMs) {
            EpgNowNext.compute(epgState.epgByChannelId[activeChannel.id], nowEpochMs)
        }
        val catchupOpener: (() -> Unit)? = if (
            isXtreamLoaded &&
            xtreamCredentials != null &&
            activeChannel.tvArchiveDurationDays > 0
        ) {
            { catchupDialogChannel = activeChannel }
        } else {
            null
        }
        val multiViewOpener: (() -> Unit)? = if (loadedChannels.size >= 2) {
            { showMultiView = true }
        } else {
            null
        }
        val epgGridOpener: (() -> Unit)? = if (loadedChannels.isNotEmpty()) {
            {
                showEpgGrid = true
                viewModel.closePlayer()
            }
        } else {
            null
        }
        val activeChannelUseMpv = remember(
            activeChannel.id,
            activeChannel.groupTitle,
            activeChannel.streamUrl,
            state.channelPlayerEngineById,
            state.categoryPlayerEngines,
            useMpv,
        ) {
            viewModel.resolveUseMpv(activeChannel, useMpv)
        }
        // Temporary switch after ExoPlayer failed; never saved, and forgotten on the next channel.
        var fallbackToMpv by remember(activeChannel.id) { mutableStateOf(false) }
        val useMpvNow = activeChannelUseMpv || fallbackToMpv
        val engineChosenForChannel =
            state.channelPlayerEngineById[activeChannel.id] == ChannelPlayerEngine.EXOPLAYER ||
                state.categoryPlayerEngines[activeChannel.groupTitle] == ChannelPlayerEngine.EXOPLAYER
        OnlineSubtitleHost(
            channelId = activeChannel.id,
            suggestedTitle = activeEpg?.current?.title.orEmpty(),
        ) {
            key(bufferMode, useMpvNow) {
                if (useMpvNow) {
                    MpvPlayerScreen(
                        channel = activeChannel,
                        canZapChannels = canZap,
                        onPreviousChannel = viewModel::playPreviousChannel,
                        onNextChannel = viewModel::playNextChannel,
                        onBack = viewModel::closePlayer,
                        onUseExoPlayer = {
                            // Remember the choice for this channel only; the global default stays in Settings.
                            fallbackToMpv = false
                            viewModel.applyEngineToChannel(activeChannel, ChannelPlayerEngine.EXOPLAYER)
                        },
                        bufferMode = bufferMode,
                        onSelectBufferMode = ::selectBufferMode,
                        epgNowNext = activeEpg,
                        onOpenMultiView = multiViewOpener,
                        onOpenCatchup = catchupOpener,
                        onSelectQualityVariant = viewModel::switchActiveChannelQuality,
                        channels = loadedChannels,
                        epgByChannelId = epgState.epgByChannelId,
                        nowEpochMs = nowEpochMs,
                        favoriteStreamUrls = state.favoriteStreamUrls,
                        onSelectChannel = viewModel::openChannel,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenEpgGrid = epgGridOpener,
                        defaultResizeMode = playbackSettings.defaultResizeMode,
                        preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                        preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                        mpvDeinterlace = playbackSettings.mpvDeinterlace,
                        mpvHwDecode = playbackSettings.mpvHwDecode,
                        autoFailoverEnabled = playbackSettings.autoFailoverEnabled,
                        sourceStore = channelSourceStore,
                    )
                } else {
                    PlayerScreen(
                        channel = activeChannel,
                        onAutoFallback = { if (!engineChosenForChannel) fallbackToMpv = true },
                        onUseMpv = {
                            // Remember the choice for this channel only; the global default stays in Settings.
                            viewModel.applyEngineToChannel(activeChannel, ChannelPlayerEngine.MPV)
                        },
                        canZapChannels = canZap,
                        onPreviousChannel = viewModel::playPreviousChannel,
                        onNextChannel = viewModel::playNextChannel,
                        onBack = viewModel::closePlayer,
                        bufferMode = bufferMode,
                        onSelectBufferMode = ::selectBufferMode,
                        epgNowNext = activeEpg,
                        onOpenMultiView = multiViewOpener,
                        onOpenCatchup = catchupOpener,
                        onSelectQualityVariant = viewModel::switchActiveChannelQuality,
                        channels = loadedChannels,
                        epgByChannelId = epgState.epgByChannelId,
                        nowEpochMs = nowEpochMs,
                        favoriteStreamUrls = state.favoriteStreamUrls,
                        onSelectChannel = viewModel::openChannel,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenEpgGrid = epgGridOpener,
                        defaultResizeMode = playbackSettings.defaultResizeMode,
                        preferredAudioLanguage = playbackSettings.preferredAudioLanguage.isoCode,
                        preferredSubtitleLanguage = playbackSettings.preferredSubtitleLanguage.isoCode,
                        decoderFallbackEnabled = playbackSettings.decoderFallbackEnabled,
                        autoFailoverEnabled = playbackSettings.autoFailoverEnabled,
                        sourceStore = channelSourceStore,
                    )
                }
            }
        }
        val dialogCh = catchupDialogChannel
        val creds = xtreamCredentials
        if (dialogCh != null && creds != null) {
            CatchupDialog(
                channel = dialogCh,
                credentials = creds,
                onPlayCatchup = { prog, url ->
                    catchupDialogChannel = null
                    activeCatchupPlayback = VodPlaybackRequest(
                        contentType = VodContentType.MOVIE,
                        contentId = "catchup_${dialogCh.id}_${prog.id}",
                        title = prog.title,
                        subtitle = dialogCh.name,
                        posterUrl = dialogCh.logoUrl,
                        streamUrl = url,
                        containerExtension = "ts",
                        startPositionMs = 0L,
                    )
                },
                onDismiss = { catchupDialogChannel = null },
            )
        }
    } else if (showEpgGrid && loadedChannels.isNotEmpty()) {
        TvEpgGridScreen(
            channels = loadedChannels,
            epgByChannelId = epgState.epgByChannelId,
            favoriteStreamUrls = state.favoriteStreamUrls,
            nowEpochMs = nowEpochMs,
            initialChannelId = state.lastFocusedChannelId,
            onPlayChannel = { ch -> viewModel.openChannel(ch) },
            onBack = { showEpgGrid = false },
        )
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
                onOpenBufferSettings = { showTvBufferDialog = true },
                onOpenAppearance = { showAppearanceDialog = true },
                onOpenAbout = { showAboutDialog = true },
            )
        }

        if (showTvBufferDialog) {
            BufferSettingsDialog(
                selectedMode = bufferMode,
                onSelectMode = { mode ->
                    selectBufferMode(mode)
                    showTvBufferDialog = false
                },
                onDismiss = { showTvBufferDialog = false },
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
            epgState = epgState,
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
            onOpenEpgDialog = epgViewModel::openEpgDialog,
            onDismissEpgDialog = epgViewModel::dismissEpgDialog,
            onManualEpgUrlInputChange = epgViewModel::onManualEpgUrlInputChange,
            onClearManualEpgUrlInput = epgViewModel::clearManualEpgUrlInput,
            onSaveAndLoadManualEpgUrl = epgViewModel::saveAndLoadManualEpgUrl,
            onClearSavedManualEpgUrl = epgViewModel::clearSavedManualEpgUrl,
            onRemoveManualEpgUrl = epgViewModel::removeManualEpgUrl,
            onRefreshEpg = epgViewModel::refreshEpg,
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
            onStartMoveFavoriteChannel = viewModel::startMoveFavoriteChannel,
            onStartMoveCategory = viewModel::startMoveCategory,
            onMoveActiveItem = viewModel::moveActiveItem,
            onMoveActiveItemToEdge = viewModel::moveActiveItemToEdge,
            onOpenMultiView = {
                if (loadedChannels.size >= 2) {
                    showMultiView = true
                }
            },
            onConfirmMove = viewModel::confirmMove,
            onCancelMove = viewModel::cancelMove,
            onHideChannel = viewModel::hideChannel,
            onUnhideChannel = viewModel::unhideChannel,
            onHideCategory = viewModel::hideCategory,
            onUnhideCategory = viewModel::unhideCategory,
            onOpenLayoutSettingsDialog = viewModel::openLayoutSettingsDialog,
            onDismissLayoutSettingsDialog = viewModel::dismissLayoutSettingsDialog,
            onSelectChannelMergeMode = viewModel::setChannelMergeMode,
            onSelectManualQuality = viewModel::selectQualityAndPlay,
            onDismissManualQualityDialog = viewModel::dismissManualQualityDialog,
            onOpenEpgGrid = {
                if (loadedChannels.isNotEmpty()) {
                    showEpgGrid = true
                }
            },
            onOpenPlaybackSettings = { showPlaybackDialog = true },
            onOpenCategoryFilter = if (state.loadedSourceMode == LoginSourceMode.XTREAM) {
                { showCategoryFilter = true }
            } else {
                null
            },
            onOpenBufferSettings = { showTvBufferDialog = true },
            onOpenBrightness = { showBrightnessDialog = true },
            onOpenAppearance = { showAppearanceDialog = true },
            onOpenBackupRestore = { showBackupRestoreDialog = true },
            onOpenAbout = { showAboutDialog = true },
            sourceStore = channelSourceStore,
            onOpenTestAllServers = { showTestAllServersDialog = true },
            playbackSummary = run {
                val engineName = if (playbackSettings.useMpv) {
                    stringResource(R.string.engine_badge_mpv)
                } else {
                    "ExoPlayer"
                }
                val bufName = stringResource(
                    when (bufferMode) {
                        BufferMode.LOW -> R.string.player_buffer_low
                        BufferMode.NORMAL -> R.string.player_buffer_normal
                        BufferMode.HIGH -> R.string.player_buffer_high
                    }
                )
                stringResource(R.string.settings_playback_summary, engineName, bufName)
            },
            bufferSummary = stringResource(
                when (bufferMode) {
                    BufferMode.LOW -> R.string.player_buffer_low
                    BufferMode.NORMAL -> R.string.player_buffer_normal
                    BufferMode.HIGH -> R.string.player_buffer_high
                }
            ),
            onClearEpgCache = epgViewModel::clearEpgCache,
            onOpenCreateCategoryDialog = viewModel::openCreateCategoryDialog,
            onDismissCreateCategoryDialog = viewModel::dismissCreateCategoryDialog,
            onCreateCategory = viewModel::createCategory,
            onCreateCategoryAndMoveChannel = viewModel::createCategoryAndMoveChannel,
            onDeleteCustomCategory = viewModel::deleteCustomCategory,
            onOpenRenameCategoryDialog = viewModel::openRenameCategoryDialog,
            onDismissRenameCategoryDialog = viewModel::dismissRenameCategoryDialog,
            onRenameCategory = viewModel::renameCategory,
            onOpenRenameChannelDialog = viewModel::openRenameChannelDialog,
            onDismissRenameChannelDialog = viewModel::dismissRenameChannelDialog,
            onRenameChannel = viewModel::renameChannel,
            onSelectGroupSortMode = viewModel::setGroupSortMode,
            onSelectChannelSortMode = viewModel::setChannelSortMode,
            onToggleRemoveNamePrefixes = viewModel::setRemoveNamePrefixes,
            onResetPlaylistLayout = viewModel::resetPlaylistLayout,
            onChannelFocusRestored = viewModel::onChannelFocusRestored,
            onToggleChannelSelection = viewModel::toggleChannelSelection,
            onToggleCategorySelection = viewModel::toggleCategorySelection,
            onClearSelection = viewModel::clearSelection,
            onOpenBatchMoveToCategoryDialog = viewModel::openBatchMoveToCategoryDialog,
            onDismissBatchMoveToCategoryDialog = viewModel::dismissBatchMoveToCategoryDialog,
            onMoveSelectedToCategory = viewModel::moveSelectedToCategory,
            onCreateCategoryAndMoveSelected = viewModel::createCategoryAndMoveSelected,
            onMoveSelectedItems = viewModel::moveSelectedItems,
            onMoveSelectedItemsToEdge = viewModel::moveSelectedItemsToEdge,
            onHideSelectedItems = viewModel::hideSelectedItems,
            onToggleManagementMode = viewModel::toggleManagementMode,
            onExitManagementMode = viewModel::exitManagementMode,
            onSelectAllForCurrentScope = viewModel::selectAllForCurrentScope,
            onInvertSelectionForCurrentScope = viewModel::invertSelectionForCurrentScope,
            onToggleFavoritesForSelected = viewModel::toggleFavoritesForSelected,
            onOpenBatchEngineDialog = viewModel::openBatchEngineDialog,
            onOpenChannelEngineDialog = viewModel::openChannelEngineDialog,
            onOpenCategoryEngineDialog = viewModel::openCategoryEngineDialog,
            onDismissEngineDialogs = viewModel::dismissEngineDialogs,
            onApplyEngineToChannel = viewModel::applyEngineToChannel,
            onApplyEngineToCategory = viewModel::applyEngineToCategory,
            onApplyEngineToSelected = viewModel::applyEngineToSelected,
            onOpenConfirmDeleteDialog = viewModel::openConfirmDeleteDialog,
            onDismissConfirmDeleteDialog = viewModel::dismissConfirmDeleteDialog,
            onConfirmPermanentDeleteSelected = viewModel::confirmPermanentDeleteSelected,
            onOpenBatchSortDialog = viewModel::openBatchSortDialog,
            onDismissBatchSortDialog = viewModel::dismissBatchSortDialog,
            channelHashFor = viewModel::channelHashFor,
        )
        if (showTvBufferDialog) {
            BufferSettingsDialog(
                selectedMode = bufferMode,
                onSelectMode = { mode ->
                    selectBufferMode(mode)
                    showTvBufferDialog = false
                },
                onDismiss = { showTvBufferDialog = false },
            )
        }
    }

    if (showAboutDialog) {
        val loaded = state.playlistState as? PlaylistUiState.Loaded
        val previewEnabled = playbackPrefs.isLivePreviewEnabled()
        val sourceTypeText = when (state.loadedSourceMode) {
            LoginSourceMode.M3U_URL -> context.getString(R.string.tv_about_source_m3u)
            LoginSourceMode.XTREAM -> context.getString(R.string.tv_about_source_xtream)
            null -> context.getString(R.string.tv_about_source_none)
        }
        val bufferText = when (bufferMode) {
            BufferMode.LOW -> context.getString(R.string.player_buffer_low)
            BufferMode.NORMAL -> context.getString(R.string.player_buffer_normal)
            BufferMode.HIGH -> context.getString(R.string.player_buffer_high)
        }
        val mergeText = when (state.channelMergeMode) {
            ChannelMergeMode.OFF -> context.getString(R.string.channel_merge_off_title)
            ChannelMergeMode.AUTO_HIGHEST -> context.getString(R.string.channel_merge_auto_title)
            ChannelMergeMode.MANUAL -> context.getString(R.string.channel_merge_manual_title)
        }
        val languageText = when (state.appLanguage) {
            AppLanguage.SYSTEM -> context.getString(R.string.language_system_default)
            AppLanguage.ENGLISH -> context.getString(R.string.language_english)
            AppLanguage.PERSIAN -> context.getString(R.string.language_persian)
        }
        val snapshot = remember(
            isTvDevice,
            loaded,
            epgState.epgByChannelId.size,
            state.hiddenCategories.size,
            state.hiddenChannels.size,
            useMpv,
            bufferText,
            previewEnabled,
            mergeText,
            languageText,
            sourceTypeText,
        ) {
            DiagnosticSnapshot(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                applicationId = BuildConfig.APPLICATION_ID,
                buildType = BuildConfig.BUILD_TYPE,
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                sdkInt = Build.VERSION.SDK_INT,
                abis = Build.SUPPORTED_ABIS.joinToString(", "),
                deviceMode = context.getString(
                    if (isTvDevice) R.string.tv_about_form_tv else R.string.tv_about_form_handheld
                ),
                sourceType = sourceTypeText,
                channelCount = loaded?.channels?.size ?: 0,
                groupCount = loaded?.groups?.size ?: 0,
                epgChannelCount = epgState.epgByChannelId.size,
                hiddenCategoriesCount = state.hiddenCategories.size,
                hiddenChannelsCount = state.hiddenChannels.size,
                playerEngine = if (useMpv) "mpv" else "ExoPlayer",
                bufferMode = bufferText,
                livePreview = context.getString(
                    if (previewEnabled) R.string.tv_setting_on else R.string.tv_setting_off
                ),
                channelMergeMode = mergeText,
                language = languageText,
            )
        }
        TvAboutDialog(
            snapshot = snapshot,
            onCopyDiagnostics = { report ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("My IPTV Diagnostics", report))
            },
            onDismiss = { showAboutDialog = false },
        )
    }

    if (showTestAllServersDialog) {
        TestAllServersDialog(
            sourceStore = channelSourceStore,
            onDismiss = { showTestAllServersDialog = false },
        )
    }

    if (showAppearanceDialog) {
        TvAppearanceDialog(
            settings = appearanceSettings,
            onUpdateSettings = ::updateAppearance,
            onDismiss = { showAppearanceDialog = false },
        )
    }

    if (showCategoryFilter) {
        CategoryFilterDialog(
            onApply = {
                showCategoryFilter = false
                viewModel.applyCategoryFilter()
            },
            onDismiss = { showCategoryFilter = false },
        )
    }

    if (showPlaybackDialog) {
        TvPlaybackSettingsDialog(
            settings = playbackSettings,
            livePreviewEnabled = livePreviewEnabled,
            onToggleLivePreview = ::toggleLivePreview,
            onUpdateSettings = ::updatePlayback,
            onDismiss = { showPlaybackDialog = false },
        )
    }

    if (showBrightnessDialog) {
        AppBrightnessDialog(
            onDismiss = { showBrightnessDialog = false },
        )
    }

    if (showBackupRestoreDialog) {
        BackupRestoreDialog(
            onRestoreCompleted = { restoredSections, languageChanged ->
                if (BackupSection.APPEARANCE_AND_LANGUAGE in restoredSections) {
                    appearanceSettings = appearancePrefs.load()
                }
                if (BackupSection.PLAYBACK_SETTINGS in restoredSections) {
                    val reloadedPlayback = playbackPrefs.load()
                    playbackSettings = reloadedPlayback
                    useMpv = reloadedPlayback.useMpv
                    bufferMode = reloadedPlayback.bufferMode
                    livePreviewEnabled = playbackPrefs.isLivePreviewEnabled()
                }
                val needsPlaylistReload = BackupSection.PLAYLISTS_CREDENTIALS in restoredSections ||
                    BackupSection.FAVORITES_AND_LAYOUTS in restoredSections
                if (needsPlaylistReload || BackupSection.APPEARANCE_AND_LANGUAGE in restoredSections) {
                    viewModel.reloadAfterBackupRestore(reloadPlaylist = needsPlaylistReload)
                }
                if (BackupSection.EPG_SETTINGS in restoredSections) {
                    epgViewModel.reloadAfterBackupRestore()
                }
                if (BackupSection.VOD_PROGRESS in restoredSections) {
                    vodViewModel.bindAccount(null)
                    vodViewModel.bindAccount(xtreamCredentials)
                }
                if (languageChanged) {
                    showBackupRestoreDialog = false
                    context.findActivityOrNull()?.recreate()
                }
            },
            onDismiss = { showBackupRestoreDialog = false },
        )
    }

    // With the option off, drop the report so enabling it applies from the next start.
    LaunchedEffect(startupReport) {
        if (startupReport != null && !playbackSettings.showStartupTiming) StartupTiming.dismissReport()
    }

    startupReport?.takeIf { playbackSettings.showStartupTiming }?.let { report ->
        var copied by remember(report) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = StartupTiming::dismissReport,
            title = { Text(text = stringResource(R.string.startup_timing_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = report.formatText(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Startup Timing", report.formatText()))
                        copied = true
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (copied) R.string.startup_timing_copied else R.string.startup_timing_copy
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = StartupTiming::dismissReport) {
                    Text(text = stringResource(R.string.startup_timing_close))
                }
            },
        )
    }
    }
    }
}

private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}
