package com.example.ui.playlist

import android.view.ViewConfiguration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.Channel
import com.example.model.ChannelPlayerEngine
import com.example.model.EpgNowNext
import com.example.model.StreamType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelRowCard(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    isLastWatched: Boolean = false,
    isPreviewing: Boolean = false,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onPreviewClick: (() -> Unit)? = null,
    onFocusChannel: (() -> Unit)? = null,
    onLongPressMenu: (() -> Unit)? = null,
    isMoving: Boolean = false,
    isTvDevice: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
    onConfirmMove: (() -> Unit)? = null,
    onCancelMove: (() -> Unit)? = null,
    epgNowNext: EpgNowNext? = null,
    selectionPriority: Int? = null,
    showCheckbox: Boolean = false,
    isChecked: Boolean = false,
    engineOverride: ChannelPlayerEngine? = null,
) {
    val channelDisplayName = displayChannelName(channel)
    val groupDisplayTitle = displayGroupTitle(channel.groupTitle)
    val playCd = stringResource(R.string.play_channel_cd, channelDisplayName)
    val longPressAction = onLongPressMenu ?: onToggleFavorite
    val longClickLabel = stringResource(
        if (onLongPressMenu != null) {
            R.string.channel_options_action
        } else if (isFavorite) {
            R.string.remove_from_favorites_action
        } else {
            R.string.add_to_favorites_action
        }
    )
    val isHttp = channel.streamUrl.startsWith("http://", ignoreCase = true)
    var isFocused by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragStepPx = remember(density) { with(density) { 52.dp.toPx() } }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentLongPressAction by rememberUpdatedState(longPressAction)
    val currentOnMoveUp by rememberUpdatedState(onMoveUp)
    val currentOnMoveDown by rememberUpdatedState(onMoveDown)
    val currentOnMoveToTop by rememberUpdatedState(onMoveToTop)
    val currentOnMoveToBottom by rememberUpdatedState(onMoveToBottom)
    val currentOnConfirmMove by rememberUpdatedState(onConfirmMove)
    val currentOnCancelMove by rememberUpdatedState(onCancelMove)
    val currentOnFocusChannel by rememberUpdatedState(onFocusChannel)
    var okLongPressJob by remember { mutableStateOf<Job?>(null) }
    var okLongPressTriggered by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            okLongPressJob?.cancel()
            okLongPressJob = null
        }
    }

    val dragHandleCd = stringResource(R.string.move_drag_handle_cd)
    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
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

                val longAction = currentLongPressAction ?: return@onPreviewKeyEvent false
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
                shape = MaterialTheme.shapes.medium,
                borderWidth = if (isMoving) 3.dp else 2.5.dp,
                scaleOnFocus = if (isMoving) 1.01f else 1.02f,
                onFocusChange = { focused ->
                    isFocused = focused
                    if (focused) {
                        currentOnFocusChannel?.invoke()
                    } else {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        okLongPressTriggered = false
                    }
                },
            )
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = {
                    if (isMoving) {
                        onConfirmMove?.invoke()
                    } else {
                        onClick()
                    }
                },
                onLongClickLabel = if (!isMoving && longPressAction != null) longClickLabel else null,
                onLongClick = if (!isMoving && longPressAction != null) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressAction()
                    }
                } else {
                    null
                },
            )
            .semantics { contentDescription = playCd }
            .testTag(if (isMoving) "channel_item_moving" else "channel_item_card"),
        color = when {
            isMoving -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
            isPreviewing -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
            isLastWatched -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
        },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = if (isMoving || isPreviewing) 1.5.dp else 1.dp,
            color = when {
                isMoving -> MaterialTheme.colorScheme.primary
                isFocused -> MaterialTheme.colorScheme.primary
                isPreviewing -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                isLastWatched -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isMoving && !isTvDevice) {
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
                        .semantics { contentDescription = dragHandleCd }
                        .testTag("channel_drag_handle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (showCheckbox && !isMoving) {
                SelectionCheckbox(
                    checked = isChecked,
                    priority = selectionPriority,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            ChannelLogoBox(
                channelName = channelDisplayName,
                logoUrl = channel.logoUrl,
                modifier = Modifier.size(48.dp),
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = channelDisplayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        textDirection = TextDirection.Content,
                    ),
                    color = if (isFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isPreviewing) {
                        LiveOnAirPill(
                            label = stringResource(R.string.live_on_air_badge),
                            isPulsing = true,
                        )
                    }
                    if (selectionPriority != null && !showCheckbox) {
                        SelectionPriorityBadge(priority = selectionPriority)
                    }
                    if (!isMoving && engineOverride != null && engineOverride != ChannelPlayerEngine.DEFAULT) {
                        EngineOverrideBadge(engine = engineOverride)
                    }
                    StreamTypeBadge(streamType = channel.streamType)
                    if (channel.qualityVariants.size >= 2) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.channel_merged_badge_format,
                                    channel.qualityVariants.size,
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (isHttp) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.protocol_http),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = groupDisplayTitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (epgNowNext != null && epgNowNext.hasAny) {
                    ChannelEpgSummary(
                        epg = epgNowNext,
                        isFocused = isFocused,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isMoving) {
                if (!isTvDevice) {
                    IconButton(
                        onClick = { onMoveUp?.invoke() },
                        modifier = Modifier.testTag("channel_move_up_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = stringResource(R.string.move_up_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { onMoveDown?.invoke() },
                        modifier = Modifier.testTag("channel_move_down_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = stringResource(R.string.move_down_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { onCancelMove?.invoke() },
                        modifier = Modifier.testTag("channel_move_cancel_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { onConfirmMove?.invoke() },
                        modifier = Modifier.testTag("channel_move_confirm_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.move_done),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.move_mode_channel_title),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = stringResource(R.string.favorite_badge_cd),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                if (onPreviewClick != null && !isTvDevice) {
                    IconButton(
                        onClick = onPreviewClick,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("channel_preview_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = stringResource(R.string.live_preview_channel_cd, channelDisplayName),
                            tint = if (isPreviewing) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isFocused || isPreviewing -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isFocused || isPreviewing) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ChannelLogoBox(
    channelName: String,
    logoUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val logoCd = stringResource(R.string.channel_logo_cd, channelName)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
    ) {
        if (!logoUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(logoUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = logoCd,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                loading = {
                    ChannelInitialFallback(channelName)
                },
                error = {
                    ChannelInitialFallback(channelName)
                },
            )
        } else {
            ChannelInitialFallback(channelName)
        }
    }
}

@Composable
private fun ChannelInitialFallback(channelName: String) {
    val firstLetter = channelName.firstOrNull { it.isLetterOrDigit() }
    val isRtlScript = firstLetter != null && (
        Character.getDirectionality(firstLetter) == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
            Character.getDirectionality(firstLetter) == Character.DIRECTIONALITY_RIGHT_TO_LEFT
        )

    val initials = if (isRtlScript) {
        // Persian/Arabic letters look cleaner as a single glyph than two disconnected characters
        firstLetter.toString()
    } else {
        channelName
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { part -> part.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() }
            .joinToString("")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    )
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isNotEmpty()) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    textDirection = TextDirection.Content,
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.LiveTv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun StreamTypeBadge(streamType: StreamType) {
    val (label, containerColor, textColor) = when (streamType) {
        StreamType.HLS -> Triple(
            stringResource(R.string.stream_hls),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )

        StreamType.MPEG_TS -> Triple(
            stringResource(R.string.stream_mpeg_ts),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary,
        )

        StreamType.UNKNOWN -> Triple(
            stringResource(R.string.stream_unknown),
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
            color = textColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
