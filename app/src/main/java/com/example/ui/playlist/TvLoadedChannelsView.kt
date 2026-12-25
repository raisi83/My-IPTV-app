package com.example.ui.playlist

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelMergeMode
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.HomeSection
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import com.example.model.matchesFavorite
import com.example.ui.tv.TvLiveChannelRow
import com.example.ui.tv.TvLiveGroupRow
import com.example.ui.tv.TvLiveTopHero
import com.example.ui.tv.TvNavItem
import com.example.ui.tv.TvSearchOverlay
import com.example.ui.tv.TvSettingsOverlay
import com.example.ui.tv.TvSideMenu
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay

/**
 * TiviMate-style Android TV Live screen:
 * - Narrow collapsible left side menu (Search, TV, Movies, Series, Settings)
 * - Top hero area: muted live preview + focused programme details + TV Guide action
 * - Two flat high-contrast columns: Groups & compact Channels (number, logo, name, programme + progress)
 * - Strict one-level-up Back navigation and automatic focus restoration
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
    channelMergeMode: ChannelMergeMode = ChannelMergeMode.OFF,
    onToggleLivePreview: () -> Unit = {},
    onSelectSection: (HomeSection) -> Unit = {},
    onReload: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onOpenEpgGrid: () -> Unit = {},
    onOpenBufferSettings: () -> Unit = {},
    onOpenChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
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
    val favoriteCount = remember(loaded.channels, favoriteStreamUrls) {
        loaded.channels.count { it.matchesFavorite(favoriteStreamUrls) }
    }
    val visibleChannels = remember(loaded.channels, selectedGroup, searchQuery, favoriteStreamUrls) {
        MainViewModel.filteredChannels(loaded.channels, selectedGroup, searchQuery, favoriteStreamUrls)
    }

    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()

    val sideMenuFocus = remember { FocusRequester() }
    val selectedGroupFocus = remember { FocusRequester() }
    val targetChannelRequester = remember { FocusRequester() }
    val firstChannelRequester = remember { FocusRequester() }
    val moveChannelRequester = remember { FocusRequester() }
    val moveCategoryRequester = remember { FocusRequester() }

    var showSearchOverlay by remember { mutableStateOf(false) }
    var showSettingsOverlay by remember { mutableStateOf(false) }
    var showVodHint by remember { mutableStateOf(false) }
    var channelsHaveFocus by remember { mutableStateOf(false) }
    var groupsHaveFocus by remember { mutableStateOf(false) }

    // Stable 1-based channel numbers across the active filtered list
    val numberById = remember(visibleChannels) {
        visibleChannels.mapIndexed { idx, ch -> ch.id to (idx + 1) }.toMap()
    }

    // Debounced live preview driven by D-pad focus
    var pendingPreviewChannelId by remember { mutableStateOf<String?>(lastFocusedChannelId) }
    var activePreviewChannelId by remember { mutableStateOf<String?>(lastFocusedChannelId) }

    LaunchedEffect(visibleChannels) {
        val valid = activePreviewChannelId?.takeIf { id -> visibleChannels.any { it.id == id } }
        if (valid == null) {
            val fallback = lastFocusedChannelId?.takeIf { id -> visibleChannels.any { it.id == id } }
                ?: visibleChannels.firstOrNull()?.id
            pendingPreviewChannelId = fallback
            activePreviewChannelId = fallback
        }
    }

    LaunchedEffect(pendingPreviewChannelId) {
        val targetId = pendingPreviewChannelId ?: return@LaunchedEffect
        if (targetId == activePreviewChannelId) return@LaunchedEffect
        delay(450L)
        activePreviewChannelId = targetId
    }

    val activePreviewChannel = remember(visibleChannels, loaded.channels, activePreviewChannelId) {
        visibleChannels.firstOrNull { it.id == activePreviewChannelId }
            ?: loaded.channels.firstOrNull { it.id == activePreviewChannelId }
            ?: visibleChannels.firstOrNull()
    }

    // Rows of a lazy list only accept focus while composed, so scroll to the row first.
    val navigationScope = rememberCoroutineScope()
    val entryChannelId = pendingPreviewChannelId?.takeIf { id -> visibleChannels.any { it.id == id } }
        ?: visibleChannels.firstOrNull()?.id
    val focusChannels: () -> Unit = {
        navigationScope.launch {
            val index = visibleChannels.indexOfFirst { it.id == entryChannelId }
            if (index >= 0) {
                if (channelListState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                    channelListState.scrollToItem(index)
                }
                delay(50L)
                val requester = if (entryChannelId == lastFocusedChannelId) {
                    targetChannelRequester
                } else {
                    firstChannelRequester
                }
                runCatching { requester.requestFocus() }
            }
        }
    }
    val focusSelectedGroup: () -> Unit = {
        navigationScope.launch {
            val allIndex = if (favoriteCount > 0) 1 else 0
            val index = when (selectedGroup) {
                null -> allIndex
                FAVORITES_GROUP_KEY -> 0
                else -> {
                    val groupIndex = loaded.groups.indexOfFirst { it.title == selectedGroup }
                    if (groupIndex < 0) allIndex else allIndex + 1 + groupIndex
                }
            }
            if (groupListState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                groupListState.scrollToItem(index)
            }
            delay(50L)
            runCatching { selectedGroupFocus.requestFocus() }
        }
    }

    // Restore focus to last watched/focused channel after closing player or overlays
    LaunchedEffect(restoreChannelFocus, lastFocusedChannelId, visibleChannels) {
        if (restoreChannelFocus && lastFocusedChannelId != null) {
            val targetIndex = visibleChannels.indexOfFirst { it.id == lastFocusedChannelId }
            if (targetIndex >= 0) {
                channelListState.scrollToItem(targetIndex)
                delay(60L)
                runCatching { targetChannelRequester.requestFocus() }
            } else {
                runCatching { firstChannelRequester.requestFocus() }
            }
            onChannelFocusRestored()
        }
    }

    // Keep focus attached when entering Move mode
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

    // Initial focus into channel list on first open
    LaunchedEffect(Unit) {
        delay(100L)
        if (!restoreChannelFocus) {
            val hasTarget = lastFocusedChannelId != null && visibleChannels.any { it.id == lastFocusedChannelId }
            runCatching {
                if (hasTarget) targetChannelRequester.requestFocus() else firstChannelRequester.requestFocus()
            }
        }
    }

    // Auto-dismiss transient "Movies/Series requires Xtream" toast message
    LaunchedEffect(showVodHint) {
        if (showVodHint) {
            delay(3_000L)
            showVodHint = false
        }
    }

    // One-level-up Back behavior — never exits abruptly on TV
    BackHandler(enabled = activeMoveTarget != null) {
        onCancelMove()
    }
    BackHandler(enabled = activeMoveTarget == null && showSearchOverlay) {
        showSearchOverlay = false
        runCatching { sideMenuFocus.requestFocus() }
    }
    BackHandler(enabled = activeMoveTarget == null && !showSearchOverlay && showSettingsOverlay) {
        showSettingsOverlay = false
        runCatching { sideMenuFocus.requestFocus() }
    }
    BackHandler(enabled = activeMoveTarget == null && !showSearchOverlay && !showSettingsOverlay && channelsHaveFocus) {
        focusSelectedGroup()
    }
    BackHandler(enabled = activeMoveTarget == null && !showSearchOverlay && !showSettingsOverlay && !channelsHaveFocus && groupsHaveFocus) {
        runCatching { sideMenuFocus.requestFocus() }
    }

    val activeNavItem = when {
        showSearchOverlay -> TvNavItem.SEARCH
        showSettingsOverlay -> TvNavItem.SETTINGS
        activeSection == HomeSection.MOVIES -> TvNavItem.MOVIES
        activeSection == HomeSection.SERIES -> TvNavItem.SERIES
        else -> TvNavItem.TV
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Collapsible left side navigation rail (replaces top button bar)
        TvSideMenu(
            activeItem = activeNavItem,
            vodAvailable = showHomeSections,
            focusRequesterForActive = sideMenuFocus,
            onExitToContent = {
                if (showSearchOverlay) {
                    showSearchOverlay = false
                }
                focusSelectedGroup()
            },
            onSelectItem = { navItem ->
                when (navItem) {
                    TvNavItem.SEARCH -> {
                        showSettingsOverlay = false
                        showSearchOverlay = true
                    }
                    TvNavItem.TV -> {
                        showSearchOverlay = false
                        showSettingsOverlay = false
                        onSelectSection(HomeSection.LIVE)
                    }
                    TvNavItem.MOVIES -> {
                        if (showHomeSections) {
                            showSearchOverlay = false
                            showSettingsOverlay = false
                            onSelectSection(HomeSection.MOVIES)
                        } else {
                            showVodHint = true
                        }
                    }
                    TvNavItem.SERIES -> {
                        if (showHomeSections) {
                            showSearchOverlay = false
                            showSettingsOverlay = false
                            onSelectSection(HomeSection.SERIES)
                        } else {
                            showVodHint = true
                        }
                    }
                    TvNavItem.SETTINGS -> {
                        showSearchOverlay = false
                        showSettingsOverlay = true
                    }
                }
            },
        )

        // Subtle vertical divider between rail and workspace
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )

        // Main Workspace
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            val previewEpg = remember(epgByChannelId, activePreviewChannel?.id, nowEpochMs) {
                activePreviewChannel?.let { EpgNowNext.compute(epgByChannelId[it.id], nowEpochMs) }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                // Top hero strip: Live preview + focused programme details
                TvLiveTopHero(
                    channel = activePreviewChannel,
                    channelNumber = activePreviewChannel?.let { numberById[it.id] },
                    epgNowNext = previewEpg,
                    isFavorite = activePreviewChannel?.matchesFavorite(favoriteStreamUrls) == true,
                    livePreviewEnabled = livePreviewEnabled,
                    onWatchFullscreen = onChannelClick,
                    onOpenEpgGrid = onOpenEpgGrid,
                    nowEpochMs = nowEpochMs,
                    modifier = Modifier.weight(if (livePreviewEnabled) 0.34f else 0.22f),
                )

                // Hairline separator
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                if (activeMoveTarget != null) {
                    MoveModeBanner(
                        target = activeMoveTarget,
                        isTvDevice = isTvDevice,
                        onConfirm = onConfirmMove,
                        onCancel = onCancelMove,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                // Bottom 2-column split: Groups + Channels
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (livePreviewEnabled) 0.66f else 0.78f),
                ) {
                    // Groups Column
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.27f)
                            .widthIn(min = 170.dp, max = 250.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .onFocusChanged { groupsHaveFocus = it.hasFocus },
                    ) {
                        Text(
                            text = stringResource(R.string.tv_groups_heading),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                        LazyColumn(
                            state = groupListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("tv_groups_list"),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (favoriteCount > 0) {
                                item(key = FAVORITES_GROUP_KEY) {
                                    TvLiveGroupRow(
                                        title = stringResource(R.string.favorites_group),
                                        count = favoriteCount,
                                        isSelected = selectedGroup == FAVORITES_GROUP_KEY,
                                        isFavorites = true,
                                        focusRequester = if (selectedGroup == FAVORITES_GROUP_KEY) selectedGroupFocus else null,
                                        onClick = { onGroupSelected(FAVORITES_GROUP_KEY) },
                                        onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                                        onNavigateToChannels = {
                                            focusChannels()
                                        },
                                    )
                                }
                            }
                            item(key = "__tv_all__") {
                                TvLiveGroupRow(
                                    title = stringResource(R.string.tv_all_channels),
                                    count = loaded.channels.size,
                                    isSelected = selectedGroup == null,
                                    focusRequester = if (selectedGroup == null) selectedGroupFocus else null,
                                    onClick = { onGroupSelected(null) },
                                    onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                                    onNavigateToChannels = {
                                        focusChannels()
                                    },
                                )
                            }
                            items(loaded.groups, key = { it.title }) { group ->
                                val isMovingGroup = (activeMoveTarget as? MoveTarget.CategoryMove)?.groupTitle == group.title
                                TvLiveGroupRow(
                                    title = displayGroupTitle(group.title),
                                    count = group.channels.size,
                                    isSelected = selectedGroup == group.title,
                                    isMoving = isMovingGroup,
                                    focusRequester = when {
                                        isMovingGroup -> moveCategoryRequester
                                        selectedGroup == group.title -> selectedGroupFocus
                                        else -> null
                                    },
                                    onClick = { onGroupSelected(group.title) },
                                    onLongPressMenu = { onOpenCategoryMenu(group.title) },
                                    onMoveUp = onMoveUp,
                                    onMoveDown = onMoveDown,
                                    onMoveToTop = onMoveToTop,
                                    onMoveToBottom = onMoveToBottom,
                                    onConfirmMove = onConfirmMove,
                                    onCancelMove = onCancelMove,
                                    onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                                    onNavigateToChannels = {
                                        focusChannels()
                                    },
                                )
                            }
                        }
                    }

                    // Hairline separator between groups and channels
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )

                    // Channels Column
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.73f)
                            .background(MaterialTheme.colorScheme.background)
                            .onFocusChanged { channelsHaveFocus = it.hasFocus },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = selectedGroup?.let { displayGroupTitle(it) }
                                    ?: stringResource(R.string.tv_all_channels),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Content,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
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
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                itemsIndexed(
                                    items = visibleChannels,
                                    key = { _, ch -> ch.id },
                                ) { index, channel ->
                                    val isTarget = channel.id == lastFocusedChannelId
                                    val isMovingChannel = (activeMoveTarget as? MoveTarget.ChannelMove)?.channelId == channel.id
                                    val fromFavorites = selectedGroup == FAVORITES_GROUP_KEY
                                    val requester = when {
                                        isMovingChannel -> moveChannelRequester
                                        isTarget -> targetChannelRequester
                                        channel.id == entryChannelId -> firstChannelRequester
                                        else -> null
                                    }
                                    TvLiveChannelRow(
                                        channelNumber = index + 1,
                                        channel = channel,
                                        epgNowNext = remember(epgByChannelId, channel.id, nowEpochMs) {
                                            EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                                        },
                                        isFavorite = channel.matchesFavorite(favoriteStreamUrls),
                                        isLastWatched = isTarget,
                                        isMoving = isMovingChannel,
                                        focusRequester = requester,
                                        onClick = { onChannelClick(channel) },
                                        onFocusChannel = { pendingPreviewChannelId = channel.id },
                                        onLongPressMenu = { onOpenChannelMenu(channel, fromFavorites) },
                                        onMoveUp = onMoveUp,
                                        onMoveDown = onMoveDown,
                                        onMoveToTop = onMoveToTop,
                                        onMoveToBottom = onMoveToBottom,
                                        onConfirmMove = onConfirmMove,
                                        onCancelMove = onCancelMove,
                                        onNavigateToGroups = {
                                            focusSelectedGroup()
                                        },
                                        onNavigateToEpgGrid = onOpenEpgGrid,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Search Overlay (triggered from Side Menu)
            if (showSearchOverlay) {
                TvSearchOverlay(
                    channels = loaded.channels,
                    epgByChannelId = epgByChannelId,
                    favoriteStreamUrls = favoriteStreamUrls,
                    nowEpochMs = nowEpochMs,
                    initialQuery = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSelectChannel = { ch ->
                        showSearchOverlay = false
                        onChannelClick(ch)
                    },
                    onDismiss = {
                        showSearchOverlay = false
                        runCatching { sideMenuFocus.requestFocus() }
                    },
                )
            }

            // Subtle banner when user selects Movies/Series without an Xtream account
            if (showVodHint) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(R.string.tv_vod_requires_xtream),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }

    if (showSettingsOverlay) {
        TvSettingsOverlay(
            livePreviewEnabled = livePreviewEnabled,
            channelMergeMode = channelMergeMode,
            hiddenCount = hiddenCount,
            canOpenMultiView = loaded.channels.size >= 2,
            canOpenEpgGrid = loaded.channels.isNotEmpty(),
            onOpenEpgGrid = onOpenEpgGrid,
            onOpenEpgSources = onOpenEpgDialog,
            onOpenLayoutAndMergeSettings = onOpenLayoutSettingsDialog,
            onToggleLivePreview = onToggleLivePreview,
            onOpenMultiView = onOpenMultiView,
            onReloadPlaylist = onReload,
            onOpenChangeSource = onOpenChangeUrlSheet,
            onOpenBufferSettings = onOpenBufferSettings,
            onOpenLanguageDialog = onOpenLanguageDialog,
            onOpenAppearance = onOpenAppearance,
            onOpenAbout = onOpenAbout,
            onDismiss = {
                showSettingsOverlay = false
                runCatching { sideMenuFocus.requestFocus() }
            },
        )
    }
}
