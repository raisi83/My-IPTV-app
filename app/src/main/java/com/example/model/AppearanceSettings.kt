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
    ;

    companion object {
        fun fromStorage(value: String?): FontScaleOption =
            entries.firstOrNull { it.storageValue == value } ?: NORMAL
    }
}

enum class ListDensityOption(
    val storageValue: String,
    val channelRowHeightDp: Int,
    val groupRowHeightDp: Int,
    val logoSizeDp: Int,
) {
    COMPACT("compact", channelRowHeightDp = 48, groupRowHeightDp = 38, logoSizeDp = 28),
    NORMAL("normal", channelRowHeightDp = 54, groupRowHeightDp = 42, logoSizeDp = 34),
    SPACIOUS("spacious", channelRowHeightDp = 66, groupRowHeightDp = 50, logoSizeDp = 40),
    ;

    companion object {
        fun fromStorage(value: String?): ListDensityOption =
            entries.firstOrNull { it.storageValue == value } ?: NORMAL
    }
}

data class AppearanceSettings(
    val accent: ThemeAccent = ThemeAccent.COBALT,
    val fontScale: FontScaleOption = FontScaleOption.NORMAL,
    val listDensity: ListDensityOption = ListDensityOption.NORMAL,
    val showChannelLogos: Boolean = true,
    val showChannelNumbers: Boolean = true,
    val showClock: Boolean = true,
) {
    companion object {
        val DEFAULT = AppearanceSettings()
    }
}
