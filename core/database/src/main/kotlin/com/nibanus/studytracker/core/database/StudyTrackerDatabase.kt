package com.nibanus.studytracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.entity.SubjectEntity

/**
 * Local-first SQLite WAL database for Nibanus's Study Tracker.
 * Schema exports to core/database/schemas/ via the androidx.room Gradle plugin.
 */
@Database(
    entities = [
        SubjectEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class StudyTrackerDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao

    companion object {
        const val DATABASE_NAME: String = "study_tracker.db"
    }
}
