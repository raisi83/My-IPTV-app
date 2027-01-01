package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.PlaylistUiState
import com.example.model.StreamType
import com.example.ui.playlist.TvLoadedChannelsView
import com.example.ui.theme.MyIptvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-television-xhdpi")
class ManagementFocusReproTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testLoaded(): PlaylistUiState.Loaded {
        val ch1 = Channel(id = "c1", name = "Channel 1", groupTitle = "Iran", logoUrl = null, streamUrl = "https://example.com/1.m3u8", streamType = StreamType.HLS)
        val ch2 = Channel(id = "c2", name = "Channel 2", groupTitle = "Iran", logoUrl = null, streamUrl = "https://example.com/2.m3u8", streamType = StreamType.HLS)
        val ch3 = Channel(id = "c3", name = "Channel 3", groupTitle = "News", logoUrl = null, streamUrl = "https://example.com/3.m3u8", streamType = StreamType.HLS)
        return PlaylistUiState.Loaded(
            playlistUrl = "https://example.com/list.m3u",
            channels = listOf(ch1, ch2, ch3),
            groups = listOf(
                ChannelGroup("Iran", listOf(ch1, ch2)),
                ChannelGroup("News", listOf(ch3)),
            ),
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun focusTraversal_reachesManagementActionBarAndRedX() {
        var focusManagerRef: androidx.compose.ui.focus.FocusManager? = null
        var exited = false
        val loaded = testLoaded()

        composeRule.setContent {
            focusManagerRef = LocalFocusManager.current
            MyIptvTheme {
                Box(modifier = Modifier.size(1280.dp, 720.dp)) {
                    TvLoadedChannelsView(
                        loaded = loaded,
                        isTvDevice = true,
                        selectedGroup = null,
                        searchQuery = "",
                        favoriteStreamUrls = emptySet(),
                        epgByChannelId = emptyMap(),
                        nowEpochMs = 1_700_000_000_000L,
                        lastFocusedChannelId = null,
                        restoreChannelFocus = false,
                        hasCustomLayout = false,
                        hiddenCount = 0,
                        activeMoveTarget = null,
                        livePreviewEnabled = false,
                        onReload = {},
                        onOpenEpgDialog = {},
                        onOpenChangeUrlSheet = {},
                        onOpenLanguageDialog = {},
                        onOpenLayoutSettingsDialog = {},
                        onGroupSelected = {},
                        onSearchQueryChange = {},
                        onClearFilters = {},
                        onChannelClick = {},
                        onToggleFavorite = {},
                        onOpenChannelMenu = { _, _ -> },
                        onOpenCategoryMenu = {},
                        onMoveUp = {},
                        onMoveDown = {},
                        onConfirmMove = {},
                        onCancelMove = {},
                        onChannelFocusRestored = {},
                        selectedChannelPriorities = mapOf("c1" to 1),
                        selectedItemCount = 1,
                        selectedChannelCount = 1,
                        isManagementMode = true,
                        onExitManagementMode = { exited = true },
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        fun focusedTag(): String? = composeRule.onAllNodes(isFocused())
            .fetchSemanticsNodes()
            .firstOrNull()
            ?.config
            ?.getOrNull(SemanticsProperties.TestTag)

        // 1. Down from TV Guide lands directly on red X
        composeRule.onNodeWithTag("tv_open_epg_grid_button").requestFocus()
        composeRule.waitForIdle()
        assertEquals("tv_open_epg_grid_button", focusedTag())
        composeRule.onNodeWithTag("tv_open_epg_grid_button").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertEquals("selection_exit_management", focusedTag())

        // 2. Pressing Right on pinned red X stays on red X (doesn't fall off onto Checklist)
        composeRule.onNodeWithTag("selection_exit_management").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertEquals("selection_exit_management", focusedTag())

        // 3. Pressing Down on red X lands on Checklist
        composeRule.onNodeWithTag("selection_exit_management").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        assertEquals("tv_management_mode_button", focusedTag())

        // 4. Pressing Up from Checklist lands back on red X
        composeRule.onNodeWithTag("tv_management_mode_button").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        assertEquals("selection_exit_management", focusedTag())

        // 5. Pressing Up from All Channels lands on Select All
        composeRule.onNodeWithTag("tv_group_all_channels").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_group_all_channels").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        assertEquals("selection_select_all", focusedTag())

        // 6. Walk Right across all icons straight onto the pinned red X
        val visited = mutableListOf<String?>()
        repeat(12) {
            composeRule.runOnIdle { focusManagerRef?.moveFocus(FocusDirection.Right) }
            composeRule.waitForIdle()
            visited += focusedTag()
        }
        assertEquals("selection_exit_management", visited.lastOrNull())

        // 7. Pressing Left from red X moves back to Sort
        composeRule.runOnIdle { focusManagerRef?.moveFocus(FocusDirection.Left) }
        composeRule.waitForIdle()
        assertEquals("selection_sort", focusedTag())

        // 8. Pressing Enter on red X invokes onExitManagementMode
        composeRule.onNodeWithTag("selection_exit_management").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_exit_management").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertTrue(exited)
    }
}
