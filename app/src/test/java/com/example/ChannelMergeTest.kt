package com.example

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.StreamType
import com.example.model.activeQualityLabel
import com.example.model.matchesFavorite
import com.example.model.withSelectedVariant
import com.example.parser.ChannelMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelMergeTest {

    private fun ch(
        id: String,
        name: String,
        url: String = "https://example.com/$id.m3u8",
        group: String = "Sports",
        logo: String? = null,
        archiveDays: Int = 0,
    ) = Channel(
        id = id,
        name = name,
        streamUrl = url,
        logoUrl = logo,
        groupTitle = group,
        streamType = StreamType.HLS,
        tvArchiveDurationDays = archiveDays,
    )

    @Test
    fun offModeLeavesChannelsUnchanged() {
        val list = listOf(
            ch("1", "BBC One SD"),
            ch("2", "BBC One HD"),
            ch("3", "BBC One 4K"),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.OFF)
        assertEquals(3, merged.size)
        assertTrue(merged.all { it.qualityVariants.isEmpty() })
    }

    @Test
    fun mergesAndStartsWithHighestQuality() {
        val list = listOf(
            ch("sd", "BBC One SD", logo = "https://example.com/logo.png"),
            ch("hd", "BBC One [HD]"),
            ch("fhd", "BBC One - 1080p"),
            ch("uhd", "BBC One | 4K UHD"),
            ch("eight", "BBC One 8K", archiveDays = 3),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.AUTO_HIGHEST)
        assertEquals(1, merged.size)
        val item = merged.single()
        assertEquals("BBC One", item.name)
        assertEquals("eight", item.id)
        assertEquals("https://example.com/logo.png", item.logoUrl)
        assertEquals(3, item.tvArchiveDurationDays)
        assertEquals(
            listOf("8K", "4K", "FHD", "HD", "SD"),
            item.qualityVariants.map { it.qualityLabel },
        )
        assertEquals("8K", item.activeQualityLabel())
    }

    @Test
    fun bonusModifiersOrderWithinSameTier() {
        val list = listOf(
            ch("base", "Sky Sports FHD"),
            ch("hevc", "Sky Sports 1080p HEVC"),
            ch("fps", "Sky Sports 1080p 50fps"),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.MANUAL)
        assertEquals(1, merged.size)
        assertEquals("fps", merged.single().id)
        assertEquals(
            listOf("fps", "hevc", "base"),
            merged.single().qualityVariants.map { it.channel.id },
        )
    }

    @Test
    fun distinctNumberedChannelsAndDifferentCategoriesStaySeparate() {
        val groups = listOf(
            ChannelGroup(
                title = "Sports",
                channels = listOf(
                    ch("b1h", "beIN Sports 1 HD"),
                    ch("b1f", "beIN Sports 1 FHD"),
                    ch("b2h", "beIN Sports 2 HD"),
                    ch("c4", "Channel 4"),
                    ch("c4k", "Channel 4K"),
                ),
            ),
            ChannelGroup(
                title = "News",
                channels = listOf(
                    ch("b1n", "beIN Sports 1 HD", group = "News"),
                ),
            ),
        )
        val merged = ChannelMerger.mergeGroups(groups, ChannelMergeMode.AUTO_HIGHEST)
        assertEquals(4, merged[0].channels.size)
        assertEquals("beIN Sports 1", merged[0].channels[0].name)
        assertEquals(2, merged[0].channels[0].qualityVariants.size)
        assertEquals("beIN Sports 2 HD", merged[0].channels[1].name)
        assertEquals("Channel 4", merged[0].channels[2].name)
        assertEquals("Channel 4K", merged[0].channels[3].name)
        assertEquals(1, merged[1].channels.size)
    }

    @Test
    fun persianQualityTagsMergeAndSortProperly() {
        val list = listOf(
            ch("sd", "شبکه ۳ اس دی", group = "Iran"),
            ch("hd", "شبکه ۳ اچ دی", group = "Iran"),
            ch("fhd", "شبکه ۳ فول اچ دی", group = "Iran"),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.MANUAL)
        assertEquals(1, merged.size)
        assertEquals("شبکه ۳", merged.single().name)
        assertEquals("fhd", merged.single().id)
        assertEquals(listOf("FHD", "HD", "SD"), merged.single().qualityVariants.map { it.qualityLabel })
    }

    @Test
    fun duplicateLabelsAndUrlsAreHandledCleanly() {
        val list = listOf(
            ch("a", "EuroSport FHD", url = "https://example.com/1.m3u8"),
            ch("b", "EuroSport 1080p", url = "https://example.com/2.m3u8"),
            ch("dup", "EuroSport FHD", url = "https://example.com/1.m3u8"),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.MANUAL).single()
        assertEquals(2, merged.qualityVariants.size)
        assertEquals(listOf("FHD 1", "FHD 2"), merged.qualityVariants.map { it.qualityLabel })
    }

    @Test
    fun favoritesAndVariantSwitchingPreserveMetadata() {
        val list = listOf(
            ch("hd", "IRIB 3 HD", url = "https://example.com/hd.m3u8"),
            ch("fhd", "IRIB 3 FHD", url = "https://example.com/fhd.m3u8"),
        )
        val merged = ChannelMerger.mergeChannels(list, ChannelMergeMode.MANUAL).single()
        assertTrue(merged.matchesFavorite(setOf("https://example.com/hd.m3u8")))
        assertFalse(merged.matchesFavorite(setOf("https://example.com/other.m3u8")))

        val switched = merged.withSelectedVariant(merged.qualityVariants.last())
        assertEquals("https://example.com/hd.m3u8", switched.streamUrl)
        assertEquals("IRIB 3", switched.name)
        assertEquals("HD", switched.activeQualityLabel())
        assertEquals(2, switched.qualityVariants.size)
    }

    @Test
    fun mergeModeStorageRoundTripsAndDefaultsToOff() {
        assertEquals(ChannelMergeMode.OFF, ChannelMergeMode.fromStorage(null))
        assertEquals(ChannelMergeMode.OFF, ChannelMergeMode.fromStorage("unknown"))
        ChannelMergeMode.entries.forEach { mode ->
            assertEquals(mode, ChannelMergeMode.fromStorage(mode.storageValue))
        }
    }
}
