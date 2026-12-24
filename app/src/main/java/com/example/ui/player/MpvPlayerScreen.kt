package com.example.ui.player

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
import com.example.model.Channel
import com.example.model.ChannelQualityVariant
import com.example.model.EpgNowNext
import com.example.model.activeQualityLabel
import com.example.parser.ChannelMerger
import com.example.player.MpvController
import com.example.player.MpvStatus
import com.example.ui.playlist.ChannelQualityDialog
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.dpadIconFocusRing
import kotlinx.coroutines.delay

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
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isInPipMode = LocalIsInPipMode.current
    val pipState = LocalPipPlaybackState.current
    val showPipButton = remember(context) { canUsePictureInPicture(context) }
    val controller = remember(bufferMode) { MpvController(context.applicationContext, bufferMode) }
    val rootFocus = remember { FocusRequester() }
    val switchFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var sleepSelectedMinutes by remember { mutableIntStateOf(0) }
    var sleepRemainingSeconds by remember { mutableStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }
    val failed = controller.status == MpvStatus.ERROR

    DisposableEffect(pipState) {
        pipState.isVideoActive = true
        onDispose { pipState.isVideoActive = false }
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

    BackHandler(onBack = onBack)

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

    LaunchedEffect(tick, showBufferDialog, showQualityDialog, showSleepDialog, controller.status, controller.paused) {
        if (!showBufferDialog && !showQualityDialog && !showSleepDialog && controller.status == MpvStatus.PLAYING && !controller.paused) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    val showBar = !isInPipMode && (controlsVisible || failed || controller.paused)

    LaunchedEffect(showBar, failed) {
        delay(80L)
        runCatching { if (failed) switchFocus.requestFocus() else if (!showBar) rootFocus.requestFocus() }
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
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val zapKey = event.key == Key.ChannelUp || event.key == Key.ChannelDown ||
                    (rootFocused && (event.key == Key.DirectionUp || event.key == Key.DirectionDown))
                when {
                    zapKey && canZapChannels -> {
                        if (event.key == Key.ChannelUp || event.key == Key.DirectionDown) {
                            onNextChannel()
                        } else {
                            onPreviousChannel()
                        }
                        showControls()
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

        if (controller.status == MpvStatus.LOADING) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (failed) {
            Button(
                onClick = { controller.retry() },
                modifier = Modifier.align(Alignment.Center).dpadIconFocusRing(),
            ) {
                Text(text = "${stringResource(R.string.player_error_title)} • ${stringResource(R.string.retry)}")
            }
        }

        if (showBar) {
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
    }
}
