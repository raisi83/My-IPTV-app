package com.example.ui.vod

import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.example.R
import com.example.model.BufferMode
import com.example.model.MediaTrackOption
import com.example.model.VideoResizeMode
import com.example.model.VodPlaybackRequest
import com.example.player.MpvController
import com.example.player.MpvStatus
import com.example.ui.player.BufferSettingsDialog
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.AppBrightnessDimmerOverlay
import kotlinx.coroutines.delay

@Composable
fun VodMpvPlayerScreen(
    request: VodPlaybackRequest,
    bufferMode: BufferMode,
    onSelectBufferMode: (BufferMode, Long) -> Unit,
    onUseExoPlayer: (Long) -> Unit,
    onSaveProgress: (VodPlaybackRequest, Long, Long, Boolean) -> Unit,
    onPlayNextEpisode: (() -> Unit)?,
    onBack: () -> Unit,
    defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    preferredAudioLanguage: String? = null,
    preferredSubtitleLanguage: String? = null,
    mpvDeinterlace: Boolean = false,
    mpvHwDecode: Boolean = true,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember(bufferMode) { MpvController(context.applicationContext, bufferMode) }

    LaunchedEffect(controller, defaultResizeMode) {
        controller.setResizeMode(defaultResizeMode)
    }
    LaunchedEffect(controller, preferredAudioLanguage, preferredSubtitleLanguage) {
        controller.setPreferredLanguages(preferredAudioLanguage, preferredSubtitleLanguage)
    }
    LaunchedEffect(controller, mpvDeinterlace) {
        controller.setDeinterlace(mpvDeinterlace)
    }
    LaunchedEffect(controller, mpvHwDecode) {
        controller.setHwDecode(mpvHwDecode)
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(request.startPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showBrightnessDialog by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<MediaTrackOption>>(emptyList()) }
    var rootFocused by remember { mutableStateOf(false) }

    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val currentRequest by rememberUpdatedState(request)
    val currentOnSave by rememberUpdatedState(onSaveProgress)

    fun saveNow(completed: Boolean = false) {
        if (!completed && (controller.status == MpvStatus.ENDED || controller.isResumeSeekPending)) {
            return
        }
        currentOnSave(
            currentRequest,
            controller.getPositionMs(),
            controller.getDurationMs(),
            completed,
        )
    }

    BackHandler {
        when {
            showBrightnessDialog -> { showBrightnessDialog = false; interactionTick++ }
            showAudioDialog -> { showAudioDialog = false; interactionTick++ }
            showSubtitleDialog -> { showSubtitleDialog = false; interactionTick++ }
            showBufferDialog -> { showBufferDialog = false; interactionTick++ }
            else -> {
                saveNow()
                controller.release()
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

    DisposableEffect(controller, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                saveNow()
                if (controller.status != MpvStatus.ENDED) {
                    controller.pause(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            saveNow()
            controller.release()
        }
    }

    LaunchedEffect(request.contentId, request.contentType) {
        controlsVisible = true
        interactionTick++
        positionMs = request.startPositionMs
        durationMs = 0L
        controller.playVod(request.streamUrl, request.startPositionMs)
    }

    LaunchedEffect(controller, request.contentId, controller.status, controller.paused) {
        var tickCount = 0
        while (true) {
            positionMs = controller.getPositionMs()
            durationMs = controller.getDurationMs()
            controller.refreshBufferingState()
            if (controller.status == MpvStatus.ENDED) {
                saveNow(completed = true)
                break
            }
            if (tickCount > 0 && tickCount % 10 == 0 && controller.status == MpvStatus.PLAYING && !controller.paused) {
                saveNow()
            }
            tickCount++
            delay(500L)
        }
    }

    LaunchedEffect(controlsVisible, showAudioDialog, showSubtitleDialog, showBufferDialog, showBrightnessDialog, controller.status, controller.paused, interactionTick) {
        if (controlsVisible && !showAudioDialog && !showSubtitleDialog && !showBufferDialog && !showBrightnessDialog &&
            controller.status == MpvStatus.PLAYING && !controller.paused
        ) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) runCatching { rootFocusRequester.requestFocus() }
    }

    val isEnded = controller.status == MpvStatus.ENDED
    val isError = controller.status == MpvStatus.ERROR
    val showOverlay = controlsVisible || controller.paused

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
                        controller.pause(!controller.paused)
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaPlay -> {
                        controller.pause(false)
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaPause -> {
                        controller.pause(true)
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaRewind -> {
                        controller.seekBy(-10_000L)
                        positionMs = controller.getPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.MediaFastForward -> {
                        controller.seekBy(10_000L)
                        positionMs = controller.getPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.Info -> {
                        controlsVisible = true; interactionTick++
                        true
                    }

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (rootFocused && controlsVisible) {
                        controller.pause(!controller.paused)
                        interactionTick++
                        true
                    } else if (!controlsVisible || rootFocused) {
                        controlsVisible = true; interactionTick++
                        runCatching { playPauseFocusRequester.requestFocus() }
                        true
                    } else false

                    Key.DirectionLeft -> if (!controlsVisible || rootFocused) {
                        controller.seekBy(-10_000L)
                        positionMs = controller.getPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    } else false

                    Key.DirectionRight -> if (!controlsVisible || rootFocused) {
                        controller.seekBy(10_000L)
                        positionMs = controller.getPositionMs()
                        controlsVisible = true; interactionTick++
                        true
                    } else false

                    else -> false
                }
            }
            .focusable()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) {
                controlsVisible = !controlsVisible
                interactionTick++
            },
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("vod_mpv_view"),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    isFocusable = false
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            val frame = holder.surfaceFrame
                            if (frame != null && frame.width() > 0 && frame.height() > 0) {
                                controller.resize(frame.width(), frame.height())
                            }
                            controller.attach(holder.surface)
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            controller.resize(width, height)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            controller.detach()
                        }
                    })
                }
            },
        )

        AppBrightnessDimmerOverlay()

        if (controller.status == MpvStatus.LOADING ||
            (controller.status == MpvStatus.PLAYING && !controller.paused && controller.isBuffering)
        ) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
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
                    onClick = { onUseExoPlayer(controller.getPositionMs()) },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(text = "ExoPlayer")
                }
                Button(
                    onClick = { controller.retry() },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(text = stringResource(R.string.player_error_retry))
                }
                Button(
                    onClick = {
                        saveNow()
                        controller.release()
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
                    controller.playVod(request.streamUrl, 0L)
                },
                onBack = {
                    saveNow(completed = true)
                    controller.release()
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
                isPlaying = controller.status == MpvStatus.PLAYING && !controller.paused,
                positionMs = positionMs,
                durationMs = durationMs,
                engineSwitchLabel = "ExoPlayer",
                playPauseFocusRequester = playPauseFocusRequester,
                onBack = {
                    saveNow()
                    controller.release()
                    onBack()
                },
                onTogglePlayPause = {
                    interactionTick++
                    controller.pause(!controller.paused)
                    if (controller.paused) saveNow()
                },
                onRewind10s = {
                    interactionTick++
                    controller.seekBy(-10_000L)
                    positionMs = controller.getPositionMs()
                },
                onForward10s = {
                    interactionTick++
                    controller.seekBy(10_000L)
                    positionMs = controller.getCurrentPositionMsOrFallback()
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
                    val pos = controller.getPositionMs()
                    saveNow()
                    controller.release()
                    onUseExoPlayer(pos)
                },
                onNextEpisode = if (request.nextEpisode != null && onPlayNextEpisode != null) {
                    {
                        saveNow(completed = true)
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
                    val pos = controller.getPositionMs()
                    saveNow()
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

private fun MpvController.getCurrentPositionMsOrFallback(): Long = getPositionMs()
