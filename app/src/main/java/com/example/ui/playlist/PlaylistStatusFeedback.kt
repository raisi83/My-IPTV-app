package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LoginSourceMode
import com.example.model.PlaylistErrorKind
import com.example.model.PlaylistNetworkErrorKind
import com.example.model.PlaylistUiState

@Composable
internal fun PlaylistStatusFeedback(
    playlistState: PlaylistUiState,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    retryFocusRequester: FocusRequester? = null,
    sourceMode: LoginSourceMode = LoginSourceMode.M3U_URL,
) {
    when (playlistState) {
        is PlaylistUiState.Loading -> {
            val isXtream = sourceMode == LoginSourceMode.XTREAM
            StatusCard(
                icon = null,
                title = stringResource(
                    if (isXtream) R.string.xtream_loading_title else R.string.loading_playlist_title
                ),
                message = stringResource(
                    if (isXtream) R.string.xtream_loading_subtitle else R.string.loading_playlist_subtitle
                ),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                accentColor = MaterialTheme.colorScheme.primary,
                showProgress = true,
                testTag = "playlist_loading_card",
            )
        }

        is PlaylistUiState.Error -> {
            val isXtream = sourceMode == LoginSourceMode.XTREAM
            val (icon, title, message, containerColor, accentColor) = when (playlistState.kind) {
                PlaylistErrorKind.INVALID_URL -> StatusStyle(
                    icon = Icons.Rounded.ErrorOutline,
                    title = stringResource(R.string.error_invalid_url_title),
                    message = stringResource(
                        if (isXtream) R.string.xtream_error_missing_fields_message else R.string.error_invalid_url_message
                    ),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    accentColor = MaterialTheme.colorScheme.error,
                )

                PlaylistErrorKind.EMPTY_PLAYLIST -> StatusStyle(
                    icon = Icons.Rounded.PlaylistRemove,
                    title = stringResource(
                        if (isXtream) R.string.xtream_error_empty_title else R.string.error_empty_playlist_title
                    ),
                    message = stringResource(
                        if (isXtream) R.string.xtream_error_empty_message else R.string.error_empty_playlist_message
                    ),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                )

                PlaylistErrorKind.XTREAM_WRONG_CREDENTIALS -> StatusStyle(
                    icon = Icons.Rounded.Lock,
                    title = stringResource(R.string.xtream_error_wrong_credentials_title),
                    message = stringResource(R.string.xtream_error_wrong_credentials_message),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    accentColor = MaterialTheme.colorScheme.error,
                )

                PlaylistErrorKind.XTREAM_EXPIRED_ACCOUNT -> StatusStyle(
                    icon = Icons.Rounded.EventBusy,
                    title = stringResource(R.string.xtream_error_expired_title),
                    message = stringResource(R.string.xtream_error_expired_message),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                )

                PlaylistErrorKind.XTREAM_SERVER_UNREACHABLE -> StatusStyle(
                    icon = Icons.Rounded.WifiOff,
                    title = stringResource(R.string.xtream_error_unreachable_title),
                    message = stringResource(R.string.xtream_error_unreachable_message),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    accentColor = MaterialTheme.colorScheme.error,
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
                showRetry = playlistState.kind != PlaylistErrorKind.INVALID_URL &&
                    playlistState.kind != PlaylistErrorKind.XTREAM_WRONG_CREDENTIALS &&
                    playlistState.kind != PlaylistErrorKind.XTREAM_EXPIRED_ACCOUNT,
                onRetry = onRetry,
                onDismiss = onDismissError,
                retryFocusRequester = retryFocusRequester,
                testTag = "playlist_error_card",
            )
        }

        else -> Unit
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
        shape = RoundedCornerShape(8.dp),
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
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp),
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
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .then(
                                    if (retryFocusRequester != null) {
                                        Modifier.focusRequester(retryFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp)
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
