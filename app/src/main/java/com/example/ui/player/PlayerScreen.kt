package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.example.ui.playlist.dpadIconFocusRing
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.ChannelQualityVariant
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.PlaybackErrorKind
import com.example.model.PlaybackStatus
import com.example.model.VideoResizeMode
import com.example.model.activeQualityLabel
import com.example.model.matchesFavorite
import com.example.player.PlayerController
import com.example.ui.playlist.ChannelQualityDialog
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.rememberIsTvDevice
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.ui.tv.LocalBrightnessSettings
import com.example.ui.tv.TvPlayerBottomInfoBar
import com.example.ui.tv.TvPlayerChannelDrawer
import com.example.ui.tv.TvPlayerOptionsDialog
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.player.StreamHealthProbe
import com.example.storage.ChannelSourceStore
import com.example.ui.playlist.ChannelSourcesDialog
import com.example.ui.tv.UndimmedMedia3SubtitleOverlay
import com.example.ui.tv.rememberBrightnessSummary
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channel: Channel,
    canZapChannels: Boolean,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onBack: () -> Unit,
    onUseMpv: () -> Unit,
    onAutoFallback: () -> Unit = {},
    bufferMode: BufferMode = BufferMode.NORMAL,
    onSelectBufferMode: (BufferMode) -> Unit = {},
    epgNowNext: EpgNowNext? = null,
    onOpenMultiView: (() -> Unit)? = null,
    onOpenCatchup: (() -> Unit)? = null,
    onSelectQualityVariant: (ChannelQualityVariant) -> Unit = {},
    channels: List<Channel> = emptyList(),
    epgByChannelId: Map<String, List<EpgProgramme>> = emptyMap(),
    nowEpochMs: Long = 0L,
    favoriteStreamUrls: Set<String> = emptySet(),
    onSelectChannel: ((Channel) -> Unit)? = null,
    onToggleFavorite: ((Channel) -> Unit)? = null,
    onOpenEpgGrid: (() -> Unit)? = null,
    defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    preferredAudioLanguage: String? = null,
    preferredSubtitleLanguage: String? = null,
    decoderFallbackEnabled: Boolean = true,
    autoFailoverEnabled: Boolean = true,
    sourceStore: ChannelSourceStore? = null,
) {
    val context = LocalContext.current
    val effectiveSourceStore = sourceStore ?: remember(context) { ChannelSourceStore(context.applicationContext) }
    val healthProbe = remember { StreamHealthProbe() }
    val storeRevision by effectiveSourceStore.revision.collectAsState()
    val sourceConfig = remember(channel.streamUrl, storeRevision) { effectiveSourceStore.load(channel) }
    val allSources = remember(channel, sourceConfig) {
        StreamSourceDefaults.buildAllSources(channel, sourceConfig)
    }
    val orderedSources = remember(allSources, sourceConfig.lastSuccessfulSourceId) {
        StreamSourceDefaults.buildPlaybackOrder(allSources, sourceConfig.lastSuccessfulSourceId)
    }
    var showServersDialog by remember { mutableStateOf(false) }
    var showManageSourcesDialog by remember { mutableStateOf(false) }
    var testingSourceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeSourceId by remember(channel.id, channel.streamUrl) {
        mutableStateOf(orderedSources.firstOrNull()?.id ?: StreamSourceDefaults.PLAYLIST_DEFAULT_ID)
    }
    var activeStreamUrl by remember(channel.id, channel.streamUrl) {
        mutableStateOf(orderedSources.firstOrNull()?.url ?: channel.streamUrl)
    }
    var switchingBannerText by remember(channel.id, channel.streamUrl) { mutableStateOf<String?>(null) }
    var isProbing by remember(channel.id, channel.streamUrl) { mutableStateOf(false) }
    val playbackGenRef = remember { AtomicInteger(0) }
    val attemptedSourceIds = remember(channel.id, channel.streamUrl) { mutableSetOf<String>() }
    val activeServerSummary = remember(allSources, activeSourceId) {
        if (allSources.size > 1) {
            val idx = allSources.indexOfFirst { it.id == activeSourceId }.coerceAtLeast(0)
            context.getString(R.string.sources_active_short, idx + 1, allSources.size)
        } else {
            null
        }
    }
    val switchTargetText: (StreamSourceEntry) -> String = { entry ->
        val priorityName = context.getString(
            when (entry.priority) {
                StreamSourcePriority.PRIMARY -> R.string.sources_priority_primary
                StreamSourcePriority.BACKUP -> R.string.sources_priority_backup
                StreamSourcePriority.EMERGENCY -> R.string.sources_priority_emergency
            }
        )
        context.getString(R.string.sources_failover_switching, priorityName)
    }
    LaunchedEffect(switchingBannerText) {
        if (switchingBannerText != null) {
            delay(3_200L)
            switchingBannerText = null
        }
    }
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val activity = remember(context) { context.findActivity() }
    val isTvDevice = rememberIsTvDevice()
    val isInPipMode = LocalIsInPipMode.current
    val pipState = LocalPipPlaybackState.current
    val showPipButton = remember(context) { canUsePictureInPicture(context) }

    val controller = remember(context, bufferMode, decoderFallbackEnabled) {
        PlayerController(
            context = context.applicationContext,
            bufferMode = bufferMode,
            decoderFallbackEnabled = decoderFallbackEnabled,
        )
    }
    val playbackStatus by controller.playbackStatus.collectAsState()
    val isMuted by controller.isMuted.collectAsState()
    val videoResolution by controller.videoResolution.collectAsState()

    var resizeMode by remember(defaultResizeMode) { mutableStateOf(defaultResizeMode) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showBrightnessDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showOptionsDialog by remember { mutableStateOf(false) }
    val brightnessSettings = LocalBrightnessSettings.current
    val brightnessSummary = rememberBrightnessSummary(brightnessSettings)
    var sleepSelectedMinutes by remember { mutableIntStateOf(0) }
    var sleepRemainingSeconds by remember { mutableLongStateOf(0L) }
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    val currentChannel by rememberUpdatedState(channel)
    val currentActiveStreamUrl by rememberUpdatedState(activeStreamUrl)
    val currentActiveSourceId by rememberUpdatedState(activeSourceId)
    val currentOrderedSources by rememberUpdatedState(orderedSources)
    val currentPreferredAudio by rememberUpdatedState(preferredAudioLanguage)
    val currentPreferredSubtitle by rememberUpdatedState(preferredSubtitleLanguage)
    val currentAutoFailover by rememberUpdatedState(autoFailoverEnabled)
    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val errorRetryFocusRequester = remember { FocusRequester() }
    var rootIsDirectlyFocused by remember { mutableStateOf(false) }

    fun applyPreferredTrackLanguages(player: androidx.media3.exoplayer.ExoPlayer) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.setPreferredAudioLanguage(currentPreferredAudio)
        builder.setPreferredTextLanguage(currentPreferredSubtitle)
        player.trackSelectionParameters = builder.build()
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val openDrawerKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    val scope = rememberCoroutineScope()
    var okLongPressJob by remember { mutableStateOf<Job?>(null) }
    var okLongPressFired by remember { mutableStateOf(false) }
    val channelNumber = remember(channels, channel.id) {
        val idx = channels.indexOfFirst { it.id == channel.id }
        if (idx >= 0) idx + 1 else null
    }

    DisposableEffect(pipState) {
        pipState.isVideoActive = true
        onDispose {
            okLongPressJob?.cancel()
            pipState.isVideoActive = false
        }
    }

    LaunchedEffect(sleepRemainingSeconds) {
        if (sleepRemainingSeconds > 0L) {
            delay(1_000L)
            val next = sleepRemainingSeconds - 1L
            sleepRemainingSeconds = next
            if (next <= 0L) {
                sleepSelectedMinutes = 0
                controller.pauseForBackground()
            }
        }
    }

    // Keep back gesture / button stepping cleanly one level up on TV, or returning on phone
    BackHandler {
        when {
            showManageSourcesDialog -> { showManageSourcesDialog = false; interactionTick++ }
            showServersDialog -> { showServersDialog = false; interactionTick++ }
            showOptionsDialog -> { showOptionsDialog = false; interactionTick++ }
            showBrightnessDialog -> { showBrightnessDialog = false; interactionTick++ }
            showBufferDialog -> { showBufferDialog = false; interactionTick++ }
            showQualityDialog -> { showQualityDialog = false; interactionTick++ }
            showSleepDialog -> { showSleepDialog = false; interactionTick++ }
            showChannelDrawer -> { showChannelDrawer = false; interactionTick++ }
            isTvDevice && controlsVisible && playbackStatus is PlaybackStatus.Playing -> {
                controlsVisible = false
            }
            else -> {
                controller.release()
                onBack()
            }
        }
    }

    // Immersive fullscreen system bars + keep screen on while playing
    DisposableEffect(activity, view) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Lifecycle-aware ExoPlayer creation & release
    DisposableEffect(lifecycleOwner, controller) {
        var releasedOnStop = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (releasedOnStop) {
                        releasedOnStop = false
                        val player = controller.ensurePlayer()
                        applyPreferredTrackLanguages(player)
                        playerViewRef?.player = player
                        controller.prepareAndPlay(currentChannel.copy(streamUrl = currentActiveStreamUrl))
                    }
                }

                Lifecycle.Event.ON_STOP -> {
                    releasedOnStop = true
                    playerViewRef?.player = null
                    controller.release()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            playerViewRef?.player = null
            controller.release()
        }
    }

    // Apply live preferred audio/subtitle language updates on the active ExoPlayer instance.
    LaunchedEffect(controller, preferredAudioLanguage, preferredSubtitleLanguage) {
        controller.exoPlayer?.let(::applyPreferredTrackLanguages)
    }

    // Live stream recovery: record healthy server, fail over across configured sources first,
    // then retry briefly and let mpv try what ExoPlayer cannot play.
    var autoRetries by remember(channel.id) { mutableIntStateOf(0) }
    LaunchedEffect(controller, playbackStatus, isProbing) {
        if (isProbing) return@LaunchedEffect
        val gen = playbackGenRef.get()
        val status = playbackStatus
        if (status is PlaybackStatus.Playing) {
            delay(10_000L)
            if (gen != playbackGenRef.get()) return@LaunchedEffect
            autoRetries = 0
            attemptedSourceIds.clear()
            effectiveSourceStore.recordSuccess(
                channel = currentChannel,
                sourceId = currentActiveSourceId,
                latencyMs = null,
                detectedQuality = videoResolution,
            )
            return@LaunchedEffect
        }
        val error = (status as? PlaybackStatus.Error)?.error
        val failedOrEnded = status is PlaybackStatus.Ended || error != null
        if (!failedOrEnded) return@LaunchedEffect

        if (error != null) {
            effectiveSourceStore.recordFailure(
                channel = currentChannel,
                sourceId = currentActiveSourceId,
                status = StreamSourceHealth.ERROR,
                errorCode = error.httpStatusCode,
            )
        }

        if (!currentAutoFailover) {
            return@LaunchedEffect
        }

        val candidates = currentOrderedSources
        if (candidates.size > 1) {
            attemptedSourceIds.add(currentActiveSourceId)
            var nextCandidate = candidates.firstOrNull { it.id !in attemptedSourceIds }
            if (nextCandidate != null) {
                isProbing = true
                try {
                    while (nextCandidate != null) {
                        if (gen != playbackGenRef.get()) return@LaunchedEffect
                        val probeRes = healthProbe.probe(nextCandidate)
                        if (gen != playbackGenRef.get()) return@LaunchedEffect
                        effectiveSourceStore.recordProbeResult(currentChannel, probeRes)
                        if (probeRes.status == StreamSourceHealth.ONLINE || probeRes.status == StreamSourceHealth.SLOW) {
                            break
                        }
                        attemptedSourceIds.add(nextCandidate.id)
                        nextCandidate = candidates.firstOrNull { it.id !in attemptedSourceIds }
                    }
                } finally {
                    if (gen == playbackGenRef.get()) isProbing = false
                }
                if (gen != playbackGenRef.get()) return@LaunchedEffect
                val chosen = nextCandidate
                if (chosen != null) {
                    activeSourceId = chosen.id
                    activeStreamUrl = chosen.url
                    autoRetries = 0
                    switchingBannerText = switchTargetText(chosen)
                    controller.prepareAndPlay(currentChannel.copy(streamUrl = chosen.url))
                    return@LaunchedEffect
                }
            }
        }

        // Bad addresses and HTTP refusals would fail the same way in either engine.
        if (error != null && (error.kind == PlaybackErrorKind.INVALID_URL || error.httpStatusCode != null)) {
            return@LaunchedEffect
        }
        val connectionLost = status is PlaybackStatus.Ended ||
            error?.kind == PlaybackErrorKind.NETWORK || error?.kind == PlaybackErrorKind.TIMEOUT
        if (connectionLost && autoRetries < 2) {
            delay(3_000L)
            if (gen != playbackGenRef.get()) return@LaunchedEffect
            autoRetries++
            controller.retry()
        } else if (error != null) {
            delay(1_000L)
            if (gen != playbackGenRef.get()) return@LaunchedEffect
            onAutoFallback()
        }
    }

    // Prepare selected channel whenever the user taps/zaps to a new channel or switches quality
    LaunchedEffect(channel.id, channel.streamUrl) {
        val gen = playbackGenRef.incrementAndGet()
        controlsVisible = true
        interactionTick++
        switchingBannerText = null
        testingSourceIds = emptySet()
        showQualityDialog = false
        showServersDialog = false
        showManageSourcesDialog = false
        autoRetries = 0
        attemptedSourceIds.clear()
        controller.stopForSwitch()

        val candidates = effectiveSourceStore.getPlaybackOrder(channel)
        val chosen = if (candidates.size > 1) {
            isProbing = true
            try {
                var healthy: StreamSourceEntry? = null
                for (candidate in candidates) {
                    if (gen != playbackGenRef.get()) return@LaunchedEffect
                    val res = healthProbe.probe(candidate)
                    if (gen != playbackGenRef.get()) return@LaunchedEffect
                    effectiveSourceStore.recordProbeResult(channel, res)
                    if (res.status == StreamSourceHealth.ONLINE || res.status == StreamSourceHealth.SLOW) {
                        healthy = candidate
                        break
                    }
                }
                // Fall back to first priority entry if every probe failed so servers that block GET still play.
                healthy ?: candidates.first()
            } finally {
                if (gen == playbackGenRef.get()) isProbing = false
            }
        } else {
            candidates.firstOrNull()
        }
        if (gen != playbackGenRef.get()) return@LaunchedEffect

        val targetUrl = chosen?.url ?: channel.streamUrl
        if (chosen != null) {
            activeSourceId = chosen.id
            activeStreamUrl = chosen.url
            if (candidates.size > 1 && chosen.id != candidates.first().id) {
                switchingBannerText = switchTargetText(chosen)
            }
        } else {
            activeSourceId = StreamSourceDefaults.PLAYLIST_DEFAULT_ID
            activeStreamUrl = channel.streamUrl
        }
        val player = controller.ensurePlayer()
        applyPreferredTrackLanguages(player)
        playerViewRef?.player = player
        controller.prepareAndPlay(channel.copy(streamUrl = targetUrl))
    }

    // Ensure the player container holds remote focus when controls hide or player opens
    LaunchedEffect(
        controlsVisible,
        showChannelDrawer,
        showOptionsDialog,
        showServersDialog,
        showManageSourcesDialog,
        playbackStatus is PlaybackStatus.Error,
    ) {
        if (playbackStatus is PlaybackStatus.Error && !showServersDialog && !showManageSourcesDialog) {
            delay(80L)
            runCatching { errorRetryFocusRequester.requestFocus() }
        } else if (!controlsVisible && !showChannelDrawer && !showOptionsDialog && !showServersDialog && !showManageSourcesDialog) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Request initial focus on root so D-pad Up/Down/Ch+/Ch-/OK work immediately
    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    // Auto-hide controls while playing smoothly
    LaunchedEffect(
        controlsVisible,
        showBrightnessDialog,
        showBufferDialog,
        showQualityDialog,
        showSleepDialog,
        showChannelDrawer,
        showOptionsDialog,
        showServersDialog,
        showManageSourcesDialog,
        playbackStatus,
        interactionTick,
    ) {
        if (
            controlsVisible &&
            !showBrightnessDialog &&
            !showBufferDialog &&
            !showQualityDialog &&
            !showSleepDialog &&
            !showChannelDrawer &&
            !showOptionsDialog &&
            !showServersDialog &&
            !showManageSourcesDialog &&
            playbackStatus is PlaybackStatus.Playing
        ) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val errorState = playbackStatus as? PlaybackStatus.Error
    val showOverlay = !isInPipMode && (
        controlsVisible ||
            playbackStatus is PlaybackStatus.Paused ||
            errorState != null ||
            playbackStatus is PlaybackStatus.Ended
        )

    LaunchedEffect(showOptionsDialog) {
        if (!showOptionsDialog) {
            okLongPressJob?.cancel()
            okLongPressJob = null
            okLongPressFired = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onFocusChanged { focusState ->
                rootIsDirectlyFocused = focusState.isFocused
            }
            .onPreviewKeyEvent { keyEvent ->
                if (isTvDevice && controlsVisible && keyEvent.type == KeyEventType.KeyDown) interactionTick++
                val isOkKey = keyEvent.key == Key.DirectionCenter ||
                    keyEvent.key == Key.Enter ||
                    keyEvent.key == Key.NumPadEnter

                if (isTvDevice && isOkKey && !showChannelDrawer && !showOptionsDialog && !showServersDialog && !showManageSourcesDialog && errorState == null &&
                    (!controlsVisible || rootIsDirectlyFocused)
                ) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        val repeat = keyEvent.nativeKeyEvent.repeatCount
                        if (repeat == 0) {
                            okLongPressFired = false
                            okLongPressJob?.cancel()
                            okLongPressJob = scope.launch {
                                delay(550L)
                                okLongPressFired = true
                                okLongPressJob = null
                                showOptionsDialog = true
                                interactionTick++
                            }
                        } else if (!okLongPressFired) {
                            okLongPressJob?.cancel()
                            okLongPressJob = null
                            okLongPressFired = true
                            showOptionsDialog = true
                            interactionTick++
                        }
                        return@onPreviewKeyEvent true
                    } else if (keyEvent.type == KeyEventType.KeyUp) {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        if (!okLongPressFired) {
                            controlsVisible = true
                            interactionTick++
                            scope.launch {
                                delay(60L)
                                runCatching { playPauseFocusRequester.requestFocus() }
                            }
                        }
                        okLongPressFired = false
                        return@onPreviewKeyEvent true
                    }
                }

                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                when (keyEvent.key) {
                    Key.MediaPlayPause -> if (errorState == null) {
                        controller.togglePlayPause(); controlsVisible = true; interactionTick++; true
                    } else false

                    Key.MediaPlay -> if (errorState == null) {
                        controller.setPaused(false); controlsVisible = true; interactionTick++; true
                    } else false

                    Key.MediaPause -> if (errorState == null) {
                        controller.setPaused(true); controlsVisible = true; interactionTick++; true
                    } else false

                    Key.MediaNext, Key.ChannelUp -> if (canZapChannels && !showChannelDrawer) {
                        controlsVisible = true; interactionTick++; onNextChannel(); true
                    } else false

                    Key.MediaPrevious, Key.ChannelDown -> if (canZapChannels && !showChannelDrawer) {
                        controlsVisible = true; interactionTick++; onPreviousChannel(); true
                    } else false

                    Key.Menu -> if (isTvDevice && !showChannelDrawer && !showOptionsDialog && !showServersDialog && !showManageSourcesDialog && errorState == null) {
                        showOptionsDialog = true; interactionTick++; true
                    } else false

                    Key.Info -> if (errorState == null) {
                        controlsVisible = true; interactionTick++; true
                    } else false

                    Key.DirectionUp -> if (canZapChannels && !showChannelDrawer && errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                        controlsVisible = true; interactionTick++; onPreviousChannel(); true
                    } else false

                    Key.DirectionDown -> if (canZapChannels && !showChannelDrawer && errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                        controlsVisible = true; interactionTick++; onNextChannel(); true
                    } else false

                    openDrawerKey -> if (
                        isTvDevice &&
                        !showChannelDrawer &&
                        channels.isNotEmpty() &&
                        onSelectChannel != null &&
                        errorState == null &&
                        (!controlsVisible || rootIsDirectlyFocused)
                    ) {
                        showChannelDrawer = true
                        controlsVisible = false
                        interactionTick++
                        true
                    } else if (errorState == null && controlsVisible && rootIsDirectlyFocused) {
                        interactionTick++; runCatching { playPauseFocusRequester.requestFocus() }; true
                    } else false

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                        controlsVisible = true; interactionTick++; true
                    } else false

                    Key.DirectionLeft, Key.DirectionRight -> if (errorState == null && controlsVisible && rootIsDirectlyFocused) {
                        interactionTick++; runCatching { playPauseFocusRequester.requestFocus() }; true
                    } else false

                    else -> false
                }
            }
            .focusable()
            .playerTouchGestures(
                enabled = !isTvDevice && !isInPipMode && errorState == null,
                activity = activity,
                onGestureHudChange = { gestureHud = it },
                onSeekBySeconds = null,
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) {
                if (!isInPipMode) {
                    controlsVisible = !controlsVisible
                    interactionTick++
                }
            },
    ) {
        // Media3 Video Surface (applies 16:9 letterbox/stretch box when RATIO_16_9 is selected)
        AndroidView(
            modifier = Modifier
                .then(
                    if (resizeMode == VideoResizeMode.RATIO_16_9) {
                        Modifier.aspectRatio(16f / 9f).align(Alignment.Center)
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
                .testTag("media3_player_view"),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    player = controller.ensurePlayer()
                    this.resizeMode = resizeMode.toMedia3ResizeMode()
                    playerViewRef = this
                }
            },
            update = { playerView ->
                playerViewRef = playerView
                val expectedPlayer = controller.exoPlayer
                if (playerView.player !== expectedPlayer) {
                    playerView.player = expectedPlayer
                }
                val targetResize = resizeMode.toMedia3ResizeMode()
                if (playerView.resizeMode != targetResize) {
                    playerView.resizeMode = targetResize
                }
                val targetSubtitleVis = if (brightnessSettings.isDimmed) {
                    android.view.View.INVISIBLE
                } else {
                    android.view.View.VISIBLE
                }
                playerView.subtitleView?.let { subView ->
                    if (subView.visibility != targetSubtitleVis) {
                        subView.visibility = targetSubtitleVis
                    }
                }
            },
        )

        AppBrightnessDimmerOverlay(settings = brightnessSettings)

        UndimmedMedia3SubtitleOverlay(
            player = controller.exoPlayer,
            settings = brightnessSettings,
        )

        // Gesture Brightness / Volume HUD
        GestureHudOverlay(
            hudState = gestureHud,
            modifier = Modifier.align(Alignment.Center),
        )

        // Buffering Indicator
        AnimatedVisibility(
            visible = playbackStatus is PlaybackStatus.Buffering && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.player_buffering),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        switchingBannerText?.let { bannerText ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 18.dp)
                    .testTag("exo_failover_banner"),
                shape = RoundedCornerShape(8.dp),
                color = Color(0xD90F172A),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = bannerText,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        // Playback Error Overlay
        if (errorState != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.8f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                androidx.compose.material3.Button(
                    onClick = onUseMpv,
                    modifier = Modifier.padding(bottom = 8.dp).dpadIconFocusRing(),
                ) {
                    Text(text = stringResource(R.string.player_use_mpv))
                }
                PlayerErrorCard(
                    channel = channel,
                    error = errorState.error,
                    retryFocusRequester = errorRetryFocusRequester,
                    onRetry = {
                        interactionTick++
                        autoRetries = 0
                        attemptedSourceIds.clear()
                        controller.retry()
                    },
                    onBack = {
                        controller.release()
                        onBack()
                    },
                )
                }
            }
        }

        // Interactive Controls Overlay (TV uses flat bottom info bar; Phone stays untouched)
        if (isTvDevice) {
            AnimatedVisibility(
                visible = showOverlay && !showChannelDrawer && errorState == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                TvPlayerBottomInfoBar(
                    channel = channel,
                    channelNumber = channelNumber,
                    epgNowNext = epgNowNext,
                    isPlaying = playbackStatus is PlaybackStatus.Playing || playbackStatus is PlaybackStatus.Buffering,
                    isMuted = isMuted,
                    videoResolution = videoResolution,
                    activeQualityLabel = if (channel.qualityVariants.size >= 2) channel.activeQualityLabel() else null,
                    bufferMode = bufferMode,
                    sleepRemainingSeconds = sleepRemainingSeconds,
                    canOpenChannelList = channels.isNotEmpty() && onSelectChannel != null,
                    primaryFocusRequester = playPauseFocusRequester,
                    onOpenChannelList = {
                        controlsVisible = false
                        showChannelDrawer = true
                        interactionTick++
                    },
                    onOpenEpgGrid = onOpenEpgGrid,
                    onOpenOptions = {
                        showOptionsDialog = true
                        interactionTick++
                    },
                    onOpenQuality = if (channel.qualityVariants.size >= 2) {
                        { showQualityDialog = true; interactionTick++ }
                    } else null,
                    onOpenCatchup = onOpenCatchup,
                    onOpenMultiView = onOpenMultiView,
                    onTogglePlayPause = {
                        interactionTick++
                        controller.togglePlayPause()
                    },
                    onToggleMute = {
                        interactionTick++
                        controller.toggleMute()
                    },
                    activeServerLabel = activeServerSummary,
                    onOpenServers = {
                        showServersDialog = true
                        interactionTick++
                    },
                )
            }

            if (showChannelDrawer && channels.isNotEmpty() && onSelectChannel != null) {
                TvPlayerChannelDrawer(
                    channels = channels,
                    currentChannelId = channel.id,
                    epgByChannelId = epgByChannelId,
                    favoriteStreamUrls = favoriteStreamUrls,
                    nowEpochMs = nowEpochMs,
                    onSelectChannel = { ch ->
                        showChannelDrawer = false
                        controlsVisible = true
                        interactionTick++
                        onSelectChannel(ch)
                    },
                    onDismiss = {
                        showChannelDrawer = false
                        interactionTick++
                    },
                )
            }

            if (showOptionsDialog) {
                val isFav = channel.matchesFavorite(favoriteStreamUrls)
                TvPlayerOptionsDialog(
                    channelName = displayChannelName(channel),
                    isFavorite = isFav,
                    onToggleFavorite = onToggleFavorite?.let { cb -> { cb(channel) } },
                    activeQualityLabel = if (channel.qualityVariants.size >= 2) channel.activeQualityLabel() else null,
                    onOpenQuality = if (channel.qualityVariants.size >= 2) {
                        { showQualityDialog = true; interactionTick++ }
                    } else null,
                    onOpenEpgGrid = onOpenEpgGrid,
                    onOpenCatchup = onOpenCatchup,
                    onOpenMultiView = onOpenMultiView,
                    bufferMode = bufferMode,
                    onOpenBuffer = { showBufferDialog = true; interactionTick++ },
                    sleepRemainingSeconds = sleepRemainingSeconds,
                    onOpenSleep = { showSleepDialog = true; interactionTick++ },
                    brightnessValueLabel = brightnessSummary,
                    onOpenBrightness = { showBrightnessDialog = true; interactionTick++ },
                    resizeMode = resizeMode,
                    onCycleResizeMode = {
                        resizeMode = resizeMode.next()
                        interactionTick++
                    },
                    isMuted = isMuted,
                    onToggleMute = {
                        controller.toggleMute()
                        interactionTick++
                    },
                    switchEngineLabel = stringResource(R.string.player_use_mpv),
                    onSwitchEngine = onUseMpv,
                    showPipButton = showPipButton,
                    onEnterPip = { enterPlayerPip(activity) },
                    activeServerLabel = activeServerSummary,
                    onOpenServers = {
                        showServersDialog = true
                        interactionTick++
                    },
                    onDismiss = {
                        showOptionsDialog = false
                        interactionTick++
                    },
                )
            }
        } else {
            AnimatedVisibility(
                visible = showOverlay && errorState == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                PlayerControlsOverlay(
                    channel = channel,
                    onUseMpv = onUseMpv,
                    bufferMode = bufferMode,
                    onOpenBufferDialog = {
                        interactionTick++
                        showBufferDialog = true
                    },
                    onOpenBrightnessDialog = {
                        interactionTick++
                        showBrightnessDialog = true
                    },
                    sleepRemainingSeconds = sleepRemainingSeconds,
                    onOpenSleepTimer = {
                        interactionTick++
                        showSleepDialog = true
                    },
                    showPipButton = showPipButton,
                    onEnterPip = { enterPlayerPip(activity) },
                    onOpenMultiView = onOpenMultiView,
                    onOpenCatchup = onOpenCatchup,
                    activeQualityLabel = if (channel.qualityVariants.size >= 2) channel.activeQualityLabel() else null,
                    onOpenQualityDialog = if (channel.qualityVariants.size >= 2) {
                        {
                            interactionTick++
                            showQualityDialog = true
                        }
                    } else {
                        null
                    },
                    epgNowNext = epgNowNext,
                    playbackStatus = playbackStatus,
                    isMuted = isMuted,
                    videoResolution = videoResolution,
                    resizeMode = resizeMode,
                    isTvDevice = isTvDevice,
                    canZapChannels = canZapChannels,
                    playPauseFocusRequester = playPauseFocusRequester,
                    onBack = {
                        controller.release()
                        onBack()
                    },
                    onToggleMute = {
                        interactionTick++
                        controller.toggleMute()
                    },
                    onCycleResizeMode = {
                        interactionTick++
                        resizeMode = resizeMode.next()
                    },
                    onToggleOrientation = {
                        interactionTick++
                        activity?.requestedOrientation = if (isLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                    },
                    onPreviousChannel = {
                        interactionTick++
                        onPreviousChannel()
                    },
                    onTogglePlayPause = {
                        interactionTick++
                        controller.togglePlayPause()
                    },
                    onNextChannel = {
                        interactionTick++
                        onNextChannel()
                    },
                )
            }
        }

        if (showBufferDialog) {
            BufferSettingsDialog(
                selectedMode = bufferMode,
                onSelectMode = { selected ->
                    showBufferDialog = false
                    interactionTick++
                    onSelectBufferMode(selected)
                },
                onDismiss = {
                    showBufferDialog = false
                    interactionTick++
                },
            )
        }

        if (showQualityDialog && channel.qualityVariants.size >= 2) {
            ChannelQualityDialog(
                channel = channel,
                currentStreamUrl = channel.streamUrl,
                onSelectVariant = { variant ->
                    showQualityDialog = false
                    interactionTick++
                    onSelectQualityVariant(variant)
                },
                onDismiss = {
                    showQualityDialog = false
                    interactionTick++
                },
            )
        }

        if (showSleepDialog) {
            SleepTimerDialog(
                selectedMinutes = sleepSelectedMinutes,
                remainingSeconds = sleepRemainingSeconds,
                onSelectMinutes = { mins ->
                    sleepSelectedMinutes = mins
                    sleepRemainingSeconds = mins * 60L
                    showSleepDialog = false
                    interactionTick++
                },
                onDismiss = {
                    showSleepDialog = false
                    interactionTick++
                },
            )
        }

        if (showBrightnessDialog) {
            AppBrightnessDialog(
                onDismiss = {
                    showBrightnessDialog = false
                    interactionTick++
                },
            )
        }

        if (showServersDialog) {
            ServerPickerDialog(
                channelName = displayChannelName(channel),
                sources = allSources,
                activeSourceId = activeSourceId,
                lastSuccessfulSourceId = sourceConfig.lastSuccessfulSourceId,
                statsBySourceId = sourceConfig.statsBySourceId,
                testingSourceIds = testingSourceIds,
                onSelectSource = { selected ->
                    playbackGenRef.incrementAndGet()
                    isProbing = false
                    attemptedSourceIds.clear()
                    autoRetries = 0
                    showServersDialog = false
                    activeSourceId = selected.id
                    activeStreamUrl = selected.url
                    switchingBannerText = switchTargetText(selected)
                    interactionTick++
                    controller.prepareAndPlay(currentChannel.copy(streamUrl = selected.url))
                },
                onTestAll = {
                    scope.launch {
                        testingSourceIds = allSources.map { it.id }.toSet()
                        try {
                            healthProbe.probeAll(allSources) { result ->
                                effectiveSourceStore.recordProbeResult(channel, result)
                                testingSourceIds = testingSourceIds - result.sourceId
                            }
                        } finally {
                            testingSourceIds = emptySet()
                        }
                    }
                },
                onOpenManage = {
                    showManageSourcesDialog = true
                    interactionTick++
                },
                onDismiss = {
                    showServersDialog = false
                    interactionTick++
                },
            )
        }

        if (showManageSourcesDialog) {
            ChannelSourcesDialog(
                channel = channel,
                sourceStore = effectiveSourceStore,
                probe = healthProbe,
                onDismiss = {
                    showManageSourcesDialog = false
                    interactionTick++
                },
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
