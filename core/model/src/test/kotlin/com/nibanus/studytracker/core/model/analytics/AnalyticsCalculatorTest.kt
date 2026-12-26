package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import java.time.LocalDate
import kotlin.random.Random
import kotlin.system.measureNanoTime
import org.junit.Test

class AnalyticsCalculatorTest {

    private val subjectMath = Subject(
        id = "subj_math",
        name = "Mathematics",
        colorSlotIndex = 0,
        colorHex = "#6BA3FF",
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )
    private val subjectChem = Subject(
        id = "subj_chem",
        name = "Organic Chemistry",
        colorSlotIndex = 1,
        colorHex = "#4FD1A5",
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )
    private val subjectLit = Subject(
        id = "subj_lit",
        name = "Literature",
        colorSlotIndex = 2,
        colorHex = "#F4B860",
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )
    private val subjectsById = mapOf(
        subjectMath.id to subjectMath,
        subjectChem.id to subjectChem,
        subjectLit.id to subjectLit,
    )

    private fun rollup(
        dayKey: StudyDayKey,
        subjectId: String,
        activeMs: Long,
        pausedMs: Long = 0L,
        sessions: Int = 1,
        pauses: Int = 0,
        segments: Int = 1,
        longestMs: Long = activeMs,
        deep25Ms: Long = if (activeMs >= 25 * 60_000L) activeMs else 0L,
        deep45Ms: Long = if (activeMs >= 45 * 60_000L) activeMs else 0L,
        micro10Ms: Long = if (activeMs < 10 * 60_000L) activeMs else 0L,
    ): DailySubjectRollup = DailySubjectRollup(
        studyDayKey = dayKey,
        subjectId = subjectId,
        totalActiveMs = activeMs,
        totalPausedMs = pausedMs,
        sessionCount = sessions,
        pauseCount = pauses,
        segmentCount = segments,
        longestUninterruptedMs = longestMs,
        deepWorkMs25m = deep25Ms,
        deepWorkMs45m = deep45Ms,
        microUnder10Ms = micro10Ms,
        firstStartUtcMs = 1_000L,
        lastEndUtcMs = 1_000L + activeMs,
        updatedAtMs = 2_000L,
    )

    // -------------------------------------------------------------------------
    // Hamilton Largest-Remainder Share Apportionment
    // -------------------------------------------------------------------------

    @Test
    fun apportionHamilton_equalThreeWaySplitSumsExactlyTo100And1000() {
        val whole = AnalyticsCalculator.apportionHamilton(listOf(100L, 100L, 100L), totalUnits = 100)
        assertThat(whole.sum()).isEqualTo(100)
        assertThat(whole).containsExactly(34, 33, 33).inOrder()

        val tenths = AnalyticsCalculator.apportionHamilton(listOf(100L, 100L, 100L), totalUnits = 1_000)
        assertThat(tenths.sum()).isEqualTo(1_000)
        assertThat(tenths).containsExactly(334, 333, 333).inOrder()
    }

    @Test
    fun apportionHamilton_sevenWayAndZeroWeightsPreserveExactSumAndZeros() {
        val weights = listOf(13L, 0L, 29L, 7L, 19L, 0L, 31L, 11L, 17L)
        val whole = AnalyticsCalculator.apportionHamilton(weights, totalUnits = 100)
        val tenths = AnalyticsCalculator.apportionHamilton(weights, totalUnits = 1_000)

        assertThat(whole.sum()).isEqualTo(100)
        assertThat(tenths.sum()).isEqualTo(1_000)
        assertThat(whole[1]).isEqualTo(0)
        assertThat(whole[5]).isEqualTo(0)
        assertThat(tenths[1]).isEqualTo(0)
        assertThat(tenths[5]).isEqualTo(0)
    }

    @Test
    fun apportionHamilton_allZeroOrEmptyReturnsZeros() {
        assertThat(AnalyticsCalculator.apportionHamilton(emptyList(), 100)).isEmpty()
        assertThat(AnalyticsCalculator.apportionHamilton(listOf(0L, 0L, 0L), 100))
            .containsExactly(0, 0, 0)
    }

    // -------------------------------------------------------------------------
    // Period Breakdown & Series (Day / Week / Month / Year)
    // -------------------------------------------------------------------------

    @Test
    fun computePeriodBreakdown_dayProduces24HourSeriesOrderedFromResetHour() {
        val day = StudyDayKey(20261226)
        val range = AnalyticsCalculator.dateRangeForPeriod(day, AnalyticsPeriod.DAY)
        val rollups = listOf(
            rollup(day, subjectMath.id, 3_600_000L),
            rollup(day, subjectChem.id, 1_800_000L),
            rollup(day, subjectLit.id, 1_800_000L),
        )
        val hourly = listOf(
            HourlyActivityRollup(day, hourOfDay = 4, isoWeekday = 6, subjectId = subjectMath.id, totalActiveMs = 1_800_000L, deepWorkMs25m = 1_800_000L, sessionCount = 1),
            HourlyActivityRollup(day, hourOfDay = 23, isoWeekday = 6, subjectId = subjectChem.id, totalActiveMs = 1_800_000L, deepWorkMs25m = 1_800_000L, sessionCount = 1),
            HourlyActivityRollup(day, hourOfDay = 2, isoWeekday = 6, subjectId = subjectLit.id, totalActiveMs = 1_800_000L, deepWorkMs25m = 1_800_000L, sessionCount = 1),
        )

        val breakdown = AnalyticsCalculator.computePeriodBreakdown(
            range = range,
            rollups = rollups,
            subjectsById = subjectsById,
            hourlyRollupsForDay = hourly,
            dayResetMinutes = 240, // 04:00 AM reset
        )

        assertThat(breakdown.totalActiveMs).isEqualTo(7_200_000L)
        assertThat(breakdown.subjectBreakdown.map { it.sharePercent }.sum()).isEqualTo(100)
        assertThat(breakdown.subjectBreakdown.map { it.shareTenthsPercent }.sum()).isEqualTo(1_000)
        assertThat(breakdown.subjectBreakdown.first().subjectId).isEqualTo(subjectMath.id)
        assertThat(breakdown.series).hasSize(24)
        assertThat(breakdown.series[0].label).isEqualTo("04")
        assertThat(breakdown.series[0].totalActiveMs).isEqualTo(1_800_000L)
        assertThat(breakdown.series[19].label).isEqualTo("23")
        assertThat(breakdown.series[19].totalActiveMs).isEqualTo(1_800_000L)
        assertThat(breakdown.series[22].label).isEqualTo("02")
        assertThat(breakdown.series[22].totalActiveMs).isEqualTo(1_800_000L)
    }

    @Test
    fun computePeriodBreakdown_weekMonthAndYearSeriesLengthsAndPriorDelta() {
        val anchor = StudyDayKey(20260215) // Feb 2026 (non-leap, 28 days)
        val weekRange = AnalyticsCalculator.dateRangeForPeriod(anchor, AnalyticsPeriod.WEEK)
        val monthRange = AnalyticsCalculator.dateRangeForPeriod(anchor, AnalyticsPeriod.MONTH)
        val yearRange = AnalyticsCalculator.dateRangeForPeriod(anchor, AnalyticsPeriod.YEAR)

        val currentRollups = listOf(
            rollup(StudyDayKey(20260209), subjectMath.id, 7_200_000L), // Mon
            rollup(StudyDayKey(20260211), subjectChem.id, 3_600_000L), // Wed
        )
        val priorRollups = listOf(
            rollup(StudyDayKey(20260202), subjectMath.id, 7_200_000L),
        )

        val week = AnalyticsCalculator.computePeriodBreakdown(
            range = weekRange,
            rollups = currentRollups,
            subjectsById = subjectsById,
            priorRollups = priorRollups,
        )
        assertThat(week.series).hasSize(7)
        assertThat(week.series.map { it.label })
            .containsExactly("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            .inOrder()
        assertThat(week.activeDays).isEqualTo(2)
        assertThat(week.deltaMs).isEqualTo(3_600_000L)
        assertThat(week.deltaPercent).isWithin(0.01f).of(50.0f)

        val month = AnalyticsCalculator.computePeriodBreakdown(
            range = monthRange,
            rollups = currentRollups,
            subjectsById = subjectsById,
        )
        assertThat(month.series).hasSize(28)

        val year = AnalyticsCalculator.computePeriodBreakdown(
            range = yearRange,
            rollups = currentRollups,
            subjectsById = subjectsById,
        )
        assertThat(year.series).hasSize(12)
        assertThat(year.series[1].label).isEqualTo("Feb")
        assertThat(year.series[1].totalActiveMs).isEqualTo(10_800_000L)
    }

    // -------------------------------------------------------------------------
    // Focus Quality (Type-7 Median & P90, DWR, Pauses/hr, Micro-Fragmentation)
    // -------------------------------------------------------------------------

    @Test
    fun computeFocusQuality_exactType7QuantilesDwrAndPauseGuard() {
        val day = StudyDayKey(20261226)
        // Segments: 5m, 15m, 30m, 50m -> total = 100m
        val durations = longArrayOf(
            5 * 60_000L,
            15 * 60_000L,
            30 * 60_000L,
            50 * 60_000L,
        )
        val rollups = listOf(
            rollup(
                dayKey = day,
                subjectId = subjectMath.id,
                activeMs = 100 * 60_000L,
                pausedMs = 6 * 60_000L,
                sessions = 2,
                pauses = 5,
                segments = 4,
                longestMs = 50 * 60_000L,
                deep25Ms = 80 * 60_000L, // 30m + 50m
                deep45Ms = 50 * 60_000L, // 50m
                micro10Ms = 5 * 60_000L, // 5m
            ),
        )

        val quality = AnalyticsCalculator.computeFocusQuality(rollups, durations)
        // Type-7 median on [5, 15, 30, 50]: r = 0.5 * 3 = 1.5 -> 15 + 0.5*(30-15) = 22.5m = 1,350,000 ms
        assertThat(quality.medianBlockMs).isEqualTo(1_350_000L)
        // Type-7 P90 on [5, 15, 30, 50]: r = 0.9 * 3 = 2.7 -> 30 + 0.7*(50-30) = 44m = 2,640,000 ms
        assertThat(quality.p90BlockMs).isEqualTo(2_640_000L)
        assertThat(quality.longestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(quality.deepWorkRatio25m).isWithin(1e-5f).of(0.80f)
        assertThat(quality.deepWorkRatio45m).isWithin(1e-5f).of(0.50f)
        assertThat(quality.microFragmentationRatio).isWithin(1e-5f).of(0.05f)
        // 5 pauses / (100/60 hr) = 3.0 pauses/hr
        assertThat(quality.pausesPerHour).isWithin(1e-4f).of(3.0f)

        // Small-denominator guard (< 15m -> pausesPerHour is null)
        val tinyQuality = AnalyticsCalculator.computeFocusQuality(
            rollups = listOf(rollup(day, subjectMath.id, activeMs = 5 * 60_000L, pauses = 2)),
            segmentDurationsMs = longArrayOf(5 * 60_000L),
        )
        assertThat(tinyQuality.pausesPerHour).isNull()
    }

    // -------------------------------------------------------------------------
    // Rolling 7d/30d Momentum, CR_30 & Rest-Day-Bridged Streaks
    // -------------------------------------------------------------------------

    @Test
    fun computeMomentum_restDayBridgesStreakWithoutInflatingAndAdjustsCr30() {
        val anchor = StudyDayKey(20261226) // Saturday
        // Study pattern ending at Dec 26:
        // Dec 21 (Mon): 2h
        // Dec 22 (Tue): 2h
        // Dec 23 (Wed): Rest Day (0h) -> bridges streak, does NOT increment!
        // Dec 24 (Thu): 2h
        // Dec 25 (Fri): 2h
        // Dec 26 (Sat): Rest Day (0h) -> bridges streak, does NOT increment!
        val restDays = setOf(StudyDayKey(20261223), StudyDayKey(20261226))
        val rollups = listOf(
            rollup(StudyDayKey(20261221), subjectMath.id, 7_200_000L),
            rollup(StudyDayKey(20261222), subjectMath.id, 7_200_000L),
            rollup(StudyDayKey(20261224), subjectMath.id, 7_200_000L),
            rollup(StudyDayKey(20261225), subjectMath.id, 7_200_000L),
        )

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
            restDayKeys = restDays,
            dailyGoalMs = 7_200_000L,
            trendWindowDays = 14,
        )

        // 4 study days bridged across 2 rest days = exact streak of 4 (NOT 6, NOT 0!)
        assertThat(momentum.currentStreakDays).isEqualTo(4)
        assertThat(momentum.longestStreakDays).isEqualTo(4)
        assertThat(momentum.currentGoalStreakDays).isEqualTo(4)
        // CR_30: 4 active days / (30 - 2 rest days) = 4 / 28
        assertThat(momentum.consistencyRate30).isWithin(1e-4f).of(4f / 28f)
        // SMA_7: (4 * 2h) / 7 = 28,800,000 / 7
        assertThat(momentum.sma7Ms).isEqualTo(28_800_000L / 7L)
        // SMA_30: (4 * 2h) / 30 = 28,800,000 / 30
        assertThat(momentum.sma30Ms).isEqualTo(28_800_000L / 30L)
        // Momentum ratio = sma7 / sma30 = 30 / 7 ≈ 4.2857
        assertThat(momentum.momentumRatio).isWithin(0.01f).of(30f / 7f)
        assertThat(momentum.trendPoints).hasSize(14)
        assertThat(momentum.trendPoints.last().isRestDay).isTrue()
    }

    @Test
    fun computeMomentum_missedNonRestDayBreaksStreakCleanly() {
        val anchor = StudyDayKey(20261226)
        // Dec 22, 23 studied; Dec 24 missed (not rest); Dec 25 missed (not rest); Dec 26 (today) 0
        val rollups = listOf(
            rollup(StudyDayKey(20261222), subjectMath.id, 3_600_000L),
            rollup(StudyDayKey(20261223), subjectMath.id, 3_600_000L),
        )
        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = anchor,
            rollups = rollups,
        )
        assertThat(momentum.currentStreakDays).isEqualTo(0)
        assertThat(momentum.longestStreakDays).isEqualTo(2)
    }

    // -------------------------------------------------------------------------
    // Contribution Calendar Heatmap (Goal-Relative & Adaptive Quartiles)
    // -------------------------------------------------------------------------

    @Test
    fun computeContributionHeatmap_goalRelativeAndAdaptiveQuartileLevels() {
        val start = StudyDayKey(20261201)
        val end = StudyDayKey(20261210)
        val goalMs = 100 * 60_000L // 100m goal
        val rollups = listOf(
            rollup(StudyDayKey(20261201), subjectMath.id, 20 * 60_000L),  // 20% -> L1
            rollup(StudyDayKey(20261202), subjectMath.id, 40 * 60_000L),  // 40% -> L2
            rollup(StudyDayKey(20261203), subjectMath.id, 80 * 60_000L),  // 80% -> L3
            rollup(StudyDayKey(20261204), subjectMath.id, 130 * 60_000L), // 130% -> L4 + bonus
            rollup(StudyDayKey(20261205), subjectChem.id, 90 * 60_000L),  // Filtered out when math-only
        )
        val restDays = setOf(StudyDayKey(20261206))

        val goalMap = AnalyticsCalculator.computeContributionHeatmap(
            startDayKey = start,
            endDayKey = end,
            rollups = rollups,
            mode = HeatmapMode.GOAL_RELATIVE,
            dailyGoalMs = goalMs,
            subjectFilterId = subjectMath.id,
            restDayKeys = restDays,
        )

        assertThat(goalMap.cells).hasSize(10)
        assertThat(goalMap.cells[0].intensityLevel).isEqualTo(1)
        assertThat(goalMap.cells[1].intensityLevel).isEqualTo(2)
        assertThat(goalMap.cells[2].intensityLevel).isEqualTo(3)
        assertThat(goalMap.cells[3].intensityLevel).isEqualTo(4)
        assertThat(goalMap.cells[3].exceedsBonusGoal).isTrue()
        assertThat(goalMap.cells[4].intensityLevel).isEqualTo(0) // Chemistry filtered out
        assertThat(goalMap.cells[5].isRestDay).isTrue()
        assertThat(goalMap.activeDaysCount).isEqualTo(4)

        val quartileMap = AnalyticsCalculator.computeContributionHeatmap(
            startDayKey = start,
            endDayKey = end,
            rollups = rollups,
            mode = HeatmapMode.ADAPTIVE_QUARTILE,
            subjectFilterId = subjectMath.id,
        )
        assertThat(quartileMap.quartileThresholdsMs).hasSize(3)
        assertThat(quartileMap.cells[0].intensityLevel).isEqualTo(1)
        assertThat(quartileMap.cells[3].intensityLevel).isEqualTo(4)
    }

    // -------------------------------------------------------------------------
    // D-Day Pace Readout
    // -------------------------------------------------------------------------

    @Test
    fun computeDDayPaceReadout_calculatesRequiredRollingPaceAndAheadBehindDelta() {
        val today = StudyDayKey(20261215)
        val goal = DDayGoal(
            id = "goal_exam",
            title = "USMLE Step 1",
            startDayKey = StudyDayKey(20261201),
            targetDayKey = StudyDayKey(20261225), // 10 days left
            targetTotalHours = 50.0,
            linkedSubjectIds = setOf(subjectMath.id),
            plannedRestWeekdaysMask = RecurrenceMask.NONE,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 1_000L,
        )

        // 7 completed days (Dec 8..14): 3h/day = 21h completed before today -> remaining = 29h / 10d = 2.9h/d required
        // Rolling 7d pace = 3.0h/d -> +0.1h/d ahead!
        val rollups = (8..14).map { dayOfMonth ->
            rollup(StudyDayKey(20261200 + dayOfMonth), subjectMath.id, 3 * 3_600_000L)
        } + rollup(StudyDayKey(20261210), subjectChem.id, 5 * 3_600_000L) // Unlinked subject ignored!

        val readout = AnalyticsCalculator.computeDDayPaceReadout(
            goal = goal,
            todayKey = today,
            rollups = rollups,
        )

        assertThat(readout).isNotNull()
        assertThat(readout!!.completedHours).isWithin(1e-6).of(21.0)
        assertThat(readout.remainingHours).isWithin(1e-6).of(29.0)
        assertThat(readout.daysLeft).isEqualTo(10)
        assertThat(readout.requiredDailyHours).isWithin(1e-6).of(2.9)
        assertThat(readout.rolling7dDailyHours).isWithin(1e-6).of(3.0)
        assertThat(readout.paceDeltaHoursPerDay).isWithin(1e-6).of(0.1)
        assertThat(readout.formattedPaceDelta).isEqualTo("+0.1h/d ahead")
        assertThat(readout.isOnTrack).isTrue()
    }

    // -------------------------------------------------------------------------
    // 3-Year Scale Performance Gate (11,000 sessions / 25,000 segments < 50 ms)
    // -------------------------------------------------------------------------

    @Test
    fun performanceGate_threeYearDataset_11000Sessions_25000Segments_under50ms() {
        val rng = Random(42)
        val endDate = LocalDate.of(2026, 12, 26)
        val startDate = endDate.minusDays(1_094) // 1,095 days = 3 full years
        val subjectIds = listOf("s0", "s1", "s2", "s3", "s4", "s5")
        val subjectsMap = subjectIds.mapIndexed { i, id ->
            id to Subject(
                id = id,
                name = "Subject $i",
                colorSlotIndex = i,
                colorHex = "#6BA3FF",
                createdAtMs = 1L,
                updatedAtMs = 1L,
            )
        }.toMap()

        val rollups = ArrayList<DailySubjectRollup>(4_400)
        val segmentDurations = LongArray(25_000)
        var totalSessions = 0
        var segIdx = 0

        for (d in 0 until 1_095) {
            val dayKey = StudyDayKey.fromLocalDate(startDate.plusDays(d.toLong()))
            // ~4 subject rollups/day across ~10 sessions/day => ~11,000 sessions over 3 years
            val subjectsToday = if (d % 14 == 0) 0 else 4
            for (k in 0 until subjectsToday) {
                val sid = subjectIds[(d + k) % subjectIds.size]
                val sess = 3 // ~12 sessions/active day => ~12,000+ sessions over 3 years
                val activeMs = (20 + rng.nextInt(90)) * 60_000L
                val segCount = 2 + rng.nextInt(3)
                rollups.add(
                    rollup(
                        dayKey = dayKey,
                        subjectId = sid,
                        activeMs = activeMs,
                        pausedMs = rng.nextInt(5) * 60_000L,
                        sessions = sess,
                        pauses = rng.nextInt(3),
                        segments = segCount,
                        longestMs = (25 + rng.nextInt(55)) * 60_000L,
                        deep25Ms = (activeMs * 7) / 10,
                        deep45Ms = (activeMs * 4) / 10,
                        micro10Ms = activeMs / 10,
                    ),
                )
                totalSessions += sess
            }
            while (segIdx < 25_000 && segIdx < ((d + 1) * 25_000) / 1_095) {
                segmentDurations[segIdx++] = (5 + rng.nextInt(85)) * 60_000L
            }
        }
        // SQLite Q5 returns segment durations already sorted ascending
        segmentDurations.sort()

        assertThat(totalSessions).isAtLeast(11_000)
        assertThat(segmentDurations.size).isEqualTo(25_000)

        val anchorKey = StudyDayKey.fromLocalDate(endDate)
        val yearRange = AnalyticsCalculator.dateRangeForPeriod(anchorKey, AnalyticsPeriod.YEAR)
        val goal = DDayGoal(
            id = "goal_perf",
            title = "Bar Exam",
            startDayKey = StudyDayKey.fromLocalDate(endDate.minusDays(180)),
            targetDayKey = StudyDayKey.fromLocalDate(endDate.plusDays(60)),
            targetTotalHours = 600.0,
            createdAtUtcMs = 1L,
            updatedAtUtcMs = 1L,
        )

        // Warm up JIT once before measuring
        repeat(3) {
            AnalyticsCalculator.computePeriodBreakdown(yearRange, rollups, subjectsMap)
            AnalyticsCalculator.computeContributionHeatmap(
                StudyDayKey.fromLocalDate(endDate.minusDays(364)),
                anchorKey,
                rollups,
                mode = HeatmapMode.ADAPTIVE_QUARTILE,
            )
            AnalyticsCalculator.computeFocusQuality(rollups, segmentDurations)
            AnalyticsCalculator.computeMomentum(anchorKey, rollups)
            AnalyticsCalculator.computeDDayPaceReadout(goal, anchorKey, rollups)
        }

        // Measure full Analytics Hub computation pass
        var elapsedNs = 0L
        var breakdownResult: PeriodBreakdown? = null
        var focusResult: FocusQualityMetrics? = null
        var momentumResult: MomentumMetrics? = null
        elapsedNs = measureNanoTime {
            breakdownResult = AnalyticsCalculator.computePeriodBreakdown(yearRange, rollups, subjectsMap)
            AnalyticsCalculator.computeContributionHeatmap(
                StudyDayKey.fromLocalDate(endDate.minusDays(364)),
                anchorKey,
                rollups,
                mode = HeatmapMode.ADAPTIVE_QUARTILE,
            )
            focusResult = AnalyticsCalculator.computeFocusQuality(rollups, segmentDurations)
            momentumResult = AnalyticsCalculator.computeMomentum(anchorKey, rollups)
            AnalyticsCalculator.computeDDayPaceReadout(goal, anchorKey, rollups)
        }

        val elapsedMs = elapsedNs / 1_000_000.0
        println("AnalyticsCalculator 3-year ($totalSessions sessions, 25,000 segments) full pass: ${"%.2f".format(elapsedMs)} ms")

        assertThat(breakdownResult!!.subjectBreakdown.sumOf { it.sharePercent }).isEqualTo(100)
        assertThat(focusResult!!.totalSegments).isEqualTo(25_000)
        assertThat(momentumResult!!.trendPoints).hasSize(30)
        assertThat(elapsedMs).isLessThan(50.0)
    }
}
