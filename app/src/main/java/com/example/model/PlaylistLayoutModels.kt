package com.example.model

/**
 * Per-playlist customization state. Channels are identified solely by their
 * SHA-256 hash ("sha256:...") so stream URLs are never stored in plain text.
 */
data class PlaylistLayout(
    val categoryOrder: List<String> = emptyList(),
    val hiddenCategories: Set<String> = emptySet(),
    val channelOrderByCategory: Map<String, List<String>> = emptyMap(),
    val hiddenChannels: Set<String> = emptySet(),
    val channelCategoryOverrides: Map<String, String> = emptyMap(),
) {
    val isCustomized: Boolean
        get() = categoryOrder.isNotEmpty() ||
            hiddenCategories.isNotEmpty() ||
            channelOrderByCategory.isNotEmpty() ||
            hiddenChannels.isNotEmpty() ||
            channelCategoryOverrides.isNotEmpty()

    /**
     * Applies saved category order, category overrides, hidden flags, and per-category
     * channel order to the provider's raw channel list. New categories and new channels
     * are appended at the end in provider order.
     */
    fun applyTo(
        rawChannels: List<Channel>,
        hashOf: (String) -> String,
    ): AppliedPlaylistLayout {
        val rawGrouped = LinkedHashMap<String, MutableList<Pair<String, Channel>>>()
        val rawCountsByCategory = LinkedHashMap<String, Int>()
        val hiddenChannelItems = mutableListOf<HiddenChannelItem>()

        for (channel in rawChannels) {
            val hash = hashOf(channel.streamUrl)
            val targetGroup = channelCategoryOverrides[hash]?.takeIf { it.isNotBlank() }
                ?: channel.groupTitle
            val effectiveChannel = if (targetGroup == channel.groupTitle) {
                channel
            } else {
                channel.copy(groupTitle = targetGroup)
            }
            rawGrouped.getOrPut(targetGroup) { mutableListOf() }.add(hash to effectiveChannel)
            rawCountsByCategory[targetGroup] = (rawCountsByCategory[targetGroup] ?: 0) + 1

            if (hash in hiddenChannels) {
                hiddenChannelItems.add(
                    HiddenChannelItem(
                        channelHash = hash,
                        name = effectiveChannel.name,
                        fallbackIndex = effectiveChannel.fallbackIndex,
                        groupTitle = effectiveChannel.groupTitle,
                    )
                )
            }
        }

        val hiddenCategoryItems = rawCountsByCategory.entries
            .filter { (title, _) -> title in hiddenCategories }
            .map { (title, count) -> HiddenCategoryItem(title = title, channelCount = count) }

        val allGroupTitles = rawGrouped.keys.toList()
        val orderedGroupTitles = orderStrings(
            items = allGroupTitles,
            savedOrder = categoryOrder,
        )

        val visibleGroups = mutableListOf<ChannelGroup>()
        val visibleChannels = mutableListOf<Channel>()
        val visibleCategoryTitles = mutableListOf<String>()

        for (groupTitle in orderedGroupTitles) {
            if (groupTitle in hiddenCategories) continue
            val entries = rawGrouped[groupTitle].orEmpty()
                .filter { (hash, _) -> hash !in hiddenChannels }
            if (entries.isEmpty()) continue

            val savedChannelOrder = channelOrderByCategory[groupTitle].orEmpty()
            val orderedEntries = orderPairsByHash(entries, savedChannelOrder)
            val channelsInGroup = orderedEntries.map { it.second }

            visibleCategoryTitles.add(groupTitle)
            visibleGroups.add(ChannelGroup(title = groupTitle, channels = channelsInGroup))
            visibleChannels.addAll(channelsInGroup)
        }

        return AppliedPlaylistLayout(
            visibleChannels = visibleChannels,
            visibleGroups = visibleGroups,
            visibleCategories = visibleCategoryTitles,
            hiddenCategories = hiddenCategoryItems,
            hiddenChannels = hiddenChannelItems,
        )
    }

    private fun orderStrings(items: List<String>, savedOrder: List<String>): List<String> {
        if (savedOrder.isEmpty()) return items
        val present = items.toHashSet()
        val added = HashSet<String>(items.size)
        val result = ArrayList<String>(items.size)
        for (item in savedOrder) {
            if (item in present && added.add(item)) {
                result.add(item)
            }
        }
        for (item in items) {
            if (added.add(item)) {
                result.add(item)
            }
        }
        return result
    }

    private fun orderPairsByHash(
        entries: List<Pair<String, Channel>>,
        savedOrder: List<String>,
    ): List<Pair<String, Channel>> {
        if (savedOrder.isEmpty()) return entries
        val rankMap = HashMap<String, Int>(savedOrder.size)
        savedOrder.forEachIndexed { idx, hash ->
            if (hash !in rankMap) rankMap[hash] = idx
        }
        // Stable sort puts saved hashes first in saved order and new channels at the end in provider order
        return entries.withIndex()
            .sortedWith(
                compareBy<IndexedValue<Pair<String, Channel>>>(
                    { rankMap[it.value.first] ?: Int.MAX_VALUE },
                    { it.index },
                )
            )
            .map { it.value }
    }
}

data class AppliedPlaylistLayout(
    val visibleChannels: List<Channel>,
    val visibleGroups: List<ChannelGroup>,
    val visibleCategories: List<String>,
    val hiddenCategories: List<HiddenCategoryItem>,
    val hiddenChannels: List<HiddenChannelItem>,
)

data class HiddenCategoryItem(
    val title: String,
    val channelCount: Int,
)

data class HiddenChannelItem(
    val channelHash: String,
    val name: String,
    val fallbackIndex: Int? = null,
    val groupTitle: String,
)

sealed interface MoveTarget {
    data class ChannelMove(
        val channelId: String,
        val channelHash: String,
        val groupTitle: String,
    ) : MoveTarget

    data class CategoryMove(
        val groupTitle: String,
    ) : MoveTarget
}
