package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChannelMergeMode
import com.example.model.EpgUrlList
import com.example.model.LoginSourceMode
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
    private val manualEpgUrlsKey = stringPreferencesKey("manual_epg_urls")
    private val playlistEpgUrlKey = stringPreferencesKey("playlist_epg_url")
    private val channelMergeModeKey = stringPreferencesKey("channel_merge_mode")

    val lastPlaylistUrl: Flow<String> = context.playlistDataStore.data.map { prefs ->
        UrlCipher.decrypt(prefs[lastPlaylistUrlKey].orEmpty())
    }.flowOn(Dispatchers.IO)

    val manualEpgUrls: Flow<List<String>> = context.playlistDataStore.data.map { prefs ->
        val multiEncrypted = prefs[manualEpgUrlsKey]
        if (!multiEncrypted.isNullOrEmpty()) {
            EpgUrlList.decode(UrlCipher.decrypt(multiEncrypted))
        } else {
            val legacy = UrlCipher.decrypt(prefs[manualEpgUrlKey].orEmpty())
            EpgUrlList.decode(legacy)
        }
    }.flowOn(Dispatchers.IO)

    val manualEpgUrl: Flow<String> = manualEpgUrls.map { it.firstOrNull().orEmpty() }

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

    /** Encrypts and stores the user's manual EPG URL list; never stores plaintext. */
    suspend fun saveManualEpgUrls(urls: List<String>) {
        val normalized = EpgUrlList.normalize(urls)
        context.playlistDataStore.edit { prefs ->
            if (normalized.isEmpty()) {
                prefs.remove(manualEpgUrlsKey)
                prefs.remove(manualEpgUrlKey)
            } else {
                val encoded = EpgUrlList.encode(normalized)
                val encryptedList = UrlCipher.encrypt(encoded)
                if (encryptedList != null) {
                    prefs[manualEpgUrlsKey] = encryptedList
                } else {
                    prefs.remove(manualEpgUrlsKey)
                }
                val firstEncrypted = UrlCipher.encrypt(normalized.first())
                if (firstEncrypted != null) {
                    prefs[manualEpgUrlKey] = firstEncrypted
                } else {
                    prefs.remove(manualEpgUrlKey)
                }
            }
        }
    }

    /** Encrypts and stores a single manual EPG URL; never stores plaintext. */
    suspend fun saveManualEpgUrl(url: String) {
        val trimmed = url.trim()
        saveManualEpgUrls(if (trimmed.isEmpty()) emptyList() else listOf(trimmed))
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

    /** Replaces stored favorite hashes with a validated set (keeps only sha256: keys). */
    suspend fun saveFavoriteKeys(keys: Set<String>) {
        val sanitized = keys.filter { it.startsWith(KEY_PREFIX) }.toSet()
        context.playlistDataStore.edit { prefs ->
            prefs[favoriteStreamUrlsKey] = sanitized
        }
    }

    /** Reads raw DataStore entries (URLs remain Keystore-encrypted) for local safety snapshots only. */
    suspend fun readRawSafetySnapshot(): RawPlaylistPrefsSnapshot {
        val prefs = context.playlistDataStore.data.first()
        return RawPlaylistPrefsSnapshot(
            encryptedLastPlaylistUrl = prefs[lastPlaylistUrlKey],
            lastSourceMode = prefs[lastSourceModeKey],
            favoriteKeys = prefs[favoriteStreamUrlsKey].orEmpty().filter { it.startsWith(KEY_PREFIX) }.toSet(),
            encryptedManualEpgUrl = prefs[manualEpgUrlKey],
            encryptedPlaylistEpgUrl = prefs[playlistEpgUrlKey],
            channelMergeMode = prefs[channelMergeModeKey],
            encryptedManualEpgUrls = prefs[manualEpgUrlsKey],
        )
    }

    /** Restores raw Keystore-encrypted entries saved by [readRawSafetySnapshot] during rollback. */
    suspend fun restoreRawSafetySnapshot(
        snapshot: RawPlaylistPrefsSnapshot,
        restorePlaylistCreds: Boolean,
        restoreFavoritesAndMerge: Boolean,
        restoreEpgUrls: Boolean,
    ) {
        context.playlistDataStore.edit { prefs ->
            if (restorePlaylistCreds) {
                if (snapshot.encryptedLastPlaylistUrl != null) {
                    prefs[lastPlaylistUrlKey] = snapshot.encryptedLastPlaylistUrl
                } else {
                    prefs.remove(lastPlaylistUrlKey)
                }
                if (snapshot.lastSourceMode != null) {
                    prefs[lastSourceModeKey] = snapshot.lastSourceMode
                } else {
                    prefs.remove(lastSourceModeKey)
                }
            }
            if (restoreFavoritesAndMerge) {
                prefs[favoriteStreamUrlsKey] = snapshot.favoriteKeys.filter { it.startsWith(KEY_PREFIX) }.toSet()
                if (snapshot.channelMergeMode != null) {
                    prefs[channelMergeModeKey] = snapshot.channelMergeMode
                } else {
                    prefs.remove(channelMergeModeKey)
                }
            }
            if (restoreEpgUrls) {
                if (snapshot.encryptedManualEpgUrl != null) {
                    prefs[manualEpgUrlKey] = snapshot.encryptedManualEpgUrl
                } else {
                    prefs.remove(manualEpgUrlKey)
                }
                if (snapshot.encryptedManualEpgUrls != null) {
                    prefs[manualEpgUrlsKey] = snapshot.encryptedManualEpgUrls
                } else {
                    prefs.remove(manualEpgUrlsKey)
                }
                if (snapshot.encryptedPlaylistEpgUrl != null) {
                    prefs[playlistEpgUrlKey] = snapshot.encryptedPlaylistEpgUrl
                } else {
                    prefs.remove(playlistEpgUrlKey)
                }
            }
        }
    }

    /** Stream URLs can contain credentials, so only a SHA-256 hash is ever stored. */
    fun favoriteKey(streamUrl: String): String = sha256FavoriteKey(streamUrl)

    data class RawPlaylistPrefsSnapshot(
        val encryptedLastPlaylistUrl: String?,
        val lastSourceMode: String?,
        val favoriteKeys: Set<String>,
        val encryptedManualEpgUrl: String?,
        val encryptedPlaylistEpgUrl: String?,
        val channelMergeMode: String?,
        val encryptedManualEpgUrls: String? = null,
    )

    internal companion object {
        const val KEY_PREFIX = "sha256:"
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
        private val SHA256_DIGEST: ThreadLocal<MessageDigest> = ThreadLocal.withInitial {
            MessageDigest.getInstance("SHA-256")
        }

        fun sha256FavoriteKey(streamUrl: String): String {
            val digest = SHA256_DIGEST.get() ?: MessageDigest.getInstance("SHA-256")
            digest.reset()
            val bytes = digest.digest(streamUrl.trim().toByteArray(Charsets.UTF_8))
            val out = CharArray(KEY_PREFIX.length + bytes.size * 2)
            KEY_PREFIX.toCharArray(out, 0)
            var outIdx = KEY_PREFIX.length
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                out[outIdx++] = HEX_CHARS[v ushr 4]
                out[outIdx++] = HEX_CHARS[v and 0x0F]
            }
            return String(out)
        }
    }
}
