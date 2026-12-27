package com.nibanus.studytracker.di

import com.nibanus.studytracker.calendar.AndroidDeviceCalendarReader
import com.nibanus.studytracker.calendar.CalendarDeviceSource
import com.nibanus.studytracker.calendar.CalendarUrlSource
import com.nibanus.studytracker.calendar.HttpsIcalUrlFetcher
import com.nibanus.studytracker.data.RoomStudyTrackerRepository
import com.nibanus.studytracker.data.StudyTrackerRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindStudyTrackerRepository(
        impl: RoomStudyTrackerRepository,
    ): StudyTrackerRepository

    @Binds
    @Singleton
    abstract fun bindCalendarDeviceSource(
        impl: AndroidDeviceCalendarReader,
    ): CalendarDeviceSource

    @Binds
    @Singleton
    abstract fun bindCalendarUrlSource(
        impl: HttpsIcalUrlFetcher,
    ): CalendarUrlSource
}
