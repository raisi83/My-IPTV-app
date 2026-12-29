package com.example

import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.model.StreamType
import com.example.player.FailoverDecision
import com.example.player.FailoverReason
import com.example.player.MultiSourceFailoverManager
import com.example.player.MpvStatus
import com.example.player.PlaybackHealthSample
import com.example.player.StreamHealthProbe
import com.example.storage.ChannelSourceStore
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiSourcePlaybackTest {

    private fun testChannel(id: String = "ch1", url: String = "https://primary.example.com/live/ch1.m3u8?token=secret123") =
        Channel(
            id = id,
            name = "Channel $id",
            streamUrl = url,
            logoUrl = null,
            groupTitle = "News",
            streamType = StreamType.HLS,
        )

    private fun fakeEncrypt(plain: String): String =
        "enc:" + Base64.getEncoder().encodeToString(plain.reversed().toByteArray(Charsets.UTF_8))

    private fun fakeDecrypt(stored: String): String =
        if (stored.startsWith("enc:")) {
            String(Base64.getDecoder().decode(stored.removePrefix("enc:")), Charsets.UTF_8).reversed()
        } else {
            stored
        }

    @Test
    fun priorityOrderingAndLastSuccessfulPromotion() {
        val primary = StreamSourceEntry("p", "https://p.example/1.m3u8", priority = StreamSourcePriority.PRIMARY, isPlaylistDefault = true)
        val backup = StreamSourceEntry("b", "https://b.example/1.m3u8", priority = StreamSourcePriority.BACKUP)
        val emergency = StreamSourceEntry("e", "https://e.example/1.m3u8", priority = StreamSourcePriority.EMERGENCY)

        val defaultOrder = StreamSourceDefaults.buildPlaybackOrder(
            listOf(emergency, backup, primary),
            lastSuccessfulSourceId = null,
        )
        assertEquals(listOf("p", "b", "e"), defaultOrder.map { it.id })

        val promoted = StreamSourceDefaults.buildPlaybackOrder(
            listOf(emergency, backup, primary),
            lastSuccessfulSourceId = "e",
        )
        assertEquals(listOf("e", "p", "b"), promoted.map { it.id })
    }

    @Test
    fun urlMaskingHidesCredentialsAndQuerySecrets() {
        val masked = StreamSourceDefaults.maskUrlForDisplay("https://cdn.example.com:8443/live/stream.m3u8?username=alice&password=secret")
        assertFalse(masked.contains("alice"))
        assertFalse(masked.contains("secret"))
        assertTrue(masked.contains("cdn.example.com:8443"))
        assertEquals("cdn.example.com:8443", StreamSourceDefaults.hostForLog("https://cdn.example.com:8443/secret/path?pass=123"))
    }

    @Test
    fun channelSourceStorePersistsPerChannelEncryptedWithoutPlaintext() {
        val dir = Files.createTempDirectory("src_store_test").toFile()
        try {
            var clock = 1_000L
            val store = ChannelSourceStore(
                baseDir = dir,
                encryptUrl = ::fakeEncrypt,
                decryptUrl = ::fakeDecrypt,
                clockMs = { clock },
            )
            val ch1 = testChannel("1", "https://main1.example.com/a.m3u8?pass=topsecret")
            val ch2 = testChannel("2", "https://main2.example.com/b.m3u8")

            val added = store.addSource(ch1, "https://backup1.example.com/a.m3u8?token=abc", "Backup A", StreamSourcePriority.BACKUP, "720p")
            assertTrue(added.isSuccess)
            // Duplicate rejected
            assertTrue(store.addSource(ch1, "https://backup1.example.com/a.m3u8?token=abc").isFailure)
            // Invalid URL rejected
            assertTrue(store.addSource(ch1, "ftp://invalid.example.com/a.m3u8").isFailure)

            val backupId = added.getOrThrow().customSources.single().id
            store.recordFailure(ch1, StreamSourceDefaults.PLAYLIST_DEFAULT_ID, StreamSourceHealth.ERROR, errorCode = 502)
            clock = 5_000L
            store.recordSuccess(ch1, backupId, latencyMs = 340L, detectedQuality = "1080p")

            // Verify raw disk file contains NO plaintext URLs or secrets
            val files = dir.listFiles()?.filter { it.name.endsWith(".json") }.orEmpty()
            assertEquals(1, files.size)
            val rawJson = files.single().readText(Charsets.UTF_8)
            assertFalse(rawJson.contains("topsecret"))
            assertFalse(rawJson.contains("backup1.example.com"))
            assertTrue(rawJson.contains("enc:"))

            // Reload fresh store instance: ch1 preserved, ch2 independent
            val reloaded = ChannelSourceStore(dir, ::fakeEncrypt, ::fakeDecrypt)
            val cfg1 = reloaded.load(ch1)
            assertEquals(backupId, cfg1.lastSuccessfulSourceId)
            assertEquals(1, cfg1.customSources.size)
            assertEquals("1080p", cfg1.statsBySourceId[backupId]?.detectedQuality)
            assertEquals(340L, cfg1.statsBySourceId[backupId]?.lastLatencyMs)
            assertEquals(1, cfg1.statsBySourceId[StreamSourceDefaults.PLAYLIST_DEFAULT_ID]?.failureCount)

            val cfg2 = reloaded.load(ch2)
            assertTrue(cfg2.customSources.isEmpty())
            assertNull(cfg2.lastSuccessfulSourceId)
            assertEquals(1, reloaded.listConfiguredMultiSourceChannels().size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun streamHealthProbeDetectsHlsQualityOfflineAndHttpError() = runBlocking {
        var fakeElapsed = 100L
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.contains("hls-ok") -> {
                        fakeElapsed += 250L
                        val m3u8 = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080\n1080.m3u8\n"
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(m3u8.toResponseBody("application/vnd.apple.mpegurl".toMediaType()))
                            .build()
                    }
                    url.contains("slow-ok") -> {
                        fakeElapsed += 2_600L
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial")
                            .body("".toResponseBody("video/mp2t".toMediaType()))
                            .build()
                    }
                    url.contains("gone") -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("".toResponseBody())
                        .build()
                    else -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(401)
                        .message("Unauthorized")
                        .body("".toResponseBody())
                        .build()
                }
            }
            .build()

        val probe = StreamHealthProbe(client = client, elapsedClockMs = { fakeElapsed }, wallClockMs = { 999L })
        val sources = listOf(
            StreamSourceEntry("s1", "https://example.com/hls-ok.m3u8"),
            StreamSourceEntry("s2", "https://example.com/slow-ok.ts"),
            StreamSourceEntry("s3", "https://example.com/gone.m3u8"),
            StreamSourceEntry("s4", "https://example.com/auth.m3u8"),
        )
        val results = probe.probeAll(sources, maxConcurrency = 1)
        assertEquals(StreamSourceHealth.ONLINE, results["s1"]?.status)
        assertEquals("1080p", results["s1"]?.detectedQuality)
        assertEquals(StreamSourceHealth.SLOW, results["s2"]?.status)
        assertEquals(StreamSourceHealth.OFFLINE, results["s3"]?.status)
        assertEquals(404, results["s3"]?.httpStatusCode)
        assertEquals(StreamSourceHealth.ERROR, results["s4"]?.status)
        assertEquals(401, results["s4"]?.httpStatusCode)
    }

    @Test
    fun failoverManagerIgnoresBriefBufferingButSwitchesOnAbnormalBuffering() {
        val sources = listOf(
            StreamSourceEntry("p", "https://p.example/1.m3u8", priority = StreamSourcePriority.PRIMARY),
            StreamSourceEntry("b", "https://b.example/1.m3u8", priority = StreamSourcePriority.BACKUP),
        )
        val manager = MultiSourceFailoverManager(sources, bufferMode = BufferMode.NORMAL)
        manager.startCycle("p", 0L)

        // Start playing smoothly
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 1_000L, false, 1920, 1080, 1_000L)))
        // Brief buffering for 4 seconds must NOT switch
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 1_000L, true, 1920, 1080, 2_000L)))
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 1_000L, true, 1920, 1080, 6_000L)))
        // Recovers -> timer resets
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 3_000L, false, 1920, 1080, 7_000L)))

        // Abnormal prolonged buffering >= 12s: first emits RetrySame (1 bounded retry), then switches to backup!
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 3_000L, true, 1920, 1080, 10_000L)))
        val retry = manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 3_000L, true, 1920, 1080, 22_500L))
        assertTrue(retry is FailoverDecision.RetrySame)

        // Still buffering abnormally after retry -> switches to Backup
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 3_000L, true, 1920, 1080, 23_000L)))
        val switched = manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 3_000L, true, 1920, 1080, 35_500L))
        assertTrue(switched is FailoverDecision.SwitchTo)
        assertEquals("b", (switched as FailoverDecision.SwitchTo).toSource.id)
        assertEquals(FailoverReason.ABNORMAL_BUFFERING, switched.reason)
    }

    @Test
    fun failoverManagerDetectsFrameFreezeAndPreventsInfiniteLoop() {
        val sources = listOf(
            StreamSourceEntry("p", "https://p.example/1.m3u8", priority = StreamSourcePriority.PRIMARY),
            StreamSourceEntry("b", "https://b.example/1.m3u8", priority = StreamSourcePriority.BACKUP),
        )
        val manager = MultiSourceFailoverManager(sources, bufferMode = BufferMode.NORMAL)
        manager.startCycle("p", 0L)

        // Frozen frame: PLAYING, not paused, not buffering, time-pos stuck at 5000ms for >= 10s
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 5_000L, false, 1280, 720, 1_000L)))
        // While user is paused, freeze must NOT trigger
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, true, 5_000L, false, 1280, 720, 20_000L)))

        // Resume and freeze for 10s -> RetrySame, then hard ERROR -> SwitchTo backup -> ERROR -> Exhausted!
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 5_000L, false, 1280, 720, 21_000L)))
        val retry = manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 5_000L, false, 1280, 720, 31_500L))
        assertTrue(retry is FailoverDecision.RetrySame)

        val toBackup = manager.evaluate(PlaybackHealthSample(MpvStatus.ERROR, false, 5_000L, false, 0, 0, 32_000L))
        assertTrue(toBackup is FailoverDecision.SwitchTo)
        assertEquals("b", (toBackup as FailoverDecision.SwitchTo).toSource.id)

        val exhausted = manager.evaluate(PlaybackHealthSample(MpvStatus.ERROR, false, 0L, false, 0, 0, 33_000L))
        assertTrue(exhausted is FailoverDecision.Exhausted)
        assertTrue(manager.exhausted)
        // Further errors must remain None (no infinite retry loop!)
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.ERROR, false, 0L, false, 0, 0, 35_000L)))
    }

    @Test
    fun failoverManagerEmitsMarkStableAfterContinuousPlayback() {
        val sources = listOf(StreamSourceEntry("p", "https://p.example/1.m3u8", priority = StreamSourcePriority.PRIMARY))
        val manager = MultiSourceFailoverManager(sources)
        manager.startCycle("p", 0L)

        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 1_000L, false, 1920, 1080, 800L)))
        val stable = manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 16_000L, false, 1920, 1080, 16_000L))
        assertTrue(stable is FailoverDecision.MarkStable)
        val mark = stable as FailoverDecision.MarkStable
        assertEquals("1080p", mark.detectedQuality)
        assertNotNull(mark.connectLatencyMs)
        assertEquals(800L, mark.connectLatencyMs)
        // Emitted only once per activation
        assertEquals(FailoverDecision.None, manager.evaluate(PlaybackHealthSample(MpvStatus.PLAYING, false, 32_000L, false, 1920, 1080, 32_000L)))
    }
}
