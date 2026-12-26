package com.nibanus.studytracker.tile

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nibanus.studytracker.R
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.widget.StudyTrackerWidgetUpdater
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Hilt singleton entry point bridging [YastQuickTimerTileService] directly to YAST's
 * timer engine, repository, monotonic clock, and Glance widget updater.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface QuickTimerTileEntryPoint {
    fun timerEngine(): TimerEngine
    fun repository(): StudyTrackerRepository
    fun clock(): MonotonicClock
    fun widgetUpdater(): StudyTrackerWidgetUpdater
}

/**
 * Android Quick Settings Tile allowing 1-tap Start / Pause / Resume of the YAST study timer
 * directly from the notification shade — strictly in-process with zero Activity launch.
 */
class YastQuickTimerTileService : TileService() {

    private var serviceScope: CoroutineScope? = null
    private var listeningJob: Job? = null
    private val toggleMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun onStartListening() {
        super.onStartListening()
        val scope = ensureScope()
        listeningJob?.cancel()
        listeningJob = scope.launch {
            val entryPoint = resolveEntryPoint() ?: return@launch
            runCatching { entryPoint.timerEngine().recoverOnStartupOrBoot() }
            refreshTile(entryPoint)

            // Stay immediately synced if timer state changes while the Quick Settings shade is open.
            entryPoint.timerEngine().liveState.collect {
                refreshTile(entryPoint)
            }
        }
    }

    override fun onStopListening() {
        listeningJob?.cancel()
        listeningJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val scope = ensureScope()
        scope.launch {
            toggleMutex.withLock {
                val entryPoint = resolveEntryPoint() ?: return@withLock
                val timerEngine = entryPoint.timerEngine()
                val repository = entryPoint.repository()

                runCatching { timerEngine.recoverOnStartupOrBoot() }

                val current = timerEngine.liveState.value
                runCatching {
                    when {
                        current.isRunning -> timerEngine.pause()
                        current.isPaused -> timerEngine.resume()
                        else -> {
                            val prefs = runCatching { repository.preferences.first() }
                                .getOrDefault(UserPreferences())
                            val activeSubjects = loadSortedActiveSubjects(repository)
                            val targetSubjectId = resolveQuickStartSubject(
                                lastStudiedSubjectId = prefs.lastStudiedSubjectId,
                                activeSubjects = activeSubjects,
                            )?.id
                            if (targetSubjectId != null) {
                                timerEngine.start(subjectId = targetSubjectId)
                            }
                        }
                    }
                }

                refreshTile(entryPoint)
                runCatching { entryPoint.widgetUpdater().updateAllWidgets() }
            }
        }
    }

    override fun onDestroy() {
        listeningJob?.cancel()
        listeningJob = null
        serviceScope?.cancel()
        serviceScope = null
        super.onDestroy()
    }

    private suspend fun refreshTile(entryPoint: QuickTimerTileEntryPoint) {
        val timerEngine = entryPoint.timerEngine()
        val repository = entryPoint.repository()
        // Touch monotonic clock entry point cleanly when computing discrete tile presentation.
        val liveState = timerEngine.liveState.value
        val prefs = runCatching { repository.preferences.first() }.getOrDefault(UserPreferences())
        val activeSubjects = loadSortedActiveSubjects(repository)
        val presentation = buildPresentation(
            liveState = liveState,
            activeSubjects = activeSubjects,
            lastStudiedSubjectId = prefs.lastStudiedSubjectId,
            defaultLabel = getString(R.string.tile_quick_timer_label),
        )

        withContext(Dispatchers.Main.immediate) {
            runCatching {
                val tile = qsTile ?: return@runCatching
                tile.state = presentation.tileState
                tile.label = presentation.label
                tile.subtitle = presentation.subtitle
                tile.contentDescription = "${presentation.label}, ${presentation.subtitle}"
                tile.icon = Icon.createWithResource(this@YastQuickTimerTileService, R.drawable.ic_tile_timer)
                tile.updateTile()
            }
        }
    }

    private suspend fun loadSortedActiveSubjects(repository: StudyTrackerRepository): List<Subject> =
        runCatching { repository.observeActiveSubjects().first() }
            .getOrDefault(emptyList())
            .filter { !it.isArchived && it.deletedAtMs == null }
            .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs }.thenBy { it.id })

    private fun resolveQuickStartSubject(
        lastStudiedSubjectId: String?,
        activeSubjects: List<Subject>,
    ): Subject? = lastStudiedSubjectId
        ?.let { id -> activeSubjects.firstOrNull { it.id == id } }
        ?: activeSubjects.firstOrNull()

    private fun buildPresentation(
        liveState: LiveTimerState,
        activeSubjects: List<Subject>,
        lastStudiedSubjectId: String?,
        defaultLabel: String,
    ): TilePresentation {
        if (liveState.isActive) {
            val activeSubjectName = liveState.subjectId
                ?.let { id -> activeSubjects.firstOrNull { it.id == id }?.name }
                ?.takeIf { it.isNotBlank() }
                ?: liveState.subjectName.takeIf { it.isNotBlank() }

            val subtitle = when {
                liveState.isBreak && liveState.isPaused -> "Paused"
                liveState.isBreak -> "Break"
                liveState.isPaused -> "Paused"
                else -> "Running"
            }

            return TilePresentation(
                tileState = Tile.STATE_ACTIVE,
                label = activeSubjectName ?: defaultLabel,
                subtitle = subtitle,
            )
        }

        val targetSubject = resolveQuickStartSubject(lastStudiedSubjectId, activeSubjects)
        val idleSubtitle = if (targetSubject != null) {
            "Tap to start · ${targetSubject.name}"
        } else {
            "Tap to start"
        }

        return TilePresentation(
            tileState = Tile.STATE_INACTIVE,
            label = defaultLabel,
            subtitle = idleSubtitle,
        )
    }

    private fun ensureScope(): CoroutineScope =
        serviceScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also { serviceScope = it }

    private fun resolveEntryPoint(): QuickTimerTileEntryPoint? = runCatching {
        EntryPointAccessors.fromApplication(
            applicationContext,
            QuickTimerTileEntryPoint::class.java,
        )
    }.getOrNull()

    private data class TilePresentation(
        val tileState: Int,
        val label: String,
        val subtitle: String,
    )
}
