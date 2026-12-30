package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import com.example.model.Channel
import com.example.model.ChannelPlayerEngine
import com.example.model.ChannelSortMode
import com.example.model.GroupSortMode
import com.example.model.MovePlacement
import kotlinx.coroutines.delay

/**
 * Dialog for picking a real playback engine (ExoPlayer, MPV, or global Default) for a
 * single channel, single category, or multi-selected batch.
 */
@Composable
fun PlaybackEnginePickerDialog(
    title: String,
    subtitle: String? = null,
    currentEngine: ChannelPlayerEngine = ChannelPlayerEngine.DEFAULT,
    globalUseMpv: Boolean = false,
    showOverrideChannelsCheckbox: Boolean = false,
    onApply: (engine: ChannelPlayerEngine, overrideChannelSettings: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedEngine by remember(currentEngine) { mutableStateOf(currentEngine) }
    var overrideChannels by remember { mutableStateOf(false) }
    val initialFocus = remember { FocusRequester() }
    val globalLabel = stringResource(
        if (globalUseMpv) R.string.engine_mpv_title else R.string.engine_exoplayer_title
    )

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
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("playback_engine_picker_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("engine_picker_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                EngineOptionRow(
                    title = stringResource(R.string.engine_default_title),
                    description = stringResource(R.string.engine_default_desc, globalLabel),
                    selected = selectedEngine == ChannelPlayerEngine.DEFAULT,
                    onClick = { selectedEngine = ChannelPlayerEngine.DEFAULT },
                    modifier = if (currentEngine == ChannelPlayerEngine.DEFAULT) Modifier.focusRequester(initialFocus) else Modifier,
                    testTag = "engine_option_default",
                )
                EngineOptionRow(
                    title = stringResource(R.string.engine_exoplayer_title),
                    description = stringResource(R.string.engine_exoplayer_desc),
                    selected = selectedEngine == ChannelPlayerEngine.EXOPLAYER,
                    onClick = { selectedEngine = ChannelPlayerEngine.EXOPLAYER },
                    modifier = if (currentEngine == ChannelPlayerEngine.EXOPLAYER) Modifier.focusRequester(initialFocus) else Modifier,
                    testTag = "engine_option_exoplayer",
                )
                EngineOptionRow(
                    title = stringResource(R.string.engine_mpv_title),
                    description = stringResource(R.string.engine_mpv_desc),
                    selected = selectedEngine == ChannelPlayerEngine.MPV,
                    onClick = { selectedEngine = ChannelPlayerEngine.MPV },
                    modifier = if (currentEngine == ChannelPlayerEngine.MPV) Modifier.focusRequester(initialFocus) else Modifier,
                    testTag = "engine_option_mpv",
                )

                if (showOverrideChannelsCheckbox) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.01f)
                            .clickable(role = Role.Checkbox) { overrideChannels = !overrideChannels }
                            .padding(horizontal = 4.dp)
                            .testTag("engine_override_channels_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = overrideChannels,
                            onCheckedChange = null,
                            modifier = Modifier.testTag("engine_override_channels_checkbox"),
                        )
                        Text(
                            text = stringResource(R.string.engine_override_channels_checkbox),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = { onApply(selectedEngine, overrideChannels) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("engine_picker_confirm"),
                    ) {
                        Text(text = stringResource(R.string.move_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    Surface(
        modifier = modifier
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
            RadioButton(selected = selected, onClick = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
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

/**
 * Mandatory confirmation dialog before permanently deleting selected items from the playlist.
 */
@Composable
fun ConfirmPermanentDeleteDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { cancelFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 420.dp)
                .testTag("confirm_permanent_delete_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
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
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = stringResource(R.string.confirm_delete_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = stringResource(R.string.confirm_delete_message, count),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .focusRequester(cancelFocus)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("confirm_delete_cancel"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("confirm_delete_accept"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(text = stringResource(R.string.confirm_delete_action))
                    }
                }
            }
        }
    }
}

/**
 * Quick sort & reorder dialog accessible directly from the management action bar.
 */
@Composable
fun BatchSortDialog(
    groupSortMode: GroupSortMode,
    channelSortMode: ChannelSortMode,
    hasSelection: Boolean,
    onSelectGroupSortMode: (GroupSortMode) -> Unit,
    onSelectChannelSortMode: (ChannelSortMode) -> Unit,
    onMoveSelectedUp: () -> Unit,
    onMoveSelectedDown: () -> Unit,
    onMoveSelectedToTop: () -> Unit,
    onMoveSelectedToBottom: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("batch_sort_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SortByAlpha,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.batch_sort_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                if (hasSelection) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        IconButton(
                            onClick = onMoveSelectedToTop,
                            modifier = Modifier
                                .focusRequester(initialFocus)
                                .dpadIconFocusRing()
                                .testTag("sort_dialog_move_top"),
                        ) {
                            Icon(Icons.Rounded.VerticalAlignTop, contentDescription = stringResource(R.string.selection_move_top_cd), tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = onMoveSelectedUp,
                            modifier = Modifier.dpadIconFocusRing().testTag("sort_dialog_move_up"),
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.selection_move_up_cd))
                        }
                        IconButton(
                            onClick = onMoveSelectedDown,
                            modifier = Modifier.dpadIconFocusRing().testTag("sort_dialog_move_down"),
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.selection_move_down_cd))
                        }
                        IconButton(
                            onClick = onMoveSelectedToBottom,
                            modifier = Modifier.dpadIconFocusRing().testTag("sort_dialog_move_bottom"),
                        ) {
                            Icon(Icons.Rounded.VerticalAlignBottom, contentDescription = stringResource(R.string.selection_move_bottom_cd), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }

                Text(
                    text = stringResource(R.string.sort_groups_label),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupSortMode.entries.forEachIndexed { idx, mode ->
                        ManagementChoiceChip(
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
                                .then(if (!hasSelection && idx == 0) Modifier.focusRequester(initialFocus) else Modifier),
                            testTag = "batch_sort_group_${mode.storageValue}",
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
                        ManagementChoiceChip(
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
                            testTag = "batch_sort_channel_${mode.storageValue}",
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f),
                    ) {
                        Text(text = stringResource(R.string.move_done))
                    }
                }
            }
        }
    }
}

enum class MovePlacementMode {
    TOP,
    BOTTOM,
    BEFORE,
    AFTER,
}

/**
 * Reusable exact-placement selector (Top, Bottom, Before channel, After channel) with optional
 * destination channel anchor picker.
 */
@Composable
fun MovePlacementSelector(
    mode: MovePlacementMode,
    onModeChange: (MovePlacementMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.move_placement_label),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ManagementChoiceChip(
                label = stringResource(R.string.move_placement_top),
                selected = mode == MovePlacementMode.TOP,
                onClick = { onModeChange(MovePlacementMode.TOP) },
                testTag = "placement_top",
            )
            ManagementChoiceChip(
                label = stringResource(R.string.move_placement_bottom),
                selected = mode == MovePlacementMode.BOTTOM,
                onClick = { onModeChange(MovePlacementMode.BOTTOM) },
                testTag = "placement_bottom",
            )
            ManagementChoiceChip(
                label = stringResource(R.string.move_placement_before),
                selected = mode == MovePlacementMode.BEFORE,
                onClick = { onModeChange(MovePlacementMode.BEFORE) },
                testTag = "placement_before",
            )
            ManagementChoiceChip(
                label = stringResource(R.string.move_placement_after),
                selected = mode == MovePlacementMode.AFTER,
                onClick = { onModeChange(MovePlacementMode.AFTER) },
                testTag = "placement_after",
            )
        }
    }
}

@Composable
fun AnchorChannelPickerList(
    channels: List<Channel>,
    selectedAnchorId: String?,
    onSelectChannel: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (channels.isEmpty()) {
        Text(
            text = stringResource(R.string.move_placement_no_channels),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 8.dp),
        )
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.move_placement_anchor_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(channels, key = { it.id }) { ch ->
                val isSelected = ch.id == selectedAnchorId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.01f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectChannel(ch) }
                        .testTag("anchor_channel_${ch.id}"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = displayChannelName(ch),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                textDirection = TextDirection.Content,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

fun buildMovePlacement(
    mode: MovePlacementMode,
    anchorChannelHash: String?,
): MovePlacement = when (mode) {
    MovePlacementMode.TOP -> MovePlacement.Top
    MovePlacementMode.BOTTOM -> MovePlacement.Bottom
    MovePlacementMode.BEFORE -> anchorChannelHash?.let { MovePlacement.BeforeChannel(it) } ?: MovePlacement.Bottom
    MovePlacementMode.AFTER -> anchorChannelHash?.let { MovePlacement.AfterChannel(it) } ?: MovePlacement.Bottom
}

@Composable
private fun ManagementChoiceChip(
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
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
