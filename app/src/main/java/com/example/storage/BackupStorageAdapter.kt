package com.example.storage

import android.content.Context
import com.example.model.AppLanguage
import com.example.model.AppearanceSettings
import com.example.model.BufferMode
import com.example.model.ChannelMergeMode
import com.example.model.EpgUrlList
import com.example.model.FontScaleOption
import com.example.model.IconSizeOption
import com.example.model.ListDensityOption
import com.example.model.LoginSourceMode
import com.example.model.PlaybackSettings
import com.example.model.PreferredTrackLanguage
import com.example.model.ThemeAccent
import com.example.model.VideoResizeMode
import com.example.model.XtreamCredentials
import com.example.util.AppLogger
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class BackupPlaylistsData(
    val lastPlaylistUrl: String,
    val lastSourceMode: LoginSourceMode,
    val xtreamCredentials: XtreamCredentials?,
)

internal data class BackupFavoritesAndLayoutsData(
    val favoriteKeys: Set<String>,
    val channelMergeMode: ChannelMergeMode,
    val layoutsByPlaylistKey: Map<String, String>,
    val favoriteOrderKeys: List<String> = emptyList(),
)

internal data class BackupEpgData(
    val manualEpgUrl: String,
    val playlistEpgUrl: String,
    val manualEpgUrls: List<String> = EpgUrlList.decode(manualEpgUrl),
)

internal data class BackupPlaybackData(
    val settings: PlaybackSettings,
    val livePreviewEnabled: Boolean,
    val lastChannelHash: String?,
)

internal data class BackupAppearanceData(
    val settings: AppearanceSettings,
    val appLanguage: AppLanguage,
)

internal data class BackupVodProgressData(
    val progressByAccountKey: Map<String, String>,
)

/**
 * Local-only safety snapshot. Sensitive URLs and Xtream credentials remain stored
 * exclusively in their existing AndroidKeyStore-encrypted format (never plaintext).
 */
internal data class LocalSafetySnapshot(
    val createdAtMs: Long,
    val rawPlaylistPrefs: PlaylistPreferences.RawPlaylistPrefsSnapshot,
    val xtreamEncryptedCt: String?,
    val xtreamEncryptedIv: String?,
    val layoutsByPlaylistKey: Map<String, String>,
    val playback: BackupPlaybackData,
    val appearance: BackupAppearanceData,
    val vodProgressByAccountKey: Map<String, String>,
)

internal interface BackupStorageAdapter {
    suspend fun readPlaylistsData(): BackupPlaylistsData
    suspend fun writePlaylistsData(data: BackupPlaylistsData)

    suspend fun readFavoritesAndLayouts(): BackupFavoritesAndLayoutsData
    suspend fun writeFavoritesAndLayouts(data: BackupFavoritesAndLayoutsData)

    suspend fun readEpgData(): BackupEpgData
    suspend fun writeEpgData(data: BackupEpgData)

    fun readPlaybackData(): BackupPlaybackData
    fun writePlaybackData(data: BackupPlaybackData)

    fun readAppearanceData(): BackupAppearanceData
    fun writeAppearanceData(data: BackupAppearanceData)

    fun readVodProgress(): BackupVodProgressData
    fun writeVodProgress(data: BackupVodProgressData)

    suspend fun createSafetySnapshot(createdAtMs: Long): LocalSafetySnapshot
    suspend fun restoreSafetySnapshot(
        snapshot: LocalSafetySnapshot,
        restorePlaylistCreds: Boolean,
        restoreFavorites: Boolean,
        restoreEpg: Boolean,
        restorePlayback: Boolean,
        restoreAppearance: Boolean,
        restoreVod: Boolean,
    )
    fun hasSavedSafetySnapshot(): Boolean
    fun getSavedSafetySnapshotTimeMs(): Long?
    fun persistSafetySnapshot(snapshot: LocalSafetySnapshot): Boolean
    fun loadSavedSafetySnapshot(): LocalSafetySnapshot?
}

internal class AndroidBackupStorageAdapter(private val context: Context) : BackupStorageAdapter {

    private val playlistPrefs = PlaylistPreferences(context.applicationContext)
    private val xtreamStore = XtreamCredentialsStore(context.applicationContext)
    private val layoutStore = PlaylistLayoutStore(context.applicationContext)
    private val appearancePrefs = AppearancePreferences(context.applicationContext)
    private val playbackPrefs = PlaybackPreferences(context.applicationContext)
    private val vodProgressStore = VodProgressStore(context.applicationContext)
    private val safetyFile = File(File(context.applicationContext.filesDir, SAFETY_DIR), SAFETY_FILE)

    override suspend fun readPlaylistsData(): BackupPlaylistsData {
        val url = playlistPrefs.lastPlaylistUrl.first()
        val mode = playlistPrefs.lastSourceMode.first()
        val xtream = xtreamStore.load()
        return BackupPlaylistsData(
            lastPlaylistUrl = url,
            lastSourceMode = mode,
            xtreamCredentials = xtream,
        )
    }

    override suspend fun writePlaylistsData(data: BackupPlaylistsData) {
        playlistPrefs.saveLastSourceMode(data.lastSourceMode)
        if (data.lastPlaylistUrl.isBlank()) {
            playlistPrefs.saveLastPlaylistUrl("")
        } else {
            playlistPrefs.saveLastPlaylistUrl(data.lastPlaylistUrl)
        }
        val creds = data.xtreamCredentials
        if (creds == null) {
            xtreamStore.clear()
        } else {
            check(xtreamStore.save(creds)) { "Failed to persist Xtream credentials" }
        }
    }

    override suspend fun readFavoritesAndLayouts(): BackupFavoritesAndLayoutsData {
        val orderedKeys = playlistPrefs.favoriteOrderKeys.first()
        return BackupFavoritesAndLayoutsData(
            favoriteKeys = orderedKeys.toSet(),
            channelMergeMode = playlistPrefs.channelMergeMode.first(),
            layoutsByPlaylistKey = layoutStore.listAllRaw(),
            favoriteOrderKeys = orderedKeys,
        )
    }

    override suspend fun writeFavoritesAndLayouts(data: BackupFavoritesAndLayoutsData) {
        if (data.favoriteOrderKeys.isNotEmpty()) {
            val reconciled = PlaylistPreferences.reconcileFavoriteOrder(
                orderedRaw = data.favoriteOrderKeys,
                legacySet = data.favoriteKeys.ifEmpty { data.favoriteOrderKeys.toSet() },
            )
            playlistPrefs.saveFavoriteOrder(reconciled)
        } else {
            playlistPrefs.saveFavoriteKeys(data.favoriteKeys)
        }
        playlistPrefs.saveChannelMergeMode(data.channelMergeMode)
        layoutStore.clearAll()
        for ((playlistKey, jsonText) in data.layoutsByPlaylistKey) {
            layoutStore.writeRaw(playlistKey, jsonText)
        }
    }

    override suspend fun readEpgData(): BackupEpgData {
        val urls = playlistPrefs.manualEpgUrls.first()
        return BackupEpgData(
            manualEpgUrl = urls.firstOrNull().orEmpty(),
            playlistEpgUrl = playlistPrefs.playlistEpgUrl.first(),
            manualEpgUrls = urls,
        )
    }

    override suspend fun writeEpgData(data: BackupEpgData) {
        val resolvedUrls = if (data.manualEpgUrls.isNotEmpty()) {
            data.manualEpgUrls
        } else {
            EpgUrlList.decode(data.manualEpgUrl)
        }
        playlistPrefs.saveManualEpgUrls(resolvedUrls)
        playlistPrefs.savePlaylistEpgUrl(data.playlistEpgUrl.takeIf { it.isNotBlank() })
    }

    override fun readPlaybackData(): BackupPlaybackData {
        return BackupPlaybackData(
            settings = playbackPrefs.load(),
            livePreviewEnabled = playbackPrefs.isLivePreviewEnabled(),
            lastChannelHash = playbackPrefs.getLastChannelHash(),
        )
    }

    override fun writePlaybackData(data: BackupPlaybackData) {
        playbackPrefs.save(data.settings)
        playbackPrefs.saveBackupExtras(
            livePreviewEnabled = data.livePreviewEnabled,
            lastChannelHash = data.lastChannelHash,
        )
    }

    override fun readAppearanceData(): BackupAppearanceData {
        return BackupAppearanceData(
            settings = appearancePrefs.load(),
            appLanguage = LocaleHelper.getSavedLanguage(context.applicationContext),
        )
    }

    override fun writeAppearanceData(data: BackupAppearanceData) {
        appearancePrefs.save(data.settings)
        LocaleHelper.saveLanguageSync(context.applicationContext, data.appLanguage)
    }

    override fun readVodProgress(): BackupVodProgressData {
        return BackupVodProgressData(
            progressByAccountKey = vodProgressStore.listAllRaw(),
        )
    }

    override fun writeVodProgress(data: BackupVodProgressData) {
        vodProgressStore.clearAll()
        for ((accountKey, jsonText) in data.progressByAccountKey) {
            vodProgressStore.writeRaw(accountKey, jsonText)
        }
    }

    override suspend fun createSafetySnapshot(createdAtMs: Long): LocalSafetySnapshot {
        val rawPrefs = playlistPrefs.readRawSafetySnapshot()
        val xtreamEnvelope = xtreamStore.readEncryptedEnvelope()
        return LocalSafetySnapshot(
            createdAtMs = createdAtMs,
            rawPlaylistPrefs = rawPrefs,
            xtreamEncryptedCt = xtreamEnvelope?.first,
            xtreamEncryptedIv = xtreamEnvelope?.second,
            layoutsByPlaylistKey = layoutStore.listAllRaw(),
            playback = readPlaybackData(),
            appearance = readAppearanceData(),
            vodProgressByAccountKey = vodProgressStore.listAllRaw(),
        )
    }

    override suspend fun restoreSafetySnapshot(
        snapshot: LocalSafetySnapshot,
        restorePlaylistCreds: Boolean,
        restoreFavorites: Boolean,
        restoreEpg: Boolean,
        restorePlayback: Boolean,
        restoreAppearance: Boolean,
        restoreVod: Boolean,
    ) {
        if (restorePlaylistCreds || restoreFavorites || restoreEpg) {
            playlistPrefs.restoreRawSafetySnapshot(
                snapshot = snapshot.rawPlaylistPrefs,
                restorePlaylistCreds = restorePlaylistCreds,
                restoreFavoritesAndMerge = restoreFavorites,
                restoreEpgUrls = restoreEpg,
            )
        }
        if (restorePlaylistCreds) {
            if (snapshot.xtreamEncryptedCt != null && snapshot.xtreamEncryptedIv != null) {
                xtreamStore.writeEncryptedEnvelope(snapshot.xtreamEncryptedCt, snapshot.xtreamEncryptedIv)
            } else {
                xtreamStore.clear()
            }
        }
        if (restoreFavorites) {
            layoutStore.clearAll()
            for ((k, v) in snapshot.layoutsByPlaylistKey) {
                layoutStore.writeRaw(k, v)
            }
        }
        if (restorePlayback) {
            writePlaybackData(snapshot.playback)
        }
        if (restoreAppearance) {
            writeAppearanceData(snapshot.appearance)
        }
        if (restoreVod) {
            vodProgressStore.clearAll()
            for ((k, v) in snapshot.vodProgressByAccountKey) {
                vodProgressStore.writeRaw(k, v)
            }
        }
    }

    override fun hasSavedSafetySnapshot(): Boolean = safetyFile.exists() && safetyFile.isFile

    override fun getSavedSafetySnapshotTimeMs(): Long? {
        if (!hasSavedSafetySnapshot()) return null
        return runCatching {
            JSONObject(safetyFile.readText(Charsets.UTF_8)).optLong("createdAtMs", -1L).takeIf { it > 0L }
        }.getOrNull()
    }

    override fun persistSafetySnapshot(snapshot: LocalSafetySnapshot): Boolean {
        val dir = safetyFile.parentFile ?: return false
        val tempFile = File(dir, "${safetyFile.name}.tmp")
        return try {
            if (!dir.exists()) dir.mkdirs()
            val json = JSONObject().apply {
                put("createdAtMs", snapshot.createdAtMs)
                put(
                    "rawPrefs",
                    JSONObject().apply {
                        putOpt("lastPlaylistUrl", snapshot.rawPlaylistPrefs.encryptedLastPlaylistUrl)
                        putOpt("lastSourceMode", snapshot.rawPlaylistPrefs.lastSourceMode)
                        put("favoriteKeys", JSONArray(snapshot.rawPlaylistPrefs.favoriteKeys.toList()))
                        put("favoriteOrderKeys", JSONArray(snapshot.rawPlaylistPrefs.favoriteOrderKeys))
                        putOpt("manualEpgUrl", snapshot.rawPlaylistPrefs.encryptedManualEpgUrl)
                        putOpt("manualEpgUrls", snapshot.rawPlaylistPrefs.encryptedManualEpgUrls)
                        putOpt("playlistEpgUrl", snapshot.rawPlaylistPrefs.encryptedPlaylistEpgUrl)
                        putOpt("channelMergeMode", snapshot.rawPlaylistPrefs.channelMergeMode)
                    },
                )
                putOpt("xtreamCt", snapshot.xtreamEncryptedCt)
                putOpt("xtreamIv", snapshot.xtreamEncryptedIv)
                put("layouts", JSONObject(snapshot.layoutsByPlaylistKey))
                put("playback", encodePlayback(snapshot.playback))
                put("appearance", encodeAppearance(snapshot.appearance))
                put("vodProgress", JSONObject(snapshot.vodProgressByAccountKey))
            }
            tempFile.writeText(json.toString(), Charsets.UTF_8)
            if (safetyFile.exists()) safetyFile.delete()
            tempFile.renameTo(safetyFile)
        } catch (e: Exception) {
            AppLogger.e("BackupStorageAdapter", "Failed to persist safety snapshot", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    override fun loadSavedSafetySnapshot(): LocalSafetySnapshot? {
        if (!hasSavedSafetySnapshot()) return null
        return try {
            val json = JSONObject(safetyFile.readText(Charsets.UTF_8))
            val rawPrefsObj = json.getJSONObject("rawPrefs")
            val favArray = rawPrefsObj.optJSONArray("favoriteKeys") ?: JSONArray()
            val favKeys = buildSet {
                for (i in 0 until favArray.length()) {
                    val v = favArray.optString(i)
                    if (v.isNotEmpty()) add(v)
                }
            }
            val favOrderArray = rawPrefsObj.optJSONArray("favoriteOrderKeys") ?: favArray
            val favOrderKeys = buildList {
                for (i in 0 until favOrderArray.length()) {
                    val v = favOrderArray.optString(i)
                    if (v.isNotEmpty()) add(v)
                }
            }
            val rawPrefs = PlaylistPreferences.RawPlaylistPrefsSnapshot(
                encryptedLastPlaylistUrl = rawPrefsObj.optNullableString("lastPlaylistUrl"),
                lastSourceMode = rawPrefsObj.optNullableString("lastSourceMode"),
                favoriteKeys = favKeys,
                encryptedManualEpgUrl = rawPrefsObj.optNullableString("manualEpgUrl"),
                encryptedPlaylistEpgUrl = rawPrefsObj.optNullableString("playlistEpgUrl"),
                channelMergeMode = rawPrefsObj.optNullableString("channelMergeMode"),
                encryptedManualEpgUrls = rawPrefsObj.optNullableString("manualEpgUrls"),
                favoriteOrderKeys = favOrderKeys,
            )
            LocalSafetySnapshot(
                createdAtMs = json.optLong("createdAtMs", 0L),
                rawPlaylistPrefs = rawPrefs,
                xtreamEncryptedCt = json.optNullableString("xtreamCt"),
                xtreamEncryptedIv = json.optNullableString("xtreamIv"),
                layoutsByPlaylistKey = json.optJSONObject("layouts").toStringMap(),
                playback = decodePlayback(json.getJSONObject("playback")),
                appearance = decodeAppearance(json.getJSONObject("appearance")),
                vodProgressByAccountKey = json.optJSONObject("vodProgress").toStringMap(),
            )
        } catch (e: Exception) {
            AppLogger.w("BackupStorageAdapter", "Failed to load saved safety snapshot", e)
            null
        }
    }

    companion object {
        private const val SAFETY_DIR = "backup_safety"
        private const val SAFETY_FILE = "last_safety_snapshot.json"

        fun encodePlayback(data: BackupPlaybackData): JSONObject = JSONObject().apply {
            put("useMpv", data.settings.useMpv)
            put("bufferMode", data.settings.bufferMode.storageValue)
            put("defaultResizeMode", data.settings.defaultResizeMode.name)
            put("startOnLastChannel", data.settings.startOnLastChannel)
            put("preferredAudioLanguage", data.settings.preferredAudioLanguage.storageValue)
            put("preferredSubtitleLanguage", data.settings.preferredSubtitleLanguage.storageValue)
            put("showStartupTiming", data.settings.showStartupTiming)
            put("mpvDeinterlace", data.settings.mpvDeinterlace)
            put("decoderFallbackEnabled", data.settings.decoderFallbackEnabled)
            put("autoFailoverEnabled", data.settings.autoFailoverEnabled)
            put("mpvHwDecode", data.settings.mpvHwDecode)
            put("livePreviewEnabled", data.livePreviewEnabled)
            putOpt("lastChannelHash", data.lastChannelHash)
        }

        fun decodePlayback(json: JSONObject): BackupPlaybackData = BackupPlaybackData(
            settings = PlaybackSettings(
                useMpv = json.optBoolean("useMpv", false),
                bufferMode = BufferMode.fromStorage(json.optNullableString("bufferMode")),
                defaultResizeMode = VideoResizeMode.entries.firstOrNull {
                    it.name == json.optNullableString("defaultResizeMode")
                } ?: VideoResizeMode.FIT,
                startOnLastChannel = json.optBoolean("startOnLastChannel", false),
                preferredAudioLanguage = PreferredTrackLanguage.fromStorage(
                    json.optNullableString("preferredAudioLanguage")
                ),
                preferredSubtitleLanguage = PreferredTrackLanguage.fromStorage(
                    json.optNullableString("preferredSubtitleLanguage")
                ),
                showStartupTiming = json.optBoolean("showStartupTiming", false),
                mpvDeinterlace = json.optBoolean("mpvDeinterlace", false),
                decoderFallbackEnabled = json.optBoolean("decoderFallbackEnabled", true),
                autoFailoverEnabled = json.optBoolean("autoFailoverEnabled", true),
                mpvHwDecode = json.optBoolean("mpvHwDecode", true),
            ),
            livePreviewEnabled = json.optBoolean("livePreviewEnabled", true),
            lastChannelHash = json.optNullableString("lastChannelHash"),
        )

        fun encodeAppearance(data: BackupAppearanceData): JSONObject = JSONObject().apply {
            put("accent", data.settings.accent.storageValue)
            put("fontScale", data.settings.fontScale.storageValue)
            put("iconSize", data.settings.iconSize.storageValue)
            put("listDensity", data.settings.listDensity.storageValue)
            put("showChannelLogos", data.settings.showChannelLogos)
            put("showChannelNumbers", data.settings.showChannelNumbers)
            put("showClock", data.settings.showClock)
            put("showGroupCounts", data.settings.showGroupCounts)
            put("showInlineGuide", data.settings.showInlineGuide)
            put("appLanguage", data.appLanguage.storageValue)
        }

        fun decodeAppearance(json: JSONObject): BackupAppearanceData = BackupAppearanceData(
            settings = AppearanceSettings(
                accent = ThemeAccent.fromStorage(json.optNullableString("accent")),
                fontScale = FontScaleOption.fromStorage(json.optNullableString("fontScale")),
                iconSize = IconSizeOption.fromStorage(json.optNullableString("iconSize")),
                listDensity = ListDensityOption.fromStorage(json.optNullableString("listDensity")),
                showChannelLogos = json.optBoolean("showChannelLogos", true),
                showChannelNumbers = json.optBoolean("showChannelNumbers", true),
                showClock = json.optBoolean("showClock", true),
                showGroupCounts = json.optBoolean("showGroupCounts", true),
                showInlineGuide = json.optBoolean("showInlineGuide", true),
            ),
            appLanguage = AppLanguage.fromStorage(json.optNullableString("appLanguage")),
        )

        private fun JSONObject.optNullableString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            return optString(key).takeIf { it.isNotEmpty() }
        }

        private fun JSONObject?.toStringMap(): Map<String, String> {
            if (this == null) return emptyMap()
            return buildMap {
                val it = keys()
                while (it.hasNext()) {
                    val key = it.next()
                    val value = optString(key)
                    if (key.isNotBlank() && value.isNotEmpty()) put(key, value)
                }
            }
        }
    }
}
