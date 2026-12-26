package com.example

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.LoginSourceMode
import com.example.model.PlaylistLayout
import com.example.model.SelectionEntry
import com.example.model.SelectionPriorityResolver
import com.example.model.SelectionPriorityState
import com.example.model.StreamType
import com.example.storage.PlaylistLayoutStore
import com.example.viewmodel.PlaylistLayoutHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SelectionPriorityTest {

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
    fun checkOrderA_B_C_movesToDestinationAsA_B_C_andManualOverrideWins() {
        val chA = ch("a", "A", "News", "http://example.com/a")
        val chB = ch("b", "B", "News", "http://example.com/b")
        val chC = ch("c", "C", "News", "http://example.com/c")
        val chX = ch("x", "X", "Target", "http://example.com/x")
        val chY = ch("y", "Y", "Target", "http://example.com/y")
        val all = listOf(chA, chB, chC, chX, chY)
        val groups = listOf(
            ChannelGroup("News", listOf(chA, chB, chC)),
            ChannelGroup("Target", listOf(chX, chY)),
        )

        // Check C first? No, criterion: check A, then B, then C
        var sel = SelectionPriorityState.EMPTY
            .toggleChannel(hashOf(chA.streamUrl), chA.id, chA.groupTitle)
            .toggleChannel(hashOf(chB.streamUrl), chB.id, chB.groupTitle)
            .toggleChannel(hashOf(chC.streamUrl), chC.id, chC.groupTitle)

        // Earlier check stays higher priority even after adding later checks
        assertEquals(1, sel.channelPriorityNumber(hashOf(chA.streamUrl)))
        assertEquals(2, sel.channelPriorityNumber(hashOf(chB.streamUrl)))
        assertEquals(3, sel.channelPriorityNumber(hashOf(chC.streamUrl)))

        val resolved = SelectionPriorityResolver.resolveOrderedChannels(
            state = sel,
            visibleGroups = groups,
            hashOf = ::hashOf,
            currentGroupScope = "News",
        )
        assertEquals(
            listOf(hashOf(chA.streamUrl), hashOf(chB.streamUrl), hashOf(chC.streamUrl)),
            resolved.map { it.channelHash },
        )

        // Existing manual order in Target (X, Y) must be preserved when appending A, B, C
        var layout = PlaylistLayout(
            channelOrderByCategory = mapOf("Target" to listOf(hashOf(chX.streamUrl), hashOf(chY.streamUrl))),
        )
        layout = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = layout,
            selectedChannels = resolved,
            toGroup = "Target",
            currentTargetHashes = listOf(hashOf(chX.streamUrl), hashOf(chY.streamUrl)),
            placeAtTop = false,
        )
        val appliedAfterMove = layout.applyTo(all, ::hashOf)
        assertEquals(
            listOf("x", "y", "a", "b", "c"),
            appliedAfterMove.visibleGroups.first { it.title == "Target" }.channels.map { it.id },
        )

        // Now move A manually to the top -> manual position of A overrides prior order
        val targetChannels = appliedAfterMove.visibleGroups.first { it.title == "Target" }.channels
        layout = PlaylistLayoutHelper.moveChannelToEdge(
            layout = layout,
            visibleChannelsInGroup = targetChannels,
            hashOf = ::hashOf,
            channelHash = hashOf(chA.streamUrl),
            groupTitle = "Target",
            toTop = true,
        )
        val appliedAfterManual = layout.applyTo(all, ::hashOf)
        assertEquals(
            listOf("a", "x", "y", "b", "c"),
            appliedAfterManual.visibleGroups.first { it.title == "Target" }.channels.map { it.id },
        )
    }

    @Test
    fun movingSelectedA_B_C_toTopOfEmptyOrExistingCategoryPlacesThemFirstInOrder() {
        val chA = ch("a", "A", "Src", "http://example.com/a")
        val chB = ch("b", "B", "Src", "http://example.com/b")
        val chC = ch("c", "C", "Src", "http://example.com/c")
        val chX = ch("x", "X", "Dest", "http://example.com/x")
        val groups = listOf(
            ChannelGroup("Src", listOf(chC, chB, chA)),
            ChannelGroup("Dest", listOf(chX)),
        )

        // Checked in order A -> B -> C even though provider order is C, B, A
        val sel = SelectionPriorityState.EMPTY
            .toggleChannel(hashOf(chA.streamUrl), chA.id, "Src")
            .toggleChannel(hashOf(chB.streamUrl), chB.id, "Src")
            .toggleChannel(hashOf(chC.streamUrl), chC.id, "Src")

        val resolved = SelectionPriorityResolver.resolveOrderedChannels(sel, groups, ::hashOf, null)
        val layout = PlaylistLayoutHelper.moveChannelsToCategory(
            layout = PlaylistLayout(),
            selectedChannels = resolved,
            toGroup = "Dest",
            currentTargetHashes = listOf(hashOf(chX.streamUrl)),
            placeAtTop = true,
        )
        val applied = layout.applyTo(listOf(chC, chB, chA, chX), ::hashOf)
        assertEquals(
            listOf("a", "b", "c", "x"),
            applied.visibleGroups.first { it.title == "Dest" }.channels.map { it.id },
        )
    }

    @Test
    fun categorySelectionExpandsDeduplicatesAndYieldsToExplicitInCategorySelection() {
        val n1 = ch("n1", "News 1", "News", "http://example.com/n1")
        val n2 = ch("n2", "News 2", "News", "http://example.com/n2")
        val s1 = ch("s1", "Sport 1", "Sports", "http://example.com/s1")
        val groups = listOf(
            ChannelGroup("News", listOf(n1, n2)),
            ChannelGroup("Sports", listOf(s1)),
        )

        // Check News category first, then n2 explicitly, then Sports category
        val sel = SelectionPriorityState.EMPTY
            .toggleCategory("News")
            .toggleChannel(hashOf(n2.streamUrl), n2.id, "News")
            .toggleCategory("Sports")

        // Global resolution: News expands to [n1, n2], explicit n2 is NOT duplicated, then s1
        val globalResolved = SelectionPriorityResolver.resolveOrderedChannels(sel, groups, ::hashOf, null)
        assertEquals(
            listOf(hashOf(n1.streamUrl), hashOf(n2.streamUrl), hashOf(s1.streamUrl)),
            globalResolved.map { it.channelHash },
        )

        // Inside News where n2 was explicitly checked, ONLY n2 governs operations inside News
        val scopedResolved = SelectionPriorityResolver.resolveOrderedChannels(sel, groups, ::hashOf, "News")
        assertEquals(listOf(hashOf(n2.streamUrl)), scopedResolved.map { it.channelHash })
    }

    @Test
    fun uncheckingItemPreservesRelativeOrderOfRemainingSelections() {
        val sel = SelectionPriorityState.EMPTY
            .toggleChannel("sha256:11111111", "1", "G")
            .toggleChannel("sha256:22222222", "2", "G")
            .toggleChannel("sha256:33333333", "3", "G")
            .toggleChannel("sha256:22222222", "2", "G")

        assertEquals(1, sel.channelPriorityNumber("sha256:11111111"))
        assertEquals(null, sel.channelPriorityNumber("sha256:22222222"))
        assertEquals(2, sel.channelPriorityNumber("sha256:33333333"))
    }

    @Test
    fun batchReorderChannelsAndCategoriesPreserveSelectionOrderAndUnselectedItems() {
        val h1 = "sha256:00000001"
        val h2 = "sha256:00000002"
        val h3 = "sha256:00000003"
        val h4 = "sha256:00000004"
        val current = listOf(h1, h2, h3, h4)

        val reordered = PlaylistLayoutHelper.moveSelectedChannels(
            layout = PlaylistLayout(),
            currentHashes = current,
            selectedHashesInPriorityOrder = listOf(h4, h2),
            groupTitle = "Mix",
            delta = -1,
        )
        assertEquals(listOf(h4, h2, h1, h3), reordered.channelOrderByCategory["Mix"])

        val cats = listOf("C1", "C2", "C3", "C4")
        val catReordered = PlaylistLayoutHelper.moveSelectedCategoriesToEdge(
            layout = PlaylistLayout(),
            visibleCategories = cats,
            selectedCategoriesInPriorityOrder = listOf("C3", "C1"),
            toTop = true,
        )
        assertEquals(listOf("C3", "C1", "C2", "C4"), catReordered.categoryOrder)
    }

    @Test
    fun selectionPriorityPersistsAcrossStoreReloadAndPlaylistRefresh() {
        val dir = Files.createTempDirectory("selection_priority_store_test").toFile()
        try {
            val store = PlaylistLayoutStore(dir)
            val key = store.computePlaylistKey(LoginSourceMode.XTREAM, "https://example.com/list")
            val entries = listOf(
                SelectionEntry.ChannelItem("sha256:aaaaaaaa", channelId = "a", groupTitle = "News"),
                SelectionEntry.CategoryItem("Sports"),
                SelectionEntry.ChannelItem("sha256:bbbbbbbb", channelId = "b", groupTitle = "Movies"),
            )
            val layout = PlaylistLayout(
                categoryOrder = listOf("Sports", "News", "Movies"),
                selectionOrderEntries = entries,
            )
            assertTrue(store.save(key, layout))

            val reloaded = store.load(key)
            assertEquals(listOf("Sports", "News", "Movies"), reloaded.categoryOrder)
            assertEquals(3, reloaded.selectionOrderEntries.size)
            assertEquals("sha256:aaaaaaaa", (reloaded.selectionOrderEntries[0] as SelectionEntry.ChannelItem).channelHash)
            assertEquals("Sports", (reloaded.selectionOrderEntries[1] as SelectionEntry.CategoryItem).groupTitle)
            assertEquals("sha256:bbbbbbbb", (reloaded.selectionOrderEntries[2] as SelectionEntry.ChannelItem).channelHash)
        } finally {
            dir.deleteRecursively()
        }
    }
}
