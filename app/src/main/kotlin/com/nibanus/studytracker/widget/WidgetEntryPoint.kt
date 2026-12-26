package com.nibanus.studytracker.widget

import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.data.StudyTrackerRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt singleton entry point bridging Jetpack Glance widgets and [androidx.glance.appwidget.action.ActionCallback]s
 * directly to application singletons without launching any Activity.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun timerEngine(): TimerEngine
    fun repository(): StudyTrackerRepository
    fun clock(): MonotonicClock
    fun widgetUpdater(): StudyTrackerWidgetUpdater
}
