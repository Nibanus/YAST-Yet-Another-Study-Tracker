package com.nibanus.studytracker.core.timer.di

import com.nibanus.studytracker.core.timer.AndroidBootCountProvider
import com.nibanus.studytracker.core.timer.AndroidTimerServiceController
import com.nibanus.studytracker.core.timer.BootCountProvider
import com.nibanus.studytracker.core.timer.RoomTimerPersistencePort
import com.nibanus.studytracker.core.timer.TimerPersistencePort
import com.nibanus.studytracker.core.timer.TimerServiceController
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Qualifier for the process-wide [CoroutineScope] powering [com.nibanus.studytracker.core.timer.TimerEngine]
 * discrete schedulers (60s WAL heartbeats, day-reset boundary splits, Pomodoro/Countdown phase wakes).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TimerEngineScope

@Module
@InstallIn(SingletonComponent::class)
abstract class TimerBindingsModule {

    @Binds
    @Singleton
    abstract fun bindBootCountProvider(impl: AndroidBootCountProvider): BootCountProvider

    @Binds
    @Singleton
    abstract fun bindTimerPersistencePort(impl: RoomTimerPersistencePort): TimerPersistencePort

    @Binds
    @Singleton
    abstract fun bindTimerServiceController(impl: AndroidTimerServiceController): TimerServiceController
}

@Module
@InstallIn(SingletonComponent::class)
object TimerScopeModule {

    @Provides
    @Singleton
    @TimerEngineScope
    fun provideTimerEngineScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
