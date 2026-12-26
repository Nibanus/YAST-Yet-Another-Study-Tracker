package com.nibanus.studytracker.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * Immutable logical study-day identifier stored in YYYYMMDD integer format (e.g., 20261226).
 *
 * Logical days shift by [TimerDefaults.DEFAULT_DAY_RESET_MINUTES] (00:00 midnight by default,
 * configurable up to 06:00 AM / 360 minutes) so late-night study sessions stay cleanly attributed
 * to a single deterministic calendar key even across timezone travel and DST transitions.
 */
@Serializable
@JvmInline
value class StudyDayKey(val value: Int) : Comparable<StudyDayKey> {

    val year: Int
        get() = value / 10_000

    val month: Int
        get() = (value / 100) % 100

    val dayOfMonth: Int
        get() = value % 100

    fun toLocalDate(): LocalDate = LocalDate.of(year, month, dayOfMonth)

    /** ISO-8601 weekday (1 = Monday .. 7 = Sunday) of this logical study day. */
    val isoWeekday: Int
        get() = toLocalDate().dayOfWeek.value

    fun plusDays(days: Long): StudyDayKey = fromLocalDate(toLocalDate().plusDays(days))

    fun minusDays(days: Long): StudyDayKey = fromLocalDate(toLocalDate().minusDays(days))

    fun formatIso(): String = toLocalDate().toString()

    /**
     * Exact UTC epoch millisecond timestamp where this logical study day begins in [zoneId]
     * under [dayResetMinutes].
     */
    fun dayStartUtcMs(
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): Long = dayStartUtcMs(toLocalDate(), zoneId, dayResetMinutes)

    /**
     * Exact UTC epoch millisecond timestamp where this logical study day ends (exclusive) in
     * [zoneId] under [dayResetMinutes], equal to `plusDays(1).dayStartUtcMs(...)`.
     */
    fun dayEndUtcMs(
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): Long = dayStartUtcMs(toLocalDate().plusDays(1), zoneId, dayResetMinutes)

    override fun compareTo(other: StudyDayKey): Int = value.compareTo(other.value)

    companion object {
        fun fromLocalDate(date: LocalDate): StudyDayKey =
            StudyDayKey(date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth)

        /**
         * Validates [dayResetMinutes] against the locked [0..360] range.
         */
        fun requireValidDayResetMinutes(dayResetMinutes: Int) {
            require(dayResetMinutes in TimerDefaults.MIN_DAY_RESET_MINUTES..TimerDefaults.MAX_DAY_RESET_MINUTES) {
                "dayResetMinutes must be within ${TimerDefaults.MIN_DAY_RESET_MINUTES}..${TimerDefaults.MAX_DAY_RESET_MINUTES}, got $dayResetMinutes"
            }
        }

        /**
         * Exact UTC start instant of logical day [date] at local reset time [dayResetMinutes] in [zoneId].
         *
         * Using [LocalDate.atTime] + [java.time.LocalDateTime.atZone] guarantees strictly monotonic
         * day boundaries across DST spring-forward gaps and fall-back overlaps.
         */
        fun dayStartUtcMs(
            date: LocalDate,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): Long {
            requireValidDayResetMinutes(dayResetMinutes)
            val resetTime = LocalTime.of(dayResetMinutes / 60, dayResetMinutes % 60)
            return date.atTime(resetTime).atZone(zoneId).toInstant().toEpochMilli()
        }

        /**
         * Resolves the logical [StudyDayKey] for [instantUtcMs] in [zoneId] under [dayResetMinutes].
         *
         * Guarantees the invariant:
         * `dayStartUtcMs(result) <= instantUtcMs < dayStartUtcMs(result.plusDays(1))`
         * across all DST spring-forward and fall-back transitions.
         */
        fun fromInstant(
            instantUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): StudyDayKey {
            requireValidDayResetMinutes(dayResetMinutes)
            var date = Instant.ofEpochMilli(instantUtcMs).atZone(zoneId).toLocalDate()
            while (instantUtcMs < dayStartUtcMs(date, zoneId, dayResetMinutes)) {
                date = date.minusDays(1)
            }
            while (instantUtcMs >= dayStartUtcMs(date.plusDays(1), zoneId, dayResetMinutes)) {
                date = date.plusDays(1)
            }
            return fromLocalDate(date)
        }

        /**
         * Computes the strictly-future UTC epoch millisecond timestamp of the next day-reset boundary.
         *
         * Always equals `fromInstant(nowUtcMs, zoneId, dayResetMinutes).plusDays(1).dayStartUtcMs(...)`.
         */
        fun nextDayResetUtcMs(
            nowUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): Long {
            val currentDay = fromInstant(nowUtcMs, zoneId, dayResetMinutes)
            return currentDay.plusDays(1).dayStartUtcMs(zoneId, dayResetMinutes)
        }

        /**
         * Resolves the full deterministic [StudyDayCoordinate] for [instantUtcMs] in [zoneId].
         */
        fun toCoordinate(
            instantUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): StudyDayCoordinate {
            val dayKey = fromInstant(instantUtcMs, zoneId, dayResetMinutes)
            val logicalDate = dayKey.toLocalDate()
            val local = Instant.ofEpochMilli(instantUtcMs).atZone(zoneId)
            val minuteOfStudyDay = (local.hour * 60 + local.minute - dayResetMinutes).mod(1_440)
            return StudyDayCoordinate(
                studyDayKey = dayKey,
                epochDay = logicalDate.toEpochDay().toInt(),
                minuteOfStudyDay = minuteOfStudyDay,
                studyHour = minuteOfStudyDay / 60,
                clockHour = local.hour,
                isoWeekday = logicalDate.dayOfWeek.value,
            )
        }
    }
}

/**
 * Full logical-day coordinate projection aligned with `04-analytics-themes.md` §1.1.
 */
@Serializable
data class StudyDayCoordinate(
    val studyDayKey: StudyDayKey,
    val epochDay: Int,
    val minuteOfStudyDay: Int,
    val studyHour: Int,
    val clockHour: Int,
    val isoWeekday: Int,
)
