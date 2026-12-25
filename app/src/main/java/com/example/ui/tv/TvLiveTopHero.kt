package com.example.ui.tv

import android.view.ViewGroup
import androidx.annotation.OptIn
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.example.model.EpgNowNext
import com.example.model.PlaybackStatus
import com.example.model.activeQualityLabel
import com.example.player.PlayerController
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.displayGroupTitle
import com.example.ui.playlist.formatEpgTime
import com.example.ui.theme.LocalAppearanceSettings

/**
 * Top broadcast hero strip for the TiviMate-style TV Live screen:
 * live muted preview video (reusing one PlayerController with LOW buffer) beside
 * high-contrast details of the focused channel and programme.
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
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("tv_live_top_hero"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left/Start: 16:9 Live Video Preview (when enabled)
        if (livePreviewEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black)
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

                    if (playbackStatus is PlaybackStatus.Buffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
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

                    // Compact live + resolution pill overlay
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.error,
                            shape = RoundedCornerShape(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.live_on_air_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onError,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        if (!resolution.isNullOrBlank()) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(3.dp),
                            ) {
                                Text(
                                    text = resolution,
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }

                    // Small mute indicator in bottom-end corner
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }

        // Right/End: Focused channel & programme details
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (channel == null) {
                Text(
                    text = stringResource(R.string.live_preview_select_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (appearance.showChannelLogos) {
                            ChannelLogoBox(
                                channelName = displayChannelName(channel),
                                logoUrl = channel.logoUrl,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        if (appearance.showChannelNumbers && channelNumber != null) {
                            Text(
                                text = "$channelNumber",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = displayChannelName(channel),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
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
                                modifier = Modifier.size(16.dp),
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
                        Text(
                            text = displayGroupTitle(channel.groupTitle),
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (appearance.showClock && nowEpochMs > 0L) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = formatEpgTime(nowEpochMs),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    val currentProg = epgNowNext?.current
                    if (currentProg != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = currentProg.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    textDirection = TextDirection.Content,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${formatEpgTime(currentProg.startMs)}–${formatEpgTime(currentProg.stopMs)}",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }

                        LinearProgressIndicator(
                            progress = { epgNowNext.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(1.5.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )

                        val remainingMin = ((currentProg.stopMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                        val durationMin = ((currentProg.stopMs - currentProg.startMs) / 60_000L).coerceAtLeast(1L)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "${durationMin}m • ${remainingMin}m left",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.tv_live_controls_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.tv_epg_no_programme),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Bottom row of hero: Next programme + compact TV Guide action + remote hint
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val nextProg = epgNowNext?.next
                    if (nextProg != null) {
                        Text(
                            text = "${stringResource(R.string.epg_next_label)}: ${nextProg.title} (${formatEpgTime(nextProg.startMs)})",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.tv_live_controls_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    TvHeroGuideButton(
                        label = stringResource(R.string.tv_epg_grid_title),
                        onClick = onOpenEpgGrid,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHeroGuideButton(
    label: String,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .clip(RoundedCornerShape(4.dp))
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
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
