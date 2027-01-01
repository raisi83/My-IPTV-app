package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.Channel
import com.example.model.EpgSourceKind
import com.example.model.EpgSourceStatus
import com.example.model.EpgSourceStatusKind
import com.example.model.EpgUiState
import com.example.model.EpgUrlList
import com.example.model.StreamType
import com.example.network.EpgRepository
import com.example.storage.EpgCacheStore
import com.example.ui.playlist.EpgSettingsDialog
import com.example.ui.theme.MyIptvTheme
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiEpgTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private fun formatXmltvUtc(epochMs: Long): String {
        val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
        return formatter.format(Instant.ofEpochMilli(epochMs)) + " +0000"
    }

    private fun xmlFor(nowMs: Long, vararg entries: Pair<String, String>): String {
        val start = formatXmltvUtc(nowMs - 60_000L)
        val stop = formatXmltvUtc(nowMs + 3_600_000L)
        return buildString {
            append("<tv>")
            for ((chId, title) in entries) {
                append("""<programme start="$start" stop="$stop" channel="$chId"><title>$title</title></programme>""")
            }
            append("</tv>")
        }
    }

    @Test
    fun urlListHelpers_parseDedupeCapAndMaskSecrets() {
        val parsed = EpgUrlList.splitCandidates(
            "https://a.example/1.xml, https://b.example/2.xml\nhttps://a.example/1.xml;https://c.example/3.xml",
        )
        assertEquals(4, parsed.size)

        val normalized = EpgUrlList.normalize(parsed)
        assertEquals(
            listOf("https://a.example/1.xml", "https://b.example/2.xml", "https://c.example/3.xml"),
            normalized,
        )

        val overLimit = (1..12).map { "https://epg.example/$it.xml" }
        assertEquals(EpgUrlList.MAX_MANUAL_URLS, EpgUrlList.normalize(overLimit).size)

        val encoded = EpgUrlList.encode(normalized)
        assertEquals(normalized, EpgUrlList.decode(encoded))

        val masked = EpgUrlList.formatDisplayLabel("https://epg.example.com/xmltv.php?username=bob&password=secret")
        assertTrue(masked.startsWith("epg.example.com/xmltv.php"))
        assertFalse(masked.contains("secret"))
        assertFalse(masked.contains("bob"))
    }

    @Test
    fun loadMultipleEpg_isSequential_fillsMissingChannels_andReusesPerUrlCache() = runTest {
        val nowMs = System.currentTimeMillis()
        val url1 = "https://one.example.com/epg.xml"
        val url2 = "https://two.example.com/epg.xml"
        val xml1 = xmlFor(nowMs, "ch1" to "From Source 1")
        val xml2 = xmlFor(nowMs, "ch1" to "Should Not Override", "ch2" to "From Source 2")

        val activeRequests = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val hitsByUrl = HashMap<String, Int>()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val active = activeRequests.incrementAndGet()
                maxConcurrent.accumulateAndGet(active, ::maxOf)
                try {
                    val reqUrl = chain.request().url.toString()
                    synchronized(hitsByUrl) { hitsByUrl[reqUrl] = (hitsByUrl[reqUrl] ?: 0) + 1 }
                    val body = when (reqUrl) {
                        url1 -> xml1
                        url2 -> xml2
                        else -> ""
                    }
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/xml".toMediaType()))
                        .build()
                } finally {
                    activeRequests.decrementAndGet()
                }
            }
            .build()

        val cacheStore = EpgCacheStore(tempFolder.newFolder("multi_epg_cache"))
        val repo = EpgRepository(cacheStore = cacheStore, httpClient = client)
        val channels = listOf(
            Channel("c1", "One", "https://s/1.m3u8", null, "All", StreamType.HLS, tvgId = "ch1"),
            Channel("c2", "Two", "https://s/2.m3u8", null, "All", StreamType.HLS, tvgId = "ch2"),
        )

        val progressMatchedCounts = mutableListOf<Int>()
        val result = repo.loadMultipleEpg(
            epgUrls = listOf(url1, url2),
            channels = channels,
            onProgress = { progress ->
                if (progress.mergedProgrammes != null) {
                    progressMatchedCounts.add(progress.matchedChannels)
                }
            },
        )

        assertEquals("Sources must run sequentially to avoid RAM spikes", 1, maxConcurrent.get())
        assertEquals(listOf(1, 2), progressMatchedCounts)
        assertEquals("From Source 1", result.programmesByChannelId["c1"]?.first()?.title)
        assertEquals("From Source 2", result.programmesByChannelId["c2"]?.first()?.title)
        assertEquals(2, result.activeSourceCount)
        assertEquals(0, result.failedSourceCount)
        assertFalse(result.allFromCache)
        assertEquals(1, hitsByUrl[url1])
        assertEquals(1, hitsByUrl[url2])

        // Removing source 1 and reloading must read source 2 from per-URL cache without re-downloading.
        val afterRemove = repo.loadMultipleEpg(epgUrls = listOf(url2), channels = channels)
        assertTrue(afterRemove.allFromCache)
        assertEquals(1, hitsByUrl[url2])
        assertEquals("Should Not Override", afterRemove.programmesByChannelId["c1"]?.first()?.title)
        assertEquals("From Source 2", afterRemove.programmesByChannelId["c2"]?.first()?.title)
    }

    @Test
    fun loadMultipleEpg_skipsRemainingSourcesWhenAllChannelsMatched_andContinuesPastFailure() = runTest {
        val nowMs = System.currentTimeMillis()
        val brokenUrl = "https://broken.example.com/epg.xml"
        val goodUrl = "https://good.example.com/epg.xml"
        val unusedUrl = "https://unused.example.com/epg.xml"
        val xmlGood = xmlFor(nowMs, "ch1" to "Good Show")

        val requested = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val reqUrl = chain.request().url.toString()
                synchronized(requested) { requested.add(reqUrl) }
                when (reqUrl) {
                    brokenUrl -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Server Error")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                    goodUrl -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(xmlGood.toResponseBody("application/xml".toMediaType()))
                        .build()
                    else -> error("Should have skipped unused source: $reqUrl")
                }
            }
            .build()

        val repo = EpgRepository(cacheStore = EpgCacheStore(tempFolder.newFolder("multi_epg_skip")), httpClient = client)
        val channels = listOf(Channel("c1", "One", "https://s/1.m3u8", null, "All", StreamType.HLS, tvgId = "ch1"))

        val result = repo.loadMultipleEpg(epgUrls = listOf(brokenUrl, goodUrl, unusedUrl), channels = channels)
        assertEquals(listOf(brokenUrl, goodUrl), requested)
        assertEquals(1, result.activeSourceCount)
        assertEquals(1, result.failedSourceCount)
        assertEquals(EpgSourceStatusKind.ERROR, result.sourceStatuses[0].kind)
        assertEquals(EpgSourceStatusKind.LOADED, result.sourceStatuses[1].kind)
        assertEquals(EpgSourceStatusKind.SKIPPED, result.sourceStatuses[2].kind)
        assertEquals("Good Show", result.programmesByChannelId["c1"]?.first()?.title)
    }

    @Test
    fun epgSettingsDialog_rendersMultipleSavedLinks_andInvokesRemoveCallback() {
        val urls = listOf(
            "https://one.example.com/guide.xml.gz",
            "https://two.example.com/guide.xml",
        )
        var removed: String? = null

        composeRule.setContent {
            MyIptvTheme {
                EpgSettingsDialog(
                    isTvLayout = true,
                    epgSourceKind = EpgSourceKind.MANUAL,
                    epgState = EpgUiState.Loaded(channelCount = 20, programmeCount = 120, updatedAtMs = 1L, fromCache = true, activeSourceCount = 2),
                    manualEpgUrl = urls.first(),
                    manualEpgUrls = urls,
                    manualEpgUrlInput = "",
                    onManualEpgUrlInputChange = {},
                    onClearManualEpgUrlInput = {},
                    onPasteManualEpgUrl = {},
                    onSaveAndLoad = {},
                    onClearSavedManual = {},
                    onRemoveManualEpgUrl = { removed = it },
                    onRefresh = {},
                    onDismiss = {},
                    sourceStatuses = listOf(
                        EpgSourceStatus(urls[0], EpgSourceStatusKind.LOADED, channelCount = 12, fromCache = true),
                        EpgSourceStatus(urls[1], EpgSourceStatusKind.LOADED, channelCount = 8, fromCache = true),
                    ),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("epg_saved_url_row_0").assertIsDisplayed()
        composeRule.onNodeWithTag("epg_saved_url_row_1").assertIsDisplayed()
        composeRule.onNodeWithTag("epg_remove_url_1").performClick()
        composeRule.waitForIdle()
        assertEquals(urls[1], removed)
    }
}
