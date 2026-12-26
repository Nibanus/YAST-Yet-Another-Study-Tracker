package com.nibanus.studytracker

import android.app.Application
import android.content.ComponentName
import android.service.quicksettings.TileService
import com.nibanus.studytracker.audio.AudioCueType
import com.nibanus.studytracker.audio.YastAudioController
import com.nibanus.studytracker.backup.AutoBackupScheduler
import com.nibanus.studytracker.core.database.seed.StarterDataSeeder
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.core.timer.TimerEvent
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.tile.YastQuickTimerTileService
import com.nibanus.studytracker.widget.StudyTrackerWidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Application entry point for **Yet Another Study Tracker (YAST)**.
 *
 * Cold-start rule (02-architecture-android.md §7.2): ZERO main-thread I/O in [onCreate].
 * Starter subject seeding, crash/reboot timer recovery, reactive Glance widget sync,
 * automatic local SAF backup scheduling, interval audio cues, and Quick Settings Tile
 * synchronization execute asynchronously on [Dispatchers.IO].
 */
@HiltAndroidApp
class StudyTrackerApp : Application() {

    @Inject
    lateinit var starterDataSeeder: StarterDataSeeder

    @Inject
    lateinit var timerEngine: TimerEngine

    @Inject
    lateinit var widgetUpdater: StudyTrackerWidgetUpdater

    @Inject
    lateinit var audioController: YastAudioController

    @Inject
    lateinit var repository: StudyTrackerRepository

    @Inject
    lateinit var autoBackupScheduler: AutoBackupScheduler

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        startupScope.launch {
            runCatching { starterDataSeeder.seedIfNeeded() }
            runCatching { timerEngine.recoverOnStartupOrBoot() }
            runCatching { widgetUpdater.startObserving(startupScope) }
            runCatching { autoBackupScheduler.startObserving(startupScope) }
            runCatching { audioController.preloadCues() }
        }
        observeTimerAudioCues()
        observeTimerStateForAmbientAndTile()
    }

    private fun observeTimerAudioCues() {
        startupScope.launch {
            timerEngine.events.collect { event ->
                val cueType = when (event) {
                    is TimerEvent.WarningBeforeEnd -> AudioCueType.WARNING
                    is TimerEvent.TargetCompleted -> AudioCueType.COMPLETE
                    is TimerEvent.BreakCompleted -> AudioCueType.BREAK_OVER
                    is TimerEvent.OvertimeStarted,
                    is TimerEvent.DayBoundarySplit,
                    -> null
                } ?: return@collect

                val audioCuesEnabled = runCatching { repository.preferences.first().audioCuesEnabled }
                    .getOrDefault(true)
                if (audioCuesEnabled) {
                    runCatching { audioController.playCue(cueType) }
                }
            }
        }
    }

    private fun observeTimerStateForAmbientAndTile() {
        startupScope.launch {
            var wasActive = false
            timerEngine.liveState.collect { liveState ->
                // Stop looping ambient audio cleanly when an active timer returns to IDLE.
                if (wasActive && !liveState.isActive) {
                    runCatching { audioController.stopAmbient() }
                }
                wasActive = liveState.isActive

                // Keep the Android Quick Settings Tile synchronized on every discrete transition.
                runCatching {
                    TileService.requestListeningState(
                        this@StudyTrackerApp,
                        ComponentName(this@StudyTrackerApp, YastQuickTimerTileService::class.java),
                    )
                }
            }
        }
    }
}
