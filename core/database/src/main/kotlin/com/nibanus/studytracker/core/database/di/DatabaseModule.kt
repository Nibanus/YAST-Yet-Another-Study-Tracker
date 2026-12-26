package com.nibanus.studytracker.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.SubjectDao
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
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON;")
                        db.execSQL("PRAGMA synchronous = NORMAL;")
                        db.execSQL("PRAGMA temp_store = MEMORY;")
                        db.execSQL("PRAGMA cache_size = -16000;")
                        db.execSQL("PRAGMA mmap_size = 67108864;")
                    }
                },
            )
            .build()

    @Provides
    fun provideSubjectDao(database: StudyTrackerDatabase): SubjectDao = database.subjectDao()
}
