package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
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
 * Organized, high-contrast Settings Hub shared by TV (D-pad) and Phone (touch).
 * Groups every app setting into 6 clear categories with live summaries and 48dp touch targets.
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
    onClearEpgCache: (() -> Unit)? = null,
    onOpenLayoutAndMergeSettings: () -> Unit,
    onOpenCreateCategory: (() -> Unit)? = null,
    onToggleLivePreview: () -> Unit,
    onOpenMultiView: () -> Unit,
    onReloadPlaylist: () -> Unit,
    onOpenChangeSource: () -> Unit,
    onOpenPlaybackSettings: (() -> Unit)? = null,
    onOpenCategoryFilter: (() -> Unit)? = null,
    onOpenBufferSettings: () -> Unit,
    onOpenBrightness: (() -> Unit)? = null,
    onOpenLanguageDialog: () -> Unit,
    onOpenAppearance: (() -> Unit)? = null,
    onOpenBackupRestore: (() -> Unit)? = null,
    onOpenTestAllServers: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    playbackSummary: String? = null,
    bufferSummary: String? = null,
    epgChannelsCount: Int = 0,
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

    val layoutSubtitle = if (hiddenCount > 0) {
        "$mergeSummary • ${stringResource(R.string.settings_hidden_count_suffix, hiddenCount)}"
    } else {
        "${stringResource(R.string.channel_merge_section_title)}: $mergeSummary"
    }

    val epgSourcesSubtitle = if (epgChannelsCount > 0) {
        stringResource(R.string.settings_epg_sources_count, epgChannelsCount)
    } else {
        stringResource(R.string.epg_button_cd)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(min = 320.dp, max = 640.dp)
                .testTag("tv_settings_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            tonalElevation = 4.dp,
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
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
                        .heightIn(max = 500.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 1. Display & Appearance
                    item(key = "group_display") {
                        TvSettingsSectionCard(title = stringResource(R.string.settings_section_display)) {
                            var rowIndex = 0
                            if (onOpenAppearance != null) {
                                TvSettingsRow(
                                    icon = Icons.Rounded.Palette,
                                    title = stringResource(R.string.tv_appearance_title),
                                    subtitle = stringResource(R.string.tv_appearance_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenAppearance()
                                    },
                                    modifier = Modifier.focusRequester(firstFocus),
                                    testTag = "tv_settings_appearance",
                                )
                                rowIndex++
                            }
                            if (onOpenBrightness != null) {
                                if (rowIndex > 0) SettingsItemDivider()
                                val brightnessSummary = rememberBrightnessSummary()
                                TvSettingsRow(
                                    icon = Icons.Rounded.Brightness6,
                                    title = stringResource(R.string.brightness_dialog_title),
                                    subtitle = brightnessSummary,
                                    onClick = {
                                        onDismiss()
                                        onOpenBrightness()
                                    },
                                    modifier = if (rowIndex == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                    testTag = "tv_settings_brightness",
                                )
                                rowIndex++
                            }
                            if (rowIndex > 0) SettingsItemDivider()
                            TvSettingsRow(
                                icon = Icons.Rounded.Language,
                                title = stringResource(R.string.language_button_cd),
                                subtitle = stringResource(R.string.tv_language_desc),
                                onClick = {
                                    onDismiss()
                                    onOpenLanguageDialog()
                                },
                                modifier = if (rowIndex == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                testTag = "tv_settings_language",
                            )
                        }
                    }

                    // 2. Playback & Quality
                    item(key = "group_playback") {
                        TvSettingsSectionCard(title = stringResource(R.string.settings_section_playback_quality)) {
                            var rowIndex = 0
                            if (onOpenPlaybackSettings != null) {
                                TvSettingsRow(
                                    icon = Icons.Rounded.PlayCircle,
                                    title = stringResource(R.string.tv_playback_title),
                                    subtitle = playbackSummary ?: stringResource(R.string.tv_playback_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenPlaybackSettings()
                                    },
                                    testTag = "tv_settings_playback",
                                )
                                rowIndex++
                            }
                            if (rowIndex > 0) SettingsItemDivider()
                            TvSettingsRow(
                                icon = Icons.Rounded.Speed,
                                title = stringResource(R.string.player_buffer_title),
                                subtitle = bufferSummary ?: stringResource(R.string.player_buffer_button_cd),
                                onClick = {
                                    onDismiss()
                                    onOpenBufferSettings()
                                },
                                testTag = "tv_settings_buffer",
                            )
                            SettingsItemDivider()
                            TvSettingsRow(
                                icon = if (livePreviewEnabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                title = stringResource(R.string.settings_live_preview_title),
                                subtitle = stringResource(R.string.settings_live_preview_desc),
                                trailingBadge = stringResource(
                                    if (livePreviewEnabled) R.string.tv_setting_on else R.string.tv_setting_off
                                ),
                                badgeActive = livePreviewEnabled,
                                onClick = onToggleLivePreview,
                                testTag = "tv_settings_preview_toggle",
                            )
                            if (canOpenMultiView) {
                                SettingsItemDivider()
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
                    }

                    // 3. Channels & Groups
                    item(key = "group_channels") {
                        TvSettingsSectionCard(title = stringResource(R.string.settings_section_channels_groups)) {
                            TvSettingsRow(
                                icon = Icons.Rounded.Layers,
                                title = stringResource(R.string.layout_settings_title),
                                subtitle = layoutSubtitle,
                                onClick = {
                                    onDismiss()
                                    onOpenLayoutAndMergeSettings()
                                },
                                testTag = "tv_settings_layout_merge",
                            )
                            if (onOpenCategoryFilter != null) {
                                SettingsItemDivider()
                                TvSettingsRow(
                                    icon = Icons.Rounded.FilterList,
                                    title = stringResource(R.string.category_filter_title),
                                    subtitle = stringResource(R.string.category_filter_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenCategoryFilter()
                                    },
                                    testTag = "tv_settings_category_filter",
                                )
                            }
                            if (onOpenCreateCategory != null) {
                                SettingsItemDivider()
                                TvSettingsRow(
                                    icon = Icons.Rounded.CreateNewFolder,
                                    title = stringResource(R.string.create_category_title),
                                    subtitle = stringResource(R.string.create_category_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenCreateCategory()
                                    },
                                    testTag = "tv_settings_create_category",
                                )
                            }
                        }
                    }

                    // 4. TV Guide (EPG)
                    item(key = "group_epg") {
                        TvSettingsSectionCard(title = stringResource(R.string.settings_section_epg)) {
                            var rowIndex = 0
                            if (canOpenEpgGrid) {
                                TvSettingsRow(
                                    icon = Icons.Rounded.ViewAgenda,
                                    title = stringResource(R.string.tv_epg_grid_title),
                                    subtitle = stringResource(R.string.tv_epg_grid_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenEpgGrid()
                                    },
                                    testTag = "tv_settings_epg_grid",
                                )
                                rowIndex++
                            }
                            if (rowIndex > 0) SettingsItemDivider()
                            TvSettingsRow(
                                icon = Icons.AutoMirrored.Rounded.EventNote,
                                title = stringResource(R.string.epg_dialog_title),
                                subtitle = epgSourcesSubtitle,
                                onClick = {
                                    onDismiss()
                                    onOpenEpgSources()
                                },
                                testTag = "tv_settings_epg_sources",
                            )
                            if (onClearEpgCache != null) {
                                SettingsItemDivider()
                                TvSettingsRow(
                                    icon = Icons.Rounded.DeleteSweep,
                                    title = stringResource(R.string.tv_epg_clear_title),
                                    subtitle = stringResource(R.string.tv_epg_clear_desc),
                                    onClick = {
                                        onDismiss()
                                        onClearEpgCache()
                                    },
                                    testTag = "tv_settings_clear_epg",
                                )
                            }
                        }
                    }

                    // 5. Playlists & Network
                    item(key = "group_sources") {
                        TvSettingsSectionCard(title = stringResource(R.string.settings_section_sources_network)) {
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
                            SettingsItemDivider()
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
                            if (onOpenTestAllServers != null) {
                                SettingsItemDivider()
                                TvSettingsRow(
                                    icon = Icons.Rounded.NetworkCheck,
                                    title = stringResource(R.string.sources_test_all_settings_title),
                                    subtitle = stringResource(R.string.sources_test_all_settings_desc),
                                    onClick = {
                                        onDismiss()
                                        onOpenTestAllServers()
                                    },
                                    testTag = "tv_settings_test_all_servers",
                                )
                            }
                        }
                    }

                    // 6. Backup & Diagnostics
                    if (onOpenBackupRestore != null || onOpenAbout != null) {
                        item(key = "group_system") {
                            TvSettingsSectionCard(title = stringResource(R.string.settings_section_system_diagnostics)) {
                                var rowIndex = 0
                                if (onOpenBackupRestore != null) {
                                    TvSettingsRow(
                                        icon = Icons.Rounded.Backup,
                                        title = stringResource(R.string.backup_restore_title),
                                        subtitle = stringResource(R.string.backup_restore_desc),
                                        onClick = {
                                            onDismiss()
                                            onOpenBackupRestore()
                                        },
                                        testTag = "tv_settings_backup_restore",
                                    )
                                    rowIndex++
                                }
                                if (onOpenAbout != null) {
                                    if (rowIndex > 0) SettingsItemDivider()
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
    }
}

@Composable
private fun TvSettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsItemDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun TvSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    trailingBadge: String? = null,
    badgeActive: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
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
            modifier = Modifier.size(22.dp),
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
        if (trailingBadge != null) {
            val badgeBg = when {
                isFocused -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                badgeActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val badgeFg = when {
                isFocused -> MaterialTheme.colorScheme.onPrimary
                badgeActive -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = trailingBadge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = badgeFg,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (isFocused) {
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                },
                modifier = Modifier.size(18.dp),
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
            .clip(RoundedCornerShape(8.dp))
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
