package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun MyIptvApp(
    viewModel: MainViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeChannel = state.activeChannel

    if (activeChannel != null) {
        val loaded = state.playlistState as? PlaylistUiState.Loaded
        val canZap = (loaded?.channels?.size ?: 0) > 1
        PlayerScreen(
            channel = activeChannel,
            canZapChannels = canZap,
            onPreviousChannel = viewModel::playPreviousChannel,
            onNextChannel = viewModel::playNextChannel,
            onBack = viewModel::closePlayer,
        )
    } else {
        PlaylistScreen(
            state = state,
            onUrlChange = viewModel::onUrlInputChange,
            onClearUrl = viewModel::clearUrlInput,
            onLoadPlaylist = { viewModel.loadPlaylist() },
            onReload = viewModel::reloadCurrentPlaylist,
            onDismissError = viewModel::dismissError,
            onOpenChangeUrlSheet = viewModel::openChangeUrlSheet,
            onDismissChangeUrlSheet = viewModel::dismissChangeUrlSheet,
            onGroupSelected = viewModel::onGroupSelected,
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onClearFilters = viewModel::clearFilters,
            onToggleGroupCollapsed = viewModel::toggleGroupCollapsed,
            onChannelClick = viewModel::openChannel,
            onChannelFocusRestored = viewModel::onChannelFocusRestored,
        )
    }
}
