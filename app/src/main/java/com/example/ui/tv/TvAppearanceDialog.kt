package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.model.AppearanceSettings
import com.example.model.FontScaleOption
import com.example.model.IconSizeOption
import com.example.model.ListDensityOption
import com.example.model.ThemeAccent
import com.example.ui.theme.swatchColor
import kotlinx.coroutines.delay

/**
 * Flat D-pad Appearance settings dialog for Android TV.
 * Every control updates the live UI immediately and persists across restarts.
 */
@Composable
fun TvAppearanceDialog(
    settings: AppearanceSettings,
    onUpdateSettings: (AppearanceSettings) -> Unit,
    onDismiss: () -> Unit,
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
                .fillMaxWidth(0.78f)
                .widthIn(min = 400.dp, max = 620.dp)
                .testTag("tv_appearance_dialog"),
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.tv_appearance_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TvAppearanceIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.dismiss),
                        onClick = onDismiss,
                        testTag = "tv_appearance_close",
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                // Accent color swatches
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_appearance_accent_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ThemeAccent.entries.forEachIndexed { idx, accent ->
                            TvAccentSwatch(
                                accent = accent,
                                selected = settings.accent == accent,
                                label = stringResource(accentLabelRes(accent)),
                                focusRequester = if (idx == 0) firstFocus else null,
                                modifier = Modifier.weight(1f),
                                onClick = { onUpdateSettings(settings.copy(accent = accent)) },
                            )
                        }
                    }
                }

                // Text / Font size
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_appearance_font_size_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FontScaleOption.entries.forEach { option ->
                            TvChoicePill(
                                label = stringResource(fontScaleLabelRes(option)),
                                selected = settings.fontScale == option,
                                onClick = { onUpdateSettings(settings.copy(fontScale = option)) },
                                modifier = Modifier.weight(1f),
                                testTag = "tv_font_scale_${option.storageValue}",
                            )
                        }
                    }
                }

                // Icon size
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_appearance_icon_size_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconSizeOption.entries.forEach { option ->
                            TvChoicePill(
                                label = stringResource(iconSizeLabelRes(option)),
                                selected = settings.iconSize == option,
                                onClick = { onUpdateSettings(settings.copy(iconSize = option)) },
                                modifier = Modifier.weight(1f),
                                testTag = "tv_icon_size_${option.storageValue}",
                            )
                        }
                    }
                }

                // List density
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_appearance_density_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ListDensityOption.entries.forEach { option ->
                            TvChoicePill(
                                label = stringResource(densityLabelRes(option)),
                                selected = settings.listDensity == option,
                                onClick = { onUpdateSettings(settings.copy(listDensity = option)) },
                                modifier = Modifier.weight(1f),
                                testTag = "tv_density_${option.storageValue}",
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Toggle rows
                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_appearance_show_inline_guide),
                    enabled = settings.showInlineGuide,
                    onClick = { onUpdateSettings(settings.copy(showInlineGuide = !settings.showInlineGuide)) },
                    testTag = "tv_toggle_inline_guide",
                )
                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_appearance_show_logos),
                    enabled = settings.showChannelLogos,
                    onClick = { onUpdateSettings(settings.copy(showChannelLogos = !settings.showChannelLogos)) },
                    testTag = "tv_toggle_logos",
                )
                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_appearance_show_numbers),
                    enabled = settings.showChannelNumbers,
                    onClick = { onUpdateSettings(settings.copy(showChannelNumbers = !settings.showChannelNumbers)) },
                    testTag = "tv_toggle_numbers",
                )
                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_appearance_show_group_counts),
                    enabled = settings.showGroupCounts,
                    onClick = { onUpdateSettings(settings.copy(showGroupCounts = !settings.showGroupCounts)) },
                    testTag = "tv_toggle_group_counts",
                )
                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_appearance_show_clock),
                    enabled = settings.showClock,
                    onClick = { onUpdateSettings(settings.copy(showClock = !settings.showClock)) },
                    testTag = "tv_toggle_clock",
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    TvAppearanceButton(
                        label = stringResource(R.string.tv_appearance_reset),
                        highlighted = false,
                        onClick = { onUpdateSettings(AppearanceSettings.DEFAULT) },
                        testTag = "tv_appearance_reset",
                    )
                    TvAppearanceButton(
                        label = stringResource(R.string.dismiss),
                        highlighted = true,
                        onClick = onDismiss,
                        testTag = "tv_appearance_done",
                    )
                }
            }
        }
    }
}

private fun accentLabelRes(accent: ThemeAccent): Int = when (accent) {
    ThemeAccent.COBALT -> R.string.tv_accent_cobalt
    ThemeAccent.EMERALD -> R.string.tv_accent_emerald
    ThemeAccent.AMBER -> R.string.tv_accent_amber
    ThemeAccent.CRIMSON -> R.string.tv_accent_crimson
    ThemeAccent.VIOLET -> R.string.tv_accent_violet
}

private fun fontScaleLabelRes(option: FontScaleOption): Int = when (option) {
    FontScaleOption.SMALL -> R.string.tv_size_small
    FontScaleOption.NORMAL -> R.string.tv_size_normal
    FontScaleOption.LARGE -> R.string.tv_size_large
    FontScaleOption.EXTRA_LARGE -> R.string.tv_size_extra_large
}

private fun iconSizeLabelRes(option: IconSizeOption): Int = when (option) {
    IconSizeOption.SMALL -> R.string.tv_size_small
    IconSizeOption.NORMAL -> R.string.tv_size_normal
    IconSizeOption.LARGE -> R.string.tv_size_large
}

private fun densityLabelRes(option: ListDensityOption): Int = when (option) {
    ListDensityOption.COMPACT -> R.string.tv_density_compact
    ListDensityOption.NORMAL -> R.string.tv_density_normal
    ListDensityOption.SPACIOUS -> R.string.tv_density_spacious
}

@Composable
private fun TvAccentSwatch(
    accent: ThemeAccent,
    selected: Boolean,
    label: String,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val color = accent.swatchColor()
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Column(
        modifier = modifier
            .then(focusMod)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("tv_accent_${accent.storageValue}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (selected || isFocused) 2.dp else 1.dp,
                    color = if (selected || isFocused) Color.White else Color.Transparent,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = label,
                    tint = if (accent == ThemeAccent.AMBER || accent == ThemeAccent.EMERALD) Color.Black else Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium),
            color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TvChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                width = if (selected && !isFocused) 1.dp else 0.dp,
                color = if (selected && !isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TvAppearanceToggleRow(
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val titleColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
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
private fun TvAppearanceButton(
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

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fgColor,
        )
    }
}

@Composable
private fun TvAppearanceIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
