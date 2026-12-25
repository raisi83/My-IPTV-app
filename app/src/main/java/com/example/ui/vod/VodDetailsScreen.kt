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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.MovieDetails
import com.example.model.MovieItem
import com.example.model.SeriesDetails
import com.example.model.SeriesEpisode
import com.example.model.SeriesItem
import com.example.model.VodContentType
import com.example.model.VodLoadState
import com.example.model.VodProgressEntry
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing
import com.example.ui.playlist.rememberIsTvDevice
import com.example.viewmodel.VodViewModel

@Composable
fun MovieDetailsScreen(
    movie: MovieItem,
    detailsState: VodLoadState<MovieDetails>,
    savedProgress: VodProgressEntry?,
    onPlay: (MovieDetails, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val playRequester = remember { FocusRequester() }
    val details = (detailsState as? VodLoadState.Loaded)?.data

    val isTvDevice = rememberIsTvDevice()
    LaunchedEffect(details != null) {
        if (details != null) runCatching { playRequester.requestFocus() }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTvDevice) {
                        Modifier.background(MaterialTheme.colorScheme.background)
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                    MaterialTheme.colorScheme.background,
                                )
                            )
                        )
                    }
                )
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "__top__") {
                DetailsTopBar(title = details?.name ?: movie.name, onBack = onBack)
            }

            item(key = "__header__") {
                DetailsHeader(
                    title = details?.name ?: movie.name,
                    posterUrl = details?.posterUrl ?: movie.posterUrl,
                    year = details?.year ?: movie.year,
                    rating = details?.rating ?: movie.rating,
                    extraMeta = listOfNotNull(details?.duration, details?.genre).joinToString(" • ").ifBlank { null },
                    isSeries = false,
                )
            }

            if (detailsState is VodLoadState.Loading) {
                item(key = "__loading__") {
                    Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (details != null) {
                item(key = "__actions__") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val isResumable = savedProgress?.isResumable == true
                        Button(
                            onClick = { onPlay(details, false) },
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .focusRequester(playRequester)
                                .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.03f)
                                .testTag("vod_play_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isResumable) {
                                    stringResource(
                                        R.string.vod_resume_at,
                                        VodViewModel.formatDuration(savedProgress!!.positionMs),
                                    )
                                } else {
                                    stringResource(R.string.player_play)
                                },
                            )
                        }

                        if (isResumable) {
                            OutlinedButton(
                                onClick = { onPlay(details, true) },
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                                    .testTag("vod_restart_button"),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(imageVector = Icons.Rounded.Replay, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.vod_play_from_start))
                            }
                        }
                    }
                }

                if (savedProgress?.isResumable == true && savedProgress.durationMs > 0L) {
                    item(key = "__progress__") {
                        LinearProgressIndicator(
                            progress = { savedProgress.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                    }
                }

                details.description?.let { plot ->
                    item(key = "__plot__") {
                        Text(
                            text = plot,
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SeriesDetailsScreen(
    series: SeriesItem,
    detailsState: VodLoadState<SeriesDetails>,
    selectedSeasonNumber: Int?,
    progressByKey: Map<String, VodProgressEntry>,
    onSelectSeason: (Int) -> Unit,
    onPlayEpisode: (SeriesDetails, SeriesEpisode, Boolean) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val isTvDevice = rememberIsTvDevice()
    val details = (detailsState as? VodLoadState.Loaded)?.data
    val activeSeason = details?.seasons?.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: details?.seasons?.firstOrNull()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTvDevice) {
                        Modifier.background(MaterialTheme.colorScheme.background)
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                    MaterialTheme.colorScheme.background,
                                )
                            )
                        )
                    }
                )
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "__top__") {
                DetailsTopBar(title = details?.name ?: series.name, onBack = onBack)
            }

            item(key = "__header__") {
                DetailsHeader(
                    title = details?.name ?: series.name,
                    posterUrl = details?.posterUrl ?: series.posterUrl,
                    year = details?.year ?: series.year,
                    rating = details?.rating ?: series.rating,
                    extraMeta = details?.genre,
                    isSeries = true,
                )
            }

            (details?.description ?: series.plot)?.let { plot ->
                item(key = "__plot__") {
                    Text(
                        text = plot,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (detailsState) {
                VodLoadState.Idle, VodLoadState.Loading -> {
                    item(key = "__loading__") {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }

                is VodLoadState.Error -> {
                    item(key = "__error__") {
                        VodErrorState(kind = detailsState.kind, onRetry = onRetry, modifier = Modifier.fillMaxWidth())
                    }
                }

                is VodLoadState.Loaded -> {
                    if (details!!.seasons.isNotEmpty()) {
                        item(key = "__seasons__") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(details.seasons, key = { it.seasonNumber }) { season ->
                                    val isSelected = season.seasonNumber == activeSeason?.seasonNumber
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { onSelectSeason(season.seasonNumber) },
                                        modifier = Modifier
                                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                                            .testTag("season_chip_${season.seasonNumber}"),
                                        label = {
                                            Text(
                                                text = season.name?.takeIf { it.isNotBlank() }
                                                    ?: stringResource(R.string.vod_season_format, season.seasonNumber),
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
                        }

                        if (activeSeason != null) {
                            items(activeSeason.episodes, key = { it.id }) { ep ->
                                val progress = progressByKey[
                                    VodProgressEntry.progressKeyFor(VodContentType.EPISODE, ep.id, details.id)
                                ]
                                EpisodeRowCard(
                                    episode = ep,
                                    progress = progress,
                                    onClick = { onPlayEpisode(details, ep, false) },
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
private fun DetailsTopBar(
    title: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .dpadIconFocusRing()
                .testTag("vod_details_back"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.player_back),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                textDirection = TextDirection.Content,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DetailsHeader(
    title: String,
    posterUrl: String?,
    year: String?,
    rating: String?,
    extraMeta: String?,
    isSeries: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(2f / 3f),
        ) {
            PosterImage(
                url = posterUrl,
                title = title,
                isSeries = isSeries,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Content,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!year.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = year,
                            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (!rating.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = rating,
                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
            if (!extraMeta.isNullOrBlank()) {
                Text(
                    text = extraMeta,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: SeriesEpisode,
    progress: VodProgressEntry?,
    onClick: () -> Unit,
) {
    val isTvDevice = rememberIsTvDevice()
    var isFocused by remember { mutableStateOf(false) }
    val cardColor = when {
        isTvDevice && isFocused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val titleColor = if (isTvDevice && isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isTvDevice && isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeBg = if (isTvDevice && isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = if (isTvDevice && isFocused) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val iconTint = if (isTvDevice && isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isTvDevice) {
                    Modifier.onFocusChanged { isFocused = it.isFocused }
                } else {
                    Modifier.dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.02f)
                }
            )
            .clip(RoundedCornerShape(if (isTvDevice) 6.dp else 14.dp))
            .clickable(onClick = onClick)
            .testTag("episode_card_${episode.id}"),
        shape = RoundedCornerShape(if (isTvDevice) 6.dp else 14.dp),
        color = cardColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (isTvDevice && isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(if (isTvDevice) 4.dp else 10.dp),
                    color = badgeBg,
                ) {
                    Text(
                        text = stringResource(R.string.vod_episode_badge_format, episode.episodeNumber),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDirection = TextDirection.Content,
                        ),
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildString {
                        if (!episode.duration.isNullOrBlank()) append(episode.duration)
                        if (progress?.isResumable == true) {
                            if (isNotEmpty()) append(" • ")
                            append(VodViewModel.formatDuration(progress.positionMs))
                        }
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            color = subColor,
                        )
                    }
                }
                if (progress?.completed == true) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.vod_watched_cd),
                        tint = iconTint,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.player_play),
                        tint = iconTint,
                    )
                }
            }
            if (progress?.isResumable == true && progress.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = if (isTvDevice && isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    trackColor = if (isTvDevice && isFocused) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
    }
}
