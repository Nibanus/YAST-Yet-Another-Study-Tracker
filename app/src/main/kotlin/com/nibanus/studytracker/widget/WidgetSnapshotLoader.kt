package com.nibanus.studytracker.widget

import android.content.Context
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.UserPreferences
import dagger.hilt.android.EntryPointAccessors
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
