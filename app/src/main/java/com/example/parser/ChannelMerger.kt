package com.example.parser

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.ChannelQualityVariant
import java.util.Locale

/**
 * Detects quality tags in IPTV channel names and merges matching multi-quality
 * variants within the same category, ordered from highest to lowest quality.
 */
object ChannelMerger {

    const val STANDARD_QUALITY_LABEL = "STD"

    private data class QualityRule(
        val regex: Regex,
        val rank: Int,
        val label: String,
    )

    private val QUALITY_RULES = listOf(
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(8K|4320[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 800, "8K"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(4K|UHD|ULTRA\\s*HD|2160[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 700, "4K"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(2K|QHD|1440[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 600, "2K"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(FHD|FULL\\s*HD|1080[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 500, "FHD"),
        QualityRule(Regex("فول\\s*اچ\\s*دی"), 500, "FHD"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(HD\\+|SUPER\\s*HD)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 420, "HD+"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(HDTV|HD|720[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 400, "HD"),
        QualityRule(Regex("اچ\\s*دی"), 400, "HD"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(HQ|576[pPiI]?|540[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 300, "HQ"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(SD|480[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 200, "SD"),
        QualityRule(Regex("اس\\s*دی"), 200, "SD"),
        QualityRule(Regex("(?<![\\p{L}\\p{N}])(LQ|LOW|360[pPiI]?|240[pPiI]?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), 100, "LQ"),
    )

    private val BONUS_MODIFIER_REGEXES = listOf(
        Regex("(?<![\\p{L}\\p{N}])(50|60)\\s*fps(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to 25,
        Regex("(?<![\\p{L}\\p{N}])(HEVC|H\\.?265|X265)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to 15,
        Regex("(?<![\\p{L}\\p{N}])(RAW|ORIGINAL)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to 10,
    )

    private val BACKUP_SUFFIX_REGEX = Regex(
        "(?<![\\p{L}\\p{N}])(BACKUP|BKP|MULTI|ALT)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val EMPTY_BRACKETS_REGEX = Regex("\\(\\s*\\)|\\[\\s*\\]|\\{\\s*\\}")
    private val SEPARATORS_REGEX = Regex("[|\\-:/•]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val EDGE_PUNCTUATION_REGEX = Regex("^[\\s|\\-:•·.,()\\[\\]{}]+|[\\s|\\-:•·.,()\\[\\]{}]+$")

    private data class ParsedQuality(
        val baseDisplayName: String,
        val normalizedKey: String,
        val qualityLabel: String,
        val qualityRank: Int,
    )

    fun mergeGroups(
        groups: List<ChannelGroup>,
        mode: ChannelMergeMode,
    ): List<ChannelGroup> {
        if (mode == ChannelMergeMode.OFF) return groups
        return groups.map { group ->
            group.copy(channels = mergeChannelsWithinCategory(group.channels, mode))
        }
    }

    fun mergeChannels(
        channels: List<Channel>,
        mode: ChannelMergeMode,
    ): List<Channel> {
        if (mode == ChannelMergeMode.OFF) return channels
        val byGroup = LinkedHashMap<String, MutableList<Channel>>()
        for (ch in channels) {
            byGroup.getOrPut(ch.groupTitle) { mutableListOf() }.add(ch)
        }
        return byGroup.values.flatMap { mergeChannelsWithinCategory(it, mode) }
    }

    internal fun parseQuality(channelName: String): Pair<String, Pair<String, Int>> {
        val parsed = inspect(channelName)
        return parsed.baseDisplayName to (parsed.qualityLabel to parsed.qualityRank)
    }

    private fun mergeChannelsWithinCategory(
        channels: List<Channel>,
        mode: ChannelMergeMode,
    ): List<Channel> {
        if (mode == ChannelMergeMode.OFF || channels.size < 2) return channels

        data class Entry(
            val channel: Channel,
            val parsed: ParsedQuality,
            val originalIndex: Int,
        )

        val buckets = LinkedHashMap<String, MutableList<Entry>>()
        channels.forEachIndexed { idx, channel ->
            val parsed = inspect(channel.name)
            buckets.getOrPut(parsed.normalizedKey) { mutableListOf() }
                .add(Entry(channel, parsed, idx))
        }

        val result = ArrayList<Channel>(buckets.size)
        for ((_, entries) in buckets) {
            if (entries.size == 1) {
                result.add(entries[0].channel)
                continue
            }

            // Deduplicate identical stream URLs while preserving highest quality info
            val uniqueEntries = entries
                .groupBy { it.channel.streamUrl.trim() }
                .values
                .map { sameUrl -> sameUrl.maxByOrNull { it.parsed.qualityRank } ?: sameUrl.first() }

            if (uniqueEntries.size == 1) {
                result.add(uniqueEntries[0].channel)
                continue
            }

            val sorted = uniqueEntries.sortedWith(
                compareByDescending<Entry> { it.parsed.qualityRank }
                    .thenBy { it.originalIndex }
            )

            // Disambiguate duplicate quality labels (e.g. "FHD 1", "FHD 2")
            val labelCounts = sorted.groupingBy { it.parsed.qualityLabel }.eachCount()
            val seenPerLabel = HashMap<String, Int>()
            val variants = sorted.map { entry ->
                val rawLabel = entry.parsed.qualityLabel
                val displayLabel = if ((labelCounts[rawLabel] ?: 0) > 1) {
                    val num = (seenPerLabel[rawLabel] ?: 0) + 1
                    seenPerLabel[rawLabel] = num
                    "$rawLabel $num"
                } else {
                    rawLabel
                }
                ChannelQualityVariant(
                    channel = entry.channel.copy(qualityVariants = emptyList()),
                    qualityLabel = displayLabel,
                    qualityRank = entry.parsed.qualityRank,
                )
            }

            val best = sorted.first()
            val cleanBaseName = best.parsed.baseDisplayName.ifBlank { best.channel.name }
            val fallbackLogo = best.channel.logoUrl
                ?: sorted.firstNotNullOfOrNull { it.channel.logoUrl }
            val fallbackTvgId = best.channel.tvgId
                ?: sorted.firstNotNullOfOrNull { it.channel.tvgId }
            val fallbackTvgName = best.channel.tvgName
                ?: sorted.firstNotNullOfOrNull { it.channel.tvgName }
            val maxArchiveDays = sorted.maxOf { it.channel.tvArchiveDurationDays }

            result.add(
                best.channel.copy(
                    name = cleanBaseName,
                    logoUrl = fallbackLogo,
                    tvgId = fallbackTvgId,
                    tvgName = fallbackTvgName,
                    tvArchiveDurationDays = maxArchiveDays,
                    qualityVariants = variants,
                )
            )
        }

        return result
    }

    private fun inspect(rawName: String): ParsedQuality {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return ParsedQuality(
                baseDisplayName = "",
                normalizedKey = "",
                qualityLabel = STANDARD_QUALITY_LABEL,
                qualityRank = 250,
            )
        }

        var working = trimmed
        var bestRank: Int? = null
        var bestLabel: String? = null
        var bonus = 0
        val extraLabels = mutableListOf<String>()

        for (rule in QUALITY_RULES) {
            if (rule.regex.containsMatchIn(working)) {
                if (bestRank == null || rule.rank > bestRank) {
                    bestRank = rule.rank
                    bestLabel = rule.label
                }
                working = rule.regex.replace(working, " ")
            }
        }

        for ((regex, boost) in BONUS_MODIFIER_REGEXES) {
            val match = regex.find(working)
            if (match != null) {
                bonus += boost
                val token = match.value.replace(MULTI_SPACE_REGEX, "").uppercase(Locale.ROOT)
                if (token == "50FPS" || token == "60FPS") {
                    extraLabels.add(token)
                } else if (token.startsWith("H") || token == "X265") {
                    extraLabels.add("HEVC")
                }
                working = regex.replace(working, " ")
            }
        }

        if (BACKUP_SUFFIX_REGEX.containsMatchIn(working)) {
            working = BACKUP_SUFFIX_REGEX.replace(working, " ")
        }

        working = EMPTY_BRACKETS_REGEX.replace(working, " ")
        working = MULTI_SPACE_REGEX.replace(working, " ")
        working = EDGE_PUNCTUATION_REGEX.replace(working, "").trim()

        // Never leave a blank channel name if the entire title was a quality word
        val baseDisplayName = if (working.isNotBlank()) {
            working.replace(Regex("\\s*[|\\-:/•]+\\s*$"), "").trim().ifBlank { trimmed }
        } else {
            trimmed
        }

        val normalizedKey = baseDisplayName
            .lowercase(Locale.ROOT)
            .replace(SEPARATORS_REGEX, " ")
            .replace(EMPTY_BRACKETS_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .ifBlank { trimmed.lowercase(Locale.ROOT) }

        val finalRank = (bestRank ?: 250) + bonus
        val baseLabel = bestLabel ?: STANDARD_QUALITY_LABEL
        val finalLabel = if (extraLabels.isNotEmpty() && bestLabel != null) {
            "$baseLabel ${extraLabels.distinct().joinToString(" ")}"
        } else {
            baseLabel
        }

        return ParsedQuality(
            baseDisplayName = baseDisplayName,
            normalizedKey = normalizedKey,
            qualityLabel = finalLabel,
            qualityRank = finalRank,
        )
    }
}
