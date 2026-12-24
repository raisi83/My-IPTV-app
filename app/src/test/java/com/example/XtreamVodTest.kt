package com.example

import com.example.model.MovieItem
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SeriesItem
import com.example.model.SeriesSeason
import com.example.model.VodContentType
import com.example.model.VodPlaybackRequest
import com.example.model.VodProgressEntry
import com.example.model.XtreamCredentials
import com.example.network.XtreamVodClient
import com.example.storage.VodProgressStore
import com.example.viewmodel.VodViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class XtreamVodTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val client = XtreamVodClient()

    private val credentials = XtreamCredentials(
        serverUrl = "https://panel.example.com:8443/",
        username = "alice user",
        password = "s3cr3t/password",
    )

    @Test
    fun parseCategories_readsValidItemsAndSkipsInvalid() {
        val json = """
            [
              {"category_id": "10", "category_name": "Action"},
              {"category_id": "20", "category_name": "فیلم ایرانی"},
              {"category_id": "", "category_name": "Missing Id"},
              {"category_id": "30", "category_name": "null"}
            ]
        """.trimIndent()

        val categories = client.parseCategories(json)

        assertEquals(2, categories.size)
        assertEquals("10", categories[0].id)
        assertEquals("Action", categories[0].name)
        assertEquals("20", categories[1].id)
        assertEquals("فیلم ایرانی", categories[1].name)
    }

    @Test
    fun parseVodStreams_extractsFieldsSanitizesExtensionAndFiltersPosters() {
        val json = """
            [
              {
                "stream_id": 501,
                "name": "Inception",
                "stream_icon": "https://cdn.example.com/inception.jpg",
                "rating": "8.8000",
                "releaseDate": "2010-07-16",
                "container_extension": ".MKV",
                "category_id": "10"
              },
              {
                "stream_id": 502,
                "name": "Bad Poster & Ext",
                "stream_icon": "file:///etc/passwd",
                "rating_5based": "4.0",
                "container_extension": "mp4;rm -rf"
              }
            ]
        """.trimIndent()

        val movies = client.parseVodStreams(json, fallbackCategoryId = "99")

        assertEquals(2, movies.size)
        assertEquals("501", movies[0].id)
        assertEquals("https://cdn.example.com/inception.jpg", movies[0].posterUrl)
        assertEquals("8.8", movies[0].rating)
        assertEquals("2010", movies[0].year)
        assertEquals("mkv", movies[0].containerExtension)
        assertEquals("10", movies[0].categoryId)

        assertEquals("502", movies[1].id)
        assertNull(movies[1].posterUrl)
        assertEquals("4", movies[1].rating)
        assertEquals("mp4", movies[1].containerExtension)
        assertEquals("99", movies[1].categoryId)
    }

    @Test
    fun parseVodInfo_mergesDetailsWithFallback() {
        val fallback = MovieItem(
            id = "501",
            name = "Inception",
            categoryId = "10",
            posterUrl = "https://cdn.example.com/small.jpg",
            rating = "8.5",
            year = "2010",
            containerExtension = "mp4",
        )
        val json = """
            {
              "info": {
                "movie_image": "https://cdn.example.com/big.jpg",
                "plot": "A thief enters dreams.",
                "releasedate": "2010-07-16",
                "rating": "8.8",
                "duration": "02:28:00",
                "genre": "Sci-Fi",
                "director": "Christopher Nolan"
              },
              "movie_data": {
                "name": "Inception (2010)",
                "container_extension": "mkv"
              }
            }
        """.trimIndent()

        val details = client.parseVodInfo(json, fallback)

        assertEquals("501", details.id)
        assertEquals("Inception (2010)", details.name)
        assertEquals("https://cdn.example.com/big.jpg", details.posterUrl)
        assertEquals("A thief enters dreams.", details.description)
        assertEquals("2010", details.year)
        assertEquals("8.8", details.rating)
        assertEquals("02:28:00", details.duration)
        assertEquals("Sci-Fi", details.genre)
        assertEquals("Christopher Nolan", details.director)
        assertEquals("mkv", details.containerExtension)
    }

    @Test
    fun parseSeriesListAndInfo_sortsSeasonsAndEpisodes() {
        val listJson = """
            [
              {
                "series_id": 77,
                "name": "Dark",
                "cover": "https://cdn.example.com/dark.jpg",
                "rating": "8.7",
                "releaseDate": "2017-12-01",
                "plot": "Time travel mystery.",
                "category_id": "5"
              }
            ]
        """.trimIndent()
        val seriesList = client.parseSeriesList(listJson, fallbackCategoryId = "1")
        assertEquals(1, seriesList.size)
        val series = seriesList.first()
        assertEquals("77", series.id)
        assertEquals("2017", series.year)

        val infoJson = """
            {
              "info": {
                "name": "Dark",
                "cover": "https://cdn.example.com/dark_big.jpg",
                "genre": "Thriller"
              },
              "seasons": [
                {"season_number": 2, "name": "Cycle Two"},
                {"season_number": 1, "name": "Cycle One"}
              ],
              "episodes": {
                "2": [
                  {"id": "201", "episode_num": 1, "title": "Beginnings", "container_extension": "mkv"}
                ],
                "1": [
                  {"id": "102", "episode_num": 2, "title": "Lies", "container_extension": "mp4"},
                  {"id": "101", "episode_num": 1, "title": "Secrets", "container_extension": "mp4"}
                ]
              }
            }
        """.trimIndent()

        val details = client.parseSeriesInfo(infoJson, series)
        assertEquals(2, details.seasons.size)
        assertEquals(1, details.seasons[0].seasonNumber)
        assertEquals("Cycle One", details.seasons[0].name)
        assertEquals(listOf("101", "102"), details.seasons[0].episodes.map { it.id })
        assertEquals(2, details.seasons[1].seasonNumber)
        assertEquals("Cycle Two", details.seasons[1].name)
        assertEquals(listOf("201"), details.seasons[1].episodes.map { it.id })
    }

    @Test
    fun buildStreamUrls_encodesCredentialsAndRejectsTraversal() {
        val movieUrl = client.buildMovieStreamUrl(credentials, "501", "MKV")
        assertNotNull(movieUrl)
        assertEquals(
            "https://panel.example.com:8443/movie/alice%20user/s3cr3t%2Fpassword/501.mkv",
            movieUrl,
        )

        val episodeUrl = client.buildEpisodeStreamUrl(credentials, "901", "bad/ext")
        assertNotNull(episodeUrl)
        assertEquals(
            "https://panel.example.com:8443/series/alice%20user/s3cr3t%2Fpassword/901.mp4",
            episodeUrl,
        )

        assertNull(client.buildMovieStreamUrl(credentials, "../secret", "mp4"))
        assertNull(client.buildEpisodeStreamUrl(credentials, "12/34", "mp4"))
    }

    @Test
    fun findNextEpisode_crossesSeasonBoundariesAndStopsAtEnd() {
        val ep1 = SeriesEpisode("101", "77", 1, 1, "S1E1", null, null, null, null, "mp4")
        val ep2 = SeriesEpisode("102", "77", 1, 2, "S1E2", null, null, null, null, "mp4")
        val ep3 = SeriesEpisode("201", "77", 2, 1, "S2E1", null, null, null, null, "mp4")
        val details = SeriesDetails(
            id = "77",
            name = "Show",
            categoryId = "1",
            posterUrl = null,
            description = null,
            year = null,
            rating = null,
            genre = null,
            seasons = listOf(
                SeriesSeason(2, null, listOf(ep3)),
                SeriesSeason(1, null, listOf(ep2, ep1)),
            ),
        )

        assertEquals("102", VodViewModel.findNextEpisode(details, ep1)?.id)
        assertEquals("201", VodViewModel.findNextEpisode(details, ep2)?.id)
        assertNull(VodViewModel.findNextEpisode(details, ep3))
    }

    @Test
    fun progressStore_persistsPerAccountAndDropsUnsafeUrls() {
        val dir = tempFolder.newFolder("vod_progress")
        val store = VodProgressStore(dir)
        val accountKey = store.computeAccountKey(credentials)
        assertTrue(accountKey.matches(Regex("^[0-9a-f]{64}$")))

        // Path traversal / invalid keys must be rejected
        assertFalse(store.saveAll("../escape", emptyMap()))
        assertTrue(store.loadAll("../escape").isEmpty())

        val safeMovie = VodProgressEntry(
            contentType = VodContentType.MOVIE,
            contentId = "501",
            title = "Inception",
            posterUrl = "https://cdn.example.com/posters/501.jpg",
            containerExtension = "mkv",
            positionMs = 120_000L,
            durationMs = 600_000L,
            updatedAtMs = 1_700_000_000_000L,
            completed = false,
        )
        val unsafePosterEpisode = VodProgressEntry(
            contentType = VodContentType.EPISODE,
            contentId = "101",
            title = "Secrets",
            posterUrl = "https://panel.example.com/movie/user/s3cr3t/101.jpg?password=leak",
            containerExtension = "mp4",
            positionMs = 60_000L,
            durationMs = 300_000L,
            updatedAtMs = 1_700_000_001_000L,
            completed = false,
            seriesId = "77",
            seriesTitle = "Dark",
            seasonNumber = 1,
            episodeNumber = 1,
        )

        val entries = mapOf(
            safeMovie.progressKey to safeMovie,
            unsafePosterEpisode.progressKey to unsafePosterEpisode,
        )
        assertTrue(store.saveAll(accountKey, entries))

        val rawJson = File(dir, "$accountKey.json").readText(Charsets.UTF_8)
        assertFalse(rawJson.contains("s3cr3t"))
        assertFalse(rawJson.contains("password="))
        assertFalse(rawJson.contains("/movie/"))

        val loaded = store.loadAll(accountKey)
        assertEquals(2, loaded.size)
        assertEquals("https://cdn.example.com/posters/501.jpg", loaded[safeMovie.progressKey]?.posterUrl)
        assertEquals(120_000L, loaded[safeMovie.progressKey]?.positionMs)
        assertNull(loaded[unsafePosterEpisode.progressKey]?.posterUrl)
        assertEquals("77", loaded[unsafePosterEpisode.progressKey]?.seriesId)
    }

    @Test
    fun playbackRequest_toStringRedactsStreamUrl() {
        val secretUrl = "https://panel.example.com/movie/alice/super_secret/501.mkv"
        val request = VodPlaybackRequest(
            contentType = VodContentType.MOVIE,
            contentId = "501",
            title = "Inception",
            subtitle = null,
            posterUrl = null,
            containerExtension = "mkv",
            streamUrl = secretUrl,
            startPositionMs = 45_000L,
        )

        val text = request.toString()
        assertFalse(text.contains("super_secret"))
        assertFalse(text.contains(secretUrl))
        assertTrue(text.contains("501"))
    }
}
