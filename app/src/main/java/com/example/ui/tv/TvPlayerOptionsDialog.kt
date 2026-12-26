package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.BufferMode
import com.example.model.VideoResizeMode
import com.example.ui.player.bufferModeLabelRes
import com.example.ui.player.formatSleepRemaining
import com.example.ui.player.resizeModeLabelRes
import kotlinx.coroutines.delay

/**
 * Flat D-pad options menu opened via long-press OK (or the Options button) in fullscreen TV player.
 */
@Composable
fun TvPlayerOptionsDialog(
    channelName: String,
    isFavorite: Boolean,
    onToggleFavorite: (() -> Unit)?,
    activeQualityLabel: String?,
    onOpenQuality: (() -> Unit)?,
    onOpenEpgGrid: (() -> Unit)?,
    onOpenCatchup: (() -> Unit)?,
    onOpenMultiView: (() -> Unit)?,
    bufferMode: BufferMode,
    onOpenBuffer: () -> Unit,
    sleepRemainingSeconds: Long,
    onOpenSleep: () -> Unit,
    resizeMode: VideoResizeMode?,
    onCycleResizeMode: (() -> Unit)?,
    isMuted: Boolean?,
    onToggleMute: (() -> Unit)?,
    switchEngineLabel: String,
    onSwitchEngine: () -> Unit,
    showPipButton: Boolean,
    onEnterPip: () -> Unit,
    onDismiss: () -> Unit,
    brightness: Int? = null,
    onBrightnessChange: ((Int) -> Unit)? = null,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .widthIn(max = 420.dp)
                .testTag("tv_player_options_dialog"),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.tv_player_options_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = channelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                var usedFirstFocus = false
                fun nextFocusRequester(): FocusRequester? {
                    if (usedFirstFocus) return null
                    usedFirstFocus = true
                    return firstFocus
                }

                if (onToggleFavorite != null) {
                    TvOptionRow(
                        icon = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        label = stringResource(
                            if (isFavorite) R.string.remove_from_favorites_action else R.string.add_to_favorites_action
                        ),
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onToggleFavorite(); onDismiss() },
                    )
                }
                if (onOpenQuality != null && !activeQualityLabel.isNullOrBlank()) {
                    TvOptionRow(
                        icon = Icons.Rounded.HighQuality,
                        label = stringResource(R.string.quality_picker_title),
                        value = activeQualityLabel,
                        focusRequester = nextFocusRequester(),
                        onClick = { onDismiss(); onOpenQuality() },
                    )
                }
                if (onOpenEpgGrid != null) {
                    TvOptionRow(
                        icon = Icons.Rounded.CalendarViewWeek,
                        label = stringResource(R.string.tv_epg_grid_title),
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onDismiss(); onOpenEpgGrid() },
                    )
                }
                if (onOpenCatchup != null) {
                    TvOptionRow(
                        icon = Icons.Rounded.History,
                        label = stringResource(R.string.catchup_title),
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onDismiss(); onOpenCatchup() },
                    )
                }
                if (onOpenMultiView != null) {
                    TvOptionRow(
                        icon = Icons.Rounded.GridView,
                        label = stringResource(R.string.multiview_title),
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onDismiss(); onOpenMultiView() },
                    )
                }
                TvOptionRow(
                    icon = Icons.Rounded.Speed,
                    label = stringResource(R.string.player_buffer_button),
                    value = stringResource(bufferModeLabelRes(bufferMode)),
                    focusRequester = nextFocusRequester(),
                    onClick = { onDismiss(); onOpenBuffer() },
                )
                TvOptionRow(
                    icon = Icons.Rounded.Bedtime,
                    label = stringResource(R.string.sleep_timer_title),
                    value = if (sleepRemainingSeconds > 0L) {
                        formatSleepRemaining(sleepRemainingSeconds)
                    } else {
                        stringResource(R.string.sleep_timer_off)
                    },
                    focusRequester = nextFocusRequester(),
                    onClick = { onDismiss(); onOpenSleep() },
                )
                if (resizeMode != null && onCycleResizeMode != null) {
                    TvOptionRow(
                        icon = Icons.Rounded.AspectRatio,
                        label = stringResource(R.string.tv_player_aspect_ratio),
                        value = stringResource(resizeModeLabelRes(resizeMode)),
                        focusRequester = nextFocusRequester(),
                        onClick = { onCycleResizeMode() },
                    )
                }
                if (isMuted != null && onToggleMute != null) {
                    TvOptionRow(
                        icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        label = stringResource(if (isMuted) R.string.player_unmute else R.string.player_mute),
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onToggleMute() },
                    )
                }
                if (brightness != null && onBrightnessChange != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.player_brightness),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (brightness == 0) "0" else brightness.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.player_brightness_reset),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 12.dp).clickable { onBrightnessChange(0) },
                            )
                        }
                        Slider(
                            value = brightness.toFloat(),
                            onValueChange = { onBrightnessChange(it.toInt()) },
                            valueRange = -30f..30f,
                            steps = 11,
                            modifier = Modifier.testTag("mpv_brightness_slider"),
                        )
                    }
                }
                TvOptionRow(
                    icon = Icons.Rounded.SwapHoriz,
                    label = switchEngineLabel,
                    value = null,
                    focusRequester = nextFocusRequester(),
                    onClick = { onDismiss(); onSwitchEngine() },
                )
                if (showPipButton) {
                    TvOptionRow(
                        icon = Icons.Rounded.PictureInPictureAlt,
                        label = "PiP",
                        value = null,
                        focusRequester = nextFocusRequester(),
                        onClick = { onDismiss(); onEnterPip() },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvOptionRow(
    icon: ImageVector,
    label: String,
    value: String?,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(focusMod)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = subColor,
                maxLines = 1,
            )
        }
    }
}
