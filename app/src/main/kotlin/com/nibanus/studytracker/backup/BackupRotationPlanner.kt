package com.nibanus.studytracker.backup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Lightweight descriptor of a document inside the user's chosen Android SAF backup folder.
 */
data class BackupDocumentEntry(
    val documentId: String,
    val displayName: String,
    val lastModifiedMs: Long,
)

/**
 * Deterministic retention result returned by [BackupRotationPlanner.planRotation].
 */
data class BackupRotationPlan(
    val kept: List<BackupDocumentEntry>,
    val toDelete: List<BackupDocumentEntry>,
)

/**
 * Pure-JVM filename formatter and retention planner for YAST automatic local `.motbackup` archives.
 *
 * Strictly filters to YAST auto-backup filenames (`yast-auto-*.motbackup`) so manual backups and
 * unrelated user documents inside the selected SAF folder are never touched or deleted.
 */
object BackupRotationPlanner {
    const val DEFAULT_MAX_RETAINED: Int = 7
    const val AUTO_BACKUP_PREFIX: String = "yast-auto-"
    const val AUTO_BACKUP_SUFFIX: String = ".motbackup"
    private const val SAF_APPENDED_ZIP_SUFFIX: String = ".motbackup.zip"

    private val FILENAME_TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)

    /**
     * Returns `true` strictly for managed YAST auto-backup archives (`yast-auto-*.motbackup`,
     * also tolerating `.motbackup.zip` if an Android SAF provider appends `.zip` for MIME
     * `"application/zip"`).
     */
    fun isManagedAutoBackupName(displayName: String): Boolean {
        val trimmed = displayName.trim()
        if (!trimmed.startsWith(AUTO_BACKUP_PREFIX, ignoreCase = false)) return false
        val suffix = when {
            trimmed.endsWith(AUTO_BACKUP_SUFFIX, ignoreCase = false) -> AUTO_BACKUP_SUFFIX
            trimmed.endsWith(SAF_APPENDED_ZIP_SUFFIX, ignoreCase = false) -> SAF_APPENDED_ZIP_SUFFIX
            else -> return false
        }
        return trimmed.length > AUTO_BACKUP_PREFIX.length + suffix.length
    }

    /**
     * Formats the canonical filename `yast-auto-YYYYMMDD-HHMM.motbackup` for [utcMs] in [zoneId].
     */
    fun formatAutoBackupFilename(
        utcMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val stamp = Instant.ofEpochMilli(utcMs)
            .atZone(zoneId)
            .format(FILENAME_TIMESTAMP_FORMATTER)
        return "$AUTO_BACKUP_PREFIX$stamp$AUTO_BACKUP_SUFFIX"
    }

    /**
     * Filters [entries] to managed `yast-auto-*.motbackup` archives, sorts newest-first
     * (`lastModifiedMs` descending, then `displayName` descending, then `documentId` descending),
     * keeps up to [maxRetained] newest archives, and returns surplus entries for deletion.
     */
    fun planRotation(
        entries: List<BackupDocumentEntry>,
        maxRetained: Int = DEFAULT_MAX_RETAINED,
    ): BackupRotationPlan {
        val safeMax = maxRetained.coerceAtLeast(1)
        val managedSorted = entries
            .filter { isManagedAutoBackupName(it.displayName) }
            .sortedWith(
                compareByDescending<BackupDocumentEntry> { it.lastModifiedMs }
                    .thenByDescending { it.displayName }
                    .thenByDescending { it.documentId },
            )

        return BackupRotationPlan(
            kept = managedSorted.take(safeMax),
            toDelete = managedSorted.drop(safeMax),
        )
    }
}
