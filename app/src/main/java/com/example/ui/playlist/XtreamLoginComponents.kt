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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LoginSourceMode
import com.example.parser.M3uParser
import com.example.ui.common.OkToTypeContainer

@Composable
internal fun SourceModeToggle(
    selectedMode: LoginSourceMode,
    enabled: Boolean,
    onSelectMode: (LoginSourceMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SourceModeTab(
                label = stringResource(R.string.source_mode_m3u),
                icon = Icons.Rounded.Link,
                isSelected = selectedMode == LoginSourceMode.M3U_URL,
                enabled = enabled,
                onClick = { onSelectMode(LoginSourceMode.M3U_URL) },
                testTag = "source_mode_m3u",
                modifier = Modifier.weight(1f),
            )
            SourceModeTab(
                label = stringResource(R.string.source_mode_xtream),
                icon = Icons.Rounded.Lock,
                isSelected = selectedMode == LoginSourceMode.XTREAM,
                enabled = enabled,
                onClick = { onSelectMode(LoginSourceMode.XTREAM) },
                testTag = "source_mode_xtream",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SourceModeTab(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .height(48.dp)
            .dpadFocusRing(
                shape = RoundedCornerShape(6.dp),
                borderWidth = 2.dp,
                scaleOnFocus = 1.0f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { selected = isSelected }
            .testTag(testTag),
        shape = RoundedCornerShape(6.dp),
        color = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isFocused -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> Color.Transparent
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun XtreamLoginCard(
    serverUrl: String,
    username: String,
    password: String,
    hasSavedCredentials: Boolean,
    isLoading: Boolean,
    showRemoteHelpers: Boolean,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasteServerUrl: () -> Unit,
    onLoginClick: () -> Unit,
    onClearSavedCredentials: () -> Unit,
    serverFocusRequester: FocusRequester? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.xtream_login_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (hasSavedCredentials) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.xtream_saved_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.xtream_encrypted_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            XtreamLoginFormFields(
                serverUrl = serverUrl,
                username = username,
                password = password,
                enabled = !isLoading,
                showRemoteHelpers = showRemoteHelpers,
                onServerUrlChange = onServerUrlChange,
                onUsernameChange = onUsernameChange,
                onPasswordChange = onPasswordChange,
                onPasteServerUrl = onPasteServerUrl,
                onSubmit = onLoginClick,
                serverFocusRequester = serverFocusRequester,
            )

            Button(
                onClick = onLoginClick,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.015f)
                    .testTag("xtream_login_button"),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.xtream_loading_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Login,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.xtream_sign_in),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }

            if (hasSavedCredentials && !isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = onClearSavedCredentials,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp)
                            .testTag("xtream_clear_saved_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.xtream_clear_saved),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun XtreamLoginFormFields(
    serverUrl: String,
    username: String,
    password: String,
    enabled: Boolean,
    showRemoteHelpers: Boolean,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasteServerUrl: () -> Unit,
    onSubmit: () -> Unit,
    serverFocusRequester: FocusRequester? = null,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val isServerInvalid = serverUrl.isNotBlank() && !M3uParser.isValidHttpUrl(serverUrl)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        errorBorderColor = MaterialTheme.colorScheme.error,
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OkToTypeContainer(isEmpty = serverUrl.isEmpty()) { okToTypeModifier, interactionSource ->
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = onServerUrlChange,
                    enabled = enabled,
                    singleLine = true,
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (serverFocusRequester != null) Modifier.focusRequester(serverFocusRequester) else Modifier)
                        .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                        .then(okToTypeModifier)
                        .testTag("xtream_server_url_input"),
                    label = { Text(text = stringResource(R.string.xtream_server_url_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.xtream_server_url_placeholder),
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
                    supportingText = if (serverUrl.trim().startsWith("http://", ignoreCase = true)) {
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
                    isError = isServerInvalid,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = if (isServerInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        if (serverUrl.isNotEmpty()) {
                            IconButton(
                                onClick = { onServerUrlChange("") },
                                modifier = Modifier.dpadIconFocusRing(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.xtream_clear_field),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onPasteServerUrl,
                                modifier = Modifier.dpadIconFocusRing(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = stringResource(R.string.paste_url),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )
            }
        }

        if (showRemoteHelpers) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XtreamHelperChip(
                    label = "https://",
                    enabled = enabled,
                    onClick = {
                        val trimmed = serverUrl.trim()
                        val rest = trimmed.removePrefix("https://").removePrefix("http://")
                        onServerUrlChange("https://$rest")
                    },
                )
                XtreamHelperChip(
                    label = "http://",
                    enabled = enabled,
                    onClick = {
                        val trimmed = serverUrl.trim()
                        val rest = trimmed.removePrefix("https://").removePrefix("http://")
                        onServerUrlChange("http://$rest")
                    },
                )
                XtreamHelperChip(
                    label = stringResource(R.string.paste_url),
                    enabled = enabled,
                    onClick = onPasteServerUrl,
                )
            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OkToTypeContainer(isEmpty = username.isEmpty()) { okToTypeModifier, interactionSource ->
                OutlinedTextField(
                    value = username,
                    onValueChange = onUsernameChange,
                    enabled = enabled,
                    singleLine = true,
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                        .then(okToTypeModifier)
                        .testTag("xtream_username_input"),
                    label = { Text(text = stringResource(R.string.xtream_username_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        if (username.isNotEmpty()) {
                            IconButton(
                                onClick = { onUsernameChange("") },
                                modifier = Modifier.dpadIconFocusRing(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.xtream_clear_field),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )
            }

            OkToTypeContainer(isEmpty = password.isEmpty()) { okToTypeModifier, interactionSource ->
                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    enabled = enabled,
                    singleLine = true,
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusRing(shape = RoundedCornerShape(8.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                        .then(okToTypeModifier)
                        .testTag("xtream_password_input"),
                    label = { Text(text = stringResource(R.string.xtream_password_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier
                                .dpadIconFocusRing()
                                .testTag("xtream_toggle_password_button"),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(
                                    if (passwordVisible) R.string.xtream_hide_password else R.string.xtream_show_password
                                ),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )
            }
        }
    }
}

@Composable
private fun XtreamHelperChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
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
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (isFocused) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isFocused) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                textDirection = TextDirection.Content,
            ),
            color = if (isFocused) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}
