package com.example.ui.playlist

import android.view.ViewConfiguration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    epgNowNext: EpgNowNext? = null,
) {
    val channelDisplayName = displayChannelName(channel)
    val groupDisplayTitle = displayGroupTitle(channel.groupTitle)
    val playCd = stringResource(R.string.play_channel_cd, channelDisplayName)
    val longClickLabel = stringResource(
        if (isFavorite) R.string.remove_from_favorites_action else R.string.add_to_favorites_action
    )
    val isHttp = channel.streamUrl.startsWith("http://", ignoreCase = true)
    var isFocused by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnToggleFavorite by rememberUpdatedState(onToggleFavorite)
    var okLongPressJob by remember { mutableStateOf<Job?>(null) }
    var okLongPressTriggered by remember { mutableStateOf(false) }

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
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .then(focusModifier)
            .onPreviewKeyEvent { keyEvent ->
                val toggle = currentOnToggleFavorite ?: return@onPreviewKeyEvent false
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
                                toggle()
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
                borderWidth = 2.5.dp,
                scaleOnFocus = 1.02f,
                onFocusChange = { focused ->
                    isFocused = focused
                    if (!focused) {
                        okLongPressJob?.cancel()
                        okLongPressJob = null
                        okLongPressTriggered = false
                    }
                },
            )
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = if (onToggleFavorite != null) longClickLabel else null,
                onLongClick = onToggleFavorite?.let { toggle ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        toggle()
                    }
                },
            )
            .semantics { contentDescription = playCd }
            .testTag("channel_item_card"),
        color = when {
            isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
            isLastWatched -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isFocused -> MaterialTheme.colorScheme.primary
                isLastWatched -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                    StreamTypeBadge(streamType = channel.streamType)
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

            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = stringResource(R.string.favorite_badge_cd),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (isFocused) {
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
