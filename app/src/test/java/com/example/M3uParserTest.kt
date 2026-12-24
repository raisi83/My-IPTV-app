package com.example

import com.example.model.StreamType
import com.example.parser.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test
    fun `validates http and https urls accurately`() {
        assertTrue(M3uParser.isValidHttpUrl("https://example.test/list.m3u8"))
        assertTrue(M3uParser.isValidHttpUrl("http://192.168.1.5:8080/live.ts"))
        assertFalse(M3uParser.isValidHttpUrl(""))
        assertFalse(M3uParser.isValidHttpUrl("ftp://example.test/list.m3u"))
        assertFalse(M3uParser.isValidHttpUrl("http://"))
        assertFalse(M3uParser.isValidHttpUrl("not a url"))
    }

    @Test
    fun `parses name logo group and stream formats including http and bom`() {
        val m3u = """
            |#EXTM3U
            |#EXTINF:-1 tvg-id="c1" tvg-logo="https://img.example.test/a.png" group-title="News, Live",Alpha News
            |https://stream.example.test/alpha/index.m3u8
            |#EXTINF:-1 tvg-logo="http://img.example.test/b.png"
            |#EXTGRP:Sports
            |http://stream.example.test:8000/live/beta.ts
            |#EXTINF:-1,No Group Feed
            |http://stream.example.test/live/gamma
        """.trimMargin().let { "\uFEFF$it" }

        val channels = M3uParser.parse(m3u)
        assertEquals(3, channels.size)

        assertEquals("Alpha News", channels[0].name)
        assertEquals("https://img.example.test/a.png", channels[0].logoUrl)
        assertEquals("News, Live", channels[0].groupTitle)
        assertEquals(StreamType.HLS, channels[0].streamType)

        assertEquals("beta", channels[1].name)
        assertEquals("http://img.example.test/b.png", channels[1].logoUrl)
        assertEquals("Sports", channels[1].groupTitle)
        assertEquals(StreamType.MPEG_TS, channels[1].streamType)

        assertEquals("No Group Feed", channels[2].name)
        assertNull(channels[2].logoUrl)
        assertEquals("Uncategorized", channels[2].groupTitle)
        assertEquals(StreamType.UNKNOWN, channels[2].streamType)

        val groups = M3uParser.groupChannels(channels)
        assertEquals(listOf("News, Live", "Sports", "Uncategorized"), groups.map { it.title })
    }

    @Test
    fun `returns empty list when playlist has no playable http streams`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1,Ignored
            rtmp://example.test/live/stream
        """.trimIndent()
        assertTrue(M3uParser.parse(m3u).isEmpty())
        assertTrue(M3uParser.parse("").isEmpty())
    }

    @Test
    fun `preserves persian arabic and mixed channel names and groups`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="خبری",شبکه خبر ایران
            https://stream.example.test/khabar.m3u8
            #EXTINF:-1 group-title="عربي",قناة الأخبار HD
            http://stream.example.test/arabnews.ts
            #EXTINF:-1,
            https://stream.example.test/
        """.trimIndent()

        val channels = M3uParser.parse(m3u)
        assertEquals(3, channels.size)
        assertEquals("شبکه خبر ایران", channels[0].name)
        assertEquals("خبری", channels[0].groupTitle)
        assertEquals("قناة الأخبار HD", channels[1].name)
        assertEquals("عربي", channels[1].groupTitle)
        assertEquals(3, channels[2].fallbackIndex)
    }
}
