package com.example.ui.tv

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ChannelPlayerEngine
import com.example.ui.playlist.EngineOverrideBadge
import com.example.ui.playlist.SelectionCheckbox
import com.example.ui.playlist.SelectionPriorityBadge
import com.example.ui.theme.LocalAppearanceSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * High-contrast TV group row matching the clean pill highlight style of the TV guide photo.
 * Honors font scale, icon size, list density, and showGroupCounts.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvLiveGroupRow(
    title: String,
    count: Int,
    isSelected: Boolean,
    isFavorites: Boolean = false,
    isCustom: Boolean = false,
    isMoving: Boolean = false,
    selectionPriority: Int? = null,
    showCheckbox: Boolean = false,
    isChecked: Boolean = false,
    engineOverride: ChannelPlayerEngine? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onLongPressMenu: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
    onConfirmMove: (() -> Unit)? = null,
    onCancelMove: (() -> Unit)? = null,
    onNavigateToSideMenu: (() -> Unit)? = null,
    onNavigateToChannels: (() -> Unit)? = null,
    onNavigateUp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val appearance = LocalAppearanceSettings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPressMenu)
    val currentMoveUp by rememberUpdatedState(onMoveUp)
    val currentMoveDown by rememberUpdatedState(onMoveDown)
    val currentMoveToTop by rememberUpdatedState(onMoveToTop)
    val currentMoveToBottom by rememberUpdatedState(onMoveToBottom)
    val currentConfirm by rememberUpdatedState(onConfirmMove)
    val currentCancel by rememberUpdatedState(onCancelMove)
    val currentToMenu by rememberUpdatedState(onNavigateToSideMenu)
    val currentToChannels by rememberUpdatedState(onNavigateToChannels)
    val currentNavigateUp by rememberUpdatedState(onNavigateUp)

    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longPressFired by remember { mutableStateOf(false) }
    var sawRowKeyDown by remember { mutableStateOf(false) }
    var sawMoveKeyDown by remember(isMoving) { mutableStateOf(false) }
    val moveEnteredAtUptimeMs = remember(isMoving) { if (isMoving) SystemClock.uptimeMillis() else 0L }

    DisposableEffect(Unit) {
        onDispose {
            longPressJob?.cancel()
            longPressJob = null
        }
    }

    val bgColor = when {
        isMoving -> MaterialTheme.colorScheme.primary
        isFocused -> MaterialTheme.colorScheme.onSurface
        isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val fgColor = when {
        isMoving -> MaterialTheme.colorScheme.onPrimary
        isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
        isSelected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    }
    val countColor = when {
        isMoving -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
        isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f)
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
    }

    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    val rowIconSize = appearance.scaledIconDp(17).dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(appearance.listDensity.groupRowHeightDp.dp)
            .then(focusMod)
            .onPreviewKeyEvent { keyEvent ->
                if (isMoving) {
                    when (keyEvent.key) {
                        Key.DirectionUp -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveUp?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionDown -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveDown?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionLeft -> {
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                if (isRtl) currentMoveToTop?.invoke() else currentMoveToBottom?.invoke()
                            }
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionRight -> {
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                if (isRtl) currentMoveToBottom?.invoke() else currentMoveToTop?.invoke()
                            }
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            val fromBeforeMove = keyEvent.nativeKeyEvent.downTime in 1L..moveEnteredAtUptimeMs
                            when (keyEvent.type) {
                                KeyEventType.KeyDown -> {
                                    if (!fromBeforeMove && keyEvent.nativeKeyEvent.repeatCount == 0) {
                                        sawMoveKeyDown = true
                                    }
                                }
                                KeyEventType.KeyUp -> {
                                    val shouldConfirm = !fromBeforeMove && sawMoveKeyDown
                                    sawMoveKeyDown = false
                                    if (shouldConfirm) currentConfirm?.invoke()
                                }
                                else -> Unit
                            }
                            return@onPreviewKeyEvent true
                        }
                        Key.Back, Key.Escape -> {
                            if (keyEvent.type == KeyEventType.KeyUp) currentCancel?.invoke()
                            return@onPreviewKeyEvent true
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                }

                when (keyEvent.key) {
                    Key.DirectionUp -> {
                        val upAction = currentNavigateUp ?: return@onPreviewKeyEvent false
                        if (keyEvent.type == KeyEventType.KeyDown) upAction()
                        return@onPreviewKeyEvent true
                    }
                    Key.DirectionLeft -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            if (isRtl) currentToChannels?.invoke() else currentToMenu?.invoke()
                        }
                        return@onPreviewKeyEvent if (isRtl) currentToChannels != null else currentToMenu != null
                    }
                    Key.DirectionRight -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            if (isRtl) currentToMenu?.invoke() else currentToChannels?.invoke()
                        }
                        return@onPreviewKeyEvent if (isRtl) currentToMenu != null else currentToChannels != null
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        val longAction = currentOnLongPress ?: return@onPreviewKeyEvent false
                        when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                                    sawRowKeyDown = true
                                    longPressFired = false
                                    longPressJob?.cancel()
                                    longPressJob = scope.launch {
                                        delay(ViewConfiguration.getLongPressTimeout().toLong())
                                        longPressFired = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        longAction()
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                            KeyEventType.KeyUp -> {
                                longPressJob?.cancel()
                                longPressJob = null
                                val wasDown = sawRowKeyDown
                                val wasLong = longPressFired
                                sawRowKeyDown = false
                                longPressFired = false
                                if (wasDown && !wasLong) currentOnClick()
                                return@onPreviewKeyEvent true
                            }
                            else -> return@onPreviewKeyEvent false
                        }
                    }
                    else -> return@onPreviewKeyEvent false
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (!focusState.isFocused) {
                    longPressJob?.cancel()
                    longPressJob = null
                    sawRowKeyDown = false
                    longPressFired = false
                    sawMoveKeyDown = false
                }
            }
            .combinedClickable(
                onClick = { if (isMoving) onConfirmMove?.invoke() else onClick() },
                onLongClick = if (!isMoving && onLongPressMenu != null) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressMenu()
                    }
                } else null,
            )
            .semantics { selected = isSelected }
            .padding(horizontal = 14.dp)
            .testTag(if (isMoving) "tv_group_moving" else "tv_group_${title.lowercase().replace(' ', '_')}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showCheckbox && !isFavorites && !isMoving) {
            SelectionCheckbox(
                checked = isChecked,
                priority = selectionPriority,
                invertedOnLightSurface = isFocused,
            )
        } else if (isFavorites) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = when {
                    isMoving -> MaterialTheme.colorScheme.onPrimary
                    isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
                    else -> MaterialTheme.colorScheme.tertiary
                },
                modifier = Modifier.size(rowIconSize),
            )
        } else if (isCustom) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = when {
                    isMoving -> MaterialTheme.colorScheme.onPrimary
                    isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(rowIconSize),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = if (isSelected || isFocused || isMoving) FontWeight.Bold else FontWeight.Medium,
                textDirection = TextDirection.Content,
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!isMoving && engineOverride != null && engineOverride != ChannelPlayerEngine.DEFAULT) {
            EngineOverrideBadge(
                engine = engineOverride,
                onLightBackground = isFocused,
            )
        }
        if (selectionPriority != null && !isMoving && !showCheckbox) {
            SelectionPriorityBadge(priority = selectionPriority)
        }
        if (isMoving) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = stringResource(R.string.menu_move),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(appearance.scaledIconDp(20).dp),
            )
        } else if (appearance.showGroupCounts) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium,
                    textDirection = TextDirection.Ltr,
                ),
                color = countColor,
                maxLines = 1,
            )
        }
    }
}
