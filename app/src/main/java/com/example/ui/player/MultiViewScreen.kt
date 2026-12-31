package com.example.ui.player

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.PlaybackStatus
import com.example.player.PlayerController
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.ChannelSearchField
import com.example.ui.playlist.LiveOnAirPill
import com.example.ui.playlist.displayChannelName
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.ui.playlist.displayGroupTitle
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.playlist.rememberIsTvDevice
import kotlinx.coroutines.delay

/**
 * Multi-View live TV screen allowing 2 to 4 simultaneous live channels.
 * Tapping/OK on any tile directs audio exclusively to that tile; all controllers
 * are released cleanly on ON_STOP and disposal.
 */
@Composable
fun MultiViewScreen(
    allChannels: List<Channel>,
    initialChannel: Channel?,
    onOpenFullscreen: (Channel) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val isTvDevice = rememberIsTvDevice()
    val lifecycleOwner = LocalLifecycleOwner.current

    var paneCount by remember { mutableIntStateOf(if (allChannels.size >= 4) 4 else allChannels.size.coerceIn(2, 4)) }
    var activeAudioIndex by remember { mutableIntStateOf(0) }
    var allMuted by remember { mutableStateOf(false) }
    var pickerSlotIndex by remember { mutableStateOf<Int?>(null) }

    val slotChannels = remember(allChannels) {
        val initial = mutableListOf<Channel?>()
        if (initialChannel != null) initial.add(initialChannel)
        for (ch in allChannels) {
            if (initial.size >= 4) break
            if (initial.none { it?.id == ch.id }) {
                initial.add(ch)
            }
        }
        while (initial.size < 4) initial.add(null)
        mutableStateListOf<Channel?>().apply { addAll(initial) }
    }

    // Create 4 lightweight controllers lazily managed strictly inside this screen
    val controllers = remember(context) {
        List(4) {
            PlayerController(
                context.applicationContext,
                bufferMode = BufferMode.LOW,
                audioFocusFollowsMute = true,
            )
        }
    }

    BackHandler(onBack = onBack)

    DisposableEffect(activity) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isTvDevice) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (!isTvDevice) {
                activity?.requestedOrientation = prevOrientation
            }
        }
    }

    val latestPaneCount by androidx.compose.runtime.rememberUpdatedState(paneCount)
    val latestSlotChannels by androidx.compose.runtime.rememberUpdatedState(slotChannels)
    val latestActiveAudioIndex by androidx.compose.runtime.rememberUpdatedState(activeAudioIndex)
    val latestAllMuted by androidx.compose.runtime.rememberUpdatedState(allMuted)

    DisposableEffect(lifecycleOwner, controllers) {
        var releasedOnStop = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    releasedOnStop = true
                    controllers.forEach { it.release() }
                }
                Lifecycle.Event.ON_START -> {
                    if (releasedOnStop) {
                        releasedOnStop = false
                        val count = latestPaneCount
                        val channels = latestSlotChannels
                        val audioIdx = latestActiveAudioIndex
                        val muted = latestAllMuted
                        for (i in 0 until count) {
                            val ch = channels[i]
                            if (ch != null) {
                                controllers[i].setMuted(muted || i != audioIdx)
                                controllers[i].prepareAndPlay(ch)
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controllers.forEach { it.release() }
        }
    }

    // Keep audio routed exclusively to activeAudioIndex (or muted for all)
    LaunchedEffect(activeAudioIndex, allMuted, paneCount) {
        if (activeAudioIndex >= paneCount) {
            activeAudioIndex = 0
        }
        // Mute the other panes first so only one player asks for audio focus at a time.
        for (i in 0 until 4) {
            if (allMuted || i != activeAudioIndex) controllers[i].setMuted(true)
        }
        if (!allMuted) controllers[activeAudioIndex].setMuted(false)
    }

    // Release hidden slots when reducing paneCount
    LaunchedEffect(paneCount) {
        for (i in paneCount until 4) {
            controllers[i].release()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Compact Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = {
                    controllers.forEach { it.release() }
                    onBack()
                },
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("multiview_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.player_back),
                    tint = Color.White,
                )
            }

            Text(
                text = stringResource(R.string.multiview_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )

            // Screen count chips (2, 3, 4)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(2, 3, 4).forEach { count ->
                    val selected = paneCount == count
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { paneCount = count }
                            .testTag("multiview_count_$count"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = { allMuted = !allMuted },
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("multiview_mute_all_button"),
            ) {
                Icon(
                    imageVector = if (allMuted) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = stringResource(if (allMuted) R.string.player_unmute else R.string.player_mute),
                    tint = if (allMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Responsive Multi-View Grid
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(6.dp),
        ) {
            val isWide = maxWidth >= maxHeight
            when (paneCount) {
                2 -> {
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MultiViewTile(
                                index = 0,
                                channel = slotChannels[0],
                                controller = controllers[0],
                                isAudioActive = !allMuted && activeAudioIndex == 0,
                                onSelectAudio = { activeAudioIndex = 0; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 0 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            MultiViewTile(
                                index = 1,
                                channel = slotChannels[1],
                                controller = controllers[1],
                                isAudioActive = !allMuted && activeAudioIndex == 1,
                                onSelectAudio = { activeAudioIndex = 1; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 1 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MultiViewTile(
                                index = 0,
                                channel = slotChannels[0],
                                controller = controllers[0],
                                isAudioActive = !allMuted && activeAudioIndex == 0,
                                onSelectAudio = { activeAudioIndex = 0; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 0 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                            MultiViewTile(
                                index = 1,
                                channel = slotChannels[1],
                                controller = controllers[1],
                                isAudioActive = !allMuted && activeAudioIndex == 1,
                                onSelectAudio = { activeAudioIndex = 1; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 1 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                }

                3 -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MultiViewTile(
                            index = 0,
                            channel = slotChannels[0],
                            controller = controllers[0],
                            isAudioActive = !allMuted && activeAudioIndex == 0,
                            onSelectAudio = { activeAudioIndex = 0; allMuted = false },
                            onSwapChannel = { pickerSlotIndex = 0 },
                            onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                            modifier = Modifier.weight(1.1f).fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.weight(0.9f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MultiViewTile(
                                index = 1,
                                channel = slotChannels[1],
                                controller = controllers[1],
                                isAudioActive = !allMuted && activeAudioIndex == 1,
                                onSelectAudio = { activeAudioIndex = 1; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 1 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            MultiViewTile(
                                index = 2,
                                channel = slotChannels[2],
                                controller = controllers[2],
                                isAudioActive = !allMuted && activeAudioIndex == 2,
                                onSelectAudio = { activeAudioIndex = 2; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 2 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MultiViewTile(
                                index = 0,
                                channel = slotChannels[0],
                                controller = controllers[0],
                                isAudioActive = !allMuted && activeAudioIndex == 0,
                                onSelectAudio = { activeAudioIndex = 0; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 0 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            MultiViewTile(
                                index = 1,
                                channel = slotChannels[1],
                                controller = controllers[1],
                                isAudioActive = !allMuted && activeAudioIndex == 1,
                                onSelectAudio = { activeAudioIndex = 1; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 1 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MultiViewTile(
                                index = 2,
                                channel = slotChannels[2],
                                controller = controllers[2],
                                isAudioActive = !allMuted && activeAudioIndex == 2,
                                onSelectAudio = { activeAudioIndex = 2; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 2 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            MultiViewTile(
                                index = 3,
                                channel = slotChannels[3],
                                controller = controllers[3],
                                isAudioActive = !allMuted && activeAudioIndex == 3,
                                onSelectAudio = { activeAudioIndex = 3; allMuted = false },
                                onSwapChannel = { pickerSlotIndex = 3 },
                                onFullscreen = { ch -> controllers.forEach { it.release() }; onOpenFullscreen(ch) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }

    pickerSlotIndex?.let { slotIdx ->
        MultiViewChannelPickerDialog(
            channels = allChannels,
            onSelectChannel = { selected ->
                slotChannels[slotIdx] = selected
                pickerSlotIndex = null
            },
            onDismiss = { pickerSlotIndex = null },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiViewTile(
    index: Int,
    channel: Channel?,
    controller: PlayerController,
    isAudioActive: Boolean,
    onSelectAudio: () -> Unit,
    onSwapChannel: () -> Unit,
    onFullscreen: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playbackStatus by controller.playbackStatus.collectAsStateWithLifecycle()
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(channel?.id) {
        if (channel != null) {
            val player = controller.ensurePlayer()
            playerViewRef?.player = player
            controller.prepareAndPlay(channel)
        } else {
            playerViewRef?.player = null
            controller.release()
        }
    }

    Surface(
        modifier = modifier
            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.0f)
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                if (channel != null) onSelectAudio() else onSwapChannel()
            }
            .testTag("multiview_tile_$index"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = if (isAudioActive) 2.dp else 1.dp,
            color = if (isAudioActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (channel != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            keepScreenOn = false
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            player = controller.exoPlayer
                            playerViewRef = this
                        }
                    },
                    update = { view ->
                        playerViewRef = view
                        val active = controller.exoPlayer
                        if (active != null && view.player !== active) {
                            view.player = active
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                AppBrightnessDimmerOverlay()

                // Top audio/status indicator bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        LiveOnAirPill(isPulsing = playbackStatus is PlaybackStatus.Playing)
                        Text(
                            text = displayChannelName(channel),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                textDirection = TextDirection.Content,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isAudioActive) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.multiview_audio_active_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Bottom action strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomEnd)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onSwapChannel,
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = stringResource(R.string.multiview_change_channel_cd),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { onFullscreen(channel) },
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = stringResource(R.string.live_preview_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (playbackStatus is PlaybackStatus.Buffering) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .padding(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (playbackStatus is PlaybackStatus.Error) {
                    IconButton(
                        onClick = { controller.retry() },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                            .dpadIconFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.retry),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.multiview_pick_channel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiViewChannelPickerDialog(
    channels: List<Channel>,
    onSelectChannel: (Channel) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { searchFocus.requestFocus() }
    }
    val filtered = remember(channels, query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) channels.take(120)
        else channels.filter {
            it.name.contains(trimmed, ignoreCase = true) ||
                it.groupTitle.contains(trimmed, ignoreCase = true)
        }.take(120)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 520.dp)
                .heightIn(max = 540.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.multiview_pick_channel),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.dpadIconFocusRing()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                }
                ChannelSearchField(
                    searchQuery = query,
                    onSearchQueryChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocus),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filtered, key = { it.id }) { channel ->
                        val name = displayChannelName(channel)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectChannel(channel) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChannelLogoBox(
                                    channelName = name,
                                    logoUrl = channel.logoUrl,
                                    modifier = Modifier.size(36.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            textDirection = TextDirection.Content,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = displayGroupTitle(channel.groupTitle),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDirection = TextDirection.Content,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
