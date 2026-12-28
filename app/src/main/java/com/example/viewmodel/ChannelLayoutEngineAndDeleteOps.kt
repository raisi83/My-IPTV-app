package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelPlayerEngine
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.PlaylistUiState
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun ChannelLayoutController.resolveUseMpvImpl(channel: Channel, globalUseMpv: Boolean): Boolean {
    val (layout, cache) = synchronized(stateLock) { currentLayout to hashCache }
    if (layout.channelPlayerEngines.isEmpty() && layout.categoryPlayerEngines.isEmpty()) {
        return globalUseMpv
    }
    val hash = cachedHashOf(cache, channel.streamUrl)
    return layout.resolvePlayerEngine(hash, channel.groupTitle).resolveUseMpv(globalUseMpv)
}

internal fun ChannelLayoutController.openBatchEngineDialogImpl() {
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

internal fun ChannelLayoutController.openChannelEngineDialogImpl(channel: Channel) {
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

internal fun ChannelLayoutController.openCategoryEngineDialogImpl(groupTitle: String) {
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

internal fun ChannelLayoutController.dismissEngineDialogsImpl() {
    updateState {
        it.copy(
            showBatchEngineDialog = false,
            engineDialogTargetChannel = null,
            engineDialogTargetCategory = null,
        )
    }
}

internal fun ChannelLayoutController.applyEngineToChannelImpl(
    channel: Channel,
    engine: ChannelPlayerEngine,
) {
    dismissEngineDialogsImpl()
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

internal fun ChannelLayoutController.applyEngineToCategoryImpl(
    groupTitle: String,
    engine: ChannelPlayerEngine,
    overrideChannelSettings: Boolean,
) {
    dismissEngineDialogsImpl()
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

internal fun ChannelLayoutController.applyEngineToSelectedImpl(
    engine: ChannelPlayerEngine,
    overrideChannelSettings: Boolean,
) {
    dismissEngineDialogsImpl()
    scope.launch(Dispatchers.Default) {
        val (layoutToSave, engineById) = mutationMutex.withLock {
            val state = readState()
            val groups = (state.playlistState as? PlaylistUiState.Loaded)?.groups.orEmpty()
            val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                ChannelLayoutController.SelectionMutationSnapshot(
                    playlistGeneration,
                    currentLayout,
                    hashCache,
                    selectionState,
                )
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

internal fun ChannelLayoutController.openConfirmDeleteDialogImpl() {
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

internal fun ChannelLayoutController.confirmPermanentDeleteSelectedImpl() {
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
                ChannelLayoutController.SelectionMutationSnapshot(
                    playlistGeneration,
                    currentLayout,
                    hashCache,
                    selectionState,
                )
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
        clearSelectionUiFields()
        if (layoutToSave != null) {
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }
}

internal suspend fun ChannelLayoutController.resolveSelectedChannelsForFavoritesImpl(): List<Channel> =
    withContext(Dispatchers.Default) {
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
