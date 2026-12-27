package com.nibanus.studytracker.core.database.export

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.mapper.toThemeSpecOrNull
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.database.rollup.RollupRebuilder
import com.nibanus.studytracker.core.model.UuidV7
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local-first Open Data Portability service (`docs/plan/04-analytics-themes.md` §1.7):
 * - RFC 4180 CSV exports (`exportSessionsCsv`, `exportDailySummaryCsv`)
 * - Streaming JSON export (`exportFullJson`)
 * - Transactionally consistent SQLite `VACUUM INTO` backups (`exportSqliteBackup`, `exportMotBackupZip`)
 * - Staged atomic restore (`restoreFromBackupStream`) with SHA-256 verification, `PRAGMA quick_check`,
 *   required-table validation, WAL/SHM cleanup, rollback safety, and zero data loss on corrupt inputs.
 */
@Singleton
class DataPortabilityService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: StudyTrackerDatabase,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val rollupRebuilder: RollupRebuilder,
) {
    private val backupRestoreMutex = Mutex()

    /**
     * Streams all active finalized study sessions as UTF-8 BOM-free RFC 4180 CSV to [outputStream].
     */
    suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            val subjectDao = database.subjectDao()
            val sessionDao = database.studySessionDao()

            val subjectsById = subjectDao.getAllSubjects().associate { it.id to it.toModel() }
            val subTopicsById = subjectDao.getAllSubTopics().associate { it.id to it.toModel() }
            val tagsById = subjectDao.getAllTags().associate { it.id to it.toModel() }
            val tagIdsBySessionId = subjectDao.getAllSessionTags()
                .groupBy({ it.sessionId }, { it.tagId })
            val sessions = sessionDao.getAllActiveSessions().map { it.toModel() }

            DataPortabilityCodec.writeSessionsCsv(
                sessions = sessions,
                subjectsById = subjectsById,
                subTopicsById = subTopicsById,
                tagsById = tagsById,
                tagIdsBySessionId = tagIdsBySessionId,
                outputStream = outputStream,
            )
        }

    /**
     * Streams pivot-ready daily subject rollups (with daily check-in sleep/energy context) as
     * UTF-8 BOM-free RFC 4180 CSV to [outputStream].
     */
    suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            val subjectsById = database.subjectDao().getAllSubjects()
                .associate { it.id to it.toModel() }
            val rollups = database.rollupDao().getAllDailyRollups().map { it.toModel() }
            val checkInsByDay = database.dailyCheckInDao().getAllCheckIns()
                .map { it.toModel() }
                .associateBy { it.studyDayKey }

            DataPortabilityCodec.writeDailySummaryCsv(
                rollups = rollups,
                subjectsById = subjectsById,
                outputStream = outputStream,
                checkInsByDay = checkInsByDay,
            )
        }

    /**
     * Streams all daily sleep/energy check-ins as UTF-8 BOM-free RFC 4180 CSV to [outputStream].
     */
    suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            val checkIns = database.dailyCheckInDao().getAllCheckIns().map { it.toModel() }
            DataPortabilityCodec.writeDailyCheckInsCsv(
                checkIns = checkIns,
                outputStream = outputStream,
            )
        }

    /**
     * Streams a complete [StudyTrackerExportV1] JSON archive directly to [outputStream].
     */
    suspend fun exportFullJson(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            val prefs = userPreferencesRepository.preferences.first()
            val subjectDao = database.subjectDao()
            val sessionDao = database.studySessionDao()

            val subjects = subjectDao.getAllSubjects().map { it.toModel() }
            val subTopics = subjectDao.getAllSubTopics().map { it.toModel() }
            val tags = subjectDao.getAllTags().map { it.toModel() }
            val pausesBySessionId = sessionDao.getAllPauses()
                .map { it.toModel() }
                .groupBy { it.sessionId }
            val tagIdsBySessionId = subjectDao.getAllSessionTags()
                .groupBy({ it.sessionId }, { it.tagId })
            val sessions = sessionDao.getAllActiveSessions().map { entity ->
                val model = entity.toModel()
                ExportSessionV1(
                    session = model,
                    pauses = pausesBySessionId[model.id].orEmpty(),
                    tagIds = tagIdsBySessionId[model.id].orEmpty(),
                )
            }
            val todos = database.todoDao().getAllActiveTodos().map { it.toModel() }
            val dDayGoals = database.dDayGoalDao().getAllActiveGoalsWithSubjects()
                .map { it.toModel() }
            val restDays = database.restDayDao().getAllRestDays().map { it.toModel() }
            val dailyCheckIns = database.dailyCheckInDao().getAllCheckIns().map { it.toModel() }
            val habits = database.habitDao().getAllNonDeletedHabits().map { it.toModel() }
            val habitLogs = database.habitDao().getAllLogs().map { it.toModel() }
            val customThemes = database.themeDao().getAllThemes()
                .filter { !it.isBuiltin }
                .mapNotNull { it.toThemeSpecOrNull() }

            val nowMs = System.currentTimeMillis()
            val exportPayload = StudyTrackerExportV1(
                exportedAtUtcMs = nowMs,
                exportedAtIsoUtc = Instant.ofEpochMilli(nowMs).toString(),
                dayResetMinutes = prefs.dayResetMinutes,
                dailyTotalGoalSec = prefs.dailyTotalGoalSec,
                pauseMergeGraceSec = prefs.pauseMergeGraceSec,
                subjects = subjects,
                subTopics = subTopics,
                tags = tags,
                sessions = sessions,
                todos = todos,
                dDayGoals = dDayGoals,
                restDays = restDays,
                customThemes = customThemes,
                dailyCheckIns = dailyCheckIns,
                habits = habits,
                habitLogs = habitLogs,
            )

            DataPortabilityCodec.writeFullJson(exportPayload, outputStream)
        }

    /**
     * Runs atomic SQLite `VACUUM INTO` into a temporary file in `cacheDir` and streams the
     * compacted single-file `.sqlite` database directly to [outputStream].
     */
    suspend fun exportSqliteBackup(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            backupRestoreMutex.withLock {
                val tempSnapshot = File(
                    context.cacheDir,
                    "mot_sqlite_export_${UuidV7.generate()}.sqlite",
                )
                try {
                    val sessionCount = database.studySessionDao().getAllActiveSessions().size
                    vacuumInto(tempSnapshot)
                    val counting = CountingOutputStream(outputStream)
                    FileInputStream(tempSnapshot).use { input ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            counting.write(buf, 0, read)
                        }
                    }
                    counting.flush()
                    ExportStats(rowCount = sessionCount, bytesWritten = counting.bytesWritten)
                } finally {
                    tempSnapshot.delete()
                }
            }
        }

    /**
     * Runs atomic SQLite `VACUUM INTO` into `cacheDir`, computes `SHA-256`, and writes a verified
     * `.motbackup` ZIP (`manifest.json` + `studytracker.sqlite`) to [outputStream].
     */
    suspend fun exportMotBackupZip(outputStream: OutputStream): ExportStats =
        withContext(Dispatchers.IO) {
            backupRestoreMutex.withLock {
                val tempSnapshot = File(
                    context.cacheDir,
                    "mot_backup_export_${UuidV7.generate()}.sqlite",
                )
                try {
                    val sessionCount = database.studySessionDao().getAllActiveSessions().size
                    val subjectCount = database.subjectDao().countNonDeleted()
                    val customThemeCount = database.themeDao().getAllThemes().count { !it.isBuiltin }

                    vacuumInto(tempSnapshot)
                    val sha256 = DataPortabilityCodec.computeSha256Hex(tempSnapshot)
                    val manifest = BackupManifestV1(
                        sha256 = sha256,
                        sessionCount = sessionCount,
                        subjectCount = subjectCount,
                        customThemeCount = customThemeCount,
                        exportedAtUtcMs = System.currentTimeMillis(),
                    )
                    DataPortabilityCodec.writeMotBackupZip(
                        sqliteSnapshotFile = tempSnapshot,
                        manifest = manifest,
                        outputStream = outputStream,
                    )
                } finally {
                    tempSnapshot.delete()
                }
            }
        }

    /**
     * Performs a staged, integrity-verified atomic restore from either a `.motbackup` ZIP or a raw
     * `.sqlite` stream.
     *
     * Corrupt, checksum-mismatched, or foreign files are rejected BEFORE touching the live database.
     */
    suspend fun restoreFromBackupStream(inputStream: InputStream): RestoreResult =
        withContext(Dispatchers.IO) {
            backupRestoreMutex.withLock {
                val stagingDir = File(context.cacheDir, "mot_restore_${UuidV7.generate()}")
                if (!stagingDir.mkdirs()) {
                    return@withLock RestoreResult.Failure(
                        reason = "Unable to allocate staging directory for restore.",
                        code = RestoreErrorCode.IO_ERROR,
                    )
                }

                try {
                    // 1. Copy incoming SAF stream into private staging file with strict size cap
                    val incomingFile = File(stagingDir, "incoming.backup")
                    val withinLimit = DataPortabilityCodec.copyBoundedToFile(
                        input = inputStream,
                        dest = incomingFile,
                        maxBytes = DataPortabilityCodec.MAX_INCOMING_BACKUP_BYTES,
                    )
                    if (!withinLimit) {
                        return@withLock RestoreResult.Failure(
                            reason = "Backup file exceeds maximum supported size (${DataPortabilityCodec.MAX_INCOMING_BACKUP_BYTES / (1024L * 1024L)} MB).",
                            code = RestoreErrorCode.INVALID_FORMAT,
                        )
                    }

                    // 2. Detect format, extract ZIP safely, check schemaVersion & verify SHA-256
                    val extraction = DataPortabilityCodec.extractAndVerifyBackup(
                        incomingFile = incomingFile,
                        stagingDir = stagingDir,
                    )
                    val ready = when (extraction) {
                        is DataPortabilityCodec.StagedBackupExtraction.Invalid ->
                            return@withLock RestoreResult.Failure(
                                reason = extraction.reason,
                                code = extraction.code,
                            )

                        is DataPortabilityCodec.StagedBackupExtraction.Ready -> extraction
                    }

                    // 3. Validate staged SQLite file read-only (PRAGMA quick_check, user_version, required tables)
                    val validation = validateStagedSqlite(ready.stagedSqliteFile)
                    val counts = when (validation) {
                        is SqliteValidationResult.Invalid ->
                            return@withLock RestoreResult.Failure(
                                reason = validation.reason,
                                code = validation.code,
                            )

                        is SqliteValidationResult.Valid -> validation
                    }

                    // 4. Restore IN-PLACE via ATTACH DATABASE inside a single ACID SQLite transaction
                    //    without closing Room's cached SupportSQLiteConnection pool!
                    val inPlaceFailure = restoreInPlaceFromStagedSqlite(ready.stagedSqliteFile)
                    if (inPlaceFailure != null) {
                        return@withLock inPlaceFailure
                    }

                    // 5. Ensure rollups match current day-reset preference if metadata is missing/stale
                    val prefs = userPreferencesRepository.preferences.first()
                    val meta = database.rollupDao().getRollupMetadata()
                    if (meta == null || meta.dayResetMinutes != prefs.dayResetMinutes) {
                        rollupRebuilder.rebuildAll(
                            dayResetMinutes = prefs.dayResetMinutes,
                            pauseGraceMs = prefs.pauseMergeGraceMs,
                        )
                    }

                    // 6. Trigger reactive Room Flow invalidation across all active screens
                    database.invalidationTracker.refreshVersionsAsync()

                    RestoreResult.Success(
                        sessionCount = counts.sessionCount,
                        subjectCount = counts.subjectCount,
                        sourceFormat = ready.sourceFormat,
                    )
                } catch (e: Exception) {
                    RestoreResult.Failure(
                        reason = "Restore failed: ${e.message ?: "unexpected I/O error"}",
                        code = RestoreErrorCode.IO_ERROR,
                    )
                } finally {
                    stagingDir.deleteRecursively()
                }
            }
        }

    /**
     * Atomically replaces all user table data in the live Room database from [stagedFile] using
     * `ATTACH DATABASE` + `BEGIN IMMEDIATE`..`COMMIT` (or `ROLLBACK` on any failure / FK error).
     *
     * Never closes [StudyTrackerDatabase.openHelper], preserving Room 2.8's `PassthroughConnectionPool`
     * so every subsequent DAO query and reactive `Flow` continues working seamlessly.
     */
    private fun restoreInPlaceFromStagedSqlite(stagedFile: File): RestoreResult.Failure? {
        val liveDb = database.openHelper.writableDatabase
        val escapedPath = stagedFile.absolutePath.replace("'", "''")
        var attached = false

        return try {
            // PRAGMA foreign_keys and ATTACH DATABASE must run outside an active transaction.
            liveDb.execSQL("PRAGMA foreign_keys = OFF;")
            liveDb.execSQL("ATTACH DATABASE '$escapedPath' AS $RESTORE_ATTACH_ALIAS;")
            attached = true

            val mainTableColumns = readSchemaTableColumns(liveDb, schemaName = "main")
            val sourceTableColumns = readSchemaTableColumns(liveDb, schemaName = RESTORE_ATTACH_ALIAS)
            val statements = DataPortabilityCodec.buildInPlaceRestoreStatements(
                mainTableColumns = mainTableColumns,
                sourceTableColumns = sourceTableColumns,
                attachAlias = RESTORE_ATTACH_ALIAS,
            )

            // beginTransactionNonExclusive() executes BEGIN IMMEDIATE on WAL databases while
            // keeping Android SQLiteSession's transaction state 100% synchronized.
            liveDb.beginTransactionNonExclusive()
            try {
                for (sql in statements) {
                    liveDb.execSQL(sql)
                }

                // Validate referential integrity BEFORE committing so broken backups roll back cleanly.
                val hasFkViolation = liveDb.query("PRAGMA main.foreign_key_check;").use { cursor ->
                    cursor.moveToFirst()
                }
                if (hasFkViolation) {
                    return RestoreResult.Failure(
                        reason = "Backup database failed foreign-key integrity verification; live data was not modified.",
                        code = RestoreErrorCode.CORRUPT_DATABASE,
                    )
                }

                liveDb.setTransactionSuccessful()
                null
            } finally {
                liveDb.endTransaction()
            }
        } catch (e: Exception) {
            RestoreResult.Failure(
                reason = "In-place restore transaction failed and was rolled back: ${e.message}",
                code = RestoreErrorCode.IO_ERROR,
            )
        } finally {
            if (attached) {
                runCatching { liveDb.execSQL("DETACH DATABASE $RESTORE_ATTACH_ALIAS;") }
            }
            runCatching { liveDb.execSQL("PRAGMA foreign_keys = ON;") }
        }
    }

    private fun readSchemaTableColumns(
        db: SupportSQLiteDatabase,
        schemaName: String,
    ): LinkedHashMap<String, List<String>> {
        val tableNames = mutableListOf<String>()
        val quotedSchema = DataPortabilityCodec.quoteSqliteIdentifier(schemaName)
        db.query(
            "SELECT name FROM $quotedSchema.sqlite_master WHERE type = 'table' ORDER BY name ASC;",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                if (DataPortabilityCodec.isRestorableUserTable(name)) {
                    tableNames += name
                }
            }
        }

        val result = LinkedHashMap<String, List<String>>(tableNames.size)
        for (tableName in tableNames) {
            val quotedTable = DataPortabilityCodec.quoteSqliteIdentifier(tableName)
            val columns = mutableListOf<String>()
            db.query("PRAGMA $quotedSchema.table_info($quotedTable);").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) {
                        columns += cursor.getString(nameIdx)
                    }
                }
            }
            result[tableName] = columns
        }
        return result
    }

    private fun vacuumInto(destinationFile: File) {
        if (destinationFile.exists()) {
            destinationFile.delete()
        }
        val escapedPath = destinationFile.absolutePath.replace("'", "''")
        database.openHelper.writableDatabase.execSQL("VACUUM INTO '$escapedPath';")
    }

    private sealed interface SqliteValidationResult {
        data class Valid(val sessionCount: Int, val subjectCount: Int) : SqliteValidationResult
        data class Invalid(val reason: String, val code: RestoreErrorCode) : SqliteValidationResult
    }

    private fun validateStagedSqlite(stagedFile: File): SqliteValidationResult {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(
                stagedFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )

            val quickCheckOk = db.rawQuery("PRAGMA quick_check;", null).use { cursor ->
                cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
            }
            if (!quickCheckOk) {
                return SqliteValidationResult.Invalid(
                    reason = "Backup SQLite database failed PRAGMA quick_check.",
                    code = RestoreErrorCode.CORRUPT_DATABASE,
                )
            }

            val userVersion = db.rawQuery("PRAGMA user_version;", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            if (userVersion > BackupManifestV1.CURRENT_DB_SCHEMA_VERSION) {
                return SqliteValidationResult.Invalid(
                    reason = "Backup database schema version $userVersion is newer than supported version ${BackupManifestV1.CURRENT_DB_SCHEMA_VERSION}.",
                    code = RestoreErrorCode.UNSUPPORTED_SCHEMA_VERSION,
                )
            }

            val presentTables = HashSet<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table';",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    presentTables.add(cursor.getString(0))
                }
            }
            val missingTables = DataPortabilityCodec.REQUIRED_SQLITE_TABLES - presentTables
            if (missingTables.isNotEmpty()) {
                return SqliteValidationResult.Invalid(
                    reason = "Database is missing required YAST tables: ${missingTables.sorted().joinToString()}.",
                    code = RestoreErrorCode.MISSING_REQUIRED_TABLES,
                )
            }

            val sessionCount = db.rawQuery(
                "SELECT COUNT(*) FROM study_sessions WHERE deleted_at_ms IS NULL;",
                null,
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

            val subjectCount = db.rawQuery(
                "SELECT COUNT(*) FROM subjects WHERE deleted_at_ms IS NULL;",
                null,
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

            SqliteValidationResult.Valid(
                sessionCount = sessionCount,
                subjectCount = subjectCount,
            )
        } catch (e: Exception) {
            SqliteValidationResult.Invalid(
                reason = "Unable to validate SQLite database: ${e.message}",
                code = RestoreErrorCode.CORRUPT_DATABASE,
            )
        } finally {
            runCatching { db?.close() }
        }
    }

    companion object {
        private const val RESTORE_ATTACH_ALIAS: String = "restore_src"
    }
}
