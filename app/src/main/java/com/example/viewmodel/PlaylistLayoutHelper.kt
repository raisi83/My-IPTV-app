package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.PlaylistLayout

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
        return layout.copy(
            customCategories = nextCustom,
            categoryOrder = nextOrder,
            hiddenCategories = nextHidden,
            categoryRenames = nextRenames,
            channelCategoryOverrides = nextOverrides,
            channelOrderByCategory = nextChannelOrder,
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
    ): PlaylistLayout {
        val target = toGroup.trim()
        if (target == FAVORITES_GROUP_KEY || target.isBlank() || fromGroup == target) return layout

        val updatedOverrides = layout.channelCategoryOverrides.toMutableMap().apply {
            put(channelHash, target)
        }
        val updatedOrder = layout.channelOrderByCategory.toMutableMap()
        updatedOrder[fromGroup]?.let { oldList ->
            val filtered = oldList.filter { it != channelHash }
            if (filtered.isEmpty()) updatedOrder.remove(fromGroup) else updatedOrder[fromGroup] = filtered
        }
        val targetList = (updatedOrder[target] ?: currentTargetHashes).toMutableList()
        if (channelHash !in targetList) {
            targetList.add(channelHash)
        }
        updatedOrder[target] = targetList

        return layout.copy(
            hiddenCategories = layout.hiddenCategories - target,
            channelCategoryOverrides = updatedOverrides,
            channelOrderByCategory = updatedOrder,
        )
    }
}
