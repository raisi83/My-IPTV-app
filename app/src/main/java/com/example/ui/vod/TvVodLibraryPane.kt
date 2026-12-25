package com.example.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.example.viewmodel.VodViewModel
import kotlinx.coroutines.delay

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
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { onSearchQueryChange("") }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = searchQuery,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.clear_filter),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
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

@Composable
private fun TvVodCategoryRow(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val fgColor = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(42.dp)
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(
                    when {
                        isFocused -> MaterialTheme.colorScheme.onPrimary
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> Color.Transparent
                    }
                ),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                textDirection = TextDirection.Content,
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TvPosterTile(
    title: String,
    posterUrl: String?,
    year: String?,
    rating: String?,
    progressFraction: Float?,
    isSeries: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(focusMod)
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(if (isFocused) 3.dp else 0.dp)
            .testTag("vod_poster_card"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            PosterImage(
                url = posterUrl,
                title = title,
                isSeries = isSeries,
                modifier = Modifier.fillMaxSize(),
            )
            if (!rating.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xD90A0D12))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = rating,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = Color.White,
                    )
                }
            }
            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Black.copy(alpha = 0.6f),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                    textDirection = TextDirection.Content,
                ),
                color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!year.isNullOrBlank()) {
                Text(
                    text = year,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                    color = if (isFocused) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TvContinueWatchingTile(
    entry: VodProgressEntry,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .width(216.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(8.dp)
            .testTag("continue_watching_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 64.dp)
                .clip(RoundedCornerShape(4.dp)),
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
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(2.dp)
                    .size(16.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = entry.seriesTitle ?: entry.title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Content,
                ),
                color = fgColor,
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
                color = subColor,
                maxLines = 1,
            )
            if (entry.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { entry.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp)),
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    trackColor = if (isFocused) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                )
            }
        }
    }
}

@Composable
private fun TvVodSearchDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val inputFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { inputFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.tv_nav_search),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    placeholder = { Text(text = stringResource(R.string.tv_nav_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocus)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        runCatching { doneFocus.requestFocus() }
                                        true
                                    }
                                    Key.Back, Key.Escape -> {
                                        onDismiss()
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .testTag("tv_vod_search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    if (query.isNotEmpty()) {
                        TvFlatDialogButton(
                            label = stringResource(R.string.clear_filter),
                            highlighted = false,
                            onClick = { onQueryChange("") },
                        )
                    }
                    TvFlatDialogButton(
                        label = stringResource(R.string.player_back),
                        highlighted = true,
                        focusRequester = doneFocus,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvFlatDialogButton(
    label: String,
    highlighted: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        highlighted -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Box(
        modifier = Modifier
            .then(focusMod)
            .minimumInteractiveComponentSize()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fgColor,
        )
    }
}

@Composable
private fun TvVodSettingsDialog(
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    onOpenBuffer: (() -> Unit)?,
    onOpenChangeSource: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .widthIn(max = 400.dp),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.tv_nav_settings),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                var used = false
                fun nextFocus(): FocusRequester? = if (!used) { used = true; firstFocus } else null

                if (canRefresh) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.reload_playlist),
                        focusRequester = nextFocus(),
                        onClick = onRefresh,
                    )
                }
                if (onOpenBuffer != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Speed,
                        label = stringResource(R.string.player_buffer_button),
                        focusRequester = nextFocus(),
                        onClick = onOpenBuffer,
                    )
                }
                TvVodSettingsRow(
                    icon = Icons.Rounded.Link,
                    label = stringResource(R.string.tv_xtream_edit_button),
                    focusRequester = nextFocus(),
                    onClick = onOpenChangeSource,
                )
                TvVodSettingsRow(
                    icon = Icons.Rounded.Language,
                    label = stringResource(R.string.language_button_cd),
                    focusRequester = nextFocus(),
                    onClick = onOpenLanguage,
                )
                if (onOpenAppearance != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Palette,
                        label = stringResource(R.string.tv_appearance_title),
                        focusRequester = nextFocus(),
                        onClick = onOpenAppearance,
                    )
                }
                if (onOpenAbout != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Info,
                        label = stringResource(R.string.tv_about_title),
                        focusRequester = nextFocus(),
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvVodSettingsRow(
    icon: ImageVector,
    label: String,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(focusMod)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
