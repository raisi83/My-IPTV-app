package com.example

import com.example.model.Channel
import com.example.model.ChannelSortMode
import com.example.model.GroupSortMode
import com.example.model.LoginSourceMode
import com.example.model.PlaylistLayout
import com.example.model.StreamType
import com.example.model.resolveGroupDisplayName
import com.example.model.stripChannelNamePrefixes
import com.example.storage.PlaylistLayoutStore
import com.example.viewmodel.PlaylistLayoutHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChannelManagementTest {

    private fun hashOf(url: String): String = "sha256:${url.hashCode().toUInt().toString(16).padStart(8, '0')}"

    private fun ch(id: String, name: String, group: String, url: String) = Channel(
        id = id,
        name = name,
        groupTitle = group,
        logoUrl = null,
        streamUrl = url,
        streamType = StreamType.HLS,
    )

    @Test
    fun createCustomCategoryKeepsEmptyGroupVisibleAndSupportsMove() {
        val c1 = ch("1", "IR | News One", "News", "http://example.com/1")
        val c2 = ch("2", "Sports HD", "Sports", "http://example.com/2")

        var layout = PlaylistLayoutHelper.createCategory(PlaylistLayout(), "My Favorites Plus")
        val appliedEmpty = layout.applyTo(listOf(c1, c2), ::hashOf)
        assertTrue("My Favorites Plus" in appliedEmpty.visibleCategories)

        layout = PlaylistLayoutHelper.moveChannelToCategory(
            layout = layout,
            channelHash = hashOf(c1.streamUrl),
            fromGroup = "News",
            toGroup = "My Favorites Plus",
            currentTargetHashes = emptyList(),
        )
        val appliedMoved = layout.applyTo(listOf(c1, c2), ::hashOf)
        val customGroup = appliedMoved.visibleGroups.first { it.title == "My Favorites Plus" }
        assertEquals(listOf("1"), customGroup.channels.map { it.id })
    }

    @Test
    fun deleteCustomCategoryRestoresChannelToProviderGroup() {
        val c1 = ch("1", "Alpha", "News", "http://example.com/a")
        var layout = PlaylistLayoutHelper.createCategory(PlaylistLayout(), "Temp")
        layout = PlaylistLayoutHelper.moveChannelToCategory(layout, hashOf(c1.streamUrl), "News", "Temp", emptyList())
        layout = PlaylistLayoutHelper.deleteCustomCategory(layout, "Temp")

        val applied = layout.applyTo(listOf(c1), ::hashOf)
        assertFalse("Temp" in applied.visibleCategories)
        assertEquals(listOf("News"), applied.visibleCategories)
        assertEquals(listOf("1"), applied.visibleGroups.first().channels.map { it.id })
    }

    @Test
    fun renameCategoryAndChannelAndSortModesWork() {
        val c1 = ch("1", "Zebra TV", "Sports", "http://example.com/z")
        val c2 = ch("2", "Alpha TV", "Sports", "http://example.com/a")
        val c3 = ch("3", "Beta TV", "News", "http://example.com/b")

        var layout = PlaylistLayoutHelper.renameCategory(PlaylistLayout(), "Sports", "Athletics")
        layout = PlaylistLayoutHelper.renameChannel(layout, hashOf(c1.streamUrl), "AA Top TV")
        layout = PlaylistLayoutHelper.setGroupSortMode(layout, GroupSortMode.NAME_ASC)
        layout = PlaylistLayoutHelper.setChannelSortMode(layout, ChannelSortMode.NAME_ASC)

        assertEquals("Athletics", resolveGroupDisplayName("Sports", layout.categoryRenames))
        val applied = layout.applyTo(listOf(c1, c2, c3), ::hashOf)
        assertEquals(listOf("Sports", "News"), applied.visibleCategories)
        assertEquals(listOf("AA Top TV", "Alpha TV"), applied.visibleGroups.first().channels.map { it.name })
    }

    @Test
    fun stripChannelNamePrefixesCleansDecorativeTagsSafely() {
        assertEquals("Iran", stripChannelNamePrefixes("### Iran ###"))
        assertEquals("News 1", stripChannelNamePrefixes("IR | News 1"))
        assertEquals("Movie Box", stripChannelNamePrefixes("[HD] US: Movie Box"))
        assertEquals("###", stripChannelNamePrefixes("###"))
    }

    @Test
    fun layoutStoreRoundTripsNewFieldsWithoutPlaintextUrls() {
        val dir = Files.createTempDirectory("layout_store_test").toFile()
        try {
            val store = PlaylistLayoutStore(dir)
            val key = store.computePlaylistKey(LoginSourceMode.M3U_URL, "https://secret.example.com/list.m3u")
            val layout = PlaylistLayout(
                customCategories = listOf("Custom 1"),
                categoryRenames = mapOf("Sports" to "My Sports"),
                channelRenames = mapOf("sha256:abcd1234" to "Renamed Ch"),
                channelSortMode = ChannelSortMode.NAME_DESC,
                groupSortMode = GroupSortMode.NAME_ASC,
                removeNamePrefixes = true,
            )
            assertTrue(store.save(key, layout))
            val loaded = store.load(key)
            assertEquals(layout, loaded)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun moveChannelInLargeGroupIsFastAndPreservesOrderWithoutDuplicates() {
        val channels = (1..3_000).map { i ->
            ch("$i", "Channel $i", "Sports", "http://example.com/ch/$i")
        }
        val targetHash = hashOf(channels[500].streamUrl)
        val initialOrder = channels.map { hashOf(it.streamUrl) } + hashOf(channels[500].streamUrl)
        val layout = PlaylistLayout(
            channelOrderByCategory = mapOf("Sports" to initialOrder),
        )

        val startNs = System.nanoTime()
        val updated = PlaylistLayoutHelper.moveChannel(
            layout = layout,
            visibleChannelsInGroup = channels,
            hashOf = ::hashOf,
            channelHash = targetHash,
            groupTitle = "Sports",
            delta = 1,
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        val resultOrder = updated.channelOrderByCategory["Sports"].orEmpty()
        assertEquals(3_000, resultOrder.size)
        assertEquals(3_000, resultOrder.toSet().size)
        assertEquals(targetHash, resultOrder[501])
        assertTrue("Expected fast O(N) move but took ${elapsedMs}ms", elapsedMs < 1_000L)
    }

    @Test
    fun moveChannelToEdgeHashesEachChannelOnlyOnce() {
        val channels = (1..50).map { i ->
            ch("$i", "Channel $i", "News", "http://example.com/news/$i")
        }
        var hashCalls = 0
        val countingHash: (String) -> String = { url ->
            hashCalls++
            hashOf(url)
        }
        val targetHash = hashOf(channels[25].streamUrl)

        val updated = PlaylistLayoutHelper.moveChannelToEdge(
            layout = PlaylistLayout(),
            visibleChannelsInGroup = channels,
            hashOf = countingHash,
            channelHash = targetHash,
            groupTitle = "News",
            toTop = true,
        )

        assertEquals(channels.size, hashCalls)
        assertEquals(targetHash, updated.channelOrderByCategory["News"]?.first())
    }

    @Test
    fun applyToDeduplicatesHiddenChannelsWithSameStreamUrl() {
        val dup1 = ch("1", "Mirror A", "Movies", "http://example.com/same")
        val dup2 = ch("2", "Mirror B", "Movies", "http://example.com/same")
        val hash = hashOf(dup1.streamUrl)
        val layout = PlaylistLayout(hiddenChannels = setOf(hash))

        val applied = layout.applyTo(listOf(dup1, dup2), ::hashOf)

        assertEquals(1, applied.hiddenChannels.size)
        assertEquals(hash, applied.hiddenChannels.single().channelHash)
    }

    @Test
    fun concurrentLayoutStoreSavesRemainValid() {
        val dir = Files.createTempDirectory("layout_store_concurrent_test").toFile()
        try {
            val store = PlaylistLayoutStore(dir)
            val key = store.computePlaylistKey(LoginSourceMode.XTREAM, "https://example.com/xtream")
            val threads = (1..8).map { threadIdx ->
                Thread {
                    repeat(15) { step ->
                        val layout = PlaylistLayout(
                            customCategories = listOf("Group-$threadIdx-$step"),
                            categoryRenames = mapOf("Sports" to "Sports-$threadIdx-$step"),
                        )
                        assertTrue(store.save(key, layout))
                        val loaded = store.load(key)
                        assertTrue(loaded.customCategories.isNotEmpty())
                    }
                }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join() }

            val finalLoaded = store.load(key)
            assertTrue(finalLoaded.isCustomized)
        } finally {
            dir.deleteRecursively()
        }
    }
}
