package com.example

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelPlayerEngine
import com.example.model.LoginSourceMode
import com.example.model.MovePlacement
import com.example.model.PlaylistLayout
import com.example.model.ResolvedChannelSelection
import com.example.model.SelectionEntry
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import com.example.model.StreamType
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
class ChannelEngineAndDeleteTest {

    private fun hashOf(url: String): String =
        "sha256:${url.hashCode().toUInt().toString(16).padStart(8, '0')}"

    private fun ch(id: String, name: String, group: String, url: String) = Channel(
        id = id,
        name = name,
        groupTitle = group,
        logoUrl = null,
        streamUrl = url,
        streamType = StreamType.HLS,
    )

    @Test
    fun movePlacementBeforeAndAfterPreserveSelectionOrderWithoutDuplicates() {
        val chA = ch("a", "A", "Src", "http://example.com/a")
        val chB = ch("b", "B", "Src", "http://example.com/b")
        val chC = ch("c", "C", "Src", "http://example.com/c")
        val chX = ch("x", "X", "Dest", "http://example.com/x")
        val chY = ch("y", "Y", "Dest", "http://example.com/y")
        val chZ = ch("z", "Z", "Dest", "http://example.com/z")
        val all = listOf(chA, chB, chC, chX, chY, chZ)

        val selected = listOf(
            ResolvedChannelSelection(hashOf(chA.streamUrl), "Src"),
            ResolvedChannelSelection(hashOf(chB.streamUrl), "Src"),
            ResolvedChannelSelection(hashOf(chC.streamUrl), "Src"),
        )
        val destHashes = listOf(hashOf(chX.streamUrl), hashOf(chY.streamUrl), hashOf(chZ.streamUrl))

        val beforeLayout = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = PlaylistLayout(channelOrderByCategory = mapOf("Dest" to destHashes)),
            selectedChannels = selected,
            toGroup = "Dest",
            currentTargetHashes = destHashes,
            placement = MovePlacement.BeforeChannel(hashOf(chY.streamUrl)),
        )
        val beforeResult = beforeLayout.applyTo(all, ::hashOf)
        assertEquals(
            listOf("x", "a", "b", "c", "y", "z"),
            beforeResult.visibleGroups.first { it.title == "Dest" }.channels.map { it.id },
        )
        assertTrue(beforeResult.visibleGroups.none { it.title == "Src" })

        val afterLayout = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = PlaylistLayout(channelOrderByCategory = mapOf("Dest" to destHashes)),
            selectedChannels = selected,
            toGroup = "Dest",
            currentTargetHashes = destHashes,
            placement = MovePlacement.AfterChannel(hashOf(chY.streamUrl)),
        )
        val afterResult = afterLayout.applyTo(all, ::hashOf)
        assertEquals(
            listOf("x", "y", "a", "b", "c", "z"),
            afterResult.visibleGroups.first { it.title == "Dest" }.channels.map { it.id },
        )
    }

    @Test
    fun movePlacementSameCategoryReordersWithoutDuplicatesOrLoss() {
        val ch1 = ch("1", "C1", "Mix", "http://example.com/1")
        val ch2 = ch("2", "C2", "Mix", "http://example.com/2")
        val ch3 = ch("3", "C3", "Mix", "http://example.com/3")
        val ch4 = ch("4", "C4", "Mix", "http://example.com/4")
        val all = listOf(ch1, ch2, ch3, ch4)
        val hashes = all.map { hashOf(it.streamUrl) }

        val moved = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = PlaylistLayout(channelOrderByCategory = mapOf("Mix" to hashes)),
            selectedChannels = listOf(
                ResolvedChannelSelection(hashOf(ch4.streamUrl), "Mix"),
                ResolvedChannelSelection(hashOf(ch2.streamUrl), "Mix"),
            ),
            toGroup = "Mix",
            currentTargetHashes = hashes,
            placement = MovePlacement.BeforeChannel(hashOf(ch1.streamUrl)),
        )
        val applied = moved.applyTo(all, ::hashOf)
        assertEquals(
            listOf("4", "2", "1", "3"),
            applied.visibleGroups.first { it.title == "Mix" }.channels.map { it.id },
        )
    }

    @Test
    fun globalCategoryPriorityTakesPrecedenceOverOverlappingChannelSelection() {
        val n1 = ch("n1", "N1", "News", "http://example.com/n1")
        val n2 = ch("n2", "N2", "News", "http://example.com/n2")
        val m1 = ch("m1", "M1", "Movies", "http://example.com/m1")
        val groups = listOf(
            ChannelGroup("News", listOf(n1, n2)),
            ChannelGroup("Movies", listOf(m1)),
        )

        // Check n2 BEFORE checking its parent category News, and m1 in Movies
        val sel = SelectionPriorityState.EMPTY
            .toggleChannel(hashOf(n2.streamUrl), n2.id, "News")
            .toggleChannel(hashOf(m1.streamUrl), m1.id, "Movies")
            .toggleCategory("News")

        // Global: Category News takes priority (expanded first: n1, n2), then standalone m1, zero duplicates
        val global = SelectionPriorityResolver.resolveOrderedChannels(sel, groups, ::hashOf, null)
        assertEquals(
            listOf(hashOf(n1.streamUrl), hashOf(n2.streamUrl), hashOf(m1.streamUrl)),
            global.map { it.channelHash },
        )

        // Scoped inside News: explicit channel selection n2 governs inside that category
        val scoped = SelectionPriorityResolver.resolveOrderedChannels(sel, groups, ::hashOf, "News")
        assertEquals(listOf(hashOf(n2.streamUrl)), scoped.map { it.channelHash })
    }

    @Test
    fun enginePriorityFollowsChannelThenCategoryThenGlobalAndRespectsOverrideFlag() {
        val h1 = "sha256:10000001"
        val h2 = "sha256:10000002"
        val h3 = "sha256:10000003"

        var layout = PlaylistLayout()
        // Set channel h1 explicitly to MPV
        layout = PlaylistLayoutHelper.setChannelPlayerEngine(layout, h1, ChannelPlayerEngine.MPV)
        // Set category News to ExoPlayer WITHOUT overriding existing channel overrides
        layout = PlaylistLayoutHelper.setCategoryPlayerEngine(
            layout = layout,
            groupTitle = "News",
            engine = ChannelPlayerEngine.EXOPLAYER,
            channelHashesInGroup = listOf(h1, h2),
            overrideChannelSettings = false,
        )

        // h1 keeps MPV override, h2 inherits category EXOPLAYER, h3 falls back to DEFAULT
        assertEquals(ChannelPlayerEngine.MPV, layout.resolvePlayerEngine(h1, "News"))
        assertEquals(ChannelPlayerEngine.EXOPLAYER, layout.resolvePlayerEngine(h2, "News"))
        assertEquals(ChannelPlayerEngine.DEFAULT, layout.resolvePlayerEngine(h3, "Movies"))
        assertTrue(layout.resolvePlayerEngine(h1, "News").resolveUseMpv(globalUseMpv = false))
        assertFalse(layout.resolvePlayerEngine(h2, "News").resolveUseMpv(globalUseMpv = true))
        assertTrue(layout.resolvePlayerEngine(h3, "Movies").resolveUseMpv(globalUseMpv = true))

        // Now set category News to EXOPLAYER WITH overrideChannelSettings = true -> replaces h1
        val overridden = PlaylistLayoutHelper.setCategoryPlayerEngine(
            layout = layout,
            groupTitle = "News",
            engine = ChannelPlayerEngine.EXOPLAYER,
            channelHashesInGroup = listOf(h1, h2),
            overrideChannelSettings = true,
        )
        assertEquals(ChannelPlayerEngine.EXOPLAYER, overridden.resolvePlayerEngine(h1, "News"))

        // Resetting category to DEFAULT with override clears both category and channel overrides
        val reset = PlaylistLayoutHelper.setCategoryPlayerEngine(
            layout = overridden,
            groupTitle = "News",
            engine = ChannelPlayerEngine.DEFAULT,
            channelHashesInGroup = listOf(h1, h2),
            overrideChannelSettings = true,
        )
        assertEquals(ChannelPlayerEngine.DEFAULT, reset.resolvePlayerEngine(h1, "News"))
        assertTrue(reset.categoryPlayerEngines.isEmpty())
        assertTrue(reset.channelPlayerEngines.isEmpty())
    }

    @Test
    fun permanentDeleteIsDistinctFromHideAndCleansMetadata() {
        val ch1 = ch("1", "One", "News", "http://example.com/1")
        val ch2 = ch("2", "Two", "News", "http://example.com/2")
        val ch3 = ch("3", "Three", "Sports", "http://example.com/3")
        val h1 = hashOf(ch1.streamUrl)
        val h2 = hashOf(ch2.streamUrl)
        val all = listOf(ch1, ch2, ch3)

        var layout = PlaylistLayout(
            hiddenChannels = setOf(h2),
            channelPlayerEngines = mapOf(h1 to ChannelPlayerEngine.MPV),
            channelRenames = mapOf(h1 to "Custom One"),
            channelOrderByCategory = mapOf("News" to listOf(h1, h2)),
            selectionOrderEntries = listOf(
                SelectionEntry.ChannelItem(h1, ch1.id, "News"),
                SelectionEntry.CategoryItem("Sports"),
            ),
        )
        layout = PlaylistLayoutHelper.deleteChannelsPermanently(layout, listOf(h1))
        assertTrue(h1 in layout.deletedChannels)
        assertFalse(h1 in layout.hiddenChannels)
        assertTrue(h2 in layout.hiddenChannels)
        assertFalse(layout.channelPlayerEngines.containsKey(h1))
        assertFalse(layout.channelRenames.containsKey(h1))
        assertEquals(listOf(h2), layout.channelOrderByCategory["News"])
        assertEquals(1, layout.selectionOrderEntries.size)

        val applied = layout.applyTo(all, ::hashOf)
        assertEquals(listOf("3"), applied.visibleChannels.map { it.id })
        assertEquals(setOf(h2), applied.hiddenChannels.map { it.channelHash }.toSet())

        // Delete Sports category permanently
        layout = PlaylistLayoutHelper.deleteCategoriesPermanently(layout, listOf("Sports"))
        val appliedAfterCatDelete = layout.applyTo(all, ::hashOf)
        assertTrue(appliedAfterCatDelete.visibleGroups.none { it.title == "Sports" })
        assertTrue(layout.selectionOrderEntries.isEmpty())
    }

    @Test
    fun enginesAndDeletedSetsPersistInStoreWithoutPlaintextUrls() {
        val dir = Files.createTempDirectory("engine_delete_store_test").toFile()
        try {
            val store = PlaylistLayoutStore(dir)
            val secretUrl = "http://secret.provider.example:8080/live/user/pass/123.ts"
            val secretHash = hashOf(secretUrl)
            val key = store.computePlaylistKey(LoginSourceMode.XTREAM, "http://secret.provider.example:8080")

            val layout = PlaylistLayout(
                channelPlayerEngines = mapOf(
                    secretHash to ChannelPlayerEngine.MPV,
                    "not-a-hash" to ChannelPlayerEngine.EXOPLAYER,
                ),
                categoryPlayerEngines = mapOf("News" to ChannelPlayerEngine.EXOPLAYER),
                deletedChannels = setOf(secretHash, "plain-url"),
                deletedCategories = setOf("Adult"),
            )
            assertTrue(store.save(key, layout))

            val reloaded = store.load(key)
            assertEquals(mapOf(secretHash to ChannelPlayerEngine.MPV), reloaded.channelPlayerEngines)
            assertEquals(mapOf("News" to ChannelPlayerEngine.EXOPLAYER), reloaded.categoryPlayerEngines)
            assertEquals(setOf(secretHash), reloaded.deletedChannels)
            assertEquals(setOf("Adult"), reloaded.deletedCategories)

            val allText = dir.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
            assertFalse(allText.contains("secret.provider.example"))
            assertFalse(allText.contains("plain-url"))
            assertFalse(allText.contains("not-a-hash"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deleteCustomCategoryCleansEngineAndSelectionMetadata() {
        val layout = PlaylistLayout(
            customCategories = listOf("MyCustom"),
            categoryOrder = listOf("MyCustom", "News"),
            categoryPlayerEngines = mapOf("MyCustom" to ChannelPlayerEngine.MPV, "News" to ChannelPlayerEngine.EXOPLAYER),
            selectionOrderEntries = listOf(
                SelectionEntry.CategoryItem("MyCustom"),
                SelectionEntry.ChannelItem("sha256:aaa11111", "a", "MyCustom"),
                SelectionEntry.CategoryItem("News"),
            ),
        )
        val updated = PlaylistLayoutHelper.deleteCustomCategory(layout, "MyCustom")
        assertFalse("MyCustom" in updated.customCategories)
        assertFalse(updated.categoryPlayerEngines.containsKey("MyCustom"))
        assertEquals(ChannelPlayerEngine.EXOPLAYER, updated.categoryPlayerEngines["News"])
        assertEquals(listOf(SelectionEntry.CategoryItem("News")), updated.selectionOrderEntries)
    }

    @Test
    fun batchTenChannelsSetToMpvAndPlaylistRefreshPreservesPersonalOrder() {
        val channels = (1..12).map { i -> ch("c$i", "Channel $i", "Mix", "http://example.com/$i") }
        val selectedHashes = channels.take(10).map { hashOf(it.streamUrl) }
        var layout = PlaylistLayoutHelper.setChannelsPlayerEngine(
            layout = PlaylistLayout(),
            channelHashes = selectedHashes,
            engine = ChannelPlayerEngine.MPV,
        )
        layout = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = layout,
            selectedChannels = listOf(
                ResolvedChannelSelection(hashOf(channels[2].streamUrl), "Mix"),
                ResolvedChannelSelection(hashOf(channels[0].streamUrl), "Mix"),
            ),
            toGroup = "Custom",
            currentTargetHashes = emptyList(),
            placement = MovePlacement.Top,
        )
        selectedHashes.forEach { hash ->
            assertEquals(ChannelPlayerEngine.MPV, layout.resolvePlayerEngine(hash, "Mix"))
        }
        assertEquals(ChannelPlayerEngine.DEFAULT, layout.resolvePlayerEngine(hashOf(channels[10].streamUrl), "Mix"))

        // Simulate playlist refresh with a new channel appended
        val refreshed = channels + ch("c13", "Channel 13", "Mix", "http://example.com/13")
        val applied = layout.applyTo(refreshed, ::hashOf)
        assertEquals(listOf("c3", "c1"), applied.visibleGroups.first { it.title == "Custom" }.channels.map { it.id })
        assertTrue(applied.visibleGroups.first { it.title == "Mix" }.channels.last().id == "c13")
    }
}
