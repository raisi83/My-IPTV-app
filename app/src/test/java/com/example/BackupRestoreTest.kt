package com.example

import com.example.model.AppLanguage
import com.example.model.AppearanceSettings
import com.example.model.BackupCreateResult
import com.example.model.BackupErrorKind
import com.example.model.BackupInspectResult
import com.example.model.BackupRestoreResult
import com.example.model.BackupSection
import com.example.model.BufferMode
import com.example.model.ChannelMergeMode
import com.example.model.FontScaleOption
import com.example.model.IconSizeOption
import com.example.model.ListDensityOption
import com.example.model.LoginSourceMode
import com.example.model.PlaybackSettings
import com.example.model.PreferredTrackLanguage
import com.example.model.ThemeAccent
import com.example.model.VideoResizeMode
import com.example.model.XtreamCredentials
import com.example.storage.AppBackupManager
import com.example.storage.BackupAppearanceData
import com.example.storage.BackupCrypto
import com.example.storage.BackupEpgData
import com.example.storage.BackupFavoritesAndLayoutsData
import com.example.storage.BackupPlaybackData
import com.example.storage.BackupPlaylistsData
import com.example.storage.BackupStorageAdapter
import com.example.storage.BackupVodProgressData
import com.example.storage.LocalSafetySnapshot
import com.example.storage.PlaylistLayoutStore
import com.example.storage.PlaylistPreferences
import com.example.storage.VodProgressStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRestoreTest {

    private class FakeBackupStorage : BackupStorageAdapter {
        var playlists = BackupPlaylistsData("", LoginSourceMode.M3U_URL, null)
        var favoritesAndLayouts = BackupFavoritesAndLayoutsData(emptySet(), ChannelMergeMode.OFF, emptyMap())
        var epg = BackupEpgData("", "")
        var playback = BackupPlaybackData(PlaybackSettings(), true, null)
        var appearance = BackupAppearanceData(AppearanceSettings(), AppLanguage.SYSTEM)
        var vod = BackupVodProgressData(emptyMap())

        var failOnWriteAppearance = false
        var savedSnapshot: LocalSafetySnapshot? = null

        override suspend fun readPlaylistsData(): BackupPlaylistsData = playlists
        override suspend fun writePlaylistsData(data: BackupPlaylistsData) { playlists = data }

        override suspend fun readFavoritesAndLayouts(): BackupFavoritesAndLayoutsData = favoritesAndLayouts
        override suspend fun writeFavoritesAndLayouts(data: BackupFavoritesAndLayoutsData) { favoritesAndLayouts = data }

        override suspend fun readEpgData(): BackupEpgData = epg
        override suspend fun writeEpgData(data: BackupEpgData) { epg = data }

        override fun readPlaybackData(): BackupPlaybackData = playback
        override fun writePlaybackData(data: BackupPlaybackData) { playback = data }

        override fun readAppearanceData(): BackupAppearanceData = appearance
        override fun writeAppearanceData(data: BackupAppearanceData) {
            if (failOnWriteAppearance) throw IllegalStateException("Simulated disk error")
            appearance = data
        }

        override fun readVodProgress(): BackupVodProgressData = vod
        override fun writeVodProgress(data: BackupVodProgressData) { vod = data }

        override suspend fun createSafetySnapshot(createdAtMs: Long): LocalSafetySnapshot {
            val rawPrefs = PlaylistPreferences.RawPlaylistPrefsSnapshot(
                encryptedLastPlaylistUrl = "enc:${playlists.lastPlaylistUrl}",
                lastSourceMode = playlists.lastSourceMode.storageValue,
                favoriteKeys = favoritesAndLayouts.favoriteKeys,
                encryptedManualEpgUrl = "enc:${epg.manualEpgUrl}",
                encryptedPlaylistEpgUrl = "enc:${epg.playlistEpgUrl}",
                channelMergeMode = favoritesAndLayouts.channelMergeMode.storageValue,
                favoriteOrderKeys = favoritesAndLayouts.favoriteOrderKeys,
            )
            return LocalSafetySnapshot(
                createdAtMs = createdAtMs,
                rawPlaylistPrefs = rawPrefs,
                xtreamEncryptedCt = playlists.xtreamCredentials?.let { "${it.serverUrl}|${it.username}|${it.password}" },
                xtreamEncryptedIv = playlists.xtreamCredentials?.let { "iv" },
                layoutsByPlaylistKey = favoritesAndLayouts.layoutsByPlaylistKey,
                playback = playback,
                appearance = appearance,
                vodProgressByAccountKey = vod.progressByAccountKey,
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
            if (restorePlaylistCreds) {
                val creds = snapshot.xtreamEncryptedCt?.split("|")?.let {
                    XtreamCredentials(it[0], it[1], it[2])
                }
                playlists = BackupPlaylistsData(
                    lastPlaylistUrl = snapshot.rawPlaylistPrefs.encryptedLastPlaylistUrl?.removePrefix("enc:").orEmpty(),
                    lastSourceMode = LoginSourceMode.fromStorage(snapshot.rawPlaylistPrefs.lastSourceMode),
                    xtreamCredentials = creds,
                )
            }
            if (restoreFavorites) {
                favoritesAndLayouts = BackupFavoritesAndLayoutsData(
                    favoriteKeys = snapshot.rawPlaylistPrefs.favoriteKeys,
                    channelMergeMode = ChannelMergeMode.fromStorage(snapshot.rawPlaylistPrefs.channelMergeMode),
                    layoutsByPlaylistKey = snapshot.layoutsByPlaylistKey,
                    favoriteOrderKeys = snapshot.rawPlaylistPrefs.favoriteOrderKeys,
                )
            }
            if (restoreEpg) {
                epg = BackupEpgData(
                    manualEpgUrl = snapshot.rawPlaylistPrefs.encryptedManualEpgUrl?.removePrefix("enc:").orEmpty(),
                    playlistEpgUrl = snapshot.rawPlaylistPrefs.encryptedPlaylistEpgUrl?.removePrefix("enc:").orEmpty(),
                )
            }
            if (restorePlayback) playback = snapshot.playback
            if (restoreAppearance) appearance = snapshot.appearance
            if (restoreVod) vod = BackupVodProgressData(snapshot.vodProgressByAccountKey)
        }

        override fun hasSavedSafetySnapshot(): Boolean = savedSnapshot != null
        override fun getSavedSafetySnapshotTimeMs(): Long? = savedSnapshot?.createdAtMs
        override fun persistSafetySnapshot(snapshot: LocalSafetySnapshot): Boolean {
            savedSnapshot = snapshot
            return true
        }
        override fun loadSavedSafetySnapshot(): LocalSafetySnapshot? = savedSnapshot
    }

    private val sampleHashA = "a".repeat(64)
    private val sampleHashB = "b".repeat(64)

    private fun populatedStorage(): FakeBackupStorage = FakeBackupStorage().apply {
        playlists = BackupPlaylistsData(
            lastPlaylistUrl = "https://example.invalid/secret.m3u?token=supersecret",
            lastSourceMode = LoginSourceMode.XTREAM,
            xtreamCredentials = XtreamCredentials("https://xtream.invalid", "alice", "hunter2pw"),
        )
        favoritesAndLayouts = BackupFavoritesAndLayoutsData(
            favoriteKeys = setOf("sha256:$sampleHashA"),
            channelMergeMode = ChannelMergeMode.AUTO_HIGHEST,
            layoutsByPlaylistKey = mapOf(sampleHashA to """{"custom_categories":["MySports"]}"""),
            favoriteOrderKeys = listOf("sha256:$sampleHashA"),
        )
        epg = BackupEpgData(
            manualEpgUrl = "https://epg.invalid/private.xml.gz",
            playlistEpgUrl = "https://epg.invalid/auto.xml",
        )
        playback = BackupPlaybackData(
            settings = PlaybackSettings(
                useMpv = true,
                bufferMode = BufferMode.HIGH,
                defaultResizeMode = VideoResizeMode.ZOOM,
                startOnLastChannel = true,
                preferredAudioLanguage = PreferredTrackLanguage.PERSIAN,
                preferredSubtitleLanguage = PreferredTrackLanguage.ENGLISH,
            ),
            livePreviewEnabled = false,
            lastChannelHash = sampleHashB,
        )
        appearance = BackupAppearanceData(
            settings = AppearanceSettings(
                accent = ThemeAccent.EMERALD,
                fontScale = FontScaleOption.LARGE,
                iconSize = IconSizeOption.LARGE,
                listDensity = ListDensityOption.COMPACT,
                showChannelLogos = false,
                showChannelNumbers = true,
                showClock = false,
                showGroupCounts = true,
                showInlineGuide = false,
            ),
            appLanguage = AppLanguage.PERSIAN,
        )
        vod = BackupVodProgressData(
            progressByAccountKey = mapOf(sampleHashB to """[{"content_id":"42","position_ms":12000}]"""),
        )
    }

    private fun managerFor(storage: FakeBackupStorage, versionCode: Int = 1): AppBackupManager =
        AppBackupManager(
            storage = storage,
            appId = "com.test.myiptv",
            appVersionName = "1.0",
            appVersionCode = versionCode,
            pbkdf2Iterations = 10_000, // fast for unit tests; production uses 120_000
            clock = { 1_700_000_000_000L },
        )

    @Test
    fun backupCrypto_roundTripWrongPasswordAndTamper() {
        val secret = "xtream-user:super-secret-password".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(secret, "pass1234".toCharArray(), iterations = 10_000)

        val ok = BackupCrypto.decrypt(encrypted, "pass1234".toCharArray())
        assertTrue(ok is BackupCrypto.DecryptResult.Success)
        assertArrayEquals(secret, (ok as BackupCrypto.DecryptResult.Success).plaintext)

        val wrong = BackupCrypto.decrypt(encrypted, "wrongpw!".toCharArray())
        assertTrue(wrong is BackupCrypto.DecryptResult.WrongPassword)

        // Flip a byte in the ciphertext payload
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        assertTrue(BackupCrypto.decrypt(tampered, "pass1234".toCharArray()) is BackupCrypto.DecryptResult.WrongPassword)

        // Truncated or bad magic
        assertTrue(BackupCrypto.decrypt(byteArrayOf(1, 2, 3), "pass1234".toCharArray()) is BackupCrypto.DecryptResult.CorruptedEnvelope)
    }

    @Test
    fun fullBackup_neverLeaksPlaintextSecretsAndRestoresCleanly() = runTest {
        val source = populatedStorage()
        val sourceManager = managerFor(source)
        val out = ByteArrayOutputStream()

        val created = sourceManager.createBackup(
            outputStream = out,
            password = "myStrongPassword".toCharArray(),
            selectedSections = BackupSection.entries.toSet(),
        )
        assertTrue(created is BackupCreateResult.Success)
        val zipBytes = out.toByteArray()

        // Ensure no plaintext URLs, usernames, or passwords exist in manifest or unencrypted entries.
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val data = zip.readBytes()
                if (entry.name != AppBackupManager.ENTRY_SECRETS) {
                    val text = String(data, Charsets.UTF_8)
                    assertFalse(text.contains("supersecret"))
                    assertFalse(text.contains("hunter2pw"))
                    assertFalse(text.contains("alice"))
                    assertFalse(text.contains("epg.invalid"))
                    assertFalse(text.contains("xtream.invalid"))
                }
                zip.closeEntry()
            }
        }

        val target = FakeBackupStorage()
        val targetManager = managerFor(target)

        // Inspect does not modify live storage
        val inspect = targetManager.inspectBackup(ByteArrayInputStream(zipBytes))
        assertTrue(inspect is BackupInspectResult.Success)
        val preview = (inspect as BackupInspectResult.Success).preview
        assertTrue(preview.isCompatibleFormat)
        assertTrue(preview.isSameAppId)
        assertTrue(preview.manifest.hasEncryptedSecrets)
        assertEquals(6, preview.manifest.sectionItemCounts.size)
        assertEquals("", target.playlists.lastPlaylistUrl)

        // Wrong password fails without modifying target
        val badPw = targetManager.restoreBackup(
            inputStream = ByteArrayInputStream(zipBytes),
            password = "badPassword".toCharArray(),
            selectedSections = BackupSection.entries.toSet(),
        )
        assertTrue(badPw is BackupRestoreResult.Failure)
        assertEquals(BackupErrorKind.WRONG_PASSWORD, (badPw as BackupRestoreResult.Failure).kind)
        assertEquals("", target.playlists.lastPlaylistUrl)

        // Correct password restores all 6 sections cleanly
        val restored = targetManager.restoreBackup(
            inputStream = ByteArrayInputStream(zipBytes),
            password = "myStrongPassword".toCharArray(),
            selectedSections = BackupSection.entries.toSet(),
        )
        assertTrue(restored is BackupRestoreResult.Success)
        val success = restored as BackupRestoreResult.Success
        assertTrue(success.safetyBackupCreated)
        assertTrue(success.languageChanged)
        assertEquals(source.playlists, target.playlists)
        assertEquals(source.favoritesAndLayouts, target.favoritesAndLayouts)
        assertEquals(source.epg, target.epg)
        assertEquals(source.playback, target.playback)
        assertEquals(source.appearance, target.appearance)
        assertEquals(source.vod, target.vod)

        // Safety backup restores previous empty state
        assertTrue(targetManager.hasSafetyBackup())
        val reverted = targetManager.restoreLastSafetyBackup()
        assertTrue(reverted is BackupRestoreResult.Success)
        assertEquals("", target.playlists.lastPlaylistUrl)
        assertEquals(AppLanguage.SYSTEM, target.appearance.appLanguage)
    }

    @Test
    fun selectiveRestore_updatesOnlySelectedSection() = runTest {
        val source = populatedStorage()
        val out = ByteArrayOutputStream()
        managerFor(source).createBackup(
            outputStream = out,
            password = "secretpw".toCharArray(),
            selectedSections = BackupSection.entries.toSet(),
        )
        val zipBytes = out.toByteArray()

        val target = FakeBackupStorage().apply {
            playlists = BackupPlaylistsData("https://keep.me/list.m3u", LoginSourceMode.M3U_URL, null)
        }
        val result = managerFor(target).restoreBackup(
            inputStream = ByteArrayInputStream(zipBytes),
            password = null, // Not needed when only non-secret section is selected!
            selectedSections = setOf(BackupSection.APPEARANCE_AND_LANGUAGE),
        )
        assertTrue(result is BackupRestoreResult.Success)
        assertEquals(source.appearance, target.appearance)
        assertEquals("https://keep.me/list.m3u", target.playlists.lastPlaylistUrl)
        assertEquals(PlaybackSettings(), target.playback.settings)
    }

    @Test
    fun corruptedZip_zipSlip_andChecksumMismatch_areRejected() = runTest {
        val target = populatedStorage()
        val manager = managerFor(target)

        // Corrupted / non-zip bytes
        val badZip = manager.inspectBackup(ByteArrayInputStream(byteArrayOf(0, 1, 2, 3)))
        assertTrue(badZip is BackupInspectResult.Failure)
        assertEquals(BackupErrorKind.INVALID_ZIP, (badZip as BackupInspectResult.Failure).kind)

        // Zip Slip attempt
        val slipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zip ->
                zip.putNextEntry(ZipEntry("../evil.json"))
                zip.write("{}".toByteArray())
                zip.closeEntry()
            }
        }.toByteArray()
        val slip = manager.inspectBackup(ByteArrayInputStream(slipBytes))
        assertTrue(slip is BackupInspectResult.Failure)
        assertEquals(BackupErrorKind.UNSAFE_ENTRY, (slip as BackupInspectResult.Failure).kind)

        // Tampered non-secret entry fails checksum
        val validOut = ByteArrayOutputStream()
        manager.createBackup(validOut, null, setOf(BackupSection.PLAYBACK_SETTINGS))
        val tamperedZip = ByteArrayOutputStream()
        ZipInputStream(ByteArrayInputStream(validOut.toByteArray())).use { zin ->
            ZipOutputStream(tamperedZip).use { zout ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    val data = zin.readBytes()
                    zout.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == AppBackupManager.ENTRY_PLAYBACK) {
                        zout.write(String(data).replace("false", "true").toByteArray())
                    } else {
                        zout.write(data)
                    }
                    zout.closeEntry()
                    zin.closeEntry()
                }
            }
        }
        val checksumFail = manager.restoreBackup(
            ByteArrayInputStream(tamperedZip.toByteArray()),
            null,
            setOf(BackupSection.PLAYBACK_SETTINGS),
        )
        assertTrue(checksumFail is BackupRestoreResult.Failure)
        assertEquals(BackupErrorKind.CHECKSUM_MISMATCH, (checksumFail as BackupRestoreResult.Failure).kind)
    }

    @Test
    fun midRestoreFailure_rollsBackPreviouslyWrittenSections() = runTest {
        val source = populatedStorage()
        val out = ByteArrayOutputStream()
        managerFor(source).createBackup(out, "pass1234".toCharArray(), BackupSection.entries.toSet())

        val target = FakeBackupStorage().apply {
            playlists = BackupPlaylistsData("https://original.example/list.m3u", LoginSourceMode.M3U_URL, null)
            failOnWriteAppearance = true
        }
        val result = managerFor(target).restoreBackup(
            inputStream = ByteArrayInputStream(out.toByteArray()),
            password = "pass1234".toCharArray(),
            selectedSections = setOf(BackupSection.PLAYLISTS_CREDENTIALS, BackupSection.APPEARANCE_AND_LANGUAGE),
        )
        assertTrue(result is BackupRestoreResult.Failure)
        val failure = result as BackupRestoreResult.Failure
        assertEquals(BackupErrorKind.IO_ERROR, failure.kind)
        assertTrue(failure.rolledBack)
        assertEquals("https://original.example/list.m3u", target.playlists.lastPlaylistUrl)
    }

    @Test
    fun rawLayoutAndVodStores_roundTripAndRejectInvalidKeys() {
        val layoutDir = Files.createTempDirectory("layout_test").toFile()
        val vodDir = Files.createTempDirectory("vod_test").toFile()
        try {
            val layoutStore = PlaylistLayoutStore(layoutDir)
            assertTrue(layoutStore.writeRaw(sampleHashA, """{"custom_categories":["Favs"]}"""))
            assertFalse(layoutStore.writeRaw("../traversal", """{}"""))
            assertFalse(layoutStore.writeRaw(sampleHashB, "not-json"))
            assertEquals(setOf(sampleHashA), layoutStore.listAllRaw().keys)
            layoutStore.clearAll()
            assertTrue(layoutStore.listAllRaw().isEmpty())

            val vodStore = VodProgressStore(vodDir)
            assertTrue(vodStore.writeRaw(sampleHashB, """[{"content_id":"99","position_ms":5000}]"""))
            assertFalse(vodStore.writeRaw("invalid-key", """[]"""))
            assertFalse(vodStore.writeRaw(sampleHashA, """{"not":"array"}"""))
            assertEquals(setOf(sampleHashB), vodStore.listAllRaw().keys)
            vodStore.clearAll()
            assertTrue(vodStore.listAllRaw().isEmpty())
        } finally {
            layoutDir.deleteRecursively()
            vodDir.deleteRecursively()
        }
    }
}
