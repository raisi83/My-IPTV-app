package com.example.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.model.ChannelMergeMode
import com.example.model.ChannelPlayerEngine
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.HomeSection
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import com.example.model.matchesFavorite
import com.example.model.resolveGroupDisplayName
import com.example.ui.theme.LocalAppearanceSettings
import com.example.ui.tv.TvEpgGridMath
import com.example.ui.tv.TvLiveChannelRow
import com.example.ui.tv.TvLiveGroupRow
import com.example.ui.tv.TvLiveTopHero
import com.example.ui.tv.TvNavItem
import com.example.ui.tv.TvSearchOverlay
import com.example.ui.tv.TvSettingsOverlay
import com.example.ui.tv.TvSideMenu
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TiviMate-style Android TV Live screen matching the user's reference photo:
 * - Narrow collapsible left side menu (Search, TV, Movies, Series, Settings)
 * - Top hero area: muted rounded live preview + bordered focused programme panel
 * - Two crisp high-contrast columns: Groups (with counts & "+ New category") and
 *   Channels + inline mini-EPG timeline with date/time markers
 * - Strict one-level-up Back navigation and automatic focus restoration
 */
@Composable
internal fun TvLoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    isTvDevice: Boolean,
    selectedGroup: String?,
    searchQuery: String,
    favoriteStreamUrls: Set<String>,
    favoriteOrderedUrls: List<String> = emptyList(),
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
    customCategories: Set<String> = emptySet(),
    categoryRenames: Map<String, String> = emptyMap(),
    onToggleLivePreview: () -> Unit = {},
    onSelectSection: (HomeSection) -> Unit = {},
    onReload: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onClearEpgCache: (() -> Unit)? = null,
    onOpenEpgGrid: () -> Unit = {},
    onOpenPlaybackSettings: (() -> Unit)? = null,
    onOpenCategoryFilter: (() -> Unit)? = null,
    onOpenBufferSettings: () -> Unit = {},
    onOpenBrightness: (() -> Unit)? = null,
    onOpenChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenBackupRestore: (() -> Unit)? = null,
    onOpenTestAllServers: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    onOpenLayoutSettingsDialog: () -> Unit,
    onOpenCreateCategoryDialog: (() -> Unit)? = null,
    playbackSummary: String? = null,
    bufferSummary: String? = null,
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
    val appearance = LocalAppearanceSettings.current
    val favoriteCount = remember(loaded.channels, favoriteStreamUrls) {
        loaded.channels.count { it.matchesFavorite(favoriteStreamUrls) }
    }
    val visibleChannels = remember(loaded.channels, selectedGroup, searchQuery, favoriteStreamUrls, favoriteOrderedUrls) {
        MainViewModel.filteredChannels(
            channels = loaded.channels,
            selectedGroup = selectedGroup,
            searchQuery = searchQuery,
            favoriteStreamUrls = favoriteStreamUrls,
            favoriteOrderedUrls = favoriteOrderedUrls,
        )
    }

    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()

    val sideMenuFocus = remember { FocusRequester() }
    val selectedGroupFocus = remember { FocusRequester() }
    val targetChannelRequester = remember { FocusRequester() }
    val firstChannelRequester = remember { FocusRequester() }
    val moveChannelRequester = remember { FocusRequester() }
    val moveCategoryRequester = remember { FocusRequester() }
    val selectionBarStartFocus = remember { FocusRequester() }
    val selectionBarExitFocus = remember { FocusRequester() }
    val heroPreviewFocus = remember { FocusRequester() }
    val heroGuideFocus = remember { FocusRequester() }
    val managementButtonFocus = remember { FocusRequester() }

    var showSearchOverlay by remember { mutableStateOf(false) }
    var showSettingsOverlay by remember { mutableStateOf(false) }
    var showVodHint by remember { mutableStateOf(false) }
    var channelsHaveFocus by remember { mutableStateOf(false) }
    var groupsHaveFocus by remember { mutableStateOf(false) }

    val numberById = remember(visibleChannels) {
        visibleChannels.mapIndexed { idx, ch -> ch.id to (idx + 1) }.toMap()
    }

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

    LaunchedEffect(Unit) {
        delay(100L)
        if (!restoreChannelFocus) {
            val hasTarget = lastFocusedChannelId != null && visibleChannels.any { it.id == lastFocusedChannelId }
            runCatching {
                if (hasTarget) targetChannelRequester.requestFocus() else firstChannelRequester.requestFocus()
            }
        }
    }

    LaunchedEffect(showVodHint) {
        if (showVodHint) {
            delay(3_000L)
            showVodHint = false
        }
    }

    BackHandler(enabled = activeMoveTarget != null) {
        onCancelMove()
    }
    BackHandler(enabled = activeMoveTarget == null && !showSearchOverlay && !showSettingsOverlay && (selectedItemCount > 0 || isManagementMode)) {
        if (isManagementMode) onExitManagementMode() else onClearSelection()
    }
    BackHandler(enabled = activeMoveTarget == null && selectedItemCount == 0 && !isManagementMode && showSearchOverlay) {
        showSearchOverlay = false
        runCatching { sideMenuFocus.requestFocus() }
    }
    BackHandler(enabled = activeMoveTarget == null && selectedItemCount == 0 && !isManagementMode && !showSearchOverlay && showSettingsOverlay) {
        showSettingsOverlay = false
        runCatching { sideMenuFocus.requestFocus() }
    }
    BackHandler(enabled = activeMoveTarget == null && selectedItemCount == 0 && !isManagementMode && !showSearchOverlay && !showSettingsOverlay && channelsHaveFocus) {
        focusSelectedGroup()
    }
    BackHandler(enabled = activeMoveTarget == null && selectedItemCount == 0 && !isManagementMode && !showSearchOverlay && !showSettingsOverlay && !channelsHaveFocus && groupsHaveFocus) {
        runCatching { sideMenuFocus.requestFocus() }
    }

    val activeNavItem = when {
        showSearchOverlay -> TvNavItem.SEARCH
        showSettingsOverlay -> TvNavItem.SETTINGS
        activeSection == HomeSection.MOVIES -> TvNavItem.MOVIES
        activeSection == HomeSection.SERIES -> TvNavItem.SERIES
        else -> TvNavItem.TV
    }

    val dateTimeHeader = remember(nowEpochMs / 60_000L) {
        if (nowEpochMs > 0L) {
            SimpleDateFormat("EEE, MMM d, HH:mm", Locale.getDefault()).format(Date(nowEpochMs))
        } else ""
    }
    val timelineLabels = remember(nowEpochMs / TvEpgGridMath.HALF_HOUR_MS) {
        if (nowEpochMs > 0L) {
            val start = TvEpgGridMath.floorToHalfHour(nowEpochMs)
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            Pair(fmt.format(Date(start)), fmt.format(Date(start + TvEpgGridMath.HALF_HOUR_MS)))
        } else Pair("", "")
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TvSideMenu(
            activeItem = activeNavItem,
            vodAvailable = showHomeSections,
            focusRequesterForActive = sideMenuFocus,
            onExitToContent = {
                if (showSearchOverlay) showSearchOverlay = false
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

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            val previewEpg = remember(epgByChannelId, activePreviewChannel?.id, nowEpochMs) {
                activePreviewChannel?.let { EpgNowNext.compute(epgByChannelId[it.id], nowEpochMs) }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                TvLiveTopHero(
                    channel = activePreviewChannel,
                    channelNumber = activePreviewChannel?.let { numberById[it.id] },
                    epgNowNext = previewEpg,
                    isFavorite = activePreviewChannel?.matchesFavorite(favoriteStreamUrls) == true,
                    livePreviewEnabled = livePreviewEnabled,
                    onWatchFullscreen = onChannelClick,
                    onOpenEpgGrid = onOpenEpgGrid,
                    nowEpochMs = nowEpochMs,
                    categoryRenames = categoryRenames,
                    previewFocusRequester = heroPreviewFocus,
                    guideFocusRequester = heroGuideFocus,
                    onNavigateDownStart = if (showCheckboxes && activeMoveTarget == null) {
                        { runCatching { selectionBarStartFocus.requestFocus() } }
                    } else null,
                    onNavigateDownEnd = if (showCheckboxes && activeMoveTarget == null) {
                        { runCatching { selectionBarExitFocus.requestFocus() } }
                    } else null,
                    modifier = Modifier.weight(if (livePreviewEnabled) 0.36f else 0.24f),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                )

                if (activeMoveTarget != null) {
                    MoveModeBanner(
                        target = activeMoveTarget,
                        isTvDevice = isTvDevice,
                        onConfirm = onConfirmMove,
                        onCancel = onCancelMove,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                        firstFocusRequester = selectionBarStartFocus,
                        exitFocusRequester = selectionBarExitFocus,
                        onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                        onNavigateDown = focusSelectedGroup,
                        onNavigateDownFromExit = { runCatching { managementButtonFocus.requestFocus() } },
                        onNavigateUp = if (livePreviewEnabled) {
                            { runCatching { heroPreviewFocus.requestFocus() } }
                        } else {
                            { runCatching { heroGuideFocus.requestFocus() } }
                        },
                        onNavigateUpFromExit = { runCatching { heroGuideFocus.requestFocus() } },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                // Bottom 2-column split: Groups + Channels (with inline EPG timeline matching photo)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (livePreviewEnabled) 0.64f else 0.76f),
                ) {
                    // Groups Column
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.25f)
                            .widthIn(min = 180.dp, max = 270.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .onFocusChanged { groupsHaveFocus = it.hasFocus },
                    ) {
                        LazyColumn(
                            state = groupListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("tv_groups_list"),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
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
                                        onNavigateToChannels = focusChannels,
                                        onNavigateUp = if (showCheckboxes && activeMoveTarget == null) {
                                            { runCatching { selectionBarStartFocus.requestFocus() } }
                                        } else null,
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
                                    onNavigateToChannels = focusChannels,
                                    onNavigateUp = if (favoriteCount == 0 && showCheckboxes && activeMoveTarget == null) {
                                        { runCatching { selectionBarStartFocus.requestFocus() } }
                                    } else null,
                                )
                            }
                            items(loaded.groups, key = { it.title }) { group ->
                                val isMovingGroup = (activeMoveTarget as? MoveTarget.CategoryMove)?.groupTitle == group.title
                                val shownTitle = displayGroupTitle(resolveGroupDisplayName(group.title, categoryRenames))
                                TvLiveGroupRow(
                                    title = shownTitle,
                                    count = group.channels.size,
                                    isSelected = selectedGroup == group.title,
                                    isCustom = group.title in customCategories,
                                    isMoving = isMovingGroup,
                                    selectionPriority = selectedCategoryPriorities[group.title],
                                    showCheckbox = showCheckboxes,
                                    isChecked = selectedCategoryPriorities.containsKey(group.title),
                                    engineOverride = categoryPlayerEngines[group.title],
                                    focusRequester = when {
                                        isMovingGroup -> moveCategoryRequester
                                        selectedGroup == group.title -> selectedGroupFocus
                                        else -> null
                                    },
                                    onClick = {
                                        if (isManagementMode) {
                                            onToggleCategorySelection(group.title)
                                        } else {
                                            onGroupSelected(group.title)
                                        }
                                    },
                                    onLongPressMenu = { onOpenCategoryMenu(group.title) },
                                    onMoveUp = onMoveUp,
                                    onMoveDown = onMoveDown,
                                    onMoveToTop = onMoveToTop,
                                    onMoveToBottom = onMoveToBottom,
                                    onConfirmMove = onConfirmMove,
                                    onCancelMove = onCancelMove,
                                    onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                                    onNavigateToChannels = {
                                        if (isManagementMode && selectedGroup != group.title) {
                                            onGroupSelected(group.title)
                                        }
                                        focusChannels()
                                    },
                                )
                            }
                            if (onOpenCreateCategoryDialog != null) {
                                item(key = "__tv_create_group__") {
                                    TvCreateCategoryRow(
                                        onClick = onOpenCreateCategoryDialog,
                                        onNavigateToSideMenu = { runCatching { sideMenuFocus.requestFocus() } },
                                        onNavigateToChannels = focusChannels,
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    )

                    // Channels + Inline Mini-EPG Column
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.75f)
                            .background(MaterialTheme.colorScheme.background)
                            .onFocusChanged { channelsHaveFocus = it.hasFocus },
                    ) {
                        // Header row: Date/time (or group name) on left, timeline markers on right
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = if (appearance.showInlineGuide) Modifier.weight(0.47f) else Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (appearance.showClock && dateTimeHeader.isNotEmpty()) {
                                        dateTimeHeader
                                    } else {
                                        selectedGroup?.let { displayGroupTitle(resolveGroupDisplayName(it, categoryRenames)) }
                                            ?: stringResource(R.string.tv_all_channels)
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        textDirection = TextDirection.Content,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!appearance.showInlineGuide) {
                                    Text(
                                        text = stringResource(R.string.channels_count_format, visibleChannels.size),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (appearance.showInlineGuide) {
                                Row(
                                    modifier = Modifier.weight(0.53f),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = timelineLabels.first,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            textDirection = TextDirection.Ltr,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(0.68f).padding(start = 6.dp),
                                    )
                                    Text(
                                        text = timelineLabels.second,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            textDirection = TextDirection.Ltr,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(0.32f).padding(start = 6.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = onToggleManagementMode,
                                modifier = Modifier
                                    .focusRequester(managementButtonFocus)
                                    .onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown &&
                                            event.key == Key.DirectionUp &&
                                            showCheckboxes &&
                                            activeMoveTarget == null
                                        ) {
                                            runCatching { selectionBarExitFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .dpadIconFocusRing()
                                    .testTag("tv_management_mode_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Checklist,
                                    contentDescription = stringResource(
                                        if (isManagementMode) R.string.management_mode_exit_cd else R.string.management_mode_toggle_cd
                                    ),
                                    tint = if (showCheckboxes) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        )

                        if (visibleChannels.isEmpty()) {
                            EmptyFilterMatchesState(
                                iconSize = 36.dp,
                                outerPadding = 24.dp,
                                onClearFilters = onClearFilters,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            val visibleChannelKeys = remember(visibleChannels) {
                                val seen = HashMap<String, Int>(visibleChannels.size)
                                ArrayList<String>(visibleChannels.size).apply {
                                    for (ch in visibleChannels) {
                                        val count = seen.getOrDefault(ch.id, 0)
                                        seen[ch.id] = count + 1
                                        add(if (count == 0) ch.id else "${ch.id}__dup_$count")
                                    }
                                }
                            }
                            LazyColumn(
                                state = channelListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("channel_list"),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                itemsIndexed(
                                    items = visibleChannels,
                                    key = { index, ch -> visibleChannelKeys.getOrNull(index) ?: "${ch.id}__$index" },
                                ) { index, channel ->
                                    val isTarget = channel.id == lastFocusedChannelId
                                    val fromFavorites = selectedGroup == FAVORITES_GROUP_KEY
                                    val moveTarget = activeMoveTarget as? MoveTarget.ChannelMove
                                    val isMovingChannel = moveTarget != null &&
                                        moveTarget.channelId == channel.id &&
                                        moveTarget.isFavorites == fromFavorites
                                    val requester = when {
                                        isMovingChannel -> moveChannelRequester
                                        isTarget -> targetChannelRequester
                                        channel.id == entryChannelId -> firstChannelRequester
                                        else -> null
                                    }
                                    val toggleMode = !fromFavorites &&
                                        (showCheckboxes || hasSelectedChannelsInCurrentGroup || selectedChannelPriorities.isNotEmpty())
                                    TvLiveChannelRow(
                                        channelNumber = index + 1,
                                        channel = channel,
                                        epgNowNext = remember(epgByChannelId, channel.id, nowEpochMs) {
                                            EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                                        },
                                        isFavorite = channel.matchesFavorite(favoriteStreamUrls),
                                        isLastWatched = isTarget,
                                        isMoving = isMovingChannel,
                                        selectionPriority = if (fromFavorites) null else selectedChannelPriorities[channel.id],
                                        showCheckbox = !fromFavorites && showCheckboxes,
                                        isChecked = !fromFavorites && selectedChannelPriorities.containsKey(channel.id),
                                        engineOverride = channelPlayerEngineById[channel.id],
                                        focusRequester = requester,
                                        onClick = {
                                            if (toggleMode) {
                                                onToggleChannelSelection(channel)
                                            } else {
                                                onChannelClick(channel)
                                            }
                                        },
                                        onFocusChannel = { pendingPreviewChannelId = channel.id },
                                        onLongPressMenu = { onOpenChannelMenu(channel, fromFavorites) },
                                        onMoveUp = onMoveUp,
                                        onMoveDown = onMoveDown,
                                        onMoveToTop = onMoveToTop,
                                        onMoveToBottom = onMoveToBottom,
                                        onConfirmMove = onConfirmMove,
                                        onCancelMove = onCancelMove,
                                        onNavigateToGroups = focusSelectedGroup,
                                        onNavigateToEpgGrid = onOpenEpgGrid,
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
            onClearEpgCache = onClearEpgCache,
            onOpenLayoutAndMergeSettings = onOpenLayoutSettingsDialog,
            onOpenCreateCategory = onOpenCreateCategoryDialog,
            onToggleLivePreview = onToggleLivePreview,
            onOpenMultiView = onOpenMultiView,
            onReloadPlaylist = onReload,
            onOpenChangeSource = onOpenChangeUrlSheet,
            onOpenPlaybackSettings = onOpenPlaybackSettings,
            onOpenCategoryFilter = onOpenCategoryFilter,
            onOpenBufferSettings = onOpenBufferSettings,
            onOpenBrightness = onOpenBrightness,
            onOpenLanguageDialog = onOpenLanguageDialog,
            onOpenAppearance = onOpenAppearance,
            onOpenBackupRestore = onOpenBackupRestore,
            onOpenTestAllServers = onOpenTestAllServers,
            onOpenAbout = onOpenAbout,
            playbackSummary = playbackSummary,
            bufferSummary = bufferSummary,
            epgChannelsCount = epgByChannelId.size,
            onDismiss = {
                showSettingsOverlay = false
                runCatching { sideMenuFocus.requestFocus() }
            },
        )
    }
}

@Composable
private fun TvCreateCategoryRow(
    onClick: () -> Unit,
    onNavigateToSideMenu: () -> Unit,
    onNavigateToChannels: () -> Unit,
) {
    val appearance = LocalAppearanceSettings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var isFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(appearance.listDensity.groupRowHeightDp.dp)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionLeft -> {
                        if (isRtl) onNavigateToChannels() else onNavigateToSideMenu()
                        true
                    }
                    Key.DirectionRight -> {
                        if (isRtl) onNavigateToSideMenu() else onNavigateToChannels()
                        true
                    }
                    else -> false
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag("tv_create_category_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CreateNewFolder,
            contentDescription = null,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(appearance.scaledIconDp(18).dp),
        )
        Text(
            text = stringResource(R.string.create_category_title),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
