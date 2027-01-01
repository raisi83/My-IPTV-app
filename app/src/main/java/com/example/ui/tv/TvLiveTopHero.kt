package com.example.ui.tv

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.ui.tv.AppBrightnessDimmerOverlay
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.PlaybackStatus
import com.example.model.activeQualityLabel
import com.example.model.resolveGroupDisplayName
import com.example.player.PlayerController
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.displayGroupTitle
import com.example.ui.playlist.formatEpgTime
import com.example.ui.theme.LocalAppearanceSettings

/**
 * Top broadcast hero strip inspired by the TiviMate-style layout:
 * 16:9 rounded muted live preview on the start side beside a clean bordered info panel
 * showing programme title, time range, slim progress bar, remaining minutes, and TV Guide action.
 */
@OptIn(UnstableApi::class)
@Composable
fun TvLiveTopHero(
    channel: Channel?,
    channelNumber: Int?,
    epgNowNext: EpgNowNext?,
    isFavorite: Boolean,
    livePreviewEnabled: Boolean,
    onWatchFullscreen: (Channel) -> Unit,
    onOpenEpgGrid: () -> Unit,
    nowEpochMs: Long = 0L,
    categoryRenames: Map<String, String> = emptyMap(),
    previewFocusRequester: FocusRequester? = null,
    guideFocusRequester: FocusRequester? = null,
    onNavigateDownStart: (() -> Unit)? = null,
    onNavigateDownEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearanceSettings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val controller = if (livePreviewEnabled) {
        remember(context) {
            PlayerController(context.applicationContext, bufferMode = BufferMode.LOW).apply {
                setMuted(true)
            }
        }
    } else {
        null
    }

    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var releasedOnStop by remember { mutableStateOf(false) }
    val currentChannel by rememberUpdatedState(channel)

    if (controller != null) {
        DisposableEffect(lifecycleOwner, controller) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        val active = currentChannel
                        if (releasedOnStop && active != null) {
                            releasedOnStop = false
                            val player = controller.ensurePlayer()
                            playerViewRef?.player = player
                            controller.prepareAndPlay(active)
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

        LaunchedEffect(channel?.id, channel?.streamUrl) {
            val target = channel
            if (target == null) {
                playerViewRef?.player = null
                controller.release()
            } else if (!releasedOnStop) {
                val player = controller.ensurePlayer()
                playerViewRef?.player = player
                controller.prepareAndPlay(target)
            }
        }
    }

    val playbackStatus = controller?.playbackStatus?.collectAsStateWithLifecycle()?.value
    val isMuted = controller?.isMuted?.collectAsStateWithLifecycle()?.value ?: true
    val resolution = controller?.videoResolution?.collectAsStateWithLifecycle()?.value

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("tv_live_top_hero"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Live Video Preview (rounded 16:9 matching the photo)
        if (livePreviewEnabled) {
            var previewFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f)
                    .then(if (previewFocusRequester != null) Modifier.focusRequester(previewFocusRequester) else Modifier)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && onNavigateDownStart != null) {
                            onNavigateDownStart()
                            true
                        } else {
                            false
                        }
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .border(
                        width = if (previewFocused) 2.5.dp else 0.dp,
                        color = if (previewFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .onFocusChanged { previewFocused = it.isFocused }
                    .clickable(enabled = channel != null) { channel?.let(onWatchFullscreen) }
                    .testTag("live_preview_pane"),
                contentAlignment = Alignment.Center,
            ) {
                if (channel != null && controller != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                keepScreenOn = false
                                isFocusable = false
                                isFocusableInTouchMode = false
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
                            val activePlayer = controller.exoPlayer
                            if (activePlayer != null && view.player !== activePlayer) {
                                view.player = activePlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppBrightnessDimmerOverlay()

                    if (playbackStatus is PlaybackStatus.Buffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (playbackStatus is PlaybackStatus.Error) {
                        Text(
                            text = stringResource(R.string.live_preview_unavailable),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.error,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.live_on_air_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onError,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        if (!resolution.isNullOrBlank()) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = resolution,
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(appearance.scaledIconDp(18).dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(appearance.scaledIconDp(38).dp),
                    )
                }
            }
        }

        // Right/End: Clean programme info card matching the photo
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                if (channel == null) {
                    Text(
                        text = stringResource(R.string.live_preview_select_hint),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val currentProg = epgNowNext?.current
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Top: Programme title (prominent, like the photo) or "No information"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = currentProg?.title ?: stringResource(R.string.tv_epg_no_programme),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Content,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (appearance.showClock && nowEpochMs > 0L) {
                                Text(
                                    text = formatEpgTime(nowEpochMs),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Time range + slim progress bar + remaining minutes (exact photo rhythm)
                        if (currentProg != null) {
                            val remainingMin = ((currentProg.stopMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "${formatEpgTime(currentProg.startMs)} – ${formatEpgTime(currentProg.stopMs)}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                LinearProgressIndicator(
                                    progress = { epgNowNext.progress },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                )
                                Text(
                                    text = "${remainingMin} min",
                                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            // Subtle progress line baseline matching the photo when no EPG info
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = displayGroupTitle(resolveGroupDisplayName(channel.groupTitle, categoryRenames)),
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                )
                            }
                        }
                    }

                    // Bottom metadata row: logo, number, channel name, favorite, next programme / guide button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (appearance.showChannelLogos) {
                            ChannelLogoBox(
                                channelName = displayChannelName(channel),
                                logoUrl = channel.logoUrl,
                                modifier = Modifier.size(appearance.scaledLogoDp().coerceAtMost(36).dp),
                            )
                        }
                        if (appearance.showChannelNumbers && channelNumber != null) {
                            Text(
                                text = "$channelNumber",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = displayChannelName(channel),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                textDirection = TextDirection.Content,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isFavorite) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = stringResource(R.string.favorite_badge_cd),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(appearance.scaledIconDp(16).dp),
                            )
                        }
                        channel.activeQualityLabel()?.takeIf { channel.qualityVariants.size >= 2 }?.let { qLabel ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = qLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TvHeroGuideButton(
                            label = stringResource(R.string.tv_epg_grid_title),
                            iconSize = appearance.scaledIconDp(17).dp,
                            focusRequester = guideFocusRequester,
                            onNavigateDown = onNavigateDownEnd,
                            onClick = onOpenEpgGrid,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvHeroGuideButton(
    label: String,
    iconSize: androidx.compose.ui.unit.Dp,
    focusRequester: FocusRequester? = null,
    onNavigateDown: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && onNavigateDown != null) {
                    onNavigateDown()
                    true
                } else {
                    false
                }
            }
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag("tv_open_epg_grid_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ViewAgenda,
            contentDescription = null,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(iconSize),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
