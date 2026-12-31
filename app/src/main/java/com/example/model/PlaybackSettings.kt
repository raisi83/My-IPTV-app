package com.example.model

enum class PreferredTrackLanguage(val storageValue: String, val isoCode: String?) {
    SYSTEM("system", null),
    ENGLISH("en", "en"),
    PERSIAN("fa", "fa"),
    ARABIC("ar", "ar"),
    TURKISH("tr", "tr"),
    ;

    companion object {
        fun fromStorage(value: String?): PreferredTrackLanguage =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class PlaybackSettings(
    val useMpv: Boolean = false,
    val bufferMode: BufferMode = BufferMode.NORMAL,
    val defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    val startOnLastChannel: Boolean = false,
    val preferredAudioLanguage: PreferredTrackLanguage = PreferredTrackLanguage.SYSTEM,
    val preferredSubtitleLanguage: PreferredTrackLanguage = PreferredTrackLanguage.SYSTEM,
    val showStartupTiming: Boolean = false,
    val mpvDeinterlace: Boolean = false,
    val decoderFallbackEnabled: Boolean = true,
    val autoFailoverEnabled: Boolean = true,
    val mpvHwDecode: Boolean = true,
) {
    companion object {
        val DEFAULT = PlaybackSettings()
    }
}
