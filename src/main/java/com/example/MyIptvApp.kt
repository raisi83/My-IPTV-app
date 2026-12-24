package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.PlaylistUiState
import com.example.ui.player.MpvPlayerScreen
import com.example.ui.player.PlayerScreen
import com.example.ui.playlist.PlaylistScreen
import com.example.viewmodel.MainViewModel

@Composable
fun MyIptvApp(
    viewModel: MainViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activeChannel = state.activeChannel
    val enginePrefs = remember { context.getSharedPreferences("player_engine", Context.MODE_PRIVATE) }
    var useMpv by remember { mutableStateOf(enginePrefs.getBoolean("use_mpv", false)) }
    fun selectMpv(value: Boolean) {
        useMpv = value
        enginePrefs.edit().putBoolean("use_mpv", value).apply()
    }

    if (activeChannel != null) {
        val loaded = state.playlistState as? PlaylistUiState.Loaded
        val canZap = (loaded?.channels?.size ?: 0) > 1
        if (useMpv) {
            MpvPlayerScreen(
                channel = activeChannel,
                canZapChannels = canZap,
                onPreviousChannel = viewModel::playPreviousChannel,
                onNextChannel = viewModel::playNextChannel,
                onBack = viewModel::closePlayer,
                onUseExoPlayer = { selectMpv(false) },
            )
        } else PlayerScreen(
            channel = activeChannel,
            onUseMpv = { selectMpv(true) },
            canZapChannels = canZap,
            onPreviousChannel = viewModel::playPreviousChannel,
            onNextChannel = viewModel::playNextChannel,
            onBack = viewModel::closePlayer,
        )
    } else {
        PlaylistScreen(
            state = state,
            onSelectSourceMode = viewModel::selectSourceMode,
            onUrlChange = viewModel::onUrlInputChange,
            onClearUrl = viewModel::clearUrlInput,
            onLoadPlaylist = { viewModel.loadPlaylist() },
            onXtreamServerUrlChange = viewModel::onXtreamServerUrlChange,
            onXtreamUsernameChange = viewModel::onXtreamUsernameChange,
            onXtreamPasswordChange = viewModel::onXtreamPasswordChange,
            onLoginXtream = viewModel::loginXtream,
            onClearSavedXtream = viewModel::clearSavedXtreamCredentials,
            onReload = viewModel::reloadCurrentPlaylist,
            onDismissError = viewModel::dismissError,
            onOpenChangeUrlSheet = viewModel::openChangeUrlSheet,
            onDismissChangeUrlSheet = viewModel::dismissChangeUrlSheet,
            onOpenLanguageDialog = viewModel::openLanguageDialog,
            onDismissLanguageDialog = viewModel::dismissLanguageDialog,
            onSelectLanguage = { language ->
                if (viewModel.selectLanguage(language)) {
                    context.findActivityOrNull()?.recreate()
                }
            },
            onGroupSelected = viewModel::onGroupSelected,
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onClearFilters = viewModel::clearFilters,
            onToggleGroupCollapsed = viewModel::toggleGroupCollapsed,
            onChannelClick = viewModel::openChannel,
            onToggleFavorite = viewModel::toggleFavorite,
            onChannelFocusRestored = viewModel::onChannelFocusRestored,
        )
    }
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}
