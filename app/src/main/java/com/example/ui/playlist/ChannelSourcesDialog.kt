package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.Channel
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.player.StreamHealthProbe
import com.example.storage.ChannelSourceStore
import com.example.ui.common.OkToTypeContainer
import com.example.ui.player.SourceBadgePill
import com.example.ui.player.sourceHealthBgColor
import com.example.ui.player.sourceHealthFgColor
import com.example.ui.player.sourceHealthLabelRes
import com.example.ui.player.sourcePriorityLabelRes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Per-channel multi-source management dialog.
 * Allows adding, prioritizing (Primary / Backup / Emergency), testing, and deleting
 * user-authorized backup URLs. Every text input is wrapped in [OkToTypeContainer] so the
 * keyboard only appears after explicit OK/Enter or touch tap.
 */
@Composable
fun ChannelSourcesDialog(
    channel: Channel,
    sourceStore: ChannelSourceStore,
    probe: StreamHealthProbe = remember { StreamHealthProbe() },
    onDismiss: () -> Unit,
) {
    val revision by sourceStore.revision.collectAsState()
    val config = remember(channel.streamUrl, revision) { sourceStore.load(channel) }
    val allSources = remember(channel, config) { StreamSourceDefaults.buildAllSources(channel, config) }

    var urlInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var qualityInput by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(StreamSourcePriority.BACKUP) }
    var errorResId by remember { mutableStateOf<Int?>(null) }
    var testingIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val scope = rememberCoroutineScope()
    val testAllFocus = remember { FocusRequester() }
    val defaultLabel = stringResource(R.string.sources_default_label)

    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { testAllFocus.requestFocus() }
    }

    fun nextPriority(current: StreamSourcePriority): StreamSourcePriority = when (current) {
        StreamSourcePriority.PRIMARY -> StreamSourcePriority.BACKUP
        StreamSourcePriority.BACKUP -> StreamSourcePriority.EMERGENCY
        StreamSourcePriority.EMERGENCY -> StreamSourcePriority.PRIMARY
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(min = 320.dp, max = 600.dp)
                .testTag("channel_sources_dialog"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sources_manage_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = displayChannelName(channel),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("channel_sources_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.sources_security_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Existing sources list
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    allSources.forEachIndexed { index, entry ->
                        val stats = config.statsBySourceId[entry.id]
                        val health = if (entry.id in testingIds) {
                            StreamSourceHealth.TESTING
                        } else {
                            stats?.status ?: StreamSourceHealth.UNKNOWN
                        }
                        val quality = StreamSourceDefaults.formatQualityLabel(entry, stats)
                        val isLastWorking = entry.id == config.lastSuccessfulSourceId

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("channel_source_item_$index"),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (entry.isPlaylistDefault) {
                                            SourceBadgePill(
                                                text = stringResource(sourcePriorityLabelRes(entry.priority)),
                                                bgColor = MaterialTheme.colorScheme.secondaryContainer,
                                                fgColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        } else {
                                            PriorityCycleChip(
                                                priority = entry.priority,
                                                onClick = {
                                                    sourceStore.updateSourcePriority(
                                                        channel = channel,
                                                        sourceId = entry.id,
                                                        priority = nextPriority(entry.priority),
                                                    )
                                                },
                                                modifier = Modifier.testTag("channel_source_priority_$index"),
                                            )
                                        }
                                        SourceBadgePill(
                                            text = stringResource(sourceHealthLabelRes(health)),
                                            bgColor = sourceHealthBgColor(health),
                                            fgColor = sourceHealthFgColor(health),
                                        )
                                        if (!quality.isNullOrBlank()) {
                                            SourceBadgePill(
                                                text = quality,
                                                bgColor = Color(0xFF1E293B),
                                                fgColor = Color(0xFFE2E8F0),
                                            )
                                        }
                                        if (isLastWorking) {
                                            SourceBadgePill(
                                                text = stringResource(R.string.sources_last_working),
                                                bgColor = Color(0xFF064E3B),
                                                fgColor = Color(0xFF6EE7B7),
                                            )
                                        }
                                    }
                                    Text(
                                        text = StreamSourceDefaults.formatDisplayLabel(entry, defaultLabel),
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val metaParts = buildList {
                                        stats?.lastLatencyMs?.let { add(stringResource(R.string.sources_latency_ms, it)) }
                                        add(stringResource(R.string.sources_failures_count, stats?.failureCount ?: 0))
                                    }
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (!entry.isPlaylistDefault) {
                                    IconButton(
                                        onClick = { sourceStore.removeSource(channel, entry.id) },
                                        modifier = Modifier
                                            .dpadIconFocusRing()
                                            .testTag("channel_source_remove_$index"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = stringResource(R.string.sources_remove_cd),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (allSources.size > 1) {
                    Text(
                        text = stringResource(R.string.sources_cycle_priority_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            testingIds = allSources.map { it.id }.toSet()
                            try {
                                probe.probeAll(allSources) { result ->
                                    sourceStore.recordProbeResult(channel, result)
                                    testingIds = testingIds - result.sourceId
                                }
                            } finally {
                                testingIds = emptySet()
                            }
                        }
                    },
                    enabled = testingIds.isEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .focusRequester(testAllFocus)
                        .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.01f)
                        .testTag("channel_sources_test_all_button"),
                ) {
                    if (testingIds.isNotEmpty()) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.sources_test_all_button))
                }

                // Add new server form (OK-to-type on every field)
                Text(
                    text = stringResource(R.string.sources_add_section),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )

                OkToTypeContainer(isEmpty = urlInput.isEmpty()) { fieldModifier, interactionSource ->
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            errorResId = null
                        },
                        label = { Text(stringResource(R.string.sources_url_label)) },
                        singleLine = true,
                        isError = errorResId != null,
                        interactionSource = interactionSource,
                        modifier = fieldModifier
                            .fillMaxWidth()
                            .testTag("channel_source_url_input"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OkToTypeContainer(isEmpty = labelInput.isEmpty()) { fieldModifier, interactionSource ->
                        OutlinedTextField(
                            value = labelInput,
                            onValueChange = { labelInput = it },
                            label = { Text(stringResource(R.string.sources_name_label)) },
                            singleLine = true,
                            interactionSource = interactionSource,
                            modifier = fieldModifier
                                .weight(1f)
                                .testTag("channel_source_label_input"),
                        )
                    }
                    OkToTypeContainer(isEmpty = qualityInput.isEmpty()) { fieldModifier, interactionSource ->
                        OutlinedTextField(
                            value = qualityInput,
                            onValueChange = { qualityInput = it },
                            label = { Text(stringResource(R.string.sources_quality_label)) },
                            singleLine = true,
                            interactionSource = interactionSource,
                            modifier = fieldModifier
                                .weight(0.75f)
                                .testTag("channel_source_quality_input"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StreamSourcePriority.entries.forEach { priority ->
                        val selected = selectedPriority == priority
                        PrioritySelectChip(
                            label = stringResource(sourcePriorityLabelRes(priority)),
                            selected = selected,
                            onClick = { selectedPriority = priority },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("channel_source_select_${priority.storageValue}"),
                        )
                    }
                }

                errorResId?.let { resId ->
                    Text(
                        text = stringResource(resId),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Button(
                    onClick = {
                        val result = sourceStore.addSource(
                            channel = channel,
                            rawUrl = urlInput,
                            label = labelInput,
                            priority = selectedPriority,
                            qualityHint = qualityInput.takeIf { it.isNotBlank() },
                        )
                        result.onSuccess {
                            urlInput = ""
                            labelInput = ""
                            qualityInput = ""
                            errorResId = null
                        }.onFailure { err ->
                            errorResId = when (err.message) {
                                "INVALID_URL" -> R.string.sources_error_invalid_url
                                "DUPLICATE_URL" -> R.string.sources_error_duplicate
                                "MAX_SOURCES_REACHED" -> R.string.sources_error_limit
                                else -> R.string.sources_error_save
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.01f)
                        .testTag("channel_source_add_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.sources_add_button))
                }
            }
        }
    }
}

@Composable
private fun PriorityCycleChip(
    priority: StreamSourcePriority,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(6.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(sourcePriorityLabelRes(priority)),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
            )
        }
    }
}

@Composable
private fun PrioritySelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        focused -> MaterialTheme.colorScheme.onPrimary
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = if (selected || focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                ),
                color = fg,
                maxLines = 1,
            )
        }
    }
}
