package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.BufferMode
import com.example.model.PlaybackSettings
import com.example.model.MpvDecoderMode
import com.example.model.MpvImageProfile
import com.example.model.PreferredTrackLanguage
import com.example.model.VideoResizeMode
import com.example.ui.player.resizeModeLabelRes
import kotlinx.coroutines.delay

/**
 * TiviMate-style D-pad Playback settings dialog backed by PlaybackPreferences.
 * Every option directly drives ExoPlayer / mpv / startup behavior.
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
                .fillMaxWidth(0.78f)
                .widthIn(min = 400.dp, max = 620.dp)
                .testTag("tv_playback_settings_dialog"),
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
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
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

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                // Default player engine
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_playback_engine_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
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
                            label = "mpv",
                            selected = settings.useMpv,
                            onClick = { onUpdateSettings(settings.copy(useMpv = true)) },
                            modifier = Modifier.weight(1f),
                            testTag = "tv_engine_mpv",
                        )
                    }
                }

                // Buffer size
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.player_buffer_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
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

                // MPV hardware decoder selection
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.mpv_decoder_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MpvDecoderMode.entries.forEach { mode ->
                            TvChoicePill(
                                label = stringResource(when (mode) {
                                    MpvDecoderMode.AUTO -> R.string.mpv_decoder_auto
                                    MpvDecoderMode.MEDIACODEC -> R.string.mpv_decoder_mediacodec
                                    MpvDecoderMode.MEDIACODEC_COPY -> R.string.mpv_decoder_copy
                                    MpvDecoderMode.SOFTWARE -> R.string.mpv_decoder_software
                                }),
                                selected = settings.mpvDecoderMode == mode,
                                onClick = { onUpdateSettings(settings.copy(mpvDecoderMode = mode)) },
                                modifier = Modifier.weight(1f),
                                testTag = "mpv_decoder_${mode.storageValue}",
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.mpv_decoder_restart_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // MPV image scaling profile (advanced filters remain off by default)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.mpv_image_profile_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MpvImageProfile.entries.forEach { profile ->
                            TvChoicePill(
                                label = stringResource(when (profile) {
                                    MpvImageProfile.BALANCED -> R.string.mpv_image_balanced
                                    MpvImageProfile.SHARP -> R.string.mpv_image_sharp
                                    MpvImageProfile.HIGH_QUALITY -> R.string.mpv_image_high
                                }),
                                selected = settings.mpvImageProfile == profile,
                                onClick = { onUpdateSettings(settings.copy(mpvImageProfile = profile)) },
                                modifier = Modifier.weight(1f),
                                testTag = "mpv_image_${profile.storageValue}",
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.mpv_image_profile_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Default aspect ratio (ExoPlayer)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_playback_aspect_ratio_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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

                // Preferred audio language
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_playback_audio_lang_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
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
                }

                // Preferred subtitle language
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tv_playback_subtitle_lang_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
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

                TvAppearanceToggleRow(
                    title = stringResource(R.string.tv_playback_start_last_channel),
                    enabled = settings.startOnLastChannel,
                    onClick = { onUpdateSettings(settings.copy(startOnLastChannel = !settings.startOnLastChannel)) },
                    testTag = "tv_toggle_start_last_channel",
                )

                TvAppearanceToggleRow(
                    title = stringResource(R.string.live_preview_show),
                    enabled = livePreviewEnabled,
                    onClick = onToggleLivePreview,
                    testTag = "tv_playback_toggle_preview",
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    var doneFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (doneFocused) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .onFocusChanged { doneFocused = it.isFocused }
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .testTag("tv_playback_done"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.dismiss),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (doneFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private fun trackLanguageLabelRes(lang: PreferredTrackLanguage): Int = when (lang) {
    PreferredTrackLanguage.SYSTEM -> R.string.tv_track_lang_auto
    PreferredTrackLanguage.ENGLISH -> R.string.tv_track_lang_en
    PreferredTrackLanguage.PERSIAN -> R.string.tv_track_lang_fa
    PreferredTrackLanguage.ARABIC -> R.string.tv_track_lang_ar
    PreferredTrackLanguage.TURKISH -> R.string.tv_track_lang_tr
}
