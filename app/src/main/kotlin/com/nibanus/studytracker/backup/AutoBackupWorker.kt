package com.nibanus.studytracker.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nibanus.studytracker.core.database.export.DataPortabilityService
import com.nibanus.studytracker.data.StudyTrackerRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Hilt singleton entry point bridging WorkManager's [AutoBackupWorker] to [DataPortabilityService]
 * and [StudyTrackerRepository] without requiring custom WorkManager initialization.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoBackupEntryPoint {
    fun dataPortabilityService(): DataPortabilityService
    fun repository(): StudyTrackerRepository
}

/**
 * Periodic WorkManager worker that writes a verified `.motbackup` ZIP archive directly into the
 * user's chosen Android SAF folder via native [DocumentsContract], rotates surplus
 * `yast-auto-*.motbackup` archives beyond [BackupRotationPlanner.DEFAULT_MAX_RETAINED] (7), and
 * records [com.nibanus.studytracker.core.model.UserPreferences.lastAutoBackupUtcMs].
 *
 * Uses zero storage permissions and zero internet permissions; fails cleanly without crashing if
 * folder permissions were revoked by the user or OS.
 */
class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                AutoBackupEntryPoint::class.java,
            )
        }.getOrNull() ?: return@withContext Result.failure()

        val repository = entryPoint.repository()
        val dataPortabilityService = entryPoint.dataPortabilityService()

        val prefs = runCatching { repository.preferences.first() }
            .getOrNull() ?: return@withContext Result.retry()

        val treeUriString = prefs.autoBackupTreeUri?.takeIf { it.isNotBlank() }
        if (treeUriString == null || prefs.autoBackupFrequencyDays <= 0) {
            return@withContext Result.success()
        }

        val treeUri = runCatching { Uri.parse(treeUriString) }
            .getOrNull() ?: return@withContext Result.failure()

        val contentResolver = applicationContext.contentResolver
        if (!hasPersistedWritePermission(contentResolver, treeUri)) {
            return@withContext Result.failure()
        }

        val treeDocumentId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .getOrNull() ?: return@withContext Result.failure()

        val parentDocUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
        }.getOrNull() ?: return@withContext Result.failure()

        val nowUtcMs = System.currentTimeMillis()
        val filename = BackupRotationPlanner.formatAutoBackupFilename(nowUtcMs)

        val createdDocUri = try {
            DocumentsContract.createDocument(
                contentResolver,
                parentDocUri,
                BACKUP_MIME_TYPE,
                filename,
            )
        } catch (_: SecurityException) {
            return@withContext Result.failure()
        } catch (_: IllegalArgumentException) {
            return@withContext Result.failure()
        } catch (_: Exception) {
            return@withContext if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        } ?: return@withContext Result.failure()

        val writeSucceeded = try {
            val outputStream = contentResolver.openOutputStream(createdDocUri, "w")
            if (outputStream == null) {
                false
            } else {
                outputStream.use { out ->
                    dataPortabilityService.exportMotBackupZip(out)
                }
                true
            }
        } catch (_: SecurityException) {
            runCatching { DocumentsContract.deleteDocument(contentResolver, createdDocUri) }
            return@withContext Result.failure()
        } catch (_: Exception) {
            runCatching { DocumentsContract.deleteDocument(contentResolver, createdDocUri) }
            return@withContext if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }

        if (!writeSucceeded) {
            runCatching { DocumentsContract.deleteDocument(contentResolver, createdDocUri) }
            return@withContext Result.failure()
        }

        // Best-effort rotation of surplus managed yast-auto-*.motbackup archives beyond newest 7.
        runCatching {
            rotateOldAutoBackups(
                contentResolver = contentResolver,
                treeUri = treeUri,
                treeDocumentId = treeDocumentId,
                protectedDocUri = createdDocUri,
            )
        }

        runCatching { repository.setLastAutoBackupUtcMs(nowUtcMs) }
        Result.success()
    }

    private fun hasPersistedWritePermission(
        contentResolver: ContentResolver,
        treeUri: Uri,
    ): Boolean = runCatching {
        contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == treeUri && permission.isWritePermission
        }
    }.getOrDefault(false)

    private fun rotateOldAutoBackups(
        contentResolver: ContentResolver,
        treeUri: Uri,
        treeDocumentId: String,
        protectedDocUri: Uri,
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val entries = mutableListOf<BackupDocumentEntry>()
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0 && !cursor.isNull(idIdx)) {
                    cursor.getString(idIdx)
                } else {
                    continue
                }
                val displayName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    cursor.getString(nameIdx)
                } else {
                    continue
                }
                val lastModified = if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                    cursor.getLong(modIdx)
                } else {
                    0L
                }
                entries += BackupDocumentEntry(
                    documentId = docId,
                    displayName = displayName,
                    lastModifiedMs = lastModified,
                )
            }
        }

        val protectedDocId = runCatching { DocumentsContract.getDocumentId(protectedDocUri) }.getOrNull()
        val plan = BackupRotationPlanner.planRotation(
            entries = entries,
            maxRetained = BackupRotationPlanner.DEFAULT_MAX_RETAINED,
        )

        for (surplus in plan.toDelete) {
            if (protectedDocId != null && surplus.documentId == protectedDocId) continue
            val surplusUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, surplus.documentId)
            runCatching { DocumentsContract.deleteDocument(contentResolver, surplusUri) }
        }
    }

    companion object {
        const val BACKUP_MIME_TYPE: String = "application/zip"
        private const val MAX_RETRY_ATTEMPTS: Int = 3
    }
}
