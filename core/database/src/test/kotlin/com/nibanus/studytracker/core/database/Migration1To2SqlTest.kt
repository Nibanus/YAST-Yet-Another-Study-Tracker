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
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.model.CustomSound
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerMode
import java.io.File
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * Pure-JVM verification of the non-destructive Room `v1 -> v2` schema migration
 * ([DatabaseMigrations.MIGRATION_1_2]), exported Room schema artifacts (`1.json` untouched &
 * `2.json` exported cleanly), and v2 entity/domain mapper round-trips.
 */
class Migration1To2SqlTest {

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
    fun migration1To2_executesExactNonDestructiveSqlStatementsInOrder() {
        val migration = DatabaseMigrations.MIGRATION_1_2
        assertThat(migration.startVersion).isEqualTo(1)
        assertThat(migration.endVersion).isEqualTo(2)
        assertThat(DatabaseMigrations.ALL_MIGRATIONS.toList()).contains(migration)

        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSqliteDatabase(executedSql)
        migration.migrate(recordingDb)

        assertThat(executedSql).hasSize(3)
        assertThat(executedSql[0].trim())
            .isEqualTo("ALTER TABLE study_sessions ADD COLUMN focus_feel INTEGER DEFAULT NULL")

        val checkInsSql = executedSql[1].replace(Regex("\\s+"), " ").trim()
        assertThat(checkInsSql).contains("CREATE TABLE IF NOT EXISTS daily_checkins")
        assertThat(checkInsSql).contains("study_day_key INTEGER NOT NULL PRIMARY KEY")
        assertThat(checkInsSql).contains("energy_level INTEGER")
        assertThat(checkInsSql).contains("sleep_hours_tenths INTEGER")
        assertThat(checkInsSql).contains("note TEXT")
        assertThat(checkInsSql).contains("updated_at_ms INTEGER NOT NULL")

        val customSoundsSql = executedSql[2].replace(Regex("\\s+"), " ").trim()
        assertThat(customSoundsSql).contains("CREATE TABLE IF NOT EXISTS custom_sounds")
        assertThat(customSoundsSql).contains("id TEXT NOT NULL PRIMARY KEY")
        assertThat(customSoundsSql).contains("title TEXT NOT NULL")
        assertThat(customSoundsSql).contains("file_path TEXT NOT NULL")
        assertThat(customSoundsSql).contains("duration_ms INTEGER NOT NULL")
        assertThat(customSoundsSql).contains("created_at_ms INTEGER NOT NULL")

        // Verify zero destructive DROP/DELETE statements exist in migration!
        executedSql.forEach { sql ->
            val upper = sql.uppercase(Locale.US)
            assertThat(upper).doesNotContain("DROP TABLE")
            assertThat(upper).doesNotContain("DELETE FROM")
            assertThat(upper).doesNotContain("TRUNCATE")
        }
    }

    @Test
    fun exportedRoomSchemas_v1UntouchedAndV2MatchesMigration1To2Exactly() {
        val schemaDir = resolveSchemaDir()
        val v1File = File(schemaDir, "1.json")
        val v2File = File(schemaDir, "2.json")

        assertThat(v1File.exists()).isTrue()
        assertThat(v2File.exists()).isTrue()

        val v1Root = json.parseToJsonElement(v1File.readText()).jsonObject["database"]!!.jsonObject
        val v2Root = json.parseToJsonElement(v2File.readText()).jsonObject["database"]!!.jsonObject

        // 1.json must remain strictly untouched v1 baseline (18 tables, locked identityHash)
        assertThat(v1Root["version"]!!.jsonPrimitive.int).isEqualTo(1)
        assertThat(v1Root["identityHash"]!!.jsonPrimitive.content)
            .isEqualTo("13e6cc625f013fb9876096562d205717")
        val v1Entities = v1Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v1Entities).hasSize(18)

        // 2.json must be v2 with exactly 20 tables (+daily_checkins, +custom_sounds)
        assertThat(v2Root["version"]!!.jsonPrimitive.int).isEqualTo(2)
        val v2Entities = v2Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }
        assertThat(v2Entities).hasSize(20)
        assertThat(v2Entities.keys - v1Entities.keys)
            .containsExactly("daily_checkins", "custom_sounds")

        // Every untouched v1 table (all 17 except study_sessions) must remain 100% identical in v2!
        for ((tableName, v1Entity) in v1Entities) {
            if (tableName == "study_sessions") continue
            assertThat(v2Entities[tableName]).isEqualTo(v1Entity)
        }

        // study_sessions must have gained ONLY nullable INTEGER column `focus_feel`
        val v1SessionFields = v1Entities["study_sessions"]!!.jsonObject["fields"]!!.jsonArray
            .associateBy { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        val v2SessionFields = v2Entities["study_sessions"]!!.jsonObject["fields"]!!.jsonArray
            .associateBy { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(v2SessionFields.keys - v1SessionFields.keys).containsExactly("focus_feel")
        val focusFeelField = v2SessionFields["focus_feel"]!!.jsonObject
        assertThat(focusFeelField["affinity"]!!.jsonPrimitive.content).isEqualTo("INTEGER")
        assertThat(focusFeelField["notNull"]?.jsonPrimitive?.booleanOrNull).isNull()

        // daily_checkins schema matches MIGRATION_1_2 exactly
        val checkInsEntity = v2Entities["daily_checkins"]!!.jsonObject
        val checkInCols = checkInsEntity["fields"]!!.jsonArray
            .associate {
                val obj = it.jsonObject
                obj["columnName"]!!.jsonPrimitive.content to Pair(
                    obj["affinity"]!!.jsonPrimitive.content,
                    obj["notNull"]?.jsonPrimitive?.booleanOrNull == true,
                )
            }
        assertThat(checkInCols).containsExactly(
            "study_day_key", Pair("INTEGER", true),
            "energy_level", Pair("INTEGER", false),
            "sleep_hours_tenths", Pair("INTEGER", false),
            "note", Pair("TEXT", false),
            "updated_at_ms", Pair("INTEGER", true),
        )
        assertThat(
            checkInsEntity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("study_day_key")

        // custom_sounds schema matches MIGRATION_1_2 exactly
        val soundsEntity = v2Entities["custom_sounds"]!!.jsonObject
        val soundCols = soundsEntity["fields"]!!.jsonArray
            .associate {
                val obj = it.jsonObject
                obj["columnName"]!!.jsonPrimitive.content to Pair(
                    obj["affinity"]!!.jsonPrimitive.content,
                    obj["notNull"]?.jsonPrimitive?.booleanOrNull == true,
                )
            }
        assertThat(soundCols).containsExactly(
            "id", Pair("TEXT", true),
            "title", Pair("TEXT", true),
            "file_path", Pair("TEXT", true),
            "duration_ms", Pair("INTEGER", true),
            "created_at_ms", Pair("INTEGER", true),
        )
        assertThat(
            soundsEntity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("id")
    }

    @Test
    fun v2EntityMappers_roundTripFocusFeelDailyCheckInAndCustomSound() {
        val checkIn = DailyCheckIn(
            studyDayKey = StudyDayKey(20261226),
            energyLevel = 4,
            sleepHoursTenths = 75,
            note = "  Focused morning  ",
            updatedAtUtcMs = 1_798_282_800_000L,
        )
        val restoredCheckIn = checkIn.toEntity().toModel()
        assertThat(restoredCheckIn.studyDayKey).isEqualTo(StudyDayKey(20261226))
        assertThat(restoredCheckIn.energyLevel).isEqualTo(4)
        assertThat(restoredCheckIn.sleepHoursTenths).isEqualTo(75)
        assertThat(restoredCheckIn.sleepHours).isWithin(1e-6).of(7.5)
        assertThat(restoredCheckIn.note).isEqualTo("Focused morning")

        val sound = CustomSound(
            id = "snd_1",
            title = "  Rain on Tin Roof ",
            filePath = "/data/user/0/custom_sounds/rain.ogg",
            durationMs = 24_000L,
            createdAtUtcMs = 1_798_282_800_000L,
        )
        val restoredSound = sound.toEntity().toModel()
        assertThat(restoredSound).isEqualTo(sound.copy(title = "Rain on Tin Roof"))

        for (feel in listOf(FocusFeel.DEEP, FocusFeel.STEADY, FocusFeel.SCATTERED, null)) {
            val session = StudySession(
                id = "sess_${feel?.name ?: "none"}",
                subjectId = "subj_1",
                timerMode = TimerMode.FLOWMODORO,
                startUtcMs = 10_000L,
                endUtcMs = 70_000L,
                activeDurationMs = 60_000L,
                longestUninterruptedMs = 60_000L,
                studyDayKey = StudyDayKey(20261226),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                createdAtMs = 70_000L,
                updatedAtMs = 70_000L,
                focusFeel = feel,
            )
            val entity = session.toEntity()
            assertThat(entity.focusFeel).isEqualTo(feel?.code)
            assertThat(entity.toModel()).isEqualTo(session)
        }
    }

    /**
     * Minimal pure-JVM [SupportSQLiteDatabase] stub capturing every `execSQL` statement issued by
     * [DatabaseMigrations.MIGRATION_1_2].
     */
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
        override var version: Int = 1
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
