package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.AboutDiagnostics
import com.example.model.DiagnosticSnapshot
import kotlinx.coroutines.delay

/**
 * Flat, D-pad friendly About & Diagnostics dialog showing app version and
 * runtime diagnostics without any URLs, usernames, or passwords.
 */
@Composable
fun TvAboutDialog(
    snapshot: DiagnosticSnapshot,
    onCopyDiagnostics: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    var copied by remember { mutableStateOf(false) }
    val report = remember(snapshot) { AboutDiagnostics.formatReport(snapshot) }

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { closeFocus.requestFocus() }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000L)
            copied = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .widthIn(min = 380.dp, max = 600.dp)
                .testTag("tv_about_dialog"),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tv_about_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${stringResource(R.string.app_name)} • v${snapshot.versionName} (${snapshot.versionCode})",
                            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TvAboutIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.dismiss),
                        onClick = onDismiss,
                        testTag = "tv_about_close_icon",
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .testTag("tv_about_diagnostics_list"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item(key = "sec_app") {
                        TvAboutSectionHeader(stringResource(R.string.tv_about_section_app))
                    }
                    item(key = "version") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_version_label),
                            value = "${snapshot.versionName} (${snapshot.versionCode})",
                        )
                    }
                    item(key = "app_id") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_package_label),
                            value = snapshot.applicationId,
                        )
                    }
                    item(key = "build") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_build_label),
                            value = snapshot.buildType,
                        )
                    }

                    item(key = "sec_device") {
                        Spacer(modifier = Modifier.height(6.dp))
                        TvAboutSectionHeader(stringResource(R.string.tv_about_section_device))
                    }
                    item(key = "device") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_device_label),
                            value = "${snapshot.manufacturer} ${snapshot.model}".trim(),
                        )
                    }
                    item(key = "android") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_android_label),
                            value = "${snapshot.androidRelease} (API ${snapshot.sdkInt})",
                        )
                    }
                    item(key = "abi") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_abi_label),
                            value = snapshot.abis.ifBlank { "unknown" },
                        )
                    }
                    item(key = "form") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_form_factor_label),
                            value = snapshot.deviceMode,
                        )
                    }

                    item(key = "sec_library") {
                        Spacer(modifier = Modifier.height(6.dp))
                        TvAboutSectionHeader(stringResource(R.string.tv_about_section_diagnostics))
                    }
                    item(key = "source") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_source_type_label),
                            value = snapshot.sourceType,
                        )
                    }
                    item(key = "counts") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_channels_groups_label),
                            value = "${snapshot.channelCount} / ${snapshot.groupCount}",
                        )
                    }
                    item(key = "epg") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_epg_channels_label),
                            value = snapshot.epgChannelCount.toString(),
                        )
                    }
                    item(key = "hidden") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_hidden_items_label),
                            value = "${snapshot.hiddenCategoriesCount} / ${snapshot.hiddenChannelsCount}",
                        )
                    }
                    item(key = "engine") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_engine_label),
                            value = snapshot.playerEngine,
                        )
                    }
                    item(key = "buffer") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.player_buffer_button),
                            value = snapshot.bufferMode,
                        )
                    }
                    item(key = "preview") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.tv_about_preview_label),
                            value = snapshot.livePreview,
                        )
                    }
                    item(key = "merge") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.channel_merge_section_title),
                            value = snapshot.channelMergeMode,
                        )
                    }
                    item(key = "lang") {
                        TvAboutInfoRow(
                            label = stringResource(R.string.language_button_cd),
                            value = snapshot.language,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.tv_about_privacy_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvAboutActionButton(
                        icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        label = stringResource(
                            if (copied) R.string.tv_about_copied else R.string.tv_about_copy_diagnostics
                        ),
                        highlighted = false,
                        onClick = {
                            onCopyDiagnostics(report)
                            copied = true
                        },
                        testTag = "tv_about_copy_button",
                    )
                    TvAboutActionButton(
                        icon = null,
                        label = stringResource(R.string.dismiss),
                        highlighted = true,
                        focusRequester = closeFocus,
                        onClick = onDismiss,
                        testTag = "tv_about_done_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun TvAboutSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun TvAboutInfoRow(
    label: String,
    value: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val labelColor = if (isFocused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                textDirection = TextDirection.Content,
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.55f),
        )
    }
}

@Composable
private fun TvAboutActionButton(
    icon: ImageVector?,
    label: String,
    highlighted: Boolean,
    focusRequester: FocusRequester? = null,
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
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = Modifier
            .then(focusMod)
            .minimumInteractiveComponentSize()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fgColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun TvAboutIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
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
