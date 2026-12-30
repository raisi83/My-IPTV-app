package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.EpgNowNext
import com.example.model.EpgProgramme
import com.example.model.matchesFavorite
import com.example.ui.common.OkToTypeContainer
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.playlist.displayGroupTitle
import kotlinx.coroutines.delay

/**
 * Fullscreen-height flat TV Search panel reachable from the left side menu.
 * Uses onPreviewKeyEvent on the text field so D-pad Down/Back/Left/Right NEVER get trapped.
 */
@Composable
fun TvSearchOverlay(
    channels: List<Channel>,
    epgByChannelId: Map<String, List<EpgProgramme>>,
    favoriteStreamUrls: Set<String>,
    nowEpochMs: Long,
    initialQuery: String,
    onQueryChange: (String) -> Unit,
    onSelectChannel: (Channel) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)

    val inputFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }

    val matching = remember(channels, initialQuery) {
        val q = initialQuery.trim()
        if (q.isEmpty()) {
            channels.take(40)
        } else {
            channels.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.groupTitle.contains(q, ignoreCase = true)
            }.take(80)
        }
    }

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { inputFocus.requestFocus() }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("tv_search_overlay"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OkToTypeContainer(
                    isEmpty = initialQuery.isEmpty(),
                    onEscapeDirection = { dir ->
                        if (dir == FocusDirection.Down) {
                            if (matching.isNotEmpty()) {
                                runCatching { firstResultFocus.requestFocus() }
                            } else {
                                runCatching { closeFocus.requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    },
                ) { okToTypeModifier, interactionSource ->
                    OutlinedTextField(
                        value = initialQuery,
                        onValueChange = onQueryChange,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(inputFocus)
                            .then(okToTypeModifier)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown &&
                                    (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                                ) {
                                    onDismiss()
                                    true
                                } else {
                                    false
                                }
                            }
                            .testTag("tv_search_input"),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            textDirection = TextDirection.Content,
                        ),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_channels_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailingIcon = {
                            if (initialQuery.isNotEmpty()) {
                                TvSearchIconAction(
                                    icon = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.clear_filter),
                                    onClick = { onQueryChange("") },
                                    testTag = "tv_search_clear",
                                )
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                }

                TvSearchIconAction(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.dismiss),
                    onClick = onDismiss,
                    testTag = "tv_search_close",
                    focusRequester = closeFocus,
                )
            }

            Text(
                text = stringResource(R.string.channels_count_format, matching.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (matching.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_filter_matches),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("tv_search_results"),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(matching, key = { _, ch -> ch.id }) { index, channel ->
                        val epg = remember(epgByChannelId, channel.id, nowEpochMs) {
                            EpgNowNext.compute(epgByChannelId[channel.id], nowEpochMs)
                        }
                        TvSearchResultRow(
                            number = index + 1,
                            channel = channel,
                            epg = epg,
                            isFavorite = channel.matchesFavorite(favoriteStreamUrls),
                            focusRequester = if (index == 0) firstResultFocus else null,
                            onClick = { onSelectChannel(channel) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSearchResultRow(
    number: Int,
    channel: Channel,
    epg: EpgNowNext?,
    isFavorite: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .then(focusMod)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag("tv_search_result_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                textDirection = TextDirection.Ltr,
            ),
            color = subColor,
            modifier = Modifier.width(34.dp),
        )
        ChannelLogoBox(
            channelName = displayChannelName(channel),
            logoUrl = channel.logoUrl,
            modifier = Modifier.size(34.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayChannelName(channel),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDirection = TextDirection.Content,
                    ),
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = displayGroupTitle(channel.groupTitle),
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (epg?.current != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = epg.current.title,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    LinearProgressIndicator(
                        progress = { epg.progress },
                        modifier = Modifier
                            .width(88.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        trackColor = if (isFocused) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.28f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSearchIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    focusRequester: FocusRequester? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Box(
        modifier = Modifier
            .size(48.dp)
            .then(focusMod)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
