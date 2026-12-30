package com.example.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.HomeSection
import com.example.model.MovieItem
import com.example.model.SeriesItem
import com.example.model.VodCategory
import com.example.model.VodContentType
import com.example.model.VodErrorKind
import com.example.model.VodLoadState
import com.example.model.VodProgressEntry
import com.example.ui.tv.TvNavItem
import com.example.ui.tv.TvSideMenu

/**
 * TiviMate-style flat, high-contrast Movies & Series layout for Android TV.
 * Replaces the top button bar with the collapsible left [TvSideMenu].
 */
@Composable
internal fun TvVodLibraryPane(
    isMovies: Boolean,
    categoriesState: VodLoadState<List<VodCategory>>,
    selectedCategoryId: String?,
    categoryContentState: VodLoadState<*>,
    movies: List<MovieItem>,
    series: List<SeriesItem>,
    continueWatching: List<VodProgressEntry>,
    progressByKey: Map<String, VodProgressEntry>,
    searchQuery: String,
    onSelectSection: (HomeSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRefreshCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onMovieClick: (MovieItem) -> Unit,
    onSeriesClick: (SeriesItem) -> Unit,
    onResumeEntry: (VodProgressEntry) -> Unit,
    onOpenChangeSource: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenBufferSettings: (() -> Unit)?,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
) {
    var showSearchOverlay by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val sideMenuFocus = remember { FocusRequester() }
    val firstCategoryFocus = remember { FocusRequester() }
    val firstPosterFocus = remember { FocusRequester() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val toSideMenuKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    val toGridKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight

    val activeNav = if (isMovies) TvNavItem.MOVIES else TvNavItem.SERIES
    val categories = (categoriesState as? VodLoadState.Loaded)?.data.orEmpty()
    val activeCategoryName = remember(categories, selectedCategoryId) {
        categories.firstOrNull { it.id == selectedCategoryId }?.name
    }

    // Back strictly steps one level up
    BackHandler {
        when {
            showSearchOverlay -> showSearchOverlay = false
            showSettingsDialog -> showSettingsDialog = false
            else -> onSelectSection(HomeSection.LIVE)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("tv_vod_library_screen"),
    ) {
        TvSideMenu(
            activeItem = activeNav,
            vodAvailable = true,
            focusRequesterForActive = sideMenuFocus,
            onSelectItem = { item ->
                when (item) {
                    TvNavItem.SEARCH -> showSearchOverlay = true
                    TvNavItem.TV -> onSelectSection(HomeSection.LIVE)
                    TvNavItem.MOVIES -> onSelectSection(HomeSection.MOVIES)
                    TvNavItem.SERIES -> onSelectSection(HomeSection.SERIES)
                    TvNavItem.SETTINGS -> showSettingsDialog = true
                }
            },
            onExitToContent = {
                runCatching { firstCategoryFocus.requestFocus() }
            },
        )

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            // Compact flat header (no button bar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(if (isMovies) R.string.section_movies else R.string.section_series),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!activeCategoryName.isNullOrBlank()) {
                    Text(
                        text = "•",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = activeCategoryName,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (searchQuery.isNotBlank()) {
                    var chipFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (chipFocused) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.primary
                            )
                            .onFocusChanged { chipFocused = it.isFocused }
                            .clickable { onSearchQueryChange("") }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("tv_vod_clear_search_chip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (chipFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = searchQuery,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (chipFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.clear_filter),
                            tint = if (chipFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                val itemCount = if (isMovies) movies.size else series.size
                if (categoryContentState is VodLoadState.Loaded) {
                    Text(
                        text = itemCount.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )

            when (categoriesState) {
                VodLoadState.Idle, VodLoadState.Loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is VodLoadState.Error -> {
                    VodErrorState(
                        kind = categoriesState.kind,
                        onRetry = onRetryCategories,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }

                is VodLoadState.Loaded -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        // Flat category column
                        LazyColumn(
                            modifier = Modifier
                                .width(220.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                .testTag("vod_categories_list"),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            itemsIndexed(categories, key = { _, cat -> cat.id }) { idx, cat ->
                                val isSelected = cat.id == selectedCategoryId
                                val focusMod = if (isSelected || (selectedCategoryId == null && idx == 0)) {
                                    Modifier.focusRequester(firstCategoryFocus)
                                } else {
                                    Modifier
                                }
                                TvVodCategoryRow(
                                    name = cat.name,
                                    isSelected = isSelected,
                                    onClick = { onSelectCategory(cat.id) },
                                    modifier = focusMod
                                        .onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (event.key) {
                                                toSideMenuKey -> {
                                                    runCatching { sideMenuFocus.requestFocus() }
                                                    true
                                                }
                                                toGridKey -> {
                                                    runCatching { firstPosterFocus.requestFocus() }
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        .testTag("vod_cat_${cat.id}"),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )

                        // Flat poster grid pane
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 148.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("vod_poster_grid"),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (continueWatching.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "__tv_continue_watching__") {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.continue_watching_title),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            items(continueWatching, key = { it.progressKey }) { entry ->
                                                TvContinueWatchingTile(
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
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "__tv_grid_loading__") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().height(240.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }

                                is VodLoadState.Error -> {
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "__tv_grid_error__") {
                                        VodErrorState(
                                            kind = categoryContentState.kind,
                                            onRetry = { selectedCategoryId?.let(onRefreshCategory) },
                                            modifier = Modifier.fillMaxWidth().height(240.dp),
                                        )
                                    }
                                }

                                is VodLoadState.Loaded -> {
                                    val isEmpty = if (isMovies) movies.isEmpty() else series.isEmpty()
                                    if (isEmpty) {
                                        item(span = { GridItemSpan(maxLineSpan) }, key = "__tv_grid_empty__") {
                                            VodErrorState(
                                                kind = VodErrorKind.EMPTY,
                                                onRetry = null,
                                                modifier = Modifier.fillMaxWidth().height(200.dp),
                                            )
                                        }
                                    } else if (isMovies) {
                                        items(movies, key = { "movie_${it.id}" }) { movie ->
                                            val isFirst = movie.id == movies.firstOrNull()?.id
                                            val progress = progressByKey[
                                                VodProgressEntry.progressKeyFor(VodContentType.MOVIE, movie.id)
                                            ]
                                            TvPosterTile(
                                                title = movie.name,
                                                posterUrl = movie.posterUrl,
                                                year = movie.year,
                                                rating = movie.rating,
                                                progressFraction = progress?.takeIf { it.isResumable }?.fraction,
                                                isSeries = false,
                                                focusRequester = if (isFirst) firstPosterFocus else null,
                                                onClick = { onMovieClick(movie) },
                                            )
                                        }
                                    } else {
                                        items(series, key = { "series_${it.id}" }) { show ->
                                            val isFirst = show.id == series.firstOrNull()?.id
                                            TvPosterTile(
                                                title = show.name,
                                                posterUrl = show.posterUrl,
                                                year = show.year,
                                                rating = show.rating,
                                                progressFraction = null,
                                                isSeries = true,
                                                focusRequester = if (isFirst) firstPosterFocus else null,
                                                onClick = { onSeriesClick(show) },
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
    }

    if (showSearchOverlay) {
        TvVodSearchDialog(
            query = searchQuery,
            onQueryChange = onSearchQueryChange,
            onDismiss = { showSearchOverlay = false },
        )
    }

    if (showSettingsDialog) {
        TvVodSettingsDialog(
            canRefresh = selectedCategoryId != null,
            onRefresh = {
                selectedCategoryId?.let(onRefreshCategory)
                showSettingsDialog = false
            },
            onOpenBuffer = onOpenBufferSettings?.let { cb ->
                {
                    showSettingsDialog = false
                    cb()
                }
            },
            onOpenChangeSource = {
                showSettingsDialog = false
                onOpenChangeSource()
            },
            onOpenLanguage = {
                showSettingsDialog = false
                onOpenLanguageDialog()
            },
            onOpenAppearance = onOpenAppearance?.let { cb ->
                {
                    showSettingsDialog = false
                    cb()
                }
            },
            onOpenAbout = onOpenAbout?.let { cb ->
                {
                    showSettingsDialog = false
                    cb()
                }
            },
            onDismiss = { showSettingsDialog = false },
        )
    }
}
