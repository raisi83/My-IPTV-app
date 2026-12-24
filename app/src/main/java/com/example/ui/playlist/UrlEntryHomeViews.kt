package com.example.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.PlaylistUiState
import kotlinx.coroutines.delay

@Composable
internal fun TvUrlEntryHomeView(
    isTvDevice: Boolean,
    state: MainUiState,
    onSelectSourceMode: (LoginSourceMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    onXtreamServerUrlChange: (String) -> Unit,
    onXtreamUsernameChange: (String) -> Unit,
    onXtreamPasswordChange: (String) -> Unit,
    onPasteXtreamServer: () -> Unit,
    onLoginXtream: () -> Unit,
    onClearSavedXtream: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    val isLoading = state.playlistState is PlaylistUiState.Loading
    val inputFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    val horizontalPad = if (isTvDevice) 32.dp else 20.dp
    val verticalPad = if (isTvDevice) 24.dp else 16.dp

    LaunchedEffect(state.sourceMode) {
        if (state.playlistState !is PlaylistUiState.Error) {
            runCatching { inputFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(state.playlistState) {
        if (state.playlistState is PlaylistUiState.Error) {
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
            BrandHeader(
                onOpenLanguageDialog = onOpenLanguageDialog,
                onOpenEpgDialog = onOpenEpgDialog,
            )
            Spacer(modifier = Modifier.height(18.dp))
            HeroBannerCard()
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.no_bundled_channels_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
        }

        // Right column: Source mode toggle + M3U/Xtream entry + Status
        Column(
            modifier = Modifier
                .weight(1.1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SourceModeToggle(
                selectedMode = state.sourceMode,
                enabled = !isLoading,
                onSelectMode = onSelectSourceMode,
            )

            if (state.sourceMode == LoginSourceMode.M3U_URL) {
                UrlEntryCard(
                    urlInput = state.urlInput,
                    lastSavedUrl = state.lastSavedUrl,
                    isLoading = isLoading,
                    showRemoteHelpers = true,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = onPasteUrl,
                    onLoadClick = onLoadClick,
                    inputFocusRequester = inputFocusRequester,
                )
            } else {
                XtreamLoginCard(
                    serverUrl = state.xtreamServerUrl,
                    username = state.xtreamUsername,
                    password = state.xtreamPassword,
                    hasSavedCredentials = state.hasSavedXtreamCredentials,
                    isLoading = isLoading,
                    showRemoteHelpers = true,
                    onServerUrlChange = onXtreamServerUrlChange,
                    onUsernameChange = onXtreamUsernameChange,
                    onPasswordChange = onXtreamPasswordChange,
                    onPasteServerUrl = onPasteXtreamServer,
                    onLoginClick = onLoginXtream,
                    onClearSavedCredentials = onClearSavedXtream,
                    serverFocusRequester = inputFocusRequester,
                )
            }

            PlaylistStatusFeedback(
                playlistState = state.playlistState,
                sourceMode = state.sourceMode,
                onRetry = onRetry,
                onDismissError = onDismissError,
                retryFocusRequester = retryFocusRequester,
            )
        }
    }
}

@Composable
internal fun PhoneUrlEntryHomeView(
    state: MainUiState,
    onSelectSourceMode: (LoginSourceMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadClick: () -> Unit,
    onXtreamServerUrlChange: (String) -> Unit,
    onXtreamUsernameChange: (String) -> Unit,
    onXtreamPasswordChange: (String) -> Unit,
    onPasteXtreamServer: () -> Unit,
    onLoginXtream: () -> Unit,
    onClearSavedXtream: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    val isLoading = state.playlistState is PlaylistUiState.Loading

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandHeader(
            onOpenLanguageDialog = onOpenLanguageDialog,
            onOpenEpgDialog = onOpenEpgDialog,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(modifier = Modifier.height(18.dp))
        HeroBannerCard()
        Spacer(modifier = Modifier.height(16.dp))

        SourceModeToggle(
            selectedMode = state.sourceMode,
            enabled = !isLoading,
            onSelectMode = onSelectSourceMode,
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (state.sourceMode == LoginSourceMode.M3U_URL) {
            UrlEntryCard(
                urlInput = state.urlInput,
                lastSavedUrl = state.lastSavedUrl,
                isLoading = isLoading,
                showRemoteHelpers = false,
                onUrlChange = onUrlChange,
                onClearUrl = onClearUrl,
                onPasteUrl = onPasteUrl,
                onLoadClick = onLoadClick,
            )
        } else {
            XtreamLoginCard(
                serverUrl = state.xtreamServerUrl,
                username = state.xtreamUsername,
                password = state.xtreamPassword,
                hasSavedCredentials = state.hasSavedXtreamCredentials,
                isLoading = isLoading,
                showRemoteHelpers = false,
                onServerUrlChange = onXtreamServerUrlChange,
                onUsernameChange = onXtreamUsernameChange,
                onPasswordChange = onXtreamPasswordChange,
                onPasteServerUrl = onPasteXtreamServer,
                onLoginClick = onLoginXtream,
                onClearSavedCredentials = onClearSavedXtream,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        PlaylistStatusFeedback(
            playlistState = state.playlistState,
            sourceMode = state.sourceMode,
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
