package com.example

import com.example.model.Channel
import com.example.model.PlaylistLayout
import com.example.model.StreamType
import com.example.model.VideoResizeMode
import com.example.model.XtreamCredentials
import com.example.network.XtreamCatchupClient
import com.example.ui.player.formatSleepRemaining
import com.example.viewmodel.PlaylistLayoutHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackAndMoveEnhancementsTest {

    @Test
    fun moveCategoryToEdge_jumpsToTopOrBottom() {
        val visible = listOf("News", "Sports", "Movies", "Kids")
        val initial = PlaylistLayout()

        val toBottom = PlaylistLayoutHelper.moveCategoryToEdge(initial, visible, "News", toTop = false)
        assertEquals(listOf("Sports", "Movies", "Kids", "News"), toBottom.categoryOrder)

        val toTop = PlaylistLayoutHelper.moveCategoryToEdge(initial, visible, "Kids", toTop = true)
        assertEquals(listOf("Kids", "News", "Sports", "Movies"), toTop.categoryOrder)
    }

    @Test
    fun moveChannelToEdge_jumpsToTopOrBottom() {
        val channels = listOf("c1", "c2", "c3", "c4").map { id ->
            Channel(
                id = id,
                name = id,
                streamUrl = "https://example.com/$id.m3u8",
                logoUrl = null,
                groupTitle = "News",
                streamType = StreamType.HLS,
            )
        }
        val hashOf: (String) -> String = { url -> "hash_${url.substringAfterLast('/')}" }

        val toBottom = PlaylistLayoutHelper.moveChannelToEdge(
            layout = PlaylistLayout(),
            visibleChannelsInGroup = channels,
            hashOf = hashOf,
            channelHash = hashOf(channels.first().streamUrl),
            groupTitle = "News",
            toTop = false,
        )
        assertEquals(
            listOf("hash_c2.m3u8", "hash_c3.m3u8", "hash_c4.m3u8", "hash_c1.m3u8"),
            toBottom.channelOrderByCategory["News"],
        )

        val toTop = PlaylistLayoutHelper.moveChannelToEdge(
            layout = PlaylistLayout(),
            visibleChannelsInGroup = channels,
            hashOf = hashOf,
            channelHash = hashOf(channels.last().streamUrl),
            groupTitle = "News",
            toTop = true,
        )
        assertEquals(
            listOf("hash_c4.m3u8", "hash_c1.m3u8", "hash_c2.m3u8", "hash_c3.m3u8"),
            toTop.channelOrderByCategory["News"],
        )
    }

    @Test
    fun catchupClient_buildsEncodedTimeshiftUrlAndRejectsTraversal() {
        val client = XtreamCatchupClient()
        val creds = XtreamCredentials(
            serverUrl = "https://panel.example.com/",
            username = "ali user",
            password = "pw/123",
        )
        // 2025-01-15T12:30:00Z
        val startMs = 1736944200_000L
        val url = client.buildTimeshiftUrl(creds, "xtream_42", startMs, 60)
        assertNotNull(url)
        assertEquals(
            "https://panel.example.com/timeshift/ali%20user/pw%2F123/60/2025-01-15:12-30/42.ts",
            url,
        )

        assertNull(client.buildTimeshiftUrl(creds, "../42", startMs, 60))
    }

    @Test
    fun catchupClient_parseListingsDecodesBase64AndSortsNewestFirst() {
        val client = XtreamCatchupClient()
        val nowMs = 1_700_100_000_000L
        val title1 = Base64.getEncoder().encodeToString("Evening News".toByteArray())
        val title2 = Base64.getEncoder().encodeToString("Late Movie".toByteArray())
        val json = """
            {
              "epg_listings": [
                {
                  "id": "1",
                  "title": "$title1",
                  "start_timestamp": "1700000000",
                  "stop_timestamp": "1700003600",
                  "has_archive": 1
                },
                {
                  "id": "2",
                  "title": "$title2",
                  "start_timestamp": "1700010000",
                  "stop_timestamp": "1700015400",
                  "has_archive": 1
                },
                {
                  "id": "3",
                  "title": "Future Show",
                  "start_timestamp": "1700200000",
                  "stop_timestamp": "1700203600",
                  "has_archive": 0
                }
              ]
            }
        """.trimIndent()

        val items = client.parseListings(json, archiveDays = 3, nowMs = nowMs)
        assertEquals(2, items.size)
        assertEquals("Late Movie", items[0].title)
        assertEquals(90, items[0].durationMinutes)
        assertEquals("Evening News", items[1].title)
        assertEquals(60, items[1].durationMinutes)
    }

    @Test
    fun resizeModeCyclesAllFourModesAndFormatsSleepTimer() {
        assertEquals(VideoResizeMode.ZOOM, VideoResizeMode.FIT.next())
        assertEquals(VideoResizeMode.FILL, VideoResizeMode.ZOOM.next())
        assertEquals(VideoResizeMode.RATIO_16_9, VideoResizeMode.FILL.next())
        assertEquals(VideoResizeMode.FIT, VideoResizeMode.RATIO_16_9.next())

        assertEquals("00:45", formatSleepRemaining(45L))
        assertEquals("14:59", formatSleepRemaining(899L))
        assertEquals("1:05:00", formatSleepRemaining(3900L))
    }
}
