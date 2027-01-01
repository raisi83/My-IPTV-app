package com.example.ui.playlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    val glowColor = MaterialTheme.colorScheme.primaryContainer
    val bgColor = MaterialTheme.colorScheme.background
    val sidebarWidth = if (isTvDevice) 300.dp else 244.dp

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

    Row(modifier = Modifier.fillMaxSize()) {
        // Start sidebar: TiviMate-inspired vertical source selector + utilities
        Column(
            modifier = Modifier
                .width(sidebarWidth)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(horizontal = if (isTvDevice) 20.dp else 14.dp, vertical = if (isTvDevice) 28.dp else 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.subtitle_player),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.change_playlist_title),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )

                EntrySidebarRow(
                    icon = Icons.Rounded.Link,
                    label = stringResource(R.string.source_mode_m3u),
                    isSelected = state.sourceMode == LoginSourceMode.M3U_URL,
                    enabled = !isLoading,
                    onClick = { onSelectSourceMode(LoginSourceMode.M3U_URL) },
                    testTag = "source_mode_m3u",
                )
                EntrySidebarRow(
                    icon = Icons.Rounded.Lock,
                    label = stringResource(R.string.source_mode_xtream),
                    isSelected = state.sourceMode == LoginSourceMode.XTREAM,
                    enabled = !isLoading,
                    onClick = { onSelectSourceMode(LoginSourceMode.XTREAM) },
                    testTag = "source_mode_xtream",
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                )

                EntrySidebarRow(
                    icon = Icons.AutoMirrored.Rounded.EventNote,
                    label = stringResource(R.string.epg_button_cd),
                    isSelected = false,
                    enabled = true,
                    onClick = onOpenEpgDialog,
                    testTag = "epg_button",
                )
                EntrySidebarRow(
                    icon = Icons.Rounded.Language,
                    label = stringResource(R.string.language_button_cd),
                    isSelected = false,
                    enabled = true,
                    onClick = onOpenLanguageDialog,
                    testTag = "language_button",
                )
            }

            Text(
                text = stringResource(R.string.no_bundled_channels_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }

        // Hairline divider separating navigation rail from form canvas
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )

        // End content canvas: Calm dark surface with subtle radial accent glow + centered form
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .drawBehind {
                    drawRect(bgColor)
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(glowColor.copy(alpha = 0.30f), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height * 0.12f),
                            radius = size.maxDimension * 0.72f,
                        )
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTvDevice) 40.dp else 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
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
}

@Composable
private fun EntrySidebarRow(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 120),
        label = "entry_sidebar_row_bg",
    )

    val contentColor = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onSurface
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .dpadFocusRing(
                shape = RoundedCornerShape(8.dp),
                borderWidth = 0.dp,
                scaleOnFocus = 1.0f,
                onFocusChange = { isFocused = it },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { selected = isSelected }
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (isSelected && !isFocused) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
    val glowColor = MaterialTheme.colorScheme.primaryContainer
    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(bgColor)
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.maxDimension * 0.65f,
                    )
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandHeader(
                onOpenLanguageDialog = onOpenLanguageDialog,
                onOpenEpgDialog = onOpenEpgDialog,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(modifier = Modifier.height(24.dp))

            SourceModeToggle(
                selectedMode = state.sourceMode,
                enabled = !isLoading,
                onSelectMode = onSelectSourceMode,
            )
            Spacer(modifier = Modifier.height(14.dp))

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

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.no_bundled_channels_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
