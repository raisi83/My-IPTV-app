package com.example.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.Channel
import com.example.data.M3uParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    state: MainUiState,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onLoadPlaylist: () -> Unit,
    onReload: () -> Unit,
    onDismissError: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onDismissChangeUrlSheet: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onToggleGroupCollapsed: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun readClipboardUrl(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.background,
                        ),
                        radius = 1200f,
                    )
                )
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
            ) {
                AnimatedContent(
                    targetState = state.playlistState is PlaylistUiState.Loaded,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "playlist_mode_transition",
                ) { isLoaded ->
                    if (isLoaded && state.playlistState is PlaylistUiState.Loaded) {
                        LoadedChannelsView(
                            loaded = state.playlistState,
                            selectedGroup = state.selectedGroup,
                            searchQuery = state.searchQuery,
                            collapsedGroups = state.collapsedGroups,
                            onReload = onReload,
                            onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                            onGroupSelected = onGroupSelected,
                            onSearchQueryChange = onSearchQueryChange,
                            onClearFilters = onClearFilters,
                            onToggleGroupCollapsed = onToggleGroupCollapsed,
                            onChannelClick = onChannelClick,
                        )
                    } else {
                        UrlEntryHomeView(
                            urlInput = state.urlInput,
                            lastSavedUrl = state.lastSavedUrl,
                            playlistState = state.playlistState,
                            onUrlChange = onUrlChange,
                            onClearUrl = onClearUrl,
                            onPasteUrl = {
                                readClipboardUrl()?.let { onUrlChange(it) }
                            },
                            onLoadClick = {
                                keyboard?.hide()
                                onLoadPlaylist()
                            },
                            onRetry = {
                                keyboard?.hide()
                                onReload()
                            },
                            onDismissError = onDismissError,
                        )
                    }
                }
            }
        }
    }

    if (state.showChangeUrlSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissChangeUrlSheet,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .windowInsetsPadding(WindowInsets(0, 0, 0, 0)),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.change_playlist_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissChangeUrlSheet) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                }

                PlaylistUrlInputField(
                    urlInput = state.urlInput,
                    enabled = true,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                    onSubmit = {
                        keyboard?.hide()
                        onLoadPlaylist()
                    },
                    testTag = "sheet_url_input",
                )

                Text(
                    text = stringResource(R.string.http_supported_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismissChangeUrlSheet,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sheet_cancel_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            keyboard?.hide()
                            onLoadPlaylist()
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("sheet_load_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.load_playlist),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UrlEntryHomeView(
    urlInput: String,
    lastSavedUrl: String,
    playlistState: PlaylistUiState,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
) {
    val isLoading = playlistState is PlaylistUiState.Loading
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_playlist_1798095662361)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Brand Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.subtitle_player),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Hero Banner Illustration
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = R.drawable.img_empty_playlist_1798095662361,
                    contentDescription = stringResource(R.string.empty_illustration_cd),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                                ),
                                startY = 180f,
                            )
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.empty_home_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.empty_home_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // URL Input Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.playlist_url_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (lastSavedUrl.isNotBlank() && urlInput.trim() == lastSavedUrl) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.last_used_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                PlaylistUrlInputField(
                    urlInput = urlInput,
                    enabled = !isLoading,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = onPasteUrl,
                    onSubmit = onLoadClick,
                    testTag = "playlist_url_input",
                )

                Button(
                    onClick = onLoadClick,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("load_playlist_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.loading_playlist_title),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.load_playlist),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.http_supported_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Dynamic Status Card (Loading / Invalid URL / Empty Playlist / Network Error)
        when (playlistState) {
            is PlaylistUiState.Loading -> {
                StatusCard(
                    icon = null,
                    title = stringResource(R.string.loading_playlist_title),
                    message = stringResource(R.string.loading_playlist_subtitle),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                    showProgress = true,
                    testTag = "playlist_loading_card",
                )
            }

            is PlaylistUiState.Error -> {
                val (icon, title, message, containerColor, accentColor) = when (playlistState.kind) {
                    PlaylistErrorKind.INVALID_URL -> StatusStyle(
                        icon = Icons.Rounded.ErrorOutline,
                        title = stringResource(R.string.error_invalid_url_title),
                        message = stringResource(R.string.error_invalid_url_message),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        accentColor = MaterialTheme.colorScheme.error,
                    )

                    PlaylistErrorKind.EMPTY_PLAYLIST -> StatusStyle(
                        icon = Icons.Rounded.PlaylistRemove,
                        title = stringResource(R.string.error_empty_playlist_title),
                        message = stringResource(R.string.error_empty_playlist_message),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                    )

                    PlaylistErrorKind.NETWORK_ERROR -> StatusStyle(
                        icon = Icons.Rounded.WifiOff,
                        title = stringResource(R.string.error_network_title),
                        message = playlistState.detail?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.error_network_fallback),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        accentColor = MaterialTheme.colorScheme.error,
                    )
                }

                StatusCard(
                    icon = icon,
                    title = title,
                    message = message,
                    containerColor = containerColor,
                    accentColor = accentColor,
                    showRetry = playlistState.kind != PlaylistErrorKind.INVALID_URL,
                    onRetry = onRetry,
                    onDismiss = onDismissError,
                    testTag = "playlist_error_card",
                )
            }

            else -> Unit
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.no_bundled_channels_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    selectedGroup: String?,
    searchQuery: String,
    collapsedGroups: Set<String>,
    onReload: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onToggleGroupCollapsed: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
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
                modifier = Modifier.testTag("reload_playlist_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.reload_playlist),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = onOpenChangeUrlSheet,
                modifier = Modifier.testTag("change_url_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = stringResource(R.string.edit_url),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("channel_search_input"),
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(R.string.search_channels_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.clear_filter),
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stringResource(R.string.no_filter_matches),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(
                        onClick = onClearFilters,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.clear_filter))
                    }
                }
            }
        } else {
            LazyColumn(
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
                            ChannelRowCard(
                                channel = channel,
                                onClick = { onChannelClick(channel) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistUrlInputField(
    urlInput: String,
    enabled: Boolean,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onSubmit: () -> Unit,
    testTag: String,
) {
    val isInvalidHint = urlInput.isNotBlank() && !M3uParser.isValidHttpUrl(urlInput)

    OutlinedTextField(
        value = urlInput,
        onValueChange = onUrlChange,
        enabled = enabled,
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        placeholder = {
            Text(
                text = stringResource(R.string.playlist_url_placeholder),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
        ),
        isError = isInvalidHint,
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = if (isInvalidHint) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (urlInput.isNotEmpty()) {
                    IconButton(onClick = onClearUrl) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.clear_url),
                        )
                    }
                } else {
                    IconButton(
                        onClick = onPasteUrl,
                        modifier = Modifier.testTag("paste_url_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.paste_url),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            errorBorderColor = MaterialTheme.colorScheme.error,
        ),
    )
}

private data class StatusStyle(
    val icon: ImageVector,
    val title: String,
    val message: String,
    val containerColor: Color,
    val accentColor: Color,
)

@Composable
private fun StatusCard(
    icon: ImageVector?,
    title: String,
    message: String,
    containerColor: Color,
    accentColor: Color,
    showProgress: Boolean = false,
    showRetry: Boolean = false,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = accentColor,
                        )
                    } else if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = accentColor,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                    )
                }
            }

            if (showRetry || onDismiss != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onDismiss != null) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.dismiss),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (showRetry && onRetry != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            modifier = Modifier.testTag("retry_playlist_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.retry))
                        }
                    }
                }
            }
        }
    }
}
