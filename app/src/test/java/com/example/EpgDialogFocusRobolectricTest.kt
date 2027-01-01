package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.example.model.EpgSourceKind
import com.example.model.EpgUiState
import com.example.ui.playlist.EpgSettingsDialog
import com.example.ui.theme.MyIptvTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpgDialogFocusRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun tvEpgDialog_dpadUpAndDownEscapeUrlField_andClearRefocusesInput() {
        var input by mutableStateOf("https://old.example.com/guide.xml")
        var pastedUrl = "https://new.example.com/epg.xml.gz"

        composeTestRule.setContent {
            MyIptvTheme {
                EpgSettingsDialog(
                    isTvLayout = true,
                    epgSourceKind = EpgSourceKind.MANUAL,
                    epgState = EpgUiState.Idle,
                    manualEpgUrl = "https://old.example.com/guide.xml",
                    manualEpgUrlInput = input,
                    onManualEpgUrlInputChange = { input = it },
                    onClearManualEpgUrlInput = { input = "" },
                    onPasteManualEpgUrl = { input = pastedUrl },
                    onSaveAndLoad = {},
                    onClearSavedManual = {},
                    onRefresh = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.waitForIdle()

        // Field initially receives focus on TV layout
        composeTestRule.onNodeWithTag("epg_url_input").assertIsFocused()

        // DirectionDown must escape the non-empty URL field instead of staying trapped
        composeTestRule.onNodeWithTag("epg_url_input").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("epg_url_input").assertIsNotFocused()

        // Clear chip is visible when URL is non-empty; clicking it clears and returns focus to input
        composeTestRule.onNodeWithTag("epg_helper_clear").performClick()
        composeTestRule.mainClock.advanceTimeBy(80L)
        composeTestRule.waitForIdle()
        assertEquals("", input)
        composeTestRule.onNodeWithTag("epg_url_input").assertIsFocused()

        // DirectionUp escapes to the saved URL row remove button, then up to the Close button
        composeTestRule.onNodeWithTag("epg_url_input").performKeyInput {
            pressKey(Key.DirectionUp)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("epg_remove_url_0").assertIsFocused()

        composeTestRule.onNodeWithTag("epg_remove_url_0").performKeyInput {
            pressKey(Key.DirectionUp)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("epg_dialog_close_button").assertIsFocused()

        // Paste helper sets the new URL
        composeTestRule.onNodeWithTag("epg_helper_paste").performClick()
        composeTestRule.waitForIdle()
        assertEquals(pastedUrl, input)
    }

    @Test
    fun tvEpgDialog_focusesCloseButtonWhileLoading() {
        composeTestRule.setContent {
            MyIptvTheme {
                EpgSettingsDialog(
                    isTvLayout = true,
                    epgSourceKind = EpgSourceKind.MANUAL,
                    epgState = EpgUiState.Loading,
                    manualEpgUrl = "https://example.com/guide.xml",
                    manualEpgUrlInput = "https://example.com/guide.xml",
                    onManualEpgUrlInputChange = {},
                    onClearManualEpgUrlInput = {},
                    onPasteManualEpgUrl = {},
                    onSaveAndLoad = {},
                    onClearSavedManual = {},
                    onRefresh = {},
                    onDismiss = {},
                )
            }
        }

        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("epg_dialog_close_button").assertIsFocused()
    }
}
