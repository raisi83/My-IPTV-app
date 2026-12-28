package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.MovePlacement
import com.example.model.PlaylistUiState
import com.example.model.SelectionEntry
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

internal fun ChannelLayoutController.selectAllForCurrentScopeImpl() {
    val realGroup = readState().selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
    if (realGroup != null) selectAllChannelsInCurrentGroupImpl() else selectAllCategoriesImpl()
}

internal fun ChannelLayoutController.invertSelectionForCurrentScopeImpl() {
    val realGroup = readState().selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY }
    if (realGroup != null) invertChannelSelectionInCurrentGroupImpl() else invertCategorySelectionImpl()
}

internal fun ChannelLayoutController.selectAllCategoriesImpl() {
    val visibleCats = readState().visibleCategories.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
    if (visibleCats.isEmpty()) return
    applySelectionMutationImpl { selBefore, _, _ ->
        val existing = selBefore.selectedCategoriesInOrder.toHashSet()
        val added = visibleCats.filter { it !in existing }.map { SelectionEntry.CategoryItem(it) }
        SelectionPriorityState(selBefore.entries + added)
    }
}

internal fun ChannelLayoutController.invertCategorySelectionImpl() {
    val visibleCats = readState().visibleCategories.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
    if (visibleCats.isEmpty()) return
    val visibleSet = visibleCats.toHashSet()
    applySelectionMutationImpl { selBefore, _, _ ->
        val checkedCats = selBefore.selectedCategoriesInOrder.toHashSet()
        val kept = selBefore.entries.filterNot { entry ->
            entry is SelectionEntry.CategoryItem && entry.groupTitle in visibleSet && entry.groupTitle in checkedCats
        }
        val added = visibleCats.filter { it !in checkedCats }.map { SelectionEntry.CategoryItem(it) }
        SelectionPriorityState(kept + added)
    }
}

internal fun ChannelLayoutController.selectAllChannelsInCurrentGroupImpl() {
    val state = readState()
    val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY } ?: return
    val group = (state.playlistState as? PlaylistUiState.Loaded)?.groups
        ?.firstOrNull { it.title == realGroup } ?: return
    if (group.channels.isEmpty()) return
    applySelectionMutationImpl { selBefore, _, cache ->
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

internal fun ChannelLayoutController.invertChannelSelectionInCurrentGroupImpl() {
    val state = readState()
    val realGroup = state.selectedGroup?.takeIf { it != FAVORITES_GROUP_KEY } ?: return
    val group = (state.playlistState as? PlaylistUiState.Loaded)?.groups
        ?.firstOrNull { it.title == realGroup } ?: return
    if (group.channels.isEmpty()) return
    applySelectionMutationImpl { selBefore, _, cache ->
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

internal fun ChannelLayoutController.applySelectionMutationImpl(
    transform: (SelectionPriorityState, List<ChannelGroup>, ConcurrentHashMap<String, String>) -> SelectionPriorityState,
) {
    updateState { it.copy(channelMenuTarget = null, categoryMenuTarget = null) }
    scope.launch(Dispatchers.Default) {
        val (nextSelection, layoutToSave, chPriorities, catPriorities) = mutationMutex.withLock {
            val (generation, layoutBefore, cache, selBefore) = synchronized(stateLock) {
                ChannelLayoutController.SelectionMutationSnapshot(
                    playlistGeneration,
                    currentLayout,
                    hashCache,
                    selectionState,
                )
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
            ChannelLayoutController.SelectionPublishResult(nextSel, nextLayout, chMap, catMap)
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

internal fun ChannelLayoutController.toggleChannelSelectionImpl(channel: Channel) {
    applySelectionMutationImpl { selBefore, _, cache ->
        val hash = cachedHashOf(cache, channel.streamUrl)
        selBefore.toggleChannel(
            channelHash = hash,
            channelId = channel.id,
            groupTitle = channel.groupTitle,
        )
    }
}

internal fun ChannelLayoutController.toggleCategorySelectionImpl(groupTitle: String) {
    if (groupTitle == FAVORITES_GROUP_KEY || groupTitle.isBlank()) return
    applySelectionMutationImpl { selBefore, _, _ ->
        selBefore.toggleCategory(groupTitle)
    }
}

internal fun ChannelLayoutController.clearSelectionImpl() {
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
        if (layoutToSave != null) persistLayout(layoutToSave)
    }
}

internal fun ChannelLayoutController.openBatchMoveToCategoryDialogImpl() {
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

internal fun ChannelLayoutController.moveSelectedToCategoryImpl(
    targetGroup: String,
    placement: MovePlacement,
) {
    updateState { it.copy(isBatchMoveToCategoryOpen = false) }
    val trimmed = targetGroup.trim()
    if (trimmed == FAVORITES_GROUP_KEY || trimmed.isBlank()) return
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
        clearSelectionUiFields()
        if (layoutToSave != null) {
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }
}

internal fun ChannelLayoutController.createCategoryAndMoveSelectedImpl(
    rawName: String,
    placement: MovePlacement,
) {
    updateState { it.copy(isBatchMoveToCategoryOpen = false) }
    val trimmed = rawName.trim()
    if (trimmed.isEmpty() || trimmed == FAVORITES_GROUP_KEY) return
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
        clearSelectionUiFields()
        if (layoutToSave != null) {
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }
}

internal fun ChannelLayoutController.moveSelectedItemsImpl(delta: Int) {
    if (delta == 0) return
    scope.launch(Dispatchers.Default) { executeBatchReorderImpl(delta = delta, toEdgeTop = null) }
}

internal fun ChannelLayoutController.moveSelectedItemsToEdgeImpl(toTop: Boolean) {
    scope.launch(Dispatchers.Default) { executeBatchReorderImpl(delta = null, toEdgeTop = toTop) }
}

private suspend fun ChannelLayoutController.executeBatchReorderImpl(delta: Int?, toEdgeTop: Boolean?) {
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
            if (selectedCategories.isNotEmpty()) {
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

internal fun ChannelLayoutController.hideSelectedItemsImpl() {
    updateState { it.copy(isBatchMoveToCategoryOpen = false) }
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
        clearSelectionUiFields()
        if (layoutToSave != null) {
            persistLayout(layoutToSave)
            scheduleApplyCurrentLayout()
        }
    }
}

internal fun ChannelLayoutController.clearSelectionUiFields() {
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
}
