package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.BufferMode
import com.example.model.PlaybackSettings
import com.example.model.PreferredTrackLanguage
import com.example.model.VideoResizeMode
import com.example.ui.player.resizeModeLabelRes
import kotlinx.coroutines.delay

/**
 * Categorized D-pad & touch Playback settings dialog backed by PlaybackPreferences.
 * Every control directly drives ExoPlayer, MPV, failover, or startup behavior.
 */
@Composable
fun TvPlaybackSettingsDialog(
    settings: PlaybackSettings,
    livePreviewEnabled: Boolean,
    onToggleLivePreview: () -> Unit,
    onUpdateSettings: (PlaybackSettings) -> Unit,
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
                .fillMaxWidth(0.92f)
                .widthIn(min = 320.dp, max = 640.dp)
                .testTag("tv_playback_settings_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.tv_playback_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    var closeFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (closeFocused) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .onFocusChanged { closeFocused = it.isFocused }
                            .clickable(onClick = onDismiss)
                            .testTag("tv_playback_close"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                            tint = if (closeFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 1. Engine & Video Quality
                    PlaybackSectionCard(title = stringResource(R.string.settings_playback_group_engine)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_playback_engine_label),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TvChoicePill(
                                    label = "ExoPlayer",
                                    selected = !settings.useMpv,
                                    onClick = { onUpdateSettings(settings.copy(useMpv = false)) },
                                    modifier = Modifier.weight(1f).focusRequester(firstFocus),
                                    testTag = "tv_engine_exo",
                                )
                                TvChoicePill(
                                    label = stringResource(R.string.engine_badge_mpv),
                                    selected = settings.useMpv,
                                    onClick = { onUpdateSettings(settings.copy(useMpv = true)) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "tv_engine_mpv",
                                )
                            }

                            Text(
                                text = stringResource(R.string.tv_playback_aspect_ratio_label),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                VideoResizeMode.entries.forEach { mode ->
                                    TvChoicePill(
                                        label = stringResource(resizeModeLabelRes(mode)),
                                        selected = settings.defaultResizeMode == mode,
                                        onClick = { onUpdateSettings(settings.copy(defaultResizeMode = mode)) },
                                        modifier = Modifier.weight(1f),
                                        testTag = "tv_resize_${mode.name.lowercase()}",
                                    )
                                }
                            }
                        }

                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.settings_decoder_fallback_title),
                            subtitle = stringResource(R.string.settings_decoder_fallback_desc),
                            enabled = settings.decoderFallbackEnabled,
                            onClick = {
                                onUpdateSettings(settings.copy(decoderFallbackEnabled = !settings.decoderFallbackEnabled))
                            },
                            testTag = "tv_toggle_decoder_fallback",
                        )
                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.settings_mpv_hw_decode_title),
                            subtitle = stringResource(R.string.settings_mpv_hw_decode_desc),
                            enabled = settings.mpvHwDecode,
                            onClick = {
                                onUpdateSettings(settings.copy(mpvHwDecode = !settings.mpvHwDecode))
                            },
                            testTag = "tv_toggle_mpv_hw_decode",
                        )
                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.mpv_deinterlace_toggle),
                            subtitle = stringResource(R.string.settings_mpv_deinterlace_desc),
                            enabled = settings.mpvDeinterlace,
                            onClick = {
                                onUpdateSettings(settings.copy(mpvDeinterlace = !settings.mpvDeinterlace))
                            },
                            testTag = "tv_toggle_mpv_deinterlace",
                        )
                    }

                    // 2. Buffer & Stability
                    PlaybackSectionCard(title = stringResource(R.string.settings_playback_group_stability)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.player_buffer_title),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BufferMode.entries.forEach { mode ->
                                    val labelRes = when (mode) {
                                        BufferMode.LOW -> R.string.player_buffer_low
                                        BufferMode.NORMAL -> R.string.player_buffer_normal
                                        BufferMode.HIGH -> R.string.player_buffer_high
                                    }
                                    TvChoicePill(
                                        label = stringResource(labelRes),
                                        selected = settings.bufferMode == mode,
                                        onClick = { onUpdateSettings(settings.copy(bufferMode = mode)) },
                                        modifier = Modifier.weight(1f),
                                        testTag = "tv_buffer_${mode.storageValue}",
                                    )
                                }
                            }
                        }
                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.settings_auto_failover_title),
                            subtitle = stringResource(R.string.settings_auto_failover_desc),
                            enabled = settings.autoFailoverEnabled,
                            onClick = {
                                onUpdateSettings(settings.copy(autoFailoverEnabled = !settings.autoFailoverEnabled))
                            },
                            testTag = "tv_toggle_auto_failover",
                        )
                    }

                    // 3. Audio & Subtitles
                    PlaybackSectionCard(title = stringResource(R.string.settings_playback_group_tracks)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_playback_audio_lang_label),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PreferredTrackLanguage.entries.forEach { lang ->
                                    TvChoicePill(
                                        label = stringResource(trackLanguageLabelRes(lang)),
                                        selected = settings.preferredAudioLanguage == lang,
                                        onClick = { onUpdateSettings(settings.copy(preferredAudioLanguage = lang)) },
                                        modifier = Modifier.weight(1f),
                                        testTag = "tv_audio_lang_${lang.storageValue}",
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.tv_playback_subtitle_lang_label),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PreferredTrackLanguage.entries.forEach { lang ->
                                    TvChoicePill(
                                        label = stringResource(trackLanguageLabelRes(lang)),
                                        selected = settings.preferredSubtitleLanguage == lang,
                                        onClick = { onUpdateSettings(settings.copy(preferredSubtitleLanguage = lang)) },
                                        modifier = Modifier.weight(1f),
                                        testTag = "tv_sub_lang_${lang.storageValue}",
                                    )
                                }
                            }
                        }
                    }

                    // 4. Behavior & Diagnostics
                    PlaybackSectionCard(title = stringResource(R.string.settings_playback_group_behavior)) {
                        PlaybackToggleRow(
                            title = stringResource(R.string.tv_playback_start_last_channel),
                            subtitle = null,
                            enabled = settings.startOnLastChannel,
                            onClick = {
                                onUpdateSettings(settings.copy(startOnLastChannel = !settings.startOnLastChannel))
                            },
                            testTag = "tv_toggle_start_last_channel",
                        )
                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.settings_live_preview_title),
                            subtitle = stringResource(R.string.settings_live_preview_desc),
                            enabled = livePreviewEnabled,
                            onClick = onToggleLivePreview,
                            testTag = "tv_playback_toggle_preview",
                        )
                        PlaybackCardDivider()
                        PlaybackToggleRow(
                            title = stringResource(R.string.startup_timing_toggle),
                            subtitle = stringResource(R.string.settings_startup_timing_desc),
                            enabled = settings.showStartupTiming,
                            onClick = {
                                onUpdateSettings(settings.copy(showStartupTiming = !settings.showStartupTiming))
                            },
                            testTag = "tv_toggle_startup_timing",
                        )
                    }
                }

                // Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    PlaybackFooterButton(
                        label = stringResource(R.string.settings_reset_playback_defaults),
                        highlighted = false,
                        onClick = { onUpdateSettings(PlaybackSettings.DEFAULT) },
                        testTag = "tv_playback_reset",
                    )
                    PlaybackFooterButton(
                        label = stringResource(R.string.dismiss),
                        highlighted = true,
                        onClick = onDismiss,
                        testTag = "tv_playback_done",
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun PlaybackCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun PlaybackToggleRow(
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = stringResource(if (enabled) R.string.tv_setting_on else R.string.tv_setting_off),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = badgeFg,
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(badgeBg)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun PlaybackFooterButton(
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

private fun trackLanguageLabelRes(lang: PreferredTrackLanguage): Int = when (lang) {
    PreferredTrackLanguage.SYSTEM -> R.string.tv_track_lang_auto
    PreferredTrackLanguage.ENGLISH -> R.string.tv_track_lang_en
    PreferredTrackLanguage.PERSIAN -> R.string.tv_track_lang_fa
    PreferredTrackLanguage.ARABIC -> R.string.tv_track_lang_ar
    PreferredTrackLanguage.TURKISH -> R.string.tv_track_lang_tr
}
