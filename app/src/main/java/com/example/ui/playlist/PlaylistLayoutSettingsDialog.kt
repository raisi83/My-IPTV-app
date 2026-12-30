package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ChannelMergeMode
import com.example.model.ChannelSortMode
import com.example.model.GroupSortMode
import com.example.model.HiddenCategoryItem
import com.example.model.HiddenChannelItem
import com.example.model.resolveGroupDisplayName
import kotlinx.coroutines.delay

@Composable
fun PlaylistLayoutSettingsDialog(
    channelMergeMode: ChannelMergeMode = ChannelMergeMode.OFF,
    onSelectChannelMergeMode: (ChannelMergeMode) -> Unit = {},
    groupSortMode: GroupSortMode = GroupSortMode.DEFAULT,
    onSelectGroupSortMode: (GroupSortMode) -> Unit = {},
    channelSortMode: ChannelSortMode = ChannelSortMode.DEFAULT,
    onSelectChannelSortMode: (ChannelSortMode) -> Unit = {},
    removeNamePrefixes: Boolean = false,
    onToggleRemoveNamePrefixes: (Boolean) -> Unit = {},
    onOpenCreateCategory: (() -> Unit)? = null,
    categoryRenames: Map<String, String> = emptyMap(),
    hiddenCategories: List<HiddenCategoryItem>,
    hiddenChannels: List<HiddenChannelItem>,
    hasCustomLayout: Boolean,
    onUnhideCategory: (String) -> Unit,
    onUnhideChannel: (String) -> Unit,
    onResetLayout: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmReset by remember { mutableStateOf(false) }
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { initialFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .testTag("layout_settings_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.layout_settings_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("layout_settings_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.layout_settings_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onOpenCreateCategory != null) {
                        item(key = "__create_category_section__") {
                            ActionMenuRow(
                                icon = Icons.Rounded.CreateNewFolder,
                                label = stringResource(R.string.create_category_title),
                                onClick = {
                                    onDismiss()
                                    onOpenCreateCategory()
                                },
                                modifier = Modifier
                                    .focusRequester(initialFocus)
                                    .testTag("layout_create_category_button"),
                            )
                        }
                    }

                    item(key = "__sorting_and_cleanup__") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SortByAlpha,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.sort_groups_label),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                GroupSortMode.entries.forEachIndexed { idx, mode ->
                                    SortChipButton(
                                        label = stringResource(
                                            when (mode) {
                                                GroupSortMode.DEFAULT -> R.string.sort_default
                                                GroupSortMode.NAME_ASC -> R.string.sort_name_asc
                                                GroupSortMode.NAME_DESC -> R.string.sort_name_desc
                                            }
                                        ),
                                        selected = groupSortMode == mode,
                                        onClick = { onSelectGroupSortMode(mode) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(if (onOpenCreateCategory == null && idx == 0) Modifier.focusRequester(initialFocus) else Modifier),
                                        testTag = "sort_group_${mode.storageValue}",
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.sort_channels_label),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ChannelSortMode.entries.forEach { mode ->
                                    SortChipButton(
                                        label = stringResource(
                                            when (mode) {
                                                ChannelSortMode.DEFAULT -> R.string.sort_default
                                                ChannelSortMode.NAME_ASC -> R.string.sort_name_asc
                                                ChannelSortMode.NAME_DESC -> R.string.sort_name_desc
                                            }
                                        ),
                                        selected = channelSortMode == mode,
                                        onClick = { onSelectChannelSortMode(mode) },
                                        modifier = Modifier.weight(1f),
                                        testTag = "sort_channel_${mode.storageValue}",
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.01f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Switch) { onToggleRemoveNamePrefixes(!removeNamePrefixes) }
                                    .testTag("toggle_remove_prefixes"),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.remove_prefixes_title),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(R.string.remove_prefixes_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = removeNamePrefixes,
                                        onCheckedChange = null,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }

                    item(key = "__channel_merge_section__") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.channel_merge_section_title),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            ChannelMergeOptionRow(
                                title = stringResource(R.string.channel_merge_off_title),
                                description = stringResource(R.string.channel_merge_off_desc),
                                selected = channelMergeMode == ChannelMergeMode.OFF,
                                onClick = { onSelectChannelMergeMode(ChannelMergeMode.OFF) },
                                testTag = "merge_mode_off_option",
                            )
                            ChannelMergeOptionRow(
                                title = stringResource(R.string.channel_merge_auto_title),
                                description = stringResource(R.string.channel_merge_auto_desc),
                                selected = channelMergeMode == ChannelMergeMode.AUTO_HIGHEST,
                                onClick = { onSelectChannelMergeMode(ChannelMergeMode.AUTO_HIGHEST) },
                                testTag = "merge_mode_auto_option",
                            )
                            ChannelMergeOptionRow(
                                title = stringResource(R.string.channel_merge_manual_title),
                                description = stringResource(R.string.channel_merge_manual_desc),
                                selected = channelMergeMode == ChannelMergeMode.MANUAL,
                                onClick = { onSelectChannelMergeMode(ChannelMergeMode.MANUAL) },
                                testTag = "merge_mode_manual_option",
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }

                    if (hiddenCategories.isEmpty() && hiddenChannels.isEmpty()) {
                        item(key = "__empty_hidden__") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.layout_settings_no_hidden),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }

                    if (hiddenCategories.isNotEmpty()) {
                        item(key = "__hidden_cats_heading__") {
                            Text(
                                text = stringResource(R.string.layout_hidden_categories_heading, hiddenCategories.size),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(hiddenCategories, key = { "hcat_${it.title}" }) { item ->
                            HiddenItemRow(
                                title = displayGroupTitle(resolveGroupDisplayName(item.title, categoryRenames)),
                                subtitle = stringResource(R.string.channels_count_format, item.channelCount),
                                onUnhide = { onUnhideCategory(item.title) },
                                testTag = "unhide_category_${item.title.lowercase().replace(' ', '_')}",
                            )
                        }
                    }

                    if (hiddenChannels.isNotEmpty()) {
                        item(key = "__hidden_ch_heading__") {
                            Text(
                                text = stringResource(R.string.layout_hidden_channels_heading, hiddenChannels.size),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = if (hiddenCategories.isNotEmpty()) 8.dp else 0.dp),
                            )
                        }
                        items(hiddenChannels, key = { "hch_${it.channelHash}" }) { item ->
                            val channelName = item.fallbackIndex?.let {
                                stringResource(R.string.channel_fallback_name_format, it)
                            } ?: item.name
                            HiddenItemRow(
                                title = channelName,
                                subtitle = displayGroupTitle(item.groupTitle),
                                onUnhide = { onUnhideChannel(item.channelHash) },
                                testTag = "unhide_channel_${item.channelHash.takeLast(8)}",
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (confirmReset) {
                    Text(
                        text = stringResource(R.string.layout_reset_confirm_message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        OutlinedButton(
                            onClick = { confirmReset = false },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        Button(
                            onClick = {
                                confirmReset = false
                                onResetLayout()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("layout_reset_confirm_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text(text = stringResource(R.string.layout_reset_confirm_action))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { confirmReset = true },
                            enabled = hasCustomLayout,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("layout_reset_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.layout_reset_button),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("layout_settings_done"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(text = stringResource(R.string.move_done))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenItemRow(
    title: String,
    subtitle: String,
    onUnhide: () -> Unit,
    testTag: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onUnhide,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.03f)
                    .testTag(testTag),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.layout_show_item))
            }
        }
    }
}

@Composable
private fun ChannelMergeOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.015f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SortChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
