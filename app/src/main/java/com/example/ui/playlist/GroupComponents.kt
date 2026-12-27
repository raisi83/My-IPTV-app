package com.example.ui.playlist

import android.view.ViewConfiguration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ChannelGroup
import com.example.model.ChannelPlayerEngine
import com.example.model.FAVORITES_GROUP_KEY
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GroupFilterRow(
    groups: List<ChannelGroup>,
    totalChannels: Int,
    selectedGroup: String?,
    onSelectGroup: (String?) -> Unit,
    modifier: Modifier = Modifier,
    favoriteCount: Int = 0,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "__all__") {
            FilterChip(
                selected = selectedGroup == null,
                onClick = { onSelectGroup(null) },
                modifier = Modifier
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.04f)
                    .testTag("group_chip_all"),
                label = {
                    Text(
                        text = "${stringResource(R.string.all_groups)} ($totalChannels)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                shape = RoundedCornerShape(12.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selectedGroup == null,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                ),
            )
        }

        if (favoriteCount > 0) {
            item(key = FAVORITES_GROUP_KEY) {
                val isSelected = selectedGroup == FAVORITES_GROUP_KEY
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectGroup(if (isSelected) null else FAVORITES_GROUP_KEY) },
                    modifier = Modifier
                        .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.04f)
                        .testTag("group_chip_favorites"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = "${stringResource(R.string.favorites_group)} ($favoriteCount)",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    ),
                )
            }
        }

        items(groups, key = { it.title }) { group ->
            val isSelected = selectedGroup == group.title
            val displayTitle = displayGroupTitle(group.title)
            FilterChip(
                selected = isSelected,
                onClick = { onSelectGroup(if (isSelected) null else group.title) },
                modifier = Modifier
                    .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.04f)
                    .testTag("group_chip_${group.title.lowercase().replace(' ', '_')}"),
                label = {
                    Text(
                        text = "$displayTitle (${group.channels.size})",
                        style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                shape = RoundedCornerShape(12.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvGroupListItem(
    title: String,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorites: Boolean = false,
    focusRequester: FocusRequester? = null,
    onLongPressMenu: (() -> Unit)? = null,
    isMoving: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
    onConfirmMove: (() -> Unit)? = null,
    onCancelMove: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPressMenu by rememberUpdatedState(onLongPressMenu)
    val currentOnMoveUp by rememberUpdatedState(onMoveUp)
    val currentOnMoveDown by rememberUpdatedState(onMoveDown)
    val currentOnMoveToTop by rememberUpdatedState(onMoveToTop)
    val currentOnMoveToBottom by rememberUpdatedState(onMoveToBottom)
    val currentOnConfirmMove by rememberUpdatedState(onConfirmMove)
    val currentOnCancelMove by rememberUpdatedState(onCancelMove)
    var okLongPressJob by remember { mutableStateOf<Job?>(null) }
    var okLongPressTriggered by remember { mutableStateOf(false) }
    val menuLabel = stringResource(R.string.category_options_action)

    DisposableEffect(Unit) {
        onDispose {
            okLongPressJob?.cancel()
            okLongPressJob = null
        }
    }

    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(focusModifier)
            .onPreviewKeyEvent { keyEvent ->
                if (isMoving) {
                    when (keyEvent.key) {
                        Key.DirectionUp -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveUp?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        Key.DirectionDown -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveDown?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        Key.DirectionLeft -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveToBottom?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        Key.DirectionRight -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveToTop?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (keyEvent.type == KeyEventType.KeyUp) currentOnConfirmMove?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        Key.Back, Key.Escape -> {
                            if (keyEvent.type == KeyEventType.KeyUp) currentOnCancelMove?.invoke()
                            return@onPreviewKeyEvent true
                        }

                        else -> return@onPreviewKeyEvent false
                    }
                }

                val longAction = currentOnLongPressMenu ?: return@onPreviewKeyEvent false
                val isOkKey = keyEvent.key == Key.DirectionCenter ||
                    keyEvent.key == Key.Enter ||
                    keyEvent.key == Key.NumPadEnter
                if (!isOkKey) return@onPreviewKeyEvent false

                when (keyEvent.type) {
                    KeyEventType.KeyDown -> {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            okLongPressTriggered = false
                            okLongPressJob?.cancel()
                            okLongPressJob = coroutineScope.launch {
                                delay(ViewConfiguration.getLongPressTimeout().toLong())
                                okLongPressTriggered = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                longAction()
                            }
                        }
                        true
                    }

                    KeyEventType.KeyUp -> {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        val wasLongPress = okLongPressTriggered
                        okLongPressTriggered = false
                        if (!wasLongPress) {
                            currentOnClick()
                        }
                        true
                    }

                    else -> false
                }
            }
            .dpadFocusRing(
                shape = RoundedCornerShape(14.dp),
                borderWidth = if (isMoving) 3.dp else 2.5.dp,
                scaleOnFocus = if (isMoving) 1.01f else 1.02f,
                onFocusChange = { focused ->
                    isFocused = focused
                    if (!focused) {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        okLongPressTriggered = false
                    }
                },
            )
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = { if (isMoving) onConfirmMove?.invoke() else onClick() },
                onLongClickLabel = if (!isMoving && onLongPressMenu != null) menuLabel else null,
                onLongClick = if (!isMoving && onLongPressMenu != null) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressMenu()
                    }
                } else {
                    null
                },
            )
            .semantics { selected = isSelected }
            .testTag(if (isMoving) "tv_group_moving" else "tv_group_${title.lowercase().replace(' ', '_')}"),
        shape = RoundedCornerShape(14.dp),
        color = when {
            isMoving -> MaterialTheme.colorScheme.primaryContainer
            isFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
        },
        border = BorderStroke(
            width = if (isMoving) 2.dp else 1.dp,
            color = if (isMoving || isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (isMoving || isSelected || isFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
            )
            Spacer(modifier = Modifier.width(10.dp))
            if (isFavorites) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isMoving || isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                    textDirection = TextDirection.Content,
                ),
                color = if (isMoving || isSelected || isFocused) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isMoving) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.menu_move),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Surface(
                    color = if (isSelected || isFocused) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected || isFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupHeaderRow(
    title: String,
    count: Int,
    isCollapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onLongPressMenu: (() -> Unit)? = null,
    isMoving: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
    onConfirmMove: (() -> Unit)? = null,
    onCancelMove: (() -> Unit)? = null,
    selectionPriority: Int? = null,
    showCheckbox: Boolean = false,
    isChecked: Boolean = false,
    onCheckboxToggle: (() -> Unit)? = null,
    engineOverride: ChannelPlayerEngine? = null,
) {
    val rotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "group_chevron_rotation",
    )
    val displayTitle = displayGroupTitle(title)
    val actionDesc = if (isCollapsed) {
        stringResource(R.string.group_expand_cd, displayTitle)
    } else {
        stringResource(R.string.group_collapse_cd, displayTitle)
    }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dragStepPx = remember(density) { with(density) { 52.dp.toPx() } }
    val currentOnMoveUp by rememberUpdatedState(onMoveUp)
    val currentOnMoveDown by rememberUpdatedState(onMoveDown)
    val currentOnMoveToTop by rememberUpdatedState(onMoveToTop)
    val currentOnMoveToBottom by rememberUpdatedState(onMoveToBottom)
    val currentOnConfirmMove by rememberUpdatedState(onConfirmMove)
    val currentOnCancelMove by rememberUpdatedState(onCancelMove)
    val menuLabel = stringResource(R.string.category_options_action)

    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(focusModifier)
            .onPreviewKeyEvent { keyEvent ->
                if (!isMoving) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionUp -> {
                        if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveUp?.invoke()
                        true
                    }
                    Key.DirectionDown -> {
                        if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveDown?.invoke()
                        true
                    }
                    Key.DirectionLeft -> {
                        if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveToBottom?.invoke()
                        true
                    }
                    Key.DirectionRight -> {
                        if (keyEvent.type == KeyEventType.KeyDown) currentOnMoveToTop?.invoke()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (keyEvent.type == KeyEventType.KeyUp) currentOnConfirmMove?.invoke()
                        true
                    }
                    Key.Back, Key.Escape -> {
                        if (keyEvent.type == KeyEventType.KeyUp) currentOnCancelMove?.invoke()
                        true
                    }
                    else -> false
                }
            }
            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
            .combinedClickable(
                onClick = { if (isMoving) onConfirmMove?.invoke() else onToggle() },
                onLongClickLabel = if (!isMoving && onLongPressMenu != null) menuLabel else null,
                onLongClick = if (!isMoving && onLongPressMenu != null) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressMenu()
                    }
                } else {
                    null
                },
            )
            .semantics { contentDescription = actionDesc }
            .testTag(if (isMoving) "group_header_moving" else "group_header_${title.lowercase().replace(' ', '_')}"),
        color = if (isMoving) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
        },
        border = if (isMoving) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isMoving) 8.dp else 16.dp, vertical = if (isMoving) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isMoving) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 48.dp)
                        .pointerInput(dragStepPx) {
                            var accumulated = 0f
                            detectVerticalDragGestures(
                                onDragStart = { accumulated = 0f },
                                onDragEnd = { accumulated = 0f },
                                onDragCancel = { accumulated = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    accumulated += dragAmount
                                    while (accumulated >= dragStepPx) {
                                        accumulated -= dragStepPx
                                        currentOnMoveDown?.invoke()
                                    }
                                    while (accumulated <= -dragStepPx) {
                                        accumulated += dragStepPx
                                        currentOnMoveUp?.invoke()
                                    }
                                },
                            )
                        }
                        .testTag("category_drag_handle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (showCheckbox && title != FAVORITES_GROUP_KEY) {
                SelectionCheckbox(
                    checked = isChecked,
                    priority = selectionPriority,
                    onClick = onCheckboxToggle,
                )
                Spacer(modifier = Modifier.width(4.dp))
            } else {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            if (title == FAVORITES_GROUP_KEY) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Content,
                ),
                color = if (isMoving) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!isMoving && engineOverride != null && engineOverride != ChannelPlayerEngine.DEFAULT) {
                EngineOverrideBadge(
                    engine = engineOverride,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            if (selectionPriority != null && !isMoving && !showCheckbox) {
                SelectionPriorityBadge(
                    priority = selectionPriority,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            if (isMoving) {
                IconButton(
                    onClick = { onMoveUp?.invoke() },
                    modifier = Modifier.testTag("category_move_up_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.move_up_cd),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = { onMoveDown?.invoke() },
                    modifier = Modifier.testTag("category_move_down_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = stringResource(R.string.move_down_cd),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = { onCancelMove?.invoke() },
                    modifier = Modifier.testTag("category_move_cancel_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { onConfirmMove?.invoke() },
                    modifier = Modifier.testTag("category_move_confirm_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.move_done),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation),
                )
            }
        }
    }
}
