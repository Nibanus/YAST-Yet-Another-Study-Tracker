package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class TimelineGridCalculatorTest {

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

    private fun segment(
        sessionId: String,
        subjectId: String,
        dayKey: StudyDayKey,
        startUtcMs: Long,
        endUtcMs: Long,
    ): ActiveSegment = ActiveSegment(
        sessionId = sessionId,
        subjectId = subjectId,
        studyDayKey = dayKey,
        startUtcMs = startUtcMs,
        endUtcMs = endUtcMs,
        durationMs = endUtcMs - startUtcMs,
        startMinuteOfDay = 0,
        endMinuteOfDay = 1,
        isDeep25 = (endUtcMs - startUtcMs) >= TimerDefaults.DEEP_WORK_THRESHOLD_25M_MS,
        isDeep45 = (endUtcMs - startUtcMs) >= TimerDefaults.DEEP_WORK_THRESHOLD_45M_MS,
    )

    @Test
    fun proportionalTenMinuteCells_fillExactStartEndFractionsAndConservation() {
        // 09:03 -> 09:08 (5m inside 09:00..09:10 cell -> startFraction=0.3, endFraction=0.8, fraction=0.5)
        // 09:15 -> 09:35 (5m in slot 1 [0.5..1.0], 10m in slot 2 [0.0..1.0], 5m in slot 3 [0.0..0.5])
        val dayKey = StudyDayKey(20261226)
        val seg1 = segment("s1", "math", dayKey, ms(2026, 12, 26, 9, 3), ms(2026, 12, 26, 9, 8))
        val seg2 = segment("s2", "phys", dayKey, ms(2026, 12, 26, 9, 15), ms(2026, 12, 26, 9, 35))

        val grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = dayKey,
            activeSegments = listOf(seg1, seg2),
            zoneId = utc,
            dayResetMinutes = 0,
        )

        assertThat(grid.rows).hasSize(24)
        assertThat(grid.dayDurationMinutes).isEqualTo(1_440)
        assertThat(grid.totalActiveMs).isEqualTo(25 * 60_000L)

        val cell0900 = grid.cellAt(logicalHourIndex = 9, slotIndex = 0)
        assertThat(cell0900.isOccupied).isTrue()
        assertThat(cell0900.slices).hasSize(1)
        val s0 = cell0900.slices.single()
        assertThat(s0.subjectId).isEqualTo("math")
        assertThat(s0.sessionId).isEqualTo("s1")
        assertThat(s0.durationMs).isEqualTo(5 * 60_000L)
        assertThat(s0.fraction).isWithin(1e-4f).of(0.5f)
        assertThat(s0.startFraction).isWithin(1e-4f).of(0.3f)
        assertThat(s0.endFraction).isWithin(1e-4f).of(0.8f)

        val cell0910 = grid.cellAt(9, 1)
        assertThat(cell0910.slices.single().startFraction).isWithin(1e-4f).of(0.5f)
        assertThat(cell0910.slices.single().endFraction).isWithin(1e-4f).of(1.0f)

        val cell0920 = grid.cellAt(9, 2)
        assertThat(cell0920.slices.single().fraction).isWithin(1e-4f).of(1.0f)

        val cell0930 = grid.cellAt(9, 3)
        assertThat(cell0930.slices.single().startFraction).isWithin(1e-4f).of(0.0f)
        assertThat(cell0930.slices.single().endFraction).isWithin(1e-4f).of(0.5f)
    }

    @Test
    fun multiSubjectSequentialAndOverlappingInsideOneCell_preserveOrderAndFractionSumAtMostOne() {
        val dayKey = StudyDayKey(20261226)

        // Case A: sequential switch inside 10:00..10:10 -> Math (0..4m) then CS (4..10m)
        val seqMath = segment("s-a", "math", dayKey, ms(2026, 12, 26, 10, 0), ms(2026, 12, 26, 10, 4))
        val seqCs = segment("s-b", "cs", dayKey, ms(2026, 12, 26, 10, 4), ms(2026, 12, 26, 10, 10))

        // Case B: overlapping manual entries inside 11:00..11:10 -> Math (0..8m) + Phys (4..10m) = 14m > 10m
        val ovMath = segment("s-c", "math", dayKey, ms(2026, 12, 26, 11, 0), ms(2026, 12, 26, 11, 8))
        val ovPhys = segment("s-d", "phys", dayKey, ms(2026, 12, 26, 11, 4), ms(2026, 12, 26, 11, 10))

        val grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = dayKey,
            activeSegments = listOf(seqMath, seqCs, ovMath, ovPhys),
            zoneId = utc,
            dayResetMinutes = 0,
        )

        val seqCell = grid.cellAt(10, 0)
        assertThat(seqCell.slices.map { it.subjectId }).containsExactly("math", "cs").inOrder()
        assertThat(seqCell.slices[0].fraction).isWithin(1e-4f).of(0.4f)
        assertThat(seqCell.slices[1].fraction).isWithin(1e-4f).of(0.6f)
        assertThat(seqCell.slices.fold(0f) { acc, s -> acc + s.fraction }).isAtMost(1.0f)

        val ovCell = grid.cellAt(11, 0)
        assertThat(ovCell.slices.map { it.subjectId }).containsExactly("math", "phys").inOrder()
        assertThat(ovCell.slices[0].durationMs).isEqualTo(8 * 60_000L)
        assertThat(ovCell.slices[1].durationMs).isEqualTo(6 * 60_000L)
        val ovSum = ovCell.slices.fold(0f) { acc, s -> acc + s.fraction }
        assertThat(ovSum).isAtMost(1.0f)
        assertThat(ovSum).isWithin(1e-4f).of(1.0f)
        assertThat(ovCell.slices[0].fraction).isWithin(1e-4f).of(8f / 14f)
        assertThat(ovCell.slices[1].fraction).isWithin(1e-4f).of(6f / 14f)
    }

    @Test
    fun custom0400DayResetShift_anchorsRow0At0400AndPlacesLateNightAfterMidnightAtEndOfDay() {
        // Logical day 2026-12-26 with 04:00 reset spans 2026-12-26 04:00 .. 2026-12-27 04:00.
        // Study at 2026-12-27 01:10..01:30 must land in logical row 21 (wall hour 01), slots 1 & 2!
        val dayKey = StudyDayKey(20261226)
        val earlyMorning = segment("s-early", "math", dayKey, ms(2026, 12, 26, 4, 20), ms(2026, 12, 26, 4, 30))
        val lateNight = segment("s-late", "cs", dayKey, ms(2026, 12, 27, 1, 10), ms(2026, 12, 27, 1, 30))

        val grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = dayKey,
            activeSegments = listOf(earlyMorning, lateNight),
            zoneId = utc,
            dayResetMinutes = 240,
        )

        assertThat(grid.rows[0].displayHourLabel).isEqualTo("04")
        assertThat(grid.rows[0].wallClockHour).isEqualTo(4)
        assertThat(grid.rows[20].displayHourLabel).isEqualTo("00")
        assertThat(grid.rows[21].displayHourLabel).isEqualTo("01")
        assertThat(grid.rows[23].displayHourLabel).isEqualTo("03")

        assertThat(grid.cellAt(0, 2).slices.single().subjectId).isEqualTo("math")
        assertThat(grid.cellAt(21, 1).slices.single().subjectId).isEqualTo("cs")
        assertThat(grid.cellAt(21, 2).slices.single().subjectId).isEqualTo("cs")
        assertThat(grid.totalActiveMs).isEqualTo(30 * 60_000L)
    }

    @Test
    fun halfHourDayResetShift_advancesCellWallClockHourAcrossSlot3AndMidnightBoundary() {
        // Logical day 2026-12-26 with 03:30 reset (dayResetMinutes = 210) spans
        // 2026-12-26 03:30 .. 2026-12-27 03:30.
        val dayKey = StudyDayKey(20261226)
        val segAcrossHour = segment("s-1", "math", dayKey, ms(2026, 12, 26, 3, 55), ms(2026, 12, 26, 4, 15))
        val segAcrossMidnight = segment("s-2", "cs", dayKey, ms(2026, 12, 26, 23, 55), ms(2026, 12, 27, 0, 15))

        val grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = dayKey,
            activeSegments = listOf(segAcrossHour, segAcrossMidnight),
            zoneId = utc,
            dayResetMinutes = 210,
        )

        // Row 0 ("03:30"): slots 0..2 are 03:30..03:50; slots 3..5 advance cleanly to 04:00..04:20!
        val row0 = grid.rows[0]
        assertThat(row0.displayHourLabel).isEqualTo("03:30")
        assertThat(row0.cells.map { it.wallClockHour to it.startMinuteOffset }).containsExactly(
            3 to 30,
            3 to 40,
            3 to 50,
            4 to 0,
            4 to 10,
            4 to 20,
        ).inOrder()
        assertThat(row0.cells[2].slices.single().startFraction).isWithin(1e-4f).of(0.5f)
        assertThat(row0.cells[3].slices.single().fraction).isWithin(1e-4f).of(1.0f)
        assertThat(row0.cells[4].slices.single().endFraction).isWithin(1e-4f).of(0.5f)

        // Row 20 ("23:30"): slots 0..2 are 23:30..23:50; slots 3..5 wrap cleanly to 00:00..00:20!
        val row20 = grid.rows[20]
        assertThat(row20.displayHourLabel).isEqualTo("23:30")
        assertThat(row20.cells.map { it.wallClockHour to it.startMinuteOffset }).containsExactly(
            23 to 30,
            23 to 40,
            23 to 50,
            0 to 0,
            0 to 10,
            0 to 20,
        ).inOrder()
        assertThat(row20.cells[2].slices.single().subjectId).isEqualTo("cs")
        assertThat(row20.cells[3].slices.single().subjectId).isEqualTo("cs")
        assertThat(row20.cells[4].slices.single().subjectId).isEqualTo("cs")
        assertThat(grid.totalActiveMs).isEqualTo(40 * 60_000L)

        // Half-hour reset on DST spring-forward (2026-03-08 America/New_York, 00:30 reset):
        // Row 1 ("01:30") has slots 0..2 valid (01:30..01:50) and slots 3..5 in DST gap (02:00..02:20).
        val springHalfHourGrid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = StudyDayKey(20260308),
            activeSegments = emptyList(),
            zoneId = newYork,
            dayResetMinutes = 30,
        )
        assertThat(springHalfHourGrid.rows[1].cells.map { it.isDstGap })
            .containsExactly(false, false, false, true, true, true)
            .inOrder()
        assertThat(springHalfHourGrid.rows[2].cells.map { it.isDstGap })
            .containsExactly(true, true, true, false, false, false)
            .inOrder()
    }

    @Test
    fun dst23hSpringForwardAnd25hFallBack_preserveExactDurationAndNormalizedTimelineBounds() {
        // 1) Spring-forward 2026-03-08 America/New_York (23h = 1380m): 01:30 EST -> 03:30 EDT = 60m elapsed.
        val springDay = StudyDayKey(20260308)
        val springStart = ms(2026, 3, 8, 1, 30, zone = newYork)
        val springEnd = ms(2026, 3, 8, 3, 30, zone = newYork)
        val springSeg = segment("s-spring", "math", springDay, springStart, springEnd)

        val springGrid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = springDay,
            activeSegments = listOf(springSeg),
            zoneId = newYork,
            dayResetMinutes = 0,
        )
        assertThat(springGrid.dayDurationMinutes).isEqualTo(1_380)
        assertThat(springGrid.totalActiveMs).isEqualTo(60 * 60_000L)
        assertThat(springGrid.rows[1].totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(springGrid.rows[2].isDstGap).isTrue()
        assertThat(springGrid.rows[2].totalActiveMs).isEqualTo(0L)
        assertThat(springGrid.rows[3].totalActiveMs).isEqualTo(30 * 60_000L)

        val springLayout = TimelineGridCalculator.computeTimelineLayoutFromSegments(
            studyDayKey = springDay,
            activeSegments = listOf(springSeg),
            zoneId = newYork,
            dayResetMinutes = 0,
        )
        assertThat(springLayout.dayDurationMinutes).isEqualTo(1_380)
        assertThat(springLayout.dstGapStartMinute).isEqualTo(120)
        val springBlock = springLayout.blocks.single()
        assertThat(springBlock.startMinuteOfLogicalDay).isWithin(1e-3f).of(90f)
        assertThat(springBlock.endMinuteOfLogicalDay).isWithin(1e-3f).of(150f)

        // 2) Fall-back 2026-11-01 America/New_York (25h = 1500m): 00:30 EDT -> 02:30 EST = 180m elapsed.
        val fallDay = StudyDayKey(20261101)
        val fallStart = ms(2026, 11, 1, 0, 30, zone = newYork)
        val fallEnd = ms(2026, 11, 1, 2, 30, zone = newYork)
        val fallSeg = segment("s-fall", "phys", fallDay, fallStart, fallEnd)

        val fallGrid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = fallDay,
            activeSegments = listOf(fallSeg),
            zoneId = newYork,
            dayResetMinutes = 0,
        )
        assertThat(fallGrid.dayDurationMinutes).isEqualTo(1_500)
        assertThat(fallGrid.totalActiveMs).isEqualTo(180 * 60_000L)
        assertThat(fallGrid.rows[0].totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(fallGrid.rows[1].isDstRepeated).isTrue()
        assertThat(fallGrid.rows[1].totalActiveMs).isEqualTo(120 * 60_000L)
        assertThat(fallGrid.rows[2].totalActiveMs).isEqualTo(30 * 60_000L)
        // Every repeated-hour cell still normalizes slice fractions to <= 1.0f!
        for (slot in 0..5) {
            val sumFrac = fallGrid.cellAt(1, slot).slices.fold(0f) { acc, s -> acc + s.fraction }
            assertThat(sumFrac).isAtMost(1.0f)
        }

        val fallLayout = TimelineGridCalculator.computeTimelineLayoutFromSegments(
            studyDayKey = fallDay,
            activeSegments = listOf(fallSeg),
            zoneId = newYork,
            dayResetMinutes = 0,
        )
        assertThat(fallLayout.dayDurationMinutes).isEqualTo(1_500)
        assertThat(fallLayout.dstRepeatedStartMinute).isEqualTo(60)
        val fallBlock = fallLayout.blocks.single()
        assertThat(fallBlock.startMinuteOfLogicalDay).isWithin(1e-3f).of(30f)
        assertThat(fallBlock.endMinuteOfLogicalDay).isWithin(1e-3f).of(210f)
    }

    @Test
    fun computeTimelineLayout_withPauses_producesExactPauseCutoutsAndSubtractedGridCells() {
        val dayKey = StudyDayKey(20261226)
        val start = ms(2026, 12, 26, 14, 0)
        val pauseStart = ms(2026, 12, 26, 14, 4)
        val pauseEnd = ms(2026, 12, 26, 14, 6)
        val end = ms(2026, 12, 26, 14, 10)

        val sessionDetails = SessionWithDetails(
            session = StudySession(
                id = "sess-1",
                subjectId = "math",
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = start,
                endUtcMs = end,
                activeDurationMs = 8 * 60_000L,
                pausedDurationMs = 2 * 60_000L,
                pauseCount = 1,
                longestUninterruptedMs = 4 * 60_000L,
                studyDayKey = dayKey,
                timezoneId = "UTC",
                utcOffsetMin = 0,
                dayResetMinutes = 0,
                createdAtMs = start,
                updatedAtMs = end,
            ),
            pauses = listOf(
                SessionPause(
                    id = "p-1",
                    sessionId = "sess-1",
                    pauseStartUtcMs = pauseStart,
                    pauseEndUtcMs = pauseEnd,
                    durationMs = 2 * 60_000L,
                ),
            ),
            tagIds = listOf("tag-1"),
        )

        val layout = TimelineGridCalculator.computeTimelineLayout(
            studyDayKey = dayKey,
            sessions = listOf(sessionDetails),
            zoneId = utc,
            dayResetMinutes = 0,
        )
        val block = layout.blocks.single()
        assertThat(block.startMinuteOfLogicalDay).isWithin(1e-3f).of(840f)
        assertThat(block.endMinuteOfLogicalDay).isWithin(1e-3f).of(850f)
        assertThat(block.pauseCutouts).hasSize(1)
        val cutout = block.pauseCutouts.single()
        assertThat(cutout.startMinuteOfLogicalDay).isWithin(1e-3f).of(844f)
        assertThat(cutout.endMinuteOfLogicalDay).isWithin(1e-3f).of(846f)

        // From sessions, the 14:00..14:10 cell contains 2 slices separated by the 0.4..0.6 pause gap!
        val grid = TimelineGridCalculator.computeTenMinuteGridFromSessions(
            studyDayKey = dayKey,
            sessions = listOf(sessionDetails),
            zoneId = utc,
            dayResetMinutes = 0,
        )
        val cell = grid.cellAt(14, 0)
        assertThat(cell.slices).hasSize(2)
        assertThat(cell.slices[0].startFraction).isWithin(1e-4f).of(0.0f)
        assertThat(cell.slices[0].endFraction).isWithin(1e-4f).of(0.4f)
        assertThat(cell.slices[1].startFraction).isWithin(1e-4f).of(0.6f)
        assertThat(cell.slices[1].endFraction).isWithin(1e-4f).of(1.0f)
        assertThat(cell.totalDurationMs).isEqualTo(8 * 60_000L)
    }
}
