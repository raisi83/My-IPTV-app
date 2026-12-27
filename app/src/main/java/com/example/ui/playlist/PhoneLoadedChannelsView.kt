package com.example.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelPlayerEngine
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.HomeSection
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import com.example.model.matchesFavorite
import com.example.ui.vod.HomeSectionBar
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhoneLoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    selectedGroup: String?,
    searchQuery: String,
    collapsedGroups: Set<String>,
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
    onToggleGroupCollapsed: (String) -> Unit,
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
    selectedChannelPriorities: Map<String, Int> = emptyMap(),
    selectedCategoryPriorities: Map<String, Int> = emptyMap(),
    selectedItemCount: Int = 0,
    selectedChannelCount: Int = 0,
    selectedCategoryCount: Int = 0,
    isManagementMode: Boolean = false,
    channelPlayerEngineById: Map<String, ChannelPlayerEngine> = emptyMap(),
    categoryPlayerEngines: Map<String, ChannelPlayerEngine> = emptyMap(),
    hasSelectedChannelsInCurrentGroup: Boolean = false,
    onToggleManagementMode: () -> Unit = {},
    onExitManagementMode: () -> Unit = {},
    onToggleChannelSelection: (Channel) -> Unit = {},
    onToggleCategorySelection: (String) -> Unit = {},
    onSelectAllForCurrentScope: () -> Unit = {},
    onInvertSelectionForCurrentScope: () -> Unit = {},
    onMoveSelectedUp: () -> Unit = {},
    onMoveSelectedDown: () -> Unit = {},
    onMoveSelectedToTop: () -> Unit = {},
    onOpenBatchMoveToCategory: () -> Unit = {},
    onOpenBatchEngineDialog: () -> Unit = {},
    onToggleFavoritesForSelected: () -> Unit = {},
    onHideSelected: () -> Unit = {},
    onOpenConfirmDeleteDialog: () -> Unit = {},
    onOpenBatchSortDialog: () -> Unit = {},
    onClearSelection: () -> Unit = {},
) {
    val showCheckboxes = isManagementMode || selectedItemCount > 0
    BackHandler(enabled = activeMoveTarget != null) {
        onCancelMove()
    }
    BackHandler(enabled = activeMoveTarget == null && (selectedItemCount > 0 || isManagementMode)) {
        if (isManagementMode) onExitManagementMode() else onClearSelection()
    }
    val favoriteChannels = remember(loaded.channels, favoriteStreamUrls) {
        loaded.channels.filter { it.matchesFavorite(favoriteStreamUrls) }
    }
    val visibleGroups = remember(loaded.groups, favoriteChannels, selectedGroup, searchQuery) {
        val query = searchQuery.trim()
        fun matchesQuery(channel: Channel): Boolean = query.isEmpty() ||
            channel.name.contains(query, ignoreCase = true) ||
            channel.groupTitle.contains(query, ignoreCase = true)

        buildList {
            if ((selectedGroup == null || selectedGroup == FAVORITES_GROUP_KEY) && favoriteChannels.isNotEmpty()) {
                val matchingFavs = favoriteChannels.filter(::matchesQuery)
                if (matchingFavs.isNotEmpty()) {
                    add(ChannelGroup(title = FAVORITES_GROUP_KEY, channels = matchingFavs))
                }
            }
            if (selectedGroup != FAVORITES_GROUP_KEY) {
                loaded.groups.forEach { group ->
                    if (selectedGroup != null && group.title != selectedGroup) {
                        return@forEach
                    }
                    val matching = group.channels.filter(::matchesQuery)
                    if (matching.isNotEmpty()) {
                        add(group.copy(channels = matching))
                    }
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val targetChannelRequester = remember { FocusRequester() }
    var previewChannelId by remember { mutableStateOf<String?>(lastFocusedChannelId) }

    val previewChannel = remember(visibleGroups, loaded.channels, previewChannelId, lastFocusedChannelId, livePreviewEnabled) {
        if (!livePreviewEnabled) return@remember null
        val targetId = previewChannelId
        if (targetId != null) {
            loaded.channels.firstOrNull { it.id == targetId }
        } else {
            lastFocusedChannelId?.let { id -> loaded.channels.firstOrNull { it.id == id } }
                ?: visibleGroups.firstOrNull()?.channels?.firstOrNull()
        }
    }

    LaunchedEffect(restoreChannelFocus, lastFocusedChannelId, visibleGroups) {
        if (restoreChannelFocus && lastFocusedChannelId != null) {
            var flatIndex = 0
            var foundIndex = -1
            for (group in visibleGroups) {
                flatIndex++ // sticky header
                val isCollapsed = searchQuery.isBlank() &&
                    selectedGroup == null &&
                    group.title in collapsedGroups
                if (!isCollapsed) {
                    val idxInGroup = group.channels.indexOfFirst { it.id == lastFocusedChannelId }
                    if (idxInGroup >= 0) {
                        foundIndex = flatIndex + idxInGroup
                        break
                    }
                    flatIndex += group.channels.size
                }
            }
            if (foundIndex >= 0) {
                listState.scrollToItem(foundIndex)
                delay(60L)
                runCatching { targetChannelRequester.requestFocus() }
            }
            onChannelFocusRestored()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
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
                        isPulsing = !livePreviewEnabled || previewChannel != null,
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
            IconButton(
                onClick = onToggleManagementMode,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("management_mode_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Checklist,
                    contentDescription = stringResource(
                        if (isManagementMode) R.string.management_mode_exit_cd else R.string.management_mode_toggle_cd
                    ),
                    tint = if (showCheckboxes) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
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
                onClick = onReload,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("reload_playlist_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.reload_playlist),
                    tint = MaterialTheme.colorScheme.onSurface,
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
                onClick = onOpenChangeUrlSheet,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("change_url_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = stringResource(R.string.edit_url),
                    tint = MaterialTheme.colorScheme.primary,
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
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        AnimatedVisibility(
            visible = livePreviewEnabled && previewChannel != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            val previewEpg = remember(epgByChannelId, previewChannel?.id, nowEpochMs) {
                previewChannel?.let { EpgNowNext.compute(epgByChannelId[it.id], nowEpochMs) }
            }
            LivePreviewPane(
                channel = previewChannel,
                epgNowNext = previewEpg,
                isFavorite = previewChannel?.matchesFavorite(favoriteStreamUrls) == true,
                isCompactPhone = true,
                onWatchFullscreen = onChannelClick,
                onDisablePreview = onToggleLivePreview,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (activeMoveTarget != null) {
            MoveModeBanner(
                target = activeMoveTarget,
                isTvDevice = false,
                onConfirm = onConfirmMove,
                onCancel = onCancelMove,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else if (showCheckboxes) {
            SelectionPriorityActionBar(
                selectedCount = selectedItemCount,
                selectedCategoryCount = selectedCategoryCount,
                selectedChannelCount = selectedChannelCount,
                isManagementMode = isManagementMode,
                onSelectAll = onSelectAllForCurrentScope,
                onInvertSelection = onInvertSelectionForCurrentScope,
                onMoveUp = onMoveSelectedUp,
                onMoveDown = onMoveSelectedDown,
                onMoveToTop = onMoveSelectedToTop,
                onMoveToCategory = onOpenBatchMoveToCategory,
                onChangeEngine = onOpenBatchEngineDialog,
                onToggleFavorites = onToggleFavoritesForSelected,
                onHideSelected = onHideSelected,
                onDeleteSelected = onOpenConfirmDeleteDialog,
                onOpenSort = onOpenBatchSortDialog,
                onClearSelection = onClearSelection,
                onExitManagement = onExitManagementMode,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        // Search Bar
        ChannelSearchField(
            searchQuery = searchQuery,
            onSearchQueryChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // Group Filter Chips
        if (loaded.groups.size > 1 || favoriteChannels.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            GroupFilterRow(
                groups = loaded.groups,
                totalChannels = loaded.channels.size,
                selectedGroup = selectedGroup,
                onSelectGroup = onGroupSelected,
                favoriteCount = favoriteChannels.size,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Grouped Channel List
        if (visibleGroups.isEmpty()) {
            EmptyFilterMatchesState(
                iconSize = 40.dp,
                outerPadding = 32.dp,
                onClearFilters = onClearFilters,
                modifier = Modifier.weight(1f),
            )
        } else {
            val groupChannelKeysByTitle = remember(visibleGroups) {
                buildMap<String, List<String>>(visibleGroups.size) {
                    val globalSeen = HashMap<String, Int>()
                    for (group in visibleGroups) {
                        val isFav = group.title == FAVORITES_GROUP_KEY
                        val prefix = if (isFav) "fav_" else "g_${group.title}_"
                        val keys = ArrayList<String>(group.channels.size)
                        for (ch in group.channels) {
                            val baseKey = "$prefix${ch.id}"
                            val count = globalSeen.getOrDefault(baseKey, 0)
                            globalSeen[baseKey] = count + 1
                            keys.add(if (count == 0) baseKey else "${baseKey}__dup_$count")
                        }
                        put(group.title, keys)
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("channel_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                visibleGroups.forEach { group ->
                    val isCollapsed = searchQuery.isBlank() &&
                        selectedGroup == null &&
                        group.title in collapsedGroups

                    val isFavGroup = group.title == FAVORITES_GROUP_KEY
                    val isMovingGroup = (activeMoveTarget as? MoveTarget.CategoryMove)?.groupTitle == group.title

                    stickyHeader(key = "header_${group.title}") {
                        GroupHeaderRow(
                            title = group.title,
                            count = group.channels.size,
                            isCollapsed = isCollapsed,
                            onToggle = { onToggleGroupCollapsed(group.title) },
                            onLongPressMenu = if (!isFavGroup) {
                                { onOpenCategoryMenu(group.title) }
                            } else {
                                null
                            },
                            isMoving = isMovingGroup,
                            onMoveUp = onMoveUp,
                            onMoveDown = onMoveDown,
                            onMoveToTop = onMoveToTop,
                            onMoveToBottom = onMoveToBottom,
                            onConfirmMove = onConfirmMove,
                            onCancelMove = onCancelMove,
                            selectionPriority = if (isFavGroup) null else selectedCategoryPriorities[group.title],
                            showCheckbox = !isFavGroup && showCheckboxes,
                            isChecked = !isFavGroup && selectedCategoryPriorities.containsKey(group.title),
                            onCheckboxToggle = if (!isFavGroup) {
                                { onToggleCategorySelection(group.title) }
                            } else {
                                null
                            },
                            engineOverride = if (isFavGroup) null else categoryPlayerEngines[group.title],
                        )
                    }

                    if (!isCollapsed) {
                        val firstMatchingGroupTitle = visibleGroups.firstOrNull { g ->
                            val collapsed = searchQuery.isBlank() &&
                                selectedGroup == null &&
                                g.title in collapsedGroups
                            !collapsed && g.channels.any { it.id == lastFocusedChannelId }
                        }?.title
                        val groupChannelKeys = groupChannelKeysByTitle[group.title].orEmpty()
                        itemsIndexed(
                            items = group.channels,
                            key = { index, ch -> groupChannelKeys.getOrNull(index) ?: "${group.title}_${ch.id}_$index" },
                        ) { _, channel ->
                            val isTarget = channel.id == lastFocusedChannelId
                            val attachFocusRequester = isTarget && group.title == firstMatchingGroupTitle
                            val isMovingChannel = !isFavGroup &&
                                (activeMoveTarget as? MoveTarget.ChannelMove)?.channelId == channel.id
                            val toggleMode = !isFavGroup &&
                                (showCheckboxes || hasSelectedChannelsInCurrentGroup || selectedChannelPriorities.isNotEmpty())
                            ChannelRowCard(
                                channel = channel,
                                onClick = {
                                    if (toggleMode) {
                                        onToggleChannelSelection(channel)
                                    } else {
                                        onChannelClick(channel)
                                    }
                                },
                                focusRequester = if (attachFocusRequester) targetChannelRequester else null,
                                isLastWatched = isTarget,
                                isPreviewing = livePreviewEnabled && channel.id == previewChannel?.id,
                                isFavorite = channel.matchesFavorite(favoriteStreamUrls),
                                onToggleFavorite = { onToggleFavorite(channel) },
                                onPreviewClick = {
                                    previewChannelId = channel.id
                                    if (!livePreviewEnabled) {
                                        onToggleLivePreview()
                                    }
                                },
                                onLongPressMenu = { onOpenChannelMenu(channel, isFavGroup) },
                                isMoving = isMovingChannel,
                                isTvDevice = false,
                                onMoveUp = onMoveUp,
                                onMoveDown = onMoveDown,
                                onMoveToTop = onMoveToTop,
                                onMoveToBottom = onMoveToBottom,
                                onConfirmMove = onConfirmMove,
                                onCancelMove = onCancelMove,
                                epgNowNext = remember(epgByChannelId, channel.id, nowEpochMs) {
                                    EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                                },
                                selectionPriority = if (isFavGroup) null else selectedChannelPriorities[channel.id],
                                showCheckbox = !isFavGroup && showCheckboxes,
                                isChecked = !isFavGroup && selectedChannelPriorities.containsKey(channel.id),
                                engineOverride = channelPlayerEngineById[channel.id],
                            )
                        }
                    }
                }
            }
        }
    }
}
