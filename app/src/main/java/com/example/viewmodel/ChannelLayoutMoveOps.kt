package com.example.viewmodel

import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.MovePlacement
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

internal suspend fun ChannelLayoutController.executeMoveImpl(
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
                if (target.isFavorites) return@withLock
                val (generation, cache, sessionHashes, layoutBefore) = synchronized(stateLock) {
                    ChannelLayoutController.MoveChannelSnapshot(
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
                    Triple(playlistGeneration, moveSessionCategories, currentLayout)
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

internal fun ChannelLayoutController.moveChannelToCategoryImpl(
    channel: Channel,
    targetGroup: String,
    placement: MovePlacement,
) {
    updateState { it.copy(channelMenuTarget = null, moveToCategoryTarget = null) }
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

internal fun ChannelLayoutController.createCategoryAndMoveChannelImpl(
    channel: Channel,
    rawName: String,
    placement: MovePlacement,
) {
    updateState { it.copy(channelMenuTarget = null, moveToCategoryTarget = null) }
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

internal fun ChannelLayoutController.deleteCustomCategoryImpl(groupTitle: String) {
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
