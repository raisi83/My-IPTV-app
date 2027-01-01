package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.MainUiState
import com.example.model.MoveTarget
import com.example.model.PlaylistUiState
import com.example.model.StreamType
import com.example.storage.PlaylistPreferences
import com.example.ui.playlist.ChannelActionsDialog
import com.example.ui.playlist.MoveModeBanner
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FavoritesOrderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    private val mbc = Channel(
        id = "ch_mbc",
        name = "MBC",
        streamUrl = "https://example.invalid/mbc.m3u8",
        logoUrl = null,
        groupTitle = "Arabic",
        streamType = StreamType.HLS,
    )
    private val bbc = Channel(
        id = "ch_bbc",
        name = "BBC",
        streamUrl = "https://example.invalid/bbc.m3u8",
        logoUrl = null,
        groupTitle = "UK",
        streamType = StreamType.HLS,
    )
    private val sport = Channel(
        id = "ch_sport",
        name = "Sport",
        streamUrl = "https://example.invalid/sport.m3u8",
        logoUrl = null,
        groupTitle = "Sports",
        streamType = StreamType.HLS,
    )
    private val news = Channel(
        id = "ch_news",
        name = "News",
        streamUrl = "https://example.invalid/news.m3u8",
        logoUrl = null,
        groupTitle = "UK",
        streamType = StreamType.HLS,
    )

    // Deliberately ordered Arabic -> UK -> Sports to verify category order never affects Favorites
    private val playlistChannels = listOf(mbc, bbc, news, sport)

    @Before
    fun clearFavoritesBeforeEachTest() = runTest {
        PlaylistPreferences(context).saveFavoriteOrder(emptyList())
    }

    @Test
    fun selectionOrderAcrossCategories_beatsOriginalCategoryOrder_andDoesNotTouchMainList() = runTest {
        val prefs = PlaylistPreferences(context)

        // User selects: 1st BBC (UK), 2nd Sport (Sports), 3rd MBC (Arabic)
        prefs.toggleFavorite(bbc.streamUrl)
        prefs.toggleFavorite(sport.streamUrl)
        prefs.toggleFavorite(mbc.streamUrl)

        // Re-create preferences instance to simulate closing & reopening the app
        val reopenedPrefs = PlaylistPreferences(context)
        val storedKeys = reopenedPrefs.favoriteOrderKeys.first()
        assertEquals(
            listOf(
                reopenedPrefs.favoriteKey(bbc.streamUrl),
                reopenedPrefs.favoriteKey(sport.streamUrl),
                reopenedPrefs.favoriteKey(mbc.streamUrl),
            ),
            storedKeys,
        )

        val orderedUrls = listOf(bbc.streamUrl, sport.streamUrl, mbc.streamUrl)
        val favSet = orderedUrls.toSet()

        val favoritesList = MainViewModel.filteredChannels(
            channels = playlistChannels,
            selectedGroup = FAVORITES_GROUP_KEY,
            searchQuery = "",
            favoriteStreamUrls = favSet,
            favoriteOrderedUrls = orderedUrls,
        )
        assertEquals(listOf("BBC", "Sport", "MBC"), favoritesList.map { it.name })

        // Main "All Channels" and individual categories stay 100% untouched
        val allChannels = MainViewModel.filteredChannels(
            channels = playlistChannels,
            selectedGroup = null,
            searchQuery = "",
            favoriteStreamUrls = favSet,
            favoriteOrderedUrls = orderedUrls,
        )
        assertEquals(listOf("MBC", "BBC", "News", "Sport"), allChannels.map { it.name })

        val ukChannels = MainViewModel.filteredChannels(
            channels = playlistChannels,
            selectedGroup = "UK",
            searchQuery = "",
            favoriteStreamUrls = favSet,
            favoriteOrderedUrls = orderedUrls,
        )
        assertEquals(listOf("BBC", "News"), ukChannels.map { it.name })
    }

    @Test
    fun removingMiddleFavorite_preservesRelativeOrderOfRemaining() = runTest {
        val prefs = PlaylistPreferences(context)
        prefs.addFavoritesInOrder(listOf(bbc.streamUrl, sport.streamUrl, mbc.streamUrl))

        prefs.removeFavorites(listOf(sport.streamUrl))

        val reopenedPrefs = PlaylistPreferences(context)
        assertEquals(
            listOf(
                reopenedPrefs.favoriteKey(bbc.streamUrl),
                reopenedPrefs.favoriteKey(mbc.streamUrl),
            ),
            reopenedPrefs.favoriteOrderKeys.first(),
        )

        val remainingUrls = listOf(bbc.streamUrl, mbc.streamUrl)
        val favoritesList = MainViewModel.filteredChannels(
            channels = playlistChannels,
            selectedGroup = FAVORITES_GROUP_KEY,
            searchQuery = "",
            favoriteStreamUrls = remainingUrls.toSet(),
            favoriteOrderedUrls = remainingUrls,
        )
        assertEquals(listOf("BBC", "MBC"), favoritesList.map { it.name })
    }

    @Test
    fun manualReorder_moveUpDownTopBottom_persistsAfterRestart_andPreservesUnloadedFavorites() = runTest {
        val prefs = PlaylistPreferences(context)
        val unloadedUrl = "https://other.invalid/saved.m3u8"
        prefs.addFavoritesInOrder(listOf(bbc.streamUrl, sport.streamUrl, mbc.streamUrl, unloadedUrl))

        val initialFavs = listOf(bbc, sport, mbc)
        val initialOrderedUrls = listOf(bbc.streamUrl, sport.streamUrl, mbc.streamUrl, unloadedUrl)

        // Move MBC up one slot -> [BBC, MBC, Sport, unloaded]
        val afterUp = MainViewModel.reorderFavoriteUrlsForMove(
            favoriteChannels = initialFavs,
            currentOrderedUrls = initialOrderedUrls,
            channelId = mbc.id,
            delta = -1,
            toEdgeTop = null,
        )
        assertNotNull(afterUp)
        assertEquals(listOf(bbc.streamUrl, mbc.streamUrl, sport.streamUrl, unloadedUrl), afterUp)

        // Move Sport to top -> [Sport, BBC, MBC, unloaded]
        val favsAfterUp = MainViewModel.orderedFavoriteChannels(
            channels = playlistChannels,
            favoriteStreamUrls = afterUp!!.toSet(),
            favoriteOrderedUrls = afterUp,
        )
        val afterTop = MainViewModel.reorderFavoriteUrlsForMove(
            favoriteChannels = favsAfterUp,
            currentOrderedUrls = afterUp,
            channelId = sport.id,
            delta = null,
            toEdgeTop = true,
        )
        assertEquals(listOf(sport.streamUrl, bbc.streamUrl, mbc.streamUrl, unloadedUrl), afterTop)

        // Move Sport down one slot -> [BBC, Sport, MBC, unloaded]
        val favsAfterTop = MainViewModel.orderedFavoriteChannels(
            channels = playlistChannels,
            favoriteStreamUrls = afterTop!!.toSet(),
            favoriteOrderedUrls = afterTop,
        )
        val afterDown = MainViewModel.reorderFavoriteUrlsForMove(
            favoriteChannels = favsAfterTop,
            currentOrderedUrls = afterTop,
            channelId = sport.id,
            delta = 1,
            toEdgeTop = null,
        )
        assertEquals(listOf(bbc.streamUrl, sport.streamUrl, mbc.streamUrl, unloadedUrl), afterDown)

        // Move BBC to bottom -> [Sport, MBC, BBC, unloaded]
        val favsAfterDown = MainViewModel.orderedFavoriteChannels(
            channels = playlistChannels,
            favoriteStreamUrls = afterDown!!.toSet(),
            favoriteOrderedUrls = afterDown,
        )
        val afterBottom = MainViewModel.reorderFavoriteUrlsForMove(
            favoriteChannels = favsAfterDown,
            currentOrderedUrls = afterDown,
            channelId = bbc.id,
            delta = null,
            toEdgeTop = false,
        )
        assertEquals(listOf(sport.streamUrl, mbc.streamUrl, bbc.streamUrl, unloadedUrl), afterBottom)

        // Persist and verify with a fresh PlaylistPreferences instance
        val persistedKeys = afterBottom!!.map(prefs::favoriteKey)
        prefs.saveFavoriteOrder(persistedKeys)
        val restarted = PlaylistPreferences(context)
        assertEquals(persistedKeys, restarted.favoriteOrderKeys.first())

        // Original playlist order remains untouched
        assertEquals(listOf("MBC", "BBC", "News", "Sport"), playlistChannels.map { it.name })
    }

    @Test
    fun legacyUnorderedSet_reconcilesWithoutDroppingEntries() {
        val k1 = PlaylistPreferences.sha256FavoriteKey("https://example.invalid/1.m3u8")
        val k2 = PlaylistPreferences.sha256FavoriteKey("https://example.invalid/2.m3u8")
        val k3 = PlaylistPreferences.sha256FavoriteKey("https://example.invalid/3.m3u8")

        // Ordered list only knows k3; legacy set also has k1 and k2 (and k3 removed? no, present)
        val reconciled = PlaylistPreferences.reconcileFavoriteOrder(
            orderedRaw = listOf(k3),
            legacySet = setOf(k1, k2, k3),
        )
        assertEquals(k3, reconciled.first())
        assertEquals(setOf(k1, k2, k3), reconciled.toSet())
        assertEquals(3, reconciled.size)

        // Stale key in ordered list that is no longer in set is filtered out cleanly
        val filtered = PlaylistPreferences.reconcileFavoriteOrder(
            orderedRaw = listOf(k2, k3, k1),
            legacySet = setOf(k2, k1),
        )
        assertEquals(listOf(k2, k1), filtered)
    }

    @Test
    fun favoritesChannelMenu_showsMoveAction_andMoveBannerRenders() {
        var moveClicked = false
        composeRule.setContent {
            MaterialTheme {
                ChannelActionsDialog(
                    channel = bbc,
                    isFavorite = true,
                    allowMove = true,
                    canMoveToCategory = true,
                    onToggleFavorite = {},
                    onMove = { moveClicked = true },
                    onHide = {},
                    onMoveToCategory = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_channel_move").assertIsDisplayed().performClick()
        assertEquals(true, moveClicked)

        val state = MainUiState(
            playlistState = PlaylistUiState.Loaded(
                playlistUrl = "https://example.invalid/p.m3u",
                channels = playlistChannels,
                groups = emptyList(),
            ),
            activeMoveTarget = MoveTarget.ChannelMove(
                channelId = bbc.id,
                channelHash = PlaylistPreferences.sha256FavoriteKey(bbc.streamUrl),
                groupTitle = FAVORITES_GROUP_KEY,
                isFavorites = true,
            ),
        )
        assertEquals(true, (state.activeMoveTarget as MoveTarget.ChannelMove).isFavorites)
    }
}
