package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertThrows
import org.junit.Test

class StudyDayKeyTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private val newYork: ZoneId = ZoneId.of("America/New_York")

    @Test
    fun defaults_matchLockedSpec() {
        assertThat(TimerDefaults.DEFAULT_DAY_RESET_MINUTES).isEqualTo(0)
        assertThat(TimerDefaults.MIN_SESSION_DISCARD_SEC).isEqualTo(15)
        assertThat(TimerDefaults.PAUSE_MERGE_GRACE_SEC).isEqualTo(15)
        assertThat(TimerDefaults.OLED_DIM_TIMEOUT_SEC).isEqualTo(60)
        assertThat(TimerDefaults.OLED_DIM_LUMINANCE).isWithin(1e-6f).of(0.28f)
        assertThat(TimerMode.entries).containsExactly(
            TimerMode.STOPWATCH,
            TimerMode.POMODORO,
            TimerMode.COUNTDOWN,
            TimerMode.FLOWMODORO,
        ).inOrder()
    }

    @Test
    fun midnightReset_switchesExactlyAt0000() {
        val beforeMidnight = ZonedDateTime.of(2026, 12, 26, 23, 59, 59, 999_000_000, seoul)
            .toInstant().toEpochMilli()
        val atMidnight = ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, seoul)
            .toInstant().toEpochMilli()

        val keyBefore = StudyDayKey.fromInstant(beforeMidnight, seoul)
        val keyAt = StudyDayKey.fromInstant(atMidnight, seoul)

        assertThat(keyBefore.value).isEqualTo(20261226)
        assertThat(keyAt.value).isEqualTo(20261227)
        assertThat(keyBefore.plusDays(1)).isEqualTo(keyAt)
        assertThat(keyAt.minusDays(1)).isEqualTo(keyBefore)
        assertThat(keyBefore.formatIso()).isEqualTo("2026-12-26")
    }

    @Test
    fun midnightReset_handlesYearAndLeapDayRollover() {
        val yearEnd = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, utc)
            .toInstant().toEpochMilli()
        val newYear = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, utc)
            .toInstant().toEpochMilli()
        val leapDay = ZonedDateTime.of(2024, 2, 29, 12, 0, 0, 0, utc)
            .toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(yearEnd, utc).value).isEqualTo(20261231)
        assertThat(StudyDayKey.fromInstant(newYear, utc).value).isEqualTo(20270101)
        assertThat(StudyDayKey.fromInstant(leapDay, utc).toLocalDate()).isEqualTo(LocalDate.of(2024, 2, 29))
    }

    @Test
    fun custom0400Reset_attributesLateNightHoursToPreviousStudyDay() {
        val reset0400 = 240 // 04:00 AM
        val justAfterMidnight = ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, seoul)
            .toInstant().toEpochMilli()
        val before0400 = ZonedDateTime.of(2026, 12, 27, 3, 59, 59, 999_000_000, seoul)
            .toInstant().toEpochMilli()
        val exact0400 = ZonedDateTime.of(2026, 12, 27, 4, 0, 0, 0, seoul)
            .toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(justAfterMidnight, seoul, reset0400).value).isEqualTo(20261226)
        assertThat(StudyDayKey.fromInstant(before0400, seoul, reset0400).value).isEqualTo(20261226)
        assertThat(StudyDayKey.fromInstant(exact0400, seoul, reset0400).value).isEqualTo(20261227)
    }

    @Test
    fun custom0400Reset_handlesNewYearsEarlyMorning() {
        val reset0400 = 240
        val newYear0230 = ZonedDateTime.of(2027, 1, 1, 2, 30, 0, 0, utc)
            .toInstant().toEpochMilli()
        val newYear0400 = ZonedDateTime.of(2027, 1, 1, 4, 0, 0, 0, utc)
            .toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(newYear0230, utc, reset0400).value).isEqualTo(20261231)
        assertThat(StudyDayKey.fromInstant(newYear0400, utc, reset0400).value).isEqualTo(20270101)
    }

    @Test
    fun nextDayResetUtcMs_computesStrictlyFutureBoundaryForMidnightAnd0400() {
        val atMidnight = ZonedDateTime.of(2026, 12, 26, 0, 0, 0, 0, utc).toInstant().toEpochMilli()
        val expectedNextMidnight = ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertThat(StudyDayKey.nextDayResetUtcMs(atMidnight, utc, 0)).isEqualTo(expectedNextMidnight)

        val at0230 = ZonedDateTime.of(2026, 12, 26, 2, 30, 0, 0, utc).toInstant().toEpochMilli()
        val sameDay0400 = ZonedDateTime.of(2026, 12, 26, 4, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertThat(StudyDayKey.nextDayResetUtcMs(at0230, utc, 240)).isEqualTo(sameDay0400)

        val at0400 = ZonedDateTime.of(2026, 12, 26, 4, 0, 0, 0, utc).toInstant().toEpochMilli()
        val nextDay0400 = ZonedDateTime.of(2026, 12, 27, 4, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertThat(StudyDayKey.nextDayResetUtcMs(at0400, utc, 240)).isEqualTo(nextDay0400)
    }

    @Test
    fun dstSpringForward_switchesExactlyAt0400WallClockAndMaintainsNextResetInvariant() {
        // 2026-03-08 America/New_York springs forward from 01:59:59 EST (-05:00) to 03:00:00 EDT (-04:00).
        val reset0400 = 240
        val before0400Edt = ZonedDateTime.of(2026, 3, 8, 3, 59, 59, 999_000_000, newYork)
            .toInstant().toEpochMilli()
        val exact0400Edt = ZonedDateTime.of(2026, 3, 8, 4, 0, 0, 0, newYork)
            .toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(before0400Edt, newYork, reset0400).value).isEqualTo(20260307)
        assertThat(StudyDayKey.fromInstant(exact0400Edt, newYork, reset0400).value).isEqualTo(20260308)

        val nextReset = StudyDayKey.nextDayResetUtcMs(before0400Edt, newYork, reset0400)
        assertThat(nextReset).isEqualTo(exact0400Edt)
        assertThat(StudyDayKey.fromInstant(nextReset, newYork, reset0400).value).isEqualTo(20260308)

        // 23-hour logical day check under 00:00 reset.
        val springDay = StudyDayKey(20260308)
        assertThat(springDay.dayEndUtcMs(newYork, 0) - springDay.dayStartUtcMs(newYork, 0))
            .isEqualTo(23L * 3_600_000L)
    }

    @Test
    fun dstFallBack_switchesExactlyAt0400WallClockAndNeverJumpsBackwardsDuringRepeatedHour() {
        // 2026-11-01 America/New_York falls back: 01:00..02:00 occurs twice (EDT -04:00, then EST -05:00).
        val reset0400 = 240
        val before0400Est = ZonedDateTime.of(2026, 11, 1, 3, 59, 59, 999_000_000, newYork)
            .toInstant().toEpochMilli()
        val exact0400Est = ZonedDateTime.of(2026, 11, 1, 4, 0, 0, 0, newYork)
            .toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(before0400Est, newYork, reset0400).value).isEqualTo(20261031)
        assertThat(StudyDayKey.fromInstant(exact0400Est, newYork, reset0400).value).isEqualTo(20261101)

        // Reset inside the repeated 01:30 hour (90m): once crossed at 01:30 EDT, 01:15 EST stays on 20261101.
        val reset0130 = 90
        val first0130Edt = ZonedDateTime.ofLocal(
            LocalDate.of(2026, 11, 1).atTime(1, 30),
            newYork,
            ZoneOffset.ofHours(-4),
        ).toInstant().toEpochMilli()
        val second0115Est = ZonedDateTime.ofLocal(
            LocalDate.of(2026, 11, 1).atTime(1, 15),
            newYork,
            ZoneOffset.ofHours(-5),
        ).toInstant().toEpochMilli()

        assertThat(StudyDayKey.fromInstant(first0130Edt, newYork, reset0130).value).isEqualTo(20261101)
        assertThat(StudyDayKey.fromInstant(second0115Est, newYork, reset0130).value).isEqualTo(20261101)

        // 25-hour logical day check under 00:00 reset.
        val fallDay = StudyDayKey(20261101)
        assertThat(fallDay.dayEndUtcMs(newYork, 0) - fallDay.dayStartUtcMs(newYork, 0))
            .isEqualTo(25L * 3_600_000L)
    }

    @Test
    fun toCoordinate_computesMinuteOfStudyDayAndClockHour() {
        val instant = ZonedDateTime.of(2026, 12, 27, 2, 15, 0, 0, seoul).toInstant().toEpochMilli()
        val coord = StudyDayKey.toCoordinate(instant, seoul, dayResetMinutes = 240)

        assertThat(coord.studyDayKey.value).isEqualTo(20261226)
        assertThat(coord.clockHour).isEqualTo(2)
        assertThat(coord.minuteOfStudyDay).isEqualTo(22 * 60 + 15) // 22h15m after 04:00 AM
        assertThat(coord.studyHour).isEqualTo(22)
        assertThat(coord.isoWeekday).isEqualTo(6) // 2026-12-26 is Saturday
    }

    @Test
    fun outOfRangeDayResetMinutes_throwsIllegalArgument() {
        val now = ZonedDateTime.of(2026, 12, 26, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertThrows(IllegalArgumentException::class.java) {
            StudyDayKey.fromInstant(now, utc, -30)
        }
        assertThrows(IllegalArgumentException::class.java) {
            StudyDayKey.fromInstant(now, utc, 390)
        }
    }
}
