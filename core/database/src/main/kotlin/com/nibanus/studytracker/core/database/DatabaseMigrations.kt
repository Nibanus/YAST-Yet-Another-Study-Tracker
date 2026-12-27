package com.nibanus.studytracker.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit, non-destructive SQLite schema migrations for [StudyTrackerDatabase].
 *
 * YAST NEVER uses `fallbackToDestructiveMigration()` — every schema evolution must preserve
 * 100% of existing study history losslessly.
 */
object DatabaseMigrations {

    /**
     * Exact SQL statements executed by [MIGRATION_1_2] (v1 -> v2):
     * 1. Adds nullable `focus_feel` column (`1` = DEEP, `2` = STEADY, `3` = SCATTERED) to `study_sessions`
     * 2. Creates `daily_checkins` table for sleep & energy context tracking
     * 3. Creates `custom_sounds` table for user-imported local ambient audio tracks
     */
    val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
        "ALTER TABLE study_sessions ADD COLUMN focus_feel INTEGER DEFAULT NULL",
        """
        CREATE TABLE IF NOT EXISTS daily_checkins (
            study_day_key INTEGER NOT NULL PRIMARY KEY,
            energy_level INTEGER,
            sleep_hours_tenths INTEGER,
            note TEXT,
            updated_at_ms INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS custom_sounds (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            file_path TEXT NOT NULL,
            duration_ms INTEGER NOT NULL,
            created_at_ms INTEGER NOT NULL
        )
        """.trimIndent(),
    )

    /** Non-destructive Room migration from schema v1 to schema v2. */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (statement in MIGRATION_1_2_STATEMENTS) {
                db.execSQL(statement)
            }
        }
    }

    /**
     * Exact SQL statements executed by [MIGRATION_2_3] (v2 -> v3):
     * 1. Creates `habits` table for dedicated flexible-frequency habit tracking
     * 2. Creates `habit_logs` table keyed by `(habit_id, study_day_key)`
     * 3. Creates `index_habit_logs_day` index on `habit_logs(study_day_key)` for range queries
     */
    val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS habits (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            color_slot_index INTEGER NOT NULL DEFAULT 0,
            icon_key TEXT NOT NULL DEFAULT 'CHECK',
            target_days_per_week INTEGER NOT NULL DEFAULT 7,
            schedule_mask INTEGER NOT NULL DEFAULT 127,
            daily_target_count INTEGER NOT NULL DEFAULT 1,
            is_archived INTEGER NOT NULL DEFAULT 0,
            sort_order INTEGER NOT NULL DEFAULT 0,
            created_at_ms INTEGER NOT NULL,
            updated_at_ms INTEGER NOT NULL,
            deleted_at_ms INTEGER
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS habit_logs (
            habit_id TEXT NOT NULL,
            study_day_key INTEGER NOT NULL,
            completed_count INTEGER NOT NULL DEFAULT 1,
            note TEXT,
            updated_at_ms INTEGER NOT NULL,
            PRIMARY KEY(habit_id, study_day_key)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_habit_logs_day ON habit_logs(study_day_key)",
    )

    /** Non-destructive Room migration from schema v2 to schema v3. */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (statement in MIGRATION_2_3_STATEMENTS) {
                db.execSQL(statement)
            }
        }
    }

    /**
     * Exact SQL statements executed by [MIGRATION_3_4] (v3 -> v4):
     * 1. Adds nullable `bedtime_minutes` (`0..1439` clock minute-of-day) column to `daily_checkins`
     * 2. Adds nullable `wake_time_minutes` (`0..1439` clock minute-of-day) column to `daily_checkins`
     */
    val MIGRATION_3_4_STATEMENTS: List<String> = listOf(
        "ALTER TABLE daily_checkins ADD COLUMN bedtime_minutes INTEGER DEFAULT NULL",
        "ALTER TABLE daily_checkins ADD COLUMN wake_time_minutes INTEGER DEFAULT NULL",
    )

    /** Non-destructive Room migration from schema v3 to schema v4. */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (statement in MIGRATION_3_4_STATEMENTS) {
                db.execSQL(statement)
            }
        }
    }

    /** Ordered list of all production schema migrations registered on [StudyTrackerDatabase]. */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
    )
}
