package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelPlayerEngine
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.MovePlacement
import com.example.model.PlaylistLayout
import com.example.model.ResolvedChannelSelection
import com.example.model.SelectionEntry

internal object PlaylistLayoutHelper {

    fun moveCategory(
        layout: PlaylistLayout,
        visibleCategories: List<String>,
        groupTitle: String,
        delta: Int,
    ): PlaylistLayout {
        if (groupTitle == FAVORITES_GROUP_KEY || delta == 0) return layout
        val currentIdx = visibleCategories.indexOf(groupTitle)
        if (currentIdx == -1) return layout
        val targetIdx = (currentIdx + delta).coerceIn(0, visibleCategories.lastIndex)
        if (targetIdx == currentIdx) return layout

        val reorderedVisible = visibleCategories.toMutableList().apply {
            removeAt(currentIdx)
            add(targetIdx, groupTitle)
        }
        val mergedOrder = mergeUnique(reorderedVisible, layout.categoryOrder)
        return layout.copy(
            categoryOrder = mergedOrder,
            groupSortMode = GroupSortMode.DEFAULT,
        )
    }

    fun moveChannel(
        layout: PlaylistLayout,
        visibleChannelsInGroup: List<Channel>,
        hashOf: (String) -> String,
        channelHash: String,
        groupTitle: String,
        delta: Int,
    ): PlaylistLayout {
        if (delta == 0 || visibleChannelsInGroup.size < 2) return layout
        val currentHashes = visibleChannelsInGroup.map { hashOf(it.streamUrl) }
        return moveChannelWithHashes(layout, currentHashes, channelHash, groupTitle, delta)
    }

    fun moveChannelWithHashes(
        layout: PlaylistLayout,
        currentHashes: List<String>,
        channelHash: String,
        groupTitle: String,
        delta: Int,
    ): PlaylistLayout {
        if (delta == 0 || currentHashes.size < 2) return layout
        val currentIdx = currentHashes.indexOf(channelHash)
        if (currentIdx == -1) return layout
        val targetIdx = (currentIdx + delta).coerceIn(0, currentHashes.lastIndex)
        if (targetIdx == currentIdx) return layout

        val reorderedHashes = currentHashes.toMutableList().apply {
            removeAt(currentIdx)
            add(targetIdx, channelHash)
        }
        val existingSaved = layout.channelOrderByCategory[groupTitle].orEmpty()
        val mergedHashes = mergeUnique(reorderedHashes, existingSaved)
        val updatedMap = layout.channelOrderByCategory.toMutableMap().apply {
            put(groupTitle, mergedHashes)
        }
        return layout.copy(
            channelOrderByCategory = updatedMap,
            channelSortMode = ChannelSortMode.DEFAULT,
        )
    }

    fun moveCategoryToEdge(
        layout: PlaylistLayout,
        visibleCategories: List<String>,
        groupTitle: String,
        toTop: Boolean,
    ): PlaylistLayout {
        val currentIdx = visibleCategories.indexOf(groupTitle)
        if (currentIdx == -1 || visibleCategories.size < 2) return layout
        val targetIdx = if (toTop) 0 else visibleCategories.lastIndex
        val delta = targetIdx - currentIdx
        return moveCategory(layout, visibleCategories, groupTitle, delta)
    }

    fun moveChannelToEdge(
        layout: PlaylistLayout,
        visibleChannelsInGroup: List<Channel>,
        hashOf: (String) -> String,
        channelHash: String,
        groupTitle: String,
        toTop: Boolean,
    ): PlaylistLayout {
        if (visibleChannelsInGroup.size < 2) return layout
        val currentHashes = visibleChannelsInGroup.map { hashOf(it.streamUrl) }
        return moveChannelToEdgeWithHashes(layout, currentHashes, channelHash, groupTitle, toTop)
    }

    fun moveChannelToEdgeWithHashes(
        layout: PlaylistLayout,
        currentHashes: List<String>,
        channelHash: String,
        groupTitle: String,
        toTop: Boolean,
    ): PlaylistLayout {
        val currentIdx = currentHashes.indexOf(channelHash)
        if (currentIdx == -1 || currentHashes.size < 2) return layout
        val targetIdx = if (toTop) 0 else currentHashes.lastIndex
        val delta = targetIdx - currentIdx
        return moveChannelWithHashes(layout, currentHashes, channelHash, groupTitle, delta)
    }

    private fun mergeUnique(primary: List<String>, secondary: List<String>): List<String> {
        val seen = HashSet<String>(primary.size + secondary.size)
        val result = ArrayList<String>(primary.size + secondary.size)
        for (item in primary) {
            if (seen.add(item)) result.add(item)
        }
        for (item in secondary) {
            if (seen.add(item)) result.add(item)
        }
        return result
    }

    fun hideCategory(layout: PlaylistLayout, groupTitle: String): PlaylistLayout {
        if (groupTitle == FAVORITES_GROUP_KEY) return layout
        return layout.copy(hiddenCategories = layout.hiddenCategories + groupTitle)
    }

    fun unhideCategory(layout: PlaylistLayout, groupTitle: String): PlaylistLayout {
        return layout.copy(hiddenCategories = layout.hiddenCategories - groupTitle)
    }

    fun hideChannel(layout: PlaylistLayout, channelHash: String): PlaylistLayout {
        return layout.copy(hiddenChannels = layout.hiddenChannels + channelHash)
    }

    fun unhideChannel(layout: PlaylistLayout, channelHash: String): PlaylistLayout {
        return layout.copy(hiddenChannels = layout.hiddenChannels - channelHash)
    }

    fun createCategory(
        layout: PlaylistLayout,
        rawName: String,
        existingCategories: List<String> = emptyList(),
    ): PlaylistLayout {
        val name = rawName.trim()
        if (name.isEmpty() || name == FAVORITES_GROUP_KEY) return layout
        val alreadyExists = layout.customCategories.any { it.equals(name, ignoreCase = true) } ||
            existingCategories.any { it.equals(name, ignoreCase = true) }
        if (alreadyExists) {
            // Unhide if it existed and was hidden
            return layout.copy(hiddenCategories = layout.hiddenCategories - name)
        }
        val nextCustom = layout.customCategories + name
        val nextOrder = if (layout.categoryOrder.isNotEmpty() && name !in layout.categoryOrder) {
            layout.categoryOrder + name
        } else {
            layout.categoryOrder
        }
        return layout.copy(
            customCategories = nextCustom,
            categoryOrder = nextOrder,
            hiddenCategories = layout.hiddenCategories - name,
        )
    }

    fun deleteCustomCategory(layout: PlaylistLayout, groupTitle: String): PlaylistLayout {
        if (groupTitle !in layout.customCategories) return layout
        val nextCustom = layout.customCategories.filterNot { it == groupTitle }
        val nextOrder = layout.categoryOrder.filterNot { it == groupTitle }
        val nextHidden = layout.hiddenCategories - groupTitle
        val nextRenames = layout.categoryRenames - groupTitle
        val nextOverrides = layout.channelCategoryOverrides.filterValues { it != groupTitle }
        val nextChannelOrder = layout.channelOrderByCategory - groupTitle
        val nextCategoryEngines = layout.categoryPlayerEngines - groupTitle
        val nextSelection = layout.selectionOrderEntries.filterNot { entry ->
            (entry is SelectionEntry.CategoryItem && entry.groupTitle == groupTitle) ||
                (entry is SelectionEntry.ChannelItem && entry.groupTitle == groupTitle)
        }
        return layout.copy(
            customCategories = nextCustom,
            categoryOrder = nextOrder,
            hiddenCategories = nextHidden,
            categoryRenames = nextRenames,
            channelCategoryOverrides = nextOverrides,
            channelOrderByCategory = nextChannelOrder,
            categoryPlayerEngines = nextCategoryEngines,
            selectionOrderEntries = nextSelection,
        )
    }

    fun renameCategory(layout: PlaylistLayout, groupTitle: String, rawNewName: String): PlaylistLayout {
        if (groupTitle == FAVORITES_GROUP_KEY) return layout
        val newName = rawNewName.trim()
        val nextRenames = layout.categoryRenames.toMutableMap().apply {
            if (newName.isEmpty() || newName == groupTitle) remove(groupTitle) else put(groupTitle, newName)
        }
        return layout.copy(categoryRenames = nextRenames)
    }

    fun renameChannel(layout: PlaylistLayout, channelHash: String, rawNewName: String): PlaylistLayout {
        val newName = rawNewName.trim()
        val nextRenames = layout.channelRenames.toMutableMap().apply {
            if (newName.isEmpty()) remove(channelHash) else put(channelHash, newName)
        }
        return layout.copy(channelRenames = nextRenames)
    }

    fun setChannelSortMode(layout: PlaylistLayout, mode: ChannelSortMode): PlaylistLayout =
        layout.copy(channelSortMode = mode)

    fun setGroupSortMode(layout: PlaylistLayout, mode: GroupSortMode): PlaylistLayout =
        layout.copy(groupSortMode = mode)

    fun setRemoveNamePrefixes(layout: PlaylistLayout, enabled: Boolean): PlaylistLayout =
        layout.copy(removeNamePrefixes = enabled)

    fun moveChannelToCategory(
        layout: PlaylistLayout,
        channelHash: String,
        fromGroup: String,
        toGroup: String,
        currentTargetHashes: List<String>,
        placeAtTop: Boolean = false,
    ): PlaylistLayout = moveChannelsToCategory(
        layout = layout,
        selectedChannels = listOf(ResolvedChannelSelection(channelHash = channelHash, fromGroup = fromGroup)),
        toGroup = toGroup,
        currentTargetHashes = currentTargetHashes,
        placement = if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom,
    )

    fun moveChannelToCategory(
        layout: PlaylistLayout,
        channelHash: String,
        fromGroup: String,
        toGroup: String,
        currentTargetHashes: List<String>,
        placement: MovePlacement,
    ): PlaylistLayout = moveChannelsToCategory(
        layout = layout,
        selectedChannels = listOf(ResolvedChannelSelection(channelHash = channelHash, fromGroup = fromGroup)),
        toGroup = toGroup,
        currentTargetHashes = currentTargetHashes,
        placement = placement,
    )

    /**
     * Moves one or more channels to [toGroup] in exact selection-priority order without
     * duplicates, deletions, or overwriting prior manual ordering of unaffected items.
     */
    fun moveChannelsToCategory(
        layout: PlaylistLayout,
        selectedChannels: List<ResolvedChannelSelection>,
        toGroup: String,
        currentTargetHashes: List<String>,
        placeAtTop: Boolean = false,
    ): PlaylistLayout = moveChannelsToCategory(
        layout = layout,
        selectedChannels = selectedChannels,
        toGroup = toGroup,
        currentTargetHashes = currentTargetHashes,
        placement = if (placeAtTop) MovePlacement.Top else MovePlacement.Bottom,
    )

    fun moveChannelsToCategory(
        layout: PlaylistLayout,
        selectedChannels: List<ResolvedChannelSelection>,
        toGroup: String,
        currentTargetHashes: List<String>,
        placement: MovePlacement,
    ): PlaylistLayout {
        val target = toGroup.trim()
        if (target == FAVORITES_GROUP_KEY || target.isBlank() || selectedChannels.isEmpty()) return layout

        val seenMoved = HashSet<String>(selectedChannels.size)
        val orderedMoved = ArrayList<ResolvedChannelSelection>(selectedChannels.size)
        for (item in selectedChannels) {
            if (item.channelHash.isBlank()) continue
            if (seenMoved.add(item.channelHash)) {
                orderedMoved.add(item)
            }
        }
        if (orderedMoved.isEmpty()) return layout

        val updatedOverrides = layout.channelCategoryOverrides.toMutableMap()
        val removedBySourceGroup = HashMap<String, HashSet<String>>()
        val movedHashes = ArrayList<String>(orderedMoved.size)
        val movedHashSet = HashSet<String>(orderedMoved.size)

        for (item in orderedMoved) {
            movedHashes.add(item.channelHash)
            movedHashSet.add(item.channelHash)
            updatedOverrides[item.channelHash] = target
            if (item.fromGroup != target && item.fromGroup.isNotBlank()) {
                removedBySourceGroup.getOrPut(item.fromGroup) { HashSet() }.add(item.channelHash)
            }
        }

        val updatedOrder = layout.channelOrderByCategory.toMutableMap()
        for ((fromGroup, toRemove) in removedBySourceGroup) {
            updatedOrder[fromGroup]?.let { oldList ->
                val filtered = oldList.filterNot { it in toRemove }
                if (filtered.isEmpty()) updatedOrder.remove(fromGroup) else updatedOrder[fromGroup] = filtered
            }
        }

        val baseTargetOrder = mergeUnique(updatedOrder[target].orEmpty(), currentTargetHashes)
        val existingTarget = baseTargetOrder.filterNot { it in movedHashSet }
        val finalTargetOrder = when (placement) {
            MovePlacement.Top -> mergeUnique(movedHashes, existingTarget)
            MovePlacement.Bottom -> mergeUnique(existingTarget, movedHashes)
            is MovePlacement.BeforeChannel -> {
                val anchorIdx = existingTarget.indexOf(placement.anchorChannelHash)
                if (anchorIdx < 0) {
                    mergeUnique(existingTarget, movedHashes)
                } else {
                    buildList(existingTarget.size + movedHashes.size) {
                        addAll(existingTarget.subList(0, anchorIdx))
                        addAll(movedHashes)
                        addAll(existingTarget.subList(anchorIdx, existingTarget.size))
                    }.let { mergeUnique(it, emptyList()) }
                }
            }
            is MovePlacement.AfterChannel -> {
                val anchorIdx = existingTarget.indexOf(placement.anchorChannelHash)
                if (anchorIdx < 0) {
                    mergeUnique(existingTarget, movedHashes)
                } else {
                    val insertIdx = anchorIdx + 1
                    buildList(existingTarget.size + movedHashes.size) {
                        addAll(existingTarget.subList(0, insertIdx))
                        addAll(movedHashes)
                        addAll(existingTarget.subList(insertIdx, existingTarget.size))
                    }.let { mergeUnique(it, emptyList()) }
                }
            }
        }
        updatedOrder[target] = finalTargetOrder

        return layout.copy(
            hiddenCategories = layout.hiddenCategories - target,
            deletedCategories = layout.deletedCategories - target,
            channelCategoryOverrides = updatedOverrides,
            channelOrderByCategory = updatedOrder,
            channelSortMode = ChannelSortMode.DEFAULT,
        )
    }

    /**
     * Reorders selected channels as a block preserving their exact selection order
     * (first selected highest) and preserving the relative order of unselected channels.
     */
    fun moveSelectedChannels(
        layout: PlaylistLayout,
        currentHashes: List<String>,
        selectedHashesInPriorityOrder: List<String>,
        groupTitle: String,
        delta: Int,
    ): PlaylistLayout {
        if (delta == 0 || currentHashes.size < 2 || selectedHashesInPriorityOrder.isEmpty()) return layout
        val reorderedVisible = reorderSelectedBlock(currentHashes, selectedHashesInPriorityOrder, delta)
            ?: return layout
        val existingSaved = layout.channelOrderByCategory[groupTitle].orEmpty()
        val updatedMap = layout.channelOrderByCategory.toMutableMap().apply {
            put(groupTitle, mergeUnique(reorderedVisible, existingSaved))
        }
        return layout.copy(
            channelOrderByCategory = updatedMap,
            channelSortMode = ChannelSortMode.DEFAULT,
        )
    }

    fun moveSelectedChannelsToEdge(
        layout: PlaylistLayout,
        currentHashes: List<String>,
        selectedHashesInPriorityOrder: List<String>,
        groupTitle: String,
        toTop: Boolean,
    ): PlaylistLayout {
        if (currentHashes.size < 2 || selectedHashesInPriorityOrder.isEmpty()) return layout
        val reorderedVisible = moveSelectedBlockToEdge(currentHashes, selectedHashesInPriorityOrder, toTop)
            ?: return layout
        val existingSaved = layout.channelOrderByCategory[groupTitle].orEmpty()
        val updatedMap = layout.channelOrderByCategory.toMutableMap().apply {
            put(groupTitle, mergeUnique(reorderedVisible, existingSaved))
        }
        return layout.copy(
            channelOrderByCategory = updatedMap,
            channelSortMode = ChannelSortMode.DEFAULT,
        )
    }

    fun moveSelectedCategories(
        layout: PlaylistLayout,
        visibleCategories: List<String>,
        selectedCategoriesInPriorityOrder: List<String>,
        delta: Int,
    ): PlaylistLayout {
        if (delta == 0 || visibleCategories.size < 2 || selectedCategoriesInPriorityOrder.isEmpty()) return layout
        val filteredSelection = selectedCategoriesInPriorityOrder.filter { it != FAVORITES_GROUP_KEY }
        val reorderedVisible = reorderSelectedBlock(visibleCategories, filteredSelection, delta)
            ?: return layout
        return layout.copy(
            categoryOrder = mergeUnique(reorderedVisible, layout.categoryOrder),
            groupSortMode = GroupSortMode.DEFAULT,
        )
    }

    fun moveSelectedCategoriesToEdge(
        layout: PlaylistLayout,
        visibleCategories: List<String>,
        selectedCategoriesInPriorityOrder: List<String>,
        toTop: Boolean,
    ): PlaylistLayout {
        if (visibleCategories.size < 2 || selectedCategoriesInPriorityOrder.isEmpty()) return layout
        val filteredSelection = selectedCategoriesInPriorityOrder.filter { it != FAVORITES_GROUP_KEY }
        val reorderedVisible = moveSelectedBlockToEdge(visibleCategories, filteredSelection, toTop)
            ?: return layout
        return layout.copy(
            categoryOrder = mergeUnique(reorderedVisible, layout.categoryOrder),
            groupSortMode = GroupSortMode.DEFAULT,
        )
    }

    fun hideChannels(layout: PlaylistLayout, channelHashes: Collection<String>): PlaylistLayout {
        if (channelHashes.isEmpty()) return layout
        return layout.copy(hiddenChannels = layout.hiddenChannels + channelHashes)
    }

    fun hideCategories(layout: PlaylistLayout, groupTitles: Collection<String>): PlaylistLayout {
        val valid = groupTitles.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
        if (valid.isEmpty()) return layout
        return layout.copy(hiddenCategories = layout.hiddenCategories + valid)
    }

    fun setSelectionOrderEntries(layout: PlaylistLayout, entries: List<SelectionEntry>): PlaylistLayout =
        layout.copy(selectionOrderEntries = entries)

    fun setChannelPlayerEngine(
        layout: PlaylistLayout,
        channelHash: String,
        engine: ChannelPlayerEngine,
    ): PlaylistLayout {
        if (channelHash.isBlank()) return layout
        val next = layout.channelPlayerEngines.toMutableMap().apply {
            if (engine == ChannelPlayerEngine.DEFAULT) remove(channelHash) else put(channelHash, engine)
        }
        return layout.copy(channelPlayerEngines = next)
    }

    fun setChannelsPlayerEngine(
        layout: PlaylistLayout,
        channelHashes: Collection<String>,
        engine: ChannelPlayerEngine,
    ): PlaylistLayout {
        if (channelHashes.isEmpty()) return layout
        val next = layout.channelPlayerEngines.toMutableMap()
        for (hash in channelHashes) {
            if (hash.isBlank()) continue
            if (engine == ChannelPlayerEngine.DEFAULT) next.remove(hash) else next[hash] = engine
        }
        return layout.copy(channelPlayerEngines = next)
    }

    /**
     * Updates a category's playback engine override.
     * By default ([overrideChannelSettings] = false), existing per-channel overrides inside
     * the category are preserved. When [overrideChannelSettings] is true, all channels in
     * [channelHashesInGroup] are updated (or cleared when [engine] is DEFAULT).
     */
    fun setCategoryPlayerEngine(
        layout: PlaylistLayout,
        groupTitle: String,
        engine: ChannelPlayerEngine,
        channelHashesInGroup: Collection<String> = emptyList(),
        overrideChannelSettings: Boolean = false,
    ): PlaylistLayout = setCategoriesPlayerEngine(
        layout = layout,
        groupTitles = listOf(groupTitle),
        engine = engine,
        channelHashesByGroup = mapOf(groupTitle to channelHashesInGroup),
        overrideChannelSettings = overrideChannelSettings,
    )

    fun setCategoriesPlayerEngine(
        layout: PlaylistLayout,
        groupTitles: Collection<String>,
        engine: ChannelPlayerEngine,
        channelHashesByGroup: Map<String, Collection<String>> = emptyMap(),
        overrideChannelSettings: Boolean = false,
    ): PlaylistLayout {
        val validGroups = groupTitles.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }
        if (validGroups.isEmpty()) return layout
        val nextCategoryEngines = layout.categoryPlayerEngines.toMutableMap()
        val nextChannelEngines = if (overrideChannelSettings) {
            layout.channelPlayerEngines.toMutableMap()
        } else {
            null
        }
        for (group in validGroups) {
            if (engine == ChannelPlayerEngine.DEFAULT) {
                nextCategoryEngines.remove(group)
            } else {
                nextCategoryEngines[group] = engine
            }
            if (nextChannelEngines != null) {
                val hashes = channelHashesByGroup[group].orEmpty()
                for (hash in hashes) {
                    if (hash.isBlank()) continue
                    if (engine == ChannelPlayerEngine.DEFAULT) {
                        nextChannelEngines.remove(hash)
                    } else {
                        nextChannelEngines[hash] = engine
                    }
                }
            }
        }
        return layout.copy(
            categoryPlayerEngines = nextCategoryEngines,
            channelPlayerEngines = nextChannelEngines ?: layout.channelPlayerEngines,
        )
    }

    /**
     * Permanently removes channels from the current playlist layout (distinct from hiding).
     */
    fun deleteChannelsPermanently(
        layout: PlaylistLayout,
        channelHashes: Collection<String>,
    ): PlaylistLayout {
        val valid = channelHashes.filter { it.isNotBlank() }.toHashSet()
        if (valid.isEmpty()) return layout
        val nextOrders = LinkedHashMap<String, List<String>>(layout.channelOrderByCategory.size)
        for ((group, list) in layout.channelOrderByCategory) {
            val filtered = list.filterNot { it in valid }
            if (filtered.isNotEmpty()) nextOrders[group] = filtered
        }
        val nextSelection = layout.selectionOrderEntries.filterNot {
            it is SelectionEntry.ChannelItem && it.channelHash in valid
        }
        return layout.copy(
            deletedChannels = layout.deletedChannels + valid,
            hiddenChannels = layout.hiddenChannels - valid,
            channelCategoryOverrides = layout.channelCategoryOverrides.filterKeys { it !in valid },
            channelRenames = layout.channelRenames.filterKeys { it !in valid },
            channelPlayerEngines = layout.channelPlayerEngines.filterKeys { it !in valid },
            channelOrderByCategory = nextOrders,
            selectionOrderEntries = nextSelection,
        )
    }

    /**
     * Permanently removes categories from the current playlist layout (distinct from hiding).
     */
    fun deleteCategoriesPermanently(
        layout: PlaylistLayout,
        groupTitles: Collection<String>,
    ): PlaylistLayout {
        val valid = groupTitles.filter { it != FAVORITES_GROUP_KEY && it.isNotBlank() }.toHashSet()
        if (valid.isEmpty()) return layout
        val nextSelection = layout.selectionOrderEntries.filterNot { entry ->
            (entry is SelectionEntry.CategoryItem && entry.groupTitle in valid) ||
                (entry is SelectionEntry.ChannelItem && entry.groupTitle in valid)
        }
        return layout.copy(
            deletedCategories = layout.deletedCategories + valid,
            hiddenCategories = layout.hiddenCategories - valid,
            customCategories = layout.customCategories.filterNot { it in valid },
            categoryOrder = layout.categoryOrder.filterNot { it in valid },
            categoryRenames = layout.categoryRenames.filterKeys { it !in valid },
            categoryPlayerEngines = layout.categoryPlayerEngines.filterKeys { it !in valid },
            channelOrderByCategory = layout.channelOrderByCategory.filterKeys { it !in valid },
            channelCategoryOverrides = layout.channelCategoryOverrides.filterValues { it !in valid },
            selectionOrderEntries = nextSelection,
        )
    }

    private fun reorderSelectedBlock(
        currentItems: List<String>,
        selectedInPriorityOrder: List<String>,
        delta: Int,
    ): List<String>? {
        val present = currentItems.toHashSet()
        val seen = HashSet<String>(selectedInPriorityOrder.size)
        val orderedSelected = ArrayList<String>(selectedInPriorityOrder.size)
        for (item in selectedInPriorityOrder) {
            if (item in present && seen.add(item)) orderedSelected.add(item)
        }
        if (orderedSelected.isEmpty()) return null

        val unselected = currentItems.filterNot { it in seen }
        val firstSelectedIdx = currentItems.indexOfFirst { it in seen }
        val unselectedBeforeCount = if (firstSelectedIdx <= 0) 0 else {
            currentItems.subList(0, firstSelectedIdx).count { it !in seen }
        }
        val targetInsertIdx = (unselectedBeforeCount + delta).coerceIn(0, unselected.size)

        return buildList(currentItems.size) {
            addAll(unselected.subList(0, targetInsertIdx))
            addAll(orderedSelected)
            addAll(unselected.subList(targetInsertIdx, unselected.size))
        }
    }

    private fun moveSelectedBlockToEdge(
        currentItems: List<String>,
        selectedInPriorityOrder: List<String>,
        toTop: Boolean,
    ): List<String>? {
        val present = currentItems.toHashSet()
        val seen = HashSet<String>(selectedInPriorityOrder.size)
        val orderedSelected = ArrayList<String>(selectedInPriorityOrder.size)
        for (item in selectedInPriorityOrder) {
            if (item in present && seen.add(item)) orderedSelected.add(item)
        }
        if (orderedSelected.isEmpty()) return null
        val unselected = currentItems.filterNot { it in seen }
        return if (toTop) {
            mergeUnique(orderedSelected, unselected)
        } else {
            mergeUnique(unselected, orderedSelected)
        }
    }
}
