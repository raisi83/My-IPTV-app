package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.model.ChannelPlayerEngine
import com.example.ui.playlist.PlaybackEnginePickerDialog
import com.example.ui.playlist.SelectionCheckbox
import com.example.ui.playlist.SelectionPriorityActionBar
import com.example.ui.theme.MyIptvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManagementUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun actionBar_hidesBatchButtonsWhenEmpty_andShowsThemWhenItemsSelected() {
        var selectedCount by mutableStateOf(0)
        var selectAllClicked = false
        var moveToCategoryClicked = false
        var changeEngineClicked = false
        var deleteClicked = false
        var exitClicked = false

        composeTestRule.setContent {
            MyIptvTheme {
                SelectionPriorityActionBar(
                    selectedCount = selectedCount,
                    selectedCategoryCount = if (selectedCount > 0) 1 else 0,
                    selectedChannelCount = if (selectedCount > 0) 2 else 0,
                    isManagementMode = true,
                    onSelectAll = { selectAllClicked = true },
                    onInvertSelection = {},
                    onMoveUp = {},
                    onMoveDown = {},
                    onMoveToTop = {},
                    onMoveToCategory = { moveToCategoryClicked = true },
                    onChangeEngine = { changeEngineClicked = true },
                    onToggleFavorites = {},
                    onHideSelected = {},
                    onDeleteSelected = { deleteClicked = true },
                    onOpenSort = {},
                    onClearSelection = {},
                    onExitManagement = { exitClicked = true },
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selection_priority_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selection_select_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selection_exit_management").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selection_move_to_category").assertDoesNotExist()
        composeTestRule.onNodeWithTag("selection_delete_permanent").assertDoesNotExist()

        composeTestRule.onNodeWithTag("selection_select_all").performClick()
        composeTestRule.waitForIdle()
        assertTrue(selectAllClicked)

        composeTestRule.runOnIdle { selectedCount = 3 }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("selection_move_to_category").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("selection_change_engine").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("selection_delete_permanent").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("selection_exit_management").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertTrue(moveToCategoryClicked)
        assertTrue(changeEngineClicked)
        assertTrue(deleteClicked)
        assertTrue(exitClicked)
    }

    @Test
    fun selectionCheckbox_togglesAndDisplaysPriorityNumber() {
        var checked by mutableStateOf(false)

        composeTestRule.setContent {
            MyIptvTheme {
                SelectionCheckbox(
                    checked = checked,
                    priority = 2,
                    onClick = { checked = !checked },
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selection_checkbox_unchecked").performClick()
        composeTestRule.waitForIdle()

        assertTrue(checked)
        composeTestRule.onNodeWithTag("selection_checkbox_checked").assertIsDisplayed()
        composeTestRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun playbackEnginePicker_appliesMpvWithOverrideOption() {
        var appliedEngine: ChannelPlayerEngine? = null
        var appliedOverride: Boolean? = null

        composeTestRule.setContent {
            MyIptvTheme {
                PlaybackEnginePickerDialog(
                    title = "Engine",
                    subtitle = "Sports",
                    currentEngine = ChannelPlayerEngine.DEFAULT,
                    globalUseMpv = false,
                    showOverrideChannelsCheckbox = true,
                    onApply = { engine, override ->
                        appliedEngine = engine
                        appliedOverride = override
                    },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("engine_option_mpv").performClick()
        composeTestRule.onNodeWithTag("engine_override_channels_row").performClick()
        composeTestRule.onNodeWithTag("engine_picker_confirm").performClick()
        composeTestRule.waitForIdle()

        assertEquals(ChannelPlayerEngine.MPV, appliedEngine)
        assertEquals(true, appliedOverride)
    }
}
