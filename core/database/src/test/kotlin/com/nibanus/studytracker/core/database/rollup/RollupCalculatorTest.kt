package com.nibanus.studytracker.core.database.rollup

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerMode
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class RollupCalculatorTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val newYork: ZoneId = ZoneId.of("America/New_York")

    private fun ms(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        min: Int,
        sec: Int = 0,
        zone: ZoneId = utc,
    ): Long = ZonedDateTime.of(year, month, day, hour, min, sec, 0, zone).toInstant().toEpochMilli()

    private fun session(
        id: String,
        subjectId: String = "subj-math",
        startUtcMs: Long,
        endUtcMs: Long,
        activeDurationMs: Long = endUtcMs - startUtcMs,
        pausedDurationMs: Long = 0L,
        pauseCount: Int = 0,
        zone: ZoneId = utc,
        dayResetMinutes: Int = 0,
        splitGroupId: String? = null,
        deletedAtMs: Long? = null,
    ): StudySessionEntity {
        val dayKey = StudyDayKey.fromInstant(startUtcMs, zone, dayResetMinutes)
        val offsetMin = zone.rules.getOffset(java.time.Instant.ofEpochMilli(startUtcMs)).totalSeconds / 60
        return StudySessionEntity(
            id = id,
            subjectId = subjectId,
            timerMode = TimerMode.STOPWATCH.name,
            startUtcMs = startUtcMs,
            endUtcMs = endUtcMs,
            activeDurationMs = activeDurationMs,
            pausedDurationMs = pausedDurationMs,
            pauseCount = pauseCount,
            longestUninterruptedMs = activeDurationMs,
            studyDayKey = dayKey.value,
            timezoneId = zone.id,
            utcOffsetMin = offsetMin,
            dayResetMinutes = dayResetMinutes,
            splitGroupId = splitGroupId,
            createdAtMs = startUtcMs,
            updatedAtMs = endUtcMs,
            deletedAtMs = deletedAtMs,
        )
    }

    @Test
    fun classifyDurationBucket_matchesAllSevenBoundaries() {
        assertThat(RollupCalculator.classifyDurationBucket(0L)).isEqualTo(0)
        assertThat(RollupCalculator.classifyDurationBucket(10 * 60_000L - 1L)).isEqualTo(0)
        assertThat(RollupCalculator.classifyDurationBucket(10 * 60_000L)).isEqualTo(1)
        assertThat(RollupCalculator.classifyDurationBucket(20 * 60_000L - 1L)).isEqualTo(1)
        assertThat(RollupCalculator.classifyDurationBucket(20 * 60_000L)).isEqualTo(2)
        assertThat(RollupCalculator.classifyDurationBucket(30 * 60_000L - 1L)).isEqualTo(2)
        assertThat(RollupCalculator.classifyDurationBucket(30 * 60_000L)).isEqualTo(3)
        assertThat(RollupCalculator.classifyDurationBucket(45 * 60_000L - 1L)).isEqualTo(3)
        assertThat(RollupCalculator.classifyDurationBucket(45 * 60_000L)).isEqualTo(4)
        assertThat(RollupCalculator.classifyDurationBucket(60 * 60_000L - 1L)).isEqualTo(4)
        assertThat(RollupCalculator.classifyDurationBucket(60 * 60_000L)).isEqualTo(5)
        assertThat(RollupCalculator.classifyDurationBucket(90 * 60_000L - 1L)).isEqualTo(5)
        assertThat(RollupCalculator.classifyDurationBucket(90 * 60_000L)).isEqualTo(6)
        assertThat(RollupCalculator.classifyDurationBucket(180 * 60_000L)).isEqualTo(6)
    }

    @Test
    fun hourlySplitting_slicesAcrossWallClockHoursWithExactTotals() {
        // 09:30 -> 11:15 UTC (105m uninterrupted = deep25 + deep45, bucket 6 = 90m+)
        val s = session(
            id = "s-1",
            startUtcMs = ms(2026, 12, 26, 9, 30),
            endUtcMs = ms(2026, 12, 26, 11, 15),
        )

        val result = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226),
            sessions = listOf(s),
            pausesBySessionId = emptyMap(),
            dayResetMinutes = 0,
            nowUtcMs = 999L,
        )

        val hourly = result.hourlyActivityRollups
        assertThat(hourly).hasSize(3)
        assertThat(hourly[0].hourOfDay).isEqualTo(9)
        assertThat(hourly[0].totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(hourly[0].deepWorkMs25m).isEqualTo(30 * 60_000L)
        assertThat(hourly[0].sessionCount).isEqualTo(1)
        assertThat(hourly[0].isoWeekday).isEqualTo(6) // 2026-12-26 is Saturday

        assertThat(hourly[1].hourOfDay).isEqualTo(10)
        assertThat(hourly[1].totalActiveMs).isEqualTo(60 * 60_000L)
        assertThat(hourly[1].deepWorkMs25m).isEqualTo(60 * 60_000L)

        assertThat(hourly[2].hourOfDay).isEqualTo(11)
        assertThat(hourly[2].totalActiveMs).isEqualTo(15 * 60_000L)
        assertThat(hourly[2].deepWorkMs25m).isEqualTo(15 * 60_000L)

        val daily = result.dailySubjectRollups.single()
        assertThat(daily.totalActiveMs).isEqualTo(105 * 60_000L)
        assertThat(daily.deepWorkMs25m).isEqualTo(105 * 60_000L)
        assertThat(daily.deepWorkMs45m).isEqualTo(105 * 60_000L)
        assertThat(daily.microUnder10Ms).isEqualTo(0L)
        assertThat(daily.longestUninterruptedMs).isEqualTo(105 * 60_000L)

        val bucket = result.dailyDurationBuckets.single()
        assertThat(bucket.bucketIdx).isEqualTo(6)
        assertThat(bucket.blockCount).isEqualTo(1)
        assertThat(bucket.totalMs).isEqualTo(105 * 60_000L)
    }

    @Test
    fun splitGroupContinuity_preservesDeepWorkLongestAndPreventsFalseMicroFragmentation() {
        // Uninterrupted 50m study session crossing midnight:
        // Day 1: 23:55 -> 24:00 (5m — would be <10m micro-fragmentation without splitGroupId!)
        // Day 2: 00:00 -> 00:45 (45m)
        // Combined uninterrupted span = 50m (>= 45m deep work, bucket 4 = 45-60m).
        val s1 = session(
            id = "s-day1",
            startUtcMs = ms(2026, 12, 26, 23, 55),
            endUtcMs = ms(2026, 12, 27, 0, 0),
            splitGroupId = "grp-midnight",
        )
        val s2 = session(
            id = "s-day2",
            startUtcMs = ms(2026, 12, 27, 0, 0),
            endUtcMs = ms(2026, 12, 27, 0, 45),
            splitGroupId = "grp-midnight",
        )

        val result = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226, 20261227),
            sessions = listOf(s1, s2),
            pausesBySessionId = emptyMap(),
            dayResetMinutes = 0,
            nowUtcMs = 1_000L,
        )

        assertThat(result.activeSegments).hasSize(2)
        val seg1 = result.activeSegments[0]
        val seg2 = result.activeSegments[1]

        assertThat(seg1.studyDayKey).isEqualTo(20261226)
        assertThat(seg1.durationMs).isEqualTo(5 * 60_000L)
        assertThat(seg1.startMinuteOfDay).isEqualTo(23 * 60 + 55)
        assertThat(seg1.endMinuteOfDay).isEqualTo(1_440)
        assertThat(seg1.isDeep25).isTrue()
        assertThat(seg1.isDeep45).isTrue()

        assertThat(seg2.studyDayKey).isEqualTo(20261227)
        assertThat(seg2.durationMs).isEqualTo(45 * 60_000L)
        assertThat(seg2.startMinuteOfDay).isEqualTo(0)
        assertThat(seg2.endMinuteOfDay).isEqualTo(45)
        assertThat(seg2.isDeep25).isTrue()
        assertThat(seg2.isDeep45).isTrue()

        val d1 = result.dailySubjectRollups.first { it.studyDayKey == 20261226 }
        val d2 = result.dailySubjectRollups.first { it.studyDayKey == 20261227 }

        assertThat(d1.totalActiveMs).isEqualTo(5 * 60_000L)
        assertThat(d1.longestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(d1.deepWorkMs25m).isEqualTo(5 * 60_000L)
        assertThat(d1.deepWorkMs45m).isEqualTo(5 * 60_000L)
        assertThat(d1.microUnder10Ms).isEqualTo(0L) // NOT falsely penalized as <10m!

        assertThat(d2.totalActiveMs).isEqualTo(45 * 60_000L)
        assertThat(d2.longestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(d2.deepWorkMs25m).isEqualTo(45 * 60_000L)
        assertThat(d2.deepWorkMs45m).isEqualTo(45 * 60_000L)

        // Both day buckets classify under bucket 4 (45-60m), with each day's exact ms contributed.
        val b1 = result.dailyDurationBuckets.first { it.studyDayKey == 20261226 }
        val b2 = result.dailyDurationBuckets.first { it.studyDayKey == 20261227 }
        assertThat(b1.bucketIdx).isEqualTo(4)
        assertThat(b1.totalMs).isEqualTo(5 * 60_000L)
        assertThat(b2.bucketIdx).isEqualTo(4)
        assertThat(b2.totalMs).isEqualTo(45 * 60_000L)

        // Rebuilding ONLY Day 1 with sibling Day 2 supplied still preserves 50m continuity without emitting Day 2.
        val day1Only = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226),
            sessions = listOf(s1, s2),
            pausesBySessionId = emptyMap(),
        )
        assertThat(day1Only.dailySubjectRollups).hasSize(1)
        assertThat(day1Only.dailySubjectRollups.single().longestUninterruptedMs).isEqualTo(50 * 60_000L)
    }

    @Test
    fun splitGroupWithClipped20sPauseAcrossMidnight_breaksContinuityAndCountsPause() {
        // 23:45..24:00 with clipped 10s pause 23:59:50..24:00:00
        // 00:00..00:15 with clipped 10s pause 00:00:00..00:00:10
        // Combined pause = 20s (> 15s grace), so blocks do NOT chain (each ~14m50s, not 29m40s!).
        val midnight = ms(2026, 12, 27, 0, 0, 0)
        val s1 = session(
            id = "s-1",
            startUtcMs = ms(2026, 12, 26, 23, 45, 0),
            endUtcMs = midnight,
            activeDurationMs = 14 * 60_000L + 50_000L,
            pausedDurationMs = 10_000L,
            pauseCount = 1,
            splitGroupId = "grp-interrupted",
        )
        val s2 = session(
            id = "s-2",
            startUtcMs = midnight,
            endUtcMs = ms(2026, 12, 27, 0, 15, 0),
            activeDurationMs = 14 * 60_000L + 50_000L,
            pausedDurationMs = 10_000L,
            pauseCount = 1,
            splitGroupId = "grp-interrupted",
        )
        val pauses = mapOf(
            "s-1" to listOf(
                SessionPauseEntity("p-1", "s-1", ms(2026, 12, 26, 23, 59, 50), midnight, 10_000L),
            ),
            "s-2" to listOf(
                SessionPauseEntity("p-2", "s-2", midnight, ms(2026, 12, 27, 0, 0, 10), 10_000L),
            ),
        )

        val result = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226, 20261227),
            sessions = listOf(s1, s2),
            pausesBySessionId = pauses,
            pauseGraceMs = 15_000L,
        )

        val d1 = result.dailySubjectRollups.first { it.studyDayKey == 20261226 }
        val d2 = result.dailySubjectRollups.first { it.studyDayKey == 20261227 }
        assertThat(d1.longestUninterruptedMs).isEqualTo(14 * 60_000L + 50_000L)
        assertThat(d1.deepWorkMs25m).isEqualTo(0L)
        assertThat(d1.pauseCount).isEqualTo(1)

        assertThat(d2.longestUninterruptedMs).isEqualTo(14 * 60_000L + 50_000L)
        assertThat(d2.deepWorkMs25m).isEqualTo(0L)
        assertThat(d2.pauseCount).isEqualTo(1)
    }

    @Test
    fun mixedBlocksWithPauseMergeGrace_computesDwr25Dwr45AndMicroFragmentationAccurately() {
        // One session 10:00:00 -> 11:36:15 with:
        // - Block A: 10:00:00 -> 10:06:00 (6m -> micro < 10m, bucket 0)
        // - Interrupting pause 1: 10:06:00 -> 10:08:00 (2m > 15s)
        // - Block B: 10:08:00 -> 10:23:00 (15m) + 15s grace pause (10:23:00..10:23:15) + 10:23:15 -> 10:38:15 (15m)
        //   => merged into ONE 30m uninterrupted block (DWR_25 = true, DWR_45 = false, bucket 3 = 30-45m)!
        // - Interrupting pause 2: 10:38:15 -> 10:46:15 (8m > 15s)
        // - Block C: 10:46:15 -> 11:36:15 (50m -> DWR_25 = true, DWR_45 = true, bucket 4 = 45-60m)
        val totalActive = (6 + 30 + 50) * 60_000L // 86m
        val totalPaused = 10 * 60_000L + 15_000L

        val s = session(
            id = "s-mixed",
            startUtcMs = ms(2026, 12, 26, 10, 0, 0),
            endUtcMs = ms(2026, 12, 26, 11, 36, 15),
            activeDurationMs = totalActive,
            pausedDurationMs = totalPaused,
            pauseCount = 2,
        )
        val pauses = mapOf(
            "s-mixed" to listOf(
                SessionPauseEntity("p1", "s-mixed", ms(2026, 12, 26, 10, 6, 0), ms(2026, 12, 26, 10, 8, 0), 120_000L),
                SessionPauseEntity("p2", "s-mixed", ms(2026, 12, 26, 10, 23, 0), ms(2026, 12, 26, 10, 23, 15), 15_000L),
                SessionPauseEntity("p3", "s-mixed", ms(2026, 12, 26, 10, 38, 15), ms(2026, 12, 26, 10, 46, 15), 480_000L),
            ),
        )

        val result = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226),
            sessions = listOf(s),
            pausesBySessionId = pauses,
            pauseGraceMs = 15_000L,
        )

        assertThat(result.activeSegments).hasSize(3)
        assertThat(result.activeSegments.map { it.durationMs }).containsExactly(
            6 * 60_000L,
            30 * 60_000L,
            50 * 60_000L,
        ).inOrder()
        assertThat(result.activeSegments.map { it.isDeep25 }).containsExactly(false, true, true).inOrder()
        assertThat(result.activeSegments.map { it.isDeep45 }).containsExactly(false, false, true).inOrder()

        val daily = result.dailySubjectRollups.single()
        assertThat(daily.totalActiveMs).isEqualTo(totalActive)
        assertThat(daily.totalPausedMs).isEqualTo(totalPaused)
        assertThat(daily.pauseCount).isEqualTo(2) // 15s grace pause excluded
        assertThat(daily.segmentCount).isEqualTo(3)
        assertThat(daily.longestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(daily.deepWorkMs25m).isEqualTo(80 * 60_000L) // 30m + 50m
        assertThat(daily.deepWorkMs45m).isEqualTo(50 * 60_000L)
        assertThat(daily.microUnder10Ms).isEqualTo(6 * 60_000L)

        // Conservation invariants: hourly sums and bucket sums match totalActiveMs to the exact ms!
        assertThat(result.hourlyActivityRollups.sumOf { it.totalActiveMs }).isEqualTo(totalActive)
        assertThat(result.hourlyActivityRollups.sumOf { it.deepWorkMs25m }).isEqualTo(80 * 60_000L)
        assertThat(result.dailyDurationBuckets.sumOf { it.totalMs }).isEqualTo(totalActive)
        assertThat(result.dailyDurationBuckets.map { it.bucketIdx }).containsExactly(0, 3, 4).inOrder()
    }

    @Test
    fun dstFallBackAndSpringForward_produceValidMinuteBoundsAndExactHourlySums() {
        // Fall-back day: 2026-11-01 America/New_York, 00:30 EDT -> 02:30 EST = 3h elapsed (180m)
        // Hour 0: 30m, Hour 1 (repeated twice): 120m, Hour 2: 30m.
        val fallSession = session(
            id = "s-fall",
            startUtcMs = ms(2026, 11, 1, 0, 30, zone = newYork),
            endUtcMs = ms(2026, 11, 1, 2, 30, zone = newYork),
            zone = newYork,
        )
        val fallRollups = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261101),
            sessions = listOf(fallSession),
            pausesBySessionId = emptyMap(),
        )
        assertThat(fallRollups.dailySubjectRollups.single().totalActiveMs).isEqualTo(180 * 60_000L)
        val fallByHour = fallRollups.hourlyActivityRollups.associate { it.hourOfDay to it.totalActiveMs }
        assertThat(fallByHour[0]).isEqualTo(30 * 60_000L)
        assertThat(fallByHour[1]).isEqualTo(120 * 60_000L)
        assertThat(fallByHour[2]).isEqualTo(30 * 60_000L)
        val fallSeg = fallRollups.activeSegments.single()
        assertThat(fallSeg.startMinuteOfDay).isIn(0..1_439)
        assertThat(fallSeg.endMinuteOfDay).isIn(1..1_440)
        assertThat(fallSeg.endMinuteOfDay).isGreaterThan(fallSeg.startMinuteOfDay)

        // Spring-forward day: 2026-03-08 America/New_York, 01:30 EST -> 03:30 EDT = 1h elapsed (60m)
        // Hour 1: 30m, Hour 2: skipped (absent), Hour 3: 30m.
        val springSession = session(
            id = "s-spring",
            startUtcMs = ms(2026, 3, 8, 1, 30, zone = newYork),
            endUtcMs = ms(2026, 3, 8, 3, 30, zone = newYork),
            zone = newYork,
        )
        val springRollups = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20260308),
            sessions = listOf(springSession),
            pausesBySessionId = emptyMap(),
        )
        assertThat(springRollups.dailySubjectRollups.single().totalActiveMs).isEqualTo(60 * 60_000L)
        val springByHour = springRollups.hourlyActivityRollups.associate { it.hourOfDay to it.totalActiveMs }
        assertThat(springByHour.keys).containsExactly(1, 3)
        assertThat(springByHour[1]).isEqualTo(30 * 60_000L)
        assertThat(springByHour[3]).isEqualTo(30 * 60_000L)
    }

    @Test
    fun softDeletedSessions_areExcludedFromRollups() {
        val active = session(
            id = "s-live",
            startUtcMs = ms(2026, 12, 26, 10, 0),
            endUtcMs = ms(2026, 12, 26, 10, 30),
        )
        val deleted = session(
            id = "s-del",
            startUtcMs = ms(2026, 12, 26, 11, 0),
            endUtcMs = ms(2026, 12, 26, 12, 0),
            deletedAtMs = ms(2026, 12, 26, 12, 5),
        )

        val result = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261226),
            sessions = listOf(active, deleted),
            pausesBySessionId = emptyMap(),
        )

        assertThat(result.dailySubjectRollups.single().totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(result.dailySubjectRollups.single().sessionCount).isEqualTo(1)
    }
}
