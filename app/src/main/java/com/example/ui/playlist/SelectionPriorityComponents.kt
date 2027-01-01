package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ChannelPlayerEngine

/**
 * TV-friendly square checkbox displaying checked state and optional 1-based selection priority.
 * Uses a minimum 48dp touch target whenever [onClick] is supplied.
 */
@Composable
fun SelectionCheckbox(
    checked: Boolean,
    priority: Int? = null,
    onClick: (() -> Unit)? = null,
    invertedOnLightSurface: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val boxShape = RoundedCornerShape(5.dp)
    val bgColor = when {
        checked -> MaterialTheme.colorScheme.primary
        invertedOnLightSurface -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f)
    }
    val borderColor = when {
        checked -> MaterialTheme.colorScheme.primary
        invertedOnLightSurface -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.outline
    }
    val checkTint = MaterialTheme.colorScheme.onPrimary

    val containerModifier = if (onClick != null) {
        modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    } else {
        modifier
    }

    Box(
        modifier = containerModifier.testTag(if (checked) "selection_checkbox_checked" else "selection_checkbox_unchecked"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(boxShape)
                .background(bgColor)
                .border(width = 1.75.dp, color = borderColor, shape = boxShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                if (priority != null && priority in 1..99) {
                    Text(
                        text = priority.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = checkTint,
                        maxLines = 1,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = checkTint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact turquoise priority badge displaying check icon + 1-based selection order.
 */
@Composable
fun SelectionPriorityBadge(
    priority: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag("selection_priority_badge_$priority"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = priority.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                textDirection = TextDirection.Ltr,
            ),
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

/**
 * Subtle pill indicating an active per-channel or per-category playback engine override (MPV or EXO).
 */
@Composable
fun EngineOverrideBadge(
    engine: ChannelPlayerEngine?,
    onLightBackground: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (engine == null || engine == ChannelPlayerEngine.DEFAULT) return
    val label = stringResource(
        if (engine == ChannelPlayerEngine.MPV) R.string.engine_badge_mpv else R.string.engine_badge_exo
    )
    val bgColor = if (onLightBackground) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else if (engine == ChannelPlayerEngine.MPV) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f)
    }
    val fgColor = if (onLightBackground) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else if (engine == ChannelPlayerEngine.MPV) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bgColor)
            .padding(horizontal = 5.dp, vertical = 1.dp)
            .testTag("engine_badge_${engine.storageValue}"),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                textDirection = TextDirection.Ltr,
            ),
            color = fgColor,
            maxLines = 1,
        )
    }
}

/**
 * Dark Navy & Turquoise management action bar shown ONLY when management mode is active
 * or one or more categories/channels are selected. All buttons preserve 48dp touch targets
 * and D-pad focus rings.
 */
@Composable
fun SelectionPriorityActionBar(
    selectedCount: Int,
    selectedCategoryCount: Int = 0,
    selectedChannelCount: Int = 0,
    isManagementMode: Boolean = false,
    onSelectAll: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit,
    onMoveToCategory: () -> Unit,
    onChangeEngine: () -> Unit = {},
    onToggleFavorites: () -> Unit = {},
    onHideSelected: () -> Unit,
    onDeleteSelected: () -> Unit = {},
    onOpenSort: () -> Unit = {},
    onClearSelection: () -> Unit,
    onExitManagement: () -> Unit = onClearSelection,
    firstFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    exitFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onNavigateToSideMenu: (() -> Unit)? = null,
    onNavigateDown: (() -> Unit)? = null,
    onNavigateDownFromExit: (() -> Unit)? = null,
    onNavigateUp: (() -> Unit)? = null,
    onNavigateUpFromExit: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val hasSelection = selectedCount > 0
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val countText = when {
        selectedCategoryCount > 0 && selectedChannelCount > 0 ->
            stringResource(R.string.management_counts_format, selectedCategoryCount, selectedChannelCount)
        hasSelection ->
            stringResource(R.string.selection_priority_count_format, selectedCount)
        else ->
            stringResource(R.string.management_none_selected)
    }

    val barStartKey = if (isRtl) androidx.compose.ui.input.key.Key.DirectionRight else androidx.compose.ui.input.key.Key.DirectionLeft
    val barEndKey = if (isRtl) androidx.compose.ui.input.key.Key.DirectionLeft else androidx.compose.ui.input.key.Key.DirectionRight

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("selection_priority_bar"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ActionBarIconButton(
                    icon = Icons.Rounded.SelectAll,
                    contentDescription = stringResource(R.string.management_select_all_cd),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onSelectAll,
                    testTag = "selection_select_all",
                    focusRequester = firstFocusRequester,
                    onKeyEvent = { event ->
                        if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@ActionBarIconButton false
                        when (event.key) {
                            barStartKey -> {
                                onNavigateToSideMenu?.invoke()
                                onNavigateToSideMenu != null
                            }
                            androidx.compose.ui.input.key.Key.DirectionDown -> {
                                onNavigateDown?.invoke()
                                onNavigateDown != null
                            }
                            androidx.compose.ui.input.key.Key.DirectionUp -> {
                                onNavigateUp?.invoke()
                                onNavigateUp != null
                            }
                            else -> false
                        }
                    },
                )
                ActionBarIconButton(
                    icon = Icons.Rounded.Flip,
                    contentDescription = stringResource(R.string.management_invert_selection_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onInvertSelection,
                    testTag = "selection_invert",
                    onNavigateDown = onNavigateDown,
                    onNavigateUp = onNavigateUp,
                )
                if (hasSelection) {
                    ActionBarIconButton(
                        icon = Icons.Rounded.Deselect,
                        contentDescription = stringResource(R.string.selection_clear_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onClearSelection,
                        testTag = "selection_clear",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.selection_move_up_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = onMoveUp,
                        testTag = "selection_move_up",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.ArrowDownward,
                        contentDescription = stringResource(R.string.selection_move_down_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = onMoveDown,
                        testTag = "selection_move_down",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.VerticalAlignTop,
                        contentDescription = stringResource(R.string.selection_move_top_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onMoveToTop,
                        testTag = "selection_move_top",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.DriveFileMove,
                        contentDescription = stringResource(R.string.selection_move_selected_action),
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onMoveToCategory,
                        testTag = "selection_move_to_category",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.PlayCircleOutline,
                        contentDescription = stringResource(R.string.management_engine_selected_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onChangeEngine,
                        testTag = "selection_change_engine",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.StarOutline,
                        contentDescription = stringResource(R.string.management_favorite_selected_cd),
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = onToggleFavorites,
                        testTag = "selection_toggle_favorite",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.VisibilityOff,
                        contentDescription = stringResource(R.string.selection_hide_selected_action),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onHideSelected,
                        testTag = "selection_hide_selected",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                    ActionBarIconButton(
                        icon = Icons.Rounded.DeleteForever,
                        contentDescription = stringResource(R.string.management_delete_selected_cd),
                        tint = MaterialTheme.colorScheme.error,
                        isDestructive = true,
                        onClick = onDeleteSelected,
                        testTag = "selection_delete_permanent",
                        onNavigateDown = onNavigateDown,
                        onNavigateUp = onNavigateUp,
                    )
                }
                ActionBarIconButton(
                    icon = Icons.Rounded.SortByAlpha,
                    contentDescription = stringResource(R.string.management_sort_selected_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onOpenSort,
                    testTag = "selection_sort",
                    onNavigateDown = onNavigateDown,
                    onNavigateUp = onNavigateUp,
                )
            }

            if (isManagementMode || hasSelection) {
                ActionBarIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.management_mode_exit_cd),
                    tint = MaterialTheme.colorScheme.error,
                    isDestructive = true,
                    onClick = onExitManagement,
                    testTag = "selection_exit_management",
                    focusRequester = exitFocusRequester,
                    onKeyEvent = { event ->
                        if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@ActionBarIconButton false
                        when (event.key) {
                            barEndKey -> true
                            androidx.compose.ui.input.key.Key.DirectionDown -> {
                                val target = onNavigateDownFromExit ?: onNavigateDown
                                target?.invoke()
                                target != null
                            }
                            androidx.compose.ui.input.key.Key.DirectionUp -> {
                                val target = onNavigateUpFromExit ?: onNavigateUp
                                target?.invoke()
                                target != null
                            }
                            else -> false
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ActionBarIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onNavigateDown: (() -> Unit)? = null,
    onNavigateUp: (() -> Unit)? = null,
    onKeyEvent: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusedBg = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val focusedFg = if (isDestructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
    val focusReqMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .then(focusReqMod)
            .onPreviewKeyEvent { event ->
                if (onKeyEvent != null && onKeyEvent(event)) return@onPreviewKeyEvent true
                if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    androidx.compose.ui.input.key.Key.DirectionDown -> {
                        onNavigateDown?.invoke()
                        onNavigateDown != null
                    }
                    androidx.compose.ui.input.key.Key.DirectionUp -> {
                        onNavigateUp?.invoke()
                        onNavigateUp != null
                    }
                    else -> false
                }
            }
            .onFocusChanged { isFocused = it.hasFocus }
            .padding(4.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (isFocused) focusedBg else Color.Transparent)
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = androidx.compose.foundation.shape.CircleShape,
            )
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) focusedFg else tint,
            modifier = Modifier.size(20.dp),
        )
    }
}
