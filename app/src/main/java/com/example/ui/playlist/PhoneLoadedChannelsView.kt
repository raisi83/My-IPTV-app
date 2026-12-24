package com.example.ui.playlist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.PlaylistUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhoneLoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    selectedGroup: String?,
    searchQuery: String,
    collapsedGroups: Set<String>,
    lastFocusedChannelId: String?,
    restoreChannelFocus: Boolean,
    onReload: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onToggleGroupCollapsed: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onChannelFocusRestored: () -> Unit,
) {
    val visibleGroups = remember(loaded.groups, selectedGroup, searchQuery) {
        val query = searchQuery.trim()
        loaded.groups.mapNotNull { group ->
            if (selectedGroup != null && group.title != selectedGroup) {
                return@mapNotNull null
            }
            val matching = if (query.isEmpty()) {
                group.channels
            } else {
                group.channels.filter { channel ->
                    channel.name.contains(query, ignoreCase = true) ||
                        channel.groupTitle.contains(query, ignoreCase = true)
                }
            }
            if (matching.isEmpty()) null else group.copy(channels = matching)
        }
    }

    val listState = rememberLazyListState()
    val targetChannelRequester = remember { FocusRequester() }

    LaunchedEffect(restoreChannelFocus, lastFocusedChannelId, visibleGroups) {
        if (restoreChannelFocus && lastFocusedChannelId != null) {
            var flatIndex = 0
            var foundIndex = -1
            for (group in visibleGroups) {
                flatIndex++ // sticky header
                val isCollapsed = searchQuery.isBlank() &&
                    selectedGroup == null &&
                    group.title in collapsedGroups
                if (!isCollapsed) {
                    val idxInGroup = group.channels.indexOfFirst { it.id == lastFocusedChannelId }
                    if (idxInGroup >= 0) {
                        foundIndex = flatIndex + idxInGroup
                        break
                    }
                    flatIndex += group.channels.size
                }
            }
            if (foundIndex >= 0) {
                listState.scrollToItem(foundIndex)
                delay(60L)
                runCatching { targetChannelRequester.requestFocus() }
            }
            onChannelFocusRestored()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${stringResource(R.string.channels_count_format, loaded.channels.size)} • ${
                        stringResource(R.string.groups_count_format, loaded.groups.size)
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onReload,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("reload_playlist_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.reload_playlist),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = onOpenChangeUrlSheet,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("change_url_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = stringResource(R.string.edit_url),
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

        // Search Bar
        ChannelSearchField(
            searchQuery = searchQuery,
            onSearchQueryChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // Group Filter Chips
        if (loaded.groups.size > 1) {
            Spacer(modifier = Modifier.height(2.dp))
            GroupFilterRow(
                groups = loaded.groups,
                totalChannels = loaded.channels.size,
                selectedGroup = selectedGroup,
                onSelectGroup = onGroupSelected,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Grouped Channel List
        if (visibleGroups.isEmpty()) {
            EmptyFilterMatchesState(
                iconSize = 40.dp,
                outerPadding = 32.dp,
                onClearFilters = onClearFilters,
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("channel_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                visibleGroups.forEach { group ->
                    val isCollapsed = searchQuery.isBlank() &&
                        selectedGroup == null &&
                        group.title in collapsedGroups

                    stickyHeader(key = "header_${group.title}") {
                        GroupHeaderRow(
                            title = group.title,
                            count = group.channels.size,
                            isCollapsed = isCollapsed,
                            onToggle = { onToggleGroupCollapsed(group.title) },
                        )
                    }

                    if (!isCollapsed) {
                        items(
                            items = group.channels,
                            key = { it.id },
                        ) { channel ->
                            val isTarget = channel.id == lastFocusedChannelId
                            ChannelRowCard(
                                channel = channel,
                                onClick = { onChannelClick(channel) },
                                focusRequester = if (isTarget) targetChannelRequester else null,
                                isLastWatched = isTarget,
                            )
                        }
                    }
                }
            }
        }
    }
}
