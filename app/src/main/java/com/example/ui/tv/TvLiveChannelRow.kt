package com.example.ui.tv

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelPlayerEngine
import com.example.model.EpgNowNext
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.EngineOverrideBadge
import com.example.ui.playlist.SelectionCheckbox
import com.example.ui.playlist.SelectionPriorityBadge
import com.example.ui.playlist.displayChannelName
import com.example.ui.theme.LocalAppearanceSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compact high-contrast TV channel row inspired by the attached TiviMate-style layout:
 * Left side: channel number, rounded TV badge/logo, crisp channel name + badges.
 * Right side (when inline guide is enabled): aligned current & next programme cells
 * separated by subtle grid dividers with an active programme highlight.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvLiveChannelRow(
    channelNumber: Int,
    channel: Channel,
    epgNowNext: EpgNowNext?,
    isFavorite: Boolean,
    isLastWatched: Boolean,
    isMoving: Boolean,
    selectionPriority: Int? = null,
    showCheckbox: Boolean = false,
    isChecked: Boolean = false,
    engineOverride: ChannelPlayerEngine? = null,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    onFocusChannel: () -> Unit,
    onLongPressMenu: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit,
    onMoveToBottom: () -> Unit,
    onConfirmMove: () -> Unit,
    onCancelMove: () -> Unit,
    onNavigateToGroups: (() -> Unit)? = null,
    onNavigateToEpgGrid: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val appearance = LocalAppearanceSettings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPressMenu)
    val currentOnFocus by rememberUpdatedState(onFocusChannel)
    val currentMoveUp by rememberUpdatedState(onMoveUp)
    val currentMoveDown by rememberUpdatedState(onMoveDown)
    val currentMoveToTop by rememberUpdatedState(onMoveToTop)
    val currentMoveToBottom by rememberUpdatedState(onMoveToBottom)
    val currentConfirm by rememberUpdatedState(onConfirmMove)
    val currentCancel by rememberUpdatedState(onCancelMove)
    val currentToGroups by rememberUpdatedState(onNavigateToGroups)
    val currentToEpg by rememberUpdatedState(onNavigateToEpgGrid)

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

    val rowBgColor = when {
        isMoving -> MaterialTheme.colorScheme.primary
        isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
        isLastWatched -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f)
    }
    val cellFocusBg = when {
        isMoving -> MaterialTheme.colorScheme.primary
        isFocused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f)
    }
    val primaryInk = if (isMoving) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryInk = if (isMoving) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    val displayName = displayChannelName(channel)
    val smallIconSize = appearance.scaledIconDp(14).dp
    val logoSize = appearance.scaledLogoDp().dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(appearance.listDensity.channelRowHeightDp.dp)
            .then(focusMod)
            .onPreviewKeyEvent { keyEvent ->
                if (isMoving) {
                    when (keyEvent.key) {
                        Key.DirectionUp -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveUp()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionDown -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveDown()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionLeft -> {
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                if (isRtl) currentMoveToTop() else currentMoveToBottom()
                            }
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionRight -> {
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                if (isRtl) currentMoveToBottom() else currentMoveToTop()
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
                                    if (shouldConfirm) currentConfirm()
                                }
                                else -> Unit
                            }
                            return@onPreviewKeyEvent true
                        }
                        Key.Back, Key.Escape -> {
                            if (keyEvent.type == KeyEventType.KeyUp) currentCancel()
                            return@onPreviewKeyEvent true
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                }

                when (keyEvent.key) {
                    Key.DirectionLeft -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            if (isRtl) currentToEpg?.invoke() else currentToGroups?.invoke()
                        }
                        return@onPreviewKeyEvent if (isRtl) currentToEpg != null else currentToGroups != null
                    }
                    Key.DirectionRight -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            if (isRtl) currentToGroups?.invoke() else currentToEpg?.invoke()
                        }
                        return@onPreviewKeyEvent if (isRtl) currentToGroups != null else currentToEpg != null
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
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
                                        currentOnLongPress()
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
            .clip(RoundedCornerShape(6.dp))
            .background(rowBgColor)
            .border(
                width = if (isFocused && !isMoving) 1.dp else 0.dp,
                color = if (isFocused && !isMoving) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
            )
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) {
                    currentOnFocus()
                } else {
                    longPressJob?.cancel()
                    longPressJob = null
                    sawRowKeyDown = false
                    longPressFired = false
                    sawMoveKeyDown = false
                }
            }
            .combinedClickable(
                onClick = { if (isMoving) onConfirmMove() else onClick() },
                onLongClick = if (!isMoving) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressMenu()
                    }
                } else null,
            )
            .padding(start = 10.dp, end = if (appearance.showInlineGuide) 4.dp else 10.dp)
            .testTag(if (isMoving) "channel_item_moving" else "channel_item_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Left section: Number + Logo + Channel Name
        Row(
            modifier = if (appearance.showInlineGuide) {
                Modifier.weight(0.47f)
            } else {
                Modifier.weight(1f)
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showCheckbox && !isMoving) {
                SelectionCheckbox(
                    checked = isChecked,
                    priority = selectionPriority,
                )
            }
            if (appearance.showChannelNumbers) {
                Text(
                    text = channelNumber.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isFocused || isLastWatched) FontWeight.Bold else FontWeight.Medium,
                        textDirection = TextDirection.Ltr,
                    ),
                    color = secondaryInk,
                    maxLines = 1,
                    modifier = Modifier.width(34.dp),
                )
            }

            if (appearance.showChannelLogos) {
                ChannelLogoBox(
                    channelName = displayName,
                    logoUrl = channel.logoUrl,
                    modifier = Modifier.size(logoSize),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (selectionPriority != null && !showCheckbox) {
                        SelectionPriorityBadge(priority = selectionPriority)
                    }
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isFocused || isLastWatched || isMoving) FontWeight.Bold else FontWeight.SemiBold,
                            textDirection = TextDirection.Content,
                        ),
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!isMoving && engineOverride != null && engineOverride != ChannelPlayerEngine.DEFAULT) {
                        EngineOverrideBadge(engine = engineOverride)
                    }
                    if (isFavorite) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = stringResource(R.string.favorite_badge_cd),
                            tint = if (isMoving) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(smallIconSize),
                        )
                    }
                    if (channel.tvArchiveDurationDays > 0) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.catchup_title),
                            tint = secondaryInk,
                            modifier = Modifier.size(smallIconSize),
                        )
                    }
                    if (channel.qualityVariants.size >= 2) {
                        Text(
                            text = stringResource(R.string.channel_merged_badge_format, channel.qualityVariants.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = if (isMoving) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }

                // When inline guide is turned off, show current programme inline under the channel name
                if (!appearance.showInlineGuide && epgNowNext?.current != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = epgNowNext.current.title,
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        LinearProgressIndicator(
                            progress = { epgNowNext.progress },
                            modifier = Modifier
                                .width(76.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(1.5.dp)),
                            color = if (isMoving) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                }
            }
        }

        // Right section: Inline mini-EPG programme timeline cells matching the photo
        if (appearance.showInlineGuide) {
            Row(
                modifier = Modifier
                    .weight(0.53f)
                    .fillMaxHeight()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Current programme cell (highlighted when focused, exact TiviMate look)
                Box(
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(cellFocusBg)
                        .border(
                            width = 1.dp,
                            color = if (isFocused || isMoving) {
                                Color.Transparent
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            },
                            shape = RoundedCornerShape(4.dp),
                        ),
                ) {
                    // Subtle accent vertical NOW edge
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(
                                if (isFocused || isMoving) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            ),
                    )
                    Text(
                        text = epgNowNext?.current?.title ?: stringResource(R.string.tv_epg_no_programme),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (isFocused || isMoving) FontWeight.Bold else FontWeight.Medium,
                            textDirection = TextDirection.Content,
                        ),
                        color = if (isFocused || isMoving) {
                            MaterialTheme.colorScheme.onPrimary
                        } else if (epgNowNext?.current != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp, end = 8.dp),
                    )
                    if (epgNowNext?.current != null) {
                        LinearProgressIndicator(
                            progress = { epgNowNext.progress },
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(2.5.dp),
                            color = if (isFocused || isMoving) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            trackColor = Color.Transparent,
                        )
                    }
                }

                // Next programme cell
                Box(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (isMoving) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.52f)
                        )
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(4.dp),
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = epgNowNext?.next?.title ?: stringResource(R.string.tv_epg_no_programme),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = if (isMoving) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }

        if (isMoving) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = stringResource(R.string.move_mode_channel_title),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(appearance.scaledIconDp(20).dp).padding(end = 4.dp),
            )
        } else if (!appearance.showInlineGuide && isLastWatched && !isFocused) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        } else if (!appearance.showInlineGuide) {
            Spacer(modifier = Modifier.width(3.dp))
        }
    }
}
