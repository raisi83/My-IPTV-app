package com.example.ui.tv

import android.view.ViewConfiguration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.example.model.EpgNowNext
import com.example.ui.playlist.ChannelLogoBox
import com.example.ui.playlist.displayChannelName
import com.example.ui.theme.LocalAppearanceSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compact flat high-contrast TV channel row showing number, logo, name, and
 * current programme with a thin progress bar. Uses a solid filled accent background
 * when focused and supports full D-pad remote control (OK, long-press OK, Move mode,
 * Left to Groups, Right to EPG Grid).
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

    DisposableEffect(Unit) {
        onDispose {
            longPressJob?.cancel()
            longPressJob = null
        }
    }

    val bgColor = when {
        isMoving -> MaterialTheme.colorScheme.primary
        isFocused -> MaterialTheme.colorScheme.primary
        isLastWatched -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val primaryInk = if (isFocused || isMoving) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryInk = if (isFocused || isMoving) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    val displayName = displayChannelName(channel)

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
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveToBottom()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionRight -> {
                            if (keyEvent.type == KeyEventType.KeyDown) currentMoveToTop()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (keyEvent.type == KeyEventType.KeyUp) currentConfirm()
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
                                val wasLong = longPressFired
                                longPressFired = false
                                if (!wasLong) currentOnClick()
                                return@onPreviewKeyEvent true
                            }
                            else -> return@onPreviewKeyEvent false
                        }
                    }
                    else -> return@onPreviewKeyEvent false
                }
            }
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) {
                    currentOnFocus()
                } else {
                    longPressJob?.cancel()
                    longPressJob = null
                    longPressFired = false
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
            .padding(horizontal = 10.dp)
            .testTag(if (isMoving) "channel_item_moving" else "channel_item_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Channel Number
        if (appearance.showChannelNumbers) {
            Text(
                text = channelNumber.toString(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Ltr,
                ),
                color = secondaryInk,
                maxLines = 1,
                modifier = Modifier.width(34.dp),
            )
        }

        // Compact Logo
        if (appearance.showChannelLogos) {
            ChannelLogoBox(
                channelName = displayName,
                logoUrl = channel.logoUrl,
                modifier = Modifier.size(appearance.listDensity.logoSizeDp.dp),
            )
        }

        // Name + Current Programme + Progress Bar
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isFocused || isLastWatched || isMoving) FontWeight.Bold else FontWeight.SemiBold,
                        textDirection = TextDirection.Content,
                    ),
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = stringResource(R.string.favorite_badge_cd),
                        tint = if (isFocused || isMoving) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (channel.tvArchiveDurationDays > 0) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(R.string.catchup_title),
                        tint = secondaryInk,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (channel.qualityVariants.size >= 2) {
                    Text(
                        text = stringResource(R.string.channel_merged_badge_format, channel.qualityVariants.size),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            textDirection = TextDirection.Ltr,
                        ),
                        color = if (isFocused || isMoving) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                    )
                }
            }

            if (epgNowNext?.current != null) {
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
                            .width(72.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp)),
                        color = if (isFocused || isMoving) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = if (isFocused || isMoving) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.28f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    )
                }
            }
        }

        if (isMoving) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = stringResource(R.string.move_mode_channel_title),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        } else if (isLastWatched && !isFocused) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        } else {
            Spacer(modifier = Modifier.width(3.dp))
        }
    }
}
