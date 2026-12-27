package com.example.ui.playlist

import android.os.SystemClock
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.HiddenCategoryItem
import com.example.model.HiddenChannelItem
import com.example.model.MovePlacement
import com.example.model.MoveTarget
import com.example.model.resolveGroupDisplayName
import kotlinx.coroutines.delay

@Composable
fun ChannelActionsDialog(
    channel: Channel,
    isFavorite: Boolean,
    allowMove: Boolean,
    canMoveToCategory: Boolean,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onRename: (() -> Unit)? = null,
    onHide: () -> Unit,
    onMoveToCategory: () -> Unit,
    categoryRenames: Map<String, String> = emptyMap(),
    selectionPriority: Int? = null,
    onToggleSelect: (() -> Unit)? = null,
    onSelectEngine: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstRequester = remember { FocusRequester() }
    val keyGate = remember { CarryoverConfirmKeyGate(SystemClock.uptimeMillis()) }
    val channelName = displayChannelName(channel)

    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 420.dp)
                .swallowCarryoverConfirmKeys(keyGate)
                .testTag("channel_actions_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = channelName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = displayGroupTitle(resolveGroupDisplayName(channel.groupTitle, categoryRenames)),
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(4.dp))

                ActionMenuRow(
                    icon = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    label = stringResource(
                        if (isFavorite) R.string.remove_from_favorites_action else R.string.add_to_favorites_action
                    ),
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .focusRequester(firstRequester)
                        .testTag("menu_channel_favorite"),
                )

                if (allowMove) {
                    ActionMenuRow(
                        icon = Icons.Rounded.OpenWith,
                        label = stringResource(R.string.menu_move),
                        onClick = onMove,
                        modifier = Modifier.testTag("menu_channel_move"),
                    )
                }

                if (onRename != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Edit,
                        label = stringResource(R.string.menu_rename),
                        onClick = onRename,
                        modifier = Modifier.testTag("menu_channel_rename"),
                    )
                }

                ActionMenuRow(
                    icon = Icons.Rounded.VisibilityOff,
                    label = stringResource(R.string.menu_hide),
                    onClick = onHide,
                    modifier = Modifier.testTag("menu_channel_hide"),
                )

                if (canMoveToCategory) {
                    ActionMenuRow(
                        icon = Icons.Rounded.DriveFileMove,
                        label = stringResource(R.string.menu_move_to_category),
                        onClick = onMoveToCategory,
                        modifier = Modifier.testTag("menu_channel_move_to_category"),
                    )
                }

                if (onSelectEngine != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.PlayCircleOutline,
                        label = stringResource(R.string.menu_playback_engine),
                        onClick = onSelectEngine,
                        modifier = Modifier.testTag("menu_channel_engine"),
                    )
                }

                if (onToggleSelect != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Check,
                        label = if (selectionPriority != null) {
                            stringResource(R.string.menu_deselect_item, selectionPriority)
                        } else {
                            stringResource(R.string.menu_select_item)
                        },
                        onClick = onToggleSelect,
                        modifier = Modifier.testTag("menu_channel_toggle_select"),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("menu_channel_cancel"),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryActionsDialog(
    groupTitle: String,
    displayTitle: String = groupTitle,
    isCustomCategory: Boolean = false,
    onMove: () -> Unit,
    onRename: (() -> Unit)? = null,
    onCreateNew: (() -> Unit)? = null,
    onDeleteCustom: (() -> Unit)? = null,
    onHide: () -> Unit,
    selectionPriority: Int? = null,
    onToggleSelect: (() -> Unit)? = null,
    onSelectEngine: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstRequester = remember { FocusRequester() }
    val keyGate = remember { CarryoverConfirmKeyGate(SystemClock.uptimeMillis()) }

    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 420.dp)
                .swallowCarryoverConfirmKeys(keyGate)
                .testTag("category_actions_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = displayGroupTitle(displayTitle),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(4.dp))

                ActionMenuRow(
                    icon = Icons.Rounded.OpenWith,
                    label = stringResource(R.string.menu_move),
                    onClick = onMove,
                    modifier = Modifier
                        .focusRequester(firstRequester)
                        .testTag("menu_category_move"),
                )

                if (onRename != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Edit,
                        label = stringResource(R.string.menu_rename),
                        onClick = onRename,
                        modifier = Modifier.testTag("menu_category_rename"),
                    )
                }

                if (onCreateNew != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.CreateNewFolder,
                        label = stringResource(R.string.create_category_title),
                        onClick = onCreateNew,
                        modifier = Modifier.testTag("menu_category_create"),
                    )
                }

                ActionMenuRow(
                    icon = Icons.Rounded.VisibilityOff,
                    label = stringResource(R.string.menu_hide),
                    onClick = onHide,
                    modifier = Modifier.testTag("menu_category_hide"),
                )

                if (onSelectEngine != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.PlayCircleOutline,
                        label = stringResource(R.string.menu_playback_engine),
                        onClick = onSelectEngine,
                        modifier = Modifier.testTag("menu_category_engine"),
                    )
                }

                if (onToggleSelect != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Check,
                        label = if (selectionPriority != null) {
                            stringResource(R.string.menu_deselect_category, selectionPriority)
                        } else {
                            stringResource(R.string.menu_select_category)
                        },
                        onClick = onToggleSelect,
                        modifier = Modifier.testTag("menu_category_toggle_select"),
                    )
                }

                if (isCustomCategory && onDeleteCustom != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Delete,
                        label = stringResource(R.string.delete_category_action),
                        onClick = onDeleteCustom,
                        modifier = Modifier.testTag("menu_category_delete"),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("menu_category_cancel"),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                }
            }
        }
    }
}

@Composable
fun MoveToCategoryDialog(
    channel: Channel,
    categories: List<String>,
    groups: List<ChannelGroup> = emptyList(),
    channelHashFor: (String) -> String = { "" },
    customCategories: Set<String> = emptySet(),
    categoryRenames: Map<String, String> = emptyMap(),
    onSelectCategory: (String, MovePlacement) -> Unit,
    onCreateAndMoveCategory: ((String, MovePlacement) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var placementMode by remember { mutableStateOf(MovePlacementMode.BOTTOM) }
    var pendingAnchorCategory by remember { mutableStateOf<String?>(null) }
    val targetCategories = remember(categories, channel.groupTitle, placementMode) {
        categories.filter {
            it != FAVORITES_GROUP_KEY &&
                (it != channel.groupTitle || placementMode != MovePlacementMode.BOTTOM)
        }.distinct()
    }
    var creatingNew by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("move_to_category_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.move_to_category_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = displayChannelName(channel),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val anchorCat = pendingAnchorCategory
                if (anchorCat != null) {
                    val destChannels = remember(groups, anchorCat, channel.id) {
                        groups.firstOrNull { it.title == anchorCat }
                            ?.channels
                            ?.filterNot { it.id == channel.id }
                            .orEmpty()
                    }
                    AnchorChannelPickerList(
                        channels = destChannels,
                        selectedAnchorId = null,
                        onSelectChannel = { anchor ->
                            onSelectCategory(
                                anchorCat,
                                buildMovePlacement(placementMode, channelHashFor(anchor.streamUrl)),
                            )
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(
                            onClick = { pendingAnchorCategory = null },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        if (destChannels.isEmpty()) {
                            Button(
                                onClick = { onSelectCategory(anchorCat, MovePlacement.Bottom) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(text = stringResource(R.string.move_done))
                            }
                        }
                    }
                } else {
                    MovePlacementSelector(
                        mode = placementMode,
                        onModeChange = { placementMode = it },
                    )

                    if (onCreateAndMoveCategory != null) {
                        if (creatingNew) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = newCategoryName,
                                    onValueChange = { newCategoryName = it },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.create_category_name_hint)) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("move_new_category_input"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                ) {
                                    TextButton(
                                        onClick = { creatingNew = false },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.cancel))
                                    }
                                    Button(
                                        onClick = {
                                            val trimmed = newCategoryName.trim()
                                            if (trimmed.isNotEmpty()) {
                                                val pl = if (placementMode == MovePlacementMode.TOP) MovePlacement.Top else MovePlacement.Bottom
                                                onCreateAndMoveCategory(trimmed, pl)
                                            }
                                        },
                                        enabled = newCategoryName.trim().isNotEmpty(),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("move_new_category_confirm"),
                                    ) {
                                        Text(stringResource(R.string.create_and_move_action))
                                    }
                                }
                            }
                        } else {
                            ActionMenuRow(
                                icon = Icons.Rounded.CreateNewFolder,
                                label = stringResource(R.string.create_category_and_move_title),
                                onClick = { creatingNew = true },
                                modifier = Modifier.testTag("move_to_new_category_button"),
                            )
                        }
                    }

                    if (targetCategories.isEmpty()) {
                        if (!creatingNew) {
                            Text(
                                text = stringResource(R.string.move_to_category_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(targetCategories, key = { it }) { group ->
                                val baseLabel = displayGroupTitle(resolveGroupDisplayName(group, categoryRenames))
                                val label = if (group == channel.groupTitle) {
                                    "${stringResource(R.string.move_same_category_option)} ($baseLabel)"
                                } else {
                                    baseLabel
                                }
                                ActionMenuRow(
                                    icon = if (group in customCategories) Icons.Rounded.Folder else Icons.Rounded.DriveFileMove,
                                    label = label,
                                    onClick = {
                                        if (placementMode == MovePlacementMode.BEFORE || placementMode == MovePlacementMode.AFTER) {
                                            pendingAnchorCategory = group
                                        } else {
                                            onSelectCategory(group, buildMovePlacement(placementMode, null))
                                        }
                                    },
                                    useContentDirection = true,
                                    modifier = Modifier.testTag("target_category_${group.lowercase().replace(' ', '_')}"),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("move_to_category_cancel"),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BatchMoveToCategoryDialog(
    selectedCount: Int,
    categories: List<String>,
    groups: List<ChannelGroup> = emptyList(),
    channelHashFor: (String) -> String = { "" },
    customCategories: Set<String> = emptySet(),
    categoryRenames: Map<String, String> = emptyMap(),
    onSelectCategory: (targetGroup: String, placement: MovePlacement) -> Unit,
    onCreateAndMoveCategory: (newGroup: String, placement: MovePlacement) -> Unit,
    onDismiss: () -> Unit,
) {
    val targetCategories = remember(categories) {
        categories.filter { it != FAVORITES_GROUP_KEY }.distinct()
    }
    var placementMode by remember { mutableStateOf(MovePlacementMode.BOTTOM) }
    var pendingAnchorCategory by remember { mutableStateOf<String?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("batch_move_to_category_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.batch_move_to_category_title, selectedCount),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                val anchorCat = pendingAnchorCategory
                if (anchorCat != null) {
                    val destChannels = remember(groups, anchorCat) {
                        groups.firstOrNull { it.title == anchorCat }?.channels.orEmpty()
                    }
                    AnchorChannelPickerList(
                        channels = destChannels,
                        selectedAnchorId = null,
                        onSelectChannel = { anchor ->
                            onSelectCategory(
                                anchorCat,
                                buildMovePlacement(placementMode, channelHashFor(anchor.streamUrl)),
                            )
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(
                            onClick = { pendingAnchorCategory = null },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        if (destChannels.isEmpty()) {
                            Button(
                                onClick = { onSelectCategory(anchorCat, MovePlacement.Bottom) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(text = stringResource(R.string.move_done))
                            }
                        }
                    }
                } else {
                    MovePlacementSelector(
                        mode = placementMode,
                        onModeChange = { placementMode = it },
                    )

                    if (creatingNew) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newCategoryName,
                                onValueChange = { newCategoryName = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.create_category_name_hint)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("batch_move_new_category_input"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            ) {
                                TextButton(
                                    onClick = { creatingNew = false },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.cancel))
                                }
                                Button(
                                    onClick = {
                                        val trimmed = newCategoryName.trim()
                                        if (trimmed.isNotEmpty()) {
                                            val pl = if (placementMode == MovePlacementMode.TOP) MovePlacement.Top else MovePlacement.Bottom
                                            onCreateAndMoveCategory(trimmed, pl)
                                        }
                                    },
                                    enabled = newCategoryName.trim().isNotEmpty(),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("batch_move_new_category_confirm"),
                                ) {
                                    Text(stringResource(R.string.create_and_move_action))
                                }
                            }
                        }
                    } else {
                        ActionMenuRow(
                            icon = Icons.Rounded.CreateNewFolder,
                            label = stringResource(R.string.create_category_and_move_title),
                            onClick = { creatingNew = true },
                            modifier = Modifier.testTag("batch_move_to_new_category_button"),
                        )
                    }

                    if (targetCategories.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(targetCategories, key = { it }) { group ->
                                val label = displayGroupTitle(resolveGroupDisplayName(group, categoryRenames))
                                ActionMenuRow(
                                    icon = if (group in customCategories) Icons.Rounded.Folder else Icons.Rounded.DriveFileMove,
                                    label = label,
                                    onClick = {
                                        if (placementMode == MovePlacementMode.BEFORE || placementMode == MovePlacementMode.AFTER) {
                                            pendingAnchorCategory = group
                                        } else {
                                            onSelectCategory(group, buildMovePlacement(placementMode, null))
                                        }
                                    },
                                    useContentDirection = true,
                                    modifier = Modifier.testTag("batch_target_category_${group.lowercase().replace(' ', '_')}"),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("batch_move_to_category_cancel"),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }
}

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
                                modifier = Modifier.testTag("layout_create_category_button"),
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
                                GroupSortMode.entries.forEach { mode ->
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
                                        modifier = Modifier.weight(1f),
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
                                    .clickable { onToggleRemoveNamePrefixes(!removeNamePrefixes) }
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
                                        onCheckedChange = onToggleRemoveNamePrefixes,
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
internal fun MoveModeBanner(
    target: MoveTarget,
    isTvDevice: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when (target) {
        is MoveTarget.CategoryMove -> stringResource(
            R.string.move_mode_category_title,
            displayGroupTitle(target.groupTitle),
        )

        is MoveTarget.ChannelMove -> stringResource(R.string.move_mode_channel_title)
    }
    val hint = stringResource(
        if (isTvDevice) R.string.move_mode_tv_hint else R.string.move_mode_phone_hint
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("move_mode_banner"),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.OpenWith,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isTvDevice) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("move_banner_cancel"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                IconButton(
                    onClick = onConfirm,
                    modifier = Modifier
                        .dpadIconFocusRing()
                        .testTag("move_banner_confirm"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.move_done),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

private class CarryoverConfirmKeyGate(
    val openedAtUptimeMs: Long,
    var armed: Boolean = false,
)

/**
 * Swallows OK/Enter KeyDown repeats and KeyUp events carried over from the long-press
 * that opened the dialog so the focused first option is never activated automatically.
 */
private fun Modifier.swallowCarryoverConfirmKeys(
    gate: CarryoverConfirmKeyGate,
): Modifier = onPreviewKeyEvent { keyEvent ->
    when (keyEvent.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
            val native = keyEvent.nativeKeyEvent
            val fromBeforeOpen = native.downTime in 1L..gate.openedAtUptimeMs
            when (keyEvent.type) {
                KeyEventType.KeyDown -> {
                    if (fromBeforeOpen || (!gate.armed && native.repeatCount > 0)) {
                        true
                    } else if (native.repeatCount == 0) {
                        gate.armed = true
                        false
                    } else {
                        !gate.armed
                    }
                }
                KeyEventType.KeyUp -> fromBeforeOpen || !gate.armed
                else -> !gate.armed
            }
        }
        else -> false
    }
}

@Composable
private fun ActionMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    useContentDirection: Boolean = false,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDirection = if (useContentDirection) TextDirection.Content else TextDirection.Unspecified,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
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
            .clickable(onClick = onClick)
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
                onClick = onClick,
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
fun CreateCategoryDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 420.dp)
                .testTag("create_category_dialog"),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.create_category_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.create_category_name_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_category_name_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            val trimmed = name.trim()
                            if (trimmed.isNotEmpty()) onConfirm(trimmed)
                        },
                        enabled = name.trim().isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("create_category_confirm"),
                    ) {
                        Text(stringResource(R.string.create_category_action))
                    }
                }
            }
        }
    }
}

@Composable
fun RenameItemDialog(
    title: String,
    initialValue: String,
    hint: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 420.dp)
                .testTag("rename_item_dialog"),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text(hint) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_item_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = { onConfirm(value.trim()) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("rename_item_confirm"),
                    ) {
                        Text(stringResource(R.string.move_done))
                    }
                }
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
