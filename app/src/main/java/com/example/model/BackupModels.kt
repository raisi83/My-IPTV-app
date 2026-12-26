package com.example.model

/**
 * Backup sections mapped strictly to the real persistent stores present in My IPTV.
 */
enum class BackupSection(
    val id: String,
    val containsSecrets: Boolean,
) {
    PLAYLISTS_CREDENTIALS("playlists_credentials", containsSecrets = true),
    FAVORITES_AND_LAYOUTS("favorites_layouts", containsSecrets = false),
    EPG_SETTINGS("epg_settings", containsSecrets = true),
    PLAYBACK_SETTINGS("playback_settings", containsSecrets = false),
    APPEARANCE_AND_LANGUAGE("appearance_language", containsSecrets = false),
    VOD_PROGRESS("vod_progress", containsSecrets = false);

    companion object {
        fun fromId(id: String): BackupSection? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Unencrypted metadata stored in manifest.json. Never contains URLs, usernames, or passwords.
 */
data class BackupManifest(
    val formatVersion: Int,
    val appId: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val createdAtMs: Long,
    val hasEncryptedSecrets: Boolean,
    val sectionItemCounts: Map<BackupSection, Int>,
    val entryChecksums: Map<String, String>,
)

data class BackupPreview(
    val manifest: BackupManifest,
    val isCompatibleFormat: Boolean,
    val isSameAppId: Boolean,
    val isNewerAppVersion: Boolean,
)

enum class BackupErrorKind {
    NO_SECTIONS_SELECTED,
    PASSWORD_REQUIRED,
    PASSWORD_TOO_SHORT,
    WRONG_PASSWORD,
    INVALID_ZIP,
    CORRUPTED_MANIFEST,
    CHECKSUM_MISMATCH,
    UNSUPPORTED_VERSION,
    SIZE_LIMIT_EXCEEDED,
    UNSAFE_ENTRY,
    MISSING_SECRETS,
    NO_SAFETY_BACKUP,
    IO_ERROR,
}

sealed interface BackupCreateResult {
    data class Success(
        val sectionCounts: Map<BackupSection, Int>,
        val hasEncryptedSecrets: Boolean,
        val createdAtMs: Long,
    ) : BackupCreateResult

    data class Failure(val kind: BackupErrorKind) : BackupCreateResult
}

sealed interface BackupInspectResult {
    data class Success(val preview: BackupPreview) : BackupInspectResult
    data class Failure(val kind: BackupErrorKind) : BackupInspectResult
}

sealed interface BackupRestoreResult {
    data class Success(
        val restoredSections: Set<BackupSection>,
        val languageChanged: Boolean,
        val safetyBackupCreated: Boolean,
    ) : BackupRestoreResult

    data class Failure(
        val kind: BackupErrorKind,
        val rolledBack: Boolean = false,
    ) : BackupRestoreResult
}
