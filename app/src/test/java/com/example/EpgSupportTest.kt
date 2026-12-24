package com.example

import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.StreamType
import com.example.model.XtreamCredentials
import com.example.network.EpgLoadResult
import com.example.network.EpgRepository
import com.example.network.XtreamApiClient
import com.example.parser.M3uParser
import com.example.parser.XmltvParser
import com.example.storage.EpgCacheStore
import kotlinx.coroutines.test.runTest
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpgSupportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun formatXmltvUtc(epochMs: Long): String {
        val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
        return formatter.format(Instant.ofEpochMilli(epochMs)) + " +0000"
    }

    @Test
    fun `m3u parser extracts url-tvg and tvg-id and tvg-name`() {
        val m3u = """
            #EXTM3U url-tvg="https://epg.example.com/guide.xml.gz,https://backup.example.com/e.xml"
            #EXTINF:-1 tvg-id="bbc1.uk" tvg-name="BBC One" group-title="UK",BBC One HD
            https://stream.example.com/bbc1.m3u8
            #EXTINF:-1 tvg-id="ir1" group-title="Persian",شبکه یک
            https://stream.example.com/ir1.m3u8
        """.trimIndent()

        val parsed = M3uParser.parsePlaylist(m3u)
        assertEquals("https://epg.example.com/guide.xml.gz", parsed.epgUrl)
        assertEquals(2, parsed.channels.size)
        assertEquals("bbc1.uk", parsed.channels[0].tvgId)
        assertEquals("BBC One", parsed.channels[0].tvgName)
        assertEquals("ir1", parsed.channels[1].tvgId)
    }

    @Test
    fun `m3u parser rejects javascript url-tvg`() {
        val m3u = """
            #EXTM3U x-tvg-url="javascript:alert(1)"
            #EXTINF:-1,Test
            https://stream.example.com/test.m3u8
        """.trimIndent()

        val parsed = M3uParser.parsePlaylist(m3u)
        assertNull(parsed.epgUrl)
    }

    @Test
    fun `xtream builds safe xmltv url and parses epg_channel_id`() {
        val client = XtreamApiClient()
        val creds = XtreamCredentials(
            serverUrl = "https://panel.example.com:8080",
            username = "user name",
            password = "p&ss=1",
        )
        val xmltvUrl = client.buildXmltvUrl(creds)
        assertNotNull(xmltvUrl)
        assertTrue(xmltvUrl!!.startsWith("https://panel.example.com:8080/xmltv.php?"))
        assertTrue(xmltvUrl.contains("username=user%20name"))
        assertTrue(xmltvUrl.contains("password=p%26ss%3D1"))
    }

    @Test
    fun `xmltv timestamp parser handles offsets and utc`() {
        val utcMs = XmltvParser.parseXmltvTimestamp("20261224120000 +0000")
        val zMs = XmltvParser.parseXmltvTimestamp("20261224120000 Z")
        val tehranMs = XmltvParser.parseXmltvTimestamp("20261224153000 +0330")
        val shortMs = XmltvParser.parseXmltvTimestamp("202612241200 +0000")
        val noTzMs = XmltvParser.parseXmltvTimestamp("20261224120000")

        assertNotNull(utcMs)
        assertEquals(utcMs, zMs)
        assertEquals(utcMs, tehranMs)
        assertEquals(utcMs, shortMs)
        assertEquals(utcMs, noTzMs)
        assertNull(XmltvParser.parseXmltvTimestamp("not-a-date"))
    }

    @Test
    fun `xmltv stream parser filters 24h window and prefers tvg-id over name`() {
        val nowMs = 1_800_000_000_000L
        val hour = 3_600_000L

        val channels = listOf(
            Channel("c1", "News TV", "https://s/1.m3u8", null, "News", StreamType.HLS, tvgId = "news.id"),
            Channel("c2", "شبکه خبر", "https://s/2.m3u8", null, "Persian", StreamType.HLS, tvgId = null),
        )

        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE tv SYSTEM "xmltv.dtd">
            <tv>
              <channel id="news.id"><display-name>Other Name</display-name></channel>
              <channel id="wrong.id"><display-name>News TV</display-name></channel>
              <channel id="khabar.ir"><display-name>شبكه‌خبر</display-name></channel>
              <programme start="${formatXmltvUtc(nowMs - 3 * hour)}" stop="${formatXmltvUtc(nowMs - 2 * hour)}" channel="news.id">
                <title>Past Show</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs - hour / 2)}" stop="${formatXmltvUtc(nowMs + hour / 2)}" channel="news.id">
                <title>Current News</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs + hour / 2)}" stop="${formatXmltvUtc(nowMs + hour)}" channel="news.id">
                <title>Next News</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs + 25 * hour)}" stop="${formatXmltvUtc(nowMs + 26 * hour)}" channel="news.id">
                <title>Too Far Future</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs - hour / 2)}" stop="${formatXmltvUtc(nowMs + hour / 2)}" channel="wrong.id">
                <title>Should Be Ignored For c1</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs - 10 * 60_000L)}" stop="${formatXmltvUtc(nowMs + 50 * 60_000L)}" channel="khabar.ir">
                <title>اخبار زنده</title>
              </programme>
              <programme start="${formatXmltvUtc(nowMs)}" stop="${formatXmltvUtc(nowMs + hour)}" channel="unmatched.ch">
                <title>Ignored Unmatched</title>
              </programme>
            </tv>
        """.trimIndent()

        val result = XmltvParser.parseStream(xml.byteInputStream(Charsets.UTF_8), channels, nowMs = nowMs)

        val c1Progs = result.programmesByChannelId["c1"].orEmpty()
        assertEquals(2, c1Progs.size)
        assertEquals("Current News", c1Progs[0].title)
        assertEquals("Next News", c1Progs[1].title)

        val nowNext = EpgNowNext.compute(c1Progs, nowMs)
        assertNotNull(nowNext)
        assertEquals("Current News", nowNext!!.current?.title)
        assertEquals("Next News", nowNext.next?.title)
        assertEquals(0.5f, nowNext.progress, 0.01f)

        val c2Progs = result.programmesByChannelId["c2"].orEmpty()
        assertEquals(1, c2Progs.size)
        assertEquals("اخبار زنده", c2Progs[0].title)
    }

    @Test
    fun `epg cache stores hashed source url and preserves escaped titles`() {
        val dir = tempFolder.newFolder("epg_cache_test")
        val store = EpgCacheStore(dir)
        val secretUrl = "https://epg.example.com/xmltv.php?username=alice&password=secretPassword123"
        val nowMs = System.currentTimeMillis()
        val data = mapOf(
            "c1" to listOf(
                EpgProgramme("Show\tWith\nSpecial\\Chars", nowMs - 60_000L, nowMs + 600_000L)
            )
        )

        assertTrue(store.write(secretUrl, data, fetchedAtMs = nowMs))
        val cacheFile = File(dir, "epg_guide_v1.cache")
        val rawContents = cacheFile.readText(Charsets.UTF_8)
        assertFalse(rawContents.contains("secretPassword123"))
        assertFalse(rawContents.contains("alice"))

        val loaded = store.read(secretUrl, setOf("c1"), nowMs = nowMs)
        assertNotNull(loaded)
        assertEquals("Show\tWith\nSpecial\\Chars", loaded!!.programmesByChannelId["c1"]?.first()?.title)

        // Different source URL must not reuse cached entries
        assertNull(store.read("https://other.example.com/epg.xml", setOf("c1"), nowMs = nowMs))
    }

    @Test
    fun `epg repository streams gzipped xmltv and caches locally`() = runTest {
        val nowMs = System.currentTimeMillis()
        val xml = """
            <tv>
              <programme start="${formatXmltvUtc(nowMs - 60_000L)}" stop="${formatXmltvUtc(nowMs + 3_600_000L)}" channel="ch1">
                <title>Gzipped Show</title>
              </programme>
            </tv>
        """.trimIndent()
        val gzBytes = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
            bos.toByteArray()
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(gzBytes.toResponseBody("application/octet-stream".toMediaType()))
                    .build()
            }
            .build()

        val cacheStore = EpgCacheStore(tempFolder.newFolder("epg_repo_test"))
        val repo = EpgRepository(cacheStore = cacheStore, httpClient = fakeClient)
        val channels = listOf(Channel("c1", "One", "https://s/1.m3u8", null, "All", StreamType.HLS, tvgId = "ch1"))

        val firstLoad = repo.loadEpg("https://epg.example.com/guide.xml.gz", channels)
        assertTrue(firstLoad is EpgLoadResult.Success)
        firstLoad as EpgLoadResult.Success
        assertFalse(firstLoad.fromCache)
        assertEquals("Gzipped Show", firstLoad.programmesByChannelId["c1"]?.first()?.title)

        val secondLoad = repo.loadEpg("https://epg.example.com/guide.xml.gz", channels, forceRefresh = false)
        assertTrue(secondLoad is EpgLoadResult.Success)
        assertTrue((secondLoad as EpgLoadResult.Success).fromCache)
    }
}
