package com.example.ui.vod

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.model.HomeSection
import com.example.model.MovieItem
import com.example.model.SeriesItem
import com.example.model.VodCategory
import com.example.model.VodContentType
import com.example.model.VodErrorKind
import com.example.model.VodLoadState
import com.example.model.VodProgressEntry
import com.example.ui.playlist.ChannelSearchField
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.playlist.rememberIsTvDevice
import com.example.viewmodel.VodUiState
import com.example.viewmodel.VodViewModel

@Composable
fun VodLibraryScreen(
    vodState: VodUiState,
    onSelectSection: (HomeSection) -> Unit,
    onOpenChangeSource: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onRetryCategories: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onRefreshCategory: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onMovieClick: (MovieItem) -> Unit,
    onSeriesClick: (SeriesItem) -> Unit,
    onResumeEntry: (VodProgressEntry) -> Unit,
    onOpenBufferSettings: (() -> Unit)? = null,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
) {
    val isTvDevice = rememberIsTvDevice()
    val isMovies = vodState.activeSection == HomeSection.MOVIES
    val categoriesState = if (isMovies) vodState.movieCategoriesState else vodState.seriesCategoriesState
    val selectedCategoryId = if (isMovies) vodState.selectedMovieCategoryId else vodState.selectedSeriesCategoryId
    val searchQuery = if (isMovies) vodState.movieSearchQuery else vodState.seriesSearchQuery
    val continueWatching = if (isMovies) vodState.movieContinueWatching else vodState.seriesContinueWatching

    val posterItems = remember(vodState, isMovies, selectedCategoryId, searchQuery) {
        val query = searchQuery.trim()
        if (isMovies) {
            val state = selectedCategoryId?.let { vodState.moviesByCategory[it] } ?: VodLoadState.Idle
            val filtered = (state as? VodLoadState.Loaded)?.data.orEmpty().filter {
                query.isEmpty() || it.name.contains(query, ignoreCase = true)
            }
            Triple(state, filtered.map { PosterEntry.Movie(it) }, emptyList<PosterEntry>())
        } else {
            val state = selectedCategoryId?.let { vodState.seriesByCategory[it] } ?: VodLoadState.Idle
            val filtered = (state as? VodLoadState.Loaded)?.data.orEmpty().filter {
                query.isEmpty() || it.name.contains(query, ignoreCase = true)
            }
            Triple(state, filtered.map { PosterEntry.Series(it) }, emptyList<PosterEntry>())
        }
    }
    val categoryContentState = posterItems.first
    val entries = posterItems.second

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f),
                            MaterialTheme.colorScheme.background,
                        ),
                        radius = 1400f,
                    )
                )
                .padding(innerPadding)
                .imePadding(),
        ) {
            val isWide = isTvDevice || (maxWidth >= 640.dp && maxWidth > maxHeight)
            if (isWide) {
                val moviesList = remember(entries) {
                    entries.mapNotNull { (it as? PosterEntry.Movie)?.movie }
                }
                val seriesList = remember(entries) {
                    entries.mapNotNull { (it as? PosterEntry.Series)?.series }
                }
                TvVodLibraryPane(
                    isMovies = isMovies,
                    categoriesState = categoriesState,
                    selectedCategoryId = selectedCategoryId,
                    categoryContentState = categoryContentState,
                    movies = moviesList,
                    series = seriesList,
                    continueWatching = continueWatching,
                    progressByKey = vodState.progressByKey,
                    searchQuery = searchQuery,
                    onSelectSection = onSelectSection,
                    onSelectCategory = onSelectCategory,
                    onRefreshCategory = onRefreshCategory,
                    onRetryCategories = onRetryCategories,
                    onSearchQueryChange = onSearchQueryChange,
                    onMovieClick = onMovieClick,
                    onSeriesClick = onSeriesClick,
                    onResumeEntry = onResumeEntry,
                    onOpenChangeSource = onOpenChangeSource,
                    onOpenLanguageDialog = onOpenLanguageDialog,
                    onOpenBufferSettings = onOpenBufferSettings,
                    onOpenAppearance = onOpenAppearance,
                    onOpenAbout = onOpenAbout,
                )
            } else {
            val horizontalPad = if (isTvDevice) 28.dp else 16.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalPad, vertical = if (isTvDevice) 18.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(if (isMovies) R.string.section_movies else R.string.section_series),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (selectedCategoryId != null) {
                        IconButton(
                            onClick = { onRefreshCategory(selectedCategoryId) },
                            modifier = Modifier
                                .dpadIconFocusRing()
                                .testTag("vod_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.reload_playlist),
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenChangeSource,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("change_url_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = stringResource(R.string.tv_xtream_edit_button),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = onOpenLanguageDialog,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("language_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = stringResource(R.string.language_button_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                HomeSectionBar(
                    activeSection = vodState.activeSection,
                    onSelectSection = onSelectSection,
                )

                ChannelSearchField(
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                )

                when (categoriesState) {
                    VodLoadState.Idle, VodLoadState.Loading -> {
                        VodCenteredLoading(modifier = Modifier.weight(1f))
                    }

                    is VodLoadState.Error -> {
                        VodErrorState(
                            kind = categoriesState.kind,
                            onRetry = onRetryCategories,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    is VodLoadState.Loaded -> {
                        val categories = categoriesState.data
                        if (isWide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(0.28f)
                                        .widthIn(min = 180.dp, max = 270.dp),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("vod_categories_list"),
                                        contentPadding = PaddingValues(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(categories, key = { it.id }) { cat ->
                                            VodCategorySideItem(
                                                category = cat,
                                                isSelected = cat.id == selectedCategoryId,
                                                onClick = { onSelectCategory(cat.id) },
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(0.72f),
                                ) {
                                    VodGridPane(
                                        isMovies = isMovies,
                                        isTvDevice = isTvDevice,
                                        categoryContentState = categoryContentState,
                                        entries = entries,
                                        continueWatching = continueWatching,
                                        progressByKey = vodState.progressByKey,
                                        onRetryCategory = { selectedCategoryId?.let(onRefreshCategory) },
                                        onMovieClick = onMovieClick,
                                        onSeriesClick = onSeriesClick,
                                        onResumeEntry = onResumeEntry,
                                    )
                                }
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(categories, key = { it.id }) { cat ->
                                    val isSelected = cat.id == selectedCategoryId
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { onSelectCategory(cat.id) },
                                        modifier = Modifier
                                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                                            .testTag("vod_cat_${cat.id}"),
                                        label = {
                                            Text(
                                                text = cat.name,
                                                style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                VodGridPane(
                                    isMovies = isMovies,
                                    isTvDevice = isTvDevice,
                                    categoryContentState = categoryContentState,
                                    entries = entries,
                                    continueWatching = continueWatching,
                                    progressByKey = vodState.progressByKey,
                                    onRetryCategory = { selectedCategoryId?.let(onRefreshCategory) },
                                    onMovieClick = onMovieClick,
                                    onSeriesClick = onSeriesClick,
                                    onResumeEntry = onResumeEntry,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun VodGridPane(
    isMovies: Boolean,
    isTvDevice: Boolean,
    categoryContentState: VodLoadState<*>,
    entries: List<PosterEntry>,
    continueWatching: List<VodProgressEntry>,
    progressByKey: Map<String, VodProgressEntry>,
    onRetryCategory: () -> Unit,
    onMovieClick: (MovieItem) -> Unit,
    onSeriesClick: (SeriesItem) -> Unit,
    onResumeEntry: (VodProgressEntry) -> Unit,
) {
    val minCellSize = if (isTvDevice) 142.dp else 112.dp

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = minCellSize),
        modifier = Modifier
            .fillMaxSize()
            .testTag("vod_poster_grid"),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (continueWatching.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "__continue_watching__") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.continue_watching_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(continueWatching, key = { it.progressKey }) { entry ->
                            ContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeEntry(entry) },
                            )
                        }
                    }
                }
            }
        }

        when (categoryContentState) {
            VodLoadState.Idle, VodLoadState.Loading -> {
                item(span = { GridItemSpan(maxLineSpan) }, key = "__grid_loading__") {
                    VodCenteredLoading(modifier = Modifier.fillMaxWidth().height(220.dp))
                }
            }

            is VodLoadState.Error -> {
                item(span = { GridItemSpan(maxLineSpan) }, key = "__grid_error__") {
                    VodErrorState(
                        kind = categoryContentState.kind,
                        onRetry = onRetryCategory,
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    )
                }
            }

            is VodLoadState.Loaded -> {
                if (entries.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "__grid_empty__") {
                        VodErrorState(
                            kind = VodErrorKind.EMPTY,
                            onRetry = null,
                            modifier = Modifier.fillMaxWidth().height(180.dp),
                        )
                    }
                } else {
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            is PosterEntry.Movie -> {
                                val progress = progressByKey[
                                    VodProgressEntry.progressKeyFor(VodContentType.MOVIE, entry.movie.id)
                                ]
                                PosterCard(
                                    title = entry.movie.name,
                                    posterUrl = entry.movie.posterUrl,
                                    year = entry.movie.year,
                                    rating = entry.movie.rating,
                                    progressFraction = progress?.takeIf { it.isResumable }?.fraction,
                                    isSeries = false,
                                    onClick = { onMovieClick(entry.movie) },
                                )
                            }

                            is PosterEntry.Series -> {
                                PosterCard(
                                    title = entry.series.name,
                                    posterUrl = entry.series.posterUrl,
                                    year = entry.series.year,
                                    rating = entry.series.rating,
                                    progressFraction = null,
                                    isSeries = true,
                                    onClick = { onSeriesClick(entry.series) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PosterImage(
    url: String?,
    title: String,
    isSeries: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fallback: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isSeries) Icons.Rounded.Tv else Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                modifier = Modifier.size(34.dp),
            )
        }
    }

    if (!url.isNullOrBlank()) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(url)
                .size(280, 420)
                .precision(Precision.INEXACT)
                .crossfade(true)
                .build(),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            loading = { fallback() },
            error = { fallback() },
        )
    } else {
        Box(modifier = modifier) { fallback() }
    }
}

@Composable
private fun PosterCard(
    title: String,
    posterUrl: String?,
    year: String?,
    rating: String?,
    progressFraction: Float?,
    isSeries: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusRing(
                shape = RoundedCornerShape(14.dp),
                borderWidth = 2.5.dp,
                scaleOnFocus = 1.03f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("vod_poster_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PosterImage(
                    url = posterUrl,
                    title = title,
                    isSeries = isSeries,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!rating.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = rating,
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = Color.White,
                            )
                        }
                    }
                }
                if (progressFraction != null) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.55f),
                    )
                }
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                textDirection = TextDirection.Content,
            ),
            color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!year.isNullOrBlank()) {
            Text(
                text = year,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: VodProgressEntry,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(190.dp)
            .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.03f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("continue_watching_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 70.dp)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                PosterImage(
                    url = entry.posterUrl,
                    title = entry.title,
                    isSeries = entry.contentType == VodContentType.EPISODE,
                    modifier = Modifier.fillMaxSize(),
                )
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(3.dp)
                        .size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.seriesTitle ?: entry.title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val timeLabel = VodViewModel.formatDuration(entry.positionMs)
                Text(
                    text = if (entry.seasonNumber != null && entry.episodeNumber != null) {
                        "S${entry.seasonNumber} E${entry.episodeNumber} • $timeLabel"
                    } else {
                        timeLabel
                    },
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                if (entry.durationMs > 0L) {
                    LinearProgressIndicator(
                        progress = { entry.fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun VodCategorySideItem(
    category: VodCategory,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .dpadFocusRing(
                shape = RoundedCornerShape(12.dp),
                borderWidth = 2.dp,
                scaleOnFocus = 1.02f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("vod_cat_${category.id}"),
        shape = RoundedCornerShape(12.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = category.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                    textDirection = TextDirection.Content,
                ),
                color = if (isSelected || isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VodCenteredLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun VodErrorState(
    kind: VodErrorKind,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(
                when (kind) {
                    VodErrorKind.EMPTY -> R.string.vod_empty_message
                    VodErrorKind.NETWORK -> R.string.vod_network_error
                    VodErrorKind.INVALID_RESPONSE -> R.string.vod_invalid_response
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onRetry != null) {
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f),
            ) {
                Text(text = stringResource(R.string.retry))
            }
        }
    }
}

private sealed interface PosterEntry {
    val key: String

    data class Movie(val movie: MovieItem) : PosterEntry {
        override val key: String = "movie_${movie.id}"
    }

    data class Series(val series: SeriesItem) : PosterEntry {
        override val key: String = "series_${series.id}"
    }
}
