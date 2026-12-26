package com.example

import com.example.model.StreamType
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.network.XtreamApiClient
import com.example.network.XtreamApiClient.AuthParseResult
import com.example.parser.M3uParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class XtreamApiClientTest {

    private val client = XtreamApiClient()

    @Test
    fun `credentials toString redacts all sensitive fields`() {
        val creds = XtreamCredentials(
            serverUrl = "https://secret.example.com:8080",
            username = "alice_user",
            password = "super_secret_password",
        )
        val rendered = creds.toString()
        assertFalse(rendered.contains("secret.example.com"))
        assertFalse(rendered.contains("alice_user"))
        assertFalse(rendered.contains("super_secret_password"))
    }

    @Test
    fun `parseAuthResponse authorizes active account and prefers m3u8`() {
        val body = """
            {
              "user_info": {
                "auth": 1,
                "status": "Active",
                "exp_date": "2000000000",
                "allowed_output_formats": ["ts", "m3u8"]
              }
            }
        """.trimIndent()
        val result = client.parseAuthResponse(body, nowSeconds = 1700000000L)
        assertEquals(AuthParseResult.Authorized("m3u8"), result)
    }

    @Test
    fun `parseAuthResponse selects ts when only ts allowed`() {
        val body = """
            {
              "user_info": {
                "auth": "1",
                "status": "Active",
                "exp_date": null,
                "allowed_output_formats": ["ts"]
              }
            }
        """.trimIndent()
        val result = client.parseAuthResponse(body, nowSeconds = 1700000000L)
        assertEquals(AuthParseResult.Authorized("ts"), result)
    }

    @Test
    fun `parseAuthResponse allows zero exp_date as unlimited`() {
        val body = """
            {
              "user_info": {
                "auth": 1,
                "status": "Active",
                "exp_date": "0"
              }
            }
        """.trimIndent()
        val result = client.parseAuthResponse(body, nowSeconds = 1700000000L)
        assertEquals(AuthParseResult.Authorized("m3u8"), result)
    }

    @Test
    fun `parseAuthResponse detects wrong credentials`() {
        val zeroAuth = """{"user_info":{"auth":0,"status":"Active"}}"""
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.WRONG_CREDENTIALS),
            client.parseAuthResponse(zeroAuth),
        )
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.WRONG_CREDENTIALS),
            client.parseAuthResponse("{}"),
        )
    }

    @Test
    fun `parseAuthResponse detects expired and disabled accounts`() {
        val expiredStatus = """{"user_info":{"auth":1,"status":"Expired"}}"""
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.EXPIRED_ACCOUNT),
            client.parseAuthResponse(expiredStatus),
        )

        val disabledStatus = """{"user_info":{"auth":1,"status":"Disabled"}}"""
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.EXPIRED_ACCOUNT),
            client.parseAuthResponse(disabledStatus),
        )

        val pastExpDate = """{"user_info":{"auth":1,"status":"Active","exp_date":"1600000000"}}"""
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.EXPIRED_ACCOUNT),
            client.parseAuthResponse(pastExpDate, nowSeconds = 1700000000L),
        )
    }

    @Test
    fun `parseAuthResponse treats invalid json as server unreachable`() {
        assertEquals(
            AuthParseResult.Error(XtreamAuthErrorKind.SERVER_UNREACHABLE),
            client.parseAuthResponse("<html>502 Bad Gateway</html>"),
        )
    }

    @Test
    fun `parseCategories maps ids and skips malformed input`() {
        val categories = client.parseCategories(
            """[{"category_id":"10","category_name":"Sports"},{"category_id":"","category_name":"Blank"}]"""
        )
        assertEquals(mapOf("10" to "Sports"), categories)
        assertTrue(client.parseCategories("not json").isEmpty())
    }

    @Test
    fun `parseLiveStreams encodes credentials and rejects non http logos`() {
        val baseUrl = "https://panel.example.com:8443".toHttpUrl()
        val creds = XtreamCredentials(
            serverUrl = "https://panel.example.com:8443",
            username = "user/name",
            password = "p@ss word",
        )
        val body = """
            [
              {
                "stream_id": 42,
                "name": "News HD",
                "stream_icon": "https://cdn.example.com/news.png",
                "category_id": "10"
              },
              {
                "stream_id": 43,
                "name": "Persian TV",
                "stream_icon": "javascript:alert(1)",
                "category_id": "999"
              }
            ]
        """.trimIndent()

        val channels = client.parseLiveStreams(
            body = body,
            baseUrl = baseUrl,
            credentials = creds,
            categoryNames = mapOf("10" to "News"),
            extension = "m3u8",
        )

        assertEquals(2, channels.size)
        assertEquals("xtream_42", channels[0].id)
        assertEquals("News HD", channels[0].name)
        assertEquals("News", channels[0].groupTitle)
        assertEquals(StreamType.HLS, channels[0].streamType)
        assertEquals("https://cdn.example.com/news.png", channels[0].logoUrl)
        assertTrue(channels[0].streamUrl.contains("/live/user%2Fname/p@ss%20word/42.m3u8"))

        assertEquals(M3uParser.DEFAULT_GROUP, channels[1].groupTitle)
        assertNull(channels[1].logoUrl)
    }

    @Test
    fun `parseLiveStreams handles nulls archive metadata invalid logos and special ids`() {
        val baseUrl = "https://panel.example.com".toHttpUrl()
        val creds = XtreamCredentials(
            serverUrl = "https://panel.example.com",
            username = "u1",
            password = "p1",
        )
        val body = """
            [
              {
                "stream_id": 100,
                "name": null,
                "stream_icon": "https://",
                "category_id": "10",
                "epg_channel_id": "epg.100",
                "tv_archive": 1,
                "tv_archive_duration": "7",
                "extra_nested": {"a": [1, 2, 3]}
              },
              {
                "stream_id": "a b",
                "name": "Special",
                "stream_icon": "https:///missing-host.png",
                "category_id": "10",
                "tv_archive": 0,
                "tv_archive_duration": 5
              },
              {
                "stream_id": 102,
                "name": "Whitespace Logo",
                "stream_icon": "http://bad host/logo.png",
                "category_id": "10"
              },
              {
                "stream_id": null,
                "name": "Skip Me"
              }
            ]
        """.trimIndent()

        val channels = client.parseLiveStreams(
            body = body,
            baseUrl = baseUrl,
            credentials = creds,
            categoryNames = mapOf("10" to "Sports"),
            extension = "ts",
        )

        assertEquals(3, channels.size)
        assertEquals("xtream_100", channels[0].id)
        assertEquals("Channel 1", channels[0].name)
        assertEquals(1, channels[0].fallbackIndex)
        assertNull(channels[0].logoUrl)
        assertEquals("epg.100", channels[0].tvgId)
        assertEquals(7, channels[0].tvArchiveDurationDays)
        assertEquals(StreamType.MPEG_TS, channels[0].streamType)
        assertEquals("https://panel.example.com/live/u1/p1/100.ts", channels[0].streamUrl)

        assertEquals("xtream_a b", channels[1].id)
        assertNull(channels[1].logoUrl)
        assertEquals(0, channels[1].tvArchiveDurationDays)
        assertTrue(channels[1].streamUrl.contains("/live/u1/p1/a%20b.ts"))

        assertNull(channels[2].logoUrl)
        assertTrue(client.parseLiveStreams("not json", baseUrl, creds, emptyMap(), "m3u8").isEmpty())
    }
}
