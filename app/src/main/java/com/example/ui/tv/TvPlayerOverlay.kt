package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.parser.ChannelMerger
import com.example.ui.player.bufferModeLabelRes
import com.example.ui.player.formatSleepRemaining
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.formatEpgTime
import com.example.ui.theme.LocalAppearanceSettings

/**
 * Flat, high-contrast bottom info bar for Android TV fullscreen playback.
 * Auto-hides while playing; every control uses solid filled accent focus.
 */
@Composable
fun TvPlayerBottomInfoBar(
    channel: Channel,
    channelNumber: Int?,
    epgNowNext: EpgNowNext?,
    isPlaying: Boolean,
    isMuted: Boolean?,
    videoResolution: String?,
    activeQualityLabel: String?,
    bufferMode: BufferMode,
    sleepRemainingSeconds: Long,
    canOpenChannelList: Boolean,
    primaryFocusRequester: FocusRequester?,
    onOpenChannelList: () -> Unit,
    onOpenEpgGrid: (() -> Unit)?,
    onOpenOptions: () -> Unit,
    onOpenQuality: (() -> Unit)?,
    onOpenCatchup: (() -> Unit)?,
    onOpenMultiView: (() -> Unit)?,
    onTogglePlayPause: () -> Unit,
    onToggleMute: (() -> Unit)?,
    activeServerLabel: String? = null,
    onOpenServers: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearanceSettings.current
    val clockText = remember(appearance.showClock) {
        if (appearance.showClock) formatEpgTime(System.currentTimeMillis()) else null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xE80A0D12))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag("tv_player_bottom_bar"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Channel header + badges + programme details
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (appearance.showChannelLogos) {
                ChannelLogoBox(
                    channelName = displayChannelName(channel),
                    logoUrl = channel.logoUrl,
                    modifier = Modifier.size(52.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (appearance.showChannelNumbers && channelNumber != null && channelNumber > 0) {
                        Text(
                            text = channelNumber.toString(),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = displayChannelName(channel),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Content,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // LIVE indicator
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1E293B))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444)),
                        )
                        Text(
                            text = stringResource(R.string.live_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                    if (!activeQualityLabel.isNullOrBlank()) {
                        val label = if (activeQualityLabel == ChannelMerger.STANDARD_QUALITY_LABEL) {
                            stringResource(R.string.quality_standard_label)
                        } else {
                            activeQualityLabel
                        }
                        TvInfoPill(text = label, highlighted = true)
                    }
                    if (!videoResolution.isNullOrBlank()) {
                        TvInfoPill(text = videoResolution, highlighted = false)
                    }
                    TvInfoPill(
                        text = stringResource(bufferModeLabelRes(bufferMode)),
                        highlighted = false,
                    )
                    if (sleepRemainingSeconds > 0L) {
                        TvInfoPill(
                            text = formatSleepRemaining(sleepRemainingSeconds),
                            highlighted = true,
                        )
                    }
                    if (clockText != null) {
                        Spacer(modifier = Modifier.weight(1f))
                        TvInfoPill(text = clockText, highlighted = false)
                    }
                }

                val currentProg = epgNowNext?.current
                val nextProg = epgNowNext?.next
                if (currentProg != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "${formatEpgTime(currentProg.startMs)}–${formatEpgTime(currentProg.stopMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = currentProg.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                textDirection = TextDirection.Content,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (nextProg != null) {
                            Text(
                                text = "${stringResource(R.string.epg_next_label)}: ${nextProg.title}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDirection = TextDirection.Content,
                                ),
                                color = Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.65f, fill = false),
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { epgNowNext.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color(0xFF263241),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.tv_epg_no_programme),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                    )
                }
            }
        }

        // Action pills row (all D-pad reachable, solid filled focus)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvPlayerActionPill(
                icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                label = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                onClick = onTogglePlayPause,
                focusRequester = primaryFocusRequester,
                testTag = "tv_player_play_pause_pill",
            )
            if (canOpenChannelList) {
                TvPlayerActionPill(
                    icon = Icons.AutoMirrored.Rounded.List,
                    label = stringResource(R.string.tv_player_channels_label),
                    onClick = onOpenChannelList,
                    testTag = "tv_player_channels_pill",
                )
            }
            if (onOpenEpgGrid != null) {
                TvPlayerActionPill(
                    icon = Icons.Rounded.CalendarViewWeek,
                    label = stringResource(R.string.tv_epg_grid_title),
                    onClick = onOpenEpgGrid,
                    testTag = "tv_player_epg_pill",
                )
            }
            if (onOpenQuality != null && !activeQualityLabel.isNullOrBlank()) {
                TvPlayerActionPill(
                    icon = Icons.Rounded.HighQuality,
                    label = if (activeQualityLabel == ChannelMerger.STANDARD_QUALITY_LABEL) {
                        stringResource(R.string.quality_standard_label)
                    } else {
                        activeQualityLabel
                    },
                    onClick = onOpenQuality,
                    testTag = "tv_player_quality_pill",
                )
            }
            if (onOpenCatchup != null) {
                TvPlayerActionPill(
                    icon = Icons.Rounded.History,
                    label = stringResource(R.string.catchup_title),
                    onClick = onOpenCatchup,
                    testTag = "tv_player_catchup_pill",
                )
            }
            if (onOpenMultiView != null) {
                TvPlayerActionPill(
                    icon = Icons.Rounded.GridView,
                    label = stringResource(R.string.multiview_button_short),
                    onClick = onOpenMultiView,
                    testTag = "tv_player_multiview_pill",
                )
            }
            if (onToggleMute != null && isMuted != null) {
                TvPlayerActionPill(
                    icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    label = stringResource(if (isMuted) R.string.player_unmute else R.string.player_mute),
                    onClick = onToggleMute,
                    testTag = "tv_player_mute_pill",
                )
            }
            if (onOpenServers != null) {
                TvPlayerActionPill(
                    icon = Icons.Rounded.Dns,
                    label = activeServerLabel?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.sources_button_short),
                    onClick = onOpenServers,
                    testTag = "tv_player_servers_pill",
                )
            }
            TvPlayerActionPill(
                icon = Icons.Rounded.MoreHoriz,
                label = stringResource(R.string.tv_player_options_action),
                onClick = onOpenOptions,
                testTag = "tv_player_options_pill",
            )
            Spacer(modifier = Modifier.weight(1f, fill = true))
        }

        Text(
            text = stringResource(R.string.tv_player_bottom_hint),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TvInfoPill(text: String, highlighted: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            textDirection = TextDirection.Ltr,
        ),
        color = if (highlighted) Color.White else Color(0xFFCBD5E1),
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (highlighted) MaterialTheme.colorScheme.primary else Color(0xFF1E293B))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun TvPlayerActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color(0xFF182230)
    val contentColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else Color(0xFFE2E8F0)
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .then(focusMod)
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}
