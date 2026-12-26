package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerMode
import org.junit.Test

class ContextCorrelationCalculatorTest {

    private fun rollup(day: Int, subjectId: String, activeMs: Long): DailySubjectRollup =
        DailySubjectRollup(
            studyDayKey = StudyDayKey(day),
            subjectId = subjectId,
            totalActiveMs = activeMs,
            totalPausedMs = 0L,
            sessionCount = 1,
            pauseCount = 0,
            segmentCount = 1,
            longestUninterruptedMs = activeMs,
            deepWorkMs25m = activeMs,
            deepWorkMs45m = 0L,
            microUnder10Ms = 0L,
            firstStartUtcMs = 1_000L,
            lastEndUtcMs = 1_000L + activeMs,
            updatedAtMs = 2_000L,
        )

    private fun session(
        id: String,
        day: Int,
        activeMs: Long,
        feel: FocusFeel?,
        subjectId: String = "subj_math",
        deletedAtMs: Long? = null,
    ): StudySession = StudySession(
        id = id,
        subjectId = subjectId,
        timerMode = TimerMode.FLOWMODORO,
        startUtcMs = 10_000L,
        endUtcMs = 10_000L + activeMs,
        activeDurationMs = activeMs,
        longestUninterruptedMs = activeMs,
        studyDayKey = StudyDayKey(day),
        timezoneId = "UTC",
        utcOffsetMin = 0,
        createdAtMs = 10_000L,
        updatedAtMs = 10_000L,
        deletedAtMs = deletedAtMs,
        focusFeel = feel,
    )

    @Test
    fun insufficientSamples_hidesCorrelationAveragesToPreventFakeNoise() {
        // Only 1 high-energy day and 2 low-energy days -> hasEnergyInsight MUST be false!
        // Only 2 good-sleep days and 1 short-sleep day -> hasSleepInsight MUST be false!
        val rollups = listOf(
            rollup(20261221, "subj_math", 4 * 3_600_000L),
            rollup(20261222, "subj_math", 1 * 3_600_000L),
            rollup(20261223, "subj_math", 2 * 3_600_000L),
        )
        val checkIns = listOf(
            DailyCheckIn(StudyDayKey(20261221), energyLevel = 5, sleepHoursTenths = 80, updatedAtUtcMs = 1L),
            DailyCheckIn(StudyDayKey(20261222), energyLevel = 2, sleepHoursTenths = 75, updatedAtUtcMs = 1L),
            DailyCheckIn(StudyDayKey(20261223), energyLevel = 1, sleepHoursTenths = 55, updatedAtUtcMs = 1L),
            // Neutral day (energy = 3, sleep = 6.5h) must not count toward either side
            DailyCheckIn(StudyDayKey(20261224), energyLevel = 3, sleepHoursTenths = 65, updatedAtUtcMs = 1L),
        )

        val summary = ContextCorrelationCalculator.compute(
            rollups = rollups,
            checkIns = checkIns,
            sessions = emptyList(),
        )

        assertThat(summary.highEnergySampleDays).isEqualTo(1)
        assertThat(summary.lowEnergySampleDays).isEqualTo(2)
        assertThat(summary.hasEnergyInsight).isFalse()
        assertThat(summary.highEnergyAvgMs).isNull()
        assertThat(summary.lowEnergyAvgMs).isNull()
        assertThat(summary.energyDeltaPercent).isNull()

        assertThat(summary.goodSleepSampleDays).isEqualTo(2)
        assertThat(summary.shortSleepSampleDays).isEqualTo(1)
        assertThat(summary.hasSleepInsight).isFalse()
        assertThat(summary.goodSleepAvgMs).isNull()
        assertThat(summary.shortSleepAvgMs).isNull()
        assertThat(summary.sleepDeltaPercent).isNull()
    }

    @Test
    fun sufficientSamplesOnBothSides_computesExactEnergySleepAndFeelAverages() {
        val rollups = listOf(
            // High energy + Good sleep days: 4h + 2h = avg 3h
            rollup(20261221, "subj_math", 2 * 3_600_000L),
            rollup(20261221, "subj_cs", 2 * 3_600_000L), // Multi-subject same day sums to 4h
            rollup(20261222, "subj_math", 2 * 3_600_000L),
            // Low energy + Short sleep days: 1h + 0h (check-in with no study) = avg 30m? Wait: let's test 1h & 2h -> avg 1.5h
            rollup(20261223, "subj_math", 1 * 3_600_000L),
            rollup(20261224, "subj_math", 2 * 3_600_000L),
        )
        val checkIns = listOf(
            DailyCheckIn(StudyDayKey(20261221), energyLevel = 5, sleepHoursTenths = 80, updatedAtUtcMs = 1L),
            DailyCheckIn(StudyDayKey(20261222), energyLevel = 4, sleepHoursTenths = 70, updatedAtUtcMs = 1L), // exact 7.0h
            DailyCheckIn(StudyDayKey(20261223), energyLevel = 2, sleepHoursTenths = 59, updatedAtUtcMs = 1L), // < 6.0h
            DailyCheckIn(StudyDayKey(20261224), energyLevel = 1, sleepHoursTenths = 50, updatedAtUtcMs = 1L),
        )
        val sessions = listOf(
            session("s1", 20261221, 60 * 60_000L, FocusFeel.DEEP),
            session("s2", 20261222, 40 * 60_000L, FocusFeel.DEEP),
            session("s3", 20261223, 30 * 60_000L, FocusFeel.STEADY),
            session("s4", 20261224, 15 * 60_000L, FocusFeel.SCATTERED),
            session("s5", 20261224, 20 * 60_000L, null), // Untagged ignored
            session("s6", 20261224, 90 * 60_000L, FocusFeel.DEEP, deletedAtMs = 999L), // Soft-deleted ignored
        )

        val summary = ContextCorrelationCalculator.compute(
            rollups = rollups,
            checkIns = checkIns,
            sessions = sessions,
        )

        assertThat(summary.hasEnergyInsight).isTrue()
        assertThat(summary.highEnergySampleDays).isEqualTo(2)
        assertThat(summary.lowEnergySampleDays).isEqualTo(2)
        assertThat(summary.highEnergyAvgMs).isEqualTo(3 * 3_600_000L) // (4h + 2h)/2 = 3h
        assertThat(summary.lowEnergyAvgMs).isEqualTo(90 * 60_000L) // (1h + 2h)/2 = 1.5h
        assertThat(summary.energyDeltaPercent).isWithin(0.01f).of(100.0f) // +100%

        assertThat(summary.hasSleepInsight).isTrue()
        assertThat(summary.goodSleepSampleDays).isEqualTo(2)
        assertThat(summary.shortSleepSampleDays).isEqualTo(2)
        assertThat(summary.goodSleepAvgMs).isEqualTo(3 * 3_600_000L)
        assertThat(summary.shortSleepAvgMs).isEqualTo(90 * 60_000L)
        assertThat(summary.sleepDeltaPercent).isWithin(0.01f).of(100.0f)

        assertThat(summary.totalTaggedSessions).isEqualTo(4)
        val deepStat = summary.feelBreakdown.first { it.feel == FocusFeel.DEEP }
        val steadyStat = summary.feelBreakdown.first { it.feel == FocusFeel.STEADY }
        val scatteredStat = summary.feelBreakdown.first { it.feel == FocusFeel.SCATTERED }
        assertThat(deepStat.sessionCount).isEqualTo(2)
        assertThat(deepStat.averageDurationMs).isEqualTo(50 * 60_000L)
        assertThat(steadyStat.sessionCount).isEqualTo(1)
        assertThat(steadyStat.averageDurationMs).isEqualTo(30 * 60_000L)
        assertThat(scatteredStat.sessionCount).isEqualTo(1)
        assertThat(scatteredStat.averageDurationMs).isEqualTo(15 * 60_000L)
    }

    @Test
    fun focusFeelFromCode_mapsAllCodesAndHandlesNullOrUnknown() {
        assertThat(FocusFeel.fromCode(1)).isEqualTo(FocusFeel.DEEP)
        assertThat(FocusFeel.fromCode(2)).isEqualTo(FocusFeel.STEADY)
        assertThat(FocusFeel.fromCode(3)).isEqualTo(FocusFeel.SCATTERED)
        assertThat(FocusFeel.fromCode(null)).isNull()
        assertThat(FocusFeel.fromCode(99)).isNull()
    }
}
