package com.example.model

enum class ChannelSortMode(val storageValue: String) {
    DEFAULT("default"),
    NAME_ASC("name_asc"),
    NAME_DESC("name_desc"),
    ;

    companion object {
        fun fromStorage(value: String?): ChannelSortMode =
            entries.firstOrNull { it.storageValue == value } ?: DEFAULT
    }
}

enum class GroupSortMode(val storageValue: String) {
    DEFAULT("default"),
    NAME_ASC("name_asc"),
    NAME_DESC("name_desc"),
    ;

    companion object {
        fun fromStorage(value: String?): GroupSortMode =
            entries.firstOrNull { it.storageValue == value } ?: DEFAULT
    }
}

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
    val customCategories: List<String> = emptyList(),
    val categoryRenames: Map<String, String> = emptyMap(),
    val channelRenames: Map<String, String> = emptyMap(),
    val channelSortMode: ChannelSortMode = ChannelSortMode.DEFAULT,
    val groupSortMode: GroupSortMode = GroupSortMode.DEFAULT,
    val removeNamePrefixes: Boolean = false,
) {
    val isCustomized: Boolean
        get() = categoryOrder.isNotEmpty() ||
            hiddenCategories.isNotEmpty() ||
            channelOrderByCategory.isNotEmpty() ||
            hiddenChannels.isNotEmpty() ||
            channelCategoryOverrides.isNotEmpty() ||
            customCategories.isNotEmpty() ||
            categoryRenames.isNotEmpty() ||
            channelRenames.isNotEmpty() ||
            channelSortMode != ChannelSortMode.DEFAULT ||
            groupSortMode != GroupSortMode.DEFAULT ||
            removeNamePrefixes

    /**
     * Applies saved category order, custom categories, category overrides, renames,
     * hidden flags, sorting, prefix cleanup, and per-category channel order to the
     * provider's raw channel list. New categories and new channels are appended at the
     * end in provider order when sort mode is DEFAULT.
     */
    fun applyTo(
        rawChannels: List<Channel>,
        hashOf: (String) -> String,
    ): AppliedPlaylistLayout {
        val rawGrouped = LinkedHashMap<String, MutableList<Pair<String, Channel>>>()
        val rawCountsByCategory = LinkedHashMap<String, Int>()
        val hiddenChannelItems = mutableListOf<HiddenChannelItem>()

        // Ensure custom user-created categories exist even when empty
        for (custom in customCategories) {
            val trimmed = custom.trim()
            if (trimmed.isNotEmpty() && trimmed != FAVORITES_GROUP_KEY) {
                rawGrouped.getOrPut(trimmed) { mutableListOf() }
                rawCountsByCategory.putIfAbsent(trimmed, 0)
            }
        }

        for (channel in rawChannels) {
            val hash = hashOf(channel.streamUrl)
            val targetGroup = channelCategoryOverrides[hash]?.takeIf { it.isNotBlank() }
                ?: channel.groupTitle
            val customName = channelRenames[hash]?.takeIf { it.isNotBlank() }
            val effectiveName = customName ?: if (removeNamePrefixes) {
                stripChannelNamePrefixes(channel.name)
            } else {
                channel.name
            }
            val effectiveChannel = if (targetGroup == channel.groupTitle && effectiveName == channel.name) {
                channel
            } else {
                channel.copy(groupTitle = targetGroup, name = effectiveName)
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
        val orderedGroupTitles = when (groupSortMode) {
            GroupSortMode.DEFAULT -> orderStrings(items = allGroupTitles, savedOrder = categoryOrder)
            GroupSortMode.NAME_ASC -> allGroupTitles.sortedBy { resolveGroupDisplayName(it, categoryRenames).lowercase() }
            GroupSortMode.NAME_DESC -> allGroupTitles.sortedByDescending { resolveGroupDisplayName(it, categoryRenames).lowercase() }
        }

        val customCategorySet = customCategories.toHashSet()
        val visibleGroups = mutableListOf<ChannelGroup>()
        val visibleChannels = mutableListOf<Channel>()
        val visibleCategoryTitles = mutableListOf<String>()

        for (groupTitle in orderedGroupTitles) {
            if (groupTitle in hiddenCategories) continue
            val entries = rawGrouped[groupTitle].orEmpty()
                .filter { (hash, _) -> hash !in hiddenChannels }
            // Keep user-created custom categories visible even when empty
            if (entries.isEmpty() && groupTitle !in customCategorySet) continue

            val orderedEntries = when (channelSortMode) {
                ChannelSortMode.DEFAULT -> orderPairsByHash(entries, channelOrderByCategory[groupTitle].orEmpty())
                ChannelSortMode.NAME_ASC -> entries.sortedBy { it.second.name.lowercase() }
                ChannelSortMode.NAME_DESC -> entries.sortedByDescending { it.second.name.lowercase() }
            }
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

fun resolveGroupDisplayName(rawTitle: String, renames: Map<String, String>): String =
    renames[rawTitle]?.takeIf { it.isNotBlank() } ?: rawTitle

private val DECORATIVE_PREFIX_REGEX = Regex("""^(?:#+\s*|\[[^\]]{1,12}\]\s*|\|[^|]{1,12}\|\s*|[A-Za-z]{2,4}\s*[:|•\-/]\s*)+""")
private val DECORATIVE_SUFFIX_REGEX = Regex("""(?:\s*#+)$""")

/**
 * Removes common IPTV decorative prefixes/tags (e.g. "### Iran ###", "IR | ", "US: ", "[HD] ")
 * while guaranteeing a non-empty fallback to the original name.
 */
fun stripChannelNamePrefixes(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return rawName
    val stripped = trimmed
        .replace(DECORATIVE_PREFIX_REGEX, "")
        .replace(DECORATIVE_SUFFIX_REGEX, "")
        .trim()
    return stripped.ifEmpty { trimmed }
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
