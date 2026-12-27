package com.nibanus.studytracker.widget

import android.content.Context
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.analytics.MonthlyCalendarGridBuilder
import dagger.hilt.android.EntryPointAccessors
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Shared IO-dispatched discrete snapshot loader used by both Glance widgets.
 */
internal object WidgetSnapshotLoader {

    suspend fun loadCompactPillState(context: Context): CompactPillWidgetState =
        withContext(Dispatchers.IO) {
            val snapshot = loadRawSnapshot(context)
            WidgetSnapshotBuilder.buildCompactPillState(
                liveTimerState = snapshot.liveTimerState,
                subjects = snapshot.subjects,
                todayRollups = snapshot.todayRollups,
                pinnedDDayGoal = snapshot.pinnedDDayGoal,
                preferences = snapshot.preferences,
                todayKey = snapshot.todayKey,
                nowElapsedMs = snapshot.nowElapsedMs,
            )
        }

    suspend fun loadCommandCenterState(context: Context): CommandCenterWidgetState =
        withContext(Dispatchers.IO) {
            val snapshot = loadRawSnapshot(context)
            WidgetSnapshotBuilder.buildCommandCenterState(
                liveTimerState = snapshot.liveTimerState,
                subjects = snapshot.subjects,
                todayRollups = snapshot.todayRollups,
                pinnedDDayGoal = snapshot.pinnedDDayGoal,
                preferences = snapshot.preferences,
                todayKey = snapshot.todayKey,
                nowElapsedMs = snapshot.nowElapsedMs,
            )
        }

    suspend fun loadHeatmapStripState(context: Context): HeatmapStripWidgetState =
        withContext(Dispatchers.IO) {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            val repository = entryPoint.repository()
            val clock = entryPoint.clock()

            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val preferences = runCatching { repository.preferences.first() }
                .getOrDefault(UserPreferences())
            val liveState = timerEngine.liveState.value
            val nowWallUtcMs = clock.currentWallUtcMs()
            val zoneId = clock.systemZoneId()
            val todayKey = liveState.studyDayKey ?: StudyDayKey.fromInstant(
                instantUtcMs = nowWallUtcMs,
                zoneId = zoneId,
                dayResetMinutes = preferences.dayResetMinutes,
            )

            val minWindowStart = todayKey.minusDays((WidgetSnapshotBuilder.HEATMAP_TOTAL_DAYS - 1).toLong())
            val earliestStudyDay = runCatching { repository.getEarliestStudyDayKey() }.getOrNull()
            val historyStart = if (earliestStudyDay != null && earliestStudyDay < minWindowStart) {
                earliestStudyDay
            } else {
                minWindowStart
            }

            val rollups = runCatching { repository.getDailyRollupsInRange(historyStart, todayKey) }
                .getOrDefault(emptyList())
            val restDays = runCatching { repository.observeRestDaysInRange(historyStart, todayKey).first() }
                .getOrDefault(emptyList())
            val restDayKeys = restDays.mapTo(HashSet(restDays.size)) { it.studyDayKey }

            WidgetSnapshotBuilder.buildHeatmapStripState(
                liveTimerState = liveState,
                rollups = rollups,
                restDayKeys = restDayKeys,
                preferences = preferences,
                todayKey = todayKey,
                nowElapsedMs = clock.elapsedRealtimeMs(),
            )
        }

    suspend fun loadMonthlyCalendarState(
        context: Context,
        requestedYear: Int?,
        requestedMonth: Int?,
    ): MonthlyCalendarWidgetState =
        withContext(Dispatchers.IO) {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            val repository = entryPoint.repository()
            val clock = entryPoint.clock()

            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val preferences = runCatching { repository.preferences.first() }
                .getOrDefault(UserPreferences())
            val liveState = timerEngine.liveState.value
            val todayKey = liveState.studyDayKey ?: StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = preferences.dayResetMinutes,
            )

            val displayYear = requestedYear?.takeIf { it in 1970..2100 } ?: todayKey.year
            val displayMonth = requestedMonth?.takeIf { it in 1..12 } ?: todayKey.month

            val (rangeStart, rangeEnd) = MonthlyCalendarGridBuilder.gridDateRange(
                year = displayYear,
                month = displayMonth,
            )
            val dailyTotals = runCatching {
                repository.getDailyTotalsInRange(rangeStart, rangeEnd)
            }.getOrDefault(emptyMap())

            WidgetSnapshotBuilder.buildMonthlyCalendarState(
                displayYear = displayYear,
                displayMonth = displayMonth,
                todayKey = todayKey,
                dailyTotalsMs = dailyTotals,
                liveTimerState = liveState,
                preferences = preferences,
                nowElapsedMs = clock.elapsedRealtimeMs(),
            )
        }

    suspend fun loadStudyTotalsPillState(context: Context): StudyTotalsPillWidgetState =
        withContext(Dispatchers.IO) {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            val repository = entryPoint.repository()
            val clock = entryPoint.clock()

            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val preferences = runCatching { repository.preferences.first() }
                .getOrDefault(UserPreferences())
            val liveState = timerEngine.liveState.value
            val todayKey = liveState.studyDayKey ?: StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = preferences.dayResetMinutes,
            )

            val (rangeStart, rangeEnd) = MonthlyCalendarGridBuilder.periodTotalsQueryRange(todayKey)
            val dailyTotals = runCatching {
                repository.getDailyTotalsInRange(rangeStart, rangeEnd)
            }.getOrDefault(emptyMap())

            WidgetSnapshotBuilder.buildStudyTotalsPillState(
                todayKey = todayKey,
                dailyTotalsMs = dailyTotals,
                liveTimerState = liveState,
                nowElapsedMs = clock.elapsedRealtimeMs(),
            )
        }

    suspend fun loadHabitTrackerState(context: Context): HabitTrackerWidgetState =
        withContext(Dispatchers.IO) {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            val repository = entryPoint.repository()
            val clock = entryPoint.clock()

            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val preferences = runCatching { repository.preferences.first() }
                .getOrDefault(UserPreferences())
            val liveState = timerEngine.liveState.value
            val todayKey = liveState.studyDayKey ?: StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = preferences.dayResetMinutes,
            )

            val todayDate = todayKey.toLocalDate()
            val weekMonday = todayDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = StudyDayKey.fromLocalDate(weekMonday)
            val weekEnd = StudyDayKey.fromLocalDate(weekMonday.plusDays(6))

            val activeHabits = runCatching { repository.observeActiveHabits().first() }
                .getOrDefault(emptyList())
            val weekLogs = runCatching { repository.getHabitLogsInRange(weekStart, weekEnd) }
                .getOrDefault(emptyList())

            WidgetSnapshotBuilder.buildHabitTrackerState(
                habits = activeHabits,
                weekLogs = weekLogs,
                todayKey = todayKey,
            )
        }

    private suspend fun loadRawSnapshot(context: Context): RawWidgetSnapshot {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java,
        )
        val timerEngine = entryPoint.timerEngine()
        val repository = entryPoint.repository()
        val clock = entryPoint.clock()

        // Reconcile persisted active timer if widget render cold-started the app process.
        runCatching { timerEngine.recoverOnStartupOrBoot() }

        val preferences = runCatching { repository.preferences.first() }
            .getOrDefault(UserPreferences())
        val liveState = timerEngine.liveState.value
        val nowWallUtcMs = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()
        val todayKey = liveState.studyDayKey ?: StudyDayKey.fromInstant(
            instantUtcMs = nowWallUtcMs,
            zoneId = zoneId,
            dayResetMinutes = preferences.dayResetMinutes,
        )

        val subjects = runCatching { repository.observeAllSubjects().first() }
            .getOrDefault(emptyList())
        val todayRollups = runCatching { repository.observeDailyRollupsForDay(todayKey).first() }
            .getOrDefault(emptyList())
        val pinnedDDayGoal = runCatching { repository.observePinnedDDayGoal().first() }
            .getOrNull()

        return RawWidgetSnapshot(
            liveTimerState = liveState,
            subjects = subjects,
            todayRollups = todayRollups,
            pinnedDDayGoal = pinnedDDayGoal,
            preferences = preferences,
            todayKey = todayKey,
            nowElapsedMs = clock.elapsedRealtimeMs(),
        )
    }

    private data class RawWidgetSnapshot(
        val liveTimerState: com.nibanus.studytracker.core.timer.LiveTimerState,
        val subjects: List<com.nibanus.studytracker.core.model.Subject>,
        val todayRollups: List<com.nibanus.studytracker.core.model.DailySubjectRollup>,
        val pinnedDDayGoal: com.nibanus.studytracker.core.model.DDayGoal?,
        val preferences: UserPreferences,
        val todayKey: StudyDayKey,
        val nowElapsedMs: Long,
    )
}
