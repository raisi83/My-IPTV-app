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
import com.example.model.VideoResizeMode
import com.example.model.activeQualityLabel
import com.example.model.matchesFavorite
import com.example.parser.ChannelMerger
import com.example.player.MpvController
import com.example.player.MpvStatus
import com.example.ui.playlist.ChannelQualityDialog
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.playlist.rememberIsTvDevice
import android.os.SystemClock
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.player.FailoverDecision
import com.example.player.FailoverReason
import com.example.player.MultiSourceFailoverManager
import com.example.player.PlaybackHealthSample
import com.example.player.StreamHealthProbe
import com.example.storage.ChannelSourceStore
import com.example.ui.playlist.ChannelSourcesDialog
import com.example.ui.tv.AppBrightnessDialog
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.ui.tv.TvPlayerBottomInfoBar
import com.example.ui.tv.TvPlayerChannelDrawer
import com.example.ui.tv.TvPlayerOptionsDialog
import com.example.ui.tv.rememberBrightnessSummary
import java.util.concurrent.atomic.AtomicInteger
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
    defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    preferredAudioLanguage: String? = null,
    preferredSubtitleLanguage: String? = null,
    mpvDeinterlace: Boolean = false,
    mpvHwDecode: Boolean = true,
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
    val failoverManager = remember(channel.id, channel.streamUrl, bufferMode) {
        MultiSourceFailoverManager(
            initialSources = orderedSources,
            initialActiveSourceId = orderedSources.firstOrNull()?.id,
            bufferMode = bufferMode,
        )
    }
    LaunchedEffect(orderedSources) {
        failoverManager.updateSources(orderedSources)
    }
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTvDevice = rememberIsTvDevice()
    val isInPipMode = LocalIsInPipMode.current
    val pipState = LocalPipPlaybackState.current
    val showPipButton = remember(context) { canUsePictureInPicture(context) }
    val controller = remember(bufferMode) { MpvController(context.applicationContext, bufferMode) }
    val currentAutoFailover by rememberUpdatedState(autoFailoverEnabled)
    var resizeMode by remember(defaultResizeMode) { mutableStateOf(defaultResizeMode) }
    var videoResolution by remember(channel.id, channel.streamUrl) { mutableStateOf<String?>(null) }
    var isProbing by remember(channel.id, channel.streamUrl) { mutableStateOf(false) }
    val playbackGenRef = remember { AtomicInteger(0) }
    val rootFocus = remember { FocusRequester() }
    val switchFocus = remember { FocusRequester() }
    val firstBarFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showBufferDialog by remember { mutableStateOf(false) }
    var showBrightnessDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showOptionsDialog by remember { mutableStateOf(false) }
    var showServersDialog by remember { mutableStateOf(false) }
    var showManageSourcesDialog by remember { mutableStateOf(false) }
    var testingSourceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeSourceId by remember(channel.id, channel.streamUrl) {
        mutableStateOf(orderedSources.firstOrNull()?.id ?: StreamSourceDefaults.PLAYLIST_DEFAULT_ID)
    }
    var switchingBannerText by remember { mutableStateOf<String?>(null) }
    var exhaustedReason by remember(channel.id, channel.streamUrl) { mutableStateOf<FailoverReason?>(null) }
    val brightnessSummary = rememberBrightnessSummary()
    var sleepSelectedMinutes by remember { mutableIntStateOf(0) }
    var sleepRemainingSeconds by remember { mutableStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }
    val failed = exhaustedReason != null || (!isProbing && controller.status == MpvStatus.ERROR && orderedSources.size <= 1 && failoverManager.exhausted)
    val retryFocus = remember { FocusRequester() }
    val activeSourceIndex = remember(allSources, activeSourceId) {
        allSources.indexOfFirst { it.id == activeSourceId }.coerceAtLeast(0)
    }
    val activeServerSummary = remember(allSources.size, activeSourceIndex) {
        if (allSources.size > 1) {
            context.getString(R.string.sources_active_short, activeSourceIndex + 1, allSources.size)
        } else {
            null
        }
    }
    val switchTargetText: (StreamSourceEntry) -> String = { entry ->
        val priorityName = context.getString(
            when (entry.priority) {
                com.example.model.StreamSourcePriority.PRIMARY -> R.string.sources_priority_primary
                com.example.model.StreamSourcePriority.BACKUP -> R.string.sources_priority_backup
                com.example.model.StreamSourcePriority.EMERGENCY -> R.string.sources_priority_emergency
            }
        )
        context.getString(R.string.sources_failover_switching, priorityName)
    }
    val reasonText: (FailoverReason) -> String = { reason ->
        context.getString(
            when (reason) {
                FailoverReason.CONNECTION_ERROR -> R.string.sources_failover_reason_error
                FailoverReason.INITIAL_TIMEOUT -> R.string.sources_failover_reason_timeout
                FailoverReason.ABNORMAL_BUFFERING -> R.string.sources_failover_reason_buffer
                FailoverReason.FRAME_FREEZE -> R.string.sources_failover_reason_freeze
            }
        )
    }

    LaunchedEffect(switchingBannerText) {
        if (switchingBannerText != null) {
            delay(3_200L)
            switchingBannerText = null
        }
    }

    LaunchedEffect(controller, resizeMode) {
        controller.setResizeMode(resizeMode)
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

    val isMultiSource = orderedSources.size > 1
    // Helper to switch directly to a user-selected source, invalidating any in-flight probe/failover.
    suspend fun switchToSource(target: StreamSourceEntry, showBanner: Boolean) {
        playbackGenRef.incrementAndGet()
        isProbing = false
        exhaustedReason = null
        activeSourceId = target.id
        failoverManager.onManualSelect(target.id, SystemClock.elapsedRealtime())
        if (showBanner) switchingBannerText = switchTargetText(target)
        controller.play(target.url)
    }

    // Handles a failover decision emitted by either the immediate ERROR hook or the health monitor loop.
    suspend fun handleDecision(decision: FailoverDecision, gen: Int) {
        if (gen != playbackGenRef.get()) return
        when (decision) {
            FailoverDecision.None -> Unit
            is FailoverDecision.MarkStable -> {
                effectiveSourceStore.recordSuccess(
                    channel = channel,
                    sourceId = decision.source.id,
                    latencyMs = decision.connectLatencyMs,
                    detectedQuality = decision.detectedQuality,
                )
            }
            is FailoverDecision.RetrySame -> {
                effectiveSourceStore.recordFailure(channel, decision.source.id, StreamSourceHealth.ERROR)
                delay(1_200L)
                if (gen != playbackGenRef.get()) return
                controller.play(decision.source.url)
            }
            is FailoverDecision.SwitchTo -> {
                effectiveSourceStore.recordFailure(channel, decision.fromSource.id, StreamSourceHealth.ERROR)
                var candidate: StreamSourceEntry? = decision.toSource
                if (isMultiSource) {
                    isProbing = true
                    try {
                        while (candidate != null) {
                            if (gen != playbackGenRef.get()) return
                            val probeRes = healthProbe.probe(candidate)
                            if (gen != playbackGenRef.get()) return
                            effectiveSourceStore.recordProbeResult(channel, probeRes)
                            if (probeRes.status == StreamSourceHealth.ONLINE || probeRes.status == StreamSourceHealth.SLOW) {
                                break
                            }
                            failoverManager.markSourceUnreachable(candidate.id)
                            candidate = failoverManager.pickNextCandidate()
                        }
                    } finally {
                        if (gen == playbackGenRef.get()) isProbing = false
                    }
                }
                if (gen != playbackGenRef.get()) return
                val finalTarget = candidate
                if (finalTarget != null) {
                    activeSourceId = finalTarget.id
                    switchingBannerText = switchTargetText(finalTarget)
                    controller.play(finalTarget.url)
                } else {
                    exhaustedReason = decision.reason
                }
            }
            is FailoverDecision.Exhausted -> {
                effectiveSourceStore.recordFailure(channel, decision.lastSource.id, StreamSourceHealth.ERROR)
                exhaustedReason = decision.reason
            }
        }
    }

    // Immediate reaction to hard playback errors from libmpv.
    LaunchedEffect(controller, controller.status, isProbing, autoFailoverEnabled) {
        if (!isProbing && controller.status == MpvStatus.ERROR && !controller.paused && exhaustedReason == null) {
            if (!currentAutoFailover) {
                exhaustedReason = FailoverReason.CONNECTION_ERROR
                return@LaunchedEffect
            }
            val gen = playbackGenRef.get()
            val snap = controller.readHealthSnapshot()
            val decision = failoverManager.evaluate(
                PlaybackHealthSample(
                    status = MpvStatus.ERROR,
                    paused = controller.paused,
                    timePosMs = snap.timePosMs,
                    pausedForCache = snap.pausedForCache,
                    videoWidth = snap.videoWidth,
                    videoHeight = snap.videoHeight,
                    timestampMs = SystemClock.elapsedRealtime(),
                )
            )
            handleDecision(decision, gen)
        }
    }

    // Lightweight periodic health monitor: detects frame freeze, initial timeout, and abnormal prolonged buffering.
    LaunchedEffect(controller, channel.id, channel.streamUrl, activeSourceId) {
        while (true) {
            delay(1_500L)
            if (controller.paused || exhaustedReason != null || isProbing || !currentAutoFailover) continue
            val sampleGen = playbackGenRef.get()
            val snap = controller.readHealthSnapshot()
            if (snap.videoWidth > 0 && snap.videoHeight > 0) {
                videoResolution = "${snap.videoWidth}x${snap.videoHeight}"
            }
            val decision = failoverManager.evaluate(
                PlaybackHealthSample(
                    status = controller.status,
                    paused = controller.paused,
                    timePosMs = snap.timePosMs,
                    pausedForCache = snap.pausedForCache,
                    videoWidth = snap.videoWidth,
                    videoHeight = snap.videoHeight,
                    timestampMs = SystemClock.elapsedRealtime(),
                )
            )
            if (decision !is FailoverDecision.None) {
                handleDecision(decision, sampleGen)
            }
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
            showManageSourcesDialog -> { showManageSourcesDialog = false; showControls() }
            showServersDialog -> { showServersDialog = false; showControls() }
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
        var pausedByStop = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> if (!controller.paused) {
                    pausedByStop = true
                    controller.pause(true)
                }
                Lifecycle.Event.ON_START -> if (pausedByStop) {
                    pausedByStop = false
                    controller.pause(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }

    LaunchedEffect(channel.id, channel.streamUrl) {
        val gen = playbackGenRef.incrementAndGet()
        showControls()
        switchingBannerText = null
        testingSourceIds = emptySet()
        showQualityDialog = false
        showServersDialog = false
        showManageSourcesDialog = false
        exhaustedReason = null
        videoResolution = null
        if (controller.currentUrl != null) {
            controller.stopForSwitch()
        }
        val candidates = effectiveSourceStore.getPlaybackOrder(channel)
        failoverManager.updateSources(candidates)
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
                // Fall back to the first priority entry if every probe failed so servers that block GET probes still play.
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
            failoverManager.startCycle(chosen.id, SystemClock.elapsedRealtime())
            if (candidates.size > 1 && chosen.id != candidates.first().id) {
                switchingBannerText = switchTargetText(chosen)
            }
        }
        controller.play(targetUrl)
    }

    LaunchedEffect(
        tick,
        showBrightnessDialog,
        showBufferDialog,
        showQualityDialog,
        showSleepDialog,
        showChannelDrawer,
        showOptionsDialog,
        showServersDialog,
        showManageSourcesDialog,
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
            !showServersDialog &&
            !showManageSourcesDialog &&
            controller.status == MpvStatus.PLAYING &&
            !controller.paused
        ) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    val showBar = !isInPipMode && (controlsVisible || failed || controller.paused)

    LaunchedEffect(showBar, showChannelDrawer, showOptionsDialog, showServersDialog, showManageSourcesDialog, failed) {
        if (!showOptionsDialog) {
            okLongPressJob?.cancel()
            okLongPressJob = null
            okLongPressFired = false
        }
        delay(80L)
        runCatching {
            when {
                failed -> retryFocus.requestFocus()
                !showBar && !showChannelDrawer && !showOptionsDialog && !showServersDialog && !showManageSourcesDialog -> rootFocus.requestFocus()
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

                if (isTvDevice && isOkKey && !showChannelDrawer && !showOptionsDialog && !showServersDialog && !showManageSourcesDialog && !failed &&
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
                                okLongPressJob = null
                                showOptionsDialog = true
                                showControls()
                            }
                        } else if (!okLongPressFired) {
                            okLongPressJob?.cancel()
                            okLongPressJob = null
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
                    event.key == Key.MediaPlayPause && !failed -> {
                        controller.pause(!controller.paused)
                        showControls()
                        true
                    }

                    event.key == Key.MediaPlay && !failed -> {
                        controller.pause(false)
                        showControls()
                        true
                    }

                    event.key == Key.MediaPause && !failed -> {
                        controller.pause(true)
                        showControls()
                        true
                    }

                    event.key == Key.MediaNext && canZapChannels && !showChannelDrawer -> {
                        onNextChannel()
                        showControls()
                        true
                    }

                    event.key == Key.MediaPrevious && canZapChannels && !showChannelDrawer -> {
                        onPreviousChannel()
                        showControls()
                        true
                    }

                    event.key == Key.Menu && isTvDevice && !showChannelDrawer && !showOptionsDialog &&
                        !showServersDialog && !showManageSourcesDialog && !failed -> {
                        showOptionsDialog = true
                        showControls()
                        true
                    }

                    event.key == Key.Info && !failed -> {
                        showControls()
                        true
                    }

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

                    rootFocused && isOkKey -> {
                        controller.pause(!controller.paused)
                        showControls()
                        true
                    }

                    rootFocused && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) -> {
                        val wasVisible = showBar
                        showControls()
                        val targetFocus = if (isTvDevice) switchFocus else firstBarFocus
                        if (wasVisible) {
                            runCatching { targetFocus.requestFocus() }
                        } else {
                            scope.launch {
                                delay(60L)
                                runCatching { targetFocus.requestFocus() }
                            }
                        }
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

        switchingBannerText?.let { bannerText ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 18.dp)
                    .testTag("mpv_failover_banner"),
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

        if (failed) {
            val activeSource = allSources.firstOrNull { it.id == activeSourceId } ?: orderedSources.firstOrNull()
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                exhaustedReason?.let { reason ->
                    Text(
                        text = stringResource(R.string.sources_failover_exhausted, reasonText(reason)),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = {
                        exhaustedReason = null
                        val first = activeSource ?: orderedSources.firstOrNull()
                        if (first != null) {
                            failoverManager.startCycle(first.id, SystemClock.elapsedRealtime())
                            controller.play(first.url)
                        } else {
                            controller.retry()
                        }
                    },
                    modifier = Modifier.focusRequester(retryFocus).dpadIconFocusRing(),
                ) {
                    Text(text = "${stringResource(R.string.player_error_title)} • ${stringResource(R.string.retry)}")
                }
                Button(
                    onClick = { showServersDialog = true; showControls() },
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("mpv_error_servers_button"),
                ) {
                    Text(text = stringResource(R.string.sources_title))
                }
                Button(
                    onClick = onUseExoPlayer,
                    modifier = Modifier.dpadIconFocusRing(),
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
                    isMuted = controller.isMuted,
                    videoResolution = videoResolution,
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
                    onToggleMute = {
                        controller.mute(!controller.isMuted)
                        showControls()
                    },
                    activeServerLabel = activeServerSummary,
                    onOpenServers = {
                        showServersDialog = true
                        showControls()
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
                    resizeMode = resizeMode,
                    onCycleResizeMode = {
                        resizeMode = resizeMode.next()
                        showControls()
                    },
                    isMuted = controller.isMuted,
                    onToggleMute = {
                        controller.mute(!controller.isMuted)
                        showControls()
                    },
                    switchEngineLabel = stringResource(R.string.player_use_exoplayer),
                    onSwitchEngine = onUseExoPlayer,
                    showPipButton = showPipButton,
                    onEnterPip = { enterPlayerPip(activity) },
                    activeServerLabel = activeServerSummary,
                    onOpenServers = {
                        showServersDialog = true
                        showControls()
                    },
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
                Button(
                    onClick = onBack,
                    modifier = Modifier
                        .focusRequester(firstBarFocus)
                        .dpadIconFocusRing(),
                ) {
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
                    onClick = { showServersDialog = true; showControls() },
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_servers_button"),
                ) {
                    Text(text = activeServerSummary ?: stringResource(R.string.sources_button_short))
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
                    modifier = Modifier.dpadIconFocusRing(),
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

        if (showServersDialog) {
            ServerPickerDialog(
                channelName = displayChannelName(channel),
                sources = allSources,
                activeSourceId = activeSourceId,
                lastSuccessfulSourceId = sourceConfig.lastSuccessfulSourceId,
                statsBySourceId = sourceConfig.statsBySourceId,
                testingSourceIds = testingSourceIds,
                onSelectSource = { selected ->
                    showServersDialog = false
                    showControls()
                    scope.launch { switchToSource(selected, showBanner = true) }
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
                    showControls()
                },
                onDismiss = {
                    showServersDialog = false
                    showControls()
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
                    showControls()
                },
            )
        }
    }
}
