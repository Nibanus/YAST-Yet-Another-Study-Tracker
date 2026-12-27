package com.nibanus.studytracker.core.database.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nibanus.studytracker.core.database.DatabaseMigrations
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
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
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideStudyTrackerDatabase(
        @ApplicationContext context: Context,
    ): StudyTrackerDatabase =
        Room.databaseBuilder(
            context = context,
            klass = StudyTrackerDatabase::class.java,
            name = StudyTrackerDatabase.DATABASE_NAME,
        )
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON;")
                        db.execSQL("PRAGMA synchronous = NORMAL;")
                        db.execSQL("PRAGMA temp_store = MEMORY;")
                        db.execSQL("PRAGMA cache_size = -16000;")
                        // Value-returning pragmas must execute via query() on Android SQLite.
                        db.query("PRAGMA busy_timeout = 5000;").use { it.moveToFirst() }
                        db.query("PRAGMA mmap_size = 67108864;").use { it.moveToFirst() }
                    }
                },
            )
            .build()

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = {
            context.preferencesDataStoreFile(UserPreferencesRepository.USER_PREFERENCES_FILE_NAME)
        },
    )

    @Provides
    fun provideSubjectDao(database: StudyTrackerDatabase): SubjectDao = database.subjectDao()

    @Provides
    fun provideStudySessionDao(database: StudyTrackerDatabase): StudySessionDao =
        database.studySessionDao()

    @Provides
    fun provideActiveTimerDao(database: StudyTrackerDatabase): ActiveTimerDao =
        database.activeTimerDao()

    @Provides
    fun provideRollupDao(database: StudyTrackerDatabase): RollupDao = database.rollupDao()

    @Provides
    fun provideThemeDao(database: StudyTrackerDatabase): ThemeDao = database.themeDao()

    @Provides
    fun provideTodoDao(database: StudyTrackerDatabase): TodoDao = database.todoDao()

    @Provides
    fun provideDDayGoalDao(database: StudyTrackerDatabase): DDayGoalDao = database.dDayGoalDao()

    @Provides
    fun provideRestDayDao(database: StudyTrackerDatabase): RestDayDao = database.restDayDao()

    @Provides
    fun provideDailyCheckInDao(database: StudyTrackerDatabase): DailyCheckInDao =
        database.dailyCheckInDao()

    @Provides
    fun provideCustomSoundDao(database: StudyTrackerDatabase): CustomSoundDao =
        database.customSoundDao()

    @Provides
    fun provideHabitDao(database: StudyTrackerDatabase): HabitDao = database.habitDao()
}
