package com.nibanus.studytracker.widget

import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.analytics.MonthlyCalendarGrid
import com.nibanus.studytracker.core.model.analytics.StudyPeriodTotals

/**
 * Discrete runtime timer phase rendered by home screen widgets.
 */
enum class WidgetTimerPhase {
    IDLE,
    RUNNING,
    PAUSED,
    OVERTIME,
    BREAK_RUNNING,
    BREAK_PAUSED,
    ;

    val isActive: Boolean
        get() = this != IDLE

    val isRunning: Boolean
        get() = this == RUNNING || this == OVERTIME || this == BREAK_RUNNING

    val isPaused: Boolean
        get() = this == PAUSED || this == BREAK_PAUSED

    val isBreak: Boolean
        get() = this == BREAK_RUNNING || this == BREAK_PAUSED
}

/**
 * Quick-start subject item displayed inside [TodayCommandCenterWidget].
 */
data class WidgetSubjectItem(
    val subjectId: String,
    val name: String,
    val colorSlotIndex: Int,
    val darkColorArgb: Int,
    val lightColorArgb: Int,
    val todayDurationMs: Long,
    val formattedTodayDuration: String,
    val isActiveSubject: Boolean,
    val isRunning: Boolean,
    val isPaused: Boolean,
)

/**
 * Proportional share of today's study time attributed to one subject (or overflow bucket).
 *
 * Across all segments for a day with `todayTotalMs > 0L`, [fraction] values sum to `1.0f`.
 */
data class WidgetProgressSegment(
    val subjectId: String,
    val colorSlotIndex: Int,
    val darkColorArgb: Int,
    val lightColorArgb: Int,
    val durationMs: Long,
    val fraction: Float,
)

/**
 * Equal-weight visual slot for Glance's weighted segmented progress bar (`<= 10` children).
 */
data class WidgetBarSlot(
    val subjectId: String?,
    val isFilled: Boolean,
    val darkColorArgb: Int?,
    val lightColorArgb: Int?,
)

/**
 * Immutable snapshot driving the 2x1 [CompactTimerPillWidget].
 */
data class CompactPillWidgetState(
    val phase: WidgetTimerPhase,
    val activeSubjectId: String?,
    val quickStartSubjectId: String?,
    val title: String,
    val subtitle: String,
    val statusBadge: String,
    val subjectColorSlot: Int,
    val subjectDarkColorArgb: Int,
    val subjectLightColorArgb: Int,
    val todayTotalMs: Long,
    val formattedTodayTotal: String,
    val activeElapsedMs: Long,
    val formattedActiveElapsed: String,
    val showStopButton: Boolean,
    val canTogglePlayPause: Boolean,
    val pinnedDDayCountdown: String?,
)

/**
 * Immutable snapshot driving the 4x2 [TodayCommandCenterWidget].
 */
data class CommandCenterWidgetState(
    val todayKey: StudyDayKey,
    val phase: WidgetTimerPhase,
    val activeSubjectId: String?,
    val activeSubjectName: String?,
    val activeSubjectDarkColorArgb: Int?,
    val activeSubjectLightColorArgb: Int?,
    val activeStatusLabel: String?,
    val todayTotalMs: Long,
    val formattedTodayTotal: String,
    val dailyGoalMs: Long,
    val dailyGoalFraction: Float,
    val dailyGoalPercent: Int,
    val hasDailyGoal: Boolean,
    val pinnedDDayLabel: String?,
    val pinnedDDayCountdown: String?,
    val segments: List<WidgetProgressSegment>,
    val barSlots: List<WidgetBarSlot>,
    val topSubjects: List<WidgetSubjectItem>,
    val isEmpty: Boolean,
)

/**
 * Single logical day cell rendered inside the 4-week (28-day) [HeatmapStripWidget].
 */
data class WidgetHeatmapCell(
    val dayKey: StudyDayKey,
    val activeMs: Long,
    /** Discrete perceptual intensity level in `0..4`. */
    val intensityLevel: Int,
    val isRestDay: Boolean,
    val isToday: Boolean,
)

/**
 * Immutable snapshot driving the 4x2 (resizable down to 4x1 compact 7-day strip)
 * [HeatmapStripWidget].
 */
data class HeatmapStripWidgetState(
    val todayKey: StudyDayKey,
    val todayTotalMs: Long,
    val formattedTodayTotal: String,
    val weeklyActiveDays: Int,
    val weeklyTargetDays: Int,
    val weeklyConsistencyPercent: Int,
    /** e.g. `"5/6 · 83%"` */
    val weeklyConsistencyLabel: String,
    val forgivingStreakDays: Int,
    /** e.g. `"12d"` */
    val forgivingStreakLabel: String,
    val graceDaysPerWeek: Int,
    val graceDaysUsedThisWeek: Int,
    /** 4 chronological rows × 7 columns = 28 days ending on [todayKey]. */
    val weeks: List<List<WidgetHeatmapCell>>,
    /** Most recent 7 days (the final row of [weeks], ending on [todayKey]) for 4x1 compact mode. */
    val recentSevenDays: List<WidgetHeatmapCell>,
    val hasAnyActivity: Boolean,
)

/**
 * Immutable snapshot driving the 4x4 (resizable down to 4x3) [MonthlyCalendarWidget].
 */
data class MonthlyCalendarWidgetState(
    val year: Int,
    val month: Int,
    val headerLabel: String,
    val isViewingCurrentMonth: Boolean,
    val weekdayLabels: List<String>,
    val grid: MonthlyCalendarGrid,
)

/**
 * Immutable snapshot driving the 4x1 3-column [StudyTotalsPillWidget]
 * (`Today | This Week | This Month`).
 */
data class StudyTotalsPillWidgetState(
    val todayKey: StudyDayKey,
    val totals: StudyPeriodTotals,
    val isTimerActive: Boolean,
) {
    val formattedToday: String
        get() = totals.formattedTodayHhMmSs

    val formattedWeek: String
        get() = totals.formattedWeekHhMmSs

    val formattedMonth: String
        get() = totals.formattedMonthHhMmSs
}

/**
 * Single habit row rendered inside the 4x2 interactive [HabitTrackerWidget].
 */
data class WidgetHabitItem(
    val habitId: String,
    val title: String,
    val colorSlotIndex: Int,
    val darkColorArgb: Int,
    val lightColorArgb: Int,
    val completedTodayCount: Int,
    val dailyTargetCount: Int,
    val isMultiCount: Boolean,
    val isCompletedToday: Boolean,
    val completedDaysThisWeek: Int,
    val targetDaysPerWeek: Int,
    /** e.g. `"4/5"` */
    val weeklyRatioLabel: String,
    /** For multi-count habits e.g. `"2/8"`, or `null` for single-tap boolean habits. */
    val todayCountLabel: String?,
)

/**
 * Immutable snapshot driving the 4x2 interactive [HabitTrackerWidget].
 */
data class HabitTrackerWidgetState(
    val todayKey: StudyDayKey,
    val totalActiveHabits: Int,
    val completedTodayCount: Int,
    /** e.g. `"3 / 4"` */
    val headerProgressLabel: String,
    /** Up to 4 active habits ordered deterministically. */
    val items: List<WidgetHabitItem>,
    val isEmpty: Boolean,
)
