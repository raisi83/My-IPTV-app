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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AppLanguage
import com.example.data.Channel
import com.example.data.PlaylistNetworkErrorKind
import kotlinx.coroutines.delay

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
    onOpenLanguageDialog: () -> Unit,
    onDismissLanguageDialog: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onToggleGroupCollapsed: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onChannelFocusRestored: () -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isTvDevice = rememberIsTvDevice()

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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.background,
                        ),
                        radius = 1400f,
                    )
                )
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isLandscapeWide = maxWidth >= 640.dp && maxWidth > maxHeight
            val useTvLayout = isTvDevice || isLandscapeWide

            if (state.showChangeUrlSheet) {
                ChangePlaylistUrlOverlay(
                    isTvLayout = useTvLayout,
                    urlInput = state.urlInput,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                    onLoadPlaylist = onLoadPlaylist,
                    onDismiss = onDismissChangeUrlSheet,
                )
            }

            if (state.showLanguageDialog) {
                LanguagePickerDialog(
                    selectedLanguage = state.appLanguage,
                    onSelectLanguage = onSelectLanguage,
                    onDismiss = onDismissLanguageDialog,
                )
            }

            AnimatedContent(
                targetState = state.playlistState is PlaylistUiState.Loaded,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playlist_mode_transition",
                modifier = Modifier.fillMaxSize(),
            ) { isLoaded ->
                if (isLoaded && state.playlistState is PlaylistUiState.Loaded) {
                    if (useTvLayout) {
                        TvLoadedChannelsView(
                            loaded = state.playlistState,
                            isTvDevice = isTvDevice,
                            selectedGroup = state.selectedGroup,
                            searchQuery = state.searchQuery,
                            lastFocusedChannelId = state.lastFocusedChannelId,
                            restoreChannelFocus = state.restoreChannelFocus,
                            onReload = onReload,
                            onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                            onOpenLanguageDialog = onOpenLanguageDialog,
                            onGroupSelected = onGroupSelected,
                            onSearchQueryChange = onSearchQueryChange,
                            onClearFilters = onClearFilters,
                            onChannelClick = onChannelClick,
                            onChannelFocusRestored = onChannelFocusRestored,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp),
                            ) {
                                PhoneLoadedChannelsView(
                                    loaded = state.playlistState,
                                    selectedGroup = state.selectedGroup,
                                    searchQuery = state.searchQuery,
                                    collapsedGroups = state.collapsedGroups,
                                    lastFocusedChannelId = state.lastFocusedChannelId,
                                    restoreChannelFocus = state.restoreChannelFocus,
                                    onReload = onReload,
                                    onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                                    onOpenLanguageDialog = onOpenLanguageDialog,
                                    onGroupSelected = onGroupSelected,
                                    onSearchQueryChange = onSearchQueryChange,
                                    onClearFilters = onClearFilters,
                                    onToggleGroupCollapsed = onToggleGroupCollapsed,
                                    onChannelClick = onChannelClick,
                                    onChannelFocusRestored = onChannelFocusRestored,
                                )
                            }
                        }
                    }
                } else {
                    if (useTvLayout) {
                        TvUrlEntryHomeView(
                            isTvDevice = isTvDevice,
                            urlInput = state.urlInput,
                            lastSavedUrl = state.lastSavedUrl,
                            playlistState = state.playlistState,
                            onUrlChange = onUrlChange,
                            onClearUrl = onClearUrl,
                            onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                            onLoadClick = {
                                keyboard?.hide()
                                onLoadPlaylist()
                            },
                            onRetry = {
                                keyboard?.hide()
                                onReload()
                            },
                            onDismissError = onDismissError,
                            onOpenLanguageDialog = onOpenLanguageDialog,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp),
                            ) {
                                PhoneUrlEntryHomeView(
                                    urlInput = state.urlInput,
                                    lastSavedUrl = state.lastSavedUrl,
                                    playlistState = state.playlistState,
                                    onUrlChange = onUrlChange,
                                    onClearUrl = onClearUrl,
                                    onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                                    onLoadClick = {
                                        keyboard?.hide()
                                        onLoadPlaylist()
                                    },
                                    onRetry = {
                                        keyboard?.hide()
                                        onReload()
                                    },
                                    onDismissError = onDismissError,
                                    onOpenLanguageDialog = onOpenLanguageDialog,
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
private fun TvUrlEntryHomeView(
    isTvDevice: Boolean,
    urlInput: String,
    lastSavedUrl: String,
    playlistState: PlaylistUiState,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    val isLoading = playlistState is PlaylistUiState.Loading
    val inputFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    val horizontalPad = if (isTvDevice) 32.dp else 20.dp
    val verticalPad = if (isTvDevice) 24.dp else 16.dp

    LaunchedEffect(Unit) {
        if (playlistState !is PlaylistUiState.Error) {
            runCatching { inputFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(playlistState) {
        if (playlistState is PlaylistUiState.Error) {
            delay(80L)
            runCatching { retryFocusRequester.requestFocus() }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalPad, vertical = verticalPad),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left column: Brand + Hero Banner
        Column(
            modifier = Modifier
                .weight(0.9f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start,
        ) {
            BrandHeader(onOpenLanguageDialog = onOpenLanguageDialog)
            Spacer(modifier = Modifier.height(18.dp))
            HeroBannerCard()
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.no_bundled_channels_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
        }

        // Right column: Remote-friendly URL entry + Status
        Column(
            modifier = Modifier
                .weight(1.1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            UrlEntryCard(
                urlInput = urlInput,
                lastSavedUrl = lastSavedUrl,
                isLoading = isLoading,
                showRemoteHelpers = true,
                onUrlChange = onUrlChange,
                onClearUrl = onClearUrl,
                onPasteUrl = onPasteUrl,
                onLoadClick = onLoadClick,
                inputFocusRequester = inputFocusRequester,
            )

            PlaylistStatusFeedback(
                playlistState = playlistState,
                onRetry = onRetry,
                onDismissError = onDismissError,
                retryFocusRequester = retryFocusRequester,
            )
        }
    }
}

@Composable
private fun PhoneUrlEntryHomeView(
    urlInput: String,
    lastSavedUrl: String,
    playlistState: PlaylistUiState,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    val isLoading = playlistState is PlaylistUiState.Loading

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandHeader(
            onOpenLanguageDialog = onOpenLanguageDialog,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(modifier = Modifier.height(22.dp))
        HeroBannerCard()
        Spacer(modifier = Modifier.height(20.dp))

        UrlEntryCard(
            urlInput = urlInput,
            lastSavedUrl = lastSavedUrl,
            isLoading = isLoading,
            showRemoteHelpers = false,
            onUrlChange = onUrlChange,
            onClearUrl = onClearUrl,
            onPasteUrl = onPasteUrl,
            onLoadClick = onLoadClick,
        )

        Spacer(modifier = Modifier.height(16.dp))

        PlaylistStatusFeedback(
            playlistState = playlistState,
            onRetry = onRetry,
            onDismissError = onDismissError,
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.no_bundled_channels_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BrandHeader(
    onOpenLanguageDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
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
        Column(modifier = Modifier.weight(1f)) {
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
}

@Composable
private fun HeroBannerCard() {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_playlist_1798095662361)
    } else {
        null
    }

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
}

@Composable
private fun UrlEntryCard(
    urlInput: String,
    lastSavedUrl: String,
    isLoading: Boolean,
    showRemoteHelpers: Boolean,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    inputFocusRequester: FocusRequester? = null,
) {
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
                modifier = if (inputFocusRequester != null) {
                    Modifier.focusRequester(inputFocusRequester)
                } else {
                    Modifier
                },
            )

            if (showRemoteHelpers) {
                RemoteUrlHelperRow(
                    urlInput = urlInput,
                    enabled = !isLoading,
                    onUrlChange = onUrlChange,
                    onPasteUrl = onPasteUrl,
                    onClearUrl = onClearUrl,
                )
            }

            Button(
                onClick = onLoadClick,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.5.dp, scaleOnFocus = 1.02f)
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
}

@Composable
private fun PlaylistStatusFeedback(
    playlistState: PlaylistUiState,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    retryFocusRequester: FocusRequester? = null,
) {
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

                PlaylistErrorKind.NETWORK_ERROR -> {
                    val resolvedMessage = when (playlistState.networkErrorKind) {
                        PlaylistNetworkErrorKind.HTTP_STATUS -> {
                            val code = playlistState.httpCode ?: 0
                            val msg = playlistState.httpMessage
                            if (!msg.isNullOrBlank()) {
                                stringResource(R.string.error_network_http_status_with_message, code, msg)
                            } else {
                                stringResource(R.string.error_network_http_status, code)
                            }
                        }

                        PlaylistNetworkErrorKind.FILE_TOO_LARGE ->
                            stringResource(R.string.error_network_file_too_large)

                        PlaylistNetworkErrorKind.UNKNOWN_HOST ->
                            stringResource(R.string.error_network_unknown_host)

                        PlaylistNetworkErrorKind.TIMEOUT ->
                            stringResource(R.string.error_network_timeout)

                        PlaylistNetworkErrorKind.IO_ERROR ->
                            playlistState.detail?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.error_network_io)

                        null ->
                            playlistState.detail?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.error_network_fallback)
                    }
                    StatusStyle(
                        icon = Icons.Rounded.WifiOff,
                        title = stringResource(R.string.error_network_title),
                        message = resolvedMessage,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        accentColor = MaterialTheme.colorScheme.error,
                    )
                }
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
                retryFocusRequester = retryFocusRequester,
                testTag = "playlist_error_card",
            )
        }

        else -> Unit
    }
}

/**
 * Landscape Android TV / wide screen layout:
 * Groups list on the left, Channels list on the right, with clear D-pad focus
 * and automatic focus restoration to the last watched channel on Back from player.
 */
@Composable
private fun TvLoadedChannelsView(
    loaded: PlaylistUiState.Loaded,
    isTvDevice: Boolean,
    selectedGroup: String?,
    searchQuery: String,
    lastFocusedChannelId: String?,
    restoreChannelFocus: Boolean,
    onReload: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onChannelClick: (Channel) -> Unit,
    onChannelFocusRestored: () -> Unit,
) {
    val visibleChannels = remember(loaded.channels, selectedGroup, searchQuery) {
        MainViewModel.filteredChannels(loaded.channels, selectedGroup, searchQuery)
    }
    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val targetChannelRequester = remember { FocusRequester() }
    val horizontalPad = if (isTvDevice) 28.dp else 16.dp
    val verticalPad = if (isTvDevice) 20.dp else 12.dp

    LaunchedEffect(restoreChannelFocus, lastFocusedChannelId, visibleChannels) {
        if (restoreChannelFocus && lastFocusedChannelId != null) {
            val targetIndex = visibleChannels.indexOfFirst { it.id == lastFocusedChannelId }
            if (targetIndex >= 0) {
                channelListState.scrollToItem(targetIndex)
                delay(60L)
                runCatching { targetChannelRequester.requestFocus() }
            }
            onChannelFocusRestored()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalPad, vertical = verticalPad),
    ) {
        // Compact TV Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
            Column(modifier = Modifier.widthIn(min = 120.dp, max = 220.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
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

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                    .testTag("channel_search_input"),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Content,
                ),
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
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.dpadIconFocusRing(),
                        ) {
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

            OutlinedButton(
                onClick = onReload,
                modifier = Modifier
                    .height(48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                    .testTag("reload_playlist_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.reload_playlist), maxLines = 1)
            }

            Button(
                onClick = onOpenChangeUrlSheet,
                modifier = Modifier
                    .height(48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                    .testTag("change_url_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.tv_edit_url_button), maxLines = 1)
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

        // Two-pane body: Groups left, Channels right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Left pane: Groups
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(0.32f)
                    .widthIn(min = 200.dp, max = 300.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = stringResource(R.string.tv_groups_heading),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    LazyColumn(
                        state = groupListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("tv_groups_list"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = "__tv_all__") {
                            TvGroupListItem(
                                title = stringResource(R.string.tv_all_channels),
                                count = loaded.channels.size,
                                isSelected = selectedGroup == null,
                                onClick = { onGroupSelected(null) },
                            )
                        }
                        items(loaded.groups, key = { it.title }) { group ->
                            TvGroupListItem(
                                title = displayGroupTitle(group.title),
                                count = group.channels.size,
                                isSelected = selectedGroup == group.title,
                                onClick = { onGroupSelected(group.title) },
                            )
                        }
                    }
                }
            }

            // Right pane: Channels
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(0.68f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = selectedGroup?.let { displayGroupTitle(it) }
                                ?: stringResource(R.string.tv_all_channels),
                            style = MaterialTheme.typography.titleSmall.copy(
                                textDirection = TextDirection.Content,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.channels_count_format, visibleChannels.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (visibleChannels.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(24.dp),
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
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = stringResource(R.string.no_filter_matches),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = onClearFilters,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(text = stringResource(R.string.clear_filter))
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("channel_list"),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                        ) {
                            items(
                                items = visibleChannels,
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhoneLoadedChannelsView(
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
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                .testTag("channel_search_input"),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.Content,
            ),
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
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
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
                        modifier = Modifier
                            .height(48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.clear_filter))
                    }
                }
            }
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
    retryFocusRequester: FocusRequester? = null,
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
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .then(
                                    if (!showRetry && retryFocusRequester != null) {
                                        Modifier.focusRequester(retryFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp),
                        ) {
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
                            modifier = Modifier
                                .then(
                                    if (retryFocusRequester != null) {
                                        Modifier.focusRequester(retryFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp)
                                .testTag("retry_playlist_button"),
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
