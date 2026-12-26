package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class DayBoundarySplitterTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private val newYork: ZoneId = ZoneId.of("America/New_York")

    private fun ms(year: Int, month: Int, day: Int, hour: Int, min: Int, sec: Int = 0, zone: ZoneId = utc): Long =
        ZonedDateTime.of(year, month, day, hour, min, sec, 0, zone).toInstant().toEpochMilli()

    @Test
    fun singleDaySession_doesNotAssignSplitGroupId() {
        val start = ms(2026, 12, 26, 10, 0, zone = seoul)
        val end = ms(2026, 12, 26, 11, 0, zone = seoul)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = seoul,
            dayResetMinutes = 0,
        )

        assertThat(pieces).hasSize(1)
        val p = pieces.single()
        assertThat(p.studyDayKey.value).isEqualTo(20261226)
        assertThat(p.activeDurationMs).isEqualTo(60 * 60_000L)
        assertThat(p.pausedDurationMs).isEqualTo(0L)
        assertThat(p.pauseCount).isEqualTo(0)
        assertThat(p.longestUninterruptedMs).isEqualTo(60 * 60_000L)
        assertThat(p.effectiveLongestUninterruptedMs).isEqualTo(60 * 60_000L)
        assertThat(p.splitGroupId).isNull()
        assertThat(p.utcOffsetMin).isEqualTo(540)
    }

    @Test
    fun midnight0000Split_splitsCleanlyAndPreservesCrossBoundaryContinuity() {
        // 23:40 -> 00:30 (50m continuous uninterrupted focus crossing midnight)
        val start = ms(2026, 12, 26, 23, 40, zone = seoul)
        val midnight = ms(2026, 12, 27, 0, 0, zone = seoul)
        val end = ms(2026, 12, 27, 0, 30, zone = seoul)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = seoul,
            dayResetMinutes = 0,
            splitGroupIdProvider = { "split-midnight-1" },
        )

        assertThat(pieces).hasSize(2)
        val day1 = pieces[0]
        val day2 = pieces[1]

        assertThat(day1.studyDayKey.value).isEqualTo(20261226)
        assertThat(day1.startUtcMs).isEqualTo(start)
        assertThat(day1.endUtcMs).isEqualTo(midnight)
        assertThat(day1.activeDurationMs).isEqualTo(20 * 60_000L)
        assertThat(day1.longestUninterruptedMs).isEqualTo(20 * 60_000L)
        assertThat(day1.effectiveLongestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(day1.splitGroupId).isEqualTo("split-midnight-1")
        assertThat(day1.activeBlocks.single().continuousBlockDurationMs).isEqualTo(50 * 60_000L)

        assertThat(day2.studyDayKey.value).isEqualTo(20261227)
        assertThat(day2.startUtcMs).isEqualTo(midnight)
        assertThat(day2.endUtcMs).isEqualTo(end)
        assertThat(day2.activeDurationMs).isEqualTo(30 * 60_000L)
        assertThat(day2.longestUninterruptedMs).isEqualTo(30 * 60_000L)
        assertThat(day2.effectiveLongestUninterruptedMs).isEqualTo(50 * 60_000L)
        assertThat(day2.splitGroupId).isEqualTo("split-midnight-1")
        assertThat(day2.activeBlocks.single().continuousBlockDurationMs).isEqualTo(50 * 60_000L)

        assertThat(day1.activeDurationMs + day2.activeDurationMs).isEqualTo(50 * 60_000L)
    }

    @Test
    fun custom0400Reset_keepsMidnightContinuousAndSplitsAt0400() {
        // 23:30 on Dec 26 -> 04:20 on Dec 27 under 04:00 AM reset:
        // [23:30..04:00) = 4h30m on Dec 26; [04:00..04:20) = 20m on Dec 27.
        val start = ms(2026, 12, 26, 23, 30, zone = seoul)
        val boundary0400 = ms(2026, 12, 27, 4, 0, zone = seoul)
        val end = ms(2026, 12, 27, 4, 20, zone = seoul)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = seoul,
            dayResetMinutes = 240,
            splitGroupIdProvider = { "split-0400" },
        )

        assertThat(pieces).hasSize(2)
        assertThat(pieces[0].studyDayKey.value).isEqualTo(20261226)
        assertThat(pieces[0].endUtcMs).isEqualTo(boundary0400)
        assertThat(pieces[0].activeDurationMs).isEqualTo(270 * 60_000L)

        assertThat(pieces[1].studyDayKey.value).isEqualTo(20261227)
        assertThat(pieces[1].startUtcMs).isEqualTo(boundary0400)
        assertThat(pieces[1].activeDurationMs).isEqualTo(20 * 60_000L)

        assertThat(pieces[0].splitGroupId).isEqualTo("split-0400")
        assertThat(pieces[1].splitGroupId).isEqualTo("split-0400")
        assertThat(pieces[1].effectiveLongestUninterruptedMs).isEqualTo(290 * 60_000L)
    }

    @Test
    fun dstSpringForward_preservesExactElapsedMsAndSplitsAt0400Reset() {
        // 2026-03-08 America/New_York: 01:59:59 EST -> 03:00:00 EDT (02:00..03:00 skipped).
        // Studying from 01:30 EST (06:30 UTC) to 04:30 EDT (08:30 UTC) = EXACTLY 2 hours (120m), NOT 3h!
        val start = ms(2026, 3, 8, 1, 30, zone = newYork) // 06:30 UTC
        val reset0400 = ms(2026, 3, 8, 4, 0, zone = newYork) // 08:00 UTC (90m after start)
        val end = ms(2026, 3, 8, 4, 30, zone = newYork) // 08:30 UTC (120m after start)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = newYork,
            dayResetMinutes = 240,
            splitGroupIdProvider = { "split-dst-spring" },
        )

        assertThat(pieces).hasSize(2)
        assertThat(pieces[0].studyDayKey.value).isEqualTo(20260307)
        assertThat(pieces[0].endUtcMs).isEqualTo(reset0400)
        assertThat(pieces[0].activeDurationMs).isEqualTo(90 * 60_000L) // 01:30..02:00 EST (30m) + 03:00..04:00 EDT (60m)
        assertThat(pieces[0].utcOffsetMin).isEqualTo(-300) // EST (-05:00)

        assertThat(pieces[1].studyDayKey.value).isEqualTo(20260308)
        assertThat(pieces[1].startUtcMs).isEqualTo(reset0400)
        assertThat(pieces[1].activeDurationMs).isEqualTo(30 * 60_000L)
        assertThat(pieces[1].utcOffsetMin).isEqualTo(-240) // EDT (-04:00)

        assertThat(pieces[0].activeDurationMs + pieces[1].activeDurationMs).isEqualTo(120 * 60_000L)
        assertThat(pieces[0].effectiveLongestUninterruptedMs).isEqualTo(120 * 60_000L)
        assertThat(pieces[1].effectiveLongestUninterruptedMs).isEqualTo(120 * 60_000L)
    }

    @Test
    fun dstFallBack_preservesExactElapsedMsAcrossRepeatedHour() {
        // 2026-11-01 America/New_York: 01:00..02:00 repeats (EDT -04:00, then EST -05:00).
        // 00:30 EDT (04:30 UTC) to 04:15 EST (09:15 UTC) = 4h 45m = 285m total elapsed!
        val start = ms(2026, 11, 1, 0, 30, zone = newYork) // 04:30 UTC
        val reset0400 = ms(2026, 11, 1, 4, 0, zone = newYork) // 09:00 UTC (270m after start)
        val end = ms(2026, 11, 1, 4, 15, zone = newYork) // 09:15 UTC (285m after start)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = newYork,
            dayResetMinutes = 240,
            splitGroupIdProvider = { "split-dst-fall" },
        )

        assertThat(pieces).hasSize(2)
        assertThat(pieces[0].studyDayKey.value).isEqualTo(20261031)
        assertThat(pieces[0].activeDurationMs).isEqualTo(270 * 60_000L) // 4h30m wall-elapsed!
        assertThat(pieces[0].utcOffsetMin).isEqualTo(-240) // EDT (-04:00)

        assertThat(pieces[1].studyDayKey.value).isEqualTo(20261101)
        assertThat(pieces[1].activeDurationMs).isEqualTo(15 * 60_000L)
        assertThat(pieces[1].utcOffsetMin).isEqualTo(-300) // EST (-05:00)

        assertThat(pieces[0].activeDurationMs + pieces[1].activeDurationMs).isEqualTo(285 * 60_000L)
        assertThat(pieces[1].effectiveLongestUninterruptedMs).isEqualTo(285 * 60_000L)
    }

    @Test
    fun pauseMergeGrace15s_mergesMicroPausesWithoutInflatingActiveTime() {
        // 10:00:00 -> 10:30:15 with a 15s pause (exact grace boundary) at 10:15:00..10:15:15.
        val start = ms(2026, 12, 26, 10, 0, 0)
        val pauseStart = ms(2026, 12, 26, 10, 15, 0)
        val pauseEnd = ms(2026, 12, 26, 10, 15, 15)
        val end = ms(2026, 12, 26, 10, 30, 15)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            pauses = listOf(PauseSpan(pauseStart, pauseEnd)),
            zoneId = utc,
            pauseMergeGraceSec = 15,
        )

        val p = pieces.single()
        // Net active time stays exact (30m 00s); 15s grace pause does not create fake active seconds.
        assertThat(p.activeDurationMs).isEqualTo(30 * 60_000L)
        assertThat(p.pausedDurationMs).isEqualTo(15_000L)
        // Micro-pause <= 15s does NOT count as an interrupting pause and does NOT split the block!
        assertThat(p.pauseCount).isEqualTo(0)
        assertThat(p.activeBlocks).hasSize(1)
        assertThat(p.longestUninterruptedMs).isEqualTo(30 * 60_000L)
        // Raw pause is still preserved for lossless history.
        assertThat(p.pauses).hasSize(1)
    }

    @Test
    fun pauseExceeding15sGrace_splitsUninterruptedBlocksAndCountsInterruption() {
        // 10:00:00 -> 10:30:16 with a 16s pause (> 15s grace) at 10:15:00..10:15:16.
        val start = ms(2026, 12, 26, 10, 0, 0)
        val pauseStart = ms(2026, 12, 26, 10, 15, 0)
        val pauseEnd = ms(2026, 12, 26, 10, 15, 16)
        val end = ms(2026, 12, 26, 10, 30, 16)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            pauses = listOf(PauseSpan(pauseStart, pauseEnd)),
            zoneId = utc,
            pauseMergeGraceSec = 15,
        )

        val p = pieces.single()
        assertThat(p.activeDurationMs).isEqualTo(30 * 60_000L)
        assertThat(p.pausedDurationMs).isEqualTo(16_000L)
        assertThat(p.pauseCount).isEqualTo(1)
        assertThat(p.activeBlocks).hasSize(2)
        assertThat(p.longestUninterruptedMs).isEqualTo(15 * 60_000L)
    }

    @Test
    fun microPauseStraddlingMidnight_preservesCrossMidnightContinuity() {
        // 23:45:00 -> 00:15:10 with a 10s pause straddling midnight (23:59:55 -> 00:00:05).
        val start = ms(2026, 12, 26, 23, 45, 0)
        val pStart = ms(2026, 12, 26, 23, 59, 55)
        val pEnd = ms(2026, 12, 27, 0, 0, 5)
        val end = ms(2026, 12, 27, 0, 15, 10)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            pauses = listOf(PauseSpan(pStart, pEnd)),
            zoneId = utc,
            pauseMergeGraceSec = 15,
            splitGroupIdProvider = { "split-micro-midnight" },
        )

        assertThat(pieces).hasSize(2)
        assertThat(pieces[0].activeDurationMs).isEqualTo(14 * 60_000L + 55_000L)
        assertThat(pieces[1].activeDurationMs).isEqualTo(15 * 60_000L + 5_000L)
        assertThat(pieces[0].pauseCount).isEqualTo(0)
        assertThat(pieces[1].pauseCount).isEqualTo(0)
        // Combined continuous block across midnight = 30m 00s!
        assertThat(pieces[0].effectiveLongestUninterruptedMs).isEqualTo(30 * 60_000L)
        assertThat(pieces[1].effectiveLongestUninterruptedMs).isEqualTo(30 * 60_000L)
    }

    @Test
    fun longPauseStraddlingMidnight_clipsPauseCleanlyAndBreaksContinuity() {
        // 23:40 -> 00:25 with a 10m pause 23:55 -> 00:05 (> 15s grace).
        val start = ms(2026, 12, 26, 23, 40, 0)
        val pStart = ms(2026, 12, 26, 23, 55, 0)
        val midnight = ms(2026, 12, 27, 0, 0, 0)
        val pEnd = ms(2026, 12, 27, 0, 5, 0)
        val end = ms(2026, 12, 27, 0, 25, 0)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            pauses = listOf(PauseSpan(pStart, pEnd, PauseReason.USER_MANUAL)),
            zoneId = utc,
            pauseMergeGraceSec = 15,
            splitGroupIdProvider = { "split-long-pause" },
        )

        assertThat(pieces).hasSize(2)
        assertThat(pieces[0].activeDurationMs).isEqualTo(15 * 60_000L)
        assertThat(pieces[0].pausedDurationMs).isEqualTo(5 * 60_000L)
        assertThat(pieces[0].pauses.single()).isEqualTo(PauseSpan(pStart, midnight, PauseReason.USER_MANUAL))
        assertThat(pieces[0].effectiveLongestUninterruptedMs).isEqualTo(15 * 60_000L)

        assertThat(pieces[1].activeDurationMs).isEqualTo(20 * 60_000L)
        assertThat(pieces[1].pausedDurationMs).isEqualTo(5 * 60_000L)
        assertThat(pieces[1].pauses.single()).isEqualTo(PauseSpan(midnight, pEnd, PauseReason.USER_MANUAL))
        assertThat(pieces[1].effectiveLongestUninterruptedMs).isEqualTo(20 * 60_000L)
    }

    @Test
    fun dayEntirelyPausedAcrossMidnight_isOmittedFromSplitPieces() {
        // Studied Dec 26 23:30..23:50, then paused 23:50 -> Dec 27 00:15 (ended while paused).
        val start = ms(2026, 12, 26, 23, 30, 0)
        val pStart = ms(2026, 12, 26, 23, 50, 0)
        val end = ms(2026, 12, 27, 0, 15, 0)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            pauses = listOf(PauseSpan(pStart, end)),
            zoneId = utc,
        )

        assertThat(pieces).hasSize(1)
        assertThat(pieces.single().studyDayKey.value).isEqualTo(20261226)
        assertThat(pieces.single().activeDurationMs).isEqualTo(20 * 60_000L)
        assertThat(pieces.single().splitGroupId).isNull()
    }

    @Test
    fun existingSplitGroupId_isPreservedEvenForSinglePiece() {
        val start = ms(2026, 12, 27, 0, 0, 0)
        val end = ms(2026, 12, 27, 0, 25, 0)

        val pieces = DayBoundarySplitter.split(
            startUtcMs = start,
            endUtcMs = end,
            zoneId = utc,
            existingSplitGroupId = "existing-group-42",
        )

        assertThat(pieces).hasSize(1)
        assertThat(pieces.single().splitGroupId).isEqualTo("existing-group-42")
    }
}
