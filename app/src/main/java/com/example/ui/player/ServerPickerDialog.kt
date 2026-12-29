package com.example.ui.player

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourcePriority
import com.example.model.StreamSourceStats
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing
import kotlinx.coroutines.delay

internal fun sourcePriorityLabelRes(priority: StreamSourcePriority): Int = when (priority) {
    StreamSourcePriority.PRIMARY -> R.string.sources_priority_primary
    StreamSourcePriority.BACKUP -> R.string.sources_priority_backup
    StreamSourcePriority.EMERGENCY -> R.string.sources_priority_emergency
}

internal fun sourceHealthLabelRes(health: StreamSourceHealth): Int = when (health) {
    StreamSourceHealth.UNKNOWN -> R.string.sources_status_unknown
    StreamSourceHealth.TESTING -> R.string.sources_status_testing
    StreamSourceHealth.ONLINE -> R.string.sources_status_online
    StreamSourceHealth.SLOW -> R.string.sources_status_slow
    StreamSourceHealth.OFFLINE -> R.string.sources_status_offline
    StreamSourceHealth.ERROR -> R.string.sources_status_error
}

internal fun sourceHealthBgColor(health: StreamSourceHealth): Color = when (health) {
    StreamSourceHealth.ONLINE -> Color(0xFF14532D)
    StreamSourceHealth.SLOW -> Color(0xFF78350F)
    StreamSourceHealth.OFFLINE, StreamSourceHealth.ERROR -> Color(0xFF7F1D1D)
    StreamSourceHealth.TESTING -> Color(0xFF1E3A8A)
    StreamSourceHealth.UNKNOWN -> Color(0xFF334155)
}

internal fun sourceHealthFgColor(health: StreamSourceHealth): Color = when (health) {
    StreamSourceHealth.ONLINE -> Color(0xFF86EFAC)
    StreamSourceHealth.SLOW -> Color(0xFFFDE68A)
    StreamSourceHealth.OFFLINE, StreamSourceHealth.ERROR -> Color(0xFFFCA5A5)
    StreamSourceHealth.TESTING -> Color(0xFF93C5FD)
    StreamSourceHealth.UNKNOWN -> Color(0xFFCBD5E1)
}

@Composable
internal fun SourceBadgePill(
    text: String,
    bgColor: Color,
    fgColor: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = fgColor,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * Manual server selection dialog shown inside playback info/options.
 * Displays priority, health status, detected quality, latency, and error count for every source.
 */
@Composable
fun ServerPickerDialog(
    channelName: String,
    sources: List<StreamSourceEntry>,
    activeSourceId: String,
    lastSuccessfulSourceId: String?,
    statsBySourceId: Map<String, StreamSourceStats>,
    testingSourceIds: Set<String>,
    onSelectSource: (StreamSourceEntry) -> Unit,
    onTestAll: () -> Unit,
    onOpenManage: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val isTesting = testingSourceIds.isNotEmpty()
    val defaultLabel = stringResource(R.string.sources_default_label)

    LaunchedEffect(sources.size) {
        delay(60L)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(min = 320.dp, max = 560.dp)
                .testTag("server_picker_dialog"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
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
                            text = stringResource(R.string.sources_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = channelName,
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
                            .testTag("server_picker_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                if (sources.size <= 1) {
                    Text(
                        text = stringResource(R.string.sources_no_extra_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(sources, key = { _, item -> item.id }) { index, entry ->
                        val stats = statsBySourceId[entry.id]
                        val health = if (entry.id in testingSourceIds) {
                            StreamSourceHealth.TESTING
                        } else {
                            stats?.status ?: StreamSourceHealth.UNKNOWN
                        }
                        val isActive = entry.id == activeSourceId
                        val isLastWorking = entry.id == lastSuccessfulSourceId
                        val quality = StreamSourceDefaults.formatQualityLabel(entry, stats)
                        val focusMod = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier

                        ServerPickerRow(
                            title = StreamSourceDefaults.formatDisplayLabel(entry, defaultLabel),
                            priority = entry.priority,
                            health = health,
                            latencyMs = stats?.lastLatencyMs,
                            qualityLabel = quality,
                            failureCount = stats?.failureCount ?: 0,
                            isActive = isActive,
                            isLastWorking = isLastWorking,
                            onClick = { onSelectSource(entry) },
                            modifier = focusMod.testTag("server_picker_row_$index"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onTestAll,
                        enabled = !isTesting,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                            .testTag("server_picker_test_all_button"),
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(text = stringResource(R.string.sources_test_all_button))
                    }
                    if (onOpenManage != null) {
                        Button(
                            onClick = { onDismiss(); onOpenManage() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                .testTag("server_picker_manage_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = stringResource(R.string.sources_manage_button))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerPickerRow(
    title: String,
    priority: StreamSourcePriority,
    health: StreamSourceHealth,
    latencyMs: Long?,
    qualityLabel: String?,
    failureCount: Int,
    isActive: Boolean,
    isLastWorking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = when {
        focused -> MaterialTheme.colorScheme.primary
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (focused) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SourceBadgePill(
                    text = stringResource(sourcePriorityLabelRes(priority)),
                    bgColor = if (focused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondaryContainer,
                    fgColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                )
                SourceBadgePill(
                    text = stringResource(sourceHealthLabelRes(health)),
                    bgColor = sourceHealthBgColor(health),
                    fgColor = sourceHealthFgColor(health),
                )
                if (!qualityLabel.isNullOrBlank()) {
                    SourceBadgePill(
                        text = qualityLabel,
                        bgColor = if (focused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f) else Color(0xFF1E293B),
                        fgColor = if (focused) MaterialTheme.colorScheme.onPrimary else Color(0xFFE2E8F0),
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
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isActive || focused) FontWeight.Bold else FontWeight.Medium,
                    textDirection = TextDirection.Ltr,
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaParts = buildList {
                if (latencyMs != null) add(stringResource(R.string.sources_latency_ms, latencyMs))
                add(stringResource(R.string.sources_failures_count, failureCount))
            }
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1,
            )
        }
        if (isActive) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.sources_active_badge),
                tint = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
