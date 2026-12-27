package com.nibanus.studytracker.core.database

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import android.util.Pair as AndroidPair
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.export.BackupManifestV1
import com.nibanus.studytracker.core.database.export.BackupSourceFormat
import com.nibanus.studytracker.core.database.export.DataPortabilityCodec
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitLog
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure-JVM verification of the non-destructive Room `v2 -> v3` schema migration
 * ([DatabaseMigrations.MIGRATION_2_3]), untouched `1.json` & `2.json` baselines, cleanly exported
 * `3.json`, v1/v2/v3 backup restore compatibility, and Habit / HabitLog mapper round-trips.
 */
class Migration2To3SqlTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    private fun resolveSchemaDir(): File {
        val candidates = listOf(
            File("schemas/com.nibanus.studytracker.core.database.StudyTrackerDatabase"),
            File("core/database/schemas/com.nibanus.studytracker.core.database.StudyTrackerDatabase"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate Room schemas directory from cwd=${File(".").absolutePath}")
    }

    @Test
    fun migration2To3_executesExactNonDestructiveSqlStatementsInOrder() {
        val migration = DatabaseMigrations.MIGRATION_2_3
        assertThat(migration.startVersion).isEqualTo(2)
        assertThat(migration.endVersion).isEqualTo(3)
        assertThat(DatabaseMigrations.ALL_MIGRATIONS.toList())
            .containsAtLeast(DatabaseMigrations.MIGRATION_1_2, DatabaseMigrations.MIGRATION_2_3)
            .inOrder()

        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSqliteDatabase(executedSql)
        migration.migrate(recordingDb)

        assertThat(executedSql).hasSize(3)

        val habitsSql = executedSql[0].replace(Regex("\\s+"), " ").trim()
        assertThat(habitsSql).contains("CREATE TABLE IF NOT EXISTS habits")
        assertThat(habitsSql).contains("id TEXT NOT NULL PRIMARY KEY")
        assertThat(habitsSql).contains("title TEXT NOT NULL")
        assertThat(habitsSql).contains("color_slot_index INTEGER NOT NULL DEFAULT 0")
        assertThat(habitsSql).contains("icon_key TEXT NOT NULL DEFAULT 'CHECK'")
        assertThat(habitsSql).contains("target_days_per_week INTEGER NOT NULL DEFAULT 7")
        assertThat(habitsSql).contains("schedule_mask INTEGER NOT NULL DEFAULT 127")
        assertThat(habitsSql).contains("daily_target_count INTEGER NOT NULL DEFAULT 1")
        assertThat(habitsSql).contains("is_archived INTEGER NOT NULL DEFAULT 0")
        assertThat(habitsSql).contains("sort_order INTEGER NOT NULL DEFAULT 0")
        assertThat(habitsSql).contains("created_at_ms INTEGER NOT NULL")
        assertThat(habitsSql).contains("updated_at_ms INTEGER NOT NULL")
        assertThat(habitsSql).contains("deleted_at_ms INTEGER")

        val habitLogsSql = executedSql[1].replace(Regex("\\s+"), " ").trim()
        assertThat(habitLogsSql).contains("CREATE TABLE IF NOT EXISTS habit_logs")
        assertThat(habitLogsSql).contains("habit_id TEXT NOT NULL")
        assertThat(habitLogsSql).contains("study_day_key INTEGER NOT NULL")
        assertThat(habitLogsSql).contains("completed_count INTEGER NOT NULL DEFAULT 1")
        assertThat(habitLogsSql).contains("note TEXT")
        assertThat(habitLogsSql).contains("updated_at_ms INTEGER NOT NULL")
        assertThat(habitLogsSql).contains("PRIMARY KEY(habit_id, study_day_key)")

        val indexSql = executedSql[2].replace(Regex("\\s+"), " ").trim()
        assertThat(indexSql)
            .isEqualTo("CREATE INDEX IF NOT EXISTS index_habit_logs_day ON habit_logs(study_day_key)")

        // Strictly zero destructive DROP / DELETE / TRUNCATE statements!
        executedSql.forEach { sql ->
            val upper = sql.uppercase(Locale.US)
            assertThat(upper).doesNotContain("DROP TABLE")
            assertThat(upper).doesNotContain("DELETE FROM")
            assertThat(upper).doesNotContain("TRUNCATE")
        }
    }

    @Test
    fun exportedRoomSchemas_v1AndV2UntouchedAndV3MatchesMigration2To3Exactly() {
        val schemaDir = resolveSchemaDir()
        val v1File = File(schemaDir, "1.json")
        val v2File = File(schemaDir, "2.json")
        val v3File = File(schemaDir, "3.json")

        assertThat(v1File.exists()).isTrue()
        assertThat(v2File.exists()).isTrue()
        assertThat(v3File.exists()).isTrue()

        val v1Root = json.parseToJsonElement(v1File.readText()).jsonObject["database"]!!.jsonObject
        val v2Root = json.parseToJsonElement(v2File.readText()).jsonObject["database"]!!.jsonObject
        val v3Root = json.parseToJsonElement(v3File.readText()).jsonObject["database"]!!.jsonObject

        // 1.json and 2.json must remain strictly untouched with their locked identity hashes
        assertThat(v1Root["version"]!!.jsonPrimitive.int).isEqualTo(1)
        assertThat(v1Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("13e6cc625f013fb9876096562d205717")

        assertThat(v2Root["version"]!!.jsonPrimitive.int).isEqualTo(2)
        assertThat(v2Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("f417a6e714f67cabfc7330269be3e959")

        val v2Entities = v2Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v2Entities).hasSize(20)

        // 3.json must be v3 with exactly 22 tables (+habits, +habit_logs)
        assertThat(v3Root["version"]!!.jsonPrimitive.int).isEqualTo(3)
        val v3Entities = v3Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v3Entities).hasSize(22)
        assertThat(v3Entities.keys - v2Entities.keys).containsExactly("habits", "habit_logs")

        // Every single v2 table (all 20) must remain 100% identical in v3!
        for ((tableName, v2Entity) in v2Entities) {
            assertThat(v3Entities[tableName]).isEqualTo(v2Entity)
        }

        // Verify habits table columns, defaults, and primary key match MIGRATION_2_3 verbatim
        val habitsEntity = v3Entities["habits"]!!.jsonObject
        val habitCols = habitsEntity["fields"]!!.jsonArray.associate { elem ->
            val obj = elem.jsonObject
            obj["columnName"]!!.jsonPrimitive.content to Triple(
                obj["affinity"]!!.jsonPrimitive.content,
                obj["notNull"]?.jsonPrimitive?.booleanOrNull == true,
                obj["defaultValue"]?.jsonPrimitive?.content,
            )
        }
        assertThat(habitCols).containsExactly(
            "id", Triple("TEXT", true, null),
            "title", Triple("TEXT", true, null),
            "color_slot_index", Triple("INTEGER", true, "0"),
            "icon_key", Triple("TEXT", true, "'CHECK'"),
            "target_days_per_week", Triple("INTEGER", true, "7"),
            "schedule_mask", Triple("INTEGER", true, "127"),
            "daily_target_count", Triple("INTEGER", true, "1"),
            "is_archived", Triple("INTEGER", true, "0"),
            "sort_order", Triple("INTEGER", true, "0"),
            "created_at_ms", Triple("INTEGER", true, null),
            "updated_at_ms", Triple("INTEGER", true, null),
            "deleted_at_ms", Triple("INTEGER", false, null),
        )
        assertThat(
            habitsEntity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("id")
        assertThat(habitsEntity["indices"]?.jsonArray.orEmpty()).isEmpty()
        assertThat(habitsEntity["foreignKeys"]?.jsonArray.orEmpty()).isEmpty()

        // Verify habit_logs table columns, composite PK, and index_habit_logs_day match MIGRATION_2_3 verbatim
        val habitLogsEntity = v3Entities["habit_logs"]!!.jsonObject
        val habitLogCols = habitLogsEntity["fields"]!!.jsonArray.associate { elem ->
            val obj = elem.jsonObject
            obj["columnName"]!!.jsonPrimitive.content to Triple(
                obj["affinity"]!!.jsonPrimitive.content,
                obj["notNull"]?.jsonPrimitive?.booleanOrNull == true,
                obj["defaultValue"]?.jsonPrimitive?.content,
            )
        }
        assertThat(habitLogCols).containsExactly(
            "habit_id", Triple("TEXT", true, null),
            "study_day_key", Triple("INTEGER", true, null),
            "completed_count", Triple("INTEGER", true, "1"),
            "note", Triple("TEXT", false, null),
            "updated_at_ms", Triple("INTEGER", true, null),
        )
        assertThat(
            habitLogsEntity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("habit_id", "study_day_key").inOrder()

        val logIndices = habitLogsEntity["indices"]!!.jsonArray
        assertThat(logIndices).hasSize(1)
        val dayIndex = logIndices[0].jsonObject
        assertThat(dayIndex["name"]!!.jsonPrimitive.content).isEqualTo("index_habit_logs_day")
        assertThat(
            dayIndex["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content },
        ).containsExactly("study_day_key")
        assertThat(habitLogsEntity["foreignKeys"]?.jsonArray.orEmpty()).isEmpty()
    }

    @Test
    fun backupRestore_acceptsV1V2AndV3Archives_rejectsV4_andHandlesMissingHabitTables() {
        assertThat(BackupManifestV1.CURRENT_DB_SCHEMA_VERSION).isAtLeast(3)

        val fakeSqlite = tempFolder.newFile("snapshot_v3.sqlite")
        val dbBytes = DataPortabilityCodec.SQLITE_MAGIC_HEADER + "dummy-sqlite-v3".toByteArray()
        fakeSqlite.writeBytes(dbBytes)
        val sha256 = DataPortabilityCodec.computeSha256Hex(fakeSqlite)

        // v1, v2, and v3 manifests must ALL extract cleanly
        for (version in listOf(1, 2, 3)) {
            val zipFile = tempFolder.newFile("backup_v$version.motbackup")
            val manifest = BackupManifestV1(
                schemaVersion = version,
                sha256 = sha256,
                sessionCount = 12,
                subjectCount = 3,
                exportedAtUtcMs = 1_798_282_800_000L,
            )
            FileOutputStream(zipFile).use { out ->
                DataPortabilityCodec.writeMotBackupZip(fakeSqlite, manifest, out)
            }
            val stageDir = tempFolder.newFolder("stage_v$version")
            val res = DataPortabilityCodec.extractAndVerifyBackup(zipFile, stageDir)
            assertThat(res).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Ready::class.java)
            val ready = res as DataPortabilityCodec.StagedBackupExtraction.Ready
            assertThat(ready.sourceFormat).isEqualTo(BackupSourceFormat.MOTBACKUP_ZIP)
            assertThat(ready.manifest?.schemaVersion).isEqualTo(version)
        }

        // v4 must be rejected cleanly with UNSUPPORTED_SCHEMA_VERSION
        val v4Zip = tempFolder.newFile("backup_v4.motbackup")
        FileOutputStream(v4Zip).use { out ->
            DataPortabilityCodec.writeMotBackupZip(
                fakeSqlite,
                BackupManifestV1(
                    schemaVersion = 4,
                    sha256 = sha256,
                    sessionCount = 1,
                    subjectCount = 1,
                    exportedAtUtcMs = 1_798_282_800_000L,
                ),
                out,
            )
        }
        val stageV4 = tempFolder.newFolder("stage_v4")
        val v4Res = DataPortabilityCodec.extractAndVerifyBackup(
            incomingFile = v4Zip,
            stagingDir = stageV4,
            maxSupportedSchemaVersion = 3,
        )
        assertThat(v4Res).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((v4Res as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.UNSUPPORTED_SCHEMA_VERSION)

        // In-place restore from v2 backup into v3 live DB clears habits & habit_logs cleanly
        val v3MainSchema = linkedMapOf(
            "subjects" to listOf("id", "name"),
            "habits" to listOf("id", "title", "icon_key"),
            "habit_logs" to listOf("habit_id", "study_day_key", "completed_count"),
        )
        val v2SourceSchema = linkedMapOf(
            "subjects" to listOf("id", "name"),
        )
        val v2IntoV3Statements = DataPortabilityCodec.buildInPlaceRestoreStatements(
            mainTableColumns = v3MainSchema,
            sourceTableColumns = v2SourceSchema,
        )
        assertThat(v2IntoV3Statements).containsExactly(
            "DELETE FROM main.\"subjects\";",
            "INSERT INTO main.\"subjects\" (\"id\", \"name\") SELECT \"id\", \"name\" FROM \"restore_src\".\"subjects\";",
            "DELETE FROM main.\"habits\";",
            "DELETE FROM main.\"habit_logs\";",
        ).inOrder()
    }

    @Test
    fun v3HabitMappers_roundTripHabitAndHabitLogCleanly() {
        val habit = Habit(
            id = "hab_1",
            title = "  Morning Walk  ",
            colorSlotIndex = 3,
            icon = HabitIcon.WALK,
            targetDaysPerWeek = 5,
            scheduleMask = RecurrenceMask.WEEKDAYS,
            dailyTargetCount = 2,
            isArchived = false,
            sortOrder = 4,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 2_000L,
        )
        val entity = habit.toEntity()
        assertThat(entity.iconKey).isEqualTo("WALK")
        assertThat(entity.title).isEqualTo("Morning Walk")
        assertThat(entity.toModel()).isEqualTo(habit.copy(title = "Morning Walk"))

        val log = HabitLog(
            habitId = "hab_1",
            studyDayKey = StudyDayKey(20261226),
            completedCount = 2,
            note = "  Brisk 20m walk  ",
            updatedAtUtcMs = 3_000L,
        )
        val restoredLog = log.toEntity().toModel()
        assertThat(restoredLog).isEqualTo(log.copy(note = "Brisk 20m walk"))
    }

    private class RecordingSupportSqliteDatabase(
        private val statements: MutableList<String>,
    ) : SupportSQLiteDatabase {
        override fun execSQL(sql: String) {
            statements += sql
        }

        override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
            statements += sql
        }

        override fun close() = Unit
        override var version: Int = 2
        override val maximumSize: Long = 0L
        override var pageSize: Long = 4096L
        override val isReadOnly: Boolean = false
        override val isOpen: Boolean = true
        override val path: String = ":memory:"
        override val isWriteAheadLoggingEnabled: Boolean = false
        override val attachedDbs: List<AndroidPair<String, String>> = emptyList()
        override val isDatabaseIntegrityOk: Boolean = true
        override fun compileStatement(sql: String): SupportSQLiteStatement = throw UnsupportedOperationException()
        override fun beginTransaction() = Unit
        override fun beginTransactionNonExclusive() = Unit
        override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) = Unit
        override fun beginTransactionWithListenerNonExclusive(transactionListener: SQLiteTransactionListener) = Unit
        override fun endTransaction() = Unit
        override fun setTransactionSuccessful() = Unit
        override fun inTransaction(): Boolean = false
        override val isDbLockedByCurrentThread: Boolean = false
        override fun yieldIfContendedSafely(): Boolean = false
        override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long): Boolean = false
        override fun setMaximumSize(numBytes: Long): Long = numBytes
        override fun query(query: String): Cursor = throw UnsupportedOperationException()
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
            throw UnsupportedOperationException()
        override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long = 0L
        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override fun update(table: String, conflictAlgorithm: Int, values: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override fun needUpgrade(newVersion: Int): Boolean = false
        override fun setLocale(locale: Locale) = Unit
        override fun setMaxSqlCacheSize(cacheSize: Int) = Unit
        override fun setForeignKeyConstraintsEnabled(enabled: Boolean) = Unit
        override fun enableWriteAheadLogging(): Boolean = false
        override fun disableWriteAheadLogging() = Unit
    }
}
