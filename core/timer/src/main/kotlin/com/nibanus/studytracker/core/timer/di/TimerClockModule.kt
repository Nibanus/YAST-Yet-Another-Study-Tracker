package com.nibanus.studytracker.core.timer.di

import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.SystemMonotonicClock
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TimerClockModule {
    @Binds
    @Singleton
    abstract fun bindMonotonicClock(impl: SystemMonotonicClock): MonotonicClock
}
