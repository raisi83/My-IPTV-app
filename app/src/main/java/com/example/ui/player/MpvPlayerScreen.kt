package com.example.ui.player

import androidx.compose.foundation.layout.Column
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.ChannelQualityVariant
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.activeQualityLabel
import com.example.model.matchesFavorite
import com.example.parser.ChannelMerger
import com.example.player.MpvController
import com.example.player.MpvStatus
import com.example.ui.playlist.ChannelQualityDialog
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.playlist.rememberIsTvDevice
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.ui.tv.TvPlayerBottomInfoBar
import com.example.ui.tv.TvPlayerChannelDrawer
import com.example.ui.tv.TvPlayerOptionsDialog
import com.example.ui.tv.rememberBrightnessSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MpvPlayerScreen(
    channel: Channel,
    canZapChannels: Boolean,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onBack: () -> Unit,
    onUseExoPlayer: () -> Unit,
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
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTvDevice = rememberIsTvDevice()
    val isInPipMode = LocalIsInPipMode.current
    val pipState = LocalPipPlaybackState.current
    val showPipButton = remember(context) { canUsePictureInPicture(context) }
    val controller = remember(bufferMode) { MpvController(context.applicationContext, bufferMode) }
    val rootFocus = remember { FocusRequester() }
    val switchFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showBrightnessDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showOptionsDialog by remember { mutableStateOf(false) }
    val brightnessSummary = rememberBrightnessSummary()
    var sleepSelectedMinutes by remember { mutableIntStateOf(0) }
    var sleepRemainingSeconds by remember { mutableStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }
    val failed = controller.status == MpvStatus.ERROR
    val retryFocus = remember { FocusRequester() }

    // A live stream that drops is retried a few times before the user has to act.
    var autoRetries by remember(channel.streamUrl) { mutableIntStateOf(0) }
    LaunchedEffect(controller, controller.status) {
        if (controller.status == MpvStatus.PLAYING) {
            delay(10_000L)
            autoRetries = 0
        } else if (controller.status == MpvStatus.ERROR && autoRetries < 3) {
            delay(3_000L)
            autoRetries++
            controller.retry()
        }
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
                controller.pause(true)
            }
        }
    }

    fun showControls() {
        controlsVisible = true
        tick++
    }

    BackHandler {
        when {
            showOptionsDialog -> { showOptionsDialog = false; showControls() }
            showBrightnessDialog -> { showBrightnessDialog = false; showControls() }
            showBufferDialog -> { showBufferDialog = false; showControls() }
            showQualityDialog -> { showQualityDialog = false; showControls() }
            showSleepDialog -> { showSleepDialog = false; showControls() }
            showChannelDrawer -> { showChannelDrawer = false; showControls() }
            isTvDevice && controlsVisible && controller.status == MpvStatus.PLAYING && !controller.paused -> {
                controlsVisible = false
            }
            else -> onBack()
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
            if (event == Lifecycle.Event.ON_STOP) controller.pause(true)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }

    LaunchedEffect(channel.id, channel.streamUrl) {
        showControls()
        controller.play(channel.streamUrl)
    }

    LaunchedEffect(
        tick,
        showBrightnessDialog,
        showBufferDialog,
        showQualityDialog,
        showSleepDialog,
        showChannelDrawer,
        showOptionsDialog,
        controller.status,
        controller.paused,
    ) {
        if (
            !showBrightnessDialog &&
            !showBufferDialog &&
            !showQualityDialog &&
            !showSleepDialog &&
            !showChannelDrawer &&
            !showOptionsDialog &&
            controller.status == MpvStatus.PLAYING &&
            !controller.paused
        ) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    val showBar = !isInPipMode && (controlsVisible || failed || controller.paused)

    LaunchedEffect(showBar, showChannelDrawer, showOptionsDialog, failed) {
        delay(80L)
        runCatching {
            when {
                failed -> retryFocus.requestFocus()
                !showBar && !showChannelDrawer && !showOptionsDialog -> rootFocus.requestFocus()
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (isTvDevice && controlsVisible && event.type == KeyEventType.KeyDown) tick++
                val isOkKey = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter

                if (isTvDevice && isOkKey && !showChannelDrawer && !showOptionsDialog && !failed &&
                    (!controlsVisible || rootFocused)
                ) {
                    if (event.type == KeyEventType.KeyDown) {
                        val repeat = event.nativeKeyEvent.repeatCount
                        if (repeat == 0) {
                            okLongPressFired = false
                            okLongPressJob?.cancel()
                            okLongPressJob = scope.launch {
                                delay(550L)
                                okLongPressFired = true
                                showOptionsDialog = true
                                showControls()
                            }
                        } else if (!okLongPressFired) {
                            okLongPressJob?.cancel()
                            okLongPressFired = true
                            showOptionsDialog = true
                            showControls()
                        }
                        return@onPreviewKeyEvent true
                    } else if (event.type == KeyEventType.KeyUp) {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        if (!okLongPressFired) {
                            showControls()
                            scope.launch {
                                delay(60L)
                                runCatching { switchFocus.requestFocus() }
                            }
                        }
                        okLongPressFired = false
                        return@onPreviewKeyEvent true
                    }
                }

                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val zapKey = event.key == Key.ChannelUp || event.key == Key.ChannelDown ||
                    (rootFocused && !showChannelDrawer && (event.key == Key.DirectionUp || event.key == Key.DirectionDown))
                when {
                    zapKey && canZapChannels && !showChannelDrawer -> {
                        if (event.key == Key.ChannelUp || event.key == Key.DirectionDown) {
                            onNextChannel()
                        } else {
                            onPreviousChannel()
                        }
                        showControls()
                        true
                    }

                    isTvDevice && event.key == openDrawerKey && !showChannelDrawer &&
                        channels.isNotEmpty() && onSelectChannel != null && !failed &&
                        (!controlsVisible || rootFocused) -> {
                        showChannelDrawer = true
                        controlsVisible = false
                        tick++
                        true
                    }

                    rootFocused && (event.key == Key.DirectionCenter || event.key == Key.Enter) -> {
                        controller.pause(!controller.paused)
                        showControls()
                        true
                    }

                    rootFocused && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) -> {
                        showControls()
                        runCatching { switchFocus.requestFocus() }
                        true
                    }

                    else -> false
                }
            }
            .focusable()
            .clickable { showControls() },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    isFocusable = false
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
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

        if (controller.status == MpvStatus.LOADING) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (failed) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Button(
                    onClick = { controller.retry() },
                    modifier = Modifier.focusRequester(retryFocus).dpadIconFocusRing(),
                ) {
                    Text(text = "${stringResource(R.string.player_error_title)} • ${stringResource(R.string.retry)}")
                }
                Button(
                    onClick = onUseExoPlayer,
                    modifier = Modifier.padding(top = 8.dp).dpadIconFocusRing(),
                ) {
                    Text(text = "ExoPlayer")
                }
            }
        }

        if (isTvDevice) {
            AnimatedVisibility(
                visible = showBar && !showChannelDrawer && !failed,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                TvPlayerBottomInfoBar(
                    channel = channel,
                    channelNumber = channelNumber,
                    epgNowNext = epgNowNext,
                    isPlaying = !controller.paused && controller.status != MpvStatus.ERROR,
                    isMuted = null,
                    videoResolution = null,
                    activeQualityLabel = if (channel.qualityVariants.size >= 2) channel.activeQualityLabel() else null,
                    bufferMode = bufferMode,
                    sleepRemainingSeconds = sleepRemainingSeconds,
                    canOpenChannelList = channels.isNotEmpty() && onSelectChannel != null,
                    primaryFocusRequester = switchFocus,
                    onOpenChannelList = {
                        controlsVisible = false
                        showChannelDrawer = true
                        tick++
                    },
                    onOpenEpgGrid = onOpenEpgGrid,
                    onOpenOptions = {
                        showOptionsDialog = true
                        showControls()
                    },
                    onOpenQuality = if (channel.qualityVariants.size >= 2) {
                        { showQualityDialog = true; showControls() }
                    } else null,
                    onOpenCatchup = onOpenCatchup,
                    onOpenMultiView = onOpenMultiView,
                    onTogglePlayPause = {
                        controller.pause(!controller.paused)
                        showControls()
                    },
                    onToggleMute = null,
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
                        showControls()
                        onSelectChannel(ch)
                    },
                    onDismiss = {
                        showChannelDrawer = false
                        showControls()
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
                        { showQualityDialog = true; showControls() }
                    } else null,
                    onOpenEpgGrid = onOpenEpgGrid,
                    onOpenCatchup = onOpenCatchup,
                    onOpenMultiView = onOpenMultiView,
                    bufferMode = bufferMode,
                    onOpenBuffer = { showBufferDialog = true; showControls() },
                    sleepRemainingSeconds = sleepRemainingSeconds,
                    onOpenSleep = { showSleepDialog = true; showControls() },
                    brightnessValueLabel = brightnessSummary,
                    onOpenBrightness = { showBrightnessDialog = true; showControls() },
                    resizeMode = null,
                    onCycleResizeMode = null,
                    isMuted = null,
                    onToggleMute = null,
                    switchEngineLabel = stringResource(R.string.player_use_exoplayer),
                    onSwitchEngine = onUseExoPlayer,
                    showPipButton = showPipButton,
                    onEnterPip = { enterPlayerPip(activity) },
                    onDismiss = {
                        showOptionsDialog = false
                        showControls()
                    },
                )
            }
        } else if (showBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.7f))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onBack, modifier = Modifier.dpadIconFocusRing()) {
                    Text(text = stringResource(R.string.player_back))
                }
                Text(
                    text = displayChannelName(channel),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenCatchup != null) {
                    Button(onClick = onOpenCatchup, modifier = Modifier.dpadIconFocusRing()) {
                        Text(text = stringResource(R.string.catchup_title))
                    }
                }
                if (onOpenMultiView != null) {
                    Button(onClick = onOpenMultiView, modifier = Modifier.dpadIconFocusRing()) {
                        Text(text = stringResource(R.string.multiview_button_short))
                    }
                }
                Button(
                    onClick = { showSleepDialog = true; showControls() },
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Text(
                        text = if (sleepRemainingSeconds > 0L) {
                            formatSleepRemaining(sleepRemainingSeconds)
                        } else {
                            stringResource(R.string.sleep_timer_short)
                        }
                    )
                }
                if (showPipButton) {
                    Button(
                        onClick = { enterPlayerPip(activity) },
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
                        Text(text = "PiP")
                    }
                }
                if (channel.qualityVariants.size >= 2) {
                    val activeLabel = channel.activeQualityLabel()
                    val badgeText = if (activeLabel == ChannelMerger.STANDARD_QUALITY_LABEL) {
                        stringResource(R.string.quality_standard_label)
                    } else {
                        activeLabel.orEmpty()
                    }
                    Button(
                        onClick = { showQualityDialog = true; showControls() },
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("player_quality_button"),
                    ) {
                        Text(text = badgeText)
                    }
                }
                IconButton(
                    onClick = { showBrightnessDialog = true; showControls() },
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_brightness_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Brightness6,
                        contentDescription = stringResource(R.string.brightness_dialog_title),
                        tint = Color.White,
                    )
                }
                Button(
                    onClick = { showBufferDialog = true; showControls() },
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_buffer_button"),
                ) {
                    Text(text = stringResource(R.string.player_buffer_button))
                }
                Button(
                    onClick = onUseExoPlayer,
                    modifier = Modifier.focusRequester(switchFocus).dpadIconFocusRing(),
                ) {
                    Text(text = "ExoPlayer")
                }
            }
            if (epgNowNext != null && epgNowNext.hasAny) {
                PlayerEpgBar(
                    epg = epgNowNext,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }

        if (showBufferDialog) {
            BufferSettingsDialog(
                selectedMode = bufferMode,
                onSelectMode = { selected ->
                    showBufferDialog = false
                    showControls()
                    onSelectBufferMode(selected)
                },
                onDismiss = {
                    showBufferDialog = false
                    showControls()
                },
            )
        }

        if (showQualityDialog && channel.qualityVariants.size >= 2) {
            ChannelQualityDialog(
                channel = channel,
                currentStreamUrl = channel.streamUrl,
                onSelectVariant = { variant ->
                    showQualityDialog = false
                    showControls()
                    onSelectQualityVariant(variant)
                },
                onDismiss = {
                    showQualityDialog = false
                    showControls()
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
                    showControls()
                },
                onDismiss = {
                    showSleepDialog = false
                    showControls()
                },
            )
        }

        if (showBrightnessDialog) {
            AppBrightnessDialog(
                onDismiss = {
                    showBrightnessDialog = false
                    showControls()
                },
            )
        }
    }
}
