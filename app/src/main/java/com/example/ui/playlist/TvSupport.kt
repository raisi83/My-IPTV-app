package com.example.ui.playlist

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.FocusDirection
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun rememberIsTvDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.isTvDevice() }
}

fun Context.isTvDevice(): Boolean {
    val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

/**
 * Adds a high-contrast D-pad / keyboard focus border and subtle scale lift
 * so the focused item is unmistakably visible on TV and hardware remotes.
 */
fun Modifier.dpadFocusRing(
    shape: Shape = RoundedCornerShape(14.dp),
    borderWidth: Dp = 2.5.dp,
    scaleOnFocus: Float = 1.03f,
    focusedColor: Color? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val targetColor = focusedColor ?: MaterialTheme.colorScheme.primary
    val animatedBorderColor by animateColorAsState(
        targetValue = if (isFocused) targetColor else Color.Transparent,
        label = "dpad_focus_border_color",
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isFocused) scaleOnFocus else 1f,
        animationSpec = spring(stiffness = 600f),
        label = "dpad_focus_scale",
    )

    this
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
        .border(
            border = BorderStroke(if (isFocused) borderWidth else 0.dp, animatedBorderColor),
            shape = shape,
        )
        .onFocusChanged { focusState ->
            isFocused = focusState.hasFocus
            onFocusChange?.invoke(focusState.hasFocus)
        }
}

fun Modifier.dpadIconFocusRing(
    onFocusChange: ((Boolean) -> Unit)? = null,
): Modifier = dpadFocusRing(
    shape = CircleShape,
    borderWidth = 2.dp,
    scaleOnFocus = 1.08f,
    onFocusChange = onFocusChange,
)

/**
 * Lets a remote leave a single-line text field: Up/Down always move focus,
 * Left/Right only while the field is empty so the cursor stays usable.
 */
fun Modifier.dpadTextFieldExit(isEmpty: Boolean): Modifier = composed {
    val focusManager = LocalFocusManager.current
    onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val direction = when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> if (isEmpty) FocusDirection.Left else null
            Key.DirectionRight -> if (isEmpty) FocusDirection.Right else null
            else -> null
        }
        direction != null && focusManager.moveFocus(direction)
    }
}

class CarryoverConfirmKeyGate(
    val openedAtUptimeMs: Long,
    var armed: Boolean = false,
)

/**
 * Swallows OK/Enter KeyDown repeats and KeyUp events carried over from the long-press
 * that opened a dialog so the focused first option is never activated automatically.
 */
fun Modifier.swallowCarryoverConfirmKeys(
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

