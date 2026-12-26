package com.example

import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.LoginSourceMode
import com.example.model.PlaylistLayout
import com.example.model.StreamType
import com.example.storage.PlaylistLayoutStore
import com.example.viewmodel.PlaylistLayoutHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaylistLayoutTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun hashOf(streamUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(streamUrl.toByteArray(Charsets.UTF_8))
        return "sha256:" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun channel(
        id: String,
        name: String,
        group: String,
        url: String = "https://stream.example.com/secret-$id/live.m3u8",
    ) = Channel(
        id = id,
        name = name,
        groupTitle = group,
        streamUrl = url,
        logoUrl = null,
        streamType = StreamType.HLS,
    )

    @Test
    fun reorderCategoriesAndNewCategoryAppendsAtEnd() {
        val initialChannels = listOf(
            channel("1", "News 1", "News"),
            channel("2", "Sports 1", "Sports"),
            channel("3", "Movies 1", "Movies"),
        )
        val initialLayout = PlaylistLayout()
        val initialApplied = initialLayout.applyTo(initialChannels, ::hashOf)

        val moved = PlaylistLayoutHelper.moveCategory(
            layout = initialLayout,
            visibleCategories = initialApplied.visibleCategories,
            groupTitle = "Movies",
            delta = -2,
        )
        val withNewCategory = initialChannels + channel("4", "Kids 1", "Kids")
        val applied = moved.applyTo(withNewCategory, ::hashOf)

        assertEquals(listOf("Movies", "News", "Sports", "Kids"), applied.visibleCategories)
        assertEquals(listOf("3", "1", "2", "4"), applied.visibleChannels.map { it.id })
    }

    @Test
    fun reorderChannelsAndNewChannelAppendsAtEndOfCategory() {
        val initialChannels = listOf(
            channel("1", "One", "News"),
            channel("2", "Two", "News"),
            channel("3", "Three", "News"),
        )
        val baseLayout = PlaylistLayout()
        val moved = PlaylistLayoutHelper.moveChannel(
            layout = baseLayout,
            visibleChannelsInGroup = initialChannels,
            hashOf = ::hashOf,
            channelHash = hashOf(initialChannels[2].streamUrl),
            groupTitle = "News",
            delta = -2,
        )
        val reloadedChannels = initialChannels + channel("4", "Four", "News")
        val applied = moved.applyTo(reloadedChannels, ::hashOf)

        assertEquals(listOf("3", "1", "2", "4"), applied.visibleChannels.map { it.id })
    }

    @Test
    fun hideAndUnhideCategoryAndChannelAndProtectFavorites() {
        val c1 = channel("1", "One", "News")
        val c2 = channel("2", "Two", "News")
        val c3 = channel("3", "Three", "Sports")
        val all = listOf(c1, c2, c3)

        var layout = PlaylistLayout()
        layout = PlaylistLayoutHelper.hideCategory(layout, FAVORITES_GROUP_KEY)
        assertTrue(layout.hiddenCategories.isEmpty())
        layout = PlaylistLayoutHelper.moveCategory(layout, listOf("News", "Sports"), FAVORITES_GROUP_KEY, 1)
        assertTrue(layout.categoryOrder.isEmpty())

        layout = PlaylistLayoutHelper.hideChannel(layout, hashOf(c1.streamUrl))
        layout = PlaylistLayoutHelper.hideCategory(layout, "Sports")
        val hiddenApplied = layout.applyTo(all, ::hashOf)

        assertEquals(listOf("2"), hiddenApplied.visibleChannels.map { it.id })
        assertEquals(listOf("Sports"), hiddenApplied.hiddenCategories.map { it.title })
        assertEquals(listOf(hashOf(c1.streamUrl)), hiddenApplied.hiddenChannels.map { it.channelHash })

        layout = PlaylistLayoutHelper.unhideChannel(layout, hashOf(c1.streamUrl))
        layout = PlaylistLayoutHelper.unhideCategory(layout, "Sports")
        val restored = layout.applyTo(all, ::hashOf)
        assertEquals(listOf("1", "2", "3"), restored.visibleChannels.map { it.id })
        assertTrue(restored.hiddenCategories.isEmpty())
        assertTrue(restored.hiddenChannels.isEmpty())
    }

    @Test
    fun moveChannelToCategoryPreservesIdAndUpdatesPlaybackOrder() {
        val c1 = channel("1", "News A", "News")
        val c2 = channel("2", "Sports A", "Sports")
        val c3 = channel("3", "Sports B", "Sports")
        val all = listOf(c1, c2, c3)

        val moved = PlaylistLayoutHelper.moveChannelToCategory(
            layout = PlaylistLayout(),
            channelHash = hashOf(c1.streamUrl),
            fromGroup = "News",
            toGroup = "Sports",
            currentTargetHashes = listOf(hashOf(c2.streamUrl), hashOf(c3.streamUrl)),
        )
        val applied = moved.applyTo(all, ::hashOf)

        assertEquals(listOf("Sports"), applied.visibleCategories)
        assertEquals(listOf("2", "3", "1"), applied.visibleChannels.map { it.id })
        assertEquals("Sports", applied.visibleChannels.last().groupTitle)
        // Original channel id is preserved so EPG mappings stay linked
        assertEquals("1", applied.visibleChannels.last().id)
    }

    @Test
    fun storeSavesOnlyHashedChannelKeysAndRejectsTraversal() {
        val dir = tempFolder.newFolder("playlist_layout")
        val store = PlaylistLayoutStore(dir)
        val playlistUrl = "https://provider.example.com/private.m3u?user=alice&pass=supersecret"
        val streamUrl = "https://cdn.example.com/token-abc123/channel1.ts"
        val playlistKey = store.computePlaylistKey(LoginSourceMode.M3U_URL, playlistUrl)

        val hash = hashOf(streamUrl)
        val layout = PlaylistLayout(
            categoryOrder = listOf("Sports", "News"),
            hiddenCategories = setOf("Adult"),
            channelOrderByCategory = mapOf("Sports" to listOf(hash)),
            hiddenChannels = setOf(hash),
            channelCategoryOverrides = mapOf(hash to "Sports"),
        )

        assertTrue(store.save(playlistKey, layout))
        val rawFiles = dir.listFiles().orEmpty()
        assertEquals(1, rawFiles.size)
        val fileContent = rawFiles.first().readText(Charsets.UTF_8)
        assertFalse(rawFiles.first().name.contains("provider"))
        assertFalse(fileContent.contains(streamUrl))
        assertFalse(fileContent.contains("supersecret"))
        assertTrue(fileContent.contains(hash))

        val loaded = store.load(playlistKey)
        assertEquals(layout, loaded)

        // Path traversal / invalid key must be rejected
        assertFalse(store.save("../escape", layout))
        assertEquals(PlaylistLayout(), store.load("../escape"))
        assertFalse(File(dir.parentFile, "escape.json").exists())

        assertTrue(store.clear(playlistKey))
        assertEquals(PlaylistLayout(), store.load(playlistKey))
    }

    @Test
    fun applyToSkipsHashingWhenNoChannelHashCustomizationExists() {
        val channels = listOf(
            channel("1", "IR | News", "News"),
            channel("2", "Sports One", "Sports"),
            channel("3", "Movies A", "Movies"),
        )
        var hashCalls = 0
        val countingHash: (String) -> String = { url ->
            hashCalls++
            hashOf(url)
        }

        val defaultApplied = PlaylistLayout().applyTo(channels, countingHash)
        assertEquals(0, hashCalls)
        assertEquals(listOf("1", "2", "3"), defaultApplied.visibleChannels.map { it.id })

        val categoryOnlyLayout = PlaylistLayout(
            categoryOrder = listOf("Sports", "News"),
            hiddenCategories = setOf("Movies"),
            customCategories = listOf("Favorites Plus"),
            removeNamePrefixes = true,
        )
        val applied = categoryOnlyLayout.applyTo(channels, countingHash)
        assertEquals(0, hashCalls)
        assertEquals(listOf("Sports", "News", "Favorites Plus"), applied.visibleCategories)
        assertEquals(listOf("Sports One", "News"), applied.visibleChannels.map { it.name })
        assertEquals(listOf("Movies"), applied.hiddenCategories.map { it.title })
        assertEquals(1, applied.hiddenCategories.first().channelCount)
    }

    @Test
    fun sha256FavoriteKeyMatchesLegacyFormatAndTrims() {
        val url = "  https://stream.example.com/live/alice/secret/42.m3u8  "
        val expected = hashOf(url.trim())
        val actual = com.example.storage.PlaylistPreferences.sha256FavoriteKey(url)
        assertEquals(expected, actual)
    }

    @Test
    fun stripChannelNamePrefixesFastPathPreservesExpectedOutputs() {
        assertEquals("Iran", com.example.model.stripChannelNamePrefixes("### Iran ###"))
        assertEquals("News", com.example.model.stripChannelNamePrefixes("[HD] News"))
        assertEquals("Sports", com.example.model.stripChannelNamePrefixes("IR | Sports"))
        assertEquals("Normal Channel", com.example.model.stripChannelNamePrefixes("Normal Channel"))
        assertEquals("BBC One", com.example.model.stripChannelNamePrefixes("BBC One"))
    }
}
