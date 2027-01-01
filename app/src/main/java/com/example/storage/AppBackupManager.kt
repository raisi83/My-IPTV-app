package com.example.storage

import android.content.Context
import com.example.BuildConfig
import com.example.model.BackupCreateResult
import com.example.model.BackupErrorKind
import com.example.model.BackupInspectResult
import com.example.model.BackupManifest
import com.example.model.BackupPreview
import com.example.model.BackupRestoreResult
import com.example.model.BackupSection
import com.example.model.ChannelMergeMode
import com.example.model.LoginSourceMode
import com.example.model.XtreamCredentials
import com.example.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Arrays
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Low-memory ZIP backup and restore manager for My IPTV application data.
 *
 * Security invariants:
 * - Sensitive URLs and Xtream credentials are always encrypted with the user's password
 *   via PBKDF2WithHmacSHA256 + AES-256-GCM inside `secrets.enc`.
 * - `manifest.json` and non-secret entries never contain plaintext URLs, usernames, or passwords.
 * - ZIP extraction strictly rejects Zip Slip paths, unknown/duplicate entries, oversized entries,
 *   checksum mismatches, and unsupported schema versions before modifying any live data.
 * - An automatic Keystore-preserving local safety snapshot is persisted before restoring.
 */
class AppBackupManager internal constructor(
    private val storage: BackupStorageAdapter,
    private val appId: String = BuildConfig.APPLICATION_ID,
    private val appVersionName: String = BuildConfig.VERSION_NAME,
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
    private val pbkdf2Iterations: Int = BackupCrypto.DEFAULT_ITERATIONS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(AndroidBackupStorageAdapter(context.applicationContext))

    fun hasSafetyBackup(): Boolean = storage.hasSavedSafetySnapshot()

    fun getSafetyBackupTimeMs(): Long? = storage.getSavedSafetySnapshotTimeMs()

    suspend fun createBackup(
        outputStream: OutputStream,
        password: CharArray?,
        selectedSections: Set<BackupSection>,
    ): BackupCreateResult = withContext(Dispatchers.IO) {
        if (selectedSections.isEmpty()) {
            return@withContext BackupCreateResult.Failure(BackupErrorKind.NO_SECTIONS_SELECTED)
        }
        val includesSecrets = selectedSections.any { it.containsSecrets }
        if (includesSecrets) {
            if (password == null || password.isEmpty()) {
                return@withContext BackupCreateResult.Failure(BackupErrorKind.PASSWORD_REQUIRED)
            }
            if (password.size < BackupCrypto.MIN_PASSWORD_LENGTH) {
                return@withContext BackupCreateResult.Failure(BackupErrorKind.PASSWORD_TOO_SHORT)
            }
        }

        val entries = LinkedHashMap<String, ByteArray>()
        val sectionCounts = LinkedHashMap<BackupSection, Int>()
        val checksums = LinkedHashMap<String, String>()
        var hasEncryptedSecrets = false

        try {
            if (includesSecrets) {
                val secretsJson = JSONObject()
                if (BackupSection.PLAYLISTS_CREDENTIALS in selectedSections) {
                    val playlists = storage.readPlaylistsData()
                    val count = (if (playlists.lastPlaylistUrl.isNotBlank()) 1 else 0) +
                        (if (playlists.xtreamCredentials != null) 1 else 0)
                    sectionCounts[BackupSection.PLAYLISTS_CREDENTIALS] = count
                    secretsJson.put(
                        "playlists",
                        JSONObject().apply {
                            put("lastPlaylistUrl", playlists.lastPlaylistUrl)
                            put("lastSourceMode", playlists.lastSourceMode.storageValue)
                            playlists.xtreamCredentials?.let { creds ->
                                put(
                                    "xtream",
                                    JSONObject().apply {
                                        put("serverUrl", creds.serverUrl)
                                        put("username", creds.username)
                                        put("password", creds.password)
                                    },
                                )
                            }
                        },
                    )
                }
                if (BackupSection.EPG_SETTINGS in selectedSections) {
                    val epg = storage.readEpgData()
                    val urls = if (epg.manualEpgUrls.isNotEmpty()) {
                        epg.manualEpgUrls
                    } else {
                        com.example.model.EpgUrlList.decode(epg.manualEpgUrl)
                    }
                    val count = urls.size + (if (epg.playlistEpgUrl.isNotBlank()) 1 else 0)
                    sectionCounts[BackupSection.EPG_SETTINGS] = count
                    secretsJson.put(
                        "epg",
                        JSONObject().apply {
                            put("manualEpgUrl", urls.firstOrNull().orEmpty())
                            put("manualEpgUrls", JSONArray(urls))
                            put("playlistEpgUrl", epg.playlistEpgUrl)
                        },
                    )
                }
                val plaintextBytes = secretsJson.toString().toByteArray(Charsets.UTF_8)
                val encryptedBytes = try {
                    BackupCrypto.encrypt(plaintextBytes, password!!, pbkdf2Iterations)
                } finally {
                    Arrays.fill(plaintextBytes, 0.toByte())
                }
                entries[ENTRY_SECRETS] = encryptedBytes
                checksums[ENTRY_SECRETS] = sha256Hex(encryptedBytes)
                hasEncryptedSecrets = true
            }

            if (BackupSection.FAVORITES_AND_LAYOUTS in selectedSections) {
                val favLayouts = storage.readFavoritesAndLayouts()
                val orderedSource = favLayouts.favoriteOrderKeys.ifEmpty { favLayouts.favoriteKeys.toList() }
                val sanitizedFavs = PlaylistPreferences.reconcileFavoriteOrder(
                    orderedRaw = orderedSource,
                    legacySet = favLayouts.favoriteKeys.ifEmpty { orderedSource.toSet() },
                )
                val json = JSONObject().apply {
                    put("favoriteKeys", JSONArray(sanitizedFavs))
                    put("favoriteOrderKeys", JSONArray(sanitizedFavs))
                    put("channelMergeMode", favLayouts.channelMergeMode.storageValue)
                    put("layouts", JSONObject(favLayouts.layoutsByPlaylistKey))
                }
                val bytes = json.toString().toByteArray(Charsets.UTF_8)
                entries[ENTRY_FAVORITES_LAYOUT] = bytes
                checksums[ENTRY_FAVORITES_LAYOUT] = sha256Hex(bytes)
                sectionCounts[BackupSection.FAVORITES_AND_LAYOUTS] =
                    sanitizedFavs.size + favLayouts.layoutsByPlaylistKey.size
            }

            if (BackupSection.PLAYBACK_SETTINGS in selectedSections) {
                val playback = storage.readPlaybackData()
                val bytes = AndroidBackupStorageAdapter.encodePlayback(playback).toString()
                    .toByteArray(Charsets.UTF_8)
                entries[ENTRY_PLAYBACK] = bytes
                checksums[ENTRY_PLAYBACK] = sha256Hex(bytes)
                sectionCounts[BackupSection.PLAYBACK_SETTINGS] = 8
            }

            if (BackupSection.APPEARANCE_AND_LANGUAGE in selectedSections) {
                val appearance = storage.readAppearanceData()
                val bytes = AndroidBackupStorageAdapter.encodeAppearance(appearance).toString()
                    .toByteArray(Charsets.UTF_8)
                entries[ENTRY_APPEARANCE] = bytes
                checksums[ENTRY_APPEARANCE] = sha256Hex(bytes)
                sectionCounts[BackupSection.APPEARANCE_AND_LANGUAGE] = 10
            }

            if (BackupSection.VOD_PROGRESS in selectedSections) {
                val vod = storage.readVodProgress()
                val json = JSONObject().apply {
                    put("progress", JSONObject(vod.progressByAccountKey))
                }
                val bytes = json.toString().toByteArray(Charsets.UTF_8)
                entries[ENTRY_VOD_PROGRESS] = bytes
                checksums[ENTRY_VOD_PROGRESS] = sha256Hex(bytes)
                sectionCounts[BackupSection.VOD_PROGRESS] = vod.progressByAccountKey.size
            }

            val createdAtMs = clock()
            val manifest = BackupManifest(
                formatVersion = FORMAT_VERSION,
                appId = appId,
                appVersionName = appVersionName,
                appVersionCode = appVersionCode,
                createdAtMs = createdAtMs,
                hasEncryptedSecrets = hasEncryptedSecrets,
                sectionItemCounts = sectionCounts,
                entryChecksums = checksums,
            )
            val manifestBytes = encodeManifest(manifest).toString().toByteArray(Charsets.UTF_8)

            ZipOutputStream(outputStream.buffered()).use { zip ->
                writeZipEntry(zip, ENTRY_MANIFEST, manifestBytes)
                for ((name, data) in entries) {
                    writeZipEntry(zip, name, data)
                }
            }

            BackupCreateResult.Success(
                sectionCounts = sectionCounts,
                hasEncryptedSecrets = hasEncryptedSecrets,
                createdAtMs = createdAtMs,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("AppBackupManager", "Failed to create backup", e)
            BackupCreateResult.Failure(BackupErrorKind.IO_ERROR)
        }
    }

    suspend fun inspectBackup(inputStream: InputStream): BackupInspectResult =
        withContext(Dispatchers.IO) {
            when (val parsed = readAndValidateZip(inputStream)) {
                is ZipReadResult.Failure -> BackupInspectResult.Failure(parsed.kind)
                is ZipReadResult.Success -> {
                    val manifest = parsed.manifest
                    BackupInspectResult.Success(
                        BackupPreview(
                            manifest = manifest,
                            isCompatibleFormat = manifest.formatVersion in 1..FORMAT_VERSION,
                            isSameAppId = manifest.appId == appId,
                            isNewerAppVersion = manifest.appVersionCode > appVersionCode,
                        )
                    )
                }
            }
        }

    suspend fun restoreBackup(
        inputStream: InputStream,
        password: CharArray?,
        selectedSections: Set<BackupSection>,
    ): BackupRestoreResult = withContext(Dispatchers.IO) {
        if (selectedSections.isEmpty()) {
            return@withContext BackupRestoreResult.Failure(BackupErrorKind.NO_SECTIONS_SELECTED)
        }

        val parsed = when (val result = readAndValidateZip(inputStream)) {
            is ZipReadResult.Failure -> return@withContext BackupRestoreResult.Failure(result.kind)
            is ZipReadResult.Success -> result
        }
        val manifest = parsed.manifest
        if (manifest.formatVersion !in 1..FORMAT_VERSION) {
            return@withContext BackupRestoreResult.Failure(BackupErrorKind.UNSUPPORTED_VERSION)
        }

        val sectionsToRestore = selectedSections.intersect(manifest.sectionItemCounts.keys)
        if (sectionsToRestore.isEmpty()) {
            return@withContext BackupRestoreResult.Failure(BackupErrorKind.NO_SECTIONS_SELECTED)
        }

        val needsSecrets = sectionsToRestore.any { it.containsSecrets }
        var playlistsToWrite: BackupPlaylistsData? = null
        var epgToWrite: BackupEpgData? = null

        if (needsSecrets) {
            val encryptedSecrets = parsed.entries[ENTRY_SECRETS]
                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.MISSING_SECRETS)
            if (password == null || password.isEmpty()) {
                return@withContext BackupRestoreResult.Failure(BackupErrorKind.PASSWORD_REQUIRED)
            }
            val decrypted = when (val result = BackupCrypto.decrypt(encryptedSecrets, password)) {
                is BackupCrypto.DecryptResult.Success -> result.plaintext
                is BackupCrypto.DecryptResult.WrongPassword -> {
                    return@withContext BackupRestoreResult.Failure(BackupErrorKind.WRONG_PASSWORD)
                }
                is BackupCrypto.DecryptResult.CorruptedEnvelope -> {
                    return@withContext BackupRestoreResult.Failure(BackupErrorKind.CHECKSUM_MISMATCH)
                }
            }
            val secretsJson = try {
                JSONObject(String(decrypted, Charsets.UTF_8))
            } catch (e: Exception) {
                AppLogger.w("AppBackupManager", "Failed to parse decrypted backup secrets JSON", e)
                return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
            } finally {
                Arrays.fill(decrypted, 0.toByte())
            }

            if (BackupSection.PLAYLISTS_CREDENTIALS in sectionsToRestore) {
                val obj = secretsJson.optJSONObject("playlists")
                if (obj != null) {
                    val xtreamObj = obj.optJSONObject("xtream")
                    val creds = if (xtreamObj != null) {
                        val s = xtreamObj.optString("serverUrl").trim()
                        val u = xtreamObj.optString("username")
                        val p = xtreamObj.optString("password")
                        if (s.isNotEmpty() && u.isNotEmpty() && p.isNotEmpty()) {
                            XtreamCredentials(serverUrl = s, username = u, password = p)
                        } else null
                    } else null
                    playlistsToWrite = BackupPlaylistsData(
                        lastPlaylistUrl = obj.optString("lastPlaylistUrl").trim(),
                        lastSourceMode = LoginSourceMode.fromStorage(obj.optString("lastSourceMode")),
                        xtreamCredentials = creds,
                    )
                }
            }
            if (BackupSection.EPG_SETTINGS in sectionsToRestore) {
                val obj = secretsJson.optJSONObject("epg")
                if (obj != null) {
                    val legacySingle = obj.optString("manualEpgUrl").trim()
                    val arr = obj.optJSONArray("manualEpgUrls")
                    val restoredUrls = if (arr != null && arr.length() > 0) {
                        buildList {
                            for (i in 0 until arr.length()) {
                                val candidate = arr.optString(i).trim()
                                if (candidate.isNotEmpty()) add(candidate)
                            }
                        }
                    } else {
                        com.example.model.EpgUrlList.decode(legacySingle)
                    }
                    val normalizedUrls = com.example.model.EpgUrlList.normalize(restoredUrls)
                    epgToWrite = BackupEpgData(
                        manualEpgUrl = normalizedUrls.firstOrNull().orEmpty(),
                        playlistEpgUrl = obj.optString("playlistEpgUrl").trim(),
                        manualEpgUrls = normalizedUrls,
                    )
                }
            }
        }

        // Pre-parse all non-secret JSON BEFORE touching live storage.
        val favLayoutsToWrite = if (BackupSection.FAVORITES_AND_LAYOUTS in sectionsToRestore) {
            val raw = parsed.entries[ENTRY_FAVORITES_LAYOUT]
                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
            runCatching { decodeFavoritesAndLayouts(JSONObject(String(raw, Charsets.UTF_8))) }
                .getOrElse { return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST) }
        } else null

        val playbackToWrite = if (BackupSection.PLAYBACK_SETTINGS in sectionsToRestore) {
            val raw = parsed.entries[ENTRY_PLAYBACK]
                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
            runCatching {
                AndroidBackupStorageAdapter.decodePlayback(JSONObject(String(raw, Charsets.UTF_8)))
            }.getOrElse { return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST) }
        } else null

        val appearanceToWrite = if (BackupSection.APPEARANCE_AND_LANGUAGE in sectionsToRestore) {
            val raw = parsed.entries[ENTRY_APPEARANCE]
                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
            runCatching {
                AndroidBackupStorageAdapter.decodeAppearance(JSONObject(String(raw, Charsets.UTF_8)))
            }.getOrElse { return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST) }
        } else null

        val vodToWrite = if (BackupSection.VOD_PROGRESS in sectionsToRestore) {
            val raw = parsed.entries[ENTRY_VOD_PROGRESS]
                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
            runCatching {
                val obj = JSONObject(String(raw, Charsets.UTF_8)).optJSONObject("progress")
                BackupVodProgressData(progressByAccountKey = obj.toValidatedSha256Map())
            }.getOrElse { return@withContext BackupRestoreResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST) }
        } else null

        val previousLanguage = storage.readAppearanceData().appLanguage

        // Create automatic local safety snapshot before overwriting any existing data.
        val safetySnapshot = try {
            storage.createSafetySnapshot(clock())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("AppBackupManager", "Failed to create safety snapshot before restore", e)
            return@withContext BackupRestoreResult.Failure(BackupErrorKind.IO_ERROR)
        }
        val safetyPersisted = storage.persistSafetySnapshot(safetySnapshot)

        val restored = LinkedHashSet<BackupSection>()
        return@withContext try {
            playlistsToWrite?.let {
                storage.writePlaylistsData(it)
                restored.add(BackupSection.PLAYLISTS_CREDENTIALS)
            }
            favLayoutsToWrite?.let {
                storage.writeFavoritesAndLayouts(it)
                restored.add(BackupSection.FAVORITES_AND_LAYOUTS)
            }
            epgToWrite?.let {
                storage.writeEpgData(it)
                restored.add(BackupSection.EPG_SETTINGS)
            }
            playbackToWrite?.let {
                storage.writePlaybackData(it)
                restored.add(BackupSection.PLAYBACK_SETTINGS)
            }
            appearanceToWrite?.let {
                storage.writeAppearanceData(it)
                restored.add(BackupSection.APPEARANCE_AND_LANGUAGE)
            }
            vodToWrite?.let {
                storage.writeVodProgress(it)
                restored.add(BackupSection.VOD_PROGRESS)
            }
            val languageChanged = appearanceToWrite != null && appearanceToWrite.appLanguage != previousLanguage
            BackupRestoreResult.Success(
                restoredSections = restored,
                languageChanged = languageChanged,
                safetyBackupCreated = safetyPersisted,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("AppBackupManager", "Failed during backup restore; attempting rollback", e)
            val rolledBack = runCatching {
                storage.restoreSafetySnapshot(
                    snapshot = safetySnapshot,
                    restorePlaylistCreds = BackupSection.PLAYLISTS_CREDENTIALS in sectionsToRestore,
                    restoreFavorites = BackupSection.FAVORITES_AND_LAYOUTS in sectionsToRestore,
                    restoreEpg = BackupSection.EPG_SETTINGS in sectionsToRestore,
                    restorePlayback = BackupSection.PLAYBACK_SETTINGS in sectionsToRestore,
                    restoreAppearance = BackupSection.APPEARANCE_AND_LANGUAGE in sectionsToRestore,
                    restoreVod = BackupSection.VOD_PROGRESS in sectionsToRestore,
                )
            }.isSuccess
            BackupRestoreResult.Failure(BackupErrorKind.IO_ERROR, rolledBack = rolledBack)
        }
    }

    suspend fun restoreLastSafetyBackup(): BackupRestoreResult = withContext(Dispatchers.IO) {
        val snapshot = storage.loadSavedSafetySnapshot()
            ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.NO_SAFETY_BACKUP)
        val previousLanguage = storage.readAppearanceData().appLanguage
        return@withContext try {
            storage.restoreSafetySnapshot(
                snapshot = snapshot,
                restorePlaylistCreds = true,
                restoreFavorites = true,
                restoreEpg = true,
                restorePlayback = true,
                restoreAppearance = true,
                restoreVod = true,
            )
            BackupRestoreResult.Success(
                restoredSections = BackupSection.entries.toSet(),
                languageChanged = snapshot.appearance.appLanguage != previousLanguage,
                safetyBackupCreated = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("AppBackupManager", "Failed to restore last safety backup", e)
            BackupRestoreResult.Failure(BackupErrorKind.IO_ERROR, rolledBack = false)
        }
    }

    private sealed interface ZipReadResult {
        data class Success(
            val manifest: BackupManifest,
            val entries: Map<String, ByteArray>,
        ) : ZipReadResult

        data class Failure(val kind: BackupErrorKind) : ZipReadResult
    }

    private fun readAndValidateZip(inputStream: InputStream): ZipReadResult {
        val entries = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var sawAnyEntry = false

        try {
            ZipInputStream(inputStream.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    sawAnyEntry = true
                    val name = entry.name
                    if (entry.isDirectory || !isSafeAllowedEntryName(name)) {
                        return ZipReadResult.Failure(BackupErrorKind.UNSAFE_ENTRY)
                    }
                    if (name in entries) {
                        return ZipReadResult.Failure(BackupErrorKind.INVALID_ZIP)
                    }
                    val bytes = readBoundedEntry(zip, MAX_ENTRY_BYTES)
                        ?: return ZipReadResult.Failure(BackupErrorKind.SIZE_LIMIT_EXCEEDED)
                    totalBytes += bytes.size
                    if (totalBytes > MAX_TOTAL_BYTES) {
                        return ZipReadResult.Failure(BackupErrorKind.SIZE_LIMIT_EXCEEDED)
                    }
                    entries[name] = bytes
                    zip.closeEntry()
                }
            }
        } catch (e: Exception) {
            AppLogger.w("AppBackupManager", "Failed to read backup ZIP archive", e)
            return ZipReadResult.Failure(BackupErrorKind.INVALID_ZIP)
        }

        if (!sawAnyEntry) {
            return ZipReadResult.Failure(BackupErrorKind.INVALID_ZIP)
        }

        val manifestBytes = entries[ENTRY_MANIFEST]
            ?: return ZipReadResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)
        val manifest = runCatching {
            decodeManifest(JSONObject(String(manifestBytes, Charsets.UTF_8)))
        }.getOrNull() ?: return ZipReadResult.Failure(BackupErrorKind.CORRUPTED_MANIFEST)

        if (manifest.formatVersion !in 1..FORMAT_VERSION) {
            return ZipReadResult.Failure(BackupErrorKind.UNSUPPORTED_VERSION)
        }

        // Verify SHA-256 checksum of every non-manifest entry declared in manifest.
        for ((entryName, expectedHash) in manifest.entryChecksums) {
            if (!isSafeAllowedEntryName(entryName) || entryName == ENTRY_MANIFEST) {
                return ZipReadResult.Failure(BackupErrorKind.UNSAFE_ENTRY)
            }
            val data = entries[entryName]
                ?: return ZipReadResult.Failure(BackupErrorKind.CHECKSUM_MISMATCH)
            if (!sha256Hex(data).equals(expectedHash, ignoreCase = true)) {
                return ZipReadResult.Failure(BackupErrorKind.CHECKSUM_MISMATCH)
            }
        }

        // Reject unexpected extra entries not listed in manifest checksums.
        for (presentName in entries.keys) {
            if (presentName != ENTRY_MANIFEST && presentName !in manifest.entryChecksums) {
                return ZipReadResult.Failure(BackupErrorKind.CHECKSUM_MISMATCH)
            }
        }

        return ZipReadResult.Success(manifest = manifest, entries = entries)
    }

    private fun readBoundedEntry(zip: ZipInputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = zip.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zip.putNextEntry(entry)
        zip.write(data)
        zip.closeEntry()
    }

    private fun isSafeAllowedEntryName(name: String): Boolean {
        if (name.isEmpty() || name.contains("..") || name.contains('/') ||
            name.contains('\\') || name.contains('\u0000')
        ) {
            return false
        }
        return name in ALLOWED_ENTRIES
    }

    private fun encodeManifest(manifest: BackupManifest): JSONObject = JSONObject().apply {
        put("formatVersion", manifest.formatVersion)
        put("appId", manifest.appId)
        put("appVersionName", manifest.appVersionName)
        put("appVersionCode", manifest.appVersionCode)
        put("createdAtMs", manifest.createdAtMs)
        put("hasEncryptedSecrets", manifest.hasEncryptedSecrets)
        put(
            "sections",
            JSONObject().apply {
                for ((section, count) in manifest.sectionItemCounts) {
                    put(section.id, count)
                }
            },
        )
        put("checksums", JSONObject(manifest.entryChecksums))
    }

    private fun decodeManifest(json: JSONObject): BackupManifest {
        val formatVersion = json.getInt("formatVersion")
        val sectionsObj = json.getJSONObject("sections")
        val sectionCounts = LinkedHashMap<BackupSection, Int>()
        val sectionKeys = sectionsObj.keys()
        while (sectionKeys.hasNext()) {
            val id = sectionKeys.next()
            val section = BackupSection.fromId(id) ?: continue
            sectionCounts[section] = sectionsObj.optInt(id, 0).coerceAtLeast(0)
        }
        val checksumsObj = json.getJSONObject("checksums")
        val checksums = LinkedHashMap<String, String>()
        val checksumKeys = checksumsObj.keys()
        while (checksumKeys.hasNext()) {
            val name = checksumKeys.next()
            val hash = checksumsObj.optString(name)
            if (name.isNotBlank() && hash.isNotBlank()) checksums[name] = hash
        }
        return BackupManifest(
            formatVersion = formatVersion,
            appId = json.optString("appId"),
            appVersionName = json.optString("appVersionName", "?"),
            appVersionCode = json.optInt("appVersionCode", 0),
            createdAtMs = json.optLong("createdAtMs", 0L),
            hasEncryptedSecrets = json.optBoolean("hasEncryptedSecrets", false),
            sectionItemCounts = sectionCounts,
            entryChecksums = checksums,
        )
    }

    private fun decodeFavoritesAndLayouts(json: JSONObject): BackupFavoritesAndLayoutsData {
        val favArr = json.optJSONArray("favoriteKeys") ?: JSONArray()
        val favKeys = buildSet {
            for (i in 0 until favArr.length()) {
                val key = favArr.optString(i)
                if (key.startsWith(FAV_HASH_PREFIX)) add(key)
            }
        }
        val orderArr = json.optJSONArray("favoriteOrderKeys") ?: favArr
        val rawOrder = buildList {
            for (i in 0 until orderArr.length()) {
                val key = orderArr.optString(i)
                if (key.startsWith(FAV_HASH_PREFIX)) add(key)
            }
        }
        val orderedKeys = PlaylistPreferences.reconcileFavoriteOrder(rawOrder, favKeys)
        return BackupFavoritesAndLayoutsData(
            favoriteKeys = favKeys,
            channelMergeMode = ChannelMergeMode.fromStorage(json.optString("channelMergeMode", null)),
            layoutsByPlaylistKey = json.optJSONObject("layouts").toValidatedSha256Map(),
            favoriteOrderKeys = orderedKeys,
        )
    }

    private fun JSONObject?.toValidatedSha256Map(): Map<String, String> {
        if (this == null) return emptyMap()
        return buildMap {
            val it = keys()
            while (it.hasNext()) {
                val key = it.next()
                if (!SHA256_HEX_REGEX.matches(key)) continue
                val value = optString(key)
                if (value.isNotEmpty()) put(key, value)
            }
        }
    }

    companion object {
        const val FORMAT_VERSION = 1
        const val ENTRY_MANIFEST = "manifest.json"
        const val ENTRY_SECRETS = "secrets.enc"
        const val ENTRY_FAVORITES_LAYOUT = "favorites_layout.json"
        const val ENTRY_PLAYBACK = "playback.json"
        const val ENTRY_APPEARANCE = "appearance.json"
        const val ENTRY_VOD_PROGRESS = "vod_progress.json"

        private val ALLOWED_ENTRIES = setOf(
            ENTRY_MANIFEST,
            ENTRY_SECRETS,
            ENTRY_FAVORITES_LAYOUT,
            ENTRY_PLAYBACK,
            ENTRY_APPEARANCE,
            ENTRY_VOD_PROGRESS,
        )
        private const val MAX_ENTRY_BYTES = 20 * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 50 * 1024 * 1024
        private const val FAV_HASH_PREFIX = "sha256:"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}
