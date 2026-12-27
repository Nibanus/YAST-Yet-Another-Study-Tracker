package com.nibanus.studytracker.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.analytics.MonthlyCalendarGridBuilder
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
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
 * 28-day rollups & rest days, pinned D-Day goal, and widget-relevant preferences) with a 250ms
 * debounce and `distinctUntilChanged()`. Never schedules 1Hz widget updates, and short-circuits
 * cleanly via [GlanceAppWidgetManager.getGlanceIds] when no widgets are placed on the home screen.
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

            val dayWindowDataFlow = currentDayKeyFlow.flatMapLatest { dayKey ->
                val heatmapStart = dayKey.minusDays((WidgetSnapshotBuilder.HEATMAP_TOTAL_DAYS - 1).toLong())
                val (periodStart, periodEnd) = MonthlyCalendarGridBuilder.periodTotalsQueryRange(dayKey)
                val rollupStart = if (periodStart < heatmapStart) periodStart else heatmapStart
                val rollupEnd = if (periodEnd > dayKey) periodEnd else dayKey

                val todayDate = dayKey.toLocalDate()
                val weekMonday = todayDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekStart = StudyDayKey.fromLocalDate(weekMonday)
                val weekEnd = StudyDayKey.fromLocalDate(weekMonday.plusDays(6))

                combine(
                    repository.observeDailyRollupsInRange(rollupStart, rollupEnd),
                    repository.observeRestDaysInRange(heatmapStart, dayKey),
                    repository.observeActiveHabits(),
                    repository.observeHabitLogsInRange(weekStart, weekEnd),
                ) { rollups, restDays, activeHabits, weekHabitLogs ->
                    DayWindowData(
                        todayKey = dayKey,
                        windowRollups = rollups,
                        windowRestDays = restDays,
                        activeHabits = activeHabits,
                        weekHabitLogs = weekHabitLogs,
                    )
                }
            }

            val relevantPrefsFlow = repository.preferences.map { prefs ->
                WidgetPreferenceKey(
                    dayResetMinutes = prefs.dayResetMinutes,
                    dailyTotalGoalSec = prefs.dailyTotalGoalSec,
                    appearanceMode = prefs.appearanceMode,
                    activeThemeId = prefs.activeThemeId,
                    oledTrueBlack = prefs.oledTrueBlack,
                    dynamicColorMode = prefs.dynamicColorMode,
                    forgivingGraceDaysPerWeek = prefs.forgivingGraceDaysPerWeek,
                    weeklyTargetDays = prefs.weeklyTargetDays,
                )
            }.distinctUntilChanged()

            combine(
                timerEngine.liveState,
                repository.observeActiveSubjects(),
                dayWindowDataFlow,
                repository.observePinnedDDayGoal(),
                relevantPrefsFlow,
            ) { liveState, subjects, dayWindow, pinnedGoal, prefsKey ->
                WidgetSyncTrigger(
                    liveState = liveState,
                    subjects = subjects,
                    dayWindow = dayWindow,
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
     * Updates any placed YAST Glance widgets. Safely no-ops if no widgets are placed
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

        runCatching {
            val heatmapIds = manager.getGlanceIds(HeatmapStripWidget::class.java)
            if (heatmapIds.isNotEmpty()) {
                HeatmapStripWidget().updateAll(context)
            }
        }

        runCatching {
            val calendarIds = manager.getGlanceIds(MonthlyCalendarWidget::class.java)
            if (calendarIds.isNotEmpty()) {
                MonthlyCalendarWidget().updateAll(context)
            }
        }

        runCatching {
            val totalsPillIds = manager.getGlanceIds(StudyTotalsPillWidget::class.java)
            if (totalsPillIds.isNotEmpty()) {
                StudyTotalsPillWidget().updateAll(context)
            }
        }

        runCatching {
            val habitIds = manager.getGlanceIds(HabitTrackerWidget::class.java)
            if (habitIds.isNotEmpty()) {
                HabitTrackerWidget().updateAll(context)
            }
        }
    }

    private data class DayWindowData(
        val todayKey: StudyDayKey,
        val windowRollups: List<DailySubjectRollup>,
        val windowRestDays: List<RestDay>,
        val activeHabits: List<Habit>,
        val weekHabitLogs: List<HabitLog>,
    )

    private data class WidgetPreferenceKey(
        val dayResetMinutes: Int,
        val dailyTotalGoalSec: Int,
        val appearanceMode: ThemeAppearanceMode,
        val activeThemeId: String,
        val oledTrueBlack: Boolean,
        val dynamicColorMode: DynamicColorMode,
        val forgivingGraceDaysPerWeek: Int,
        val weeklyTargetDays: Int,
    )

    private data class WidgetSyncTrigger(
        val liveState: LiveTimerState,
        val subjects: List<Subject>,
        val dayWindow: DayWindowData,
        val pinnedDDayGoal: DDayGoal?,
        val prefs: WidgetPreferenceKey,
    )

    companion object {
        private const val DEBOUNCE_WINDOW_MS = 250L
    }
}
