package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Test

class MonthlyChronicleCalculatorTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    @Test
    fun dailyCheckIn_clockMinutesHelpers_computeOvernightWrapFormatAndEffectiveSleep() {
        // 23:30 (1410) -> 07:45 (465) = 495 min = 8.25h = 82.5 -> rounds to 83 tenths
        assertThat(
            DailyCheckIn.computeSleepTenthsFromClockMinutes(
                bedtimeMinutes = 23 * 60 + 30,
                wakeTimeMinutes = 7 * 60 + 45,
            ),
        ).isEqualTo(83)

        // 01:30 (90) -> 08:00 (480) = 390 min = 6.5h = 65 tenths
        assertThat(
            DailyCheckIn.computeSleepTenthsFromClockMinutes(
                bedtimeMinutes = 1 * 60 + 30,
                wakeTimeMinutes = 8 * 60,
            ),
        ).isEqualTo(65)

        // 23:00 -> 07:00 = 480 min = 8.0h = 80 tenths
        assertThat(
            DailyCheckIn.computeSleepTenthsFromClockMinutes(
                bedtimeMinutes = 23 * 60,
                wakeTimeMinutes = 7 * 60,
            ),
        ).isEqualTo(80)

        // Formatting normalized 0..1439 clock minutes
        assertThat(DailyCheckIn.formatClockMinutes(0)).isEqualTo("00:00")
        assertThat(DailyCheckIn.formatClockMinutes(90)).isEqualTo("01:30")
        assertThat(DailyCheckIn.formatClockMinutes(1425)).isEqualTo("23:45")
        assertThat(DailyCheckIn.formatClockMinutes(1440)).isEqualTo("00:00")
        assertThat(DailyCheckIn.formatClockMinutes(-30)).isEqualTo("23:30")

        // effectiveSleepHoursTenths: prefers explicit sleepHoursTenths, falls back to bed/wake pair
        val derived = DailyCheckIn(
            studyDayKey = StudyDayKey(20261201),
            sleepHoursTenths = null,
            bedtimeMinutes = 23 * 60 + 30,
            wakeTimeMinutes = 7 * 60 + 45,
            updatedAtUtcMs = 1L,
        )
        assertThat(derived.effectiveSleepHoursTenths).isEqualTo(83)
        assertThat(derived.sleepHours).isWithin(1e-6).of(8.3)

        val explicitWins = derived.copy(sleepHoursTenths = 78)
        assertThat(explicitWins.effectiveSleepHoursTenths).isEqualTo(78)

        val incomplete = derived.copy(wakeTimeMinutes = null)
        assertThat(incomplete.effectiveSleepHoursTenths).isNull()
        assertThat(incomplete.sleepHours).isNull()
    }

    @Test
    fun computeWindowedAverageClockMinute_isMidnightSafeAcrossAnchors() {
        // 23:30 (1410) + 00:30 (30) anchored at 18:00 -> 00:00 (0)
        val avgBedtime = MonthlyChronicleCalculator.computeWindowedAverageClockMinute(
            minutes = listOf(23 * 60 + 30, 30),
            anchorHour = 18,
        )
        assertThat(avgBedtime).isEqualTo(0)
        assertThat(DailyCheckIn.formatClockMinutes(avgBedtime!!)).isEqualTo("00:00")

        // 23:00 (1380) + 02:00 (120) anchored at 18:00 -> 00:30 (30)
        val avgLate = MonthlyChronicleCalculator.computeWindowedAverageClockMinute(
            minutes = listOf(23 * 60, 2 * 60),
            anchorHour = 18,
        )
        assertThat(avgLate).isEqualTo(30)
        assertThat(DailyCheckIn.formatClockMinutes(avgLate!!)).isEqualTo("00:30")

        // Wake times 07:30 + 08:30 anchored at 00:00 -> 08:00 (480)
        assertThat(
            MonthlyChronicleCalculator.computeWindowedAverageClockMinute(
                minutes = listOf(7 * 60 + 30, 8 * 60 + 30),
                anchorHour = 0,
            ),
        ).isEqualTo(8 * 60)

        // Late-night study starts 23:00 + 01:00 anchored at 04:00 -> 00:00 (0)
        assertThat(
            MonthlyChronicleCalculator.computeWindowedAverageClockMinute(
                minutes = listOf(23 * 60, 1 * 60),
                anchorHour = 4,
            ),
        ).isEqualTo(0)

        // Empty list returns null
        assertThat(
            MonthlyChronicleCalculator.computeWindowedAverageClockMinute(emptyList(), anchorHour = 18),
        ).isNull()
    }

    @Test
    fun mapClockMinuteToAxisFraction_wrapsAcrossMidnightAndClampsUnusedGapSymmetrically() {
        // Sleep axis: 22:00..05:00 (axisStartHour = 22, axisSpanHours = 7)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(22 * 60, 22, 7),
        ).isWithin(1e-5f).of(0f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(0, 22, 7),
        ).isWithin(1e-5f).of(2f / 7f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(1 * 60 + 30, 22, 7),
        ).isWithin(1e-5f).of(0.5f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(5 * 60, 22, 7),
        ).isWithin(1e-5f).of(1f)

        // Before 22:00 clamps to 0f (20:00, 19:00)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(20 * 60, 22, 7),
        ).isEqualTo(0f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(19 * 60, 22, 7),
        ).isEqualTo(0f)

        // After 05:00 clamps to 1f (06:30, 08:00)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(6 * 60 + 30, 22, 7),
        ).isEqualTo(1f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(8 * 60, 22, 7),
        ).isEqualTo(1f)

        // Study axis: 06:00..24:00 (axisStartHour = 6, axisSpanHours = 18)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(6 * 60, 6, 18),
        ).isWithin(1e-5f).of(0f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(15 * 60, 6, 18),
        ).isWithin(1e-5f).of(0.5f)
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(0, 6, 18),
        ).isWithin(1e-5f).of(1f)
        // 01:30 is 1.5h past 00:00 (inside first half of 6h gap) -> 1f
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(1 * 60 + 30, 6, 18),
        ).isEqualTo(1f)
        // 04:30 is 1.5h before 06:00 (inside second half of 6h gap) -> 0f
        assertThat(
            MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(4 * 60 + 30, 6, 18),
        ).isEqualTo(0f)
    }

    @Test
    fun compactDurationFormatters_formatStudyMsAndSleepTenthsCleanly() {
        assertThat(MonthlyChronicleCalculator.formatCompactBarDuration(0L)).isEqualTo("0m")
        assertThat(MonthlyChronicleCalculator.formatCompactBarDuration(30_000L)).isEqualTo("<1m")
        assertThat(MonthlyChronicleCalculator.formatCompactBarDuration(45 * 60_000L)).isEqualTo("45m")
        assertThat(MonthlyChronicleCalculator.formatCompactBarDuration(4 * 3_600_000L)).isEqualTo("4h")
        assertThat(
            MonthlyChronicleCalculator.formatCompactBarDuration(8 * 3_600_000L + 15 * 60_000L),
        ).isEqualTo("8h15m")

        assertThat(MonthlyChronicleCalculator.formatSleepTenthsCompact(0)).isEqualTo("0m")
        assertThat(MonthlyChronicleCalculator.formatSleepTenthsCompact(5)).isEqualTo("30m")
        assertThat(MonthlyChronicleCalculator.formatSleepTenthsCompact(75)).isEqualTo("7h30m")
        assertThat(MonthlyChronicleCalculator.formatSleepTenthsCompact(80)).isEqualTo("8h")
        assertThat(MonthlyChronicleCalculator.formatSleepTenthsCompact(83)).isEqualTo("8h18m")
    }

    @Test
    fun sleepMode_computesBucketsMidnightSafeAveragesAndDerivedSleepTenths() {
        val ym = YearMonth.of(2026, 12)
        val checkIns = listOf(
            // Day 1: 23:30 -> 07:45 (derived = 83 tenths = 8.3h, bedtime < 1 AM, 6.5–9h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261201),
                bedtimeMinutes = 23 * 60 + 30,
                wakeTimeMinutes = 7 * 60 + 45,
                energyLevel = 4,
                note = "  Deep sleep  ",
                updatedAtUtcMs = 100L,
            ),
            // Day 2: 00:30 -> 08:15 (explicit = 92 tenths = 9.2h, bedtime < 1 AM, ≥ 9h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261202),
                sleepHoursTenths = 92,
                bedtimeMinutes = 30,
                wakeTimeMinutes = 8 * 60 + 15,
                energyLevel = 5,
                updatedAtUtcMs = 100L,
            ),
            // Day 3: 01:00 -> 07:00 (60 tenths = 6.0h, bedtime 1–3 AM, < 6.5h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261203),
                bedtimeMinutes = 1 * 60,
                wakeTimeMinutes = 7 * 60,
                updatedAtUtcMs = 100L,
            ),
            // Day 4: 02:59 -> 09:29 (65 tenths = 6.5h exact boundary, bedtime 1–3 AM, 6.5–9h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261204),
                bedtimeMinutes = 2 * 60 + 59,
                wakeTimeMinutes = 9 * 60 + 29,
                updatedAtUtcMs = 100L,
            ),
            // Day 5: 03:00 -> 08:00 (50 tenths = 5.0h, bedtime > 3 AM, < 6.5h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261205),
                bedtimeMinutes = 3 * 60,
                wakeTimeMinutes = 8 * 60,
                updatedAtUtcMs = 100L,
            ),
            // Day 6: legacy v2 check-in with only sleepHoursTenths = 90 (9.0h exact boundary -> ≥ 9h)
            DailyCheckIn(
                studyDayKey = StudyDayKey(20261206),
                sleepHoursTenths = 90,
                updatedAtUtcMs = 100L,
            ),
        )

        val report = MonthlyChronicleCalculator.compute(
            yearMonth = ym,
            todayKey = StudyDayKey(20261215),
            mode = ChronicleMetricMode.SLEEP,
            rollups = emptyList(),
            activeSegments = emptyList(),
            subjectsById = emptyMap(),
            checkIns = checkIns,
            habits = emptyList(),
            habitLogs = emptyList(),
            restDayKeys = emptySet(),
            activeGoals = emptyList(),
            dailyGoalMs = 4 * 3_600_000L,
            dayResetMinutes = 0,
            zoneId = utc,
        )

        assertThat(report.year).isEqualTo(2026)
        assertThat(report.month).isEqualTo(12)
        assertThat(report.monthShortLabel).isEqualTo("DEC")
        assertThat(report.mode).isEqualTo(ChronicleMetricMode.SLEEP)
        assertThat(report.days).hasSize(31)
        assertThat(report.loggedDaysCount).isEqualTo(6)
        assertThat(report.maxBarHours).isEqualTo(11)
        assertThat(report.clockAxisStartHour).isEqualTo(22)
        assertThat(report.clockAxisSpanHours).isEqualTo(7)
        assertThat(report.clockAxisTicks).containsExactly(22, 23, 0, 1, 2, 3, 4, 5).inOrder()
        assertThat(report.primaryAverageLabel).isEqualTo("Avg bedtime")
        assertThat(report.secondaryAverageLabel).isEqualTo("Avg wake")

        // Bedtimes: 23:30(330), 00:30(390), 01:00(420), 02:59(539), 03:00(540) from 18:00
        // Sum = 2219, avg = 443.8 -> 444 -> (1080 + 444) % 1440 = 84 = 01:24
        assertThat(report.primaryAverageValue).isEqualTo("01:24")
        // Wake times: 07:45(465), 08:15(495), 07:00(420), 09:29(569), 08:00(480)
        // Sum = 2429, avg = 485.8 -> 486 = 08:06
        assertThat(report.secondaryAverageValue).isEqualTo("08:06")

        assertThat(report.leftBuckets).containsExactly(
            ChronicleSummaryBucket("< 1 AM", 2),
            ChronicleSummaryBucket("1–3 AM", 2),
            ChronicleSummaryBucket("> 3 AM", 1),
        ).inOrder()

        assertThat(report.rightBuckets).containsExactly(
            ChronicleSummaryBucket("< 6.5h", 2),
            ChronicleSummaryBucket("6.5–9h", 2),
            ChronicleSummaryBucket("≥ 9h", 2),
        ).inOrder()

        // Verify Day 1 trimmed note & derived sleep tenths
        val day1 = report.days[0]
        assertThat(day1.sleepHoursTenths).isEqualTo(83)
        assertThat(day1.note).isEqualTo("Deep sleep")
        assertThat(day1.energyLevel).isEqualTo(4)
    }

    @Test
    fun studyMode_computesBucketsSegmentsFallbackCustomDayResetAndSubjectFilter() {
        val ym = YearMonth.of(2026, 3)
        val math = subject("math", colorSlot = 2)
        val physics = subject("phys", colorSlot = 5)
        val subjects = mapOf(math.id to math, physics.id to physics)

        // Day 1: Morning start via ActiveSegments (dayResetMinutes = 240 = 04:00 AM; segStart = 300 -> 09:00, segEnd = 660 -> 15:00)
        // Math = 3h, Physics = 2h -> total 5h (Goal met @ 4h, >= 4h, dominant = math slot 2)
        val d1Key = StudyDayKey(20260301)
        // Day 2: Afternoon start via rollup fallback (no ActiveSegments!), 13:30..16:00 UTC, 2h30m
        val d2Key = StudyDayKey(20260302)
        val d2StartUtc = utcMs(2026, 3, 2, 13, 30)
        val d2EndUtc = utcMs(2026, 3, 2, 16, 0)
        // Day 3: Evening/late-night start under 04:00 AM reset: segStart = 1260 (21h after 04:00 = 01:00 AM!), segEnd = 1380 (03:00 AM)
        // 7h15m -> drives maxBarHours ceiling from 6 -> 8
        val d3Key = StudyDayKey(20260303)

        val rollups = listOf(
            rollup(d1Key, math.id, totalActiveMs = 3 * 3_600_000L, sessionCount = 2),
            rollup(d1Key, physics.id, totalActiveMs = 2 * 3_600_000L, sessionCount = 1),
            rollup(
                d2Key,
                physics.id,
                totalActiveMs = 2 * 3_600_000L + 30 * 60_000L,
                sessionCount = 1,
                firstStartUtcMs = d2StartUtc,
                lastEndUtcMs = d2EndUtc,
            ),
            rollup(d3Key, math.id, totalActiveMs = 7 * 3_600_000L + 15 * 60_000L, sessionCount = 3),
        )
        val segments = listOf(
            segment(d1Key, math.id, startMin = 300, endMin = 480, durationMs = 3 * 3_600_000L),
            segment(d1Key, physics.id, startMin = 540, endMin = 660, durationMs = 2 * 3_600_000L),
            segment(d3Key, math.id, startMin = 1260, endMin = 1380, durationMs = 7 * 3_600_000L + 15 * 60_000L),
        )

        val allSubjectsReport = MonthlyChronicleCalculator.compute(
            yearMonth = ym,
            todayKey = StudyDayKey(20260310),
            mode = ChronicleMetricMode.STUDY,
            rollups = rollups,
            activeSegments = segments,
            subjectsById = subjects,
            checkIns = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            restDayKeys = emptySet(),
            activeGoals = emptyList(),
            dailyGoalMs = 4 * 3_600_000L,
            dayResetMinutes = 240, // 04:00 AM
            zoneId = utc,
        )

        assertThat(allSubjectsReport.monthShortLabel).isEqualTo("MAR")
        assertThat(allSubjectsReport.loggedDaysCount).isEqualTo(3)
        assertThat(allSubjectsReport.maxBarHours).isEqualTo(8) // ceil(7.25h) = 8
        assertThat(allSubjectsReport.clockAxisStartHour).isEqualTo(6)
        assertThat(allSubjectsReport.clockAxisSpanHours).isEqualTo(18)
        assertThat(allSubjectsReport.clockAxisTicks).containsExactly(6, 9, 12, 15, 18, 21, 0).inOrder()
        assertThat(allSubjectsReport.primaryAverageLabel).isEqualTo("Avg start")
        assertThat(allSubjectsReport.secondaryAverageLabel).isEqualTo("Avg study")
        // Total = 5h + 2h30m + 7h15m = 14h45m / 3 = 4h 55m
        assertThat(allSubjectsReport.secondaryAverageValue).isEqualTo("4h 55m")

        // Day 1: start 09:00 (540), end 15:00 (900), dominant = math (slot 2), 3 sessions
        assertThat(allSubjectsReport.days[0].studyStartMinuteOfDay).isEqualTo(9 * 60)
        assertThat(allSubjectsReport.days[0].studyEndMinuteOfDay).isEqualTo(15 * 60)
        assertThat(allSubjectsReport.days[0].dominantSubjectColorSlot).isEqualTo(2)
        assertThat(allSubjectsReport.days[0].sessionCount).isEqualTo(3)

        // Day 2: rollup fallback -> 13:30 (810) to 16:00 (960)
        assertThat(allSubjectsReport.days[1].studyStartMinuteOfDay).isEqualTo(13 * 60 + 30)
        assertThat(allSubjectsReport.days[1].studyEndMinuteOfDay).isEqualTo(16 * 60)
        assertThat(allSubjectsReport.days[1].dominantSubjectColorSlot).isEqualTo(5)

        // Day 3: custom reset wrap -> (240 + 1260) % 1440 = 60 (01:00), (240 + 1380) % 1440 = 180 (03:00)
        assertThat(allSubjectsReport.days[2].studyStartMinuteOfDay).isEqualTo(1 * 60)
        assertThat(allSubjectsReport.days[2].studyEndMinuteOfDay).isEqualTo(3 * 60)

        assertThat(allSubjectsReport.leftBuckets).containsExactly(
            ChronicleSummaryBucket("Morning", 1),
            ChronicleSummaryBucket("Afternoon", 1),
            ChronicleSummaryBucket("Evening", 1),
        ).inOrder()
        assertThat(allSubjectsReport.rightBuckets).containsExactly(
            ChronicleSummaryBucket("Goal met", 2),
            ChronicleSummaryBucket("≥ 4h", 2),
            ChronicleSummaryBucket("Active", 3),
        ).inOrder()

        // Subject filtering to physics only: Day 1 has 2h (start 13:00, end 15:00), Day 2 has 2h30m, Day 3 excluded
        val physicsOnly = MonthlyChronicleCalculator.compute(
            yearMonth = ym,
            todayKey = StudyDayKey(20260310),
            mode = ChronicleMetricMode.STUDY,
            rollups = rollups,
            activeSegments = segments,
            subjectsById = subjects,
            checkIns = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            restDayKeys = emptySet(),
            activeGoals = emptyList(),
            dailyGoalMs = 4 * 3_600_000L,
            dayResetMinutes = 240,
            zoneId = utc,
            subjectFilterId = physics.id,
        )
        assertThat(physicsOnly.loggedDaysCount).isEqualTo(2)
        assertThat(physicsOnly.maxBarHours).isEqualTo(6) // floor of [6, 14]
        assertThat(physicsOnly.days[0].studyDurationMs).isEqualTo(2 * 3_600_000L)
        assertThat(physicsOnly.days[0].studyStartMinuteOfDay).isEqualTo(13 * 60) // (240 + 540) % 1440 = 780
        assertThat(physicsOnly.days[0].dominantSubjectColorSlot).isEqualTo(5)
        assertThat(physicsOnly.days[2].studyDurationMs).isEqualTo(0L)
        assertThat(physicsOnly.days[2].studyStartMinuteOfDay).isNull()
    }

    @Test
    fun leapYearFebruary_dDayMilestonesRestDaysAndHabitColorSlots() {
        val leapFeb = YearMonth.of(2024, 2)
        val today = StudyDayKey(20240214)

        val goals = listOf(
            DDayGoal(
                id = "g_unpinned",
                title = "Mock Quiz",
                targetDayKey = StudyDayKey(20240229),
                startDayKey = StudyDayKey(20240201),
                isPinned = false,
                sortOrder = 0,
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            ),
            DDayGoal(
                id = "g_pinned",
                title = "Bar Exam",
                targetDayKey = StudyDayKey(20240229),
                startDayKey = StudyDayKey(20240201),
                isPinned = true,
                sortOrder = 2,
                createdAtUtcMs = 2L,
                updatedAtUtcMs = 2L,
            ),
            DDayGoal(
                id = "g_deleted",
                title = "Cancelled",
                targetDayKey = StudyDayKey(20240210),
                startDayKey = StudyDayKey(20240201),
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
                deletedAtUtcMs = 99L,
            ),
        )

        // 7 active habits (to verify color slots cap at 6 in sortOrder) + 1 archived + 1 deleted
        val habits = (0 until 7).map { idx ->
            Habit(
                id = "h_$idx",
                title = "Habit $idx",
                colorSlotIndex = idx + 1,
                dailyTargetCount = if (idx == 0) 2 else 1,
                sortOrder = 7 - idx, // reverse order so h_6 sorts first (slot 7), ..., h_1 (slot 2), h_0 (slot 1)
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            )
        } + listOf(
            Habit(
                id = "h_archived",
                title = "Archived",
                colorSlotIndex = 11,
                isArchived = true,
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            ),
            Habit(
                id = "h_deleted",
                title = "Deleted",
                colorSlotIndex = 10,
                deletedAtUtcMs = 50L,
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            ),
        )

        // On 2024-02-14: complete ALL 7 active habits (h_0 has count 2 >= 2)
        // On 2024-02-15: h_0 only has count 1 (< 2, not complete), h_6 complete -> 1/7
        val logs = (0 until 7).map { idx ->
            HabitLog(
                habitId = "h_$idx",
                studyDayKey = StudyDayKey(20240214),
                completedCount = if (idx == 0) 2 else 1,
                updatedAtUtcMs = 10L,
            )
        } + listOf(
            HabitLog("h_0", StudyDayKey(20240215), completedCount = 1, updatedAtUtcMs = 10L),
            HabitLog("h_6", StudyDayKey(20240215), completedCount = 1, updatedAtUtcMs = 10L),
        )

        val report = MonthlyChronicleCalculator.compute(
            yearMonth = leapFeb,
            todayKey = today,
            mode = ChronicleMetricMode.STUDY,
            rollups = emptyList(),
            activeSegments = emptyList(),
            subjectsById = emptyMap(),
            checkIns = emptyList(),
            habits = habits,
            habitLogs = logs,
            restDayKeys = setOf(StudyDayKey(20240218)),
            activeGoals = goals,
            dailyGoalMs = 4 * 3_600_000L,
            dayResetMinutes = 0,
            zoneId = utc,
        )

        assertThat(report.monthShortLabel).isEqualTo("FEB")
        assertThat(report.days).hasSize(29) // Leap year 2024!
        assertThat(report.primaryAverageValue).isEqualTo("—")
        assertThat(report.secondaryAverageValue).isEqualTo("—")

        // Day 10: deleted goal ignored
        assertThat(report.days[9].isDDayMilestone).isFalse()
        assertThat(report.days[9].dDayTitle).isNull()

        // Day 14: isToday, 7/7 completed, color slots capped at 6 in sortOrder (h_6..h_1 -> slots 7,6,5,4,3,2)
        val day14 = report.days[13]
        assertThat(day14.isToday).isTrue()
        assertThat(day14.isFuture).isFalse()
        assertThat(day14.completedHabitsCount).isEqualTo(7)
        assertThat(day14.totalActiveHabitsCount).isEqualTo(7)
        assertThat(day14.habitCompletionRatio).isWithin(1e-5f).of(1f)
        assertThat(day14.habitCompletedColorSlots).containsExactly(7, 6, 5, 4, 3, 2).inOrder()

        // Day 15: isFuture, 1/7 completed (h_0 partial 1/2 does not count)
        val day15 = report.days[14]
        assertThat(day15.isFuture).isTrue()
        assertThat(day15.completedHabitsCount).isEqualTo(1)
        assertThat(day15.habitCompletionRatio).isWithin(1e-5f).of(1f / 7f)
        assertThat(day15.habitCompletedColorSlots).containsExactly(7)

        // Day 18: Sunday 2024-02-18 (weekend + rest day)
        val day18 = report.days[17]
        assertThat(day18.isoWeekday).isEqualTo(7)
        assertThat(day18.isWeekend).isTrue()
        assertThat(day18.isRestDay).isTrue()

        // Day 29: Leap day D-Day milestone prefers pinned "Bar Exam"
        val day29 = report.days[28]
        assertThat(day29.dayOfMonth).isEqualTo(29)
        assertThat(day29.isDDayMilestone).isTrue()
        assertThat(day29.dDayTitle).isEqualTo("Bar Exam")
    }

    private fun subject(id: String, colorSlot: Int): Subject = Subject(
        id = id,
        name = id,
        colorSlotIndex = colorSlot,
        colorHex = "#6BA3FF",
        createdAtMs = 1L,
        updatedAtMs = 1L,
    )

    private fun rollup(
        dayKey: StudyDayKey,
        subjectId: String,
        totalActiveMs: Long,
        sessionCount: Int = 1,
        firstStartUtcMs: Long = 0L,
        lastEndUtcMs: Long = 0L,
    ): DailySubjectRollup = DailySubjectRollup(
        studyDayKey = dayKey,
        subjectId = subjectId,
        totalActiveMs = totalActiveMs,
        totalPausedMs = 0L,
        sessionCount = sessionCount,
        pauseCount = 0,
        segmentCount = 1,
        longestUninterruptedMs = totalActiveMs,
        deepWorkMs25m = totalActiveMs,
        deepWorkMs45m = totalActiveMs,
        microUnder10Ms = 0L,
        firstStartUtcMs = firstStartUtcMs,
        lastEndUtcMs = lastEndUtcMs,
        updatedAtMs = 1L,
    )

    private fun segment(
        dayKey: StudyDayKey,
        subjectId: String,
        startMin: Int,
        endMin: Int,
        durationMs: Long,
    ): ActiveSegment = ActiveSegment(
        id = 0L,
        sessionId = "sess_${dayKey.value}_$subjectId",
        subjectId = subjectId,
        studyDayKey = dayKey,
        startUtcMs = 1_000L,
        endUtcMs = 1_000L + durationMs,
        durationMs = durationMs,
        startMinuteOfDay = startMin,
        endMinuteOfDay = endMin,
        isDeep25 = durationMs >= 25 * 60_000L,
        isDeep45 = durationMs >= 45 * 60_000L,
    )

    private fun utcMs(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDate.of(year, month, day)
            .atTime(LocalTime.of(hour, minute))
            .atZone(utc)
            .toInstant()
            .toEpochMilli()
}
