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
import com.nibanus.studytracker.core.database.entity.DailyCheckInEntity
import com.nibanus.studytracker.core.database.export.BackupManifestV1
import com.nibanus.studytracker.core.database.export.BackupSourceFormat
import com.nibanus.studytracker.core.database.export.DataPortabilityCodec
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.export.StudyTrackerExportV1
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.StudyDayKey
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
 * Pure-JVM verification of the non-destructive Room `v3 -> v4` schema migration
 * ([DatabaseMigrations.MIGRATION_3_4]), untouched `1.json`/`2.json`/`3.json` baselines, cleanly
 * exported `4.json`, v1..v4 backup restore compatibility, and `DailyCheckIn` bedtime/wake-time
 * mapper round-trips.
 */
class Migration3To4SqlTest {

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
    fun migration3To4_executesExactNonDestructiveSqlStatementsInOrder() {
        val migration = DatabaseMigrations.MIGRATION_3_4
        assertThat(migration.startVersion).isEqualTo(3)
        assertThat(migration.endVersion).isEqualTo(4)
        assertThat(DatabaseMigrations.ALL_MIGRATIONS.toList())
            .containsExactly(
                DatabaseMigrations.MIGRATION_1_2,
                DatabaseMigrations.MIGRATION_2_3,
                DatabaseMigrations.MIGRATION_3_4,
            )
            .inOrder()

        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSqliteDatabase(executedSql)
        migration.migrate(recordingDb)

        assertThat(executedSql).containsExactly(
            "ALTER TABLE daily_checkins ADD COLUMN bedtime_minutes INTEGER DEFAULT NULL",
            "ALTER TABLE daily_checkins ADD COLUMN wake_time_minutes INTEGER DEFAULT NULL",
        ).inOrder()

        // Strictly zero destructive DROP / DELETE / TRUNCATE statements!
        executedSql.forEach { sql ->
            val upper = sql.uppercase(Locale.US)
            assertThat(upper).doesNotContain("DROP TABLE")
            assertThat(upper).doesNotContain("DELETE FROM")
            assertThat(upper).doesNotContain("TRUNCATE")
        }
    }

    @Test
    fun exportedRoomSchemas_v1V2V3UntouchedAndV4MatchesMigration3To4Exactly() {
        val schemaDir = resolveSchemaDir()
        val v1File = File(schemaDir, "1.json")
        val v2File = File(schemaDir, "2.json")
        val v3File = File(schemaDir, "3.json")
        val v4File = File(schemaDir, "4.json")

        assertThat(v1File.exists()).isTrue()
        assertThat(v2File.exists()).isTrue()
        assertThat(v3File.exists()).isTrue()
        assertThat(v4File.exists()).isTrue()

        val v1Root = json.parseToJsonElement(v1File.readText()).jsonObject["database"]!!.jsonObject
        val v2Root = json.parseToJsonElement(v2File.readText()).jsonObject["database"]!!.jsonObject
        val v3Root = json.parseToJsonElement(v3File.readText()).jsonObject["database"]!!.jsonObject
        val v4Root = json.parseToJsonElement(v4File.readText()).jsonObject["database"]!!.jsonObject

        // 1.json, 2.json, and 3.json must remain strictly untouched with their locked identity hashes
        assertThat(v1Root["version"]!!.jsonPrimitive.int).isEqualTo(1)
        assertThat(v1Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("13e6cc625f013fb9876096562d205717")

        assertThat(v2Root["version"]!!.jsonPrimitive.int).isEqualTo(2)
        assertThat(v2Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("f417a6e714f67cabfc7330269be3e959")

        assertThat(v3Root["version"]!!.jsonPrimitive.int).isEqualTo(3)
        assertThat(v3Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("6103af446033004997e173f33d0ec35a")

        val v3Entities = v3Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v3Entities).hasSize(22)

        // 4.json must be v4 with the exact same 22 tables
        assertThat(v4Root["version"]!!.jsonPrimitive.int).isEqualTo(4)
        val v4Entities = v4Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v4Entities).hasSize(22)
        assertThat(v4Entities.keys).isEqualTo(v3Entities.keys)

        // Every single table EXCEPT daily_checkins (all 21 others) must remain 100% identical in v4!
        for ((tableName, v3Entity) in v3Entities) {
            if (tableName == "daily_checkins") continue
            assertThat(v4Entities[tableName]).isEqualTo(v3Entity)
        }

        // daily_checkins must have gained ONLY nullable INTEGER columns bedtime_minutes & wake_time_minutes
        val v3CheckInFields = v3Entities["daily_checkins"]!!.jsonObject["fields"]!!.jsonArray
            .associateBy { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        val v4CheckInEntity = v4Entities["daily_checkins"]!!.jsonObject
        val v4CheckInFields = v4CheckInEntity["fields"]!!.jsonArray
            .associateBy { it.jsonObject["columnName"]!!.jsonPrimitive.content }

        assertThat(v4CheckInFields.keys - v3CheckInFields.keys)
            .containsExactly("bedtime_minutes", "wake_time_minutes")
        assertThat(v3CheckInFields.keys - v4CheckInFields.keys).isEmpty()

        for ((colName, v3Field) in v3CheckInFields) {
            assertThat(v4CheckInFields[colName]).isEqualTo(v3Field)
        }

        for (newCol in listOf("bedtime_minutes", "wake_time_minutes")) {
            val fieldObj = v4CheckInFields[newCol]!!.jsonObject
            assertThat(fieldObj["affinity"]!!.jsonPrimitive.content).isEqualTo("INTEGER")
            assertThat(fieldObj["notNull"]?.jsonPrimitive?.booleanOrNull).isNull()
            assertThat(fieldObj["defaultValue"]?.jsonPrimitive?.content).isNull()
        }

        assertThat(
            v4CheckInEntity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("study_day_key")
        assertThat(v4CheckInEntity["indices"]?.jsonArray.orEmpty()).isEmpty()
        assertThat(v4CheckInEntity["foreignKeys"]?.jsonArray.orEmpty()).isEmpty()
    }

    @Test
    fun backupRestore_acceptsV1ThroughV4Archives_rejectsV5_andCopiesIntersectingCheckInColumns() {
        assertThat(BackupManifestV1.CURRENT_DB_SCHEMA_VERSION).isEqualTo(4)
        assertThat(StudyTrackerExportV1.CURRENT_SCHEMA_VERSION).isEqualTo(4)

        val fakeSqlite = tempFolder.newFile("snapshot_v4.sqlite")
        val dbBytes = DataPortabilityCodec.SQLITE_MAGIC_HEADER + "dummy-sqlite-v4".toByteArray()
        fakeSqlite.writeBytes(dbBytes)
        val sha256 = DataPortabilityCodec.computeSha256Hex(fakeSqlite)

        // v1, v2, v3, and v4 manifests must ALL extract cleanly
        for (version in listOf(1, 2, 3, 4)) {
            val zipFile = tempFolder.newFile("backup_v$version.motbackup")
            val manifest = BackupManifestV1(
                schemaVersion = version,
                sha256 = sha256,
                sessionCount = 15,
                subjectCount = 4,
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

        // v5 must be rejected cleanly with UNSUPPORTED_SCHEMA_VERSION
        val v5Zip = tempFolder.newFile("backup_v5.motbackup")
        FileOutputStream(v5Zip).use { out ->
            DataPortabilityCodec.writeMotBackupZip(
                fakeSqlite,
                BackupManifestV1(
                    schemaVersion = 5,
                    sha256 = sha256,
                    sessionCount = 1,
                    subjectCount = 1,
                    exportedAtUtcMs = 1_798_282_800_000L,
                ),
                out,
            )
        }
        val stageV5 = tempFolder.newFolder("stage_v5")
        val v5Res = DataPortabilityCodec.extractAndVerifyBackup(v5Zip, stageV5)
        assertThat(v5Res).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((v5Res as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.UNSUPPORTED_SCHEMA_VERSION)

        // In-place restore from v3 backup into v4 live DB copies intersecting daily_checkins columns cleanly
        val v4MainSchema = linkedMapOf(
            "daily_checkins" to listOf(
                "study_day_key",
                "energy_level",
                "sleep_hours_tenths",
                "note",
                "updated_at_ms",
                "bedtime_minutes",
                "wake_time_minutes",
            ),
        )
        val v3SourceSchema = linkedMapOf(
            "daily_checkins" to listOf(
                "study_day_key",
                "energy_level",
                "sleep_hours_tenths",
                "note",
                "updated_at_ms",
            ),
        )
        val v3IntoV4Statements = DataPortabilityCodec.buildInPlaceRestoreStatements(
            mainTableColumns = v4MainSchema,
            sourceTableColumns = v3SourceSchema,
        )
        assertThat(v3IntoV4Statements).containsExactly(
            "DELETE FROM main.\"daily_checkins\";",
            "INSERT INTO main.\"daily_checkins\" (\"study_day_key\", \"energy_level\", \"sleep_hours_tenths\", \"note\", \"updated_at_ms\") SELECT \"study_day_key\", \"energy_level\", \"sleep_hours_tenths\", \"note\", \"updated_at_ms\" FROM \"restore_src\".\"daily_checkins\";",
        ).inOrder()
    }

    @Test
    fun v4DailyCheckInMapper_roundTripsAndClampsBedtimeAndWakeTimeMinutes() {
        val checkIn = DailyCheckIn(
            studyDayKey = StudyDayKey(20261226),
            energyLevel = 4,
            sleepHoursTenths = null,
            note = "  Slept soundly  ",
            updatedAtUtcMs = 1_798_282_800_000L,
            bedtimeMinutes = 23 * 60 + 30,
            wakeTimeMinutes = 7 * 60 + 45,
        )
        val entity = checkIn.toEntity()
        assertThat(entity.bedtimeMinutes).isEqualTo(1410)
        assertThat(entity.wakeTimeMinutes).isEqualTo(465)

        val restored = entity.toModel()
        assertThat(restored).isEqualTo(checkIn.copy(note = "Slept soundly"))
        assertThat(restored.effectiveSleepHoursTenths).isEqualTo(83)

        // Null bedtime/wake times remain null
        val nullTimes = DailyCheckIn(
            studyDayKey = StudyDayKey(20261227),
            energyLevel = 3,
            sleepHoursTenths = 70,
            updatedAtUtcMs = 1_798_369_200_000L,
        )
        assertThat(nullTimes.toEntity().toModel()).isEqualTo(nullTimes)

        // Out-of-bounds clock minutes clamp cleanly to 0..1439 in both directions
        val outOfBoundsModel = checkIn.copy(bedtimeMinutes = -42, wakeTimeMinutes = 1800)
        val clampedEntity = outOfBoundsModel.toEntity()
        assertThat(clampedEntity.bedtimeMinutes).isEqualTo(DailyCheckIn.MIN_CLOCK_MINUTE)
        assertThat(clampedEntity.wakeTimeMinutes).isEqualTo(DailyCheckIn.MAX_CLOCK_MINUTE)

        val rawOutOfBoundsEntity = DailyCheckInEntity(
            studyDayKey = 20261228,
            updatedAtMs = 100L,
            bedtimeMinutes = 2000,
            wakeTimeMinutes = -5,
        )
        val clampedModel = rawOutOfBoundsEntity.toModel()
        assertThat(clampedModel.bedtimeMinutes).isEqualTo(DailyCheckIn.MAX_CLOCK_MINUTE)
        assertThat(clampedModel.wakeTimeMinutes).isEqualTo(DailyCheckIn.MIN_CLOCK_MINUTE)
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
        override var version: Int = 3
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
