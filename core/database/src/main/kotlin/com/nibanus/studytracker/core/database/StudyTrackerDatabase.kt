package com.nibanus.studytracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.nibanus.studytracker.core.database.dao.ActiveTimerDao
import com.nibanus.studytracker.core.database.dao.CustomSoundDao
import com.nibanus.studytracker.core.database.dao.DDayGoalDao
import com.nibanus.studytracker.core.database.dao.DailyCheckInDao
import com.nibanus.studytracker.core.database.dao.HabitDao
import com.nibanus.studytracker.core.database.dao.RestDayDao
import com.nibanus.studytracker.core.database.dao.RollupDao
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.dao.ThemeDao
import com.nibanus.studytracker.core.database.dao.TodoDao
import com.nibanus.studytracker.core.database.entity.ActiveSegmentEntity
import com.nibanus.studytracker.core.database.entity.ActiveSessionPauseEntity
import com.nibanus.studytracker.core.database.entity.ActiveTimerStateEntity
import com.nibanus.studytracker.core.database.entity.CustomSoundEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalSubjectEntity
import com.nibanus.studytracker.core.database.entity.DailyCheckInEntity
import com.nibanus.studytracker.core.database.entity.DailyDurationBucketEntity
import com.nibanus.studytracker.core.database.entity.DailySubjectRollupEntity
import com.nibanus.studytracker.core.database.entity.HabitEntity
import com.nibanus.studytracker.core.database.entity.HabitLogEntity
import com.nibanus.studytracker.core.database.entity.HourlyActivityRollupEntity
import com.nibanus.studytracker.core.database.entity.RestDayEntity
import com.nibanus.studytracker.core.database.entity.RollupMetadataEntity
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.entity.SubTopicEntity
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import com.nibanus.studytracker.core.database.entity.TagEntity
import com.nibanus.studytracker.core.database.entity.ThemeEntity
import com.nibanus.studytracker.core.database.entity.TodoEntity

/**
 * Local-first SQLite WAL database for Yet Another Study Tracker (YAST) (22 physical v3 tables).
 * Schema exports to `core/database/schemas/` via the `androidx.room` Gradle plugin.
 */
@Database(
    entities = [
        SubjectEntity::class,
        SubTopicEntity::class,
        TagEntity::class,
        SessionTagEntity::class,
        TodoEntity::class,
        StudySessionEntity::class,
        SessionPauseEntity::class,
        ActiveTimerStateEntity::class,
        ActiveSessionPauseEntity::class,
        DDayGoalEntity::class,
        DDayGoalSubjectEntity::class,
        RestDayEntity::class,
        ThemeEntity::class,
        ActiveSegmentEntity::class,
        DailySubjectRollupEntity::class,
        HourlyActivityRollupEntity::class,
        DailyDurationBucketEntity::class,
        RollupMetadataEntity::class,
        DailyCheckInEntity::class,
        CustomSoundEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class StudyTrackerDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun activeTimerDao(): ActiveTimerDao
    abstract fun rollupDao(): RollupDao
    abstract fun themeDao(): ThemeDao
    abstract fun todoDao(): TodoDao
    abstract fun dDayGoalDao(): DDayGoalDao
    abstract fun restDayDao(): RestDayDao
    abstract fun dailyCheckInDao(): DailyCheckInDao
    abstract fun customSoundDao(): CustomSoundDao
    abstract fun habitDao(): HabitDao

    companion object {
        const val DATABASE_NAME: String = "study_tracker.db"
    }
}
