package com.example

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.model.BrightnessSettings
import com.example.storage.BrightnessPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrightnessSettingsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createPreferences(scope: TestScope): BrightnessPreferences {
        val file = tempFolder.newFile("brightness_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        return BrightnessPreferences(dataStore)
    }

    @Test
    fun defaultsToFullBrightnessWithZeroDimOverlay() {
        val settings = BrightnessSettings.DEFAULT
        assertEquals(100, settings.brightnessPercent)
        assertEquals(100, settings.effectiveBrightnessPercent)
        assertFalse(settings.nightModeEnabled)
        assertFalse(settings.isDimmed)
        assertEquals(0f, settings.dimAlpha, 0.0001f)
    }

    @Test
    fun clampsRangeAndComputesExpectedDimAlpha() {
        assertEquals(40, BrightnessSettings(brightnessPercent = 10).effectiveBrightnessPercent)
        assertEquals(0.60f, BrightnessSettings(brightnessPercent = 40).dimAlpha, 0.0001f)
        assertEquals(0.40f, BrightnessSettings(brightnessPercent = 60).dimAlpha, 0.0001f)
        assertEquals(0.25f, BrightnessSettings(brightnessPercent = 75).dimAlpha, 0.0001f)
        assertEquals(100, BrightnessSettings(brightnessPercent = 140).effectiveBrightnessPercent)
        assertEquals(0f, BrightnessSettings(brightnessPercent = 140).dimAlpha, 0.0001f)
    }

    @Test
    fun stepByRespectsBounds() {
        val dimmed = BrightnessSettings.DEFAULT.stepBy(-5)
        assertEquals(95, dimmed.effectiveBrightnessPercent)
        assertEquals(0.05f, dimmed.dimAlpha, 0.0001f)

        val min = BrightnessSettings(brightnessPercent = 42).stepBy(-5)
        assertEquals(40, min.effectiveBrightnessPercent)

        val max = BrightnessSettings(brightnessPercent = 98).stepBy(5)
        assertEquals(100, max.effectiveBrightnessPercent)
    }

    @Test
    fun nightModeCapsAt60AndRestoresPreviousBrightnessWhenDisabled() {
        val nightOn = BrightnessSettings.DEFAULT.toggleNightMode()
        assertTrue(nightOn.nightModeEnabled)
        assertEquals(60, nightOn.effectiveBrightnessPercent)
        assertEquals(0.40f, nightOn.dimAlpha, 0.0001f)

        val nightOff = nightOn.toggleNightMode()
        assertFalse(nightOff.nightModeEnabled)
        assertEquals(100, nightOff.effectiveBrightnessPercent)
        assertEquals(0f, nightOff.dimAlpha, 0.0001f)

        // Already dimmer than night cap stays at lower brightness
        val alreadyDark = BrightnessSettings(brightnessPercent = 45).toggleNightMode()
        assertTrue(alreadyDark.nightModeEnabled)
        assertEquals(45, alreadyDark.effectiveBrightnessPercent)

        // Dragging slider above night cap exits Night Mode cleanly
        val raised = nightOn.withBrightness(80)
        assertFalse(raised.nightModeEnabled)
        assertEquals(80, raised.effectiveBrightnessPercent)
    }

    @Test
    fun dataStorePersistsBrightnessAndNightModeAcrossReads() = runTest {
        val prefs = createPreferences(TestScope(UnconfinedTestDispatcher(testScheduler)))

        assertEquals(BrightnessSettings.DEFAULT, prefs.settings.first())

        prefs.saveBrightness(70)
        val afterDim = prefs.settings.first()
        assertEquals(70, afterDim.effectiveBrightnessPercent)
        assertFalse(afterDim.nightModeEnabled)

        prefs.toggleNightMode()
        val afterNightOn = prefs.settings.first()
        assertTrue(afterNightOn.nightModeEnabled)
        assertEquals(60, afterNightOn.effectiveBrightnessPercent)

        // Slider moved above 60 clears night mode
        prefs.saveBrightness(85)
        val afterRaise = prefs.settings.first()
        assertFalse(afterRaise.nightModeEnabled)
        assertEquals(85, afterRaise.effectiveBrightnessPercent)

        // Clamping on save
        prefs.saveBrightness(5)
        assertEquals(40, prefs.settings.first().effectiveBrightnessPercent)

        prefs.save(BrightnessSettings.DEFAULT)
        assertEquals(BrightnessSettings.DEFAULT, prefs.settings.first())
    }
}
