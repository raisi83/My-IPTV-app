package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ChannelMergeMode
import kotlinx.coroutines.delay

/**
 * Flat, high-contrast TV Settings dialog accessible from the left side menu.
 * Exposes all playlist, guide, merging, preview, multi-view, buffer, and language actions
 * via D-pad Up/Down/OK/Back with solid filled focus states.
 */
@Composable
fun TvSettingsOverlay(
    livePreviewEnabled: Boolean,
    channelMergeMode: ChannelMergeMode,
    hiddenCount: Int,
    canOpenMultiView: Boolean,
    canOpenEpgGrid: Boolean,
    onOpenEpgGrid: () -> Unit,
    onOpenEpgSources: () -> Unit,
    onOpenLayoutAndMergeSettings: () -> Unit,
    onToggleLivePreview: () -> Unit,
    onOpenMultiView: () -> Unit,
    onReloadPlaylist: () -> Unit,
    onOpenChangeSource: () -> Unit,
    onOpenBufferSettings: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstFocus.requestFocus() }
    }

    val mergeSummary = stringResource(
        when (channelMergeMode) {
            ChannelMergeMode.OFF -> R.string.channel_merge_off_title
            ChannelMergeMode.AUTO_HIGHEST -> R.string.channel_merge_auto_title
            ChannelMergeMode.MANUAL -> R.string.channel_merge_manual_title
        }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .widthIn(min = 380.dp, max = 560.dp)
                .testTag("tv_settings_dialog"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.tv_nav_settings),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TvSettingsIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.dismiss),
                        onClick = onDismiss,
                        testTag = "tv_settings_close",
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (canOpenEpgGrid) {
                        item(key = "epg_grid") {
                            TvSettingsRow(
                                icon = Icons.Rounded.ViewAgenda,
                                title = stringResource(R.string.tv_epg_grid_title),
                                subtitle = stringResource(R.string.tv_epg_grid_desc),
                                onClick = {
                                    onDismiss()
                                    onOpenEpgGrid()
                                },
                                modifier = Modifier.focusRequester(firstFocus),
                                testTag = "tv_settings_epg_grid",
                            )
                        }
                    }

                    item(key = "epg_sources") {
                        TvSettingsRow(
                            icon = Icons.AutoMirrored.Rounded.EventNote,
                            title = stringResource(R.string.epg_dialog_title),
                            subtitle = stringResource(R.string.epg_button_cd),
                            onClick = {
                                onDismiss()
                                onOpenEpgSources()
                            },
                            modifier = if (!canOpenEpgGrid) Modifier.focusRequester(firstFocus) else Modifier,
                            testTag = "tv_settings_epg_sources",
                        )
                    }

                    item(key = "merge_and_layout") {
                        TvSettingsRow(
                            icon = Icons.Rounded.Layers,
                            title = stringResource(R.string.layout_settings_title),
                            subtitle = if (hiddenCount > 0) {
                                "${stringResource(R.string.channel_merge_section_title)}: $mergeSummary • $hiddenCount"
                            } else {
                                "${stringResource(R.string.channel_merge_section_title)}: $mergeSummary"
                            },
                            onClick = {
                                onDismiss()
                                onOpenLayoutAndMergeSettings()
                            },
                            testTag = "tv_settings_layout_merge",
                        )
                    }

                    item(key = "preview") {
                        TvSettingsRow(
                            icon = if (livePreviewEnabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            title = stringResource(
                                if (livePreviewEnabled) R.string.live_preview_hide else R.string.live_preview_show
                            ),
                            subtitle = stringResource(
                                if (livePreviewEnabled) R.string.tv_setting_on else R.string.tv_setting_off
                            ),
                            onClick = onToggleLivePreview,
                            testTag = "tv_settings_preview_toggle",
                        )
                    }

                    if (canOpenMultiView) {
                        item(key = "multiview") {
                            TvSettingsRow(
                                icon = Icons.Rounded.GridView,
                                title = stringResource(R.string.multiview_title),
                                subtitle = stringResource(R.string.tv_multiview_desc),
                                onClick = {
                                    onDismiss()
                                    onOpenMultiView()
                                },
                                testTag = "tv_settings_multiview",
                            )
                        }
                    }

                    item(key = "buffer") {
                        TvSettingsRow(
                            icon = Icons.Rounded.Speed,
                            title = stringResource(R.string.player_buffer_title),
                            subtitle = stringResource(R.string.player_buffer_button_cd),
                            onClick = {
                                onDismiss()
                                onOpenBufferSettings()
                            },
                            testTag = "tv_settings_buffer",
                        )
                    }

                    item(key = "reload") {
                        TvSettingsRow(
                            icon = Icons.Rounded.Refresh,
                            title = stringResource(R.string.reload_playlist),
                            subtitle = stringResource(R.string.tv_reload_desc),
                            onClick = {
                                onDismiss()
                                onReloadPlaylist()
                            },
                            testTag = "tv_settings_reload",
                        )
                    }

                    item(key = "source") {
                        TvSettingsRow(
                            icon = Icons.Rounded.Link,
                            title = stringResource(R.string.tv_edit_url_button),
                            subtitle = stringResource(R.string.tv_change_source_desc),
                            onClick = {
                                onDismiss()
                                onOpenChangeSource()
                            },
                            testTag = "tv_settings_source",
                        )
                    }

                    if (onOpenAppearance != null) {
                        item(key = "appearance") {
                            TvSettingsRow(
                                icon = Icons.Rounded.Palette,
                                title = stringResource(R.string.tv_appearance_title),
                                subtitle = stringResource(R.string.tv_appearance_desc),
                                onClick = {
                                    onDismiss()
                                    onOpenAppearance()
                                },
                                testTag = "tv_settings_appearance",
                            )
                        }
                    }

                    item(key = "language") {
                        TvSettingsRow(
                            icon = Icons.Rounded.Language,
                            title = stringResource(R.string.language_button_cd),
                            subtitle = stringResource(R.string.tv_language_desc),
                            onClick = {
                                onDismiss()
                                onOpenLanguageDialog()
                            },
                            testTag = "tv_settings_language",
                        )
                    }

                    if (onOpenAbout != null) {
                        item(key = "about") {
                            TvSettingsRow(
                                icon = Icons.Rounded.Info,
                                title = stringResource(R.string.tv_about_title),
                                subtitle = stringResource(R.string.tv_about_desc),
                                onClick = {
                                    onDismiss()
                                    onOpenAbout()
                                },
                                testTag = "tv_settings_about",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvSettingsIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
