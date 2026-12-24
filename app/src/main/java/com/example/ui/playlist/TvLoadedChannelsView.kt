package com.example.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.HomeSection
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import com.example.model.matchesFavorite
import com.example.ui.vod.HomeSectionBar
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay

/**
 * Landscape Android TV / wide screen layout:
 * Groups list on the left, Channels list on the right, with clear D-pad focus
 * and automatic focus restoration to the last watched channel on Back from player.
 */
@Composable
internal fun TvLoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    isTvDevice: Boolean,
    selectedGroup: String?,
    searchQuery: String,
    favoriteStreamUrls: Set<String>,
    epgByChannelId: Map<String, List<EpgProgramme>>,
    nowEpochMs: Long,
    lastFocusedChannelId: String?,
    restoreChannelFocus: Boolean,
    hasCustomLayout: Boolean,
    hiddenCount: Int,
    activeMoveTarget: MoveTarget?,
    activeSection: HomeSection = HomeSection.LIVE,
    showHomeSections: Boolean = false,
    livePreviewEnabled: Boolean = true,
    onToggleLivePreview: () -> Unit = {},
    onSelectSection: (HomeSection) -> Unit = {},
    onReload: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenLayoutSettingsDialog: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onOpenChannelMenu: (Channel, Boolean) -> Unit,
    onOpenCategoryMenu: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit = {},
    onMoveToBottom: () -> Unit = {},
    onOpenMultiView: () -> Unit = {},
    onConfirmMove: () -> Unit,
    onCancelMove: () -> Unit,
    onChannelFocusRestored: () -> Unit,
) {
    BackHandler(enabled = activeMoveTarget != null) {
        onCancelMove()
    }

    val favoriteCount = remember(loaded.channels, favoriteStreamUrls) {
        loaded.channels.count { it.matchesFavorite(favoriteStreamUrls) }
    }
    val visibleChannels = remember(loaded.channels, selectedGroup, searchQuery, favoriteStreamUrls) {
        MainViewModel.filteredChannels(loaded.channels, selectedGroup, searchQuery, favoriteStreamUrls)
    }
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val targetChannelRequester = remember { FocusRequester() }
    val moveChannelRequester = remember { FocusRequester() }
    val moveCategoryRequester = remember { FocusRequester() }
    val horizontalPad = if (isTvDevice) 24.dp else 14.dp
    val verticalPad = if (isTvDevice) 18.dp else 10.dp

    // Debounced live preview state driven by D-pad focus (or initial last-watched / first channel)
    var pendingPreviewChannelId by remember { mutableStateOf<String?>(lastFocusedChannelId) }
    var activePreviewChannelId by remember { mutableStateOf<String?>(lastFocusedChannelId) }

    LaunchedEffect(visibleChannels, livePreviewEnabled) {
        if (!livePreviewEnabled) return@LaunchedEffect
        val validCurrent = activePreviewChannelId?.takeIf { id -> visibleChannels.any { it.id == id } }
        if (validCurrent == null) {
            val fallback = lastFocusedChannelId?.takeIf { id -> visibleChannels.any { it.id == id } }
                ?: visibleChannels.firstOrNull()?.id
            pendingPreviewChannelId = fallback
            activePreviewChannelId = fallback
        }
    }

    LaunchedEffect(pendingPreviewChannelId, livePreviewEnabled) {
        if (!livePreviewEnabled) return@LaunchedEffect
        val targetId = pendingPreviewChannelId ?: return@LaunchedEffect
        if (targetId == activePreviewChannelId) return@LaunchedEffect
        delay(600L)
        activePreviewChannelId = targetId
    }

    val activePreviewChannel = remember(visibleChannels, loaded.channels, activePreviewChannelId, livePreviewEnabled) {
        if (!livePreviewEnabled) null
        else visibleChannels.firstOrNull { it.id == activePreviewChannelId }
            ?: loaded.channels.firstOrNull { it.id == activePreviewChannelId }
    }

    LaunchedEffect(restoreChannelFocus, lastFocusedChannelId, visibleChannels) {
        if (restoreChannelFocus && lastFocusedChannelId != null) {
            val targetIndex = visibleChannels.indexOfFirst { it.id == lastFocusedChannelId }
            if (targetIndex >= 0) {
                channelListState.scrollToItem(targetIndex)
                delay(60L)
                runCatching { targetChannelRequester.requestFocus() }
            }
            onChannelFocusRestored()
        }
    }

    LaunchedEffect(activeMoveTarget) {
        when (activeMoveTarget) {
            is MoveTarget.ChannelMove -> {
                val targetIndex = visibleChannels.indexOfFirst { it.id == activeMoveTarget.channelId }
                if (targetIndex >= 0) {
                    channelListState.scrollToItem(targetIndex)
                    delay(80L)
                    runCatching { moveChannelRequester.requestFocus() }
                }
            }

            is MoveTarget.CategoryMove -> {
                val offset = (if (favoriteCount > 0) 1 else 0) + 1
                val groupIdx = loaded.groups.indexOfFirst { it.title == activeMoveTarget.groupTitle }
                if (groupIdx >= 0) {
                    groupListState.scrollToItem(offset + groupIdx)
                    delay(80L)
                    runCatching { moveCategoryRequester.requestFocus() }
                }
            }

            null -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalPad, vertical = verticalPad),
    ) {
        // Compact TV Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.widthIn(min = 128.dp, max = 230.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                    LiveOnAirPill(
                        isPulsing = !livePreviewEnabled || activePreviewChannel != null,
                    )
                }
                Text(
                    text = "${stringResource(R.string.channels_count_format, loaded.channels.size)} • ${
                        stringResource(R.string.groups_count_format, loaded.groups.size)
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            ChannelSearchField(
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                modifier = Modifier.weight(1f),
            )

            OutlinedButton(
                onClick = onReload,
                modifier = Modifier
                    .height(48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                    .testTag("reload_playlist_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.reload_playlist), maxLines = 1)
            }

            Button(
                onClick = onOpenChangeUrlSheet,
                modifier = Modifier
                    .height(48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                    .testTag("change_url_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.tv_edit_url_button), maxLines = 1)
            }

            IconButton(
                onClick = onOpenMultiView,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("multiview_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = stringResource(R.string.multiview_button_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            IconButton(
                onClick = onToggleLivePreview,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("toggle_preview_button"),
            ) {
                Icon(
                    imageVector = if (livePreviewEnabled) {
                        Icons.Rounded.Visibility
                    } else {
                        Icons.Rounded.VisibilityOff
                    },
                    contentDescription = stringResource(
                        if (livePreviewEnabled) R.string.live_preview_hide else R.string.live_preview_show
                    ),
                    tint = if (livePreviewEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            IconButton(
                onClick = onOpenEpgDialog,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("epg_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.EventNote,
                    contentDescription = stringResource(R.string.epg_button_cd),
                    tint = if (epgByChannelId.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            IconButton(
                onClick = onOpenLayoutSettingsDialog,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("customize_layout_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.layout_settings_button_cd),
                    tint = if (hasCustomLayout || hiddenCount > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            IconButton(
                onClick = onOpenLanguageDialog,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("language_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = stringResource(R.string.language_button_cd),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (showHomeSections) {
            HomeSectionBar(
                activeSection = activeSection,
                onSelectSection = onSelectSection,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }

        if (activeMoveTarget != null) {
            MoveModeBanner(
                target = activeMoveTarget,
                isTvDevice = isTvDevice,
                onConfirm = onConfirmMove,
                onCancel = onCancelMove,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }

        // Three-pane broadcast body: Groups left, Channels center, Live Preview right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Left pane: Groups
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(if (livePreviewEnabled) 0.24f else 0.30f)
                    .widthIn(min = 176.dp, max = 260.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = stringResource(R.string.tv_groups_heading),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    LazyColumn(
                        state = groupListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("tv_groups_list"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (favoriteCount > 0) {
                            item(key = FAVORITES_GROUP_KEY) {
                                TvGroupListItem(
                                    title = stringResource(R.string.favorites_group),
                                    count = favoriteCount,
                                    isSelected = selectedGroup == FAVORITES_GROUP_KEY,
                                    onClick = { onGroupSelected(FAVORITES_GROUP_KEY) },
                                    isFavorites = true,
                                )
                            }
                        }
                        item(key = "__tv_all__") {
                            TvGroupListItem(
                                title = stringResource(R.string.tv_all_channels),
                                count = loaded.channels.size,
                                isSelected = selectedGroup == null,
                                onClick = { onGroupSelected(null) },
                            )
                        }
                        items(loaded.groups, key = { it.title }) { group ->
                            val isMovingGroup = (activeMoveTarget as? MoveTarget.CategoryMove)?.groupTitle == group.title
                            TvGroupListItem(
                                title = displayGroupTitle(group.title),
                                count = group.channels.size,
                                isSelected = selectedGroup == group.title,
                                onClick = { onGroupSelected(group.title) },
                                focusRequester = if (isMovingGroup) moveCategoryRequester else null,
                                onLongPressMenu = { onOpenCategoryMenu(group.title) },
                                isMoving = isMovingGroup,
                                onMoveUp = onMoveUp,
                                onMoveDown = onMoveDown,
                                onMoveToTop = onMoveToTop,
                                onMoveToBottom = onMoveToBottom,
                                onConfirmMove = onConfirmMove,
                                onCancelMove = onCancelMove,
                            )
                        }
                    }
                }
            }

            // Middle pane: Channels
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(if (livePreviewEnabled) 0.42f else 0.70f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.56f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = selectedGroup?.let { displayGroupTitle(it) }
                                ?: stringResource(R.string.tv_all_channels),
                            style = MaterialTheme.typography.titleSmall.copy(
                                textDirection = TextDirection.Content,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.channels_count_format, visibleChannels.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (visibleChannels.isEmpty()) {
                        EmptyFilterMatchesState(
                            iconSize = 36.dp,
                            outerPadding = 24.dp,
                            onClearFilters = onClearFilters,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("channel_list"),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                        ) {
                            items(
                                items = visibleChannels,
                                key = { it.id },
                            ) { channel ->
                                val isTarget = channel.id == lastFocusedChannelId
                                val isMovingChannel = (activeMoveTarget as? MoveTarget.ChannelMove)?.channelId == channel.id
                                val fromFavorites = selectedGroup == FAVORITES_GROUP_KEY
                                ChannelRowCard(
                                    channel = channel,
                                    onClick = { onChannelClick(channel) },
                                    focusRequester = when {
                                        isMovingChannel -> moveChannelRequester
                                        isTarget -> targetChannelRequester
                                        else -> null
                                    },
                                    isLastWatched = isTarget,
                                    isPreviewing = livePreviewEnabled && channel.id == activePreviewChannel?.id,
                                    isFavorite = channel.matchesFavorite(favoriteStreamUrls),
                                    onToggleFavorite = { onToggleFavorite(channel) },
                                    onFocusChannel = {
                                        if (livePreviewEnabled) {
                                            pendingPreviewChannelId = channel.id
                                        }
                                    },
                                    onLongPressMenu = { onOpenChannelMenu(channel, fromFavorites) },
                                    isMoving = isMovingChannel,
                                    isTvDevice = isTvDevice,
                                    onMoveUp = onMoveUp,
                                    onMoveDown = onMoveDown,
                                    onMoveToTop = onMoveToTop,
                                    onMoveToBottom = onMoveToBottom,
                                    onConfirmMove = onConfirmMove,
                                    onCancelMove = onCancelMove,
                                    epgNowNext = remember(epgByChannelId, channel.id, nowEpochMs) {
                                        EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Right pane: Embedded Live Video Preview
            if (livePreviewEnabled) {
                val previewEpg = remember(epgByChannelId, activePreviewChannel?.id, nowEpochMs) {
                    activePreviewChannel?.let { EpgNowNext.compute(epgByChannelId[it.id], nowEpochMs) }
                }
                LivePreviewPane(
                    channel = activePreviewChannel,
                    epgNowNext = previewEpg,
                    isFavorite = activePreviewChannel?.matchesFavorite(favoriteStreamUrls) == true,
                    isCompactPhone = false,
                    onWatchFullscreen = onChannelClick,
                    onDisablePreview = onToggleLivePreview,
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(0.34f)
                        .widthIn(min = 250.dp, max = 390.dp),
                )
            }
        }
    }
}
