package com.example.network

import com.example.model.MovieDetails
import com.example.model.MovieItem
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SeriesItem
import com.example.model.SeriesSeason
import com.example.model.VodCategory
import com.example.model.VodErrorKind
import com.example.model.XtreamCredentials
import com.example.parser.M3uParser
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

sealed interface VodApiResult<out T> {
    data class Success<T>(val data: T) : VodApiResult<T>
    data class Failure(val kind: VodErrorKind) : VodApiResult<Nothing>
}

/**
 * Fetches Xtream Codes Movies and Series catalogs lazily per category and on-demand details.
 * Never logs credentials, API URLs, or generated stream URLs.
 */
class XtreamVodClient(
    private val httpClient: OkHttpClient = HttpClientProvider.client,
) {
    suspend fun getVodCategories(credentials: XtreamCredentials): VodApiResult<List<VodCategory>> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(baseUrl, credentials, ACTION_GET_VOD_CATEGORIES)
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val categories = withContext(Dispatchers.Default) { parseCategories(body) }
        return if (categories.isEmpty()) {
            VodApiResult.Failure(VodErrorKind.EMPTY)
        } else {
            VodApiResult.Success(categories)
        }
    }

    suspend fun getVodStreamsByCategory(
        credentials: XtreamCredentials,
        categoryId: String,
    ): VodApiResult<List<MovieItem>> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(
            baseUrl = baseUrl,
            credentials = credentials,
            action = ACTION_GET_VOD_STREAMS,
            extraParams = mapOf("category_id" to categoryId),
        )
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val movies = withContext(Dispatchers.Default) { parseVodStreams(body, categoryId) }
        return VodApiResult.Success(movies)
    }

    suspend fun getVodInfo(
        credentials: XtreamCredentials,
        movie: MovieItem,
    ): VodApiResult<MovieDetails> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(
            baseUrl = baseUrl,
            credentials = credentials,
            action = ACTION_GET_VOD_INFO,
            extraParams = mapOf("vod_id" to movie.id),
        )
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val details = withContext(Dispatchers.Default) { parseVodInfo(body, movie) }
        return VodApiResult.Success(details)
    }

    suspend fun getSeriesCategories(credentials: XtreamCredentials): VodApiResult<List<VodCategory>> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(baseUrl, credentials, ACTION_GET_SERIES_CATEGORIES)
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val categories = withContext(Dispatchers.Default) { parseCategories(body) }
        return if (categories.isEmpty()) {
            VodApiResult.Failure(VodErrorKind.EMPTY)
        } else {
            VodApiResult.Success(categories)
        }
    }

    suspend fun getSeriesByCategory(
        credentials: XtreamCredentials,
        categoryId: String,
    ): VodApiResult<List<SeriesItem>> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(
            baseUrl = baseUrl,
            credentials = credentials,
            action = ACTION_GET_SERIES,
            extraParams = mapOf("category_id" to categoryId),
        )
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val list = withContext(Dispatchers.Default) { parseSeriesList(body, categoryId) }
        return VodApiResult.Success(list)
    }

    suspend fun getSeriesInfo(
        credentials: XtreamCredentials,
        series: SeriesItem,
    ): VodApiResult<SeriesDetails> {
        val baseUrl = validateBaseUrl(credentials) ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val url = buildApiUrl(
            baseUrl = baseUrl,
            credentials = credentials,
            action = ACTION_GET_SERIES_INFO,
            extraParams = mapOf("series_id" to series.id),
        )
        val body = withContext(Dispatchers.IO) { fetchJson(url) }
            ?: return VodApiResult.Failure(VodErrorKind.NETWORK)
        val details = withContext(Dispatchers.Default) { parseSeriesInfo(body, series) }
        return VodApiResult.Success(details)
    }

    /**
     * Builds a movie stream URL on demand in memory. Never log or persist the returned string.
     */
    fun buildMovieStreamUrl(
        credentials: XtreamCredentials,
        vodId: String,
        containerExtension: String,
    ): String? {
        val baseUrl = validateBaseUrl(credentials) ?: return null
        val safeId = vodId.trim().takeIf { it.isNotEmpty() && !it.contains("/") } ?: return null
        val safeExt = sanitizeExtension(containerExtension)
        return baseUrl.newBuilder()
            .addPathSegment("movie")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment("$safeId.$safeExt")
            .build()
            .toString()
    }

    /**
     * Builds a series episode stream URL on demand in memory. Never log or persist the returned string.
     */
    fun buildEpisodeStreamUrl(
        credentials: XtreamCredentials,
        episodeId: String,
        containerExtension: String,
    ): String? {
        val baseUrl = validateBaseUrl(credentials) ?: return null
        val safeId = episodeId.trim().takeIf { it.isNotEmpty() && !it.contains("/") } ?: return null
        val safeExt = sanitizeExtension(containerExtension)
        return baseUrl.newBuilder()
            .addPathSegment("series")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment("$safeId.$safeExt")
            .build()
            .toString()
    }

    internal fun parseCategories(body: String): List<VodCategory> {
        val array = try {
            JSONArray(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "Failed to parse VOD categories", e)
            return emptyList()
        }
        val list = ArrayList<VodCategory>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.cleanString("category_id") ?: continue
            val name = obj.cleanString("category_name") ?: continue
            list.add(VodCategory(id = id, name = name))
        }
        return list
    }

    internal fun parseVodStreams(body: String, fallbackCategoryId: String): List<MovieItem> {
        val array = try {
            JSONArray(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "Failed to parse VOD streams", e)
            return emptyList()
        }
        val list = ArrayList<MovieItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.cleanString("stream_id") ?: continue
            val name = obj.cleanString("name") ?: continue
            val poster = obj.cleanString("stream_icon")?.takeIf { M3uParser.isValidHttpUrl(it) }
            val rating = obj.cleanString("rating")
                ?: obj.cleanString("rating_5based")
            val year = obj.cleanString("year")
                ?: extractYear(obj.cleanString("releaseDate"))
                ?: extractYear(obj.cleanString("releasedate"))
            val ext = sanitizeExtension(obj.cleanString("container_extension"))
            val categoryId = obj.cleanString("category_id") ?: fallbackCategoryId
            list.add(
                MovieItem(
                    id = id,
                    name = name,
                    categoryId = categoryId,
                    posterUrl = poster,
                    rating = normalizeRating(rating),
                    year = year,
                    containerExtension = ext,
                )
            )
        }
        return list
    }

    internal fun parseVodInfo(body: String, fallback: MovieItem): MovieDetails {
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "Failed to parse VOD movie info", e)
            return MovieDetails(
                id = fallback.id,
                name = fallback.name,
                categoryId = fallback.categoryId,
                posterUrl = fallback.posterUrl,
                description = null,
                year = fallback.year,
                rating = fallback.rating,
                duration = null,
                genre = null,
                director = null,
                containerExtension = fallback.containerExtension,
            )
        }

        val info = root.optJSONObject("info")
        val movieData = root.optJSONObject("movie_data")

        val title = movieData?.cleanString("name")
            ?: info?.cleanString("name")
            ?: fallback.name
        val poster = info?.cleanString("movie_image")?.takeIf { M3uParser.isValidHttpUrl(it) }
            ?: info?.cleanString("cover_big")?.takeIf { M3uParser.isValidHttpUrl(it) }
            ?: fallback.posterUrl
        val plot = info?.cleanString("plot")
            ?: info?.cleanString("description")
        val year = info?.cleanString("releasedate")?.let(::extractYear)
            ?: info?.cleanString("release_date")?.let(::extractYear)
            ?: info?.cleanString("year")
            ?: fallback.year
        val rating = normalizeRating(
            info?.cleanString("rating")
                ?: info?.cleanString("rating_5based")
                ?: fallback.rating
        )
        val duration = info?.cleanString("duration")
        val genre = info?.cleanString("genre")
        val director = info?.cleanString("director")
        val ext = sanitizeExtension(
            movieData?.cleanString("container_extension") ?: fallback.containerExtension
        )

        return MovieDetails(
            id = fallback.id,
            name = title,
            categoryId = fallback.categoryId,
            posterUrl = poster,
            description = plot,
            year = year,
            rating = rating,
            duration = duration,
            genre = genre,
            director = director,
            containerExtension = ext,
        )
    }

    internal fun parseSeriesList(body: String, fallbackCategoryId: String): List<SeriesItem> {
        val array = try {
            JSONArray(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "Failed to parse series list", e)
            return emptyList()
        }
        val list = ArrayList<SeriesItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.cleanString("series_id") ?: continue
            val name = obj.cleanString("name") ?: continue
            val poster = obj.cleanString("cover")?.takeIf { M3uParser.isValidHttpUrl(it) }
            val rating = normalizeRating(
                obj.cleanString("rating") ?: obj.cleanString("rating_5based")
            )
            val year = obj.cleanString("year")
                ?: extractYear(obj.cleanString("releaseDate"))
                ?: extractYear(obj.cleanString("release_date"))
            val plot = obj.cleanString("plot")
            val categoryId = obj.cleanString("category_id") ?: fallbackCategoryId
            list.add(
                SeriesItem(
                    id = id,
                    name = name,
                    categoryId = categoryId,
                    posterUrl = poster,
                    rating = rating,
                    year = year,
                    plot = plot,
                )
            )
        }
        return list
    }

    internal fun parseSeriesInfo(body: String, fallback: SeriesItem): SeriesDetails {
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "Failed to parse series details", e)
            return SeriesDetails(
                id = fallback.id,
                name = fallback.name,
                categoryId = fallback.categoryId,
                posterUrl = fallback.posterUrl,
                description = fallback.plot,
                year = fallback.year,
                rating = fallback.rating,
                genre = null,
                seasons = emptyList(),
            )
        }

        val info = root.optJSONObject("info")
        val title = info?.cleanString("name") ?: fallback.name
        val poster = info?.cleanString("cover")?.takeIf { M3uParser.isValidHttpUrl(it) }
            ?: fallback.posterUrl
        val plot = info?.cleanString("plot") ?: fallback.plot
        val year = info?.cleanString("releaseDate")?.let(::extractYear)
            ?: info?.cleanString("release_date")?.let(::extractYear)
            ?: info?.cleanString("year")
            ?: fallback.year
        val rating = normalizeRating(
            info?.cleanString("rating") ?: info?.cleanString("rating_5based") ?: fallback.rating
        )
        val genre = info?.cleanString("genre")

        val seasonNames = HashMap<Int, String>()
        val seasonsArray = root.optJSONArray("seasons")
        if (seasonsArray != null) {
            for (i in 0 until seasonsArray.length()) {
                val sObj = seasonsArray.optJSONObject(i) ?: continue
                val num = sObj.optInt("season_number", -1)
                val sName = sObj.cleanString("name")
                if (num >= 0 && sName != null) {
                    seasonNames[num] = sName
                }
            }
        }

        val episodesObj = root.optJSONObject("episodes")
        val seasonList = mutableListOf<SeriesSeason>()
        if (episodesObj != null) {
            val keys = episodesObj.keys().asSequence().toList()
                .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
            for (key in keys) {
                val epArray = episodesObj.optJSONArray(key) ?: continue
                val seasonNum = key.toIntOrNull() ?: 1
                val parsedEpisodes = ArrayList<SeriesEpisode>(epArray.length())
                for (i in 0 until epArray.length()) {
                    val ep = epArray.optJSONObject(i) ?: continue
                    val epId = ep.cleanString("id") ?: continue
                    val epNum = ep.optInt("episode_num", i + 1)
                    val epTitle = ep.cleanString("title") ?: "Episode $epNum"
                    val epInfo = ep.optJSONObject("info")
                    val epPlot = epInfo?.cleanString("plot")
                    val epDuration = epInfo?.cleanString("duration")
                    val epDurationSecs = epInfo?.optLong("duration_secs", 0L)?.takeIf { it > 0L }
                    val epPoster = epInfo?.cleanString("movie_image")?.takeIf { M3uParser.isValidHttpUrl(it) }
                        ?: poster
                    val ext = sanitizeExtension(ep.cleanString("container_extension"))
                    parsedEpisodes.add(
                        SeriesEpisode(
                            id = epId,
                            seriesId = fallback.id,
                            seasonNumber = seasonNum,
                            episodeNumber = epNum,
                            title = epTitle,
                            description = epPlot,
                            duration = epDuration,
                            durationSecs = epDurationSecs,
                            posterUrl = epPoster,
                            containerExtension = ext,
                        )
                    )
                }
                if (parsedEpisodes.isNotEmpty()) {
                    seasonList.add(
                        SeriesSeason(
                            seasonNumber = seasonNum,
                            name = seasonNames[seasonNum],
                            episodes = parsedEpisodes.sortedBy { it.episodeNumber },
                        )
                    )
                }
            }
        }

        return SeriesDetails(
            id = fallback.id,
            name = title,
            categoryId = fallback.categoryId,
            posterUrl = poster,
            description = plot,
            year = year,
            rating = rating,
            genre = genre,
            seasons = seasonList.sortedBy { it.seasonNumber },
        )
    }

    private fun validateBaseUrl(credentials: XtreamCredentials): HttpUrl? {
        val normalized = credentials.serverUrl.trim().trimEnd('/')
        if (!M3uParser.isValidHttpUrl(normalized)) return null
        if (credentials.username.isBlank() || credentials.password.isBlank()) return null
        return normalized.toHttpUrlOrNull()
    }

    private fun buildApiUrl(
        baseUrl: HttpUrl,
        credentials: XtreamCredentials,
        action: String,
        extraParams: Map<String, String> = emptyMap(),
    ): HttpUrl {
        return baseUrl.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .addQueryParameter("action", action)
            .apply {
                for ((k, v) in extraParams) {
                    addQueryParameter(k, v)
                }
            }
            .build()
    }

    private fun fetchJson(url: HttpUrl): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Accept", "application/json, */*")
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > MAX_VOD_API_BYTES) return null
                val bytes = body.source().use { source ->
                    source.request(MAX_VOD_API_BYTES + 1)
                    if (source.buffer.size > MAX_VOD_API_BYTES) return null
                    source.readByteArray()
                }
                bytes.toString(Charsets.UTF_8)
            }
        } catch (e: IOException) {
            AppLogger.w("XtreamVodClient", "VOD API request I/O error", e)
            null
        } catch (e: Exception) {
            AppLogger.w("XtreamVodClient", "VOD API request failed", e)
            null
        }
    }

    private fun JSONObject.cleanString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key).trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun sanitizeExtension(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase()?.removePrefix(".").orEmpty()
        return if (cleaned.matches(SAFE_EXT_REGEX)) cleaned else "mp4"
    }

    private fun extractYear(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return YEAR_REGEX.find(raw)?.value
    }

    private fun normalizeRating(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val num = raw.toDoubleOrNull() ?: return raw
        if (num <= 0.0) return null
        return if (num % 1.0 == 0.0) num.toInt().toString() else "%.1f".format(java.util.Locale.US, num)
    }

    companion object {
        private const val ACTION_GET_VOD_CATEGORIES = "get_vod_categories"
        private const val ACTION_GET_VOD_STREAMS = "get_vod_streams"
        private const val ACTION_GET_VOD_INFO = "get_vod_info"
        private const val ACTION_GET_SERIES_CATEGORIES = "get_series_categories"
        private const val ACTION_GET_SERIES = "get_series"
        private const val ACTION_GET_SERIES_INFO = "get_series_info"
        private const val MAX_VOD_API_BYTES = 20L * 1024L * 1024L
        private val SAFE_EXT_REGEX = Regex("^[a-z0-9]{2,5}$")
        private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
    }
}
