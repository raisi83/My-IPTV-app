package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.ChannelPlayerEngine
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.HiddenCategoryItem
import com.example.model.HiddenChannelItem
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.MovePlacement
import com.example.model.MoveTarget
import com.example.model.PlaylistLayout
import com.example.model.PlaylistUiState
import com.example.model.SelectionEntry
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import com.example.parser.ChannelMerger
import com.example.storage.PlaylistLayoutStore
import com.example.util.StartupTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Result of applying a [PlaylistLayout] and [ChannelMergeMode] to a playlist's raw channels.
 */
data class AppliedPlaylistLayout(
    val visibleCategories: List<String>,
    val hiddenCategories: List<HiddenCategoryItem>,
    val hiddenChannels: List<HiddenChannelItem>,
    val hasCustomLayout: Boolean,
    val customCategories: Set<String>,
    val categoryRenames: Map<String, String>,
    val channelSortMode: ChannelSortMode,
    val groupSortMode: GroupSortMode,
    val removeNamePrefixes: Boolean,
    val mergedGroups: List<ChannelGroup>,
    val mergedChannels: List<Channel>,
    val selectedChannelPriorities: Map<String, Int> = emptyMap(),
    val selectedCategoryPriorities: Map<String, Int> = emptyMap(),
    val selectedItemCount: Int = 0,
    val selectedChannelCount: Int = 0,
    val selectedCategoryCount: Int = 0,
    val channelPlayerEngineById: Map<String, ChannelPlayerEngine> = emptyMap(),
    val categoryPlayerEngines: Map<String, ChannelPlayerEngine> = emptyMap(),
)

/**
 * Owns per-playlist layout state, channel/category management, move mode, menus,
 * sorting, prefix cleanup, merge-mode reapplication, and layout persistence.
 *
 * Heavy layout application, SHA-256 hashing, and channel merging run off the main
 * thread with a per-playlist hash cache and latest-wins coalescing so rapid edits
 * and D-pad moves never freeze or crash the app.
 */
class ChannelLayoutController(
    private val layoutStore: PlaylistLayoutStore,
    private val scope: CoroutineScope,
    private val hashOf: (String) -> String,
    private val readState: () -> MainUiState,
    private val updateState: ((MainUiState) -> MainUiState) -> Unit,
    private val saveMergeMode: suspend (ChannelMergeMode) -> Unit,
) {
    private val stateLock = Any()
    private val mutationMutex = Mutex()
    private val persistLock = Any()

    private var currentPlaylistKey: String? = null
    private var rawChannels: List<Channel> = emptyList()
    private var currentLayout: PlaylistLayout = PlaylistLayout()
    private var moveOriginalLayout: PlaylistLayout? = null
    private var hashCache: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    private var playlistGeneration: Long = 0L
    private var layoutRevision: Long = 0L

    // Cached move-session ordering so rapid D-pad Up/Down presses never re-hash or re-merge
    private var moveSessionGroup: String? = null
    private var moveSessionChannelHash: String? = null
    private var moveSessionHashes: List<String>? = null
    private var moveSessionCategories: List<String>? = null
    private var selectionState: SelectionPriorityState = SelectionPriorityState.EMPTY

    private var applyJob: Job? = null
    private var persistJob: Job? = null
    private var pendingPersist: Pair<String, PlaylistLayout>? = null

    /**
     * Loads the saved layout for the given playlist, applies it together with [mergeMode],
     * stores it as the active layout, and returns the derived groups/channels/metadata.
     */
    suspend fun loadAndApplyPlaylist(
        sourceMode: LoginSourceMode,
        playlistKeySource: String,
        channels: List<Channel>,
        mergeMode: ChannelMergeMode,
    ): AppliedPlaylistLayout {
        val playlistKey = layoutStore.computePlaylistKey(
            sourceMode = sourceMode,
            playlistUrl = playlistKeySource,
        )
        val layoutLoadStartNs = StartupTiming.startMs()
        val loadedLayout = withContext(Dispatchers.IO) {
            layoutStore.load(playlistKey)
        }
        StartupTiming.log(
            stage = "layout_store_load",
            durationMs = StartupTiming.elapsedMs(layoutLoadStartNs),
            details = "customized=${loadedLayout.isCustomized}",
        )
        val newHashCache = ConcurrentHashMap<String, String>()
        val cachedHasher: (String) -> String = { url -> cachedHashOf(newHashCache, url) }
        val (applied, mergedGroups, mergedChannels) = withContext(Dispatchers.Default) {
            val applyStartNs = StartupTiming.startMs()
            val layoutApplied = loadedLayout.applyTo(channels, cachedHasher)
            StartupTiming.log(
                stage = "layout_applyTo",
                durationMs = StartupTiming.elapsedMs(applyStartNs),
                details = "rawChannels=${channels.size}, customized=${loadedLayout.isCustomized}",
            )
            val mergeStartNs = StartupTiming.startMs()
            val groups = ChannelMerger.mergeGroups(layoutApplied.visibleGroups, mergeMode)
            val merged = groups.flatMap { it.channels }
            StartupTiming.log(
                stage = "channel_merger",
                durationMs = StartupTiming.elapsedMs(mergeStartNs),
                details = "mode=${mergeMode.name}, mergedChannels=${merged.size}, groups=${groups.size}",
            )
            Triple(layoutApplied, groups, merged)
        }
        val restoredSelection = SelectionPriorityState(loadedLayout.selectionOrderEntries)
        val (restoredChannelPriorities, restoredEngineById) = withContext(Dispatchers.Default) {
            val priorities = restoredSelection.toChannelPriorityMap(mergedGroups, cachedHasher)
            val engines = computeChannelPlayerEngineById(loadedLayout, mergedGroups, cachedHasher)
            priorities to engines
        }
        val restoredCategoryPriorities = restoredSelection.toCategoryPriorityMap()
        val restoredChannelCount = restoredSelection.selectedChannelsInOrder.size
        val restoredCategoryCount = restoredSelection.selectedCategoriesInOrder.size
        synchronized(stateLock) {
            applyJob?.cancel()
            applyJob = null
            playlistGeneration++
            layoutRevision++
            currentPlaylistKey = playlistKey
            rawChannels = channels
            currentLayout = loadedLayout
            hashCache = newHashCache
            selectionState = restoredSelection
            moveOriginalLayout = null
            clearMoveSessionLocked()
        }
        return AppliedPlaylistLayout(
            visibleCategories = applied.visibleCategories,
            hiddenCategories = applied.hiddenCategories,
            hiddenChannels = applied.hiddenChannels,
            hasCustomLayout = loadedLayout.isCustomized,
            customCategories = loadedLayout.customCategories.toSet(),
            categoryRenames = loadedLayout.categoryRenames,
            channelSortMode = loadedLayout.channelSortMode,
            groupSortMode = loadedLayout.groupSortMode,
            removeNamePrefixes = loadedLayout.removeNamePrefixes,
            mergedGroups = mergedGroups,
            mergedChannels = mergedChannels,
            selectedChannelPriorities = restoredChannelPriorities,
            selectedCategoryPriorities = restoredCategoryPriorities,
            selectedItemCount = restoredSelection.entries.size,
            selectedChannelCount = restoredChannelCount,
            selectedCategoryCount = restoredCategoryCount,
            channelPlayerEngineById = restoredEngineById,
            categoryPlayerEngines = loadedLayout.categoryPlayerEngines,
        )
    }

    fun openChannelMenu(channel: Channel) {
        if (readState().activeMoveTarget != null) return
        updateState {
            it.copy(
                channelMenuTarget = channel,
                categoryMenuTarget = null,
            )
        }
    }

    fun dismissChannelMenu() {
        updateState { it.copy(channelMenuTarget = null) }
    }

    fun openCategoryMenu(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || readState().activeMoveTarget != null) return
        updateState {
            it.copy(
                categoryMenuTarget = groupTitle,
                channelMenuTarget = null,
            )
        }
    }

    fun dismissCategoryMenu() {
        updateState { it.copy(categoryMenuTarget = null) }
    }

    fun openMoveToCategoryDialog(channel: Channel) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = channel,
            )
        }
    }

    fun dismissMoveToCategoryDialog() {
        updateState { it.copy(moveToCategoryTarget = null) }
    }

    fun startMoveChannel(channel: Channel) {
        val cache = synchronized(stateLock) { hashCache }
        val hash = cachedHashOf(cache, channel.streamUrl)
        val groupChannelsSnapshot = (readState().playlistState as? PlaylistUiState.Loaded)
            ?.groups
            ?.firstOrNull { it.title == channel.groupTitle }
            ?.channels
        val generation = synchronized(stateLock) {
            moveOriginalLayout = currentLayout
            clearMoveSessionLocked()
            moveSessionGroup = channel.groupTitle
            moveSessionChannelHash = hash
            playlistGeneration
        }
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.ChannelMove(
                    channelId = channel.id,
                    channelHash = hash,
                    groupTitle = channel.groupTitle,
                ),
            )
        }
        if (groupChannelsSnapshot != null) {
            scope.launch(Dispatchers.Default) {
                mutationMutex.withLock {
                    if (synchronized(stateLock) { playlistGeneration != generation }) return@withLock
                    val computedHashes = groupChannelsSnapshot.map { cachedHashOf(cache, it.streamUrl) }
                    synchronized(stateLock) {
                        if (
                            playlistGeneration == generation &&
                            moveSessionGroup == channel.groupTitle &&
                            moveSessionChannelHash == hash &&
                            moveSessionHashes == null
                        ) {
                            moveSessionHashes = computedHashes
                        }
                    }
                }
            }
        }
    }

    fun startMoveCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        val visibleCats = readState().visibleCategories
        synchronized(stateLock) {
            moveOriginalLayout = currentLayout
            clearMoveSessionLocked()
            moveSessionCategories = visibleCats.toList()
        }
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.CategoryMove(groupTitle = groupTitle),
            )
        }
    }

    fun moveActiveItem(delta: Int) {
        if (delta == 0) return
        val target = readState().activeMoveTarget ?: return
        scope.launch(Dispatchers.Default) {
            executeMove(target = target, delta = delta, toEdgeTop = null)
        }
    }

    fun moveActiveItemToEdge(toTop: Boolean) {
        val target = readState().activeMoveTarget ?: return
        scope.launch(Dispatchers.Default) {
            executeMove(target = target, delta = null, toEdgeTop = toTop)
        }
    }

    private suspend fun executeMove(
        target: MoveTarget,
        delta: Int?,
        toEdgeTop: Boolean?,
    ) {
        mutationMutex.withLock {
            val state = readState()
            if (state.activeMoveTarget != target) return@withLock
            val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock

            when (target) {
                is MoveTarget.ChannelMove -> {
                    val (generation, cache, sessionHashes, layoutBefore) = synchronized(stateLock) {
                        MoveChannelSnapshot(
                            generation = playlistGeneration,
                            cache = hashCache,
                            hashes = if (
                                moveSessionGroup == target.groupTitle &&
                                moveSessionChannelHash == target.channelHash
                            ) {
                                moveSessionHashes
                            } else {
                                null
                            },
                            layout = currentLayout,
                        )
                    }
                    val group = loaded.groups.firstOrNull { it.title == target.groupTitle } ?: return@withLock
                    val currentHashes = sessionHashes ?: group.channels.map { cachedHashOf(cache, it.streamUrl) }
                    coroutineContext.ensureActive()

                    val currentIdx = currentHashes.indexOf(target.channelHash)
                    if (currentIdx == -1 || currentHashes.size < 2) return@withLock
                    val targetIdx = if (toEdgeTop != null) {
                        if (toEdgeTop) 0 else currentHashes.lastIndex
                    } else {
                        (currentIdx + (delta ?: 0)).coerceIn(0, currentHashes.lastIndex)
                    }
                    if (targetIdx == currentIdx) return@withLock

                    val nextLayout = PlaylistLayoutHelper.moveChannelWithHashes(
                        layout = layoutBefore,
                        currentHashes = currentHashes,
                        channelHash = target.channelHash,
                        groupTitle = target.groupTitle,
                        delta = targetIdx - currentIdx,
                    )
                    if (nextLayout == layoutBefore) return@withLock

                    val reorderedHashes = currentHashes.toMutableList().apply {
                        val moved = removeAt(currentIdx)
                        add(targetIdx, moved)
                    }
                    val revision = synchronized(stateLock) {
                        if (playlistGeneration != generation) return@withLock
                        currentLayout = nextLayout
                        moveSessionGroup = target.groupTitle
                        moveSessionChannelHash = target.channelHash
                        moveSessionHashes = reorderedHashes
                        ++layoutRevision
                    }

                    // Optimistically reorder only the affected group for instant, glitch-free TV movement
                    updateState { current ->
                        if (synchronized(stateLock) { playlistGeneration != generation || layoutRevision != revision }) {
                            return@updateState current
                        }
                        val currentLoaded = current.playlistState as? PlaylistUiState.Loaded ?: return@updateState current
                        val groupIdx = currentLoaded.groups.indexOfFirst { it.title == target.groupTitle }
                        if (groupIdx < 0) return@updateState current
                        val currentGroup = currentLoaded.groups[groupIdx]
                        if (currentIdx !in currentGroup.channels.indices || targetIdx !in currentGroup.channels.indices) {
                            return@updateState current
                        }
                        val reorderedChannels = currentGroup.channels.toMutableList().apply {
                            val moved = removeAt(currentIdx)
                            add(targetIdx, moved)
                        }
                        val nextGroups = currentLoaded.groups.toMutableList().apply {
                            set(groupIdx, currentGroup.copy(channels = reorderedChannels))
                        }
                        current.copy(
                            hasCustomLayout = nextLayout.isCustomized,
                            channelSortMode = nextLayout.channelSortMode,
                            playlistState = currentLoaded.copy(groups = nextGroups),
                        )
                    }
                }

                is MoveTarget.CategoryMove -> {
                    val (generation, sessionCats, layoutBefore) = synchronized(stateLock) {
                        Triple(
                            playlistGeneration,
                            moveSessionCategories,
                            currentLayout,
                        )
                    }
                    val currentCats = sessionCats ?: state.visibleCategories
                    val currentIdx = currentCats.indexOf(target.groupTitle)
                    if (currentIdx == -1 || currentCats.size < 2) return@withLock
                    val targetIdx = if (toEdgeTop != null) {
                        if (toEdgeTop) 0 else currentCats.lastIndex
                    } else {
                        (currentIdx + (delta ?: 0)).coerceIn(0, currentCats.lastIndex)
                    }
                    if (targetIdx == currentIdx) return@withLock

                    val nextLayout = PlaylistLayoutHelper.moveCategory(
                        layout = layoutBefore,
                        visibleCategories = currentCats,
                        groupTitle = target.groupTitle,
                        delta = targetIdx - currentIdx,
                    )
                    if (nextLayout == layoutBefore) return@withLock

                    val reorderedCats = currentCats.toMutableList().apply {
                        val moved = removeAt(currentIdx)
                        add(targetIdx, moved)
                    }
                    val revision = synchronized(stateLock) {
                        if (playlistGeneration != generation) return@withLock
                        currentLayout = nextLayout
                        moveSessionCategories = reorderedCats
                        ++layoutRevision
                    }

                    // Optimistically reorder only the category list for instant TV movement
                    updateState { current ->
                        if (synchronized(stateLock) { playlistGeneration != generation || layoutRevision != revision }) {
                            return@updateState current
                        }
                        val currentLoaded = current.playlistState as? PlaylistUiState.Loaded ?: return@updateState current
                        val groupIdx = currentLoaded.groups.indexOfFirst { it.title == target.groupTitle }
                        val nextGroups = if (groupIdx >= 0 && currentLoaded.groups.size >= 2) {
                            val targetGroupIdx = if (toEdgeTop != null) {
                                if (toEdgeTop) 0 else currentLoaded.groups.lastIndex
                            } else {
                                (groupIdx + (delta ?: 0)).coerceIn(0, currentLoaded.groups.lastIndex)
                            }
                            if (targetGroupIdx != groupIdx) {
                                currentLoaded.groups.toMutableList().apply {
                                    val moved = removeAt(groupIdx)
                                    add(targetGroupIdx, moved)
                                }
                            } else {
                                currentLoaded.groups
                            }
                        } else {
                            currentLoaded.groups
                        }
                        current.copy(
                            visibleCategories = reorderedCats,
                            hasCustomLayout = nextLayout.isCustomized,
                            groupSortMode = nextLayout.groupSortMode,
                            playlistState = currentLoaded.copy(groups = nextGroups),
                        )
                    }
                }
            }
        }
    }

    fun confirmMove() {
        if (readState().activeMoveTarget == null) return
        updateState { it.copy(activeMoveTarget = null) }
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                synchronized(stateLock) {
                    moveOriginalLayout = null
                    clearMoveSessionLocked()
                    currentLayout
                }
            }
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }

    fun cancelMove() {
        updateState { it.copy(activeMoveTarget = null) }
        scope.launch(Dispatchers.Default) {
            val shouldReapply = mutationMutex.withLock {
                synchronized(stateLock) {
                    val original = moveOriginalLayout
                    moveOriginalLayout = null
                    clearMoveSessionLocked()
                    if (original != null && original != currentLayout) {
                        currentLayout = original
                        layoutRevision++
                        true
                    } else {
                        false
                    }
                }
            }
            if (shouldReapply) {
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun hideChannel(channel: Channel) {
        updateState { it.copy(channelMenuTarget = null) }
        mutateAndApply { layout, cache ->
            val hash = cachedHashOf(cache, channel.streamUrl)
            PlaylistLayoutHelper.hideChannel(layout, hash)
        }
    }

    fun unhideChannel(channelHash: String) {
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.unhideChannel(layout, channelHash)
        }
    }

    fun hideCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        updateState { it.copy(categoryMenuTarget = null) }
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.hideCategory(layout, groupTitle)
        }
    }

    fun unhideCategory(groupTitle: String) {
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.unhideCategory(layout, groupTitle)
        }
    }

    fun moveChannelToCategory(
        channel: Channel,
        targetGroup: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        if (targetGroup == FAVORITES_GROUP_KEY || targetGroup.isBlank()) return
        if (targetGroup == channel.groupTitle && placement == MovePlacement.Bottom) return
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val (generation, cache, layoutBefore) = synchronized(stateLock) {
                    Triple(playlistGeneration, hashCache, currentLayout)
                }
                val hash = cachedHashOf(cache, channel.streamUrl)
                val loaded = readState().playlistState as? PlaylistUiState.Loaded
                val currentTargetHashes = loaded?.groups
                    ?.firstOrNull { it.title == targetGroup }
                    ?.channels
                    ?.map { cachedHashOf(cache, it.streamUrl) }
                    .orEmpty()
                val nextLayout = PlaylistLayoutHelper.moveChannelToCategory(
                    layout = layoutBefore,
                    channelHash = hash,
                    fromGroup = channel.groupTitle,
                    toGroup = targetGroup,
                    currentTargetHashes = currentTargetHashes,
                    placement = placement,
                )
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }

    fun openCreateCategoryDialog() {
        updateState { it.copy(showCreateCategoryDialog = true) }
    }

    fun dismissCreateCategoryDialog() {
        updateState { it.copy(showCreateCategoryDialog = false) }
    }

    fun createCategory(rawName: String) {
        updateState { it.copy(showCreateCategoryDialog = false) }
        val existingCategories = readState().visibleCategories
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.createCategory(
                layout = layout,
                rawName = rawName,
                existingCategories = existingCategories,
            )
        }
    }

    fun createCategoryAndMoveChannel(
        channel: Channel,
        rawName: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || trimmed == FAVORITES_GROUP_KEY) return
        val existingCategories = readState().visibleCategories
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val (generation, cache, layoutBefore) = synchronized(stateLock) {
                    Triple(playlistGeneration, hashCache, currentLayout)
                }
                val hash = cachedHashOf(cache, channel.streamUrl)
                val created = PlaylistLayoutHelper.createCategory(
                    layout = layoutBefore,
                    rawName = trimmed,
                    existingCategories = existingCategories,
                )
                val loaded = readState().playlistState as? PlaylistUiState.Loaded
                val targetHashes = loaded?.groups
                    ?.firstOrNull { it.title == trimmed }
                    ?.channels
                    ?.map { cachedHashOf(cache, it.streamUrl) }
                    .orEmpty()
                val moved = PlaylistLayoutHelper.moveChannelToCategory(
                    layout = created,
                    channelHash = hash,
                    fromGroup = channel.groupTitle,
                    toGroup = trimmed,
                    currentTargetHashes = targetHashes,
                    placement = placement,
                )
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = moved
                    layoutRevision++
                }
                moved
            }
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }

    fun deleteCustomCategory(groupTitle: String) {
        updateState { it.copy(categoryMenuTarget = null) }
        scope.launch(Dispatchers.Default) {
            val changedLayout = mutationMutex.withLock {
                val (generation, layoutBefore) = synchronized(stateLock) {
                    playlistGeneration to currentLayout
                }
                val nextLayout = PlaylistLayoutHelper.deleteCustomCategory(layoutBefore, groupTitle)
                if (nextLayout == layoutBefore) return@withLock null
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            if (changedLayout != null) {
                persistLayout(changedLayout)
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun openRenameCategoryDialog(groupTitle: String) {
        updateState {
            it.copy(
                categoryMenuTarget = null,
                renameCategoryTarget = groupTitle,
            )
        }
    }

    fun dismissRenameCategoryDialog() {
        updateState { it.copy(renameCategoryTarget = null) }
    }

    fun renameCategory(groupTitle: String, rawNewName: String) {
        updateState { it.copy(renameCategoryTarget = null) }
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.renameCategory(layout, groupTitle, rawNewName)
        }
    }

    fun openRenameChannelDialog(channel: Channel) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                renameChannelTarget = channel,
            )
        }
    }

    fun dismissRenameChannelDialog() {
        updateState { it.copy(renameChannelTarget = null) }
    }

    fun renameChannel(channel: Channel, rawNewName: String) {
        updateState { it.copy(renameChannelTarget = null) }
        mutateAndApply { layout, cache ->
            val hash = cachedHashOf(cache, channel.streamUrl)
            PlaylistLayoutHelper.renameChannel(layout, hash, rawNewName)
        }
    }

    fun setGroupSortMode(mode: GroupSortMode) {
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.setGroupSortMode(layout, mode)
        }
    }

    fun setChannelSortMode(mode: ChannelSortMode) {
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.setChannelSortMode(layout, mode)
        }
    }

    fun setRemoveNamePrefixes(enabled: Boolean) {
        mutateAndApply { layout, _ ->
            PlaylistLayoutHelper.setRemoveNamePrefixes(layout, enabled)
        }
    }

    fun openLayoutSettingsDialog() {
        updateState { it.copy(showLayoutSettingsDialog = true) }
    }

    fun dismissLayoutSettingsDialog() {
        updateState { it.copy(showLayoutSettingsDialog = false) }
    }

    fun setChannelMergeMode(mode: ChannelMergeMode) {
        if (readState().channelMergeMode == mode) return
        scope.launch {
            saveMergeMode(mode)
        }
        updateState {
            it.copy(
                channelMergeMode = mode,
                manualQualityTarget = null,
            )
        }
        val hasChannels = synchronized(stateLock) {
            layoutRevision++
            rawChannels.isNotEmpty()
        }
        if (hasChannels) {
            scheduleApplyCurrentLayout()
        }
    }

    fun onActiveGroupChanged(groupTitle: String?) {
        val hasExplicit = synchronized(stateLock) {
            SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selectionState, groupTitle)
        }
        updateState { it.copy(hasSelectedChannelsInCurrentGroup = hasExplicit) }
    }

    fun toggleManagementMode() {
        if (readState().isManagementMode) exitManagementMode() else enterManagementMode()
    }

    fun enterManagementMode() {
        updateState {
            it.copy(
                isManagementMode = true,
                channelMenuTarget = null,
                categoryMenuTarget = null,
            )
        }
    }

    fun exitManagementMode() {
        updateState {
            it.copy(
                isManagementMode = false,
                isBatchMoveToCategoryOpen = false,
                showBatchEngineDialog = false,
                showConfirmDeleteDialog = false,
                showBatchSortDialog = false,
            )
        }
        clearSelection()
    }

    fun selectAllForCurrentScope() {
        val state = readState()
        val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
        if (realGroup != null) {
            selectAllChannelsInCurrentGroup()
        } else {
            selectAllCategories()
        }
    }

    fun invertSelectionForCurrentScope() {
        val state = readState()
        val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
        if (realGroup != null) {
            invertChannelSelectionInCurrentGroup()
        } else {
            invertCategorySelection()
        }
    }

    fun selectAllCategories() {
        val visibleCats = readState().visibleCategories.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
        if (visibleCats.isEmpty()) return
        applySelectionMutation { selBefore, _, _ ->
            val existing = selBefore.selectedCategoriesInOrder.toHashSet()
            val added = visibleCats.filter { it !in existing }.map { SelectionEntry.CategoryItem(it) }
            SelectionPriorityState(selBefore.entries + added)
        }
    }

    fun invertCategorySelection() {
        val visibleCats = readState().visibleCategories.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
        if (visibleCats.isEmpty()) return
        val visibleSet = visibleCats.toHashSet()
        applySelectionMutation { selBefore, _, _ ->
            val checkedCats = selBefore.selectedCategoriesInOrder.toHashSet()
            val kept = selBefore.entries.filterNot { entry ->
                entry is SelectionEntry.CategoryItem && entry.groupTitle in visibleSet && entry.groupTitle in checkedCats
            }
            val added = visibleCats.filter { it !in checkedCats }.map { SelectionEntry.CategoryItem(it) }
            SelectionPriorityState(kept + added)
        }
    }

    fun selectAllChannelsInCurrentGroup() {
        val state = readState()
        val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY } ?: return
        val group = (state.playlistState as? PlaylistUiState.Loaded)?.groups
            ?.firstOrNull { it.title == realGroup } ?: return
        if (group.channels.isEmpty()) return
        applySelectionMutation { selBefore, _, cache ->
            val existingHashes = selBefore.selectedChannelsInOrder.map { it.channelHash }.toHashSet()
            val added = ArrayList<SelectionEntry>(group.channels.size)
            for (channel in group.channels) {
                val hash = cachedHashOf(cache, channel.streamUrl)
                if (existingHashes.add(hash)) {
                    added.add(SelectionEntry.ChannelItem(channelHash = hash, channelId = channel.id, groupTitle = realGroup))
                }
            }
            SelectionPriorityState(selBefore.entries + added)
        }
    }

    fun invertChannelSelectionInCurrentGroup() {
        val state = readState()
        val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY } ?: return
        val group = (state.playlistState as? PlaylistUiState.Loaded)?.groups
            ?.firstOrNull { it.title == realGroup } ?: return
        if (group.channels.isEmpty()) return
        applySelectionMutation { selBefore, _, cache ->
            val groupHashes = group.channels.associate { cachedHashOf(cache, it.streamUrl) to it }
            val checkedHashes = selBefore.selectedChannelsInOrder
                .filter { it.channelHash in groupHashes }
                .map { it.channelHash }
                .toHashSet()
            val kept = selBefore.entries.filterNot { entry ->
                entry is SelectionEntry.ChannelItem && entry.channelHash in checkedHashes
            }
            val added = ArrayList<SelectionEntry>()
            for (channel in group.channels) {
                val hash = cachedHashOf(cache, channel.streamUrl)
                if (hash !in checkedHashes) {
                    added.add(SelectionEntry.ChannelItem(channelHash = hash, channelId = channel.id, groupTitle = realGroup))
                }
            }
            SelectionPriorityState(kept + added)
        }
    }

    private fun applySelectionMutation(
        transform: (SelectionPriorityState, List<ChannelGroup>, ConcurrentHashMap<String, String>) -> SelectionPriorityState,
    ) {
        updateState { it.copy(channelMenuTarget = null, categoryMenuTarget = null) }
        scope.launch(Dispatchers.Default) {
            val (nextSelection, layoutToSave, chPriorities, catPriorities) = mutationMutex.withLock {
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                val groups = (readState().playlistState as? PlaylistUiState.Loaded)?.groups.orEmpty()
                val nextSel = transform(selBefore, groups, cache)
                val nextLayout = PlaylistLayoutHelper.setSelectionOrderEntries(layoutBefore, nextSel.entries)
                val chMap = nextSel.toChannelPriorityMap(groups) { url -> cachedHashOf(cache, url) }
                val catMap = nextSel.toCategoryPriorityMap()
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = nextSel
                    currentLayout = nextLayout
                    layoutRevision++
                }
                SelectionPublishResult(nextSel, nextLayout, chMap, catMap)
            }
            updateState { state ->
                state.copy(
                    selectedChannelPriorities = chPriorities,
                    selectedCategoryPriorities = catPriorities,
                    selectedItemCount = nextSelection.entries.size,
                    selectedChannelCount = nextSelection.selectedChannelsInOrder.size,
                    selectedCategoryCount = nextSelection.selectedCategoriesInOrder.size,
                    hasSelectedChannelsInCurrentGroup = SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(
                        nextSelection,
                        state.selectedGroup,
                    ),
                )
            }
            persistLayout(layoutToSave)
        }
    }

    fun toggleChannelSelection(channel: Channel) {
        applySelectionMutation { selBefore, _, cache ->
            val hash = cachedHashOf(cache, channel.streamUrl)
            selBefore.toggleChannel(
                channelHash = hash,
                channelId = channel.id,
                groupTitle = channel.groupTitle,
            )
        }
    }

    fun toggleCategorySelection(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || groupTitle.isBlank()) return
        applySelectionMutation { selBefore, _, _ ->
            selBefore.toggleCategory(groupTitle)
        }
    }

    fun clearSelection() {
        updateState {
            it.copy(
                isBatchMoveToCategoryOpen = false,
                showBatchEngineDialog = false,
                showConfirmDeleteDialog = false,
                pendingDeleteCount = 0,
                selectedChannelPriorities = emptyMap(),
                selectedCategoryPriorities = emptyMap(),
                selectedItemCount = 0,
                selectedChannelCount = 0,
                selectedCategoryCount = 0,
                hasSelectedChannelsInCurrentGroup = false,
            )
        }
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val (generation, layoutBefore) = synchronized(stateLock) {
                    playlistGeneration to currentLayout
                }
                if (layoutBefore.selectionOrderEntries.isEmpty() &&
                    synchronized(stateLock) { !selectionState.hasSelection }
                ) {
                    return@withLock null
                }
                val nextLayout = PlaylistLayoutHelper.setSelectionOrderEntries(layoutBefore, emptyList())
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            if (layoutToSave != null) {
                persistLayout(layoutToSave)
            }
        }
    }

    fun openBatchMoveToCategoryDialog() {
        val hasSel = synchronized(stateLock) { selectionState.hasSelection }
        if (!hasSel) return
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                moveToCategoryTarget = null,
                isBatchMoveToCategoryOpen = true,
            )
        }
    }

    fun dismissBatchMoveToCategoryDialog() {
        updateState { it.copy(isBatchMoveToCategoryOpen = false) }
    }

    fun moveSelectedToCategory(
        targetGroup: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) {
        updateState { it.copy(isBatchMoveToCategoryOpen = false) }
        val trimmed = targetGroup.trim()
        if (trimmed == FAVORITES_GROUP_KEY || trimmed.isBlank()) return
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val state = readState()
                val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock null
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                val resolved = SelectionPriorityResolver.resolveOrderedChannels(
                    state = selBefore,
                    visibleGroups = loaded.groups,
                    hashOf = { url -> cachedHashOf(cache, url) },
                    currentGroupScope = state.selectedGroup,
                )
                if (resolved.isEmpty()) return@withLock null
                val currentTargetHashes = loaded.groups
                    .firstOrNull { it.title == trimmed }
                    ?.channels
                    ?.map { cachedHashOf(cache, it.streamUrl) }
                    .orEmpty()
                val movedLayout = PlaylistLayoutHelper.moveChannelsToCategory(
                    layout = layoutBefore,
                    selectedChannels = resolved,
                    toGroup = trimmed,
                    currentTargetHashes = currentTargetHashes,
                    placement = placement,
                )
                val finalLayout = PlaylistLayoutHelper.setSelectionOrderEntries(movedLayout, emptyList())
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = finalLayout
                    layoutRevision++
                }
                finalLayout
            }
            updateState {
                it.copy(
                    selectedChannelPriorities = emptyMap(),
                    selectedCategoryPriorities = emptyMap(),
                    selectedItemCount = 0,
                    selectedChannelCount = 0,
                    selectedCategoryCount = 0,
                    hasSelectedChannelsInCurrentGroup = false,
                )
            }
            if (layoutToSave != null) {
                persistLayout(layoutToSave)
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun moveSelectedToCategory(targetGroup: String, placeAtTop: Boolean) =
        moveSelectedToCategory(targetGroup, if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom)

    fun createCategoryAndMoveSelected(
        rawName: String,
        placement: MovePlacement = MovePlacement.Bottom,
    ) {
        updateState { it.copy(isBatchMoveToCategoryOpen = false) }
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || trimmed == FAVORITES_GROUP_KEY) return
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val state = readState()
                val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock null
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                val resolved = SelectionPriorityResolver.resolveOrderedChannels(
                    state = selBefore,
                    visibleGroups = loaded.groups,
                    hashOf = { url -> cachedHashOf(cache, url) },
                    currentGroupScope = state.selectedGroup,
                )
                if (resolved.isEmpty()) return@withLock null
                val created = PlaylistLayoutHelper.createCategory(
                    layout = layoutBefore,
                    rawName = trimmed,
                    existingCategories = state.visibleCategories,
                )
                val targetHashes = loaded.groups
                    .firstOrNull { it.title == trimmed }
                    ?.channels
                    ?.map { cachedHashOf(cache, it.streamUrl) }
                    .orEmpty()
                val movedLayout = PlaylistLayoutHelper.moveChannelsToCategory(
                    layout = created,
                    selectedChannels = resolved,
                    toGroup = trimmed,
                    currentTargetHashes = targetHashes,
                    placement = placement,
                )
                val finalLayout = PlaylistLayoutHelper.setSelectionOrderEntries(movedLayout, emptyList())
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = finalLayout
                    layoutRevision++
                }
                finalLayout
            }
            updateState {
                it.copy(
                    selectedChannelPriorities = emptyMap(),
                    selectedCategoryPriorities = emptyMap(),
                    selectedItemCount = 0,
                    selectedChannelCount = 0,
                    selectedCategoryCount = 0,
                    hasSelectedChannelsInCurrentGroup = false,
                )
            }
            if (layoutToSave != null) {
                persistLayout(layoutToSave)
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun createCategoryAndMoveSelected(rawName: String, placeAtTop: Boolean) =
        createCategoryAndMoveSelected(rawName, if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom)

    fun moveSelectedItems(delta: Int) {
        if (delta == 0) return
        scope.launch(Dispatchers.Default) {
            executeBatchReorder(delta = delta, toEdgeTop = null)
        }
    }

    fun moveSelectedItemsToEdge(toTop: Boolean) {
        scope.launch(Dispatchers.Default) {
            executeBatchReorder(delta = null, toEdgeTop = toTop)
        }
    }

    private suspend fun executeBatchReorder(delta: Int?, toEdgeTop: Boolean?) {
        val layoutToSave = mutationMutex.withLock {
            val state = readState()
            val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock null
            val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
            }
            if (!selBefore.hasSelection) return@withLock null

            val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
            val explicitInGroup = SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selBefore, realGroup)

            val nextLayout = if (realGroup != null && explicitInGroup) {
                val group = loaded.groups.firstOrNull { it.title == realGroup } ?: return@withLock null
                val currentHashes = group.channels.map { cachedHashOf(cache, it.streamUrl) }
                val selectedHashes = SelectionPriorityResolver.resolveOrderedChannels(
                    state = selBefore,
                    visibleGroups = loaded.groups,
                    hashOf = { url -> cachedHashOf(cache, url) },
                    currentGroupScope = realGroup,
                ).map { it.channelHash }
                if (toEdgeTop != null) {
                    PlaylistLayoutHelper.moveSelectedChannelsToEdge(
                        layout = layoutBefore,
                        currentHashes = currentHashes,
                        selectedHashesInPriorityOrder = selectedHashes,
                        groupTitle = realGroup,
                        toTop = toEdgeTop,
                    )
                } else {
                    PlaylistLayoutHelper.moveSelectedChannels(
                        layout = layoutBefore,
                        currentHashes = currentHashes,
                        selectedHashesInPriorityOrder = selectedHashes,
                        groupTitle = realGroup,
                        delta = delta ?: 0,
                    )
                }
            } else {
                val selectedCategories = SelectionPriorityResolver.resolveOrderedCategories(selBefore)
                if (selectedCategories.isNotEmpty() && realGroup == null) {
                    if (toEdgeTop != null) {
                        PlaylistLayoutHelper.moveSelectedCategoriesToEdge(
                            layout = layoutBefore,
                            visibleCategories = state.visibleCategories,
                            selectedCategoriesInPriorityOrder = selectedCategories,
                            toTop = toEdgeTop,
                        )
                    } else {
                        PlaylistLayoutHelper.moveSelectedCategories(
                            layout = layoutBefore,
                            visibleCategories = state.visibleCategories,
                            selectedCategoriesInPriorityOrder = selectedCategories,
                            delta = delta ?: 0,
                        )
                    }
                } else {
                    // Fallback: if single target group has explicit channels selected, reorder them inside their group
                    val fallbackGroup = selBefore.selectedChannelsInOrder.firstOrNull()?.groupTitle
                        ?: return@withLock null
                    val group = loaded.groups.firstOrNull { it.title == fallbackGroup } ?: return@withLock null
                    val currentHashes = group.channels.map { cachedHashOf(cache, it.streamUrl) }
                    val selectedHashes = SelectionPriorityResolver.resolveOrderedChannels(
                        state = selBefore,
                        visibleGroups = loaded.groups,
                        hashOf = { url -> cachedHashOf(cache, url) },
                        currentGroupScope = fallbackGroup,
                    ).map { it.channelHash }
                    if (toEdgeTop != null) {
                        PlaylistLayoutHelper.moveSelectedChannelsToEdge(
                            layout = layoutBefore,
                            currentHashes = currentHashes,
                            selectedHashesInPriorityOrder = selectedHashes,
                            groupTitle = fallbackGroup,
                            toTop = toEdgeTop,
                        )
                    } else {
                        PlaylistLayoutHelper.moveSelectedChannels(
                            layout = layoutBefore,
                            currentHashes = currentHashes,
                            selectedHashesInPriorityOrder = selectedHashes,
                            groupTitle = fallbackGroup,
                            delta = delta ?: 0,
                        )
                    }
                }
            }

            if (nextLayout == layoutBefore) return@withLock null
            synchronized(stateLock) {
                if (playlistGeneration != generation) return@withLock null
                currentLayout = nextLayout
                layoutRevision++
            }
            nextLayout
        }
        if (layoutToSave != null) {
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }

    fun hideSelectedItems() {
        updateState { it.copy(isBatchMoveToCategoryOpen = false) }
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val state = readState()
                val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock null
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                if (!selBefore.hasSelection) return@withLock null
                val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
                val explicitInGroup = SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selBefore, realGroup)

                var nextLayout = layoutBefore
                if (realGroup != null && explicitInGroup) {
                    val channelHashes = SelectionPriorityResolver.resolveOrderedChannels(
                        state = selBefore,
                        visibleGroups = loaded.groups,
                        hashOf = { url -> cachedHashOf(cache, url) },
                        currentGroupScope = realGroup,
                    ).map { it.channelHash }
                    nextLayout = PlaylistLayoutHelper.hideChannels(nextLayout, channelHashes)
                } else {
                    val selectedCategories = SelectionPriorityResolver.resolveOrderedCategories(selBefore)
                    val explicitChannels = selBefore.selectedChannelsInOrder.map { it.channelHash }
                    nextLayout = PlaylistLayoutHelper.hideCategories(nextLayout, selectedCategories)
                    nextLayout = PlaylistLayoutHelper.hideChannels(nextLayout, explicitChannels)
                }
                nextLayout = PlaylistLayoutHelper.setSelectionOrderEntries(nextLayout, emptyList())
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            updateState {
                it.copy(
                    selectedChannelPriorities = emptyMap(),
                    selectedCategoryPriorities = emptyMap(),
                    selectedItemCount = 0,
                    selectedChannelCount = 0,
                    selectedCategoryCount = 0,
                    hasSelectedChannelsInCurrentGroup = false,
                )
            }
            if (layoutToSave != null) {
                persistLayout(layoutToSave)
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun resolveUseMpv(channel: Channel, globalUseMpv: Boolean): Boolean {
        val (layout, cache) = synchronized(stateLock) { currentLayout to hashCache }
        if (layout.channelPlayerEngines.isEmpty() && layout.categoryPlayerEngines.isEmpty()) {
            return globalUseMpv
        }
        val hash = cachedHashOf(cache, channel.streamUrl)
        return layout.resolvePlayerEngine(hash, channel.groupTitle).resolveUseMpv(globalUseMpv)
    }

    fun channelHashFor(streamUrl: String): String {
        val cache = synchronized(stateLock) { hashCache }
        return cachedHashOf(cache, streamUrl)
    }

    fun openBatchEngineDialog() {
        if (!synchronized(stateLock) { selectionState.hasSelection }) return
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                engineDialogTargetChannel = null,
                engineDialogTargetCategory = null,
                showBatchEngineDialog = true,
            )
        }
    }

    fun openChannelEngineDialog(channel: Channel) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                showBatchEngineDialog = false,
                engineDialogTargetCategory = null,
                engineDialogTargetChannel = channel,
            )
        }
    }

    fun openCategoryEngineDialog(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || groupTitle.isBlank()) return
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                showBatchEngineDialog = false,
                engineDialogTargetChannel = null,
                engineDialogTargetCategory = groupTitle,
            )
        }
    }

    fun dismissEngineDialogs() {
        updateState {
            it.copy(
                showBatchEngineDialog = false,
                engineDialogTargetChannel = null,
                engineDialogTargetCategory = null,
            )
        }
    }

    fun applyEngineToChannel(channel: Channel, engine: ChannelPlayerEngine) {
        dismissEngineDialogs()
        scope.launch(Dispatchers.Default) {
            val (layoutToSave, engineById) = mutationMutex.withLock {
                val (generation, layoutBefore, cache) = synchronized(stateLock) {
                    Triple(playlistGeneration, currentLayout, hashCache)
                }
                val hash = cachedHashOf(cache, channel.streamUrl)
                val nextLayout = PlaylistLayoutHelper.setChannelPlayerEngine(layoutBefore, hash, engine)
                val groups = (readState().playlistState as? PlaylistUiState.Loaded)?.groups.orEmpty()
                val map = computeChannelPlayerEngineById(nextLayout, groups) { url -> cachedHashOf(cache, url) }
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout to map
            }
            updateState {
                it.copy(
                    channelPlayerEngineById = engineById,
                    categoryPlayerEngines = layoutToSave.categoryPlayerEngines,
                    hasCustomLayout = layoutToSave.isCustomized,
                )
            }
            persistLayout(layoutToSave)
        }
    }

    fun applyEngineToCategory(
        groupTitle: String,
        engine: ChannelPlayerEngine,
        overrideChannelSettings: Boolean,
    ) {
        dismissEngineDialogs()
        if (groupTitle == FAVORITES_GROUP_KEY || groupTitle.isBlank()) return
        scope.launch(Dispatchers.Default) {
            val (layoutToSave, engineById) = mutationMutex.withLock {
                val (generation, layoutBefore, cache) = synchronized(stateLock) {
                    Triple(playlistGeneration, currentLayout, hashCache)
                }
                val groups = (readState().playlistState as? PlaylistUiState.Loaded)?.groups.orEmpty()
                val groupHashes = if (overrideChannelSettings) {
                    groups.firstOrNull { it.title == groupTitle }
                        ?.channels
                        ?.map { cachedHashOf(cache, it.streamUrl) }
                        .orEmpty()
                } else {
                    emptyList()
                }
                val nextLayout = PlaylistLayoutHelper.setCategoryPlayerEngine(
                    layout = layoutBefore,
                    groupTitle = groupTitle,
                    engine = engine,
                    channelHashesInGroup = groupHashes,
                    overrideChannelSettings = overrideChannelSettings,
                )
                val map = computeChannelPlayerEngineById(nextLayout, groups) { url -> cachedHashOf(cache, url) }
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout to map
            }
            updateState {
                it.copy(
                    channelPlayerEngineById = engineById,
                    categoryPlayerEngines = layoutToSave.categoryPlayerEngines,
                    hasCustomLayout = layoutToSave.isCustomized,
                )
            }
            persistLayout(layoutToSave)
        }
    }

    fun applyEngineToSelected(
        engine: ChannelPlayerEngine,
        overrideChannelSettings: Boolean,
    ) {
        dismissEngineDialogs()
        scope.launch(Dispatchers.Default) {
            val (layoutToSave, engineById) = mutationMutex.withLock {
                val state = readState()
                val groups = (state.playlistState as? PlaylistUiState.Loaded)?.groups.orEmpty()
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                if (!selBefore.hasSelection) return@withLock null
                val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
                val explicitInGroup = SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selBefore, realGroup)

                var nextLayout = layoutBefore
                if (realGroup != null && explicitInGroup) {
                    val channelHashes = SelectionPriorityResolver.resolveOrderedChannels(
                        state = selBefore,
                        visibleGroups = groups,
                        hashOf = { url -> cachedHashOf(cache, url) },
                        currentGroupScope = realGroup,
                    ).map { it.channelHash }
                    nextLayout = PlaylistLayoutHelper.setChannelsPlayerEngine(nextLayout, channelHashes, engine)
                } else {
                    val selectedCategories = SelectionPriorityResolver.resolveOrderedCategories(selBefore)
                    val hashesByGroup = if (overrideChannelSettings && selectedCategories.isNotEmpty()) {
                        selectedCategories.associateWith { cat ->
                            groups.firstOrNull { it.title == cat }
                                ?.channels
                                ?.map { cachedHashOf(cache, it.streamUrl) }
                                .orEmpty()
                        }
                    } else {
                        emptyMap()
                    }
                    if (selectedCategories.isNotEmpty()) {
                        nextLayout = PlaylistLayoutHelper.setCategoriesPlayerEngine(
                            layout = nextLayout,
                            groupTitles = selectedCategories,
                            engine = engine,
                            channelHashesByGroup = hashesByGroup,
                            overrideChannelSettings = overrideChannelSettings,
                        )
                    }
                    val selectedCatSet = selectedCategories.toHashSet()
                    val standaloneChannelHashes = selBefore.selectedChannelsInOrder
                        .filter { overrideChannelSettings || it.groupTitle !in selectedCatSet }
                        .map { it.channelHash }
                    if (standaloneChannelHashes.isNotEmpty()) {
                        nextLayout = PlaylistLayoutHelper.setChannelsPlayerEngine(
                            nextLayout,
                            standaloneChannelHashes,
                            engine,
                        )
                    }
                }
                val map = computeChannelPlayerEngineById(nextLayout, groups) { url -> cachedHashOf(cache, url) }
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout to map
            } ?: return@launch
            updateState {
                it.copy(
                    channelPlayerEngineById = engineById,
                    categoryPlayerEngines = layoutToSave.categoryPlayerEngines,
                    hasCustomLayout = layoutToSave.isCustomized,
                )
            }
            persistLayout(layoutToSave)
        }
    }

    fun openConfirmDeleteDialog() {
        val state = readState()
        val sel = synchronized(stateLock) { selectionState }
        if (!sel.hasSelection) return
        val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
        val count = if (realGroup != null && SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(sel, realGroup)) {
            sel.selectedChannelsInOrder.count { it.groupTitle == realGroup }
        } else {
            sel.entries.size
        }
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                pendingDeleteCount = count,
                showConfirmDeleteDialog = true,
            )
        }
    }

    fun dismissConfirmDeleteDialog() {
        updateState {
            it.copy(
                showConfirmDeleteDialog = false,
                pendingDeleteCount = 0,
            )
        }
    }

    fun confirmPermanentDeleteSelected() {
        updateState {
            it.copy(
                showConfirmDeleteDialog = false,
                pendingDeleteCount = 0,
                isBatchMoveToCategoryOpen = false,
            )
        }
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val state = readState()
                val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withLock null
                val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                    SelectionMutationSnapshot(playlistGeneration, currentLayout, hashCache, selectionState)
                }
                if (!selBefore.hasSelection) return@withLock null
                val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
                val explicitInGroup = SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selBefore, realGroup)

                var nextLayout = layoutBefore
                if (realGroup != null && explicitInGroup) {
                    val channelHashes = SelectionPriorityResolver.resolveOrderedChannels(
                        state = selBefore,
                        visibleGroups = loaded.groups,
                        hashOf = { url -> cachedHashOf(cache, url) },
                        currentGroupScope = realGroup,
                    ).map { it.channelHash }
                    nextLayout = PlaylistLayoutHelper.deleteChannelsPermanently(nextLayout, channelHashes)
                } else {
                    val selectedCategories = SelectionPriorityResolver.resolveOrderedCategories(selBefore)
                    val explicitChannels = selBefore.selectedChannelsInOrder.map { it.channelHash }
                    nextLayout = PlaylistLayoutHelper.deleteCategoriesPermanently(nextLayout, selectedCategories)
                    nextLayout = PlaylistLayoutHelper.deleteChannelsPermanently(nextLayout, explicitChannels)
                }
                nextLayout = PlaylistLayoutHelper.setSelectionOrderEntries(nextLayout, emptyList())
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            updateState {
                it.copy(
                    selectedChannelPriorities = emptyMap(),
                    selectedCategoryPriorities = emptyMap(),
                    selectedItemCount = 0,
                    selectedChannelCount = 0,
                    selectedCategoryCount = 0,
                    hasSelectedChannelsInCurrentGroup = false,
                )
            }
            if (layoutToSave != null) {
                persistLayout(layoutToSave)
                scheduleApplyCurrentLayout()
            }
        }
    }

    fun openBatchSortDialog() {
        updateState { it.copy(showBatchSortDialog = true) }
    }

    fun dismissBatchSortDialog() {
        updateState { it.copy(showBatchSortDialog = false) }
    }

    suspend fun resolveSelectedChannelsForFavorites(): List<Channel> = withContext(Dispatchers.Default) {
        val state = readState()
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@withContext emptyList()
        val (sel, cache) = synchronized(stateLock) { selectionState to hashCache }
        if (!sel.hasSelection) return@withContext emptyList()
        val targetHashes = SelectionPriorityResolver.resolveOrderedChannels(
            state = sel,
            visibleGroups = loaded.groups,
            hashOf = { url -> cachedHashOf(cache, url) },
            currentGroupScope = state.selectedGroup,
        ).map { it.channelHash }.toHashSet()
        if (targetHashes.isEmpty()) return@withContext emptyList()
        val seen = HashSet<String>(targetHashes.size)
        loaded.channels.filter { ch ->
            val h = cachedHashOf(cache, ch.streamUrl)
            h in targetHashes && seen.add(h)
        }
    }

    fun resetPlaylistLayout() {
        updateState {
            it.copy(
                showLayoutSettingsDialog = false,
                activeMoveTarget = null,
                channelMenuTarget = null,
                categoryMenuTarget = null,
                moveToCategoryTarget = null,
                isBatchMoveToCategoryOpen = false,
                showBatchEngineDialog = false,
                engineDialogTargetChannel = null,
                engineDialogTargetCategory = null,
                showConfirmDeleteDialog = false,
                pendingDeleteCount = 0,
                showBatchSortDialog = false,
                channelPlayerEngineById = emptyMap(),
                categoryPlayerEngines = emptyMap(),
                selectedChannelPriorities = emptyMap(),
                selectedCategoryPriorities = emptyMap(),
                selectedItemCount = 0,
                selectedChannelCount = 0,
                selectedCategoryCount = 0,
                hasSelectedChannelsInCurrentGroup = false,
            )
        }
        scope.launch(Dispatchers.Default) {
            val key = mutationMutex.withLock {
                synchronized(stateLock) {
                    moveOriginalLayout = null
                    clearMoveSessionLocked()
                    selectionState = SelectionPriorityState.EMPTY
                    currentLayout = PlaylistLayout()
                    layoutRevision++
                    currentPlaylistKey
                }
            }
            if (key != null) {
                enqueuePersist(key, PlaylistLayout())
            }
            scheduleApplyCurrentLayout()
        }
    }

    private fun mutateAndApply(
        transform: (PlaylistLayout, ConcurrentHashMap<String, String>) -> PlaylistLayout,
    ) {
        scope.launch(Dispatchers.Default) {
            val layoutToSave = mutationMutex.withLock {
                val (generation, layoutBefore, cache) = synchronized(stateLock) {
                    Triple(playlistGeneration, currentLayout, hashCache)
                }
                val nextLayout = transform(layoutBefore, cache)
                synchronized(stateLock) {
                    if (playlistGeneration != generation) return@launch
                    currentLayout = nextLayout
                    layoutRevision++
                }
                nextLayout
            }
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }

    private fun scheduleApplyCurrentLayout() {
        val snapshot = synchronized(stateLock) {
            ApplySnapshot(
                generation = playlistGeneration,
                revision = layoutRevision,
                layout = currentLayout,
                channels = rawChannels,
                cache = hashCache,
                mergeMode = readState().channelMergeMode,
            )
        }
        if (snapshot.channels.isEmpty()) return

        synchronized(stateLock) {
            applyJob?.cancel()
            applyJob = scope.launch(Dispatchers.Default) {
                try {
                    val cachedHasher: (String) -> String = { url -> cachedHashOf(snapshot.cache, url) }
                    val applied = snapshot.layout.applyTo(snapshot.channels, cachedHasher)
                    if (!isActive) return@launch
                    val mergedGroups = ChannelMerger.mergeGroups(applied.visibleGroups, snapshot.mergeMode)
                    if (!isActive) return@launch
                    val mergedChannels = mergedGroups.flatMap { it.channels }
                    if (!isActive) return@launch
                    val engineById = computeChannelPlayerEngineById(snapshot.layout, mergedGroups, cachedHasher)
                    if (!isActive) return@launch

                    updateState { state ->
                        val stillLatest = synchronized(stateLock) {
                            playlistGeneration == snapshot.generation && layoutRevision == snapshot.revision
                        }
                        if (!stillLatest) return@updateState state
                        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@updateState state
                        val nextSelectedGroup = when {
                            state.selectedGroup == null -> null
                            state.selectedGroup == FAVORITES_GROUP_KEY -> FAVORITES_GROUP_KEY
                            state.selectedGroup in applied.visibleCategories -> state.selectedGroup
                            else -> null
                        }
                        state.copy(
                            selectedGroup = nextSelectedGroup,
                            visibleCategories = applied.visibleCategories,
                            hiddenCategories = applied.hiddenCategories,
                            hiddenChannels = applied.hiddenChannels,
                            hasCustomLayout = snapshot.layout.isCustomized,
                            customCategories = snapshot.layout.customCategories.toSet(),
                            categoryRenames = snapshot.layout.categoryRenames,
                            channelSortMode = snapshot.layout.channelSortMode,
                            groupSortMode = snapshot.layout.groupSortMode,
                            removeNamePrefixes = snapshot.layout.removeNamePrefixes,
                            channelPlayerEngineById = engineById,
                            categoryPlayerEngines = snapshot.layout.categoryPlayerEngines,
                            playlistState = loaded.copy(
                                channels = mergedChannels,
                                groups = mergedGroups,
                            ),
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                }
            }
        }
    }

    private fun computeChannelPlayerEngineById(
        layout: PlaylistLayout,
        groups: List<ChannelGroup>,
        hashOf: (String) -> String,
    ): Map<String, ChannelPlayerEngine> {
        if (layout.channelPlayerEngines.isEmpty()) return emptyMap()
        val result = HashMap<String, ChannelPlayerEngine>(layout.channelPlayerEngines.size)
        for (group in groups) {
            for (channel in group.channels) {
                val engine = layout.channelPlayerEngines[hashOf(channel.streamUrl)]
                if (engine != null && engine != ChannelPlayerEngine.DEFAULT) {
                    result[channel.id] = engine
                }
            }
        }
        return result
    }

    private fun persistLayout(layout: PlaylistLayout) {
        val key = synchronized(stateLock) { currentPlaylistKey } ?: return
        enqueuePersist(key, layout)
    }

    private fun enqueuePersist(key: String, layout: PlaylistLayout) {
        synchronized(persistLock) {
            pendingPersist = key to layout
            if (persistJob?.isActive == true) return
            persistJob = scope.launch(Dispatchers.IO) {
                while (true) {
                    val next = synchronized(persistLock) {
                        val item = pendingPersist
                        pendingPersist = null
                        if (item == null) {
                            persistJob = null
                        }
                        item
                    } ?: break
                    layoutStore.save(next.first, next.second)
                }
            }
        }
    }

    private fun clearMoveSessionLocked() {
        moveSessionGroup = null
        moveSessionChannelHash = null
        moveSessionHashes = null
        moveSessionCategories = null
    }

    private fun cachedHashOf(cache: ConcurrentHashMap<String, String>, url: String): String {
        cache[url]?.let { return it }
        val computed = hashOf(url)
        return cache.putIfAbsent(url, computed) ?: computed
    }

    private data class MoveChannelSnapshot(
        val generation: Long,
        val cache: ConcurrentHashMap<String, String>,
        val hashes: List<String>?,
        val layout: PlaylistLayout,
    )

    private data class ApplySnapshot(
        val generation: Long,
        val revision: Long,
        val layout: PlaylistLayout,
        val channels: List<Channel>,
        val cache: ConcurrentHashMap<String, String>,
        val mergeMode: ChannelMergeMode,
    )

    private data class SelectionMutationSnapshot(
        val generation: Long,
        val layout: PlaylistLayout,
        val cache: ConcurrentHashMap<String, String>,
        val selection: SelectionPriorityState,
    )

    private data class SelectionPublishResult(
        val selection: SelectionPriorityState,
        val layout: PlaylistLayout,
        val channelPriorities: Map<String, Int>,
        val categoryPriorities: Map<String, Int>,
    )
}
