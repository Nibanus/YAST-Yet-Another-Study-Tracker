package com.nibanus.studytracker

import android.app.Application
import com.nibanus.studytracker.core.database.seed.StarterDataSeeder
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.widget.StudyTrackerWidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point for **Yet Another Study Tracker (YAST)**.
 *
 * Cold-start rule (02-architecture-android.md §7.2): ZERO main-thread I/O in [onCreate].
 * Starter subject seeding, crash/reboot timer recovery, and reactive Glance widget sync
 * execute asynchronously on [Dispatchers.IO].
 */
@HiltAndroidApp
class StudyTrackerApp : Application() {

    @Inject
    lateinit var starterDataSeeder: StarterDataSeeder

    @Inject
    lateinit var timerEngine: TimerEngine

    @Inject
    lateinit var widgetUpdater: StudyTrackerWidgetUpdater

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        startupScope.launch {
            runCatching { starterDataSeeder.seedIfNeeded() }
            runCatching { timerEngine.recoverOnStartupOrBoot() }
            runCatching { widgetUpdater.startObserving(startupScope) }
        }
    }
}
