package com.example.ui.tv

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.storage.BackupCrypto
import com.example.util.AppLogger
import kotlinx.coroutines.CancellationException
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
                    statusMessage = backupErrorMessage(context, result.kind)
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
                    statusMessage = backupErrorMessage(context, result.kind)
                    isErrorStatus = true
                }
            }
        }
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(step, isBusy) {
        if (!isBusy) {
            delay(60L)
            runCatching { firstFocus.requestFocus() }
        }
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
                            BackupDialogStep.MENU -> BackupMenuStep(
                                hasSafetyBackup = hasSafetyBackup,
                                safetyBackupTimeMs = safetyBackupTimeMs,
                                firstFocus = firstFocus,
                                onCreateClick = {
                                    statusMessage = null
                                    isErrorStatus = false
                                    createSections = BackupSection.entries.toSet()
                                    clearSensitiveFields()
                                    step = BackupDialogStep.CREATE
                                },
                                onRestoreClick = {
                                    statusMessage = null
                                    isErrorStatus = false
                                    pickPurpose = PickPurpose.RESTORE
                                    openDocumentLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                },
                                onInspectClick = {
                                    statusMessage = null
                                    isErrorStatus = false
                                    pickPurpose = PickPurpose.INSPECT_DETAILS
                                    openDocumentLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                },
                                onSafetyRestoreClick = {
                                    statusMessage = null
                                    isErrorStatus = false
                                    step = BackupDialogStep.CONFIRM_SAFETY_RESTORE
                                },
                            )

                            BackupDialogStep.CREATE -> BackupCreateStep(
                                createSections = createSections,
                                password = password,
                                confirmPassword = confirmPassword,
                                firstFocus = firstFocus,
                                onToggleSection = { section, checked ->
                                    createSections = if (checked) createSections - section else createSections + section
                                },
                                onPasswordChange = { password = it },
                                onConfirmPasswordChange = { confirmPassword = it },
                                onBack = ::navigateBackOneStep,
                                onSaveClick = { needsPassword ->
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
                            )

                            BackupDialogStep.PREVIEW_DETAILS -> activePreview?.let { preview ->
                                BackupPreviewDetailsStep(
                                    preview = preview,
                                    firstFocus = firstFocus,
                                    onBack = ::navigateBackOneStep,
                                )
                            }

                            BackupDialogStep.PREVIEW_RESTORE -> activePreview?.let { preview ->
                                BackupPreviewRestoreStep(
                                    preview = preview,
                                    restoreSections = restoreSections,
                                    password = password,
                                    firstFocus = firstFocus,
                                    onToggleSection = { section, checked ->
                                        restoreSections = if (checked) restoreSections - section else restoreSections + section
                                    },
                                    onPasswordChange = { password = it },
                                    onBack = ::navigateBackOneStep,
                                    onConfirmRestore = { needsPassword ->
                                        val uri = selectedOpenUri ?: return@BackupPreviewRestoreStep
                                        if (restoreSections.isEmpty()) {
                                            statusMessage = context.getString(R.string.backup_error_no_sections)
                                            isErrorStatus = true
                                            return@BackupPreviewRestoreStep
                                        }
                                        if (needsPassword && password.isEmpty()) {
                                            statusMessage = context.getString(R.string.backup_error_password_required)
                                            isErrorStatus = true
                                            return@BackupPreviewRestoreStep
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
                                                    statusMessage = backupErrorMessage(context, result.kind, result.rolledBack)
                                                    isErrorStatus = true
                                                }
                                            }
                                        }
                                    },
                                )
                            }

                            BackupDialogStep.CONFIRM_SAFETY_RESTORE -> BackupSafetyRestoreStep(
                                safetyBackupTimeMs = safetyBackupTimeMs,
                                firstFocus = firstFocus,
                                onBack = ::navigateBackOneStep,
                                onConfirm = {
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
                                                statusMessage = backupErrorMessage(context, result.kind, result.rolledBack)
                                                isErrorStatus = true
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
