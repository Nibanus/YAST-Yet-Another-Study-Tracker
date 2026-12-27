package com.nibanus.studytracker.core.model.habit

import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 100% deterministic, pure-JVM calculation engine for the Habit Tracking subsystem:
 * - 1-tap boolean toggle and multi-count increment transitions
 * - Flexible `X days/week` weekly attainment (`weeklyRatio`)
 * - 30-day humane consistency (`consistency30DayRatio`) respecting Rest Days & weekly target
 * - Forgiving streak (`forgivingStreakDays`) that bridges Rest Days, unscheduled weekdays, and
 *   flexible weekly target allowances without harsh zero-reset punishment
 * - 12-week (84-day) per-habit mini heatmap intensity levels (`0..4`)
 */
object HabitCalculator {

    const val DEFAULT_HEATMAP_DAYS: Int = 84
    const val CONSISTENCY_WINDOW_DAYS: Int = 30

    /**
     * Deterministic next count when the user taps a habit tile once:
     * - Boolean habit (`dailyTargetCount <= 1`): toggles `0 -> 1 -> 0`
     * - Multi-count habit (`dailyTargetCount > 1`): increments `0 -> 1 -> ... -> target`, and wraps
     *   back to `0` if tapped again once already at or above `target`
     */
    fun nextCountOnTap(currentCount: Int, dailyTargetCount: Int): Int {
        val target = dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
        val clampedCurrent = currentCount.coerceAtLeast(0)
        return if (target == 1) {
            if (clampedCurrent >= 1) 0 else 1
        } else {
            if (clampedCurrent >= target) 0 else clampedCurrent + 1
        }
    }

    /**
     * Maps a single day's [completedCount] against [dailyTargetCount] into a discrete `0..4`
     * perceptual heatmap intensity level.
     */
    fun intensityLevelForCount(completedCount: Int, dailyTargetCount: Int): Int {
        val count = completedCount.coerceAtLeast(0)
        if (count <= 0) return 0
        val target = dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
        if (target == 1) return 4
        if (count >= target) return 4
        val ratio = count.toFloat() / target.toFloat()
        return when {
            ratio >= 0.75f -> 3
            ratio >= 0.40f -> 2
            else -> 1
        }
    }

    /**
     * Computes [HabitStats] for [habit] as of [selectedDayKey].
     *
     * Logs in [logs] may contain entries for multiple habits; entries for other habit IDs are
     * ignored safely.
     */
    fun computeStats(
        habit: Habit,
        logs: List<HabitLog>,
        selectedDayKey: StudyDayKey,
        restDayKeys: Set<StudyDayKey> = emptySet(),
        extraGraceDaysPerWeek: Int = 0,
    ): HabitStats {
        val dailyTarget = habit.dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
        val weeklyTarget = habit.targetDaysPerWeek.coerceIn(
            Habit.MIN_TARGET_DAYS_PER_WEEK,
            Habit.MAX_TARGET_DAYS_PER_WEEK,
        )
        val normalizedMask = RecurrenceMask.normalize(habit.scheduleMask).let {
            if (it == RecurrenceMask.NONE) RecurrenceMask.EVERY_DAY else it
        }
        val scheduledDaysPerWeek = RecurrenceMask.toIsoWeekdays(normalizedMask).size.coerceAtLeast(1)

        // Index this habit's logs by StudyDayKey integer value (keeping max count if duplicate entries exist).
        val countByDay = HashMap<Int, Int>()
        var totalCompletions = 0
        var earliestCompletedEpoch = Long.MAX_VALUE
        val selectedDate = selectedDayKey.toLocalDate()
        val selectedEpoch = selectedDate.toEpochDay()

        for (log in logs) {
            if (log.habitId != habit.id) continue
            val sanitized = log.completedCount.coerceAtLeast(0)
            val keyVal = log.studyDayKey.value
            val prev = countByDay[keyVal]
            if (prev == null || sanitized > prev) {
                countByDay[keyVal] = sanitized
            }
        }

        for ((dayVal, count) in countByDay) {
            if (count >= dailyTarget) {
                totalCompletions += 1
                if (dayVal <= selectedDayKey.value) {
                    val ep = StudyDayKey(dayVal).toLocalDate().toEpochDay()
                    if (ep < earliestCompletedEpoch) earliestCompletedEpoch = ep
                }
            }
        }

        val countOnSelectedDay = countByDay[selectedDayKey.value] ?: 0
        val isCompletedOnSelectedDay = countOnSelectedDay >= dailyTarget

        // 1. Weekly progress in the ISO week (Mon..Sun) containing selectedDayKey.
        val weekMonday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var completedDaysThisWeek = 0
        for (offset in 0..6) {
            val dayKey = StudyDayKey.fromLocalDate(weekMonday.plusDays(offset.toLong()))
            if ((countByDay[dayKey.value] ?: 0) >= dailyTarget) {
                completedDaysThisWeek += 1
            }
        }
        val weeklyRatio = (completedDaysThisWeek.toFloat() / weeklyTarget.toFloat()).coerceIn(0f, 1f)

        // 2. 30-day consistency ratio respecting Rest Days, weekday schedule mask, and weeklyTarget.
        var completed30 = 0
        var scheduledNonRest30 = 0
        for (offset in 0 until CONSISTENCY_WINDOW_DAYS) {
            val date = LocalDate.ofEpochDay(selectedEpoch - offset.toLong())
            val key = StudyDayKey.fromLocalDate(date)
            val completed = (countByDay[key.value] ?: 0) >= dailyTarget
            if (completed) {
                completed30 += 1
                scheduledNonRest30 += 1
            } else {
                val isRest = key in restDayKeys
                val isScheduled = RecurrenceMask.isScheduledForIsoWeekday(
                    normalizedMask,
                    date.dayOfWeek.value,
                )
                if (!isRest && isScheduled) {
                    scheduledNonRest30 += 1
                }
            }
        }

        val targetScale = (weeklyTarget.toDouble() / scheduledDaysPerWeek.toDouble()).coerceIn(0.0, 1.0)
        val expected30 = scheduledNonRest30.toDouble() * targetScale
        val consistency30DayRatio = when {
            completed30 <= 0 -> 0f
            expected30 <= 0.0 -> 1f
            else -> (completed30.toDouble() / expected30).toFloat().coerceIn(0f, 1f)
        }

        // 3. Forgiving streak respecting Rest Days, unscheduled weekdays, and weekly target flexibility.
        val forgivingStreakDays = computeForgivingStreak(
            selectedEpoch = selectedEpoch,
            earliestCompletedEpoch = earliestCompletedEpoch,
            countByDay = countByDay,
            dailyTarget = dailyTarget,
            normalizedMask = normalizedMask,
            scheduledDaysPerWeek = scheduledDaysPerWeek,
            weeklyTarget = weeklyTarget,
            restDayKeys = restDayKeys,
            extraGraceDaysPerWeek = extraGraceDaysPerWeek.coerceAtLeast(0),
        )

        return HabitStats(
            completedDaysThisWeek = completedDaysThisWeek,
            targetDaysPerWeek = weeklyTarget,
            weeklyRatio = weeklyRatio,
            consistency30DayRatio = consistency30DayRatio,
            forgivingStreakDays = forgivingStreakDays,
            totalCompletions = totalCompletions,
            isCompletedOnSelectedDay = isCompletedOnSelectedDay,
            countOnSelectedDay = countOnSelectedDay,
        )
    }

    /**
     * Builds the chronological per-habit mini heatmap ending on [endDayKey] (default: 84 days / 12 weeks).
     */
    fun buildHeatmap(
        habit: Habit,
        logs: List<HabitLog>,
        endDayKey: StudyDayKey,
        days: Int = DEFAULT_HEATMAP_DAYS,
        restDayKeys: Set<StudyDayKey> = emptySet(),
    ): List<HabitHeatmapCell> {
        val clampedDays = days.coerceAtLeast(1)
        val dailyTarget = habit.dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)

        val endEpoch = endDayKey.toLocalDate().toEpochDay()
        val startEpoch = endEpoch - (clampedDays - 1).toLong()

        val countByDay = HashMap<Int, Int>(clampedDays)
        for (log in logs) {
            if (log.habitId != habit.id) continue
            val sanitized = log.completedCount.coerceAtLeast(0)
            val keyVal = log.studyDayKey.value
            val prev = countByDay[keyVal]
            if (prev == null || sanitized > prev) {
                countByDay[keyVal] = sanitized
            }
        }

        val cells = ArrayList<HabitHeatmapCell>(clampedDays)
        for (i in 0 until clampedDays) {
            val date = LocalDate.ofEpochDay(startEpoch + i.toLong())
            val key = StudyDayKey.fromLocalDate(date)
            val count = countByDay[key.value] ?: 0
            val level = intensityLevelForCount(count, dailyTarget)
            cells.add(
                HabitHeatmapCell(
                    dayKey = key,
                    completedCount = count,
                    dailyTargetCount = dailyTarget,
                    intensityLevel = level,
                    isCompleted = count >= dailyTarget,
                    isRestDay = key in restDayKeys,
                ),
            )
        }
        return cells
    }

    /**
     * Convenience helper returning just the `0..4` intensity levels for the 12-week (84-day) mini heatmap.
     */
    fun computeHeatmapLevels(
        habit: Habit,
        logs: List<HabitLog>,
        endDayKey: StudyDayKey,
        days: Int = DEFAULT_HEATMAP_DAYS,
    ): List<Int> = buildHeatmap(
        habit = habit,
        logs = logs,
        endDayKey = endDayKey,
        days = days,
    ).map { it.intensityLevel }

    private fun computeForgivingStreak(
        selectedEpoch: Long,
        earliestCompletedEpoch: Long,
        countByDay: Map<Int, Int>,
        dailyTarget: Int,
        normalizedMask: Int,
        scheduledDaysPerWeek: Int,
        weeklyTarget: Int,
        restDayKeys: Set<StudyDayKey>,
        extraGraceDaysPerWeek: Int,
    ): Int {
        if (earliestCompletedEpoch > selectedEpoch) return 0

        // Weekly grace budget: e.g., 5x/week on EVERY_DAY allows (7 - 5) = 2 missed non-rest days per ISO week.
        val gracePerWeek = (scheduledDaysPerWeek - weeklyTarget).coerceAtLeast(0) + extraGraceDaysPerWeek

        var cursorEpoch = selectedEpoch
        val selectedDate = LocalDate.ofEpochDay(selectedEpoch)
        val selectedKey = StudyDayKey.fromLocalDate(selectedDate)
        val selectedCompleted = (countByDay[selectedKey.value] ?: 0) >= dailyTarget
        val selectedIsNeutral = selectedKey in restDayKeys ||
            !RecurrenceMask.isScheduledForIsoWeekday(normalizedMask, selectedDate.dayOfWeek.value)

        // Allow today (selectedDayKey) to remain in progress without consuming grace or breaking the streak.
        if (!selectedCompleted && !selectedIsNeutral) {
            cursorEpoch -= 1L
        }

        val graceUsedByWeek = HashMap<Long, Int>()
        var streak = 0

        while (cursorEpoch >= earliestCompletedEpoch) {
            val date = LocalDate.ofEpochDay(cursorEpoch)
            val key = StudyDayKey.fromLocalDate(date)
            val isCompleted = (countByDay[key.value] ?: 0) >= dailyTarget
            if (isCompleted) {
                streak += 1
            } else {
                val isNeutral = key in restDayKeys ||
                    !RecurrenceMask.isScheduledForIsoWeekday(normalizedMask, date.dayOfWeek.value)
                if (!isNeutral) {
                    val weekMondayEpoch = cursorEpoch - (date.dayOfWeek.value - 1).toLong()
                    val usedInWeek = (graceUsedByWeek[weekMondayEpoch] ?: 0) + 1
                    if (usedInWeek > gracePerWeek) {
                        break
                    }
                    graceUsedByWeek[weekMondayEpoch] = usedInWeek
                }
            }
            cursorEpoch -= 1L
        }

        return streak
    }
}
