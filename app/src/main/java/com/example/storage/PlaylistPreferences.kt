package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.LoginSourceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playlistDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "my_iptv_preferences"
)

class PlaylistPreferences(private val context: Context) {

    private val lastPlaylistUrlKey = stringPreferencesKey("last_playlist_url")
    private val lastSourceModeKey = stringPreferencesKey("last_source_mode")
    private val favoriteStreamUrlsKey = stringSetPreferencesKey("favorite_stream_urls")

    val lastPlaylistUrl: Flow<String> = context.playlistDataStore.data.map { prefs ->
        prefs[lastPlaylistUrlKey].orEmpty()
    }

    val lastSourceMode: Flow<LoginSourceMode> = context.playlistDataStore.data.map { prefs ->
        LoginSourceMode.fromStorage(prefs[lastSourceModeKey])
    }

    val favoriteStreamUrls: Flow<Set<String>> = context.playlistDataStore.data.map { prefs ->
        prefs[favoriteStreamUrlsKey].orEmpty()
    }

    suspend fun saveLastPlaylistUrl(url: String) {
        context.playlistDataStore.edit { prefs ->
            prefs[lastPlaylistUrlKey] = url.trim()
        }
    }

    suspend fun saveLastSourceMode(mode: LoginSourceMode) {
        context.playlistDataStore.edit { prefs ->
            prefs[lastSourceModeKey] = mode.storageValue
        }
    }

    suspend fun toggleFavorite(streamUrl: String) {
        val normalized = streamUrl.trim()
        if (normalized.isEmpty()) return
        context.playlistDataStore.edit { prefs ->
            val current = prefs[favoriteStreamUrlsKey].orEmpty()
            prefs[favoriteStreamUrlsKey] = if (normalized in current) {
                current - normalized
            } else {
                current + normalized
            }
        }
    }
}
