package com.example.model

/**
 * A single user selection entry recorded in exact check-time order.
 * Channels are keyed exclusively by their SHA-256 hash so stream URLs are never stored in plain text.
 */
sealed interface SelectionEntry {
    data class CategoryItem(val groupTitle: String) : SelectionEntry

    data class ChannelItem(
        val channelHash: String,
        val channelId: String = "",
        val groupTitle: String,
    ) : SelectionEntry
}

/**
 * Tracks active multi-selection state using exact chronological check-time order.
 *
 * Rules enforced:
 * 1. Earlier-checked items always have higher priority; checking later items never changes earlier ones.
 * 2. Selecting a category extends to all channels inside it without duplicate processing.
 * 3. When operating inside a category where the user explicitly checked channels, those channel
 *    selections take precedence over any category-level selection.
 */
data class SelectionPriorityState(
    val entries: List<SelectionEntry> = emptyList(),
) {
    val hasSelection: Boolean get() = entries.isNotEmpty()

    val selectedCategoriesInOrder: List<String>
        get() = entries.mapNotNull { (it as? SelectionEntry.CategoryItem)?.groupTitle }

    val selectedChannelsInOrder: List<SelectionEntry.ChannelItem>
        get() = entries.mapNotNull { it as? SelectionEntry.ChannelItem }

    fun isCategorySelected(groupTitle: String): Boolean =
        entries.any { it is SelectionEntry.CategoryItem && it.groupTitle == groupTitle }

    fun isChannelSelected(channelHash: String): Boolean =
        entries.any { it is SelectionEntry.ChannelItem && it.channelHash == channelHash }

    fun categoryPriorityNumber(groupTitle: String): Int? {
        var rank = 0
        for (entry in entries) {
            rank++
            if (entry is SelectionEntry.CategoryItem && entry.groupTitle == groupTitle) return rank
        }
        return null
    }

    fun channelPriorityNumber(channelHash: String): Int? {
        var rank = 0
        for (entry in entries) {
            rank++
            if (entry is SelectionEntry.ChannelItem && entry.channelHash == channelHash) return rank
        }
        return null
    }

    fun toggleCategory(groupTitle: String): SelectionPriorityState {
        if (groupTitle == FAVORITES_GROUP_KEY || groupTitle.isBlank()) return this
        val existingIdx = entries.indexOfFirst {
            it is SelectionEntry.CategoryItem && it.groupTitle == groupTitle
        }
        val next = if (existingIdx >= 0) {
            entries.toMutableList().apply { removeAt(existingIdx) }
        } else {
            entries + SelectionEntry.CategoryItem(groupTitle)
        }
        return SelectionPriorityState(next)
    }

    fun toggleChannel(
        channelHash: String,
        channelId: String,
        groupTitle: String,
    ): SelectionPriorityState {
        if (channelHash.isBlank()) return this
        val existingIdx = entries.indexOfFirst {
            it is SelectionEntry.ChannelItem && it.channelHash == channelHash
        }
        val next = if (existingIdx >= 0) {
            entries.toMutableList().apply { removeAt(existingIdx) }
        } else {
            entries + SelectionEntry.ChannelItem(
                channelHash = channelHash,
                channelId = channelId,
                groupTitle = groupTitle,
            )
        }
        return SelectionPriorityState(next)
    }

    fun clear(): SelectionPriorityState = EMPTY

    /**
     * Converts to a lightweight UI-safe map of category -> 1-based global check-time priority.
     */
    fun toCategoryPriorityMap(): Map<String, Int> {
        if (entries.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, Int>()
        var rank = 0
        for (entry in entries) {
            rank++
            if (entry is SelectionEntry.CategoryItem) {
                result.putIfAbsent(entry.groupTitle, rank)
            }
        }
        return result
    }

    /**
     * Converts to a lightweight UI-safe map of channelId -> 1-based global check-time priority,
     * falling back to resolving against [visibleGroups] via [hashOf] when an entry was loaded from disk.
     */
    fun toChannelPriorityMap(
        visibleGroups: List<ChannelGroup>,
        hashOf: (String) -> String,
    ): Map<String, Int> {
        if (entries.isEmpty()) return emptyMap()
        val explicitRankByHash = HashMap<String, Int>()
        val explicitRankById = LinkedHashMap<String, Int>()
        var needsHashLookup = false
        var rank = 0
        for (entry in entries) {
            rank++
            if (entry is SelectionEntry.ChannelItem) {
                explicitRankByHash.putIfAbsent(entry.channelHash, rank)
                if (entry.channelId.isNotEmpty()) {
                    explicitRankById.putIfAbsent(entry.channelId, rank)
                } else {
                    needsHashLookup = true
                }
            }
        }
        if (!needsHashLookup) return explicitRankById
        val result = LinkedHashMap<String, Int>(explicitRankById)
        for (group in visibleGroups) {
            for (channel in group.channels) {
                val h = hashOf(channel.streamUrl)
                val r = explicitRankByHash[h] ?: continue
                result.putIfAbsent(channel.id, r)
            }
        }
        return result
    }

    companion object {
        val EMPTY = SelectionPriorityState()
    }
}

/**
 * Resolved, deduplicated batch operation target honoring check-time selection priority.
 */
data class ResolvedChannelSelection(
    val channelHash: String,
    val fromGroup: String,
)

object SelectionPriorityResolver {

    /**
     * Resolves unique channels in exact check-time priority order:
     * - If [currentGroupScope] is a real category and contains explicitly checked channels,
     *   ONLY those explicitly checked channels (in selection order) govern operations inside that category.
     * - Otherwise, walks [state.entries] chronologically: each checked channel adds itself, and each
     *   checked category expands to all channels inside it in their current order, deduplicating via HashSet
     *   so overlapping category + channel selections are never processed twice.
     */
    fun resolveOrderedChannels(
        state: SelectionPriorityState,
        visibleGroups: List<ChannelGroup>,
        hashOf: (String) -> String,
        currentGroupScope: String? = null,
    ): List<ResolvedChannelSelection> {
        if (!state.hasSelection) return emptyList()

        val groupByTitle = HashMap<String, ChannelGroup>(visibleGroups.size)
        for (g in visibleGroups) groupByTitle[g.title] = g

        val realScope = currentGroupScope?.takeIf { it != FAVORITES_GROUP_KEY }
        if (realScope != null) {
            val explicitInScope = state.entries.mapNotNull { entry ->
                if (entry is SelectionEntry.ChannelItem && entry.groupTitle == realScope) entry else null
            }
            if (explicitInScope.isNotEmpty()) {
                val seen = HashSet<String>(explicitInScope.size)
                return buildList(explicitInScope.size) {
                    for (item in explicitInScope) {
                        if (seen.add(item.channelHash)) {
                            add(ResolvedChannelSelection(channelHash = item.channelHash, fromGroup = item.groupTitle))
                        }
                    }
                }
            }
        }

        val seen = HashSet<String>()
        val result = ArrayList<ResolvedChannelSelection>()
        // Globally, when both a category and channels inside it are checked, category takes priority
        // while keeping exact check-time order among categories and among standalone channels.
        for (entry in state.entries) {
            if (entry is SelectionEntry.CategoryItem) {
                val group = groupByTitle[entry.groupTitle] ?: continue
                for (channel in group.channels) {
                    val hash = hashOf(channel.streamUrl)
                    if (seen.add(hash)) {
                        result.add(
                            ResolvedChannelSelection(
                                channelHash = hash,
                                fromGroup = entry.groupTitle,
                            )
                        )
                    }
                }
            }
        }
        for (entry in state.entries) {
            if (entry is SelectionEntry.ChannelItem) {
                if (seen.add(entry.channelHash)) {
                    result.add(
                        ResolvedChannelSelection(
                            channelHash = entry.channelHash,
                            fromGroup = entry.groupTitle,
                        )
                    )
                }
            }
        }
        return result
    }

    /**
     * Resolves unique explicitly checked categories in exact check-time priority order.
     */
    fun resolveOrderedCategories(state: SelectionPriorityState): List<String> {
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        for (entry in state.entries) {
            if (entry is SelectionEntry.CategoryItem && entry.groupTitle != FAVORITES_GROUP_KEY) {
                if (seen.add(entry.groupTitle)) result.add(entry.groupTitle)
            }
        }
        return result
    }

    /**
     * Returns true when [currentGroupScope] is a specific category with explicit channel checks.
     */
    fun hasExplicitChannelSelectionInGroup(
        state: SelectionPriorityState,
        currentGroupScope: String?,
    ): Boolean {
        val realScope = currentGroupScope?.takeIf { it != FAVORITES_GROUP_KEY } ?: return false
        return state.entries.any { it is SelectionEntry.ChannelItem && it.groupTitle == realScope }
    }
}
