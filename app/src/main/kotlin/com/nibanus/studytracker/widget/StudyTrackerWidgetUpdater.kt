package com.nibanus.studytracker.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Reactive, zero-polling Glance widget synchronization coordinator.
 *
 * Observes strictly discrete state streams (timer transitions, active subjects, logical day +
 * daily rollups, pinned D-Day goal, and widget-relevant preferences) with a 250ms debounce and
 * `distinctUntilChanged()`. Never schedules 1Hz widget updates, and short-circuits cleanly via
 * [GlanceAppWidgetManager.getGlanceIds] when no widgets are placed on the home screen.
 */
@Singleton
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class StudyTrackerWidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val timerEngine: TimerEngine,
    private val repository: StudyTrackerRepository,
    private val clock: MonotonicClock,
) {
    private val started = AtomicBoolean(false)

    /**
     * Starts background observation of discrete widget data flows on [scope].
     * Idempotent: repeated invocations after startup are no-ops.
     */
    fun startObserving(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return

        scope.launch {
            val currentDayKeyFlow = combine(
                observeCurrentStudyDayKey(repository.preferences, clock),
                timerEngine.liveState.map { it.studyDayKey }.distinctUntilChanged(),
            ) { wallDayKey, liveDayKey ->
                liveDayKey ?: wallDayKey
            }.distinctUntilChanged()

            val dayAndRollupsFlow = currentDayKeyFlow.flatMapLatest { dayKey ->
                repository.observeDailyRollupsForDay(dayKey).map { rollups -> dayKey to rollups }
            }

            val relevantPrefsFlow = repository.preferences.map { prefs ->
                WidgetPreferenceKey(
                    dayResetMinutes = prefs.dayResetMinutes,
                    dailyTotalGoalSec = prefs.dailyTotalGoalSec,
                    appearanceMode = prefs.appearanceMode,
                    activeThemeId = prefs.activeThemeId,
                    oledTrueBlack = prefs.oledTrueBlack,
                    dynamicColorMode = prefs.dynamicColorMode,
                )
            }.distinctUntilChanged()

            combine(
                timerEngine.liveState,
                repository.observeActiveSubjects(),
                dayAndRollupsFlow,
                repository.observePinnedDDayGoal(),
                relevantPrefsFlow,
            ) { liveState, subjects, (dayKey, rollups), pinnedGoal, prefsKey ->
                WidgetSyncTrigger(
                    liveState = liveState,
                    subjects = subjects,
                    todayKey = dayKey,
                    todayRollups = rollups,
                    pinnedDDayGoal = pinnedGoal,
                    prefs = prefsKey,
                )
            }
                .distinctUntilChanged()
                .debounce(DEBOUNCE_WINDOW_MS)
                .collect {
                    updateAllWidgets()
                }
        }
    }

    /**
     * Updates any placed Study Tracker Glance widgets. Safely no-ops if no widgets are placed
     * or if a launcher IPC error occurs.
     */
    suspend fun updateAllWidgets() {
        val manager = runCatching { GlanceAppWidgetManager(context) }.getOrNull() ?: return

        runCatching {
            val pillIds = manager.getGlanceIds(CompactTimerPillWidget::class.java)
            if (pillIds.isNotEmpty()) {
                CompactTimerPillWidget().updateAll(context)
            }
        }

        runCatching {
            val commandIds = manager.getGlanceIds(TodayCommandCenterWidget::class.java)
            if (commandIds.isNotEmpty()) {
                TodayCommandCenterWidget().updateAll(context)
            }
        }
    }

    private data class WidgetPreferenceKey(
        val dayResetMinutes: Int,
        val dailyTotalGoalSec: Int,
        val appearanceMode: ThemeAppearanceMode,
        val activeThemeId: String,
        val oledTrueBlack: Boolean,
        val dynamicColorMode: DynamicColorMode,
    )

    private data class WidgetSyncTrigger(
        val liveState: LiveTimerState,
        val subjects: List<Subject>,
        val todayKey: StudyDayKey,
        val todayRollups: List<DailySubjectRollup>,
        val pinnedDDayGoal: DDayGoal?,
        val prefs: WidgetPreferenceKey,
    )

    companion object {
        private const val DEBOUNCE_WINDOW_MS = 250L
    }
}
