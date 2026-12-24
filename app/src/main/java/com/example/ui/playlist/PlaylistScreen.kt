package com.example.ui.playlist

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.MainUiState
import com.example.model.PlaylistUiState
import kotlinx.coroutines.launch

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
    onToggleFavorite: (Channel) -> Unit,
    onChannelFocusRestored: () -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isTvDevice = rememberIsTvDevice()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    fun handleToggleFavorite(channel: Channel) {
        val wasFavorite = channel.streamUrl in state.favoriteStreamUrls
        onToggleFavorite(channel)
        val displayName = channel.fallbackIndex?.let {
            context.getString(R.string.channel_fallback_name_format, it)
        } ?: channel.name
        val message = context.getString(
            if (wasFavorite) R.string.favorite_removed else R.string.favorite_added,
            displayName,
        )
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun readClipboardUrl(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                            favoriteStreamUrls = state.favoriteStreamUrls,
                            lastFocusedChannelId = state.lastFocusedChannelId,
                            restoreChannelFocus = state.restoreChannelFocus,
                            onReload = onReload,
                            onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                            onOpenLanguageDialog = onOpenLanguageDialog,
                            onGroupSelected = onGroupSelected,
                            onSearchQueryChange = onSearchQueryChange,
                            onClearFilters = onClearFilters,
                            onChannelClick = onChannelClick,
                            onToggleFavorite = ::handleToggleFavorite,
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
                                    favoriteStreamUrls = state.favoriteStreamUrls,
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
                                    onToggleFavorite = ::handleToggleFavorite,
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
