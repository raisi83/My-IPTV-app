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
 * Per-channel or per-category playback engine override using only the real engines
 * implemented in My IPTV (ExoPlayer and MPV).
 */
enum class ChannelPlayerEngine(val storageValue: String) {
    DEFAULT("default"),
    EXOPLAYER("exoplayer"),
    MPV("mpv"),
    ;

    fun resolveUseMpv(globalUseMpv: Boolean): Boolean = when (this) {
        DEFAULT -> globalUseMpv
        EXOPLAYER -> false
        MPV -> true
    }

    companion object {
        fun fromStorage(value: String?): ChannelPlayerEngine =
            entries.firstOrNull { it.storageValue == value } ?: DEFAULT
    }
}

/**
 * Exact destination placement when moving one or more channels to a category.
 */
sealed interface MovePlacement {
    data object Top : MovePlacement
    data object Bottom : MovePlacement
    data class BeforeChannel(val anchorChannelHash: String) : MovePlacement
    data class AfterChannel(val anchorChannelHash: String) : MovePlacement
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
    val selectionOrderEntries: List<SelectionEntry> = emptyList(),
    val channelPlayerEngines: Map<String, ChannelPlayerEngine> = emptyMap(),
    val categoryPlayerEngines: Map<String, ChannelPlayerEngine> = emptyMap(),
    val deletedChannels: Set<String> = emptySet(),
    val deletedCategories: Set<String> = emptySet(),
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
            removeNamePrefixes ||
            selectionOrderEntries.isNotEmpty() ||
            channelPlayerEngines.isNotEmpty() ||
            categoryPlayerEngines.isNotEmpty() ||
            deletedChannels.isNotEmpty() ||
            deletedCategories.isNotEmpty()

    /**
     * True only when at least one customization requires per-channel SHA-256 hashing.
     * Skipping hashing when false avoids 20,000+ SHA-256 computations on startup.
     */
    val needsChannelHash: Boolean
        get() = hiddenChannels.isNotEmpty() ||
            deletedChannels.isNotEmpty() ||
            channelCategoryOverrides.isNotEmpty() ||
            channelRenames.isNotEmpty() ||
            channelOrderByCategory.isNotEmpty()

    /**
     * Resolves the effective playback engine for a channel:
     * 1. Channel-specific override
     * 2. Category-specific override
     * 3. Global app default
     */
    fun resolvePlayerEngine(channelHash: String, groupTitle: String): ChannelPlayerEngine {
        val chOverride = channelPlayerEngines[channelHash]
        if (chOverride != null && chOverride != ChannelPlayerEngine.DEFAULT) return chOverride
        val catOverride = categoryPlayerEngines[groupTitle]
        if (catOverride != null && catOverride != ChannelPlayerEngine.DEFAULT) return catOverride
        return ChannelPlayerEngine.DEFAULT
    }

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
        val needHidden = hiddenChannels.isNotEmpty()
        val needDeletedChannels = deletedChannels.isNotEmpty()
        val needDeletedCategories = deletedCategories.isNotEmpty()
        val needOverrides = channelCategoryOverrides.isNotEmpty()
        val needRenames = channelRenames.isNotEmpty()
        val needChannelOrder = channelOrderByCategory.isNotEmpty() && channelSortMode == ChannelSortMode.DEFAULT
        val needHiddenCategories = hiddenCategories.isNotEmpty()
        val computeHashes = needHidden || needDeletedChannels || needOverrides || needRenames || needChannelOrder

        val rawGrouped = LinkedHashMap<String, MutableList<Channel>>(64)
        val hashesByGroup = if (needChannelOrder) LinkedHashMap<String, MutableList<String>>(64) else null
        val hiddenCategoryCounts = if (needHiddenCategories) LinkedHashMap<String, Int>() else null
        val hiddenChannelItems = if (needHidden) mutableListOf<HiddenChannelItem>() else emptyList()
        val hiddenChannelItemsMutable = hiddenChannelItems as? MutableList<HiddenChannelItem>
        val seenHiddenChannelHashes = if (needHidden) HashSet<String>(hiddenChannels.size) else null

        // Ensure custom user-created categories exist even when empty
        for (custom in customCategories) {
            val trimmed = custom.trim()
            if (trimmed.isNotEmpty() && trimmed != FAVORITES_GROUP_KEY && (!needDeletedCategories || trimmed !in deletedCategories)) {
                rawGrouped.getOrPut(trimmed) { ArrayList() }
                hashesByGroup?.getOrPut(trimmed) { ArrayList() }
                hiddenCategoryCounts?.putIfAbsent(trimmed, 0)
            }
        }

        val stripPrefixes = removeNamePrefixes
        for (channel in rawChannels) {
            val hash = if (computeHashes) hashOf(channel.streamUrl) else ""
            if (needDeletedChannels && hash in deletedChannels) continue
            val targetGroup = if (needOverrides) {
                channelCategoryOverrides[hash]?.takeIf { it.isNotBlank() } ?: channel.groupTitle
            } else {
                channel.groupTitle
            }
            if (needDeletedCategories && targetGroup in deletedCategories) continue
            val customName = if (needRenames) {
                channelRenames[hash]?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val effectiveName = customName ?: if (stripPrefixes) {
                stripChannelNamePrefixes(channel.name)
            } else {
                channel.name
            }
            val effectiveChannel = if (targetGroup == channel.groupTitle && effectiveName == channel.name) {
                channel
            } else {
                channel.copy(groupTitle = targetGroup, name = effectiveName)
            }

            if (hiddenCategoryCounts != null) {
                hiddenCategoryCounts[targetGroup] = (hiddenCategoryCounts[targetGroup] ?: 0) + 1
            }

            if (needHidden && hash in hiddenChannels) {
                rawGrouped.getOrPut(targetGroup) { ArrayList() }
                if (seenHiddenChannelHashes?.add(hash) == true) {
                    hiddenChannelItemsMutable?.add(
                        HiddenChannelItem(
                            channelHash = hash,
                            name = effectiveChannel.name,
                            fallbackIndex = effectiveChannel.fallbackIndex,
                            groupTitle = effectiveChannel.groupTitle,
                        )
                    )
                }
                continue
            }

            var groupList = rawGrouped[targetGroup]
            if (groupList == null) {
                groupList = ArrayList()
                rawGrouped[targetGroup] = groupList
            }
            groupList.add(effectiveChannel)

            if (hashesByGroup != null) {
                var groupHashes = hashesByGroup[targetGroup]
                if (groupHashes == null) {
                    groupHashes = ArrayList()
                    hashesByGroup[targetGroup] = groupHashes
                }
                groupHashes.add(hash)
            }
        }

        val hiddenCategoryItems = if (hiddenCategoryCounts != null) {
            hiddenCategoryCounts.entries
                .filter { (title, _) -> title in hiddenCategories }
                .map { (title, count) -> HiddenCategoryItem(title = title, channelCount = count) }
        } else {
            emptyList()
        }

        val allGroupTitles = rawGrouped.keys.toList()
        val orderedGroupTitles = when (groupSortMode) {
            GroupSortMode.DEFAULT -> orderStrings(items = allGroupTitles, savedOrder = categoryOrder)
            GroupSortMode.NAME_ASC -> allGroupTitles.sortedBy { resolveGroupDisplayName(it, categoryRenames).lowercase() }
            GroupSortMode.NAME_DESC -> allGroupTitles.sortedByDescending { resolveGroupDisplayName(it, categoryRenames).lowercase() }
        }

        val customCategorySet = if (customCategories.isNotEmpty()) customCategories.toHashSet() else emptySet()
        val visibleGroups = ArrayList<ChannelGroup>(orderedGroupTitles.size)
        val visibleChannels = ArrayList<Channel>(rawChannels.size)
        val visibleCategoryTitles = ArrayList<String>(orderedGroupTitles.size)

        for (groupTitle in orderedGroupTitles) {
            if (needHiddenCategories && groupTitle in hiddenCategories) continue
            val groupChannels = rawGrouped[groupTitle].orEmpty()
            // Keep user-created custom categories visible even when empty
            if (groupChannels.isEmpty() && groupTitle !in customCategorySet) continue

            val orderedChannels = when (channelSortMode) {
                ChannelSortMode.DEFAULT -> {
                    val savedOrder = if (needChannelOrder) channelOrderByCategory[groupTitle] else null
                    val groupHashes = hashesByGroup?.get(groupTitle)
                    if (savedOrder.isNullOrEmpty() || groupHashes == null) {
                        groupChannels
                    } else {
                        orderChannelsByHash(groupChannels, groupHashes, savedOrder)
                    }
                }
                ChannelSortMode.NAME_ASC -> groupChannels.sortedBy { it.name.lowercase() }
                ChannelSortMode.NAME_DESC -> groupChannels.sortedByDescending { it.name.lowercase() }
            }

            visibleCategoryTitles.add(groupTitle)
            visibleGroups.add(ChannelGroup(title = groupTitle, channels = orderedChannels))
            visibleChannels.addAll(orderedChannels)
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

    private fun orderChannelsByHash(
        channels: List<Channel>,
        hashes: List<String>,
        savedOrder: List<String>,
    ): List<Channel> {
        val rankMap = HashMap<String, Int>(savedOrder.size)
        for (idx in savedOrder.indices) {
            rankMap.putIfAbsent(savedOrder[idx], idx)
        }
        val indices = IntArray(channels.size) { it }
        val sortedIndices = indices.sortedWith(
            compareBy<Int>(
                { rankMap[hashes[it]] ?: Int.MAX_VALUE },
                { it },
            )
        )
        val result = ArrayList<Channel>(channels.size)
        for (idx in sortedIndices) {
            result.add(channels[idx])
        }
        return result
    }
}

fun resolveGroupDisplayName(rawTitle: String, renames: Map<String, String>): String =
    renames[rawTitle]?.takeIf { it.isNotBlank() } ?: rawTitle

private val DECORATIVE_PREFIX_REGEX = Regex("""^(?:#+\s*|\[[^\]]{1,12}\]\s*|\|[^|]{1,12}\|\s*|[A-Za-z]{2,4}\s*[:|•\-/]\s*)+""")
private val DECORATIVE_SUFFIX_REGEX = Regex("""(?:\s*#+)$""")

private fun mightHaveDecorativePrefixOrSuffix(trimmed: String): Boolean {
    val first = trimmed[0]
    if (first == '#' || first == '[' || first == '|' || trimmed[trimmed.length - 1] == '#') {
        return true
    }
    if ((first in 'A'..'Z') || (first in 'a'..'z')) {
        val scanLimit = minOf(trimmed.length, 8)
        for (i in 2 until scanLimit) {
            val c = trimmed[i]
            if (c == ':' || c == '|' || c == '•' || c == '-' || c == '/') return true
        }
    }
    return false
}

/**
 * Removes common IPTV decorative prefixes/tags (e.g. "### Iran ###", "IR | ", "US: ", "[HD] ")
 * while guaranteeing a non-empty fallback to the original name.
 */
fun stripChannelNamePrefixes(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty() || !mightHaveDecorativePrefixOrSuffix(trimmed)) {
        return if (trimmed.isEmpty()) rawName else trimmed
    }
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
        val isFavorites: Boolean = false,
    ) : MoveTarget

    data class CategoryMove(
        val groupTitle: String,
    ) : MoveTarget
}
