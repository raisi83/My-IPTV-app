package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import com.example.R
import com.example.model.BrightnessSettings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Current in-app video brightness / dimmer settings shared across all players and settings UI. */
val LocalBrightnessSettings = staticCompositionLocalOf { BrightnessSettings.DEFAULT }

/** Actions for mutating persisted in-app brightness settings from any player or settings screen. */
data class BrightnessActions(
    val onSetBrightness: (Int) -> Unit = {},
    val onToggleNightMode: () -> Unit = {},
    val onResetDefault: () -> Unit = {},
)

val LocalBrightnessActions = staticCompositionLocalOf { BrightnessActions() }

/**
 * Semi-transparent black overlay placed strictly over video content surfaces.
 *
 * When brightness is 100% ([BrightnessSettings.dimAlpha] <= 0f), nothing is composed or drawn,
 * keeping full brightness visually and performance-wise identical to having no dimmer.
 */
@Composable
fun AppBrightnessDimmerOverlay(
    modifier: Modifier = Modifier,
    settings: BrightnessSettings = LocalBrightnessSettings.current,
) {
    val alpha = settings.dimAlpha
    if (alpha <= 0f) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = alpha))
            .testTag("app_brightness_dimmer_overlay"),
    )
}

/**
 * Keeps Media3 subtitles crisp and undimmed above [AppBrightnessDimmerOverlay].
 * Active only while the dimmer is below 100%; otherwise `PlayerView`'s built-in SubtitleView renders directly.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun UndimmedMedia3SubtitleOverlay(
    player: Player?,
    modifier: Modifier = Modifier,
    settings: BrightnessSettings = LocalBrightnessSettings.current,
) {
    if (!settings.isDimmed || player == null) return

    var cues by remember(player) { mutableStateOf<List<Cue>>(player.currentCues.cues) }

    DisposableEffect(player) {
        cues = player.currentCues.cues
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                cues = cueGroup.cues
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    if (cues.isEmpty()) return

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            SubtitleView(ctx).apply {
                setUserDefaultStyle()
                setUserDefaultTextSize()
                isFocusable = false
                isFocusableInTouchMode = false
                setCues(cues)
            }
        },
        update = { view -> view.setCues(cues) },
    )
}

/**
 * Human-readable brightness status string for settings rows and player menus.
 */
@Composable
fun rememberBrightnessSummary(settings: BrightnessSettings = LocalBrightnessSettings.current): String {
    val percent = "${settings.effectiveBrightnessPercent}%"
    return if (settings.nightModeEnabled) {
        "$percent • ${stringResource(R.string.brightness_night_mode_title)}"
    } else {
        percent
    }
}

/**
 * D-pad friendly App Brightness / Screen Dimmer dialog matching the app's Dark Navy & cyan theme.
 * Slider stays 40%-100%, defaults to 100%, supports Left/Right remote adjustments, and includes
 * a quick Night Mode toggle and instant Reset to 100%.
 */
@Composable
fun AppBrightnessDialog(
    settings: BrightnessSettings = LocalBrightnessSettings.current,
    actions: BrightnessActions = LocalBrightnessActions.current,
    onDismiss: () -> Unit,
) {
    val sliderFocus = remember { FocusRequester() }
    var sliderFocused by remember { mutableStateOf(false) }
    val effectivePercent = settings.effectiveBrightnessPercent
    val sliderCd = stringResource(R.string.brightness_slider_cd, effectivePercent)

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { sliderFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Read inside the dialog: it has its own window and focus tree.
        val focusManager = LocalFocusManager.current
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .widthIn(min = 320.dp, max = 520.dp)
                .testTag("app_brightness_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Brightness6,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.brightness_dialog_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    BrightnessIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.dismiss),
                        onClick = onDismiss,
                        testTag = "brightness_close_button",
                    )
                }

                Text(
                    text = stringResource(R.string.brightness_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                // Current value + Slider row (40%..100%)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(
                            width = if (sliderFocused) 2.dp else 1.dp,
                            color = if (sliderFocused) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            },
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.brightness_level_label),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = "$effectivePercent%",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("brightness_percent_value"),
                            )
                        }
                    }

                    // Keep slider visual LTR so 40% is always left and 100% is always right
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BrightnessIconButton(
                                icon = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.brightness_decrease_cd),
                                onClick = {
                                    actions.onSetBrightness(
                                        effectivePercent - BrightnessSettings.STEP_APP_BRIGHTNESS
                                    )
                                },
                                testTag = "brightness_decrease_button",
                            )
                            Slider(
                                value = effectivePercent.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = (raw / BrightnessSettings.STEP_APP_BRIGHTNESS)
                                        .roundToInt() * BrightnessSettings.STEP_APP_BRIGHTNESS
                                    if (snapped != effectivePercent) {
                                        actions.onSetBrightness(snapped)
                                    }
                                },
                                valueRange = BrightnessSettings.MIN_APP_BRIGHTNESS.toFloat()..
                                    BrightnessSettings.MAX_APP_BRIGHTNESS.toFloat(),
                                steps = BrightnessSettings.SLIDER_STEPS,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(sliderFocus)
                                    .onFocusChanged { sliderFocused = it.isFocused }
                                    .onPreviewKeyEvent { keyEvent ->
                                        // Material's Slider also consumes Up/Down, which traps
                                        // D-pad focus on it. Use those keys to leave the slider.
                                        val exit = when (keyEvent.key) {
                                            Key.DirectionUp -> FocusDirection.Up
                                            Key.DirectionDown -> FocusDirection.Down
                                            else -> null
                                        }
                                        if (exit != null) {
                                            if (keyEvent.type == KeyEventType.KeyDown) {
                                                focusManager.moveFocus(exit)
                                            }
                                            return@onPreviewKeyEvent true
                                        }
                                        if (keyEvent.type != KeyEventType.KeyDown) {
                                            return@onPreviewKeyEvent false
                                        }
                                        val delta = when (keyEvent.key) {
                                            Key.DirectionLeft -> -BrightnessSettings.STEP_APP_BRIGHTNESS
                                            Key.DirectionRight -> BrightnessSettings.STEP_APP_BRIGHTNESS
                                            else -> 0
                                        }
                                        if (delta != 0) {
                                            actions.onSetBrightness(effectivePercent + delta)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .semantics { contentDescription = sliderCd }
                                    .testTag("brightness_slider"),
                            )
                            BrightnessIconButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.brightness_increase_cd),
                                onClick = {
                                    actions.onSetBrightness(
                                        effectivePercent + BrightnessSettings.STEP_APP_BRIGHTNESS
                                    )
                                },
                                testTag = "brightness_increase_button",
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${BrightnessSettings.MIN_APP_BRIGHTNESS}%",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.brightness_dpad_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${BrightnessSettings.MAX_APP_BRIGHTNESS}%",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Quick Night Mode Toggle
                BrightnessToggleRow(
                    icon = Icons.Rounded.DarkMode,
                    title = stringResource(R.string.brightness_night_mode_title),
                    subtitle = stringResource(
                        R.string.brightness_night_mode_desc,
                        BrightnessSettings.NIGHT_MODE_BRIGHTNESS,
                    ),
                    enabled = settings.nightModeEnabled,
                    onClick = actions.onToggleNightMode,
                    testTag = "brightness_night_mode_toggle",
                )

                // Footer actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    BrightnessActionButton(
                        icon = Icons.Rounded.RestartAlt,
                        label = stringResource(R.string.brightness_reset_default),
                        highlighted = false,
                        onClick = actions.onResetDefault,
                        testTag = "brightness_reset_button",
                    )
                    BrightnessActionButton(
                        icon = null,
                        label = stringResource(R.string.dismiss),
                        highlighted = true,
                        onClick = onDismiss,
                        testTag = "brightness_done_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun BrightnessToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isFocused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeBg = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
        enabled -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        enabled -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(if (enabled) R.string.tv_setting_on else R.string.tv_setting_off),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = badgeFg,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(badgeBg)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun BrightnessActionButton(
    icon: ImageVector?,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        highlighted -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fgColor,
        )
    }
}

@Composable
private fun BrightnessIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}
