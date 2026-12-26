package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BrightnessSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.appBrightnessDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "app_brightness_preferences",
)

/**
 * Persists in-app video brightness and Night Mode state using Jetpack DataStore.
 */
class BrightnessPreferences(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.appBrightnessDataStore)

    val settings: Flow<BrightnessSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            val rawBrightness = prefs[KEY_BRIGHTNESS_PERCENT]
                ?: BrightnessSettings.DEFAULT_APP_BRIGHTNESS
            val nightMode = prefs[KEY_NIGHT_MODE_ENABLED] ?: false
            BrightnessSettings(
                brightnessPercent = rawBrightness.coerceIn(
                    BrightnessSettings.MIN_APP_BRIGHTNESS,
                    BrightnessSettings.MAX_APP_BRIGHTNESS,
                ),
                nightModeEnabled = nightMode,
            )
        }

    suspend fun save(settings: BrightnessSettings) {
        dataStore.edit { prefs ->
            prefs[KEY_BRIGHTNESS_PERCENT] = settings.clampedBrightnessPercent
            prefs[KEY_NIGHT_MODE_ENABLED] = settings.nightModeEnabled
        }
    }

    suspend fun saveBrightness(percent: Int) {
        dataStore.edit { prefs ->
            val current = BrightnessSettings(
                brightnessPercent = prefs[KEY_BRIGHTNESS_PERCENT]
                    ?: BrightnessSettings.DEFAULT_APP_BRIGHTNESS,
                nightModeEnabled = prefs[KEY_NIGHT_MODE_ENABLED] ?: false,
            )
            val next = current.withBrightness(percent)
            prefs[KEY_BRIGHTNESS_PERCENT] = next.clampedBrightnessPercent
            prefs[KEY_NIGHT_MODE_ENABLED] = next.nightModeEnabled
        }
    }

    suspend fun saveNightMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_NIGHT_MODE_ENABLED] = enabled
        }
    }

    suspend fun toggleNightMode() {
        dataStore.edit { prefs ->
            val current = prefs[KEY_NIGHT_MODE_ENABLED] ?: false
            prefs[KEY_NIGHT_MODE_ENABLED] = !current
        }
    }

    companion object {
        val KEY_BRIGHTNESS_PERCENT = intPreferencesKey("app_brightness_percent")
        val KEY_NIGHT_MODE_ENABLED = booleanPreferencesKey("night_mode_enabled")
    }
}
