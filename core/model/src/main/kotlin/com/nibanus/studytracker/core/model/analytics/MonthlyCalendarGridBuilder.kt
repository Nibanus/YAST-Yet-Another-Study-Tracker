package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

/**
 * Single cell in the Monday-first Monthly Study Calendar Widget grid.
 */
@Serializable
data class CalendarDayCell(
    val dayKey: StudyDayKey,
    val dayOfMonth: Int,
    val isInDisplayedMonth: Boolean,
    val isToday: Boolean,
    val totalMs: Long,
    /**
     * Compact `HH:MM` duration label shown beneath the day number:
     * - `null` when `totalMs <= 0L`
     * - `"00:01"` when `totalMs in 1L..59_999L` (so brief sessions still show visibly)
     * - `"HH:MM"` (e.g. `"01:41"`) when `totalMs >= 60_000L`
     */
    val formattedHhMm: String?,
    /** Discrete perceptual intensity level in `0..4`. */
    val intensityLevel: Int,
)

/**
 * Monday-first 5-or-6-row × 7-column monthly calendar snapshot powering the Monthly Study Calendar
 * home screen widget (`< 2026.12 > ↻`).
 */
@Serializable
data class MonthlyCalendarGrid(
    val year: Int,
    val month: Int,
    val headerLabel: String,
    val weeks: List<List<CalendarDayCell>>,
) {
    /** Number of week rows (`5` or `6`). */
    val rowCount: Int
        get() = weeks.size
}

/**
 * Exact millisecond totals for the 3-Column Totals Pill home screen widget
 * (`Today | This Week | This Month`).
 */
@Serializable
data class StudyPeriodTotals(
    val todayMs: Long,
    val weekMs: Long,
    val monthMs: Long,
) {
    val formattedTodayHhMmSs: String
        get() = DurationFormatter.formatHhMmSs(todayMs)

    val formattedWeekHhMmSs: String
        get() = DurationFormatter.formatHhMmSs(weekMs)

    val formattedMonthHhMmSs: String
        get() = DurationFormatter.formatHhMmSs(monthMs)
}

/**
 * Pure-JVM builder for:
 * 1. The Monday-first 5-or-6-row × 7-column Monthly Study Calendar Widget grid ([build])
 * 2. The 3-Column Totals Pill Widget (`Today | This Week | This Month`) ([computePeriodTotalsMs])
 */
object MonthlyCalendarGridBuilder {

    private const val DAYS_PER_WEEK: Int = 7
    private const val MIN_GRID_ROWS: Int = 5

    /**
     * Returns the inclusive `[firstVisibleDay, lastVisibleDay]` range covered by the Monday-first
     * 5-or-6-row grid for `(year, month)` so repositories/widgets can query daily totals cleanly.
     */
    fun gridDateRange(year: Int, month: Int): Pair<StudyDayKey, StudyDayKey> {
        require(month in 1..12) { "month must be in 1..12, got $month" }
        val ym = YearMonth.of(year, month)
        val firstOfMonth = ym.atDay(1)
        val lastOfMonth = ym.atEndOfMonth()

        val firstMonday = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val naturalLastSunday = lastOfMonth.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val minEndSunday = firstMonday.plusDays((MIN_GRID_ROWS * DAYS_PER_WEEK - 1).toLong())
        val lastSunday = if (naturalLastSunday.isBefore(minEndSunday)) minEndSunday else naturalLastSunday

        return StudyDayKey.fromLocalDate(firstMonday) to StudyDayKey.fromLocalDate(lastSunday)
    }

    /**
     * Builds the Monday-first 5-or-6-row × 7-column [MonthlyCalendarGrid] for `(year, month)`.
     */
    fun build(
        year: Int,
        month: Int,
        todayKey: StudyDayKey,
        dailyTotalsMs: Map<StudyDayKey, Long>,
        dailyGoalMs: Long = TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L,
    ): MonthlyCalendarGrid {
        require(month in 1..12) { "month must be in 1..12, got $month" }

        val (startKey, endKey) = gridDateRange(year, month)
        val startDate = startKey.toLocalDate()
        val endDate = endKey.toLocalDate()

        val effectiveGoalMs = if (dailyGoalMs > 0L) {
            dailyGoalMs
        } else {
            TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L
        }
        val tier2ThresholdMs = (effectiveGoalMs * 0.35).roundToLong()
        val tier3ThresholdMs = (effectiveGoalMs * 0.70).roundToLong()

        val weeks = ArrayList<List<CalendarDayCell>>(6)
        var cursor: LocalDate = startDate
        while (!cursor.isAfter(endDate)) {
            val row = ArrayList<CalendarDayCell>(DAYS_PER_WEEK)
            for (col in 0 until DAYS_PER_WEEK) {
                val cellKey = StudyDayKey.fromLocalDate(cursor)
                val totalMs = (dailyTotalsMs[cellKey] ?: 0L).coerceAtLeast(0L)
                val intensityLevel = computeIntensityLevel(
                    totalMs = totalMs,
                    effectiveGoalMs = effectiveGoalMs,
                    tier2ThresholdMs = tier2ThresholdMs,
                    tier3ThresholdMs = tier3ThresholdMs,
                )
                row.add(
                    CalendarDayCell(
                        dayKey = cellKey,
                        dayOfMonth = cursor.dayOfMonth,
                        isInDisplayedMonth = cursor.year == year && cursor.monthValue == month,
                        isToday = cellKey == todayKey,
                        totalMs = totalMs,
                        formattedHhMm = formatCellHhMm(totalMs),
                        intensityLevel = intensityLevel,
                    ),
                )
                cursor = cursor.plusDays(1)
            }
            weeks.add(row)
        }

        val headerLabel = String.format(Locale.US, "%04d.%02d", year, month)
        return MonthlyCalendarGrid(
            year = year,
            month = month,
            headerLabel = headerLabel,
            weeks = weeks,
        )
    }

    /**
     * Formats a cell's studied duration as compact `HH:MM`:
     * - `null` when `totalMs <= 0L`
     * - `"00:01"` when `0 < totalMs < 60_000L`
     * - `DurationFormatter.formatHhMm(totalMs)` when `totalMs >= 60_000L`
     */
    fun formatCellHhMm(totalMs: Long): String? = when {
        totalMs <= 0L -> null
        totalMs < 60_000L -> "00:01"
        else -> DurationFormatter.formatHhMm(totalMs)
    }

    /**
     * Returns the inclusive `[startDayKey, endDayKey]` covering both the ISO Monday-start week and
     * the calendar month containing [todayKey] (handles cross-month week boundaries cleanly).
     */
    fun periodTotalsQueryRange(todayKey: StudyDayKey): Pair<StudyDayKey, StudyDayKey> {
        val todayDate = todayKey.toLocalDate()
        val weekMonday = todayDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekSunday = weekMonday.plusDays(6)
        val ym = YearMonth.from(todayDate)
        val monthStart = ym.atDay(1)
        val monthEnd = ym.atEndOfMonth()

        val earliest = if (weekMonday.isBefore(monthStart)) weekMonday else monthStart
        val latest = if (weekSunday.isAfter(monthEnd)) weekSunday else monthEnd
        return StudyDayKey.fromLocalDate(earliest) to StudyDayKey.fromLocalDate(latest)
    }

    /**
     * Computes exact `Today | This Week (ISO Mon..Sun) | This Month (calendar month)` totals in ms,
     * folding in any currently-running [liveActiveMs] session elapsed time.
     */
    fun computePeriodTotalsMs(
        todayKey: StudyDayKey,
        dailyTotalsMs: Map<StudyDayKey, Long>,
        liveActiveMs: Long = 0L,
    ): StudyPeriodTotals {
        val liveClamped = liveActiveMs.coerceAtLeast(0L)
        val todayDate = todayKey.toLocalDate()

        val weekMonday = todayDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekStartVal = StudyDayKey.fromLocalDate(weekMonday).value
        val weekEndVal = StudyDayKey.fromLocalDate(weekMonday.plusDays(6)).value

        val ym = YearMonth.from(todayDate)
        val monthStartVal = StudyDayKey.fromLocalDate(ym.atDay(1)).value
        val monthEndVal = StudyDayKey.fromLocalDate(ym.atEndOfMonth()).value

        var todaySum = 0L
        var weekSum = 0L
        var monthSum = 0L

        for ((dayKey, rawMs) in dailyTotalsMs) {
            val ms = rawMs.coerceAtLeast(0L)
            if (ms == 0L) continue
            val dayVal = dayKey.value
            if (dayVal == todayKey.value) {
                todaySum += ms
            }
            if (dayVal in weekStartVal..weekEndVal) {
                weekSum += ms
            }
            if (dayVal in monthStartVal..monthEndVal) {
                monthSum += ms
            }
        }

        return StudyPeriodTotals(
            todayMs = todaySum + liveClamped,
            weekMs = weekSum + liveClamped,
            monthMs = monthSum + liveClamped,
        )
    }

    private fun computeIntensityLevel(
        totalMs: Long,
        effectiveGoalMs: Long,
        tier2ThresholdMs: Long,
        tier3ThresholdMs: Long,
    ): Int = when {
        totalMs <= 0L -> 0
        totalMs >= effectiveGoalMs -> 4
        totalMs >= tier3ThresholdMs -> 3
        totalMs >= tier2ThresholdMs -> 2
        else -> 1
    }
}
