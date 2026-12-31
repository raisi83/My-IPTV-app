package com.example.storage

import android.content.Context
import android.content.SharedPreferences
import com.example.model.BufferMode
import com.example.model.PlaybackSettings
import com.example.model.PreferredTrackLanguage
import com.example.model.VideoResizeMode

/**
 * Stores playback settings in the existing "player_engine" SharedPreferences
 * so existing use_mpv, buffer_mode, live_preview_enabled, and last_channel_hash
 * choices are preserved.
 */
class PlaybackPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): PlaybackSettings = PlaybackSettings(
        useMpv = prefs.getBoolean(KEY_USE_MPV, false),
        bufferMode = BufferMode.fromStorage(prefs.getString(KEY_BUFFER_MODE, null)),
        defaultResizeMode = resizeModeFromStorage(prefs.getString(KEY_DEFAULT_RESIZE_MODE, null)),
        startOnLastChannel = prefs.getBoolean(KEY_START_LAST_CHANNEL, false),
        preferredAudioLanguage = PreferredTrackLanguage.fromStorage(prefs.getString(KEY_AUDIO_LANG, null)),
        preferredSubtitleLanguage = PreferredTrackLanguage.fromStorage(prefs.getString(KEY_SUBTITLE_LANG, null)),
        showStartupTiming = prefs.getBoolean(KEY_SHOW_STARTUP_TIMING, false),
        mpvDeinterlace = prefs.getBoolean(KEY_MPV_DEINTERLACE, false),
        decoderFallbackEnabled = prefs.getBoolean(KEY_DECODER_FALLBACK, true),
        autoFailoverEnabled = prefs.getBoolean(KEY_AUTO_FAILOVER, true),
        mpvHwDecode = prefs.getBoolean(KEY_MPV_HW_DECODE, true),
    )

    fun save(settings: PlaybackSettings) {
        prefs.edit()
            .putBoolean(KEY_USE_MPV, settings.useMpv)
            .putString(KEY_BUFFER_MODE, settings.bufferMode.storageValue)
            .putString(KEY_DEFAULT_RESIZE_MODE, settings.defaultResizeMode.name)
            .putBoolean(KEY_START_LAST_CHANNEL, settings.startOnLastChannel)
            .putString(KEY_AUDIO_LANG, settings.preferredAudioLanguage.storageValue)
            .putString(KEY_SUBTITLE_LANG, settings.preferredSubtitleLanguage.storageValue)
            .putBoolean(KEY_SHOW_STARTUP_TIMING, settings.showStartupTiming)
            .putBoolean(KEY_MPV_DEINTERLACE, settings.mpvDeinterlace)
            .putBoolean(KEY_DECODER_FALLBACK, settings.decoderFallbackEnabled)
            .putBoolean(KEY_AUTO_FAILOVER, settings.autoFailoverEnabled)
            .putBoolean(KEY_MPV_HW_DECODE, settings.mpvHwDecode)
            .apply()
    }

    fun isLivePreviewEnabled(): Boolean = prefs.getBoolean(KEY_LIVE_PREVIEW, true)

    fun setLivePreviewEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIVE_PREVIEW, enabled).apply()
    }

    fun observeLivePreviewEnabled(onChanged: (Boolean) -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, key ->
            if (key == KEY_LIVE_PREVIEW) {
                onChanged(sharedPrefs.getBoolean(KEY_LIVE_PREVIEW, true))
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getLastChannelHash(): String? = prefs.getString(KEY_LAST_CHANNEL_HASH, null)

    fun setLastChannelHash(hash: String?) {
        prefs.edit().apply {
            if (!hash.isNullOrBlank()) {
                putString(KEY_LAST_CHANNEL_HASH, hash)
            } else {
                remove(KEY_LAST_CHANNEL_HASH)
            }
        }.apply()
    }

    fun saveBackupExtras(livePreviewEnabled: Boolean, lastChannelHash: String?) {
        prefs.edit().apply {
            putBoolean(KEY_LIVE_PREVIEW, livePreviewEnabled)
            if (!lastChannelHash.isNullOrBlank()) {
                putString(KEY_LAST_CHANNEL_HASH, lastChannelHash)
            } else {
                remove(KEY_LAST_CHANNEL_HASH)
            }
        }.commit()
    }

    private fun resizeModeFromStorage(value: String?): VideoResizeMode =
        VideoResizeMode.entries.firstOrNull { it.name == value } ?: VideoResizeMode.FIT

    private companion object {
        const val PREFS_NAME = "player_engine"
        const val KEY_SHOW_STARTUP_TIMING = "show_startup_timing"
        const val KEY_MPV_DEINTERLACE = "mpv_deinterlace"
        const val KEY_DECODER_FALLBACK = "decoder_fallback_enabled"
        const val KEY_AUTO_FAILOVER = "auto_failover_enabled"
        const val KEY_MPV_HW_DECODE = "mpv_hw_decode"
        const val KEY_USE_MPV = "use_mpv"
        const val KEY_BUFFER_MODE = "buffer_mode"
        const val KEY_DEFAULT_RESIZE_MODE = "default_resize_mode"
        const val KEY_START_LAST_CHANNEL = "start_on_last_channel"
        const val KEY_AUDIO_LANG = "preferred_audio_lang"
        const val KEY_SUBTITLE_LANG = "preferred_subtitle_lang"
        const val KEY_LIVE_PREVIEW = "live_preview_enabled"
        const val KEY_LAST_CHANNEL_HASH = "last_channel_hash"
    }
}
