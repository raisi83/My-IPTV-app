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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
    onManageSources: (() -> Unit)? = null,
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

                if (onManageSources != null) {
                    ActionMenuRow(
                        icon = Icons.Rounded.Dns,
                        label = stringResource(R.string.sources_menu_action),
                        onClick = onManageSources,
                        modifier = Modifier.testTag("menu_channel_sources"),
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
internal fun ActionMenuRow(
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
