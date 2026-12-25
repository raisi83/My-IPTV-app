package com.example

import com.example.model.AppearanceSettings
import com.example.model.FontScaleOption
import com.example.model.ListDensityOption
import com.example.model.ThemeAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun defaultsMatchOriginalUi() {
        val defaults = AppearanceSettings.DEFAULT
        assertEquals(ThemeAccent.COBALT, defaults.accent)
        assertEquals(FontScaleOption.NORMAL, defaults.fontScale)
        assertEquals(ListDensityOption.NORMAL, defaults.listDensity)
        assertTrue(defaults.showChannelLogos)
        assertTrue(defaults.showChannelNumbers)
        assertTrue(defaults.showClock)
    }

    @Test
    fun accentFromStorageHandlesAllValuesAndFallbacks() {
        ThemeAccent.entries.forEach { accent ->
            assertEquals(accent, ThemeAccent.fromStorage(accent.storageValue))
        }
        assertEquals(ThemeAccent.COBALT, ThemeAccent.fromStorage(null))
        assertEquals(ThemeAccent.COBALT, ThemeAccent.fromStorage(""))
        assertEquals(ThemeAccent.COBALT, ThemeAccent.fromStorage("unknown"))
    }

    @Test
    fun fontScaleFromStorageHandlesAllValuesAndFallbacks() {
        FontScaleOption.entries.forEach { option ->
            assertEquals(option, FontScaleOption.fromStorage(option.storageValue))
        }
        assertEquals(FontScaleOption.NORMAL, FontScaleOption.fromStorage(null))
        assertEquals(FontScaleOption.NORMAL, FontScaleOption.fromStorage("huge"))
        assertEquals(1.00f, FontScaleOption.NORMAL.scale, 0.0001f)
        assertTrue(FontScaleOption.SMALL.scale < FontScaleOption.NORMAL.scale)
        assertTrue(FontScaleOption.LARGE.scale > FontScaleOption.NORMAL.scale)
    }

    @Test
    fun listDensityFromStorageHandlesAllValuesAndFallbacks() {
        ListDensityOption.entries.forEach { option ->
            assertEquals(option, ListDensityOption.fromStorage(option.storageValue))
        }
        assertEquals(ListDensityOption.NORMAL, ListDensityOption.fromStorage(null))
        assertEquals(ListDensityOption.NORMAL, ListDensityOption.fromStorage("invalid"))
        assertEquals(54, ListDensityOption.NORMAL.channelRowHeightDp)
        assertEquals(42, ListDensityOption.NORMAL.groupRowHeightDp)
        assertEquals(34, ListDensityOption.NORMAL.logoSizeDp)
        assertTrue(ListDensityOption.COMPACT.channelRowHeightDp < ListDensityOption.NORMAL.channelRowHeightDp)
        assertTrue(ListDensityOption.SPACIOUS.channelRowHeightDp > ListDensityOption.NORMAL.channelRowHeightDp)
    }
}
