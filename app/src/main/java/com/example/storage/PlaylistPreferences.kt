package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChannelMergeMode
import com.example.model.LoginSourceMode
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val Context.playlistDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "my_iptv_preferences"
)

class PlaylistPreferences(private val context: Context) {

    private val lastPlaylistUrlKey = stringPreferencesKey("last_playlist_url")
    private val lastSourceModeKey = stringPreferencesKey("last_source_mode")
    private val favoriteStreamUrlsKey = stringSetPreferencesKey("favorite_stream_urls")
    private val manualEpgUrlKey = stringPreferencesKey("manual_epg_url")
    private val playlistEpgUrlKey = stringPreferencesKey("playlist_epg_url")
    private val channelMergeModeKey = stringPreferencesKey("channel_merge_mode")

    val lastPlaylistUrl: Flow<String> = context.playlistDataStore.data.map { prefs ->
        UrlCipher.decrypt(prefs[lastPlaylistUrlKey].orEmpty())
    }.flowOn(Dispatchers.IO)

    val manualEpgUrl: Flow<String> = context.playlistDataStore.data.map { prefs ->
        UrlCipher.decrypt(prefs[manualEpgUrlKey].orEmpty())
    }.flowOn(Dispatchers.IO)

    val playlistEpgUrl: Flow<String> = context.playlistDataStore.data.map { prefs ->
        UrlCipher.decrypt(prefs[playlistEpgUrlKey].orEmpty())
    }.flowOn(Dispatchers.IO)

    val lastSourceMode: Flow<LoginSourceMode> = context.playlistDataStore.data.map { prefs ->
        LoginSourceMode.fromStorage(prefs[lastSourceModeKey])
    }

    val favoriteStreamUrls: Flow<Set<String>> = context.playlistDataStore.data.map { prefs ->
        prefs[favoriteStreamUrlsKey].orEmpty()
    }

    val channelMergeMode: Flow<ChannelMergeMode> = context.playlistDataStore.data.map { prefs ->
        ChannelMergeMode.fromStorage(prefs[channelMergeModeKey])
    }

    suspend fun saveLastPlaylistUrl(url: String) {
        context.playlistDataStore.edit { prefs ->
            val encrypted = UrlCipher.encrypt(url.trim())
            if (encrypted != null) {
                prefs[lastPlaylistUrlKey] = encrypted
            } else {
                prefs.remove(lastPlaylistUrlKey)
            }
        }
    }

    /** Encrypts and stores the user's manual EPG URL; never stores plaintext. */
    suspend fun saveManualEpgUrl(url: String) {
        val trimmed = url.trim()
        context.playlistDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(manualEpgUrlKey)
            } else {
                val encrypted = UrlCipher.encrypt(trimmed)
                if (encrypted != null) {
                    prefs[manualEpgUrlKey] = encrypted
                } else {
                    prefs.remove(manualEpgUrlKey)
                }
            }
        }
    }

    /** Encrypts and stores the M3U header url-tvg URL; never stores plaintext. */
    suspend fun savePlaylistEpgUrl(url: String?) {
        val trimmed = url?.trim().orEmpty()
        context.playlistDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(playlistEpgUrlKey)
            } else {
                val encrypted = UrlCipher.encrypt(trimmed)
                if (encrypted != null) {
                    prefs[playlistEpgUrlKey] = encrypted
                } else {
                    prefs.remove(playlistEpgUrlKey)
                }
            }
        }
    }

    suspend fun saveLastSourceMode(mode: LoginSourceMode) {
        context.playlistDataStore.edit { prefs ->
            prefs[lastSourceModeKey] = mode.storageValue
        }
    }

    suspend fun saveChannelMergeMode(mode: ChannelMergeMode) {
        context.playlistDataStore.edit { prefs ->
            prefs[channelMergeModeKey] = mode.storageValue
        }
    }

    suspend fun toggleFavorite(streamUrl: String) {
        if (streamUrl.isBlank()) return
        val key = favoriteKey(streamUrl)
        context.playlistDataStore.edit { prefs ->
            val current = prefs[favoriteStreamUrlsKey].orEmpty()
            prefs[favoriteStreamUrlsKey] = if (key in current) current - key else current + key
        }
    }

    /** Replaces favorites saved by older versions as plain URLs with their hashes. */
    suspend fun migrateFavorites() {
        context.playlistDataStore.edit { prefs ->
            val savedUrl = prefs[lastPlaylistUrlKey]
            if (savedUrl != null && !savedUrl.startsWith(UrlCipher.PREFIX)) {
                UrlCipher.encrypt(savedUrl)?.let { prefs[lastPlaylistUrlKey] = it }
            }
            val current = prefs[favoriteStreamUrlsKey].orEmpty()
            if (current.any { !it.startsWith(KEY_PREFIX) }) {
                prefs[favoriteStreamUrlsKey] = current.map {
                    if (it.startsWith(KEY_PREFIX)) it else favoriteKey(it)
                }.toSet()
            }
        }
    }

    /** Stream URLs can contain credentials, so only a SHA-256 hash is ever stored. */
    fun favoriteKey(streamUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(streamUrl.trim().toByteArray(Charsets.UTF_8))
        return KEY_PREFIX + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private companion object {
        const val KEY_PREFIX = "sha256:"
    }
}
