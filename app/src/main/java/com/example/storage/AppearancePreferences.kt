package com.example.storage

import android.content.Context
import com.example.model.AppearanceSettings
import com.example.model.FontScaleOption
import com.example.model.IconSizeOption
import com.example.model.ListDensityOption
import com.example.model.ThemeAccent

/**
 * Synchronous SharedPreferences store for TV appearance settings so the chosen
 * accent, font scale, icon size, density, and visibility toggles apply on the very first frame.
 */
class AppearancePreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppearanceSettings = AppearanceSettings(
        accent = ThemeAccent.fromStorage(prefs.getString(KEY_ACCENT, null)),
        fontScale = FontScaleOption.fromStorage(prefs.getString(KEY_FONT_SCALE, null)),
        iconSize = IconSizeOption.fromStorage(prefs.getString(KEY_ICON_SIZE, null)),
        listDensity = ListDensityOption.fromStorage(prefs.getString(KEY_LIST_DENSITY, null)),
        showChannelLogos = prefs.getBoolean(KEY_SHOW_LOGOS, true),
        showChannelNumbers = prefs.getBoolean(KEY_SHOW_NUMBERS, true),
        showClock = prefs.getBoolean(KEY_SHOW_CLOCK, true),
        showGroupCounts = prefs.getBoolean(KEY_SHOW_GROUP_COUNTS, true),
        showInlineGuide = prefs.getBoolean(KEY_SHOW_INLINE_GUIDE, true),
    )

    fun save(settings: AppearanceSettings) {
        prefs.edit()
            .putString(KEY_ACCENT, settings.accent.storageValue)
            .putString(KEY_FONT_SCALE, settings.fontScale.storageValue)
            .putString(KEY_ICON_SIZE, settings.iconSize.storageValue)
            .putString(KEY_LIST_DENSITY, settings.listDensity.storageValue)
            .putBoolean(KEY_SHOW_LOGOS, settings.showChannelLogos)
            .putBoolean(KEY_SHOW_NUMBERS, settings.showChannelNumbers)
            .putBoolean(KEY_SHOW_CLOCK, settings.showClock)
            .putBoolean(KEY_SHOW_GROUP_COUNTS, settings.showGroupCounts)
            .putBoolean(KEY_SHOW_INLINE_GUIDE, settings.showInlineGuide)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "appearance_settings"
        const val KEY_ACCENT = "accent"
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_ICON_SIZE = "icon_size"
        const val KEY_LIST_DENSITY = "list_density"
        const val KEY_SHOW_LOGOS = "show_channel_logos"
        const val KEY_SHOW_NUMBERS = "show_channel_numbers"
        const val KEY_SHOW_CLOCK = "show_clock"
        const val KEY_SHOW_GROUP_COUNTS = "show_group_counts"
        const val KEY_SHOW_INLINE_GUIDE = "show_inline_guide"
    }
}
