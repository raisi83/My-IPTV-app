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
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import com.example.parser.ChannelMerger
import com.example.storage.PlaylistLayoutStore
import com.example.util.StartupTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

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
 * Heavy operation bodies live in [ChannelLayoutMoveOps.kt], [ChannelLayoutSelectionOps.kt],
 * and [ChannelLayoutEngineAndDeleteOps.kt] to keep this core coordinator compact.
 */
class ChannelLayoutController(
    private val layoutStore: PlaylistLayoutStore,
    internal val scope: CoroutineScope,
    private val hashOf: (String) -> String,
    internal val readState: () -> MainUiState,
    internal val updateState: ((MainUiState) -> MainUiState) -> Unit,
    private val saveMergeMode: suspend (ChannelMergeMode) -> Unit,
) {
    internal val stateLock = Any()
    internal val mutationMutex = Mutex()
    private val persistLock = Any()

    internal var currentPlaylistKey: String? = null
    private var rawChannels: List<Channel> = emptyList()
    internal var currentLayout: PlaylistLayout = PlaylistLayout()
    private var moveOriginalLayout: PlaylistLayout? = null
    internal var hashCache: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    internal var playlistGeneration: Long = 0L
    internal var layoutRevision: Long = 0L

    // Cached move-session ordering so rapid D-pad Up/Down presses never re-hash or re-merge
    internal var moveSessionGroup: String? = null
    internal var moveSessionChannelHash: String? = null
    internal var moveSessionHashes: List<String>? = null
    internal var moveSessionCategories: List<String>? = null
    internal var selectionState: SelectionPriorityState = SelectionPriorityState.EMPTY

    private var applyJob: Job? = null
    private var persistJob: Job? = null
    private var pendingPersist: Pair<String, PlaylistLayout>? = null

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
        updateState { it.copy(channelMenuTarget = channel, categoryMenuTarget = null) }
    }

    fun dismissChannelMenu() {
        updateState { it.copy(channelMenuTarget = null) }
    }

    fun openCategoryMenu(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || readState().activeMoveTarget != null) return
        updateState { it.copy(categoryMenuTarget = groupTitle, channelMenuTarget = null) }
    }

    fun dismissCategoryMenu() {
        updateState { it.copy(categoryMenuTarget = null) }
    }

    fun openMoveToCategoryDialog(channel: Channel) {
        updateState { it.copy(channelMenuTarget = null, moveToCategoryTarget = channel) }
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
        scope.launch(Dispatchers.Default) { executeMoveImpl(target = target, delta = delta, toEdgeTop = null) }
    }

    fun moveActiveItemToEdge(toTop: Boolean) {
        val target = readState().activeMoveTarget ?: return
        scope.launch(Dispatchers.Default) { executeMoveImpl(target = target, delta = null, toEdgeTop = toTop) }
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
            if (shouldReapply) scheduleApplyCurrentLayout()
        }
    }

    fun hideChannel(channel: Channel) {
        updateState { it.copy(channelMenuTarget = null) }
        mutateAndApply { layout, cache -> PlaylistLayoutHelper.hideChannel(layout, cachedHashOf(cache, channel.streamUrl)) }
    }

    fun unhideChannel(channelHash: String) = mutateAndApply { layout, _ -> PlaylistLayoutHelper.unhideChannel(layout, channelHash) }

    fun hideCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        updateState { it.copy(categoryMenuTarget = null) }
        mutateAndApply { layout, _ -> PlaylistLayoutHelper.hideCategory(layout, groupTitle) }
    }

    fun unhideCategory(groupTitle: String) = mutateAndApply { layout, _ -> PlaylistLayoutHelper.unhideCategory(layout, groupTitle) }

    fun moveChannelToCategory(channel: Channel, targetGroup: String, placement: MovePlacement = MovePlacement.Bottom) =
        moveChannelToCategoryImpl(channel, targetGroup, placement)

    fun openCreateCategoryDialog() = updateState { it.copy(showCreateCategoryDialog = true) }
    fun dismissCreateCategoryDialog() = updateState { it.copy(showCreateCategoryDialog = false) }

    fun createCategory(rawName: String) {
        updateState { it.copy(showCreateCategoryDialog = false) }
        val existingCategories = readState().visibleCategories
        mutateAndApply { layout, _ -> PlaylistLayoutHelper.createCategory(layout, rawName, existingCategories) }
    }

    fun createCategoryAndMoveChannel(channel: Channel, rawName: String, placement: MovePlacement = MovePlacement.Bottom) =
        createCategoryAndMoveChannelImpl(channel, rawName, placement)

    fun deleteCustomCategory(groupTitle: String) = deleteCustomCategoryImpl(groupTitle)

    fun openRenameCategoryDialog(groupTitle: String) = updateState { it.copy(categoryMenuTarget = null, renameCategoryTarget = groupTitle) }
    fun dismissRenameCategoryDialog() = updateState { it.copy(renameCategoryTarget = null) }
    fun renameCategory(groupTitle: String, rawNewName: String) {
        updateState { it.copy(renameCategoryTarget = null) }
        mutateAndApply { layout, _ -> PlaylistLayoutHelper.renameCategory(layout, groupTitle, rawNewName) }
    }

    fun openRenameChannelDialog(channel: Channel) = updateState { it.copy(channelMenuTarget = null, renameChannelTarget = channel) }
    fun dismissRenameChannelDialog() = updateState { it.copy(renameChannelTarget = null) }
    fun renameChannel(channel: Channel, rawNewName: String) {
        updateState { it.copy(renameChannelTarget = null) }
        mutateAndApply { layout, cache -> PlaylistLayoutHelper.renameChannel(layout, cachedHashOf(cache, channel.streamUrl), rawNewName) }
    }

    fun setGroupSortMode(mode: GroupSortMode) = mutateAndApply { layout, _ -> PlaylistLayoutHelper.setGroupSortMode(layout, mode) }
    fun setChannelSortMode(mode: ChannelSortMode) = mutateAndApply { layout, _ -> PlaylistLayoutHelper.setChannelSortMode(layout, mode) }
    fun setRemoveNamePrefixes(enabled: Boolean) = mutateAndApply { layout, _ -> PlaylistLayoutHelper.setRemoveNamePrefixes(layout, enabled) }
    fun openLayoutSettingsDialog() = updateState { it.copy(showLayoutSettingsDialog = true) }
    fun dismissLayoutSettingsDialog() = updateState { it.copy(showLayoutSettingsDialog = false) }

    fun setChannelMergeMode(mode: ChannelMergeMode) {
        if (readState().channelMergeMode == mode) return
        scope.launch { saveMergeMode(mode) }
        updateState { it.copy(channelMergeMode = mode, manualQualityTarget = null) }
        val hasChannels = synchronized(stateLock) {
            layoutRevision++
            rawChannels.isNotEmpty()
        }
        if (hasChannels) scheduleApplyCurrentLayout()
    }

    fun onActiveGroupChanged(groupTitle: String?) {
        val hasExplicit = synchronized(stateLock) {
            SelectionPriorityResolver.hasExplicitChannelSelectionInGroup(selectionState, groupTitle)
        }
        updateState { it.copy(hasSelectedChannelsInCurrentGroup = hasExplicit) }
    }

    fun toggleManagementMode() = if (readState().isManagementMode) exitManagementMode() else enterManagementMode()
    fun enterManagementMode() = updateState { it.copy(isManagementMode = true, channelMenuTarget = null, categoryMenuTarget = null) }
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

    fun selectAllForCurrentScope() = selectAllForCurrentScopeImpl()
    fun invertSelectionForCurrentScope() = invertSelectionForCurrentScopeImpl()
    fun selectAllCategories() = selectAllCategoriesImpl()
    fun invertCategorySelection() = invertCategorySelectionImpl()
    fun selectAllChannelsInCurrentGroup() = selectAllChannelsInCurrentGroupImpl()
    fun invertChannelSelectionInCurrentGroup() = invertChannelSelectionInCurrentGroupImpl()
    fun toggleChannelSelection(channel: Channel) = toggleChannelSelectionImpl(channel)
    fun toggleCategorySelection(groupTitle: String) = toggleCategorySelectionImpl(groupTitle)
    fun clearSelection() = clearSelectionImpl()
    fun openBatchMoveToCategoryDialog() = openBatchMoveToCategoryDialogImpl()
    fun dismissBatchMoveToCategoryDialog() = updateState { it.copy(isBatchMoveToCategoryOpen = false) }
    fun moveSelectedToCategory(targetGroup: String, placement: MovePlacement = MovePlacement.Bottom) =
        moveSelectedToCategoryImpl(targetGroup, placement)
    fun moveSelectedToCategory(targetGroup: String, placeAtTop: Boolean) =
        moveSelectedToCategory(targetGroup, if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom)
    fun createCategoryAndMoveSelected(rawName: String, placement: MovePlacement = MovePlacement.Bottom) =
        createCategoryAndMoveSelectedImpl(rawName, placement)
    fun createCategoryAndMoveSelected(rawName: String, placeAtTop: Boolean) =
        createCategoryAndMoveSelected(rawName, if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom)
    fun moveSelectedItems(delta: Int) = moveSelectedItemsImpl(delta)
    fun moveSelectedItemsToEdge(toTop: Boolean) = moveSelectedItemsToEdgeImpl(toTop)
    fun hideSelectedItems() = hideSelectedItemsImpl()

    fun resolveUseMpv(channel: Channel, globalUseMpv: Boolean): Boolean = resolveUseMpvImpl(channel, globalUseMpv)
    fun channelHashFor(streamUrl: String): String = cachedHashOf(synchronized(stateLock) { hashCache }, streamUrl)
    fun openBatchEngineDialog() = openBatchEngineDialogImpl()
    fun openChannelEngineDialog(channel: Channel) = openChannelEngineDialogImpl(channel)
    fun openCategoryEngineDialog(groupTitle: String) = openCategoryEngineDialogImpl(groupTitle)
    fun dismissEngineDialogs() = dismissEngineDialogsImpl()
    fun applyEngineToChannel(channel: Channel, engine: ChannelPlayerEngine) = applyEngineToChannelImpl(channel, engine)
    fun applyEngineToCategory(groupTitle: String, engine: ChannelPlayerEngine, overrideChannelSettings: Boolean) =
        applyEngineToCategoryImpl(groupTitle, engine, overrideChannelSettings)
    fun applyEngineToSelected(engine: ChannelPlayerEngine, overrideChannelSettings: Boolean) =
        applyEngineToSelectedImpl(engine, overrideChannelSettings)
    fun openConfirmDeleteDialog() = openConfirmDeleteDialogImpl()
    fun dismissConfirmDeleteDialog() = updateState { it.copy(showConfirmDeleteDialog = false, pendingDeleteCount = 0) }
    fun confirmPermanentDeleteSelected() = confirmPermanentDeleteSelectedImpl()
    fun openBatchSortDialog() = updateState { it.copy(showBatchSortDialog = true) }
    fun dismissBatchSortDialog() = updateState { it.copy(showBatchSortDialog = false) }
    suspend fun resolveSelectedChannelsForFavorites(): List<Channel> = resolveSelectedChannelsForFavoritesImpl()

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
            if (key != null) enqueuePersist(key, PlaylistLayout())
            scheduleApplyCurrentLayout()
        }
    }

    internal fun mutateAndApply(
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

    internal fun scheduleApplyCurrentLayout() {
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
                            playlistState = loaded.copy(channels = mergedChannels, groups = mergedGroups),
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                }
            }
        }
    }

    internal fun computeChannelPlayerEngineById(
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

    internal fun persistLayout(layout: PlaylistLayout) {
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
                        if (item == null) persistJob = null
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

    internal fun cachedHashOf(cache: ConcurrentHashMap<String, String>, url: String): String {
        cache[url]?.let { return it }
        val computed = hashOf(url)
        return cache.putIfAbsent(url, computed) ?: computed
    }

    internal data class MoveChannelSnapshot(
        val generation: Long,
        val cache: ConcurrentHashMap<String, String>,
        val hashes: List<String>?,
        val layout: PlaylistLayout,
    )

    internal data class ApplySnapshot(
        val generation: Long,
        val revision: Long,
        val layout: PlaylistLayout,
        val channels: List<Channel>,
        val cache: ConcurrentHashMap<String, String>,
        val mergeMode: ChannelMergeMode,
    )

    internal data class SelectionMutationSnapshot(
        val generation: Long,
        val layout: PlaylistLayout,
        val cache: ConcurrentHashMap<String, String>,
        val selection: SelectionPriorityState,
    )

    internal data class SelectionPublishResult(
        val selection: SelectionPriorityState,
        val layout: PlaylistLayout,
        val channelPriorities: Map<String, Int>,
        val categoryPriorities: Map<String, Int>,
    )
}
