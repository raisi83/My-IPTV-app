package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.EpgErrorKind
import com.example.model.EpgNowNext
import com.example.model.EpgSourceKind
import com.example.model.EpgSourceStatus
import com.example.model.EpgSourceStatusKind
import com.example.model.EpgUiState
import com.example.model.EpgUrlList
import com.example.parser.M3uParser
import com.example.ui.common.OkToTypeContainer
import com.example.util.AppLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val EPG_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun formatEpgTime(epochMs: Long): String {
    return try {
        EPG_TIME_FORMATTER.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
    } catch (e: Exception) {
        AppLogger.w("EpgComponents", "Failed to format EPG timestamp", e)
        ""
    }
}

@Composable
fun ChannelEpgSummary(
    epg: EpgNowNext,
    isFocused: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        epg.current?.let { current ->
            val timeRange = "${formatEpgTime(current.startMs)}–${formatEpgTime(current.stopMs)}"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = timeRange,
                    style = MaterialTheme.typography.labelSmall.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = if (isFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                    maxLines = 1,
                )
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            LinearProgressIndicator(
                progress = { epg.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }

        epg.next?.let { next ->
            val nextTime = formatEpgTime(next.startMs)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.epg_next_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = nextTime,
                    style = MaterialTheme.typography.labelSmall.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = next.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        textDirection = TextDirection.Content,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun EpgUrlOptionalField(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onPaste: () -> Unit,
    onSubmit: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    onFocusChange: ((Boolean) -> Unit)? = null,
) {
    val isInvalid = value.isNotBlank() && !M3uParser.isValidHttpUrl(value)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        OkToTypeContainer(isEmpty = value.isEmpty()) { okToTypeModifier, interactionSource ->
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                interactionSource = interactionSource,
                modifier = modifier
                    .fillMaxWidth()
                    .dpadFocusRing(
                        shape = RoundedCornerShape(14.dp),
                        borderWidth = 2.dp,
                        scaleOnFocus = 1.0f,
                        onFocusChange = onFocusChange,
                    )
                    .then(okToTypeModifier)
                    .testTag(testTag),
            label = {
                Text(
                    text = stringResource(R.string.epg_url_add_label),
                    style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.epg_url_placeholder),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                textDirection = TextDirection.Ltr,
            ),
            supportingText = if (value.trim().startsWith("http://", ignoreCase = true)) {
                {
                    Text(
                        text = stringResource(R.string.http_warning),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    )
                }
            } else {
                null
            },
            isError = isInvalid,
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.EventNote,
                    contentDescription = null,
                    tint = if (isInvalid) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("epg_url_clear_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.clear_url),
                        )
                    }
                } else {
                    IconButton(
                        onClick = onPaste,
                        modifier = Modifier
                            .dpadIconFocusRing()
                            .testTag("epg_url_paste_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.paste_url),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                errorBorderColor = MaterialTheme.colorScheme.error,
            ),
        )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EpgSettingsDialog(
    isTvLayout: Boolean,
    epgSourceKind: EpgSourceKind,
    epgState: EpgUiState,
    manualEpgUrl: String,
    manualEpgUrlInput: String,
    onManualEpgUrlInputChange: (String) -> Unit,
    onClearManualEpgUrlInput: () -> Unit,
    onPasteManualEpgUrl: () -> Unit,
    onSaveAndLoad: () -> Unit,
    onClearSavedManual: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    manualEpgUrls: List<String> = if (manualEpgUrl.isNotBlank()) listOf(manualEpgUrl) else emptyList(),
    onRemoveManualEpgUrl: (String) -> Unit = {},
    loadingCompleted: Int = 0,
    loadingTotal: Int = 0,
    sourceStatuses: List<EpgSourceStatus> = emptyList(),
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val closeFocusRequester = remember { FocusRequester() }
    val focusScope = rememberCoroutineScope()
    val isLoading = epgState is EpgUiState.Loading
    val limitReached = manualEpgUrls.size >= EpgUrlList.MAX_MANUAL_URLS
    val statusByUrl = remember(sourceStatuses) {
        sourceStatuses.associateBy { it.url }
    }
    val clearAndRefocus: () -> Unit = {
        onClearManualEpgUrlInput()
        if (isTvLayout) {
            focusScope.launch {
                delay(20L)
                runCatching { inputFocusRequester.requestFocus() }
            }
        }
    }

    val sourceLabel = when {
        epgSourceKind == EpgSourceKind.MANUAL && manualEpgUrls.size > 1 ->
            stringResource(R.string.epg_source_manual_count_format, manualEpgUrls.size)
        epgSourceKind == EpgSourceKind.MANUAL -> stringResource(R.string.epg_source_manual)
        epgSourceKind == EpgSourceKind.PLAYLIST_HEADER -> stringResource(R.string.epg_source_header)
        epgSourceKind == EpgSourceKind.XTREAM -> stringResource(R.string.epg_source_xtream)
        else -> stringResource(R.string.epg_source_none)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(if (isTvLayout) 0.76f else 0.92f)
                .widthIn(max = 620.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.EventNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.epg_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .focusRequester(closeFocusRequester)
                            .dpadIconFocusRing()
                            .testTag("epg_dialog_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                }

                // Current source pill
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.epg_source_format, sourceLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                // Status message + multi-source progress bar
                EpgStatusBanner(
                    epgState = epgState,
                    loadingCompleted = loadingCompleted,
                    loadingTotal = loadingTotal,
                )

                // Saved manual EPG URLs list
                if (manualEpgUrls.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(
                                R.string.epg_saved_list_title,
                                manualEpgUrls.size,
                                EpgUrlList.MAX_MANUAL_URLS,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        manualEpgUrls.forEachIndexed { index, url ->
                            EpgSavedUrlRow(
                                index = index,
                                url = url,
                                status = statusByUrl[url],
                                enabled = !isLoading,
                                onRemove = { onRemoveManualEpgUrl(url) },
                            )
                        }
                    }
                }

                EpgUrlOptionalField(
                    value = manualEpgUrlInput,
                    enabled = !isLoading && !limitReached,
                    onValueChange = onManualEpgUrlInputChange,
                    onClear = clearAndRefocus,
                    onPaste = onPasteManualEpgUrl,
                    onSubmit = {
                        keyboard?.hide()
                        onSaveAndLoad()
                    },
                    testTag = "epg_url_input",
                    modifier = Modifier.focusRequester(inputFocusRequester),
                    onFocusChange = { focused ->
                        if (!focused) keyboard?.hide()
                    },
                )

                if (limitReached) {
                    Text(
                        text = stringResource(R.string.epg_limit_reached_format, EpgUrlList.MAX_MANUAL_URLS),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (isTvLayout && !limitReached) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpgHelperChip(
                            label = "https://",
                            enabled = !isLoading,
                            onClick = { onManualEpgUrlInputChange(applyEpgScheme(manualEpgUrlInput, "https://")) },
                            testTag = "epg_helper_https",
                        )
                        EpgHelperChip(
                            label = "http://",
                            enabled = !isLoading,
                            onClick = { onManualEpgUrlInputChange(applyEpgScheme(manualEpgUrlInput, "http://")) },
                            testTag = "epg_helper_http",
                        )
                        EpgHelperChip(
                            label = ".xml.gz",
                            enabled = !isLoading,
                            onClick = { onManualEpgUrlInputChange(appendEpgSuffix(manualEpgUrlInput, ".xml.gz")) },
                            testTag = "epg_helper_xml_gz",
                        )
                        EpgHelperChip(
                            label = ".xml",
                            enabled = !isLoading,
                            onClick = { onManualEpgUrlInputChange(appendEpgSuffix(manualEpgUrlInput, ".xml")) },
                            testTag = "epg_helper_xml",
                        )
                        EpgHelperChip(
                            label = stringResource(R.string.paste_url),
                            enabled = !isLoading,
                            onClick = onPasteManualEpgUrl,
                            isPrimary = true,
                            testTag = "epg_helper_paste",
                        )
                        if (manualEpgUrlInput.isNotEmpty()) {
                            EpgHelperChip(
                                label = stringResource(R.string.clear_url),
                                enabled = !isLoading,
                                onClick = clearAndRefocus,
                                testTag = "epg_helper_clear",
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.epg_encrypted_multi_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (manualEpgUrls.isNotEmpty()) {
                    TextButton(
                        onClick = onClearSavedManual,
                        enabled = !isLoading,
                        modifier = Modifier
                            .height(48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp)
                            .testTag("epg_clear_saved_button"),
                    ) {
                        Text(
                            text = if (manualEpgUrls.size > 1) {
                                stringResource(R.string.epg_clear_all_manual)
                            } else {
                                stringResource(R.string.epg_clear_manual)
                            },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            keyboard?.hide()
                            onRefresh()
                        },
                        enabled = !isLoading && (epgSourceKind != EpgSourceKind.NONE || manualEpgUrls.isNotEmpty()),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp)
                            .testTag("epg_refresh_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.epg_refresh), maxLines = 1)
                    }

                    Button(
                        onClick = {
                            keyboard?.hide()
                            onSaveAndLoad()
                        },
                        enabled = !isLoading && (!limitReached || manualEpgUrlInput.isBlank()),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp)
                            .testTag("epg_save_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = if (manualEpgUrls.isNotEmpty() && manualEpgUrlInput.isNotBlank()) {
                                stringResource(R.string.epg_add_and_load)
                            } else {
                                stringResource(R.string.epg_save_and_load)
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (isTvLayout) {
                LaunchedEffect(Unit) {
                    delay(50L)
                    val target = if (isLoading || limitReached) closeFocusRequester else inputFocusRequester
                    runCatching { target.requestFocus() }
                }
                var prevLimitReached by remember { mutableStateOf(limitReached) }
                LaunchedEffect(limitReached) {
                    if (limitReached && !prevLimitReached) {
                        delay(50L)
                        runCatching { closeFocusRequester.requestFocus() }
                    }
                    prevLimitReached = limitReached
                }
            }
        }
    }
}

@Composable
private fun EpgSavedUrlRow(
    index: Int,
    url: String,
    status: EpgSourceStatus?,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val label = remember(url) { EpgUrlList.formatDisplayLabel(url) }
    val statusColor = when (status?.kind) {
        EpgSourceStatusKind.LOADED -> MaterialTheme.colorScheme.primary
        EpgSourceStatusKind.ERROR -> MaterialTheme.colorScheme.error
        EpgSourceStatusKind.LOADING -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("epg_saved_url_row_$index"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (status != null && status.kind != EpgSourceStatusKind.IDLE) {
                    val subtitle = when (status.kind) {
                        EpgSourceStatusKind.LOADING -> stringResource(R.string.epg_loading)
                        EpgSourceStatusKind.LOADED -> {
                            val base = stringResource(R.string.epg_source_matched_format, status.channelCount)
                            if (status.fromCache) "$base • ${stringResource(R.string.epg_cached_badge)}" else base
                        }
                        EpgSourceStatusKind.SKIPPED -> stringResource(R.string.epg_source_skipped)
                        EpgSourceStatusKind.ERROR -> {
                            val errRes = when (status.errorKind) {
                                EpgErrorKind.INVALID_URL -> R.string.epg_error_invalid_url
                                EpgErrorKind.EMPTY_GUIDE -> R.string.epg_error_empty
                                EpgErrorKind.FILE_TOO_LARGE -> R.string.epg_error_too_large
                                EpgErrorKind.PARSE_ERROR -> R.string.epg_error_parse
                                else -> R.string.epg_error_network
                            }
                            stringResource(errRes)
                        }
                        EpgSourceStatusKind.IDLE -> ""
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        when (status.kind) {
                            EpgSourceStatusKind.LOADING -> CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                strokeWidth = 1.5.dp,
                                color = statusColor,
                            )
                            EpgSourceStatusKind.LOADED -> Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(12.dp),
                            )
                            EpgSourceStatusKind.ERROR -> Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(12.dp),
                            )
                            EpgSourceStatusKind.SKIPPED -> Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(12.dp),
                            )
                            EpgSourceStatusKind.IDLE -> Unit
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier
                    .dpadIconFocusRing()
                    .testTag("epg_remove_url_$index"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.epg_source_remove_cd),
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EpgStatusBanner(
    epgState: EpgUiState,
    loadingCompleted: Int = 0,
    loadingTotal: Int = 0,
) {
    when (epgState) {
        EpgUiState.Idle -> {
            Text(
                text = stringResource(R.string.epg_status_idle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EpgUiState.Loading -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    val loadingText = if (loadingTotal > 1) {
                        val currentStep = (loadingCompleted + 1).coerceAtMost(loadingTotal)
                        stringResource(R.string.epg_loading_progress_format, currentStep, loadingTotal)
                    } else {
                        stringResource(R.string.epg_loading)
                    }
                    Text(
                        text = loadingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (loadingTotal > 1) {
                    LinearProgressIndicator(
                        progress = { (loadingCompleted.toFloat() / loadingTotal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
        }

        is EpgUiState.Loaded -> {
            val baseText = stringResource(
                R.string.epg_status_loaded_format,
                epgState.programmeCount,
                epgState.channelCount,
            )
            val extras = buildList {
                if (epgState.fromCache) add(stringResource(R.string.epg_cached_badge))
                if (epgState.failedSourceCount > 0) {
                    val total = epgState.activeSourceCount + epgState.failedSourceCount
                    add(stringResource(R.string.epg_status_partial_error_format, epgState.failedSourceCount, total))
                }
            }
            val fullText = if (extras.isNotEmpty()) "$baseText • ${extras.joinToString(" • ")}" else baseText
            Text(
                text = fullText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        is EpgUiState.Error -> {
            val errorRes = when (epgState.kind) {
                EpgErrorKind.INVALID_URL -> R.string.epg_error_invalid_url
                EpgErrorKind.EMPTY_GUIDE -> R.string.epg_error_empty
                EpgErrorKind.FILE_TOO_LARGE -> R.string.epg_error_too_large
                EpgErrorKind.NETWORK_ERROR -> R.string.epg_error_network
                EpgErrorKind.PARSE_ERROR -> R.string.epg_error_parse
            }
            Text(
                text = stringResource(errorRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun EpgHelperChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isPrimary: Boolean = false,
    testTag: String = "",
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .dpadFocusRing(
                shape = RoundedCornerShape(10.dp),
                borderWidth = 2.dp,
                scaleOnFocus = 1.04f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        shape = RoundedCornerShape(10.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            isPrimary -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isPrimary || isFocused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                textDirection = if (isPrimary) TextDirection.Content else TextDirection.Ltr,
            ),
            color = if (isPrimary || isFocused) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

private fun applyEpgScheme(current: String, scheme: String): String {
    val trimmed = current.trim()
    val withoutScheme = when {
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
        trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring(7)
        else -> trimmed
    }
    return scheme + withoutScheme
}

private fun appendEpgSuffix(current: String, suffix: String): String {
    val trimmed = current.trimEnd()
    return if (trimmed.endsWith(suffix, ignoreCase = true)) trimmed else trimmed + suffix
}
