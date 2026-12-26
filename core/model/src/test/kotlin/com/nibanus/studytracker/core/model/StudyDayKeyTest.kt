package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertThrows
import org.junit.Test

class StudyDayKeyTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    @Test
    fun defaults_matchLockedSpec() {
        assertThat(TimerDefaults.DEFAULT_DAY_RESET_MINUTES).isEqualTo(0)
        assertThat(TimerDefaults.MIN_SESSION_DISCARD_SEC).isEqualTo(15)
        assertThat(TimerDefaults.PAUSE_MERGE_GRACE_SEC).isEqualTo(15)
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
