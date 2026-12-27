package com.nibanus.studytracker.core.model.habit

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import org.junit.Test

class HabitCalculatorTest {

    private fun habit(
        id: String = "hab_1",
        title: String = "Daily Reading",
        targetDaysPerWeek: Int = 7,
        scheduleMask: Int = RecurrenceMask.EVERY_DAY,
        dailyTargetCount: Int = 1,
    ): Habit = Habit(
        id = id,
        title = title,
        colorSlotIndex = 2,
        icon = HabitIcon.BOOK,
        targetDaysPerWeek = targetDaysPerWeek,
        scheduleMask = scheduleMask,
        dailyTargetCount = dailyTargetCount,
        createdAtUtcMs = 1_000L,
        updatedAtUtcMs = 1_000L,
    )

    private fun log(
        dayKey: StudyDayKey,
        count: Int = 1,
        habitId: String = "hab_1",
    ): HabitLog = HabitLog(
        habitId = habitId,
        studyDayKey = dayKey,
        completedCount = count,
        updatedAtUtcMs = 2_000L,
    )

    @Test
    fun habitIconFromKey_resolvesAllEntriesCaseInsensitivelyAndFallsBackToCheck() {
        for (icon in HabitIcon.entries) {
            assertThat(HabitIcon.fromKey(icon.name)).isEqualTo(icon)
            assertThat(HabitIcon.fromKey(icon.name.lowercase())).isEqualTo(icon)
        }
        assertThat(HabitIcon.fromKey("  water  ")).isEqualTo(HabitIcon.WATER)
        assertThat(HabitIcon.fromKey("unknown_key")).isEqualTo(HabitIcon.CHECK)
        assertThat(HabitIcon.fromKey("")).isEqualTo(HabitIcon.CHECK)
        assertThat(HabitIcon.fromKey(null)).isEqualTo(HabitIcon.CHECK)
    }

    @Test
    fun flexibleFiveDaysPerWeek_computesWeeklyRatioForgivingStreakAndConsistency() {
        // 5x/week flexible habit (allows 2 missed non-rest days per ISO week)
        val h = habit(targetDaysPerWeek = 5, scheduleMask = RecurrenceMask.EVERY_DAY)

        // Week 1: Mon 2026-12-14 .. Sun 2026-12-20 -> completed Mon, Tue, Thu, Fri, Sat (5/5; missed Wed, Sun)
        // Week 2: Mon 2026-12-21 .. Sun 2026-12-27 -> completed Mon, Tue, Wed, Fri, Sat (5/5; missed Thu, evaluating Sun)
        val logs = listOf(
            log(StudyDayKey(20261214)),
            log(StudyDayKey(20261215)),
            log(StudyDayKey(20261217)),
            log(StudyDayKey(20261218)),
            log(StudyDayKey(20261219)),
            log(StudyDayKey(20261221)),
            log(StudyDayKey(20261222)),
            log(StudyDayKey(20261223)),
            log(StudyDayKey(20261225)),
            log(StudyDayKey(20261226)),
        )

        // Evaluate on Sunday 2026-12-27 (not yet completed today)
        val stats = HabitCalculator.computeStats(
            habit = h,
            logs = logs,
            selectedDayKey = StudyDayKey(20261227),
        )

        assertThat(stats.completedDaysThisWeek).isEqualTo(5)
        assertThat(stats.targetDaysPerWeek).isEqualTo(5)
        assertThat(stats.weeklyRatio).isWithin(1e-4f).of(1.0f)
        assertThat(stats.isCompletedOnSelectedDay).isFalse()
        assertThat(stats.countOnSelectedDay).isEqualTo(0)
        assertThat(stats.totalCompletions).isEqualTo(10)
        // Both weeks met 5/7 -> forgiving streak bridges all 10 completed days across both weeks!
        assertThat(stats.forgivingStreakDays).isEqualTo(10)
        // 10 completions out of expected (30 * 5 / 7 = 21.428) ~= 0.4667
        assertThat(stats.consistency30DayRatio).isWithin(0.01f).of(10f / (30f * 5f / 7f))
    }

    @Test
    fun forgivingStreak_breaksWhenWeeklyMissedDaysExceedAllowance_andBridgesRestDays() {
        val h = habit(targetDaysPerWeek = 5, scheduleMask = RecurrenceMask.EVERY_DAY)
        // Week 1: Mon..Fri completed (5 days)
        // Week 2: Missed Mon, Tue, Wed (3 misses > 2 allowed for 5x/week), completed Thu, Fri, Sat
        val logs = listOf(
            log(StudyDayKey(20261214)),
            log(StudyDayKey(20261215)),
            log(StudyDayKey(20261216)),
            log(StudyDayKey(20261217)),
            log(StudyDayKey(20261218)),
            // Week 2: Mon 21, Tue 22, Wed 23 missed; Thu 24, Fri 25, Sat 26 done
            log(StudyDayKey(20261224)),
            log(StudyDayKey(20261225)),
            log(StudyDayKey(20261226)),
        )

        // Without Rest Day: 3 misses in Week 2 breaks bridge to Week 1 -> streak is 3 (Thu..Sat)
        val broken = HabitCalculator.computeStats(
            habit = h,
            logs = logs,
            selectedDayKey = StudyDayKey(20261226),
        )
        assertThat(broken.forgivingStreakDays).isEqualTo(3)
        assertThat(broken.completedDaysThisWeek).isEqualTo(3)
        assertThat(broken.weeklyRatio).isWithin(1e-4f).of(0.6f)

        // With Wednesday 2026-12-23 marked as a Rest Day: only 2 non-rest misses in Week 2 (<= 2)
        // -> Rest Day acts as neutral bridge and full 8-day streak across both weeks stays alive!
        val bridged = HabitCalculator.computeStats(
            habit = h,
            logs = logs,
            selectedDayKey = StudyDayKey(20261226),
            restDayKeys = setOf(StudyDayKey(20261223)),
        )
        assertThat(bridged.forgivingStreakDays).isEqualTo(8)
    }

    @Test
    fun multiCountHabit_stepsZeroToEightAndWrapsOnTap_andMapsHeatmapLevels() {
        val waterHabit = habit(
            id = "hab_water",
            title = "Drink Water",
            targetDaysPerWeek = 7,
            dailyTargetCount = 8,
        )

        // Tap progression: 0 -> 1 -> 2 -> ... -> 8 -> 0
        var count = 0
        for (expected in 1..8) {
            count = HabitCalculator.nextCountOnTap(count, waterHabit.dailyTargetCount)
            assertThat(count).isEqualTo(expected)
        }
        assertThat(HabitCalculator.nextCountOnTap(8, waterHabit.dailyTargetCount)).isEqualTo(0)

        // Boolean habit toggle: 0 -> 1 -> 0
        assertThat(HabitCalculator.nextCountOnTap(0, 1)).isEqualTo(1)
        assertThat(HabitCalculator.nextCountOnTap(1, 1)).isEqualTo(0)

        // Partial count (5/8) is NOT yet completed; full count (8/8) IS completed
        val partialLogs = listOf(log(StudyDayKey(20261226), count = 5, habitId = waterHabit.id))
        val partialStats = HabitCalculator.computeStats(
            habit = waterHabit,
            logs = partialLogs,
            selectedDayKey = StudyDayKey(20261226),
        )
        assertThat(partialStats.countOnSelectedDay).isEqualTo(5)
        assertThat(partialStats.isCompletedOnSelectedDay).isFalse()
        assertThat(partialStats.completedDaysThisWeek).isEqualTo(0)
        assertThat(partialStats.totalCompletions).isEqualTo(0)

        val fullLogs = listOf(log(StudyDayKey(20261226), count = 8, habitId = waterHabit.id))
        val fullStats = HabitCalculator.computeStats(
            habit = waterHabit,
            logs = fullLogs,
            selectedDayKey = StudyDayKey(20261226),
        )
        assertThat(fullStats.countOnSelectedDay).isEqualTo(8)
        assertThat(fullStats.isCompletedOnSelectedDay).isTrue()
        assertThat(fullStats.completedDaysThisWeek).isEqualTo(1)
        assertThat(fullStats.totalCompletions).isEqualTo(1)

        // Intensity levels 0..4 for dailyTargetCount = 8
        assertThat(HabitCalculator.intensityLevelForCount(0, 8)).isEqualTo(0)
        assertThat(HabitCalculator.intensityLevelForCount(1, 8)).isEqualTo(1)
        assertThat(HabitCalculator.intensityLevelForCount(3, 8)).isEqualTo(1)
        assertThat(HabitCalculator.intensityLevelForCount(4, 8)).isEqualTo(2)
        assertThat(HabitCalculator.intensityLevelForCount(6, 8)).isEqualTo(3)
        assertThat(HabitCalculator.intensityLevelForCount(8, 8)).isEqualTo(4)
        assertThat(HabitCalculator.intensityLevelForCount(10, 8)).isEqualTo(4)
    }

    @Test
    fun buildHeatmap_returns84ChronologicalDaysWithPerHabitLevelsAndRestMarkers() {
        val waterHabit = habit(id = "hab_water", dailyTargetCount = 8)
        val endDay = StudyDayKey(20261226)
        val logs = listOf(
            log(endDay.minusDays(83), count = 8, habitId = waterHabit.id), // day 0 -> level 4
            log(endDay.minusDays(2), count = 2, habitId = waterHabit.id),  // level 1
            log(endDay.minusDays(1), count = 6, habitId = waterHabit.id),  // level 3
            log(endDay, count = 8, habitId = waterHabit.id),               // level 4
            // Log for another habit must be ignored!
            log(endDay.minusDays(3), count = 8, habitId = "other_habit"),
        )

        val cells = HabitCalculator.buildHeatmap(
            habit = waterHabit,
            logs = logs,
            endDayKey = endDay,
            restDayKeys = setOf(endDay.minusDays(4)),
        )

        assertThat(cells).hasSize(84)
        assertThat(cells.first().dayKey).isEqualTo(endDay.minusDays(83))
        assertThat(cells.last().dayKey).isEqualTo(endDay)

        assertThat(cells[0].intensityLevel).isEqualTo(4)
        assertThat(cells[0].isCompleted).isTrue()
        assertThat(cells[79].isRestDay).isTrue()
        assertThat(cells[80].intensityLevel).isEqualTo(0) // other habit ignored
        assertThat(cells[81].intensityLevel).isEqualTo(1)
        assertThat(cells[81].isCompleted).isFalse()
        assertThat(cells[82].intensityLevel).isEqualTo(3)
        assertThat(cells[83].intensityLevel).isEqualTo(4)
        assertThat(cells[83].isCompleted).isTrue()

        val levels = HabitCalculator.computeHeatmapLevels(
            habit = waterHabit,
            logs = logs,
            endDayKey = endDay,
        )
        assertThat(levels).hasSize(84)
        assertThat(levels.last()).isEqualTo(4)
    }

    @Test
    fun weekdayScheduleMask_treatsWeekendsAsNeutralAndComputesExact30DayConsistency() {
        val weekdayHabit = habit(
            id = "hab_weekdays",
            targetDaysPerWeek = 5,
            scheduleMask = RecurrenceMask.WEEKDAYS,
        )
        // Mark every single weekday over a 30-day span ending Friday 2026-12-25
        val endDay = StudyDayKey(20261225)
        val logs = (0L until 30L).mapNotNull { offset ->
            val key = endDay.minusDays(offset)
            if (RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKDAYS, key)) {
                log(key, count = 1, habitId = weekdayHabit.id)
            } else {
                null
            }
        }

        val stats = HabitCalculator.computeStats(
            habit = weekdayHabit,
            logs = logs,
            selectedDayKey = endDay,
        )

        assertThat(stats.completedDaysThisWeek).isEqualTo(5)
        assertThat(stats.weeklyRatio).isWithin(1e-4f).of(1.0f)
        assertThat(stats.consistency30DayRatio).isWithin(1e-4f).of(1.0f)
        assertThat(stats.forgivingStreakDays).isEqualTo(logs.size)
    }
}
