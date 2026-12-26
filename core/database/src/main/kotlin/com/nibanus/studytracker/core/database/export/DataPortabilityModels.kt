package com.nibanus.studytracker.core.database.export

/** Re-exported serializable open-data models from `:core:model`. */
typealias StudyTrackerExportV1 = com.nibanus.studytracker.core.model.export.StudyTrackerExportV1
typealias ExportSessionV1 = com.nibanus.studytracker.core.model.export.ExportSessionV1
typealias BackupManifestV1 = com.nibanus.studytracker.core.model.export.BackupManifestV1

/**
 * Summary statistics returned after a successful export write.
 */
data class ExportStats(
    val rowCount: Int,
    val bytesWritten: Long,
)

/**
 * Detected binary container format of an incoming backup stream.
 */
enum class BackupSourceFormat {
    MOTBACKUP_ZIP,
    RAW_SQLITE,
}

/**
 * Categorized failure reason for staged backup validation & restore.
 */
enum class RestoreErrorCode {
    INVALID_FORMAT,
    CHECKSUM_MISMATCH,
    CORRUPT_DATABASE,
    MISSING_REQUIRED_TABLES,
    UNSUPPORTED_SCHEMA_VERSION,
    IO_ERROR,
}

/**
 * Outcome of [DataPortabilityService.restoreFromBackupStream].
 */
sealed interface RestoreResult {
    data class Success(
        val sessionCount: Int,
        val subjectCount: Int,
        val sourceFormat: BackupSourceFormat,
    ) : RestoreResult

    data class Failure(
        val reason: String,
        val code: RestoreErrorCode,
    ) : RestoreResult
}
