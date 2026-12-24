package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GestureHudKind {
    BRIGHTNESS,
    VOLUME,
    SEEK,
}

data class GestureHudState(
    val kind: GestureHudKind,
    val level: Float = 0f,
    val seekDeltaSeconds: Int = 0,
)

/**
 * Adds phone touch gestures over the video surface:
 * - Vertical drag on left half adjusts window brightness
 * - Vertical drag on right half adjusts STREAM_MUSIC volume
 * - Horizontal drag (when [onSeekBySeconds] is provided) scrubs forward/backward
 */
fun Modifier.playerTouchGestures(
    enabled: Boolean,
    activity: Activity?,
    onGestureHudChange: (GestureHudState?) -> Unit,
    onSeekBySeconds: ((Int) -> Unit)? = null,
): Modifier = composed {
    if (!enabled) return@composed this

    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val currentActivity by rememberUpdatedState(activity)
    val currentOnHud by rememberUpdatedState(onGestureHudChange)
    val currentOnSeek by rememberUpdatedState(onSeekBySeconds)

    this.pointerInput(enabled) {
        var mode: GestureHudKind? = null
        var startBrightness = 0.5f
        var startVolumeRatio = 0.5f
        var cumulativeX = 0f
        var cumulativeY = 0f
        var pendingSeekSec = 0

        detectDragGestures(
            onDragStart = { offset ->
                mode = null
                cumulativeX = 0f
                cumulativeY = 0f
                pendingSeekSec = 0
                val winBrightness = currentActivity?.window?.attributes?.screenBrightness ?: -1f
                startBrightness = if (winBrightness in 0f..1f) winBrightness else 0.5f
                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                startVolumeRatio = curVol.toFloat() / maxVol.toFloat()
            },
            onDrag = { change, dragAmount ->
                cumulativeX += dragAmount.x
                cumulativeY += dragAmount.y

                if (mode == null) {
                    val threshold = 18f
                    if (abs(cumulativeY) > threshold && abs(cumulativeY) > abs(cumulativeX)) {
                        mode = if (change.position.x < size.width / 2f) {
                            GestureHudKind.BRIGHTNESS
                        } else {
                            GestureHudKind.VOLUME
                        }
                    } else if (currentOnSeek != null && abs(cumulativeX) > threshold && abs(cumulativeX) > abs(cumulativeY)) {
                        mode = GestureHudKind.SEEK
                    } else {
                        return@detectDragGestures
                    }
                }

                change.consume()
                when (mode) {
                    GestureHudKind.BRIGHTNESS -> {
                        val height = size.height.coerceAtLeast(1).toFloat()
                        val delta = -cumulativeY / (height * 0.7f)
                        val next = (startBrightness + delta).coerceIn(0.02f, 1f)
                        currentActivity?.window?.let { window ->
                            val attrs = window.attributes
                            attrs.screenBrightness = next
                            window.attributes = attrs
                        }
                        currentOnHud(GestureHudState(GestureHudKind.BRIGHTNESS, level = next))
                    }

                    GestureHudKind.VOLUME -> {
                        val height = size.height.coerceAtLeast(1).toFloat()
                        val delta = -cumulativeY / (height * 0.7f)
                        val next = (startVolumeRatio + delta).coerceIn(0f, 1f)
                        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                        val targetIndex = (next * maxVol).roundToInt().coerceIn(0, maxVol)
                        runCatching {
                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
                        }
                        currentOnHud(GestureHudState(GestureHudKind.VOLUME, level = next))
                    }

                    GestureHudKind.SEEK -> {
                        val width = size.width.coerceAtLeast(1).toFloat()
                        pendingSeekSec = ((cumulativeX / width) * 120f).roundToInt()
                        currentOnHud(GestureHudState(GestureHudKind.SEEK, seekDeltaSeconds = pendingSeekSec))
                    }

                    null -> Unit
                }
            },
            onDragEnd = {
                if (mode == GestureHudKind.SEEK && pendingSeekSec != 0) {
                    currentOnSeek?.invoke(pendingSeekSec)
                }
                mode = null
                currentOnHud(null)
            },
            onDragCancel = {
                mode = null
                currentOnHud(null)
            },
        )
    }
}

@Composable
fun GestureHudOverlay(
    hudState: GestureHudState?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = hudState != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val state = hudState ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Black.copy(alpha = 0.76f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (state.kind) {
                    GestureHudKind.BRIGHTNESS -> {
                        Icon(
                            imageVector = Icons.Rounded.BrightnessMedium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        LinearProgressIndicator(
                            progress = { state.level.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .width(110.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = Color.White.copy(alpha = 0.25f),
                        )
                        Text(
                            text = "${(state.level * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = Color.White,
                        )
                    }

                    GestureHudKind.VOLUME -> {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        LinearProgressIndicator(
                            progress = { state.level.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .width(110.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.White.copy(alpha = 0.25f),
                        )
                        Text(
                            text = "${(state.level * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = Color.White,
                        )
                    }

                    GestureHudKind.SEEK -> {
                        val isForward = state.seekDeltaSeconds >= 0
                        Icon(
                            imageVector = if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                        val sign = if (isForward) "+" else ""
                        Text(
                            text = "$sign${state.seekDeltaSeconds}s",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Ltr,
                            ),
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}
