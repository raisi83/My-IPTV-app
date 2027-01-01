package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.LoginSourceMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangePlaylistUrlOverlay(
    isTvLayout: Boolean,
    sourceMode: LoginSourceMode,
    urlInput: String,
    xtreamServerUrl: String,
    xtreamUsername: String,
    xtreamPassword: String,
    onSelectSourceMode: (LoginSourceMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadPlaylist: () -> Unit,
    onXtreamServerUrlChange: (String) -> Unit,
    onXtreamUsernameChange: (String) -> Unit,
    onXtreamPasswordChange: (String) -> Unit,
    onPasteXtreamServer: () -> Unit,
    onLoginXtream: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = if (isTvLayout) 20.dp else 0.dp, bottom = if (isTvLayout) 20.dp else 28.dp)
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
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.dpadIconFocusRing(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel),
                    )
                }
            }

            SourceModeToggle(
                selectedMode = sourceMode,
                enabled = true,
                onSelectMode = onSelectSourceMode,
            )

            if (sourceMode == LoginSourceMode.M3U_URL) {
                PlaylistUrlInputField(
                    urlInput = urlInput,
                    enabled = true,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = onPasteUrl,
                    onSubmit = {
                        keyboard?.hide()
                        onLoadPlaylist()
                    },
                    testTag = "sheet_url_input",
                    modifier = Modifier.focusRequester(inputFocusRequester),
                )

                RemoteUrlHelperRow(
                    urlInput = urlInput,
                    enabled = true,
                    onUrlChange = onUrlChange,
                    onPasteUrl = onPasteUrl,
                    onClearUrl = onClearUrl,
                )

                Text(
                    text = stringResource(R.string.http_supported_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                XtreamLoginFormFields(
                    serverUrl = xtreamServerUrl,
                    username = xtreamUsername,
                    password = xtreamPassword,
                    enabled = true,
                    showRemoteHelpers = isTvLayout,
                    onServerUrlChange = onXtreamServerUrlChange,
                    onUsernameChange = onXtreamUsernameChange,
                    onPasswordChange = onXtreamPasswordChange,
                    onPasteServerUrl = onPasteXtreamServer,
                    onSubmit = {
                        keyboard?.hide()
                        onLoginXtream()
                    },
                    serverFocusRequester = inputFocusRequester,
                )

                Text(
                    text = stringResource(R.string.xtream_encrypted_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                        .testTag("sheet_cancel_button"),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        keyboard?.hide()
                        if (sourceMode == LoginSourceMode.M3U_URL) {
                            onLoadPlaylist()
                        } else {
                            onLoginXtream()
                        }
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                        .testTag("sheet_load_button"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(
                            if (sourceMode == LoginSourceMode.M3U_URL) R.string.load_playlist else R.string.xtream_sign_in
                        ),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (isTvLayout) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                content()
            }
        }
        LaunchedEffect(sourceMode) {
            runCatching { inputFocusRequester.requestFocus() }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            content()
        }
    }
}
