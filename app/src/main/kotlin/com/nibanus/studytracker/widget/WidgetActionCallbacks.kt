package com.nibanus.studytracker.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.UserPreferences
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

/**
 * Shared typed [ActionParameters] keys for home screen widget callbacks.
 */
object WidgetActionKeys {
    val SUBJECT_ID: ActionParameters.Key<String> = ActionParameters.Key("subject_id")
    val HABIT_ID: ActionParameters.Key<String> = ActionParameters.Key("habit_id")
    val CALENDAR_MONTH_DELTA: ActionParameters.Key<Int> = ActionParameters.Key("cal_month_delta")
}

/**
 * Direct 1-tap Play / Pause / Resume / Switch callback for a specific subject tile inside
 * [TodayCommandCenterWidget] — executes cleanly in-process with zero Activity flash.
 */
class ToggleSubjectActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val subjectId = parameters[WidgetActionKeys.SUBJECT_ID] ?: return
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            // Ensure persisted active session is reconciled if launcher tap cold-started process.
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val current = timerEngine.liveState.value
            when {
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    if (current.isRunning) {
                        timerEngine.pause()
                    } else {
                        timerEngine.resume()
                    }
                }
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    timerEngine.switchSubject(newSubjectId = subjectId)
                }
                else -> {
                    timerEngine.start(subjectId = subjectId)
                }
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}

/**
 * Direct 1-tap Play / Pause / Resume callback for [CompactTimerPillWidget]:
 * toggles the active timer (or starts the top active subject when idle) with zero Activity flash.
 */
class TogglePlayPauseActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val current = timerEngine.liveState.value
            when {
                current.isRunning -> timerEngine.pause()
                current.isPaused -> timerEngine.resume()
                else -> {
                    val activeSubjects = entryPoint.repository()
                        .observeActiveSubjects()
                        .first()
                        .filter { !it.isArchived && it.deletedAtMs == null }
                        .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs })
                    val requestedId = parameters[WidgetActionKeys.SUBJECT_ID]
                    val targetSubjectId = activeSubjects
                        .firstOrNull { it.id == requestedId }
                        ?.id
                        ?: activeSubjects.firstOrNull()?.id
                    if (targetSubjectId != null) {
                        timerEngine.start(subjectId = targetSubjectId)
                    }
                }
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}

/**
 * Direct 1-tap Stop & Save callback for active timers from either home screen widget.
 */
class StopTimerActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            if (timerEngine.liveState.value.isActive) {
                timerEngine.stop()
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}

/**
 * Steps the displayed `(year, month)` of a placed [MonthlyCalendarWidget] instance forward or
 * backward (`delta = -1` or `+1`), persisting per-widget instance state via Glance
 * [PreferencesGlanceStateDefinition] and re-rendering only that instance cleanly.
 */
class ChangeCalendarMonthActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val delta = parameters[WidgetActionKeys.CALENDAR_MONTH_DELTA] ?: return
        if (delta == 0) return

        runCatching {
            val todayKey = resolveCurrentTodayKey(context)
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                val currentYear = prefs[MonthlyCalendarWidgetPrefs.YEAR_KEY] ?: todayKey.year
                val currentMonth = prefs[MonthlyCalendarWidgetPrefs.MONTH_KEY] ?: todayKey.month
                val (nextYear, nextMonth) = WidgetSnapshotBuilder.shiftYearMonth(
                    year = currentYear,
                    month = currentMonth,
                    deltaMonths = delta,
                )
                prefs.toMutablePreferences().apply {
                    this[MonthlyCalendarWidgetPrefs.YEAR_KEY] = nextYear
                    this[MonthlyCalendarWidgetPrefs.MONTH_KEY] = nextMonth
                }
            }
            MonthlyCalendarWidget().update(context, glanceId)
        }
    }
}

/**
 * Resets a placed [MonthlyCalendarWidget] instance back to the current logical month and
 * triggers an immediate snapshot refresh.
 */
class RefreshCalendarWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        runCatching {
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                prefs.toMutablePreferences().apply {
                    remove(MonthlyCalendarWidgetPrefs.YEAR_KEY)
                    remove(MonthlyCalendarWidgetPrefs.MONTH_KEY)
                }
            }
            MonthlyCalendarWidget().update(context, glanceId)
        }
    }
}

/**
 * Direct 1-tap habit check-off / increment callback for [HabitTrackerWidget] — executes cleanly
 * in-process via Hilt [WidgetEntryPoint] with zero Activity flash.
 */
class ToggleHabitWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val habitId = parameters[WidgetActionKeys.HABIT_ID] ?: return
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val todayKey = resolveCurrentTodayKey(context, entryPoint)
            entryPoint.repository().toggleOrIncrementHabit(
                habitId = habitId,
                dayKey = todayKey,
            )
            HabitTrackerWidget().updateAll(context)
        }
    }
}

private suspend fun resolveCurrentTodayKey(
    context: Context,
    providedEntryPoint: WidgetEntryPoint? = null,
): StudyDayKey {
    val entryPoint = providedEntryPoint ?: EntryPointAccessors.fromApplication(
        context.applicationContext,
        WidgetEntryPoint::class.java,
    )
    val timerEngine = entryPoint.timerEngine()
    val repository = entryPoint.repository()
    val clock = entryPoint.clock()
    val prefs = runCatching { repository.preferences.first() }.getOrDefault(UserPreferences())
    return timerEngine.liveState.value.studyDayKey ?: StudyDayKey.fromInstant(
        instantUtcMs = clock.currentWallUtcMs(),
        zoneId = clock.systemZoneId(),
        dayResetMinutes = prefs.dayResetMinutes,
    )
}
