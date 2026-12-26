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
 * to a single deterministic calendar key even across timezone travel.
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

    fun plusDays(days: Long): StudyDayKey = fromLocalDate(toLocalDate().plusDays(days))

    fun minusDays(days: Long): StudyDayKey = fromLocalDate(toLocalDate().minusDays(days))

    fun formatIso(): String = toLocalDate().toString()

    override fun compareTo(other: StudyDayKey): Int = value.compareTo(other.value)

    companion object {
        fun fromLocalDate(date: LocalDate): StudyDayKey =
            StudyDayKey(date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth)

        /**
         * Resolves the logical [StudyDayKey] for [instantUtcMs] in [zoneId] under [dayResetMinutes].
         */
        fun fromInstant(
            instantUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): StudyDayKey {
            require(dayResetMinutes in TimerDefaults.MIN_DAY_RESET_MINUTES..TimerDefaults.MAX_DAY_RESET_MINUTES) {
                "dayResetMinutes must be within ${TimerDefaults.MIN_DAY_RESET_MINUTES}..${TimerDefaults.MAX_DAY_RESET_MINUTES}, got $dayResetMinutes"
            }
            val shifted = Instant.ofEpochMilli(instantUtcMs)
                .atZone(zoneId)
                .minusMinutes(dayResetMinutes.toLong())
            return StudyDayKey(shifted.year * 10_000 + shifted.monthValue * 100 + shifted.dayOfMonth)
        }

        /**
         * Computes the strictly-future UTC epoch millisecond timestamp of the next day-reset boundary.
         */
        fun nextDayResetUtcMs(
            nowUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): Long {
            require(dayResetMinutes in TimerDefaults.MIN_DAY_RESET_MINUTES..TimerDefaults.MAX_DAY_RESET_MINUTES) {
                "dayResetMinutes must be within ${TimerDefaults.MIN_DAY_RESET_MINUTES}..${TimerDefaults.MAX_DAY_RESET_MINUTES}, got $dayResetMinutes"
            }
            val nowZoned = Instant.ofEpochMilli(nowUtcMs).atZone(zoneId)
            val resetTime = LocalTime.of(dayResetMinutes / 60, dayResetMinutes % 60)
            var candidate = nowZoned.toLocalDate().atTime(resetTime).atZone(zoneId)
            if (candidate.toInstant().toEpochMilli() <= nowUtcMs) {
                candidate = nowZoned.toLocalDate().plusDays(1).atTime(resetTime).atZone(zoneId)
            }
            return candidate.toInstant().toEpochMilli()
        }
    }
}
