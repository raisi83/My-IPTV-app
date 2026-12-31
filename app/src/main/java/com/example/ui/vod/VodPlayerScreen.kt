package com.example.ui.vod

import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.model.BufferMode
import com.example.model.MediaTrackOption
import com.example.model.PlaybackStatus
import com.example.model.VideoResizeMode
import com.example.model.VodPlaybackRequest
import com.example.player.PlayerController
import com.example.ui.player.BufferSettingsDialog
import com.example.ui.player.GestureHudOverlay
import com.example.ui.player.GestureHudState
import com.example.ui.player.LocalIsInPipMode
import com.example.ui.player.LocalPipPlaybackState
import com.example.ui.player.playerTouchGestures
import com.example.ui.playlist.rememberIsTvDevice
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.ui.tv.LocalBrightnessSettings
import com.example.ui.tv.UndimmedMedia3SubtitleOverlay
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun VodPlayerScreen(
    request: VodPlaybackRequest,
    bufferMode: BufferMode,
    onSelectBufferMode: (BufferMode, Long) -> Unit,
    onUseMpv: (Long) -> Unit,
    onSaveProgress: (VodPlaybackRequest, Long, Long, Boolean) -> Unit,
    onPlayNextEpisode: (() -> Unit)?,
    onBack: () -> Unit,
    defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    preferredAudioLanguage: String? = null,
    preferredSubtitleLanguage: String? = null,
    decoderFallbackEnabled: Boolean = true,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember(context, bufferMode, decoderFallbackEnabled) {
        PlayerController(
            context = context.applicationContext,
            bufferMode = bufferMode,
            decoderFallbackEnabled = decoderFallbackEnabled,
        )
    }
    val playbackStatus by controller.playbackStatus.collectAsState()
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(request.startPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showBrightnessDialog by remember { mutableStateOf(false) }
    val brightnessSettings = LocalBrightnessSettings.current
    val isTvDevice = rememberIsTvDevice()
    val isInPipMode = LocalIsInPipMode.current
    val pipState = LocalPipPlaybackState.current
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var audioTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var rootFocused by remember { mutableStateOf(false) }

    DisposableEffect(pipState) {
        pipState.isVideoActive = true
        onDispose { pipState.isVideoActive = false }
    }

    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val currentRequest by rememberUpdatedState(request)
    val currentOnSave by rememberUpdatedState(onSaveProgress)
    val currentPreferredAudio by rememberUpdatedState(preferredAudioLanguage)
    val currentPreferredSubtitle by rememberUpdatedState(preferredSubtitleLanguage)

    fun applyPreferredTrackLanguages(player: ExoPlayer) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.setPreferredAudioLanguage(currentPreferredAudio)
        builder.setPreferredTextLanguage(currentPreferredSubtitle)
        player.trackSelectionParameters = builder.build()
    }

    val releasedForExit = remember(controller) { booleanArrayOf(false) }

    fun saveNow(completed: Boolean = false) {
        if (controller.exoPlayer == null) return
        currentOnSave(
            currentRequest,
            controller.getCurrentPositionMs(),
            controller.getDurationMs(),
            completed,
        )
    }

    fun saveAndReleaseOnce(completed: Boolean = false) {
        if (releasedForExit[0]) return
        releasedForExit[0] = true
        saveNow(completed = completed)
        playerViewRef?.player = null
        controller.release()
    }

    BackHandler {
        when {
            showBrightnessDialog -> { showBrightnessDialog = false; interactionTick++ }
            showAudioDialog -> { showAudioDialog = false; interactionTick++ }
            showSubtitleDialog -> { showSubtitleDialog = false; interactionTick++ }
            showBufferDialog -> { showBufferDialog = false; interactionTick++ }
            else -> {
                saveAndReleaseOnce()
                onBack()
            }
        }
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val currentStatus by rememberUpdatedState(playbackStatus)
    val currentPosition by rememberUpdatedState(positionMs)

    DisposableEffect(lifecycleOwner, controller) {
        var stopped = false
        var pausedBeforeStop = false
        var endedBeforeStop = false
        var resumePosBeforeStop = 0L
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (stopped && !releasedForExit[0]) {
                    stopped = false
                    if (!endedBeforeStop) {
                        val p = controller.ensurePlayer()
                        applyPreferredTrackLanguages(p)
                        playerViewRef?.player = p
                        controller.prepareAndPlayVod(
                            streamUrl = currentRequest.streamUrl,
                            startPositionMs = resumePosBeforeStop,
                            playWhenReady = !pausedBeforeStop,
                        )
                    }
                }

                Lifecycle.Event.ON_STOP -> if (!releasedForExit[0]) {
                    stopped = true
                    pausedBeforeStop = currentStatus is PlaybackStatus.Paused
                    endedBeforeStop = currentStatus is PlaybackStatus.Ended
                    resumePosBeforeStop = controller.getCurrentPositionMs().takeIf { it > 0L } ?: currentPosition
                    saveNow()
                    playerViewRef?.player = null
                    controller.release()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!stopped) {
                saveAndReleaseOnce()
            } else {
                playerViewRef?.player = null
                controller.release()
            }
        }
    }

    LaunchedEffect(controller, preferredAudioLanguage, preferredSubtitleLanguage) {
        controller.exoPlayer?.let(::applyPreferredTrackLanguages)
    }

    LaunchedEffect(request.contentId, request.contentType) {
        controlsVisible = true
        interactionTick++
        positionMs = request.startPositionMs
        durationMs = 0L
        val p = controller.ensurePlayer()
        applyPreferredTrackLanguages(p)
        playerViewRef?.player = p
        controller.prepareAndPlayVod(request.streamUrl, request.startPositionMs)
    }

    // Poll position/duration for seek bar & save progress periodically using live status
    LaunchedEffect(controller, request.contentId) {
        var tickCount = 0
        var endedSaved = false
        while (true) {
            positionMs = controller.getCurrentPositionMs()
            durationMs = controller.getDurationMs()
            val liveStatus = controller.playbackStatus.value
            if (liveStatus is PlaybackStatus.Ended) {
                if (!endedSaved) {
                    saveNow(completed = true)
                    endedSaved = true
                }
            } else {
                endedSaved = false
                if (tickCount > 0 && tickCount % 10 == 0 && liveStatus is PlaybackStatus.Playing) {
                    saveNow()
                }
            }
            tickCount++
            delay(500L)
        }
    }

    LaunchedEffect(controlsVisible, showAudioDialog, showSubtitleDialog, showBufferDialog, showBrightnessDialog, playbackStatus, interactionTick) {
        if (controlsVisible && !showAudioDialog && !showSubtitleDialog && !showBufferDialog && !showBrightnessDialog &&
            playbackStatus is PlaybackStatus.Playing
        ) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) runCatching { rootFocusRequester.requestFocus() }
    }

    val isEnded = playbackStatus is PlaybackStatus.Ended
    val isError = playbackStatus is PlaybackStatus.Error
    val showOverlay = !isInPipMode && (controlsVisible || playbackStatus is PlaybackStatus.Paused)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || isEnded || isError) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.MediaPlayPause -> {
                        controller.togglePlayPause()
                        if (controller.playbackStatus.value is PlaybackStatus.Paused) saveNow()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaPlay -> {
                        controller.setPaused(false)
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaPause -> {
                        controller.setPaused(true)
                        saveNow()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaRewind -> {
                        controller.seekBy(-10_000L)
                        positionMs = controller.getCurrentPositionMs()
                        saveNow()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaFastForward -> {
                        controller.seekBy(10_000L)
                        positionMs = controller.getCurrentPositionMs()
                        saveNow()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.Info -> {
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (rootFocused && controlsVisible) {
                        controller.togglePlayPause()
                        if (controller.playbackStatus.value is PlaybackStatus.Paused) saveNow()
                        interactionTick++
                        true
                    } else if (!controlsVisible || rootFocused) {
                        controlsVisible = true; interactionTick++
                        runCatching { playPauseFocusRequester.requestFocus() }
                        true
                    } else false

                    Key.DirectionLeft -> if (!controlsVisible || rootFocused) {
                        controller.seekBy(-10_000L)
                        positionMs = controller.getCurrentPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    } else false

                    Key.DirectionRight -> if (!controlsVisible || rootFocused) {
                        controller.seekBy(10_000L)
                        positionMs = controller.getCurrentPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    } else false

                    else -> false
                }
            }
            .focusable()
            .playerTouchGestures(
                enabled = !isTvDevice && !isInPipMode && !isEnded && !isError,
                activity = activity,
                onGestureHudChange = { gestureHud = it },
                onSeekBySeconds = { deltaSec ->
                    controller.seekBy(deltaSec * 1000L)
                    positionMs = controller.getCurrentPositionMs()
                    interactionTick++
                },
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
        AndroidView(
            modifier = Modifier
                .then(
                    if (defaultResizeMode == VideoResizeMode.RATIO_16_9) {
                        Modifier.aspectRatio(16f / 9f).align(Alignment.Center)
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
                .testTag("vod_media3_view"),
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
                    resizeMode = defaultResizeMode.toMedia3ResizeMode()
                    playerViewRef = this
                }
            },
            update = { view ->
                playerViewRef = view
                val expected = controller.exoPlayer
                if (view.player !== expected) view.player = expected
                val targetResize = defaultResizeMode.toMedia3ResizeMode()
                if (view.resizeMode != targetResize) {
                    view.resizeMode = targetResize
                }
                val targetSubtitleVis = if (brightnessSettings.isDimmed) {
                    android.view.View.INVISIBLE
                } else {
                    android.view.View.VISIBLE
                }
                view.subtitleView?.let { subView ->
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

        GestureHudOverlay(
            hudState = gestureHud,
            modifier = Modifier.align(Alignment.Center),
        )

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
                        color = Color.White,
                    )
                }
            }
        }

        if (isError) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.8f))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_error_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Button(
                    onClick = {
                        val pos = controller.getCurrentPositionMs().takeIf { it > 0L } ?: positionMs
                        saveAndReleaseOnce()
                        onUseMpv(pos)
                    },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(text = stringResource(R.string.player_use_mpv))
                }
                Button(
                    onClick = { controller.retry() },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(text = stringResource(R.string.player_error_retry))
                }
                Button(
                    onClick = {
                        saveAndReleaseOnce()
                        onBack()
                    },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(text = stringResource(R.string.player_back))
                }
            }
        }

        if (isEnded) {
            VodEndedOverlay(
                request = request,
                onPlayNextEpisode = onPlayNextEpisode,
                onReplay = {
                    positionMs = 0L
                    controller.prepareAndPlayVod(request.streamUrl, 0L)
                },
                onBack = {
                    saveAndReleaseOnce(completed = true)
                    onBack()
                },
            )
        }

        AnimatedVisibility(
            visible = showOverlay && !isEnded && !isError,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            VodPlayerControlsOverlay(
                request = request,
                isPlaying = playbackStatus is PlaybackStatus.Playing,
                positionMs = positionMs,
                durationMs = durationMs,
                engineSwitchLabel = stringResource(R.string.engine_badge_mpv),
                playPauseFocusRequester = playPauseFocusRequester,
                onBack = {
                    saveAndReleaseOnce()
                    onBack()
                },
                onTogglePlayPause = {
                    interactionTick++
                    controller.togglePlayPause()
                    if (controller.playbackStatus.value is PlaybackStatus.Paused) saveNow()
                },
                onRewind10s = {
                    interactionTick++
                    controller.seekBy(-10_000L)
                    positionMs = controller.getCurrentPositionMs()
                },
                onForward10s = {
                    interactionTick++
                    controller.seekBy(10_000L)
                    positionMs = controller.getCurrentPositionMs()
                },
                onSeekTo = { target ->
                    interactionTick++
                    controller.seekTo(target)
                    positionMs = target
                },
                onOpenAudioTracks = {
                    interactionTick++
                    audioTracks = controller.getAudioTracks()
                    showAudioDialog = true
                },
                onOpenSubtitleTracks = {
                    interactionTick++
                    subtitleTracks = controller.getSubtitleTracks()
                    showSubtitleDialog = true
                },
                onOpenBufferDialog = {
                    interactionTick++
                    showBufferDialog = true
                },
                onOpenBrightnessDialog = {
                    interactionTick++
                    showBrightnessDialog = true
                },
                onSwitchEngine = {
                    val pos = controller.getCurrentPositionMs().takeIf { it > 0L } ?: positionMs
                    saveAndReleaseOnce()
                    onUseMpv(pos)
                },
                onNextEpisode = if (request.nextEpisode != null && onPlayNextEpisode != null) {
                    {
                        saveAndReleaseOnce(completed = true)
                        onPlayNextEpisode()
                    }
                } else null,
            )
        }

        if (showAudioDialog) {
            TrackSelectionDialog(
                title = stringResource(R.string.vod_audio_tracks),
                tracks = audioTracks,
                includeOffOption = false,
                onSelectTrack = { track ->
                    if (track != null) controller.selectAudioTrack(track)
                    showAudioDialog = false
                    interactionTick++
                },
                onDismiss = { showAudioDialog = false; interactionTick++ },
            )
        }

        if (showSubtitleDialog) {
            TrackSelectionDialog(
                title = stringResource(R.string.vod_subtitle_tracks),
                tracks = subtitleTracks,
                includeOffOption = true,
                onSelectTrack = { track ->
                    controller.selectSubtitleTrack(track)
                    showSubtitleDialog = false
                    interactionTick++
                },
                onDismiss = { showSubtitleDialog = false; interactionTick++ },
            )
        }

        if (showBufferDialog) {
            BufferSettingsDialog(
                selectedMode = bufferMode,
                onSelectMode = { mode ->
                    val pos = controller.getCurrentPositionMs().takeIf { it > 0L } ?: positionMs
                    saveAndReleaseOnce()
                    showBufferDialog = false
                    onSelectBufferMode(mode, pos)
                },
                onDismiss = { showBufferDialog = false; interactionTick++ },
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
    }
}
