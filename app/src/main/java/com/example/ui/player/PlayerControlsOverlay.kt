package com.example.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.PlaybackStatus
import com.example.model.VideoResizeMode
import com.example.parser.ChannelMerger
import com.example.ui.playlist.StreamTypeBadge
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.displayGroupTitle
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing

@Composable
internal fun PlayerControlsOverlay(
    channel: Channel,
    playbackStatus: PlaybackStatus,
    isMuted: Boolean,
    videoResolution: String?,
    resizeMode: VideoResizeMode,
    isTvDevice: Boolean,
    canZapChannels: Boolean,
    playPauseFocusRequester: FocusRequester,
    onBack: () -> Unit,
    onToggleMute: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onToggleOrientation: () -> Unit,
    onPreviousChannel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextChannel: () -> Unit,
    onUseMpv: () -> Unit,
    bufferMode: BufferMode = BufferMode.NORMAL,
    onOpenBufferDialog: () -> Unit = {},
    onOpenBrightnessDialog: (() -> Unit)? = null,
    sleepRemainingSeconds: Long = 0L,
    onOpenSleepTimer: () -> Unit = {},
    showPipButton: Boolean = false,
    onEnterPip: () -> Unit = {},
    onOpenMultiView: (() -> Unit)? = null,
    onOpenCatchup: (() -> Unit)? = null,
    activeQualityLabel: String? = null,
    onOpenQualityDialog: (() -> Unit)? = null,
    epgNowNext: EpgNowNext? = null,
) {
    val resizeLabelRes = resizeModeLabelRes(resizeMode)

    Box(modifier = Modifier.fillMaxSize()) {
        // Top Gradient Chrome
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = if (isTvDevice) 24.dp else 8.dp, vertical = if (isTvDevice) 14.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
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
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            if (onOpenQualityDialog != null && activeQualityLabel != null) {
                val badgeText = if (activeQualityLabel == ChannelMerger.STANDARD_QUALITY_LABEL) {
                    stringResource(R.string.quality_standard_label)
                } else {
                    activeQualityLabel
                }
                androidx.compose.material3.TextButton(
                    onClick = onOpenQualityDialog,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_quality_button"),
                ) {
                    Text(
                        text = badgeText,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            androidx.compose.material3.TextButton(
                onClick = onUseMpv,
                modifier = Modifier.dpadIconFocusRing(),
            ) {
                Text(text = "mpv", color = Color.White)
            }

            if (onOpenCatchup != null) {
                IconButton(
                    onClick = onOpenCatchup,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_catchup_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(R.string.catchup_title),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (onOpenMultiView != null) {
                IconButton(
                    onClick = onOpenMultiView,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_multiview_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = stringResource(R.string.multiview_button_cd),
                        tint = Color.White,
                    )
                }
            }

            IconButton(
                onClick = onOpenSleepTimer,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("player_sleep_timer_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = stringResource(R.string.sleep_timer_title),
                    tint = if (sleepRemainingSeconds > 0L) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        Color.White
                    },
                )
            }

            if (showPipButton) {
                IconButton(
                    onClick = onEnterPip,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("player_pip_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.player_pip_cd),
                        tint = Color.White,
                    )
                }
            }

            if (onOpenBrightnessDialog != null) {
                IconButton(
                    onClick = onOpenBrightnessDialog,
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
            }

            IconButton(
                onClick = onOpenBufferDialog,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("player_buffer_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = stringResource(R.string.player_buffer_button_cd),
                    tint = Color.White,
                )
            }

            IconButton(
                onClick = onToggleMute,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("player_mute_button"),
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = stringResource(if (isMuted) R.string.player_unmute else R.string.player_mute),
                    tint = Color.White,
                )
            }

            IconButton(
                onClick = onCycleResizeMode,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("player_resize_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = stringResource(resizeLabelRes),
                    tint = Color.White,
                )
            }

            if (!isTvDevice) {
                IconButton(
                    onClick = onToggleOrientation,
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
                        ZapCircleButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.previous_channel),
                            testTag = "player_prev_button",
                            onClick = onPreviousChannel,
                        )
                    }

                    Surface(
                        onClick = onTogglePlayPause,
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
                                imageVector = if (isPlayingOrBuffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlayingOrBuffering) R.string.player_pause else R.string.player_play
                                ),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }

                    if (canZapChannels) {
                        ZapCircleButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.next_channel),
                            testTag = "player_next_button",
                            onClick = onNextChannel,
                        )
                    }
                }
            }
        }

        // Bottom Bar showing optional EPG now/next card + group title + remote hint on TV + resize mode pill
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = if (isTvDevice) 28.dp else 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (epgNowNext != null && epgNowNext.hasAny) {
                PlayerEpgBar(epg = epgNowNext)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = displayGroupTitle(channel.groupTitle),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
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
                if (sleepRemainingSeconds > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = formatSleepRemaining(sleepRemainingSeconds),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = "${stringResource(R.string.player_buffer_button)}: ${stringResource(bufferModeLabelRes(bufferMode))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = stringResource(resizeLabelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZapCircleButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.52f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
        modifier = Modifier
            .dpadFocusRing(shape = CircleShape, borderWidth = 2.5.dp, scaleOnFocus = 1.08f)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}
