package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DDayGoalTest {

    private fun sampleGoal(
        startDayKey: StudyDayKey = StudyDayKey(20261201),
        targetDayKey: StudyDayKey = StudyDayKey(20261226),
        targetTotalHours: Double? = 100.0,
        restMask: Int = RecurrenceMask.NONE,
    ): DDayGoal = DDayGoal(
        id = "goal-1",
        title = "USMLE Step 1",
        targetDayKey = targetDayKey,
        startDayKey = startDayKey,
        targetTotalHours = targetTotalHours,
        linkedSubjectIds = setOf("subj-1", "subj-2"),
        isPinned = true,
        isCompleted = false,
        plannedRestWeekdaysMask = restMask,
        paceWindowDays = 14,
        createdAtUtcMs = 1_000L,
        updatedAtUtcMs = 2_000L,
    )

    @Test
    fun daysRemainingFrom_andFormatCountdownLabel_coverBeforeOnAndAfterDDay() {
        val goal = sampleGoal(targetDayKey = StudyDayKey(20261226))

        // 10 days before
        assertThat(goal.daysRemainingFrom(StudyDayKey(20261216))).isEqualTo(10)
        assertThat(goal.formatCountdownLabel(StudyDayKey(20261216))).isEqualTo("D-10")

        // On D-Day
        assertThat(goal.daysRemainingFrom(StudyDayKey(20261226))).isEqualTo(0)
        assertThat(goal.formatCountdownLabel(StudyDayKey(20261226))).isEqualTo("D-Day")

        // 3 days past
        assertThat(goal.daysRemainingFrom(StudyDayKey(20261229))).isEqualTo(-3)
        assertThat(goal.formatCountdownLabel(StudyDayKey(20261229))).isEqualTo("D+3")
    }

    @Test
    fun remainingStudyDays_respectsPlannedRestWeekdaysMask() {
        // 2026-12-21 (Mon) .. 2026-12-28 (Mon) = 7 calendar days (Mon..Sun).
        // Excluding Sunday leaves 6 study days; excluding Sat+Sun leaves 5 study days.
        val noRest = sampleGoal(targetDayKey = StudyDayKey(20261228), restMask = RecurrenceMask.NONE)
        val sundayOff = sampleGoal(targetDayKey = StudyDayKey(20261228), restMask = RecurrenceMask.SUNDAY)
        val weekendsOff = sampleGoal(targetDayKey = StudyDayKey(20261228), restMask = RecurrenceMask.WEEKENDS)

        val monday = StudyDayKey(20261221)
        assertThat(noRest.remainingStudyDaysFrom(monday, includeToday = true)).isEqualTo(7)
        assertThat(sundayOff.remainingStudyDaysFrom(monday, includeToday = true)).isEqualTo(6)
        assertThat(weekendsOff.remainingStudyDaysFrom(monday, includeToday = true)).isEqualTo(5)
        assertThat(weekendsOff.remainingStudyDaysFrom(monday, includeToday = false)).isEqualTo(4)

        // Required daily pace: 20h remaining across 5 study days = 4.0h/day
        val required = weekendsOff.requiredDailyHoursFrom(monday, completedHours = 80.0, includeToday = true)
        assertThat(required).isWithin(1e-6).of(4.0)
    }

    @Test
    fun requiredDailyHoursFrom_handlesUnsetOrMetTargetsCleanly() {
        val noTarget = sampleGoal(targetTotalHours = null)
        assertThat(noTarget.requiredDailyHoursFrom(StudyDayKey(20261220), completedHours = 10.0)).isNull()

        val metTarget = sampleGoal(targetTotalHours = 50.0)
        assertThat(metTarget.requiredDailyHoursFrom(StudyDayKey(20261220), completedHours = 65.0))
            .isWithin(1e-6)
            .of(0.0)
    }
}
