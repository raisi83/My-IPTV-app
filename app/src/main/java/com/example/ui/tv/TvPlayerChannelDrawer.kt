package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.matchesFavorite
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.theme.LocalAppearanceSettings
import kotlinx.coroutines.delay

/**
 * Start-edge overlay channel list drawer opened with Left (Right in RTL) during fullscreen TV playback.
 */
@Composable
fun TvPlayerChannelDrawer(
    channels: List<Channel>,
    currentChannelId: String,
    epgByChannelId: Map<String, List<EpgProgramme>>,
    favoriteStreamUrls: Set<String>,
    nowEpochMs: Long,
    onSelectChannel: (Channel) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val closeKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
    val listState = rememberLazyListState()
    val currentFocusRequester = remember { FocusRequester() }
    val currentIdx = remember(channels, currentChannelId) {
        channels.indexOfFirst { it.id == currentChannelId }.coerceAtLeast(0)
    }

    LaunchedEffect(currentIdx) {
        if (channels.isNotEmpty()) {
            listState.scrollToItem(currentIdx)
            delay(80L)
            runCatching { currentFocusRequester.requestFocus() }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .testTag("tv_player_channel_drawer"),
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight()
                .background(Color(0xF50E131B))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == closeKey) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D12))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.tv_player_channels_label),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
                Text(
                    text = channels.size.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                itemsIndexed(channels, key = { _, ch -> ch.id }) { idx, channel ->
                    val isPlaying = channel.id == currentChannelId
                    val isFav = channel.matchesFavorite(favoriteStreamUrls)
                    val epg = remember(epgByChannelId, channel.id, nowEpochMs) {
                        EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                    }
                    TvDrawerChannelItem(
                        number = idx + 1,
                        channel = channel,
                        isPlaying = isPlaying,
                        isFavorite = isFav,
                        epg = epg,
                        focusRequester = if (idx == currentIdx) currentFocusRequester else null,
                        onClick = { onSelectChannel(channel) },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    )
                }
            }
        }

        // Scrim tap closes drawer on touch/pointer devices
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(onClick = onDismiss),
        )
    }
}

@Composable
private fun TvDrawerChannelItem(
    number: Int,
    channel: Channel,
    isPlaying: Boolean,
    isFavorite: Boolean,
    epg: EpgNowNext?,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val appearance = LocalAppearanceSettings.current
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        isPlaying -> Color(0xFF1A2535)
        else -> Color.Transparent
    }
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else Color.White
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        Color(0xFF94A3B8)
    }
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .height(IntrinsicSize.Min)
            .then(focusMod)
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (appearance.listDensity.channelRowHeightDp <= 48) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(
                    when {
                        isFocused -> MaterialTheme.colorScheme.onPrimary
                        isPlaying -> MaterialTheme.colorScheme.primary
                        else -> Color.Transparent
                    }
                ),
        )
        if (appearance.showChannelNumbers) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Ltr,
                ),
                color = subColor,
                modifier = Modifier.width(28.dp),
            )
        }
        if (appearance.showChannelLogos) {
            ChannelLogoBox(
                channelName = displayChannelName(channel),
                logoUrl = channel.logoUrl,
                modifier = Modifier.size(appearance.listDensity.logoSizeDp.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayChannelName(channel),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isFocused || isPlaying) FontWeight.Bold else FontWeight.Medium,
                        textDirection = TextDirection.Content,
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            val currentProg = epg?.current
            if (currentProg != null) {
                Text(
                    text = currentProg.title,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { epg.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp)),
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    trackColor = if (isFocused) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
                    } else {
                        Color(0xFF263241)
                    },
                )
            }
        }
    }
}
