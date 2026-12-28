package com.example.ui.tv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BackupErrorKind
import com.example.model.BackupPreview
import com.example.model.BackupSection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatBackupTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
    }.getOrDefault("—")
}

internal fun backupErrorMessage(
    context: Context,
    kind: BackupErrorKind,
    rolledBack: Boolean = false,
): String = context.getString(
    when (kind) {
        BackupErrorKind.NO_SECTIONS_SELECTED -> R.string.backup_error_no_sections
        BackupErrorKind.PASSWORD_REQUIRED -> R.string.backup_error_password_required
        BackupErrorKind.PASSWORD_TOO_SHORT -> R.string.backup_error_password_short
        BackupErrorKind.WRONG_PASSWORD -> R.string.backup_error_wrong_password
        BackupErrorKind.INVALID_ZIP -> R.string.backup_error_invalid_zip
        BackupErrorKind.CORRUPTED_MANIFEST -> R.string.backup_error_corrupted_manifest
        BackupErrorKind.CHECKSUM_MISMATCH -> R.string.backup_error_checksum
        BackupErrorKind.UNSUPPORTED_VERSION -> R.string.backup_error_unsupported_version
        BackupErrorKind.SIZE_LIMIT_EXCEEDED -> R.string.backup_error_size_limit
        BackupErrorKind.UNSAFE_ENTRY -> R.string.backup_error_unsafe_entry
        BackupErrorKind.MISSING_SECRETS -> R.string.backup_error_missing_secrets
        BackupErrorKind.NO_SAFETY_BACKUP -> R.string.backup_error_no_safety
        BackupErrorKind.IO_ERROR -> {
            if (rolledBack) R.string.backup_error_io_rolled_back else R.string.backup_error_io
        }
    }
)

@Composable
internal fun PreviewSummaryCard(preview: BackupPreview, createdLabel: String) {
    val manifest = preview.manifest
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.backup_preview_heading),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.backup_preview_created, createdLabel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.backup_preview_app_version, manifest.appVersionName, manifest.appVersionCode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.backup_preview_format_version, manifest.formatVersion),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (manifest.hasEncryptedSecrets) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(
                    if (manifest.hasEncryptedSecrets) R.string.backup_preview_encrypted_yes else R.string.backup_preview_encrypted_no
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (preview.isNewerAppVersion) {
            WarningRow(stringResource(R.string.backup_preview_newer_warning))
        }
        if (!preview.isSameAppId && manifest.appId.isNotBlank()) {
            WarningRow(stringResource(R.string.backup_preview_other_app_warning, manifest.appId))
        }
    }
}

@Composable
internal fun WarningRow(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@Composable
internal fun StatusBanner(message: String, isError: Boolean) {
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = fg,
        )
    }
}

@Composable
internal fun BackupActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bg = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subFg = if (isFocused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subFg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BackupSectionToggleRow(
    section: BackupSection,
    checked: Boolean,
    countLabel: String?,
    onToggle: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bg = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.size(48.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(sectionTitleRes(section)),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = countLabel ?: stringResource(sectionDescRes(section)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BackupSectionSummaryRow(section: BackupSection, itemCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(sectionTitleRes(section)),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.backup_preview_item_count, itemCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun BackupIconButton(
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

private fun sectionTitleRes(section: BackupSection): Int = when (section) {
    BackupSection.PLAYLISTS_CREDENTIALS -> R.string.backup_section_playlists
    BackupSection.FAVORITES_AND_LAYOUTS -> R.string.backup_section_favorites
    BackupSection.EPG_SETTINGS -> R.string.backup_section_epg
    BackupSection.PLAYBACK_SETTINGS -> R.string.backup_section_playback
    BackupSection.APPEARANCE_AND_LANGUAGE -> R.string.backup_section_appearance
    BackupSection.VOD_PROGRESS -> R.string.backup_section_vod
}

private fun sectionDescRes(section: BackupSection): Int = when (section) {
    BackupSection.PLAYLISTS_CREDENTIALS -> R.string.backup_section_playlists_desc
    BackupSection.FAVORITES_AND_LAYOUTS -> R.string.backup_section_favorites_desc
    BackupSection.EPG_SETTINGS -> R.string.backup_section_epg_desc
    BackupSection.PLAYBACK_SETTINGS -> R.string.backup_section_playback_desc
    BackupSection.APPEARANCE_AND_LANGUAGE -> R.string.backup_section_appearance_desc
    BackupSection.VOD_PROGRESS -> R.string.backup_section_vod_desc
}
