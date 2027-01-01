package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.parser.M3uParser
import com.example.ui.common.OkToTypeContainer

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
        OkToTypeContainer(isEmpty = urlInput.isEmpty()) { okToTypeModifier, interactionSource ->
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChange,
                enabled = enabled,
                singleLine = true,
                interactionSource = interactionSource,
                modifier = modifier
                    .fillMaxWidth()
                    .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                    .then(okToTypeModifier)
                    .testTag(testTag),
                placeholder = {
                    Text(
                        text = stringResource(R.string.playlist_url_placeholder),
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                    textDirection = TextDirection.Ltr,
                ),
                supportingText = if (urlInput.trim().startsWith("http://", ignoreCase = true)) {
                    {
                        Text(
                            text = stringResource(R.string.http_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        )
                    }
                } else {
                    null
                },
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
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    errorBorderColor = MaterialTheme.colorScheme.error,
                ),
            )
        }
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .dpadFocusRing(
                shape = RoundedCornerShape(8.dp),
                borderWidth = 0.dp,
                scaleOnFocus = 1.03f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(8.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isPrimary -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isFocused -> MaterialTheme.colorScheme.primary
                isPrimary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPrimary) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isFocused || isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                    textDirection = if (isPrimary) TextDirection.Content else TextDirection.Ltr,
                ),
                color = when {
                    isFocused -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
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
