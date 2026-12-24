package com.example.viewmodel

import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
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
        // Preserve any hidden categories in their relative spots at the end
        val mergedOrder = buildList {
            addAll(reorderedVisible)
            layout.categoryOrder.forEach { if (it !in this) add(it) }
        }
        return layout.copy(categoryOrder = mergedOrder)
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
        val currentIdx = currentHashes.indexOf(channelHash)
        if (currentIdx == -1) return layout
        val targetIdx = (currentIdx + delta).coerceIn(0, currentHashes.lastIndex)
        if (targetIdx == currentIdx) return layout

        val reorderedHashes = currentHashes.toMutableList().apply {
            removeAt(currentIdx)
            add(targetIdx, channelHash)
        }
        // Preserve any hidden channel hashes in this category so unhiding keeps order stable
        val existingSaved = layout.channelOrderByCategory[groupTitle].orEmpty()
        val mergedHashes = buildList {
            addAll(reorderedHashes)
            existingSaved.forEach { if (it !in this) add(it) }
        }
        val updatedMap = layout.channelOrderByCategory.toMutableMap().apply {
            put(groupTitle, mergedHashes)
        }
        return layout.copy(channelOrderByCategory = updatedMap)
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
        val currentHashes = visibleChannelsInGroup.map { hashOf(it.streamUrl) }
        val currentIdx = currentHashes.indexOf(channelHash)
        if (currentIdx == -1 || currentHashes.size < 2) return layout
        val targetIdx = if (toTop) 0 else currentHashes.lastIndex
        val delta = targetIdx - currentIdx
        return moveChannel(layout, visibleChannelsInGroup, hashOf, channelHash, groupTitle, delta)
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

    fun moveChannelToCategory(
        layout: PlaylistLayout,
        channelHash: String,
        fromGroup: String,
        toGroup: String,
        currentTargetHashes: List<String>,
    ): PlaylistLayout {
        if (toGroup == FAVORITES_GROUP_KEY || toGroup.isBlank() || fromGroup == toGroup) return layout

        val updatedOverrides = layout.channelCategoryOverrides.toMutableMap().apply {
            put(channelHash, toGroup)
        }
        val updatedOrder = layout.channelOrderByCategory.toMutableMap()
        updatedOrder[fromGroup]?.let { oldList ->
            val filtered = oldList.filter { it != channelHash }
            if (filtered.isEmpty()) updatedOrder.remove(fromGroup) else updatedOrder[fromGroup] = filtered
        }
        val targetList = (updatedOrder[toGroup] ?: currentTargetHashes).toMutableList()
        if (channelHash !in targetList) {
            targetList.add(channelHash)
        }
        updatedOrder[toGroup] = targetList

        // Also ensure target category is visible if user explicitly moves a channel into it
        return layout.copy(
            hiddenCategories = layout.hiddenCategories - toGroup,
            channelCategoryOverrides = updatedOverrides,
            channelOrderByCategory = updatedOrder,
        )
    }
}
