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

enum class MpvDecoderMode(val storageValue: String) {
    AUTO("auto"),
    MEDIACODEC("mediacodec"),
    MEDIACODEC_COPY("mediacodec-copy"),
    SOFTWARE("no");

    companion object {
        fun fromStorage(value: String?): MpvDecoderMode =
            entries.firstOrNull { it.storageValue == value } ?: AUTO
    }
}

enum class MpvImageProfile(val storageValue: String) {
    BALANCED("balanced"),
    SHARP("sharp"),
    HIGH_QUALITY("high_quality");

    companion object {
        fun fromStorage(value: String?): MpvImageProfile =
            entries.firstOrNull { it.storageValue == value } ?: BALANCED
    }
}

data class PlaybackSettings(
    val useMpv: Boolean = false,
    val mpvDecoderMode: MpvDecoderMode = MpvDecoderMode.AUTO,
    val mpvImageProfile: MpvImageProfile = MpvImageProfile.BALANCED,
    val bufferMode: BufferMode = BufferMode.NORMAL,
    val defaultResizeMode: VideoResizeMode = VideoResizeMode.FIT,
    val startOnLastChannel: Boolean = false,
    val preferredAudioLanguage: PreferredTrackLanguage = PreferredTrackLanguage.SYSTEM,
    val preferredSubtitleLanguage: PreferredTrackLanguage = PreferredTrackLanguage.SYSTEM,
) {
    companion object {
        val DEFAULT = PlaybackSettings()
    }
}
