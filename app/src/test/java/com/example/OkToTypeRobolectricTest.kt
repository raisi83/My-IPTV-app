package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.ImeAction
import com.example.ui.common.OkToTypeContainer
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OkToTypeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun focusAloneDoesNotOpenIme_okOpensImeWithoutSubmitting_downExitsAndCancelsIme() {
        var imeStartCount = 0
        var imeCancelCount = 0
        var submitCount = 0
        val fieldFocusRequester = FocusRequester()

        composeRule.setContent {
            MaterialTheme {
                InterceptPlatformTextInput(
                    interceptor = { _, _ ->
                        imeStartCount += 1
                        try {
                            awaitCancellation()
                        } finally {
                            imeCancelCount += 1
                        }
                    },
                ) {
                    var value by remember { mutableStateOf("") }
                    Column {
                        OkToTypeContainer(isEmpty = value.isEmpty()) { okToTypeModifier, interactionSource ->
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                singleLine = true,
                                interactionSource = interactionSource,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { submitCount += 1 }),
                                modifier = Modifier
                                    .focusRequester(fieldFocusRequester)
                                    .then(okToTypeModifier)
                                    .testTag("ok_to_type_field"),
                            )
                        }
                        Button(
                            onClick = {},
                            modifier = Modifier.testTag("next_button"),
                        ) {
                            Text("Next")
                        }
                    }
                }
            }
        }

        // Moving focus onto the text field must NOT start an IME session.
        composeRule.runOnIdle { fieldFocusRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ok_to_type_field").assertIsFocused()
        assertEquals("Focus alone should not open the keyboard", 0, imeStartCount)

        // Pressing OK/DirectionCenter opens the keyboard and swallows the initial press.
        composeRule.onNodeWithTag("ok_to_type_field").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertEquals("OK press should start the IME session", 1, imeStartCount)
        assertEquals("Initial OK press should not trigger onGo submit", 0, submitCount)

        // Pressing Down closes the IME session and moves focus to the next control.
        composeRule.onNodeWithTag("ok_to_type_field").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        assertTrue("Down should cancel the active IME session", imeCancelCount >= 1)
        composeRule.onNodeWithTag("next_button").assertIsFocused()
    }

    @Test
    fun enterKeyAlsoOpensImeWithoutSubmitting() {
        var imeStartCount = 0
        var submitCount = 0
        val fieldFocusRequester = FocusRequester()

        composeRule.setContent {
            MaterialTheme {
                InterceptPlatformTextInput(
                    interceptor = { _, _ ->
                        imeStartCount += 1
                        awaitCancellation()
                    },
                ) {
                    var value by remember { mutableStateOf("") }
                    OkToTypeContainer(isEmpty = value.isEmpty()) { okToTypeModifier, interactionSource ->
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            interactionSource = interactionSource,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { submitCount += 1 }),
                            modifier = Modifier
                                .focusRequester(fieldFocusRequester)
                                .then(okToTypeModifier)
                                .testTag("ok_to_type_enter_field"),
                        )
                    }
                }
            }
        }

        composeRule.runOnIdle { fieldFocusRequester.requestFocus() }
        composeRule.waitForIdle()
        assertEquals(0, imeStartCount)

        composeRule.onNodeWithTag("ok_to_type_enter_field").performKeyInput {
            pressKey(Key.Enter)
        }
        composeRule.waitForIdle()
        assertEquals(1, imeStartCount)
        assertEquals(0, submitCount)
    }
}
