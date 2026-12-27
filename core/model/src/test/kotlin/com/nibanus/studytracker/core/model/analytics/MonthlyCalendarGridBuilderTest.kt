package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.StudyDayKey
import org.junit.Test

class MonthlyCalendarGridBuilderTest {

    @Test
    fun buildDecember2026_producesExactMondayFirstFiveWeekGridWithLeadingNov30AndTrailingJan1To3() {
        val goalMs = 4L * 3_600_000L // 4 hours
        val dailyTotals = mapOf(
            StudyDayKey(20261130) to 30L * 60_000L,            // 00:30 (level 1)
            StudyDayKey(20261201) to 101L * 60_000L,           // 01:41 (42% -> level 2)
            StudyDayKey(20261215) to 35_000L,                  // 35s (<60s -> "00:01", level 1)
            StudyDayKey(20261220) to 3L * 3_600_000L,          // 03:00 (75% -> level 3)
            StudyDayKey(20261226) to 4L * 3_600_000L + 15_000L, // 04:00 (100%+ -> level 4)
        )

        val grid = MonthlyCalendarGridBuilder.build(
            year = 2026,
            month = 12,
            todayKey = StudyDayKey(20261226),
            dailyTotalsMs = dailyTotals,
            dailyGoalMs = goalMs,
        )

        assertThat(grid.year).isEqualTo(2026)
        assertThat(grid.month).isEqualTo(12)
        assertThat(grid.headerLabel).isEqualTo("2026.12")
        assertThat(grid.rowCount).isEqualTo(5)
        grid.weeks.forEach { row -> assertThat(row).hasSize(7) }

        // Row 0: Mon Nov 30 (out-of-month), Tue Dec 1 .. Sun Dec 6
        val firstCell = grid.weeks[0][0]
        assertThat(firstCell.dayKey).isEqualTo(StudyDayKey(20261130))
        assertThat(firstCell.dayOfMonth).isEqualTo(30)
        assertThat(firstCell.isInDisplayedMonth).isFalse()
        assertThat(firstCell.formattedHhMm).isEqualTo("00:30")
        assertThat(firstCell.intensityLevel).isEqualTo(1)

        val dec1 = grid.weeks[0][1]
        assertThat(dec1.dayKey).isEqualTo(StudyDayKey(20261201))
        assertThat(dec1.dayOfMonth).isEqualTo(1)
        assertThat(dec1.isInDisplayedMonth).isTrue()
        assertThat(dec1.isToday).isFalse()
        assertThat(dec1.formattedHhMm).isEqualTo("01:41")
        assertThat(dec1.intensityLevel).isEqualTo(2)

        // Dec 2 has 0ms -> formattedHhMm == null, intensityLevel == 0
        val dec2 = grid.weeks[0][2]
        assertThat(dec2.dayKey).isEqualTo(StudyDayKey(20261202))
        assertThat(dec2.totalMs).isEqualTo(0L)
        assertThat(dec2.formattedHhMm).isNull()
        assertThat(dec2.intensityLevel).isEqualTo(0)

        // Sub-minute studied day (Dec 15, 35s) formats as "00:01"
        val dec15 = grid.weeks.flatten().single { it.dayKey == StudyDayKey(20261215) }
        assertThat(dec15.formattedHhMm).isEqualTo("00:01")
        assertThat(dec15.intensityLevel).isEqualTo(1)

        // Dec 20 (3h / 4h = 75%) -> level 3
        val dec20 = grid.weeks.flatten().single { it.dayKey == StudyDayKey(20261220) }
        assertThat(dec20.formattedHhMm).isEqualTo("03:00")
        assertThat(dec20.intensityLevel).isEqualTo(3)

        // Today marker on Dec 26 (4h / 4h -> level 4)
        val allTodayCells = grid.weeks.flatten().filter { it.isToday }
        assertThat(allTodayCells).hasSize(1)
        val todayCell = allTodayCells.single()
        assertThat(todayCell.dayKey).isEqualTo(StudyDayKey(20261226))
        assertThat(todayCell.formattedHhMm).isEqualTo("04:00")
        assertThat(todayCell.intensityLevel).isEqualTo(4)

        // Row 4: Mon Dec 28 .. Thu Dec 31, Fri Jan 1, Sat Jan 2, Sun Jan 3
        val lastRow = grid.weeks[4]
        assertThat(lastRow[3].dayKey).isEqualTo(StudyDayKey(20261231))
        assertThat(lastRow[3].isInDisplayedMonth).isTrue()
        assertThat(lastRow[4].dayKey).isEqualTo(StudyDayKey(20270101))
        assertThat(lastRow[4].isInDisplayedMonth).isFalse()
        assertThat(lastRow[5].dayKey).isEqualTo(StudyDayKey(20270102))
        assertThat(lastRow[5].isInDisplayedMonth).isFalse()
        assertThat(lastRow[6].dayKey).isEqualTo(StudyDayKey(20270103))
        assertThat(lastRow[6].isInDisplayedMonth).isFalse()

        // Verify gridDateRange matches first & last cell keys
        val (rangeStart, rangeEnd) = MonthlyCalendarGridBuilder.gridDateRange(2026, 12)
        assertThat(rangeStart).isEqualTo(StudyDayKey(20261130))
        assertThat(rangeEnd).isEqualTo(StudyDayKey(20270103))
    }

    @Test
    fun buildSixRowMonthAndFourWeekFebruary_alwaysProducesFiveOrSixRows() {
        // November 2026 starts on Sunday -> 6 leading days (Oct 26..31) + 30 days + 6 trailing (Dec 1..6) = 6 rows
        val nov2026 = MonthlyCalendarGridBuilder.build(
            year = 2026,
            month = 11,
            todayKey = StudyDayKey(20261115),
            dailyTotalsMs = emptyMap(),
        )
        assertThat(nov2026.headerLabel).isEqualTo("2026.11")
        assertThat(nov2026.rowCount).isEqualTo(6)
        assertThat(nov2026.weeks.first().first().dayKey).isEqualTo(StudyDayKey(20261026))
        assertThat(nov2026.weeks.last().last().dayKey).isEqualTo(StudyDayKey(20261206))

        // February 2027 starts on Monday Feb 1 and ends on Sunday Feb 28 -> padded cleanly to 5 rows
        val feb2027 = MonthlyCalendarGridBuilder.build(
            year = 2027,
            month = 2,
            todayKey = StudyDayKey(20270210),
            dailyTotalsMs = emptyMap(),
        )
        assertThat(feb2027.headerLabel).isEqualTo("2027.02")
        assertThat(feb2027.rowCount).isEqualTo(5)
        assertThat(feb2027.weeks.first().first().dayKey).isEqualTo(StudyDayKey(20270201))
        assertThat(feb2027.weeks.last().last().dayKey).isEqualTo(StudyDayKey(20270307))
    }

    @Test
    fun computePeriodTotalsMs_handlesCrossMonthIsoWeekAndLiveActiveMs() {
        // Wednesday Dec 2, 2026:
        // - ISO week is Mon Nov 30 .. Sun Dec 6 (spans across November & December!)
        // - Calendar month is Dec 1 .. Dec 31
        val todayKey = StudyDayKey(20261202)
        val dailyTotals = mapOf(
            StudyDayKey(20261129) to 3_600_000L, // Sunday prior week (excluded from week & month)
            StudyDayKey(20261130) to 1_800_000L, // Mon 30m (in ISO week, NOT in Dec month)
            StudyDayKey(20261201) to 3_600_000L, // Tue 1h (in both week & month)
            StudyDayKey(20261202) to 900_000L,   // Wed 15m (today, week, month)
            StudyDayKey(20261210) to 7_200_000L, // Later in Dec 2h (in month, NOT in current ISO week)
        )
        val liveActiveMs = 125_000L // 00:02:05 live timer

        val (queryStart, queryEnd) = MonthlyCalendarGridBuilder.periodTotalsQueryRange(todayKey)
        assertThat(queryStart).isEqualTo(StudyDayKey(20261130))
        assertThat(queryEnd).isEqualTo(StudyDayKey(20261231))

        val totals = MonthlyCalendarGridBuilder.computePeriodTotalsMs(
            todayKey = todayKey,
            dailyTotalsMs = dailyTotals,
            liveActiveMs = liveActiveMs,
        )

        // Today: 15m + 2m05s = 17m05s = 1,025,000 ms
        assertThat(totals.todayMs).isEqualTo(1_025_000L)
        assertThat(totals.formattedTodayHhMmSs).isEqualTo("00:17:05")

        // This Week (Nov 30..Dec 6): 30m + 1h + 15m + 2m05s = 1h 47m 05s
        assertThat(totals.weekMs).isEqualTo(6_425_000L)
        assertThat(totals.formattedWeekHhMmSs).isEqualTo("01:47:05")

        // This Month (Dec 1..Dec 31): 1h + 15m + 2h + 2m05s = 3h 17m 05s
        assertThat(totals.monthMs).isEqualTo(11_825_000L)
        assertThat(totals.formattedMonthHhMmSs).isEqualTo("03:17:05")
    }
}
