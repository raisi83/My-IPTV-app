package com.example.ui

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.R
import com.example.data.Channel
import com.example.player.PlaybackError
import com.example.player.PlaybackErrorKind
import com.example.player.PlaybackStatus
import com.example.player.PlayerController
import com.example.player.VideoResizeMode
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channel: Channel,
    canZapChannels: Boolean,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val activity = remember(context) { context.findActivity() }
    val isTvDevice = rememberIsTvDevice()

    val controller = remember(context) { PlayerController(context.applicationContext) }
    val playbackStatus by controller.playbackStatus.collectAsState()
    val isMuted by controller.isMuted.collectAsState()
    val videoResolution by controller.videoResolution.collectAsState()

    var resizeMode by remember { mutableStateOf(VideoResizeMode.FIT) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    val currentChannel by rememberUpdatedState(channel)
    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val errorRetryFocusRequester = remember { FocusRequester() }
    var rootIsDirectlyFocused by remember { mutableStateOf(false) }

    // Keep back gesture / button cleanly releasing the player and returning to the list
    BackHandler {
        controller.release()
        onBack()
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
                        playerViewRef?.player = player
                        controller.prepareAndPlay(currentChannel)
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

    // Prepare selected channel whenever the user taps/zaps to a new channel
    LaunchedEffect(channel.id) {
        controlsVisible = true
        interactionTick++
        val player = controller.ensurePlayer()
        playerViewRef?.player = player
        controller.prepareAndPlay(channel)
    }

    // Ensure the player container holds remote focus when controls hide or player opens
    LaunchedEffect(controlsVisible, playbackStatus is PlaybackStatus.Error) {
        if (playbackStatus is PlaybackStatus.Error) {
            delay(80L)
            runCatching { errorRetryFocusRequester.requestFocus() }
        } else if (!controlsVisible) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Request initial focus on root so D-pad Up/Down/Ch+/Ch-/OK work immediately
    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    // Auto-hide controls while playing smoothly
    LaunchedEffect(controlsVisible, playbackStatus, interactionTick) {
        if (controlsVisible && playbackStatus is PlaybackStatus.Playing) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val errorState = playbackStatus as? PlaybackStatus.Error
    val showOverlay = controlsVisible ||
        playbackStatus is PlaybackStatus.Paused ||
        errorState != null ||
        playbackStatus is PlaybackStatus.Ended

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onFocusChanged { focusState ->
                rootIsDirectlyFocused = focusState.isFocused
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                when (keyEvent.key) {
                    Key.ChannelUp -> {
                        if (canZapChannels) {
                            controlsVisible = true
                            interactionTick++
                            onNextChannel()
                            true
                        } else {
                            false
                        }
                    }

                    Key.ChannelDown -> {
                        if (canZapChannels) {
                            controlsVisible = true
                            interactionTick++
                            onPreviousChannel()
                            true
                        } else {
                            false
                        }
                    }

                    Key.DirectionUp -> {
                        if (canZapChannels && errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                            controlsVisible = true
                            interactionTick++
                            onPreviousChannel()
                            true
                        } else {
                            false
                        }
                    }

                    Key.DirectionDown -> {
                        if (canZapChannels && errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                            controlsVisible = true
                            interactionTick++
                            onNextChannel()
                            true
                        } else {
                            false
                        }
                    }

                    Key.DirectionCenter,
                    Key.Enter,
                    Key.NumPadEnter -> {
                        if (errorState == null && (!controlsVisible || rootIsDirectlyFocused)) {
                            controlsVisible = true
                            interactionTick++
                            true
                        } else {
                            false
                        }
                    }

                    Key.DirectionLeft,
                    Key.DirectionRight -> {
                        if (errorState == null && controlsVisible && rootIsDirectlyFocused) {
                            interactionTick++
                            runCatching { playPauseFocusRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }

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
        // Media3 Video Surface
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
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
            },
        )

        // Buffering Indicator
        AnimatedVisibility(
            visible = playbackStatus is PlaybackStatus.Buffering,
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

        // Playback Error Overlay
        if (errorState != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.8f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                PlayerErrorCard(
                    channel = channel,
                    error = errorState.error,
                    retryFocusRequester = errorRetryFocusRequester,
                    onRetry = {
                        interactionTick++
                        controller.retry()
                    },
                    onBack = {
                        controller.release()
                        onBack()
                    },
                )
            }
        }

        // Interactive Controls Overlay
        AnimatedVisibility(
            visible = showOverlay && errorState == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Gradient Chrome
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.82f),
                                    Color.Transparent,
                                )
                            )
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = if (isTvDevice) 24.dp else 8.dp, vertical = if (isTvDevice) 14.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            controller.release()
                            onBack()
                        },
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("player_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.player_back),
                            tint = Color.White,
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayChannelName(channel),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Content,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (playbackStatus is PlaybackStatus.Playing || playbackStatus is PlaybackStatus.Buffering) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error),
                                    )
                                    Text(
                                        text = stringResource(R.string.live_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }
                            StreamTypeBadge(streamType = channel.streamType)
                            videoResolution?.let { res ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = res,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            textDirection = TextDirection.Ltr,
                                        ),
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            controller.toggleMute()
                        },
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("player_mute_button"),
                    ) {
                        Icon(
                            imageVector = if (isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = stringResource(
                                if (isMuted) R.string.player_unmute else R.string.player_mute
                            ),
                            tint = Color.White,
                        )
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            resizeMode = resizeMode.next()
                        },
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("player_resize_button"),
                    ) {
                        val cdRes = when (resizeMode) {
                            VideoResizeMode.FIT -> R.string.player_resize_fit
                            VideoResizeMode.ZOOM -> R.string.player_resize_zoom
                            VideoResizeMode.FILL -> R.string.player_resize_stretch
                        }
                        Icon(
                            imageVector = Icons.Rounded.AspectRatio,
                            contentDescription = stringResource(cdRes),
                            tint = Color.White,
                        )
                    }

                    if (!isTvDevice) {
                        IconButton(
                            onClick = {
                                interactionTick++
                                activity?.requestedOrientation = if (isLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            },
                            modifier = Modifier
                                .dpadIconFocusRing()
                                .testTag("player_rotate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ScreenRotation,
                                contentDescription = stringResource(R.string.player_rotate_screen),
                                tint = Color.White,
                            )
                        }
                    }
                }

                // Center Playback Controls (kept LTR so Prev/Next match media remotes in all languages)
                if (playbackStatus !is PlaybackStatus.Buffering) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            if (canZapChannels) {
                                Surface(
                                    onClick = {
                                        interactionTick++
                                        onPreviousChannel()
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.52f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier
                                        .dpadFocusRing(shape = CircleShape, borderWidth = 2.5.dp, scaleOnFocus = 1.08f)
                                        .testTag("player_prev_button"),
                                ) {
                                    Box(
                                        modifier = Modifier.size(52.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipPrevious,
                                            contentDescription = stringResource(R.string.previous_channel),
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = {
                                    interactionTick++
                                    controller.togglePlayPause()
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .focusRequester(playPauseFocusRequester)
                                    .dpadFocusRing(
                                        shape = CircleShape,
                                        borderWidth = 3.dp,
                                        scaleOnFocus = 1.08f,
                                        focusedColor = Color.White,
                                    )
                                    .testTag("player_play_pause_button"),
                            ) {
                                Box(
                                    modifier = Modifier.size(68.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val isPlayingOrBuffering = playbackStatus is PlaybackStatus.Playing
                                    Icon(
                                        imageVector = if (isPlayingOrBuffering) {
                                            Icons.Rounded.Pause
                                        } else {
                                            Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = stringResource(
                                            if (isPlayingOrBuffering) R.string.player_pause else R.string.player_play
                                        ),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }

                            if (canZapChannels) {
                                Surface(
                                    onClick = {
                                        interactionTick++
                                        onNextChannel()
                                    },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.52f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier
                                        .dpadFocusRing(shape = CircleShape, borderWidth = 2.5.dp, scaleOnFocus = 1.08f)
                                        .testTag("player_next_button"),
                                ) {
                                    Box(
                                        modifier = Modifier.size(52.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SkipNext,
                                            contentDescription = stringResource(R.string.next_channel),
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Bar showing group title + remote hint on TV + resize mode pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.78f),
                                )
                            )
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = if (isTvDevice) 28.dp else 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = displayGroupTitle(channel.groupTitle),
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content,
                        ),
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isTvDevice) {
                        Text(
                            text = stringResource(R.string.tv_player_remote_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = when (resizeMode) {
                                VideoResizeMode.FIT -> stringResource(R.string.player_resize_fit)
                                VideoResizeMode.ZOOM -> stringResource(R.string.player_resize_zoom)
                                VideoResizeMode.FILL -> stringResource(R.string.player_resize_stretch)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerErrorCard(
    channel: Channel,
    error: PlaybackError,
    retryFocusRequester: FocusRequester,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val message = when (error.kind) {
        PlaybackErrorKind.NETWORK -> stringResource(R.string.player_error_network)
        PlaybackErrorKind.TIMEOUT -> stringResource(R.string.player_error_timeout)
        PlaybackErrorKind.INVALID_SOURCE -> stringResource(R.string.player_error_source)
        PlaybackErrorKind.CODEC -> stringResource(R.string.player_error_codec)
        PlaybackErrorKind.INVALID_URL -> stringResource(R.string.player_invalid_stream_url)
        PlaybackErrorKind.UNKNOWN -> stringResource(R.string.player_error_unknown)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .testTag("player_error_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }

            Text(
                text = stringResource(R.string.player_error_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = displayChannelName(channel),
                style = MaterialTheme.typography.titleSmall.copy(
                    textDirection = TextDirection.Content,
                ),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            val formattedDetail = when {
                error.httpStatusCode != null -> stringResource(
                    R.string.error_http_status_format,
                    error.httpStatusCode,
                )

                error.detail.isNotBlank() -> error.detail
                else -> ""
            }

            if (formattedDetail.isNotBlank() || !error.errorCodeName.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = buildString {
                            error.errorCodeName?.let {
                                append(it)
                                if (formattedDetail.isNotBlank()) append(" • ")
                            }
                            append(formattedDetail)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDirection = TextDirection.Ltr,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                        .testTag("player_error_back_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(text = stringResource(R.string.player_back), maxLines = 1)
                }
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .focusRequester(retryFocusRequester)
                        .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.03f)
                        .testTag("player_error_retry_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.retry), maxLines = 1)
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
