package com.example.ui.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.FAVORITES_GROUP_KEY
import com.example.parser.M3uParser

@Composable
fun LanguagePickerDialog(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedOptionFocus = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .widthIn(max = 420.dp)
                .testTag("language_dialog"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.language_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.dpadIconFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                LanguageOptionRow(
                    label = stringResource(R.string.language_system_default),
                    isSelected = selectedLanguage == AppLanguage.SYSTEM,
                    textDirection = TextDirection.Content,
                    onClick = { onSelectLanguage(AppLanguage.SYSTEM) },
                    focusRequester = if (selectedLanguage == AppLanguage.SYSTEM) selectedOptionFocus else null,
                    testTag = "language_option_system",
                )

                LanguageOptionRow(
                    label = stringResource(R.string.language_persian),
                    isSelected = selectedLanguage == AppLanguage.PERSIAN,
                    textDirection = TextDirection.Rtl,
                    onClick = { onSelectLanguage(AppLanguage.PERSIAN) },
                    focusRequester = if (selectedLanguage == AppLanguage.PERSIAN) selectedOptionFocus else null,
                    testTag = "language_option_fa",
                )

                LanguageOptionRow(
                    label = stringResource(R.string.language_english),
                    isSelected = selectedLanguage == AppLanguage.ENGLISH,
                    textDirection = TextDirection.Ltr,
                    onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                    focusRequester = if (selectedLanguage == AppLanguage.ENGLISH) selectedOptionFocus else null,
                    testTag = "language_option_en",
                )

                Spacer(modifier = Modifier.height(4.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .dpadFocusRing(shape = RoundedCornerShape(12.dp), borderWidth = 2.dp, scaleOnFocus = 1.02f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { selectedOptionFocus.requestFocus() }
    }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    isSelected: Boolean,
    textDirection: TextDirection,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .dpadFocusRing(
                shape = RoundedCornerShape(14.dp),
                borderWidth = 2.5.dp,
                scaleOnFocus = 1.02f,
                onFocusChange = { isFocused = it },
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected || isFocused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    textDirection = textDirection,
                ),
                color = if (isFocused) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (isSelected) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun displayChannelName(channel: Channel): String {
    val fallbackIndex = channel.fallbackIndex
    return if (fallbackIndex != null) {
        stringResource(R.string.channel_fallback_name_format, fallbackIndex)
    } else {
        channel.name
    }
}

@Composable
fun displayGroupTitle(groupTitle: String): String {
    return when (groupTitle) {
        FAVORITES_GROUP_KEY -> stringResource(R.string.favorites_group)
        M3uParser.DEFAULT_GROUP -> stringResource(R.string.ungrouped_label)
        else -> groupTitle
    }
}
