package com.example.ui.tv

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.BackupCreateResult
import com.example.model.BackupErrorKind
import com.example.model.BackupInspectResult
import com.example.model.BackupPreview
import com.example.model.BackupRestoreResult
import com.example.model.BackupSection
import com.example.storage.AppBackupManager
import com.example.util.AppLogger
import kotlinx.coroutines.CancellationException
import com.example.storage.BackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BackupDialogStep {
    MENU,
    CREATE,
    PREVIEW_DETAILS,
    PREVIEW_RESTORE,
    CONFIRM_SAFETY_RESTORE,
}

private enum class PickPurpose {
    INSPECT_DETAILS,
    RESTORE,
}

/**
 * TV remote (D-pad) and phone friendly Backup & Restore dialog backed by AppBackupManager and SAF.
 * Never displays plaintext URLs, usernames, or passwords.
 */
@Composable
fun BackupRestoreDialog(
    onRestoreCompleted: (restoredSections: Set<BackupSection>, languageChanged: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { AppBackupManager(context) }

    var step by remember { mutableStateOf(BackupDialogStep.MENU) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }

    var createSections by remember { mutableStateOf(BackupSection.entries.toSet()) }
    var restoreSections by remember { mutableStateOf<Set<BackupSection>>(emptySet()) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var pickPurpose by remember { mutableStateOf(PickPurpose.RESTORE) }
    var selectedOpenUri by remember { mutableStateOf<Uri?>(null) }
    var activePreview by remember { mutableStateOf<BackupPreview?>(null) }

    var hasSafetyBackup by remember { mutableStateOf(manager.hasSafetyBackup()) }
    var safetyBackupTimeMs by remember { mutableStateOf(manager.getSafetyBackupTimeMs()) }

    fun clearSensitiveFields() {
        password = ""
        confirmPassword = ""
    }

    fun navigateBackOneStep() {
        if (isBusy) return
        statusMessage = null
        isErrorStatus = false
        clearSensitiveFields()
        if (step == BackupDialogStep.MENU) {
            onDismiss()
        } else {
            activePreview = null
            selectedOpenUri = null
            step = BackupDialogStep.MENU
        }
    }

    BackHandler(enabled = true) { navigateBackOneStep() }
    DisposableEffect(Unit) {
        onDispose { clearSensitiveFields() }
    }

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
        }.getOrDefault("—")
    }

    fun errorMessage(kind: BackupErrorKind, rolledBack: Boolean = false): String = context.getString(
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

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isBusy = true
        statusMessage = null
        isErrorStatus = false
        val sectionsSnapshot = createSections
        val pwChars = password.toCharArray()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: return@withContext BackupCreateResult.Failure(BackupErrorKind.IO_ERROR)
                    out.use { stream ->
                        manager.createBackup(
                            outputStream = stream,
                            password = if (sectionsSnapshot.any { it.containsSecrets }) pwChars else null,
                            selectedSections = sectionsSnapshot,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.e("BackupRestoreDialog", "Failed to create backup document", e)
                    BackupCreateResult.Failure(BackupErrorKind.IO_ERROR)
                } finally {
                    pwChars.fill('\u0000')
                }
            }
            isBusy = false
            clearSensitiveFields()
            when (result) {
                is BackupCreateResult.Success -> {
                    statusMessage = context.getString(R.string.backup_success_created)
                    isErrorStatus = false
                    step = BackupDialogStep.MENU
                }
                is BackupCreateResult.Failure -> {
                    statusMessage = errorMessage(result.kind)
                    isErrorStatus = true
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isBusy = true
        statusMessage = null
        isErrorStatus = false
        clearSensitiveFields()
        val purpose = pickPurpose
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: return@withContext BackupInspectResult.Failure(BackupErrorKind.IO_ERROR)
                    input.use { stream -> manager.inspectBackup(stream) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w("BackupRestoreDialog", "Failed to open backup document for inspection", e)
                    BackupInspectResult.Failure(BackupErrorKind.IO_ERROR)
                }
            }
            isBusy = false
            when (result) {
                is BackupInspectResult.Success -> {
                    selectedOpenUri = uri
                    activePreview = result.preview
                    restoreSections = result.preview.manifest.sectionItemCounts.keys
                    step = if (purpose == PickPurpose.INSPECT_DETAILS) {
                        BackupDialogStep.PREVIEW_DETAILS
                    } else {
                        BackupDialogStep.PREVIEW_RESTORE
                    }
                }
                is BackupInspectResult.Failure -> {
                    statusMessage = errorMessage(result.kind)
                    isErrorStatus = true
                }
            }
        }
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(step) {
        delay(60L)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .widthIn(min = 320.dp, max = 640.dp)
                .imePadding()
                .testTag("backup_restore_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (step != BackupDialogStep.MENU) {
                        BackupIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.backup_back_button),
                            onClick = ::navigateBackOneStep,
                            testTag = "backup_back_button",
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = stringResource(
                            when (step) {
                                BackupDialogStep.MENU -> R.string.backup_restore_title
                                BackupDialogStep.CREATE -> R.string.backup_create_title
                                BackupDialogStep.PREVIEW_DETAILS -> R.string.backup_details_title
                                BackupDialogStep.PREVIEW_RESTORE -> R.string.backup_restore_action_title
                                BackupDialogStep.CONFIRM_SAFETY_RESTORE -> R.string.backup_safety_restore_title
                            }
                        ),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    BackupIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.dismiss),
                        onClick = { if (!isBusy) onDismiss() },
                        testTag = "backup_close_button",
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                // Status banner
                statusMessage?.let { msg ->
                    StatusBanner(message = msg, isError = isErrorStatus)
                }

                if (isBusy) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.backup_working),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (step) {
                            BackupDialogStep.MENU -> {
                                BackupActionRow(
                                    icon = Icons.Rounded.Save,
                                    title = stringResource(R.string.backup_create_title),
                                    subtitle = stringResource(R.string.backup_create_desc),
                                    onClick = {
                                        statusMessage = null
                                        isErrorStatus = false
                                        createSections = BackupSection.entries.toSet()
                                        clearSensitiveFields()
                                        step = BackupDialogStep.CREATE
                                    },
                                    modifier = Modifier.focusRequester(firstFocus),
                                    testTag = "backup_action_create",
                                )
                                BackupActionRow(
                                    icon = Icons.Rounded.Restore,
                                    title = stringResource(R.string.backup_restore_action_title),
                                    subtitle = stringResource(R.string.backup_restore_action_desc),
                                    onClick = {
                                        statusMessage = null
                                        isErrorStatus = false
                                        pickPurpose = PickPurpose.RESTORE
                                        openDocumentLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                    },
                                    testTag = "backup_action_restore",
                                )
                                BackupActionRow(
                                    icon = Icons.Rounded.Info,
                                    title = stringResource(R.string.backup_details_title),
                                    subtitle = stringResource(R.string.backup_details_desc),
                                    onClick = {
                                        statusMessage = null
                                        isErrorStatus = false
                                        pickPurpose = PickPurpose.INSPECT_DETAILS
                                        openDocumentLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                    },
                                    testTag = "backup_action_details",
                                )
                                if (hasSafetyBackup) {
                                    val timeLabel = formatTimestamp(safetyBackupTimeMs ?: 0L)
                                    BackupActionRow(
                                        icon = Icons.Rounded.History,
                                        title = stringResource(R.string.backup_safety_restore_title),
                                        subtitle = stringResource(R.string.backup_safety_restore_desc, timeLabel),
                                        onClick = {
                                            statusMessage = null
                                            isErrorStatus = false
                                            step = BackupDialogStep.CONFIRM_SAFETY_RESTORE
                                        },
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

                            BackupDialogStep.CREATE -> {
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
                                        onToggle = {
                                            createSections = if (checked) createSections - section else createSections + section
                                        },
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
                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = { Text(stringResource(R.string.backup_password_label)) },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("backup_create_password_input"),
                                    )
                                    OutlinedTextField(
                                        value = confirmPassword,
                                        onValueChange = { confirmPassword = it },
                                        label = { Text(stringResource(R.string.backup_password_confirm_label)) },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("backup_create_confirm_password_input"),
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                                ) {
                                    OutlinedButton(
                                        onClick = ::navigateBackOneStep,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("backup_create_cancel"),
                                    ) {
                                        Text(stringResource(R.string.backup_back_button))
                                    }
                                    Button(
                                        onClick = {
                                            when {
                                                createSections.isEmpty() -> {
                                                    statusMessage = context.getString(R.string.backup_error_no_sections)
                                                    isErrorStatus = true
                                                }
                                                needsPassword && password.isEmpty() -> {
                                                    statusMessage = context.getString(R.string.backup_error_password_required)
                                                    isErrorStatus = true
                                                }
                                                needsPassword && password.length < BackupCrypto.MIN_PASSWORD_LENGTH -> {
                                                    statusMessage = context.getString(R.string.backup_error_password_short)
                                                    isErrorStatus = true
                                                }
                                                needsPassword && password != confirmPassword -> {
                                                    statusMessage = context.getString(R.string.backup_error_password_mismatch)
                                                    isErrorStatus = true
                                                }
                                                else -> {
                                                    statusMessage = null
                                                    isErrorStatus = false
                                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                                    createDocumentLauncher.launch("my_iptv_backup_$stamp.zip")
                                                }
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("backup_create_save_button"),
                                    ) {
                                        Text(stringResource(R.string.backup_save_button))
                                    }
                                }
                            }

                            BackupDialogStep.PREVIEW_DETAILS -> {
                                activePreview?.let { preview ->
                                    PreviewSummaryCard(preview = preview, createdLabel = formatTimestamp(preview.manifest.createdAtMs))
                                    preview.manifest.sectionItemCounts.forEach { (section, count) ->
                                        BackupSectionSummaryRow(section = section, itemCount = count)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        Button(
                                            onClick = ::navigateBackOneStep,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .focusRequester(firstFocus)
                                                .testTag("backup_details_done_button"),
                                        ) {
                                            Text(stringResource(R.string.backup_back_button))
                                        }
                                    }
                                }
                            }

                            BackupDialogStep.PREVIEW_RESTORE -> {
                                activePreview?.let { preview ->
                                    PreviewSummaryCard(preview = preview, createdLabel = formatTimestamp(preview.manifest.createdAtMs))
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
                                            onToggle = {
                                                restoreSections = if (checked) restoreSections - section else restoreSections + section
                                            },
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
                                        OutlinedTextField(
                                            value = password,
                                            onValueChange = { password = it },
                                            label = { Text(stringResource(R.string.backup_password_label)) },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("backup_restore_password_input"),
                                        )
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
                                            onClick = ::navigateBackOneStep,
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_restore_cancel"),
                                        ) {
                                            Text(stringResource(R.string.backup_back_button))
                                        }
                                        Button(
                                            onClick = {
                                                val uri = selectedOpenUri ?: return@Button
                                                if (restoreSections.isEmpty()) {
                                                    statusMessage = context.getString(R.string.backup_error_no_sections)
                                                    isErrorStatus = true
                                                    return@Button
                                                }
                                                if (needsPassword && password.isEmpty()) {
                                                    statusMessage = context.getString(R.string.backup_error_password_required)
                                                    isErrorStatus = true
                                                    return@Button
                                                }
                                                isBusy = true
                                                statusMessage = null
                                                isErrorStatus = false
                                                val chosen = restoreSections
                                                val pwChars = password.toCharArray()
                                                scope.launch {
                                                    val result = withContext(Dispatchers.IO) {
                                                        try {
                                                            val input = context.contentResolver.openInputStream(uri)
                                                                ?: return@withContext BackupRestoreResult.Failure(BackupErrorKind.IO_ERROR)
                                                            input.use { stream ->
                                                                manager.restoreBackup(
                                                                    inputStream = stream,
                                                                    password = if (needsPassword) pwChars else null,
                                                                    selectedSections = chosen,
                                                                )
                                                            }
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            AppLogger.e("BackupRestoreDialog", "Failed to open backup document for restore", e)
                                                            BackupRestoreResult.Failure(BackupErrorKind.IO_ERROR)
                                                        } finally {
                                                            pwChars.fill('\u0000')
                                                        }
                                                    }
                                                    isBusy = false
                                                    hasSafetyBackup = manager.hasSafetyBackup()
                                                    safetyBackupTimeMs = manager.getSafetyBackupTimeMs()
                                                    when (result) {
                                                        is BackupRestoreResult.Success -> {
                                                            clearSensitiveFields()
                                                            statusMessage = context.getString(
                                                                if (result.safetyBackupCreated) {
                                                                    R.string.backup_success_restored
                                                                } else {
                                                                    R.string.backup_success_restored_no_safety
                                                                },
                                                                result.restoredSections.size,
                                                            )
                                                            isErrorStatus = false
                                                            activePreview = null
                                                            selectedOpenUri = null
                                                            step = BackupDialogStep.MENU
                                                            onRestoreCompleted(result.restoredSections, result.languageChanged)
                                                        }
                                                        is BackupRestoreResult.Failure -> {
                                                            statusMessage = errorMessage(result.kind, result.rolledBack)
                                                            isErrorStatus = true
                                                        }
                                                    }
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("backup_restore_confirm_button"),
                                        ) {
                                            Text(stringResource(R.string.backup_restore_button))
                                        }
                                    }
                                }
                            }

                            BackupDialogStep.CONFIRM_SAFETY_RESTORE -> {
                                val timeLabel = formatTimestamp(safetyBackupTimeMs ?: 0L)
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
                                        onClick = ::navigateBackOneStep,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("backup_safety_cancel"),
                                    ) {
                                        Text(stringResource(R.string.backup_back_button))
                                    }
                                    Button(
                                        onClick = {
                                            isBusy = true
                                            statusMessage = null
                                            isErrorStatus = false
                                            scope.launch {
                                                val result = manager.restoreLastSafetyBackup()
                                                isBusy = false
                                                when (result) {
                                                    is BackupRestoreResult.Success -> {
                                                        statusMessage = context.getString(R.string.backup_success_safety_restored)
                                                        isErrorStatus = false
                                                        step = BackupDialogStep.MENU
                                                        onRestoreCompleted(result.restoredSections, result.languageChanged)
                                                    }
                                                    is BackupRestoreResult.Failure -> {
                                                        statusMessage = errorMessage(result.kind, result.rolledBack)
                                                        isErrorStatus = true
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .focusRequester(firstFocus)
                                            .testTag("backup_safety_confirm_button"),
                                    ) {
                                        Text(stringResource(R.string.backup_safety_restore_title))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSummaryCard(preview: BackupPreview, createdLabel: String) {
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
private fun WarningRow(text: String) {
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
private fun StatusBanner(message: String, isError: Boolean) {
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
private fun BackupActionRow(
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
private fun BackupSectionToggleRow(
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
private fun BackupSectionSummaryRow(section: BackupSection, itemCount: Int) {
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
private fun BackupIconButton(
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
