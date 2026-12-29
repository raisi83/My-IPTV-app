package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BackupPreview
import com.example.model.BackupSection
import com.example.ui.common.OkToTypeContainer

@Composable
internal fun BackupMenuStep(
    hasSafetyBackup: Boolean,
    safetyBackupTimeMs: Long?,
    firstFocus: FocusRequester,
    onCreateClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onInspectClick: () -> Unit,
    onSafetyRestoreClick: () -> Unit,
) {
    BackupActionRow(
        icon = Icons.Rounded.Save,
        title = stringResource(R.string.backup_create_title),
        subtitle = stringResource(R.string.backup_create_desc),
        onClick = onCreateClick,
        modifier = Modifier.focusRequester(firstFocus),
        testTag = "backup_action_create",
    )
    BackupActionRow(
        icon = Icons.Rounded.Restore,
        title = stringResource(R.string.backup_restore_action_title),
        subtitle = stringResource(R.string.backup_restore_action_desc),
        onClick = onRestoreClick,
        testTag = "backup_action_restore",
    )
    BackupActionRow(
        icon = Icons.Rounded.Info,
        title = stringResource(R.string.backup_details_title),
        subtitle = stringResource(R.string.backup_details_desc),
        onClick = onInspectClick,
        testTag = "backup_action_details",
    )
    if (hasSafetyBackup) {
        val timeLabel = formatBackupTimestamp(safetyBackupTimeMs ?: 0L)
        BackupActionRow(
            icon = Icons.Rounded.History,
            title = stringResource(R.string.backup_safety_restore_title),
            subtitle = stringResource(R.string.backup_safety_restore_desc, timeLabel),
            onClick = onSafetyRestoreClick,
            testTag = "backup_action_safety_restore",
        )
    }
    Text(
        text = stringResource(R.string.backup_security_note),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
    )
}

@Composable
internal fun BackupCreateStep(
    createSections: Set<BackupSection>,
    password: String,
    confirmPassword: String,
    firstFocus: FocusRequester,
    onToggleSection: (BackupSection, Boolean) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onBack: () -> Unit,
    onSaveClick: (needsPassword: Boolean) -> Unit,
) {
    Text(
        text = stringResource(R.string.backup_sections_label),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
    )
    BackupSection.entries.forEachIndexed { idx, section ->
        val checked = section in createSections
        BackupSectionToggleRow(
            section = section,
            checked = checked,
            countLabel = null,
            onToggle = { onToggleSection(section, checked) },
            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
            testTag = "backup_create_section_${section.id}",
        )
    }

    val needsPassword = createSections.any { it.containsSecrets }
    if (needsPassword) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.backup_password_hint_create),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OkToTypeContainer(isEmpty = password.isEmpty()) { okToTypeModifier, interactionSource ->
            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text(stringResource(R.string.backup_password_label)) },
                singleLine = true,
                interactionSource = interactionSource,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(okToTypeModifier)
                    .testTag("backup_create_password_input"),
            )
        }
        OkToTypeContainer(isEmpty = confirmPassword.isEmpty()) { okToTypeModifier, interactionSource ->
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = onConfirmPasswordChange,
                label = { Text(stringResource(R.string.backup_password_confirm_label)) },
                singleLine = true,
                interactionSource = interactionSource,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(okToTypeModifier)
                    .testTag("backup_create_confirm_password_input"),
            )
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_create_cancel"),
        ) {
            Text(stringResource(R.string.backup_back_button))
        }
        Button(
            onClick = { onSaveClick(needsPassword) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_create_save_button"),
        ) {
            Text(stringResource(R.string.backup_save_button))
        }
    }
}

@Composable
internal fun BackupPreviewDetailsStep(
    preview: BackupPreview,
    firstFocus: FocusRequester,
    onBack: () -> Unit,
) {
    PreviewSummaryCard(
        preview = preview,
        createdLabel = formatBackupTimestamp(preview.manifest.createdAtMs),
    )
    preview.manifest.sectionItemCounts.forEach { (section, count) ->
        BackupSectionSummaryRow(section = section, itemCount = count)
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Button(
            onClick = onBack,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .focusRequester(firstFocus)
                .testTag("backup_details_done_button"),
        ) {
            Text(stringResource(R.string.backup_back_button))
        }
    }
}

@Composable
internal fun BackupPreviewRestoreStep(
    preview: BackupPreview,
    restoreSections: Set<BackupSection>,
    password: String,
    firstFocus: FocusRequester,
    onToggleSection: (BackupSection, Boolean) -> Unit,
    onPasswordChange: (String) -> Unit,
    onBack: () -> Unit,
    onConfirmRestore: (needsPassword: Boolean) -> Unit,
) {
    PreviewSummaryCard(
        preview = preview,
        createdLabel = formatBackupTimestamp(preview.manifest.createdAtMs),
    )
    Text(
        text = stringResource(R.string.backup_sections_label),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
    )
    val available = preview.manifest.sectionItemCounts.entries.toList()
    available.forEachIndexed { idx, (section, count) ->
        val checked = section in restoreSections
        BackupSectionToggleRow(
            section = section,
            checked = checked,
            countLabel = stringResource(R.string.backup_preview_item_count, count),
            onToggle = { onToggleSection(section, checked) },
            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
            testTag = "backup_restore_section_${section.id}",
        )
    }
    val needsPassword = preview.manifest.hasEncryptedSecrets &&
        restoreSections.any { it.containsSecrets }
    if (needsPassword) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.backup_password_hint_restore),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OkToTypeContainer(isEmpty = password.isEmpty()) { okToTypeModifier, interactionSource ->
            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text(stringResource(R.string.backup_password_label)) },
                singleLine = true,
                interactionSource = interactionSource,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(okToTypeModifier)
                    .testTag("backup_restore_password_input"),
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.backup_confirm_safety_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_restore_cancel"),
        ) {
            Text(stringResource(R.string.backup_back_button))
        }
        Button(
            onClick = { onConfirmRestore(needsPassword) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_restore_confirm_button"),
        ) {
            Text(stringResource(R.string.backup_restore_button))
        }
    }
}

@Composable
internal fun BackupSafetyRestoreStep(
    safetyBackupTimeMs: Long?,
    firstFocus: FocusRequester,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
) {
    val timeLabel = formatBackupTimestamp(safetyBackupTimeMs ?: 0L)
    Text(
        text = stringResource(R.string.backup_safety_confirm_message, timeLabel),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_safety_cancel"),
        ) {
            Text(stringResource(R.string.backup_back_button))
        }
        Button(
            onClick = onConfirm,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .focusRequester(firstFocus)
                .testTag("backup_safety_confirm_button"),
        ) {
            Text(stringResource(R.string.backup_safety_restore_title))
        }
    }
}
