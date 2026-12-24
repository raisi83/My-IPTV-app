package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.HomeSection
import com.example.model.MovieDetails
import com.example.model.MovieItem
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SeriesItem
import com.example.model.VodCategory
import com.example.model.VodContentType
import com.example.model.VodErrorKind
import com.example.model.VodLoadState
import com.example.model.VodPlaybackRequest
import com.example.model.VodProgressEntry
import com.example.model.XtreamCredentials
import com.example.network.VodApiResult
import com.example.network.XtreamVodClient
import com.example.storage.VodProgressStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VodUiState(
    val activeSection: HomeSection = HomeSection.LIVE,
    val movieCategoriesState: VodLoadState<List<VodCategory>> = VodLoadState.Idle,
    val selectedMovieCategoryId: String? = null,
    val moviesByCategory: Map<String, VodLoadState<List<MovieItem>>> = emptyMap(),
    val movieSearchQuery: String = "",
    val selectedMovie: MovieItem? = null,
    val movieDetailsState: VodLoadState<MovieDetails> = VodLoadState.Idle,
    val seriesCategoriesState: VodLoadState<List<VodCategory>> = VodLoadState.Idle,
    val selectedSeriesCategoryId: String? = null,
    val seriesByCategory: Map<String, VodLoadState<List<SeriesItem>>> = emptyMap(),
    val seriesSearchQuery: String = "",
    val selectedSeries: SeriesItem? = null,
    val seriesDetailsState: VodLoadState<SeriesDetails> = VodLoadState.Idle,
    val selectedSeasonNumber: Int? = null,
    val progressByKey: Map<String, VodProgressEntry> = emptyMap(),
    val activePlayback: VodPlaybackRequest? = null,
) {
    val movieContinueWatching: List<VodProgressEntry>
        get() = progressByKey.values
            .filter { it.contentType == VodContentType.MOVIE && it.isResumable }
            .sortedByDescending { it.updatedAtMs }
            .take(12)

    val seriesContinueWatching: List<VodProgressEntry>
        get() = progressByKey.values
            .filter { it.contentType == VodContentType.EPISODE && it.isResumable }
            .sortedByDescending { it.updatedAtMs }
            .take(12)

    val isShowingDetails: Boolean
        get() = selectedMovie != null || selectedSeries != null
}

class VodViewModel(application: Application) : AndroidViewModel(application) {

    private val client = XtreamVodClient()
    private val progressStore = VodProgressStore(application.applicationContext)

    private val _uiState = MutableStateFlow(VodUiState())
    val uiState: StateFlow<VodUiState> = _uiState.asStateFlow()

    private var credentials: XtreamCredentials? = null
    private var accountKey: String? = null
    private var movieLoadJob: Job? = null
    private var seriesLoadJob: Job? = null
    private var detailsJob: Job? = null

    fun bindAccount(nextCredentials: XtreamCredentials?) {
        val nextKey = nextCredentials?.let(progressStore::computeAccountKey)
        if (nextKey == accountKey && nextCredentials == credentials) return

        credentials = nextCredentials
        accountKey = nextKey
        movieLoadJob?.cancel()
        seriesLoadJob?.cancel()
        detailsJob?.cancel()

        if (nextKey == null) {
            _uiState.value = VodUiState()
            return
        }

        _uiState.value = VodUiState()
        viewModelScope.launch {
            val savedProgress = withContext(Dispatchers.IO) {
                progressStore.loadAll(nextKey)
            }
            if (accountKey == nextKey) {
                _uiState.update { it.copy(progressByKey = savedProgress) }
            }
        }
    }

    fun selectSection(section: HomeSection) {
        if (credentials == null && section != HomeSection.LIVE) return
        _uiState.update {
            it.copy(
                activeSection = section,
                selectedMovie = if (section != HomeSection.MOVIES) null else it.selectedMovie,
                selectedSeries = if (section != HomeSection.SERIES) null else it.selectedSeries,
            )
        }
        when (section) {
            HomeSection.MOVIES -> if (_uiState.value.movieCategoriesState is VodLoadState.Idle) {
                loadMovieCategories()
            }

            HomeSection.SERIES -> if (_uiState.value.seriesCategoriesState is VodLoadState.Idle) {
                loadSeriesCategories()
            }

            HomeSection.LIVE -> Unit
        }
    }

    fun loadMovieCategories() {
        val creds = credentials ?: return
        _uiState.update { it.copy(movieCategoriesState = VodLoadState.Loading) }
        viewModelScope.launch {
            when (val res = client.getVodCategories(creds)) {
                is VodApiResult.Success -> {
                    val firstId = res.data.firstOrNull()?.id
                    _uiState.update {
                        it.copy(
                            movieCategoriesState = VodLoadState.Loaded(res.data),
                            selectedMovieCategoryId = it.selectedMovieCategoryId ?: firstId,
                        )
                    }
                    // Load only the opened category to stay light on weak TV boxes
                    val activeId = _uiState.value.selectedMovieCategoryId
                    if (activeId != null) {
                        selectMovieCategory(activeId)
                    }
                }

                is VodApiResult.Failure -> {
                    _uiState.update { it.copy(movieCategoriesState = VodLoadState.Error(res.kind)) }
                }
            }
        }
    }

    fun selectMovieCategory(categoryId: String, forceRefresh: Boolean = false) {
        val creds = credentials ?: return
        val existing = _uiState.value.moviesByCategory[categoryId]
        _uiState.update { it.copy(selectedMovieCategoryId = categoryId, movieSearchQuery = "") }
        if (!forceRefresh && existing is VodLoadState.Loaded) return

        movieLoadJob?.cancel()
        _uiState.update { state ->
            state.copy(
                moviesByCategory = putBounded(state.moviesByCategory, categoryId, VodLoadState.Loading)
            )
        }
        movieLoadJob = viewModelScope.launch {
            when (val res = client.getVodStreamsByCategory(creds, categoryId)) {
                is VodApiResult.Success -> {
                    val nextState = if (res.data.isEmpty()) {
                        VodLoadState.Error(VodErrorKind.EMPTY)
                    } else {
                        VodLoadState.Loaded(res.data)
                    }
                    _uiState.update { state ->
                        state.copy(
                            moviesByCategory = putBounded(state.moviesByCategory, categoryId, nextState)
                        )
                    }
                }

                is VodApiResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            moviesByCategory = putBounded(
                                state.moviesByCategory,
                                categoryId,
                                VodLoadState.Error(res.kind),
                            )
                        )
                    }
                }
            }
        }
    }

    fun onMovieSearchQueryChange(query: String) {
        _uiState.update { it.copy(movieSearchQuery = query) }
    }

    fun openMovieDetails(movie: MovieItem) {
        val creds = credentials ?: return
        detailsJob?.cancel()
        val fallback = MovieDetails(
            id = movie.id,
            name = movie.name,
            categoryId = movie.categoryId,
            posterUrl = movie.posterUrl,
            description = null,
            year = movie.year,
            rating = movie.rating,
            duration = null,
            genre = null,
            director = null,
            containerExtension = movie.containerExtension,
        )
        _uiState.update {
            it.copy(
                selectedMovie = movie,
                selectedSeries = null,
                movieDetailsState = VodLoadState.Loading,
            )
        }
        detailsJob = viewModelScope.launch {
            when (val res = client.getVodInfo(creds, movie)) {
                is VodApiResult.Success -> {
                    _uiState.update { it.copy(movieDetailsState = VodLoadState.Loaded(res.data)) }
                }

                is VodApiResult.Failure -> {
                    // Fall back gracefully to stream list metadata
                    _uiState.update { it.copy(movieDetailsState = VodLoadState.Loaded(fallback)) }
                }
            }
        }
    }

    fun loadSeriesCategories() {
        val creds = credentials ?: return
        _uiState.update { it.copy(seriesCategoriesState = VodLoadState.Loading) }
        viewModelScope.launch {
            when (val res = client.getSeriesCategories(creds)) {
                is VodApiResult.Success -> {
                    val firstId = res.data.firstOrNull()?.id
                    _uiState.update {
                        it.copy(
                            seriesCategoriesState = VodLoadState.Loaded(res.data),
                            selectedSeriesCategoryId = it.selectedSeriesCategoryId ?: firstId,
                        )
                    }
                    val activeId = _uiState.value.selectedSeriesCategoryId
                    if (activeId != null) {
                        selectSeriesCategory(activeId)
                    }
                }

                is VodApiResult.Failure -> {
                    _uiState.update { it.copy(seriesCategoriesState = VodLoadState.Error(res.kind)) }
                }
            }
        }
    }

    fun selectSeriesCategory(categoryId: String, forceRefresh: Boolean = false) {
        val creds = credentials ?: return
        val existing = _uiState.value.seriesByCategory[categoryId]
        _uiState.update { it.copy(selectedSeriesCategoryId = categoryId, seriesSearchQuery = "") }
        if (!forceRefresh && existing is VodLoadState.Loaded) return

        seriesLoadJob?.cancel()
        _uiState.update { state ->
            state.copy(
                seriesByCategory = putBounded(state.seriesByCategory, categoryId, VodLoadState.Loading)
            )
        }
        seriesLoadJob = viewModelScope.launch {
            when (val res = client.getSeriesByCategory(creds, categoryId)) {
                is VodApiResult.Success -> {
                    val nextState = if (res.data.isEmpty()) {
                        VodLoadState.Error(VodErrorKind.EMPTY)
                    } else {
                        VodLoadState.Loaded(res.data)
                    }
                    _uiState.update { state ->
                        state.copy(
                            seriesByCategory = putBounded(state.seriesByCategory, categoryId, nextState)
                        )
                    }
                }

                is VodApiResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            seriesByCategory = putBounded(
                                state.seriesByCategory,
                                categoryId,
                                VodLoadState.Error(res.kind),
                            )
                        )
                    }
                }
            }
        }
    }

    fun onSeriesSearchQueryChange(query: String) {
        _uiState.update { it.copy(seriesSearchQuery = query) }
    }

    fun openSeriesDetails(series: SeriesItem) {
        val creds = credentials ?: return
        detailsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedSeries = series,
                selectedMovie = null,
                seriesDetailsState = VodLoadState.Loading,
                selectedSeasonNumber = null,
            )
        }
        detailsJob = viewModelScope.launch {
            when (val res = client.getSeriesInfo(creds, series)) {
                is VodApiResult.Success -> {
                    val lastSeason = _uiState.value.progressByKey.values
                        .filter { it.contentType == VodContentType.EPISODE && it.seriesId == series.id }
                        .maxByOrNull { it.updatedAtMs }
                        ?.seasonNumber
                    val defaultSeason = res.data.seasons
                        .firstOrNull { it.seasonNumber == lastSeason }
                        ?.seasonNumber
                        ?: res.data.seasons.firstOrNull()?.seasonNumber
                    _uiState.update {
                        it.copy(
                            seriesDetailsState = VodLoadState.Loaded(res.data),
                            selectedSeasonNumber = defaultSeason,
                        )
                    }
                }

                is VodApiResult.Failure -> {
                    _uiState.update { it.copy(seriesDetailsState = VodLoadState.Error(res.kind)) }
                }
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        _uiState.update { it.copy(selectedSeasonNumber = seasonNumber) }
    }

    fun closeDetails() {
        detailsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedMovie = null,
                movieDetailsState = VodLoadState.Idle,
                selectedSeries = null,
                seriesDetailsState = VodLoadState.Idle,
                selectedSeasonNumber = null,
            )
        }
    }

    fun playMovie(details: MovieDetails, startFromBeginning: Boolean = false) {
        val creds = credentials ?: return
        val streamUrl = client.buildMovieStreamUrl(creds, details.id, details.containerExtension) ?: return
        val key = VodProgressEntry.progressKeyFor(VodContentType.MOVIE, details.id)
        val saved = _uiState.value.progressByKey[key]
        val startMs = if (!startFromBeginning && saved?.isResumable == true) saved.positionMs else 0L

        _uiState.update {
            it.copy(
                activePlayback = VodPlaybackRequest(
                    contentType = VodContentType.MOVIE,
                    contentId = details.id,
                    title = details.name,
                    subtitle = listOfNotNull(details.year, details.genre).joinToString(" • ").ifBlank { null },
                    posterUrl = details.posterUrl,
                    streamUrl = streamUrl,
                    containerExtension = details.containerExtension,
                    startPositionMs = startMs,
                )
            )
        }
    }

    fun playEpisode(
        series: SeriesDetails,
        episode: SeriesEpisode,
        startFromBeginning: Boolean = false,
    ) {
        val creds = credentials ?: return
        val streamUrl = client.buildEpisodeStreamUrl(creds, episode.id, episode.containerExtension) ?: return
        val key = VodProgressEntry.progressKeyFor(VodContentType.EPISODE, episode.id, series.id)
        val saved = _uiState.value.progressByKey[key]
        val startMs = if (!startFromBeginning && saved?.isResumable == true) saved.positionMs else 0L
        val nextEpisode = findNextEpisode(series, episode)

        _uiState.update {
            it.copy(
                activePlayback = VodPlaybackRequest(
                    contentType = VodContentType.EPISODE,
                    contentId = episode.id,
                    title = episode.title,
                    subtitle = "${series.name} • S${episode.seasonNumber} E${episode.episodeNumber}",
                    posterUrl = episode.posterUrl ?: series.posterUrl,
                    streamUrl = streamUrl,
                    containerExtension = episode.containerExtension,
                    startPositionMs = startMs,
                    seriesId = series.id,
                    seriesTitle = series.name,
                    seasonNumber = episode.seasonNumber,
                    episodeNumber = episode.episodeNumber,
                    nextEpisode = nextEpisode,
                )
            )
        }
    }

    fun playNextEpisode() {
        val current = _uiState.value.activePlayback ?: return
        val next = current.nextEpisode ?: return
        val seriesDetails = (_uiState.value.seriesDetailsState as? VodLoadState.Loaded)?.data
        if (seriesDetails != null && seriesDetails.id == next.seriesId) {
            playEpisode(seriesDetails, next, startFromBeginning = true)
            return
        }
        val creds = credentials ?: return
        val streamUrl = client.buildEpisodeStreamUrl(creds, next.id, next.containerExtension) ?: return
        _uiState.update {
            it.copy(
                activePlayback = VodPlaybackRequest(
                    contentType = VodContentType.EPISODE,
                    contentId = next.id,
                    title = next.title,
                    subtitle = "${current.seriesTitle.orEmpty()} • S${next.seasonNumber} E${next.episodeNumber}".trim(' ', '•'),
                    posterUrl = next.posterUrl ?: current.posterUrl,
                    streamUrl = streamUrl,
                    containerExtension = next.containerExtension,
                    startPositionMs = 0L,
                    seriesId = next.seriesId,
                    seriesTitle = current.seriesTitle,
                    seasonNumber = next.seasonNumber,
                    episodeNumber = next.episodeNumber,
                    nextEpisode = null,
                )
            )
        }
    }

    fun resumeFromContinueWatching(entry: VodProgressEntry) {
        val creds = credentials ?: return
        val streamUrl = when (entry.contentType) {
            VodContentType.MOVIE -> client.buildMovieStreamUrl(creds, entry.contentId, entry.containerExtension)
            VodContentType.EPISODE -> client.buildEpisodeStreamUrl(creds, entry.contentId, entry.containerExtension)
        } ?: return

        val nextEpisode = if (entry.contentType == VodContentType.EPISODE) {
            val loadedSeries = (_uiState.value.seriesDetailsState as? VodLoadState.Loaded)?.data
            if (loadedSeries != null && loadedSeries.id == entry.seriesId) {
                val allEps = loadedSeries.seasons.flatMap { it.episodes }
                val idx = allEps.indexOfFirst { it.id == entry.contentId }
                if (idx >= 0) allEps.getOrNull(idx + 1) else null
            } else {
                null
            }
        } else {
            null
        }

        val subtitle = if (entry.contentType == VodContentType.EPISODE) {
            buildString {
                if (!entry.seriesTitle.isNullOrBlank()) append(entry.seriesTitle)
                if (entry.seasonNumber != null && entry.episodeNumber != null) {
                    if (isNotEmpty()) append(" • ")
                    append("S${entry.seasonNumber} E${entry.episodeNumber}")
                }
            }.ifBlank { null }
        } else {
            null
        }

        _uiState.update {
            it.copy(
                activePlayback = VodPlaybackRequest(
                    contentType = entry.contentType,
                    contentId = entry.contentId,
                    title = entry.title,
                    subtitle = subtitle,
                    posterUrl = entry.posterUrl,
                    streamUrl = streamUrl,
                    containerExtension = entry.containerExtension,
                    startPositionMs = if (entry.isResumable) entry.positionMs else 0L,
                    seriesId = entry.seriesId,
                    seriesTitle = entry.seriesTitle,
                    seasonNumber = entry.seasonNumber,
                    episodeNumber = entry.episodeNumber,
                    nextEpisode = nextEpisode,
                )
            )
        }
    }

    fun updatePlaybackStartPosition(positionMs: Long) {
        _uiState.update { state ->
            val current = state.activePlayback ?: return@update state
            state.copy(activePlayback = current.copy(startPositionMs = positionMs.coerceAtLeast(0L)))
        }
    }

    fun savePlaybackProgress(
        request: VodPlaybackRequest,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean = false,
    ) {
        val key = accountKey ?: return
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val isCompleted = completed || (
            safeDur > 0L && (safePos.toFloat() / safeDur.toFloat()) >= VodProgressEntry.COMPLETED_THRESHOLD
            )
        if (!isCompleted && safePos < 2_000L) return

        val entry = VodProgressEntry(
            contentType = request.contentType,
            contentId = request.contentId,
            title = request.title,
            posterUrl = request.posterUrl,
            containerExtension = request.containerExtension,
            positionMs = if (isCompleted && safeDur > 0L) safeDur else safePos,
            durationMs = safeDur,
            updatedAtMs = System.currentTimeMillis(),
            completed = isCompleted,
            seriesId = request.seriesId,
            seriesTitle = request.seriesTitle,
            seasonNumber = request.seasonNumber,
            episodeNumber = request.episodeNumber,
        )

        val updatedMap = _uiState.value.progressByKey.toMutableMap().apply {
            put(entry.progressKey, entry)
        }
        _uiState.update { it.copy(progressByKey = updatedMap) }
        viewModelScope.launch(Dispatchers.IO) {
            progressStore.saveAll(key, updatedMap)
        }
    }

    fun closePlayback() {
        _uiState.update { it.copy(activePlayback = null) }
    }

    private fun <T> putBounded(
        map: Map<String, T>,
        key: String,
        value: T,
    ): Map<String, T> {
        val linked = LinkedHashMap<String, T>(map)
        linked.remove(key)
        linked[key] = value
        while (linked.size > MAX_CACHED_CATEGORIES) {
            val oldestKey = linked.keys.firstOrNull() ?: break
            linked.remove(oldestKey)
        }
        return linked
    }

    companion object {
        private const val MAX_CACHED_CATEGORIES = 6

        fun findNextEpisode(series: SeriesDetails, current: SeriesEpisode): SeriesEpisode? {
            val ordered = series.seasons
                .sortedBy { it.seasonNumber }
                .flatMap { season -> season.episodes.sortedBy { it.episodeNumber } }
            val index = ordered.indexOfFirst { it.id == current.id }
            return if (index >= 0) ordered.getOrNull(index + 1) else null
        }

        fun formatDuration(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%02d:%02d".format(minutes, seconds)
            }
        }
    }
}
