package com.example.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Ensures the soft keyboard (IME) only opens after the user explicitly presses
 * OK / Enter on the focused text field (or taps it with a touchscreen finger).
 *
 * Moving D-pad focus onto or across the field keeps the keyboard closed.
 * Pressing Up / Down (or Left / Right while [isEmpty] is true) closes the
 * keyboard and moves focus away cleanly.
 *
 * Wrap any `OutlinedTextField` / `TextField` / `BasicTextField` and apply both
 * the provided `fieldModifier` and `interactionSource` directly to it so no
 * extra layout wrapper node is inserted.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OkToTypeContainer(
    isEmpty: Boolean = true,
    handleArrowExit: Boolean = true,
    onEscapeDirection: ((FocusDirection) -> Boolean)? = null,
    content: @Composable (fieldModifier: Modifier, interactionSource: MutableInteractionSource) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val interactionSource = remember { MutableInteractionSource() }
    val isInputFocused by interactionSource.collectIsFocusedAsState()

    var allowIme by remember { mutableStateOf(false) }
    var swallowConfirmKeyUp by remember { mutableStateOf(false) }
    val currentAllowIme by rememberUpdatedState(allowIme)
    val currentIsEmpty by rememberUpdatedState(isEmpty)
    val currentIsInputFocused by rememberUpdatedState(isInputFocused)
    val currentOnEscape by rememberUpdatedState(onEscapeDirection)

    LaunchedEffect(isInputFocused) {
        if (!isInputFocused) {
            allowIme = false
            swallowConfirmKeyUp = false
            keyboardController?.hide()
        }
    }

    LaunchedEffect(allowIme) {
        if (allowIme) {
            withFrameNanos { }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    val fieldModifier = Modifier
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press &&
                        event.changes.any { it.type == PointerType.Touch }
                    ) {
                        allowIme = true
                    }
                }
            }
        }
        .onPreviewKeyEvent { event ->
            val key = event.key
            val isConfirmKey = key == Key.DirectionCenter ||
                key == Key.Enter ||
                key == Key.NumPadEnter

            if (isConfirmKey) {
                if (!currentIsInputFocused) return@onPreviewKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        if (!currentAllowIme && event.nativeKeyEvent.repeatCount == 0) {
                            allowIme = true
                            swallowConfirmKeyUp = true
                            return@onPreviewKeyEvent true
                        }
                        if (swallowConfirmKeyUp) return@onPreviewKeyEvent true
                    }

                    KeyEventType.KeyUp -> {
                        if (swallowConfirmKeyUp) {
                            swallowConfirmKeyUp = false
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                return@onPreviewKeyEvent false
            }

            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (!handleArrowExit) return@onPreviewKeyEvent false

            val direction = when (key) {
                Key.DirectionUp -> FocusDirection.Up
                Key.DirectionDown -> FocusDirection.Down
                Key.DirectionLeft -> if (currentIsInputFocused && currentIsEmpty) FocusDirection.Left else null
                Key.DirectionRight -> if (currentIsInputFocused && currentIsEmpty) FocusDirection.Right else null
                else -> null
            } ?: return@onPreviewKeyEvent false

            allowIme = false
            swallowConfirmKeyUp = false
            keyboardController?.hide()
            val customHandled = currentOnEscape?.invoke(direction) ?: false
            customHandled || focusManager.moveFocus(direction)
        }

    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            snapshotFlow { currentAllowIme }
                .distinctUntilChanged()
                .collectLatest { allowed ->
                    if (allowed) {
                        nextHandler.startInputMethod(request)
                    } else {
                        awaitCancellation()
                    }
                }
            awaitCancellation()
        },
        content = { content(fieldModifier, interactionSource) },
    )
}
