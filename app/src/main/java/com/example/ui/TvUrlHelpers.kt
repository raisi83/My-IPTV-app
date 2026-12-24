package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.M3uParser

@Composable
fun PlaylistUrlInputField(
    urlInput: String,
    enabled: Boolean,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onSubmit: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val isInvalidHint = urlInput.isNotBlank() && !M3uParser.isValidHttpUrl(urlInput)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        OutlinedTextField(
            value = urlInput,
            onValueChange = onUrlChange,
            enabled = enabled,
            singleLine = true,
            modifier = modifier
                .fillMaxWidth()
                .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                .testTag(testTag),
            placeholder = {
                Text(
                    text = stringResource(R.string.playlist_url_placeholder),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                textDirection = TextDirection.Ltr,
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
                        IconButton(
                            onClick = onClearUrl,
                            modifier = Modifier.dpadIconFocusRing(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.clear_url),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onPasteUrl,
                            modifier = Modifier
                                .dpadIconFocusRing()
                                .testTag("paste_url_button"),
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
}

/**
 * Remote-friendly quick insert buttons so entering a playlist URL with a TV D-pad
 * requires far less typing (protocol prefixes, common extensions, Paste, Clear).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteUrlHelperRow(
    urlInput: String,
    enabled: Boolean,
    onUrlChange: (String) -> Unit,
    onPasteUrl: () -> Unit,
    onClearUrl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.tv_url_helpers_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UrlHelperChip(
                label = "https://",
                enabled = enabled,
                onClick = { onUrlChange(applySchemePrefix(urlInput, "https://")) },
                testTag = "url_helper_https",
            )
            UrlHelperChip(
                label = "http://",
                enabled = enabled,
                onClick = { onUrlChange(applySchemePrefix(urlInput, "http://")) },
                testTag = "url_helper_http",
            )
            UrlHelperChip(
                label = ".m3u8",
                enabled = enabled,
                onClick = { onUrlChange(appendSuffixIfMissing(urlInput, ".m3u8")) },
                testTag = "url_helper_m3u8",
            )
            UrlHelperChip(
                label = ".m3u",
                enabled = enabled,
                onClick = { onUrlChange(appendSuffixIfMissing(urlInput, ".m3u")) },
                testTag = "url_helper_m3u",
            )
            UrlHelperChip(
                label = stringResource(R.string.paste_url),
                enabled = enabled,
                onClick = onPasteUrl,
                isPrimary = true,
                testTag = "url_helper_paste",
            )
            if (urlInput.isNotEmpty()) {
                UrlHelperChip(
                    label = stringResource(R.string.clear_url),
                    enabled = enabled,
                    onClick = onClearUrl,
                    testTag = "url_helper_clear",
                )
            }
        }
    }
}

@Composable
private fun UrlHelperChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isPrimary: Boolean = false,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .dpadFocusRing(
                shape = RoundedCornerShape(10.dp),
                borderWidth = 2.dp,
                scaleOnFocus = 1.05f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            isPrimary -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isPrimary || isFocused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPrimary) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    textDirection = if (isPrimary) TextDirection.Content else TextDirection.Ltr,
                ),
                color = if (isPrimary || isFocused) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

private fun applySchemePrefix(current: String, scheme: String): String {
    val trimmed = current.trim()
    val withoutScheme = when {
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
        trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring(7)
        else -> trimmed
    }
    return scheme + withoutScheme
}

private fun appendSuffixIfMissing(current: String, suffix: String): String {
    val trimmed = current.trimEnd()
    return if (trimmed.endsWith(suffix, ignoreCase = true)) trimmed else trimmed + suffix
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangePlaylistUrlOverlay(
    isTvLayout: Boolean,
    urlInput: String,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onPasteUrl: () -> Unit,
    onLoadPlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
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
                        .dpadFocusRing(shape = RoundedCornerShape(14.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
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

    if (isTvLayout) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .widthIn(max = 640.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                content()
            }
        }
        LaunchedEffect(Unit) {
            runCatching { inputFocusRequester.requestFocus() }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            content()
        }
    }
}
