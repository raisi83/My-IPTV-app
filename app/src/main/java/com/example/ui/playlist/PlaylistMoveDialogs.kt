package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.MovePlacement
import com.example.model.MoveTarget
import com.example.model.resolveGroupDisplayName
import com.example.ui.common.OkToTypeContainer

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
                                OkToTypeContainer(isEmpty = newCategoryName.isEmpty()) { okToTypeModifier, interactionSource ->
                                    OutlinedTextField(
                                        value = newCategoryName,
                                        onValueChange = { newCategoryName = it },
                                        singleLine = true,
                                        interactionSource = interactionSource,
                                        label = { Text(stringResource(R.string.create_category_name_hint)) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(okToTypeModifier)
                                            .testTag("move_new_category_input"),
                                    )
                                }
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
                            OkToTypeContainer(isEmpty = newCategoryName.isEmpty()) { okToTypeModifier, interactionSource ->
                                OutlinedTextField(
                                    value = newCategoryName,
                                    onValueChange = { newCategoryName = it },
                                    singleLine = true,
                                    interactionSource = interactionSource,
                                    label = { Text(stringResource(R.string.create_category_name_hint)) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(okToTypeModifier)
                                        .testTag("batch_move_new_category_input"),
                                )
                            }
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

        is MoveTarget.ChannelMove -> stringResource(
            if (target.isFavorites) R.string.move_mode_favorite_title else R.string.move_mode_channel_title
        )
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
