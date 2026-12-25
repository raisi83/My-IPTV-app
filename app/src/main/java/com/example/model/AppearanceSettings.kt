package com.example.model

enum class ThemeAccent(val storageValue: String) {
    COBALT("cobalt"),
    EMERALD("emerald"),
    AMBER("amber"),
    CRIMSON("crimson"),
    VIOLET("violet"),
    ;

    companion object {
        fun fromStorage(value: String?): ThemeAccent =
            entries.firstOrNull { it.storageValue == value } ?: COBALT
    }
}

enum class FontScaleOption(val storageValue: String, val scale: Float) {
    SMALL("small", 0.90f),
    NORMAL("normal", 1.00f),
    LARGE("large", 1.15f),
    EXTRA_LARGE("extra_large", 1.28f),
    ;

    companion object {
        fun fromStorage(value: String?): FontScaleOption =
            entries.firstOrNull { it.storageValue == value } ?: NORMAL
    }
}

enum class IconSizeOption(val storageValue: String, val scale: Float) {
    SMALL("small", 0.85f),
    NORMAL("normal", 1.00f),
    LARGE("large", 1.25f),
    ;

    companion object {
        fun fromStorage(value: String?): IconSizeOption =
            entries.firstOrNull { it.storageValue == value } ?: NORMAL
    }
}

enum class ListDensityOption(
    val storageValue: String,
    val channelRowHeightDp: Int,
    val groupRowHeightDp: Int,
    val logoSizeDp: Int,
) {
    COMPACT("compact", channelRowHeightDp = 46, groupRowHeightDp = 38, logoSizeDp = 28),
    NORMAL("normal", channelRowHeightDp = 54, groupRowHeightDp = 44, logoSizeDp = 34),
    SPACIOUS("spacious", channelRowHeightDp = 66, groupRowHeightDp = 52, logoSizeDp = 42),
    ;

    companion object {
        fun fromStorage(value: String?): ListDensityOption =
            entries.firstOrNull { it.storageValue == value } ?: NORMAL
    }
}

data class AppearanceSettings(
    val accent: ThemeAccent = ThemeAccent.COBALT,
    val fontScale: FontScaleOption = FontScaleOption.NORMAL,
    val iconSize: IconSizeOption = IconSizeOption.NORMAL,
    val listDensity: ListDensityOption = ListDensityOption.NORMAL,
    val showChannelLogos: Boolean = true,
    val showChannelNumbers: Boolean = true,
    val showClock: Boolean = true,
    val showGroupCounts: Boolean = true,
    val showInlineGuide: Boolean = true,
) {
    fun scaledIconDp(baseDp: Int): Int = (baseDp * iconSize.scale).toInt().coerceAtLeast(14)

    fun scaledLogoDp(): Int = (listDensity.logoSizeDp * iconSize.scale).toInt().coerceIn(22, 52)

    companion object {
        val DEFAULT = AppearanceSettings()
    }
}
