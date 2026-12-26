package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import org.junit.Test

class ForgivingStreakTest {

    private fun rollup(dayKey: StudyDayKey, activeMs: Long = 3_600_000L): DailySubjectRollup =
        DailySubjectRollup(
            studyDayKey = dayKey,
            subjectId = "subj_math",
            totalActiveMs = activeMs,
            totalPausedMs = 0L,
            sessionCount = 1,
            pauseCount = 0,
            segmentCount = 1,
            longestUninterruptedMs = activeMs,
            deepWorkMs25m = if (activeMs >= 25 * 60_000L) activeMs else 0L,
            deepWorkMs45m = if (activeMs >= 45 * 60_000L) activeMs else 0L,
            microUnder10Ms = if (activeMs < 10 * 60_000L) activeMs else 0L,
            firstStartUtcMs = 1_000L,
            lastEndUtcMs = 1_000L + activeMs,
            updatedAtMs = 2_000L,
        )

    @Test
    fun singleMissedNonRestDayInIsoWeek_isForgivenWhenGraceIs1_andTracksGraceUsed() {
        // ISO Week: Mon Dec 21 .. Sun Dec 27, 2026. Anchor = Fri Dec 25.
        // Studied: Mon 21, Tue 22, [Wed 23 MISSED -> 1 grace], Thu 24, Fri 25
        val anchor = StudyDayKey(20261225)
        val rollups = listOf(
            rollup(StudyDayKey(20261221)),
            rollup(StudyDayKey(20261222)),
            rollup(StudyDayKey(20261224)),
            rollup(StudyDayKey(20261225)),
        )

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            graceDaysPerWeek = 1,
            weeklyTargetDays = 5,
        )

        // Strict streak broke on Wed -> 2 (Thu+Fri); forgiving streak bridges Wed -> 4!
        assertThat(momentum.currentStreakDays).isEqualTo(2)
        assertThat(momentum.forgivingStreakDays).isEqualTo(4)
        assertThat(momentum.graceDaysUsedThisWeek).isEqualTo(1)
        assertThat(momentum.weeklyActiveDays).isEqualTo(4)
        assertThat(momentum.weeklyTargetDays).isEqualTo(5)
        assertThat(momentum.weeklyConsistencyRatio).isWithin(1e-5f).of(0.8f)
    }

    @Test
    fun twoMissedNonRestDaysInSameWeek_breaksGrace1_butSurvivesGrace2() {
        // Mon Dec 21 studied, Tue 22 missed, Wed 23 missed, Thu 24 studied, Fri 25 studied
        val anchor = StudyDayKey(20261225)
        val rollups = listOf(
            rollup(StudyDayKey(20261221)),
            rollup(StudyDayKey(20261224)),
            rollup(StudyDayKey(20261225)),
        )

        val grace1 = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            graceDaysPerWeek = 1,
        )
        // Only Thu+Fri survive under grace=1 (Wed uses 1 grace, Tue exceeds -> breaks before Mon)
        assertThat(grace1.forgivingStreakDays).isEqualTo(2)
        assertThat(grace1.graceDaysUsedThisWeek).isEqualTo(0)

        val grace2 = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            graceDaysPerWeek = 2,
        )
        // Mon+Thu+Fri survive under grace=2 (both Tue & Wed forgiven)
        assertThat(grace2.forgivingStreakDays).isEqualTo(3)
        assertThat(grace2.graceDaysUsedThisWeek).isEqualTo(2)
    }

    @Test
    fun graceBudgetResetsAcrossIsoWeekBoundary_andRestDaysNeverConsumeGrace() {
        // Week 1 (Dec 14..20): Mon 14, Tue 15, [Wed 16 MISSED -> 1 grace W1], Thu 17, Fri 18, Sat 19, [Sun 20 REST]
        // Week 2 (Dec 21..27): Mon 21, [Tue 22 MISSED -> 1 grace W2], [Wed 23 REST], Thu 24 (anchor)
        val anchor = StudyDayKey(20261224)
        val restDays = setOf(StudyDayKey(20261220), StudyDayKey(20261223))
        val rollups = listOf(
            rollup(StudyDayKey(20261214)),
            rollup(StudyDayKey(20261215)),
            rollup(StudyDayKey(20261217)),
            rollup(StudyDayKey(20261218)),
            rollup(StudyDayKey(20261219)),
            rollup(StudyDayKey(20261221)),
            rollup(StudyDayKey(20261224)),
        )

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            restDayKeys = restDays,
            graceDaysPerWeek = 1,
            weeklyTargetDays = 6,
        )

        // Total 7 actual study days bridged seamlessly across 2 rest days + 1 grace in W1 + 1 grace in W2
        assertThat(momentum.forgivingStreakDays).isEqualTo(7)
        assertThat(momentum.graceDaysUsedThisWeek).isEqualTo(1)
        assertThat(momentum.weeklyActiveDays).isEqualTo(2)
        assertThat(momentum.weeklyConsistencyRatio).isWithin(1e-5f).of(2f / 6f)
    }

    @Test
    fun graceZeroMatchesStrictBridgedStreak_andPlannedRestMaskBridgesWithoutGrace() {
        val anchor = StudyDayKey(20261225) // Friday
        // Mon 21, Tue 22, [Wed 23 planned rest], Thu 24, Fri 25
        val rollups = listOf(
            rollup(StudyDayKey(20261221)),
            rollup(StudyDayKey(20261222)),
            rollup(StudyDayKey(20261224)),
            rollup(StudyDayKey(20261225)),
        )

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            plannedRestWeekdaysMask = RecurrenceMask.WEDNESDAY,
            graceDaysPerWeek = 0,
            weeklyTargetDays = 4,
        )

        assertThat(momentum.currentStreakDays).isEqualTo(4)
        assertThat(momentum.forgivingStreakDays).isEqualTo(4)
        assertThat(momentum.graceDaysUsedThisWeek).isEqualTo(0)
        assertThat(momentum.weeklyConsistencyRatio).isWithin(1e-5f).of(1.0f)
    }

    @Test
    fun todayInProgressDoesNotConsumeGrace_andWeeklyRatioClampsAtOne() {
        // Anchor = Sunday Dec 27 (0h studied so far today). Mon..Sat all studied (6 days), target 5.
        val anchor = StudyDayKey(20261227)
        val rollups = (21..26).map { day -> rollup(StudyDayKey(20261200 + day)) }

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            graceDaysPerWeek = 1,
            weeklyTargetDays = 5,
        )

        assertThat(momentum.forgivingStreakDays).isEqualTo(6)
        assertThat(momentum.graceDaysUsedThisWeek).isEqualTo(0)
        assertThat(momentum.weeklyActiveDays).isEqualTo(6)
        assertThat(momentum.weeklyTargetDays).isEqualTo(5)
        assertThat(momentum.weeklyConsistencyRatio).isWithin(1e-5f).of(1.0f)
    }

    @Test
    fun brandNewFirstStudyDayMidWeek_doesNotReportSpuriousGraceUsed() {
        // Never studied Mon/Tue; studied Wed Dec 23 (first ever session).
        val anchor = StudyDayKey(20261223)
        val rollups = listOf(rollup(StudyDayKey(20261223)))

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            graceDaysPerWeek = 1,
        )

        assertThat(momentum.forgivingStreakDays).isEqualTo(1)
        assertThat(momentum.graceDaysUsedThisWeek).isEqualTo(0)
    }
}
