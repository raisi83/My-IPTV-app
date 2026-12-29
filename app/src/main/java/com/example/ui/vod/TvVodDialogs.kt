package com.example.ui.vod

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.common.OkToTypeContainer
import kotlinx.coroutines.delay

@Composable
internal fun TvVodSearchDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val inputFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { inputFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.tv_nav_search),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OkToTypeContainer(
                    isEmpty = query.isEmpty(),
                    onEscapeDirection = { dir ->
                        if (dir == FocusDirection.Down) {
                            runCatching { doneFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    },
                ) { okToTypeModifier, interactionSource ->
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        interactionSource = interactionSource,
                        placeholder = { Text(text = stringResource(R.string.tv_nav_search)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(inputFocus)
                            .then(okToTypeModifier)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown &&
                                    (event.key == Key.Back || event.key == Key.Escape)
                                ) {
                                    onDismiss()
                                    true
                                } else {
                                    false
                                }
                            }
                            .testTag("tv_vod_search_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    if (query.isNotEmpty()) {
                        TvFlatDialogButton(
                            label = stringResource(R.string.clear_filter),
                            highlighted = false,
                            onClick = { onQueryChange("") },
                        )
                    }
                    TvFlatDialogButton(
                        label = stringResource(R.string.player_back),
                        highlighted = true,
                        focusRequester = doneFocus,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvFlatDialogButton(
    label: String,
    highlighted: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        highlighted -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Box(
        modifier = Modifier
            .then(focusMod)
            .minimumInteractiveComponentSize()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fgColor,
        )
    }
}

@Composable
internal fun TvVodSettingsDialog(
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    onOpenBuffer: (() -> Unit)?,
    onOpenChangeSource: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .widthIn(max = 400.dp),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.tv_nav_settings),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                var used = false
                fun nextFocus(): FocusRequester? = if (!used) { used = true; firstFocus } else null

                if (canRefresh) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.reload_playlist),
                        focusRequester = nextFocus(),
                        onClick = onRefresh,
                    )
                }
                if (onOpenBuffer != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Speed,
                        label = stringResource(R.string.player_buffer_button),
                        focusRequester = nextFocus(),
                        onClick = onOpenBuffer,
                    )
                }
                TvVodSettingsRow(
                    icon = Icons.Rounded.Link,
                    label = stringResource(R.string.tv_xtream_edit_button),
                    focusRequester = nextFocus(),
                    onClick = onOpenChangeSource,
                )
                TvVodSettingsRow(
                    icon = Icons.Rounded.Language,
                    label = stringResource(R.string.language_button_cd),
                    focusRequester = nextFocus(),
                    onClick = onOpenLanguage,
                )
                if (onOpenAppearance != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Palette,
                        label = stringResource(R.string.tv_appearance_title),
                        focusRequester = nextFocus(),
                        onClick = onOpenAppearance,
                    )
                }
                if (onOpenAbout != null) {
                    TvVodSettingsRow(
                        icon = Icons.Rounded.Info,
                        label = stringResource(R.string.tv_about_title),
                        focusRequester = nextFocus(),
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvVodSettingsRow(
    icon: ImageVector,
    label: String,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(focusMod)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
