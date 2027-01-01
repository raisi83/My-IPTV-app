package com.example.model

/**
 * Controls whether duplicate multi-quality streams sharing the same channel name
 * inside a category are merged into a single entry.
 */
enum class ChannelMergeMode(val storageValue: String) {
    OFF("off"),
    AUTO_HIGHEST("auto_highest"),
    MANUAL("manual");

    companion object {
        fun fromStorage(value: String?): ChannelMergeMode =
            entries.firstOrNull { it.storageValue == value } ?: OFF
    }
}

/**
 * Represents a single stream quality option belonging to a merged [Channel].
 */
data class ChannelQualityVariant(
    val channel: Channel,
    val qualityLabel: String,
    val qualityRank: Int,
)

/**
 * Returns true if this channel or any of its merged quality variants matches a saved favorite URL.
 */
fun Channel.matchesFavorite(favoriteUrls: Set<String>): Boolean =
    streamUrl in favoriteUrls || qualityVariants.any { it.channel.streamUrl in favoriteUrls }

/**
 * Returns the earliest position of this channel (or any merged quality variant) in
 * [orderedFavoriteUrls], or [Int.MAX_VALUE] when not present.
 */
fun Channel.favoriteOrderIndex(orderedFavoriteUrls: List<String>): Int {
    if (orderedFavoriteUrls.isEmpty()) return Int.MAX_VALUE
    var best = orderedFavoriteUrls.indexOf(streamUrl).let { if (it >= 0) it else Int.MAX_VALUE }
    if (best == 0 || qualityVariants.isEmpty()) return best
    for (variant in qualityVariants) {
        val idx = orderedFavoriteUrls.indexOf(variant.channel.streamUrl)
        if (idx in 0 until best) {
            best = idx
            if (best == 0) break
        }
    }
    return best
}

/**
 * Returns the active quality label matching this channel's current [streamUrl], if merged.
 */
fun Channel.activeQualityLabel(): String? =
    qualityVariants.firstOrNull { it.channel.streamUrl == streamUrl }?.qualityLabel
        ?: qualityVariants.firstOrNull()?.qualityLabel

/**
 * Returns a copy of this merged channel switched to [variant], keeping the shared
 * display name and complete [qualityVariants] list so the user can switch again later.
 */
fun Channel.withSelectedVariant(variant: ChannelQualityVariant): Channel {
    val allVariants = qualityVariants.ifEmpty { return variant.channel }
    return variant.channel.copy(
        id = id,
        name = name,
        groupTitle = groupTitle,
        logoUrl = variant.channel.logoUrl ?: logoUrl,
        tvgId = variant.channel.tvgId ?: tvgId,
        tvgName = variant.channel.tvgName ?: tvgName,
        tvArchiveDurationDays = maxOf(variant.channel.tvArchiveDurationDays, tvArchiveDurationDays),
        qualityVariants = allVariants,
    )
}
