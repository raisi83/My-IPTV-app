package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import com.example.model.Channel
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.model.StreamSourceStats
import com.example.model.StreamType
import com.example.storage.ChannelSourceStore
import com.example.ui.player.ServerPickerDialog
import com.example.ui.playlist.ChannelSourcesDialog
import com.example.ui.tv.TestAllServersDialog
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files
import java.util.Base64

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiSourceTvFocusRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun fakeEncrypt(plain: String): String =
        "enc:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))

    private fun fakeDecrypt(stored: String): String =
        if (stored.startsWith("enc:")) String(Base64.getDecoder().decode(stored.removePrefix("enc:")), Charsets.UTF_8) else stored

    private val sampleChannel = Channel(
        id = "tv1",
        name = "Sample News",
        streamUrl = "https://primary.example.com/news.m3u8",
        logoUrl = null,
        groupTitle = "News",
        streamType = StreamType.HLS,
    )

    @Test
    fun serverPickerDialogFocusesFirstRowAndSelectsViaDpad() {
        var selectedId: String? = null
        val sources = listOf(
            StreamSourceEntry("primary", "https://primary.example.com/news.m3u8", "Main", StreamSourcePriority.PRIMARY, "1080p", true),
            StreamSourceEntry("backup", "https://backup.example.com/news.m3u8", "Backup", StreamSourcePriority.BACKUP, "720p", false),
        )
        val stats = mapOf(
            "primary" to StreamSourceStats(StreamSourceHealth.ONLINE, lastLatencyMs = 120L, detectedQuality = "1080p", failureCount = 0),
            "backup" to StreamSourceStats(StreamSourceHealth.SLOW, lastLatencyMs = 2400L, detectedQuality = "720p", failureCount = 2),
        )

        composeRule.setContent {
            MaterialTheme {
                ServerPickerDialog(
                    channelName = sampleChannel.name,
                    sources = sources,
                    activeSourceId = "primary",
                    lastSuccessfulSourceId = "primary",
                    statsBySourceId = stats,
                    testingSourceIds = emptySet(),
                    onSelectSource = { selectedId = it.id },
                    onTestAll = {},
                    onOpenManage = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_picker_row_0").assertIsFocused()

        // Navigate down to backup and confirm with OK/Enter
        composeRule.onNodeWithTag("server_picker_row_0").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithTag("server_picker_row_1").assertIsFocused()
        composeRule.onNodeWithTag("server_picker_row_1").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        assertEquals("backup", selectedId)
    }

    @Test
    fun channelSourcesDialogKeepsKeyboardClosedUntilOkPressed() {
        val dir = Files.createTempDirectory("ch_src_ui").toFile()
        var imeStartCount = 0
        try {
            val store = ChannelSourceStore(dir, ::fakeEncrypt, ::fakeDecrypt)
            store.addSource(sampleChannel, "https://backup.example.com/news.m3u8", "Backup Server", StreamSourcePriority.BACKUP)

            composeRule.setContent {
                MaterialTheme {
                    InterceptPlatformTextInput(
                        interceptor = { _, _ ->
                            imeStartCount += 1
                            awaitCancellation()
                        },
                    ) {
                        ChannelSourcesDialog(
                            channel = sampleChannel,
                            sourceStore = store,
                            onDismiss = {},
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("channel_sources_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("channel_source_item_0").assertIsDisplayed()
            composeRule.onNodeWithTag("channel_source_item_1").assertIsDisplayed()
            assertEquals("Keyboard must stay closed on dialog open", 0, imeStartCount)

            // Scroll URL field into view and confirm keyboard still must NOT open before OK/Enter
            composeRule.onNodeWithTag("channel_source_url_input").performScrollTo()
            composeRule.onNodeWithTag("channel_source_url_input").assertIsDisplayed()
            assertEquals("Keyboard must stay closed before OK/Enter", 0, imeStartCount)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun testAllServersDialogDisplaysConfiguredChannelsAndStartButton() {
        val dir = Files.createTempDirectory("test_all_ui").toFile()
        try {
            val store = ChannelSourceStore(dir, ::fakeEncrypt, ::fakeDecrypt)
            store.addSource(sampleChannel, "https://backup.example.com/news.m3u8", "Backup", StreamSourcePriority.BACKUP)

            composeRule.setContent {
                MaterialTheme {
                    TestAllServersDialog(
                        sourceStore = store,
                        onDismiss = {},
                    )
                }
            }

            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("test_all_servers_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("test_all_servers_start_button").assertIsDisplayed()
            composeRule.onNodeWithTag("test_all_servers_start_button").assertIsFocused()
            composeRule.onNodeWithTag("test_all_servers_close_button").performClick()
        } finally {
            dir.deleteRecursively()
        }
    }
}
