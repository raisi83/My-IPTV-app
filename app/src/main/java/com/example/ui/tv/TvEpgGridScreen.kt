package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.EpgProgramme
import com.example.model.matchesFavorite
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.formatEpgTime
import com.example.ui.theme.LocalAppearanceSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen Android TV EPG Grid:
 * - Fixed left channel column (number, logo, name)
 * - Horizontally aligned 30-minute timeline header with live NOW indicator
 * - Compact programme blocks with solid filled accent focus and full D-pad control
 */
@Composable
fun TvEpgGridScreen(
    channels: List<Channel>,
    epgByChannelId: Map<String, List<EpgProgramme>>,
    favoriteStreamUrls: Set<String>,
    nowEpochMs: Long,
    initialChannelId: String?,
    onPlayChannel: (Channel) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val appearance = LocalAppearanceSettings.current
    val dpPerMinute = 4.5f
    val channelColWidth = 196.dp
    val rowHeight = appearance.listDensity.channelRowHeightDp.dp
    val headerHeight = 36.dp

    val windowStartMs = remember(nowEpochMs / TvEpgGridMath.HALF_HOUR_MS) {
        TvEpgGridMath.floorToHalfHour(nowEpochMs)
    }
    val slots = remember(windowStartMs) {
        TvEpgGridMath.timelineSlots(windowStartMs, windowHours = TvEpgGridMath.DEFAULT_WINDOW_HOURS)
    }
    val windowEndMs = remember(windowStartMs) {
        windowStartMs + TvEpgGridMath.DEFAULT_WINDOW_HOURS * 60L * 60_000L
    }
    val timelineWidthDp = (TvEpgGridMath.DEFAULT_WINDOW_HOURS * 60f * dpPerMinute).dp
    val nowOffsetDp = (((nowEpochMs - windowStartMs).coerceAtLeast(0L) / 60_000f) * dpPerMinute).dp

    val horizontalScrollState = rememberScrollState()
    val listState = rememberLazyListState()
    val initialIndex = remember(channels, initialChannelId) {
        if (initialChannelId == null) 0
        else channels.indexOfFirst { it.id == initialChannelId }.coerceAtLeast(0)
    }
    val initialFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var focusedChannel by remember(channels, initialChannelId) {
        mutableStateOf(
            channels.firstOrNull { it.id == initialChannelId } ?: channels.firstOrNull()
        )
    }
    var focusedProgramme by remember { mutableStateOf<EpgProgramme?>(null) }

    LaunchedEffect(initialIndex, channels.isEmpty()) {
        if (channels.isNotEmpty()) {
            listState.scrollToItem(initialIndex)
            delay(80L)
            runCatching { initialFocus.requestFocus() }
        } else {
            delay(80L)
            runCatching { backFocus.requestFocus() }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.Menu || keyEvent.key == Key.MoveHome)
                ) {
                    runCatching { backFocus.requestFocus() }
                    true
                } else {
                    false
                }
            }
            .testTag("tv_epg_grid_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            // Top focused-programme summary bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvEpgBackButton(
                    onClick = onBack,
                    modifier = Modifier.focusRequester(backFocus),
                )

                val ch = focusedChannel
                if (ch != null) {
                    ChannelLogoBox(
                        channelName = displayChannelName(ch),
                        logoUrl = ch.logoUrl,
                        modifier = Modifier.size(40.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = displayChannelName(ch),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Content,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val prog = focusedProgramme
                            if (prog != null) {
                                Text(
                                    text = "${formatEpgTime(prog.startMs)}–${formatEpgTime(prog.stopMs)}",
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        val prog = focusedProgramme
                        if (prog != null) {
                            Text(
                                text = prog.title,
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (nowEpochMs >= prog.startMs && nowEpochMs < prog.stopMs) {
                                val duration = (prog.stopMs - prog.startMs).coerceAtLeast(1L)
                                val progress = ((nowEpochMs - prog.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth(0.5f)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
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
                } else {
                    Text(
                        text = stringResource(R.string.tv_epg_grid_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (appearance.showClock && nowEpochMs > 0L) {
                    Text(
                        text = formatEpgTime(nowEpochMs),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Text(
                    text = stringResource(R.string.tv_epg_grid_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )

            // Sticky timeline header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(channelColWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.tv_player_channels_label),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(horizontalScrollState),
                ) {
                    Row(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                        slots.forEach { slotMs ->
                            Box(
                                modifier = Modifier
                                    .width((30f * dpPerMinute).dp)
                                    .fillMaxHeight()
                                    .padding(start = 8.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = formatEpgTime(slotMs),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = if (slotMs == windowStartMs) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                    // NOW badge marker on header
                    Box(
                        modifier = Modifier
                            .offset(x = nowOffsetDp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )

            // Scrollable vertical channel rows with aligned horizontal timeline cells
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("tv_epg_grid_list"),
            ) {
                itemsIndexed(channels, key = { _, ch -> ch.id }) { idx, channel ->
                    val blocks = remember(epgByChannelId, channel.id, windowStartMs, windowEndMs, nowEpochMs) {
                        TvEpgGridMath.clampProgrammes(
                            programmes = epgByChannelId[channel.id],
                            windowStartMs = windowStartMs,
                            windowEndMs = windowEndMs,
                            nowMs = nowEpochMs,
                        )
                    }
                    val isFav = channel.matchesFavorite(favoriteStreamUrls)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight),
                    ) {
                        // Fixed channel header cell
                        Row(
                            modifier = Modifier
                                .width(channelColWidth)
                                .fillMaxHeight()
                                .background(
                                    if (focusedChannel?.id == channel.id) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    }
                                )
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (appearance.showChannelNumbers) {
                                Text(
                                    text = (idx + 1).toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(26.dp),
                                )
                            }
                            if (appearance.showChannelLogos) {
                                ChannelLogoBox(
                                    channelName = displayChannelName(channel),
                                    logoUrl = channel.logoUrl,
                                    modifier = Modifier.size(appearance.listDensity.logoSizeDp.dp),
                                )
                            }
                            Text(
                                text = displayChannelName(channel),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    textDirection = TextDirection.Content,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isFav) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )

                        // Timeline cells
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .horizontalScroll(horizontalScrollState),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(timelineWidthDp)
                                    .fillMaxHeight(),
                            ) {
                                if (blocks.isEmpty()) {
                                    TvEpgProgrammeCell(
                                        title = stringResource(R.string.tv_epg_no_programme),
                                        timeText = null,
                                        isLive = false,
                                        focusRequester = if (idx == initialIndex) initialFocus else null,
                                        onFocused = {
                                            focusedChannel = channel
                                            focusedProgramme = null
                                            scope.launch {
                                                horizontalScrollState.animateScrollTo(0)
                                            }
                                        },
                                        onClick = { onPlayChannel(channel) },
                                        modifier = Modifier
                                            .width(timelineWidthDp)
                                            .fillMaxHeight()
                                            .padding(1.dp),
                                    )
                                } else {
                                    blocks.forEachIndexed { bIdx, block ->
                                        val xDp = (block.startOffsetMinutes * dpPerMinute).dp
                                        val wDp = (block.durationMinutes * dpPerMinute).dp.coerceAtLeast(48.dp)
                                        val isInitialCell = idx == initialIndex && bIdx == 0
                                        TvEpgProgrammeCell(
                                            title = block.programme.title,
                                            timeText = formatEpgTime(block.programme.startMs),
                                            isLive = block.isLive,
                                            focusRequester = if (isInitialCell) initialFocus else null,
                                            onFocused = {
                                                focusedChannel = channel
                                                focusedProgramme = block.programme
                                                val targetPx = with(density) { (xDp - 48.dp).roundToPx() }
                                                scope.launch {
                                                    horizontalScrollState.animateScrollTo(targetPx.coerceAtLeast(0))
                                                }
                                            },
                                            onClick = { onPlayChannel(channel) },
                                            modifier = Modifier
                                                .offset(x = xDp)
                                                .width(wDp)
                                                .fillMaxHeight()
                                                .padding(1.dp),
                                        )
                                    }
                                }

                                // Live NOW hairline indicator across channel row
                                Box(
                                    modifier = Modifier
                                        .offset(x = nowOffsetDp)
                                        .width(1.5.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun TvEpgProgrammeCell(
    title: String,
    timeText: String?,
    isLive: Boolean,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        isLive -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val timeColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Column(
        modifier = modifier
            .then(focusMod)
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) onFocused()
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("tv_epg_programme_cell"),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (isFocused || isLive) FontWeight.Bold else FontWeight.Medium,
                textDirection = TextDirection.Content,
            ),
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (timeText != null) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = timeColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvEpgBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .testTag("tv_epg_back_button"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.player_back),
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}
