package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.example.model.ChannelMultiSourceConfig
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.player.StreamHealthProbe
import com.example.storage.ChannelSourceStore
import com.example.ui.player.SourceBadgePill
import com.example.ui.player.sourceHealthBgColor
import com.example.ui.player.sourceHealthFgColor
import com.example.ui.player.sourceHealthLabelRes
import com.example.ui.player.sourcePriorityLabelRes
import com.example.ui.playlist.dpadFocusRing
import com.example.ui.playlist.dpadIconFocusRing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ProbeTask(
    val config: ChannelMultiSourceConfig,
    val source: StreamSourceEntry,
)

/**
 * Settings dialog that tests all configured multi-source channels with bounded concurrency
 * and cooperative cancellation so the UI never freezes or lags.
 */
@Composable
fun TestAllServersDialog(
    sourceStore: ChannelSourceStore,
    probe: StreamHealthProbe = remember { StreamHealthProbe() },
    onDismiss: () -> Unit,
) {
    val revision by sourceStore.revision.collectAsState()
    val configs = remember(revision) { sourceStore.listConfiguredMultiSourceChannels() }
    val tasks = remember(configs) {
        configs.flatMap { cfg ->
            val sources = StreamSourceDefaults.buildAllSources(
                defaultStreamUrl = cfg.defaultStreamUrl,
                defaultQualityHint = null,
                config = cfg,
            )
            sources.filter { it.url.isNotBlank() }.map { ProbeTask(cfg, it) }
        }
    }

    var testJob by remember { mutableStateOf<Job?>(null) }
    var completedCount by remember { mutableIntStateOf(0) }
    var testingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    val startFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    val defaultLabel = stringResource(R.string.sources_default_label)
    val isRunning = testJob?.isActive == true

    LaunchedEffect(tasks.isEmpty()) {
        delay(60L)
        runCatching {
            if (tasks.isEmpty()) closeFocus.requestFocus() else startFocus.requestFocus()
        }
    }

    val summaryCounts = remember(configs, revision) {
        var online = 0
        var slow = 0
        var failed = 0
        for (task in tasks) {
            when (task.config.statsBySourceId[task.source.id]?.status) {
                StreamSourceHealth.ONLINE -> online++
                StreamSourceHealth.SLOW -> slow++
                StreamSourceHealth.OFFLINE, StreamSourceHealth.ERROR -> failed++
                else -> Unit
            }
        }
        Triple(online, slow, failed)
    }

    Dialog(
        onDismissRequest = {
            testJob?.cancel()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(min = 340.dp, max = 620.dp)
                .testTag("test_all_servers_dialog"),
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
                        imageVector = Icons.Rounded.NetworkCheck,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.sources_test_all_settings_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            testJob?.cancel()
                            onDismiss()
                        },
                        modifier = Modifier
                            .focusRequester(closeFocus)
                            .dpadIconFocusRing()
                            .testTag("test_all_servers_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss),
                        )
                    }
                }

                if (tasks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.sources_test_all_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.sources_test_all_summary,
                            summaryCounts.first,
                            summaryCounts.second,
                            summaryCounts.third,
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    if (isRunning) {
                        Text(
                            text = stringResource(
                                R.string.sources_testing_progress,
                                completedCount,
                                tasks.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        LinearProgressIndicator(
                            progress = {
                                if (tasks.isNotEmpty()) completedCount.toFloat() / tasks.size.toFloat() else 0f
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = tasks,
                            key = { "${it.config.channelKey}_${it.source.id}" },
                        ) { task ->
                            val compositeKey = "${task.config.channelKey}_${task.source.id}"
                            val stats = task.config.statsBySourceId[task.source.id]
                            val health = if (compositeKey in testingKeys) {
                                StreamSourceHealth.TESTING
                            } else {
                                stats?.status ?: StreamSourceHealth.UNKNOWN
                            }
                            val quality = StreamSourceDefaults.formatQualityLabel(task.source, stats)

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = task.config.channelName.ifBlank { task.config.channelKey.take(8) },
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                textDirection = TextDirection.Content,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        SourceBadgePill(
                                            text = stringResource(sourcePriorityLabelRes(task.source.priority)),
                                            bgColor = MaterialTheme.colorScheme.secondaryContainer,
                                            fgColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        SourceBadgePill(
                                            text = stringResource(sourceHealthLabelRes(health)),
                                            bgColor = sourceHealthBgColor(health),
                                            fgColor = sourceHealthFgColor(health),
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = StreamSourceDefaults.formatDisplayLabel(task.source, defaultLabel),
                                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (!quality.isNullOrBlank()) {
                                            SourceBadgePill(
                                                text = quality,
                                                bgColor = Color(0xFF1E293B),
                                                fgColor = Color(0xFFE2E8F0),
                                            )
                                        }
                                        stats?.lastLatencyMs?.let { latency ->
                                            Text(
                                                text = stringResource(R.string.sources_latency_ms, latency),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isRunning) {
                            OutlinedButton(
                                onClick = { testJob?.cancel() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                    .testTag("test_all_servers_stop_button"),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(text = stringResource(R.string.sources_test_all_stop))
                            }
                        } else {
                            Button(
                                onClick = {
                                    completedCount = 0
                                    testingKeys = tasks.map { "${it.config.channelKey}_${it.source.id}" }.toSet()
                                    testJob = scope.launch {
                                        try {
                                            val entries = tasks.map { task ->
                                                task.source.copy(id = "${task.config.channelKey}|${task.source.id}")
                                            }
                                            val taskByComposite = tasks.associateBy { "${it.config.channelKey}|${it.source.id}" }
                                            probe.probeAll(entries, maxConcurrency = 3) { probeResult ->
                                                val task = taskByComposite[probeResult.sourceId] ?: return@probeAll
                                                val realResult = probeResult.copy(sourceId = task.source.id)
                                                sourceStore.recordProbeResultByKey(
                                                    channelKey = task.config.channelKey,
                                                    channelName = task.config.channelName,
                                                    defaultStreamUrl = task.config.defaultStreamUrl,
                                                    result = realResult,
                                                )
                                                completedCount++
                                                testingKeys = testingKeys - "${task.config.channelKey}_${task.source.id}"
                                            }
                                        } catch (_: CancellationException) {
                                            // User cancelled cleanly.
                                        } finally {
                                            testingKeys = emptySet()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .focusRequester(startFocus)
                                    .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f)
                                    .testTag("test_all_servers_start_button"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(text = stringResource(R.string.sources_test_all_start))
                            }
                        }
                    }
                }
            }
        }
    }
}
