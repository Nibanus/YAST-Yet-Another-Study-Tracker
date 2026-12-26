package com.nibanus.studytracker.core.model

import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/**
 * Immutable planner task / todo item, optionally linked to a [Subject] and [SubTopic].
 *
 * Recurring completion invariant (schema-neutral for Room v1):
 * - Non-recurring todos (`recurrenceMask == 0`): [isCompleted] directly reflects completion state.
 * - Recurring todos (`recurrenceMask != 0`): stored as a single row (never cloned across days).
 *   Completion for a given logical `dayKey` is active iff [isCompleted] is true AND
 *   [completedAtUtcMs] maps to that exact `dayKey` under `(zoneId, dayResetMinutes)`.
 *   Therefore completing a recurring todo today never marks tomorrow completed.
 */
@Serializable
data class Todo(
    val id: String,
    val subjectId: String? = null,
    val subTopicId: String? = null,
    val title: String,
    val targetDayKey: StudyDayKey? = null,
    val isCompleted: Boolean = false,
    val completedAtUtcMs: Long? = null,
    val recurrenceMask: Int = RecurrenceMask.NONE,
    val sortOrder: Int = 0,
    val createdAtUtcMs: Long,
    val updatedAtUtcMs: Long,
    val notes: String? = null,
    val priority: Int = 1,
    val estimatedMin: Int? = null,
    val deletedAtUtcMs: Long? = null,
) {
    /** True when this todo repeats on one or more weekdays via [recurrenceMask]. */
    val isRecurring: Boolean
        get() = RecurrenceMask.isRecurring(recurrenceMask)

    /**
     * True if this todo should appear on [dayKey].
     * One-off todos match strictly by `targetDayKey == dayKey`; recurring todos match by weekday
     * bit and respect any optional start anchor `targetDayKey <= dayKey`.
     */
    fun isScheduledForDay(dayKey: StudyDayKey): Boolean =
        if (isRecurring) {
            RecurrenceMask.isScheduledForDay(recurrenceMask, dayKey) &&
                (targetDayKey == null || targetDayKey <= dayKey)
        } else {
            targetDayKey == dayKey
        }

    /**
     * Resolves whether this todo is completed on [dayKey] under [zoneId] and [dayResetMinutes].
     */
    fun isCompletedForDay(
        dayKey: StudyDayKey,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): Boolean {
        if (!isRecurring) return isCompleted
        if (!isCompleted) return false
        val completedAt = completedAtUtcMs ?: return false
        return StudyDayKey.fromInstant(completedAt, zoneId, dayResetMinutes) == dayKey
    }

    /**
     * Projects this todo for display on [dayKey], resetting [isCompleted] / [completedAtUtcMs]
     * on non-matching days for recurring items while keeping one-off items untouched.
     */
    fun projectedForDay(
        dayKey: StudyDayKey,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): Todo {
        if (!isRecurring) return this
        val completedForDay = isCompletedForDay(dayKey, zoneId, dayResetMinutes)
        return if (completedForDay) {
            this
        } else {
            copy(isCompleted = false, completedAtUtcMs = null)
        }
    }

    companion object {
        /**
         * Resolves the canonical `completedAtUtcMs` value to persist when toggling completion for
         * [forDayKey]. When marking completed, guarantees the timestamp falls within [forDayKey]'s
         * `[dayStartUtcMs, dayEndUtcMs)` bounds so recurring completion maps deterministically to
         * [forDayKey] even if checked off while viewing a past or future day.
         */
        fun resolveCompletedAtUtcMsForDay(
            isCompleted: Boolean,
            forDayKey: StudyDayKey,
            nowUtcMs: Long,
            zoneId: ZoneId,
            dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        ): Long? {
            if (!isCompleted) return null
            val dayStart = forDayKey.dayStartUtcMs(zoneId, dayResetMinutes)
            val dayEndExclusive = forDayKey.dayEndUtcMs(zoneId, dayResetMinutes)
            val dayLastInclusive = (dayEndExclusive - 1L).coerceAtLeast(dayStart)
            return nowUtcMs.coerceIn(dayStart, dayLastInclusive)
        }
    }
}

/**
 * Immutable exam / milestone D-Day goal with optional cumulative hour target and subject scoping.
 *
 * An empty [linkedSubjectIds] set tracks cumulative study across ALL subjects.
 */
@Serializable
data class DDayGoal(
    val id: String,
    val title: String,
    val targetDayKey: StudyDayKey,
    val startDayKey: StudyDayKey,
    val targetTotalHours: Double? = null,
    val linkedSubjectIds: Set<String> = emptySet(),
    val isPinned: Boolean = false,
    val isCompleted: Boolean = false,
    val plannedRestWeekdaysMask: Int = RecurrenceMask.NONE,
    val paceWindowDays: Int = 14,
    val createdAtUtcMs: Long,
    val updatedAtUtcMs: Long,
    val colorHex: String = "#6BA3FF",
    val sortOrder: Int = 0,
    val deletedAtUtcMs: Long? = null,
) {
    /**
     * Signed calendar days remaining from [todayKey] until [targetDayKey]:
     * - Positive (`> 0`): days left until target date
     * - Zero (`0`): today IS D-Day
     * - Negative (`< 0`): days elapsed past target date
     */
    fun daysRemainingFrom(todayKey: StudyDayKey): Int =
        ChronoUnit.DAYS.between(todayKey.toLocalDate(), targetDayKey.toLocalDate()).toInt()

    /**
     * Formats the canonical countdown badge label: `"D-42"`, `"D-Day"`, or `"D+3"`.
     */
    fun formatCountdownLabel(todayKey: StudyDayKey): String {
        val remaining = daysRemainingFrom(todayKey)
        return when {
            remaining > 0 -> "D-$remaining"
            remaining == 0 -> "D-Day"
            else -> "D+${-remaining}"
        }
    }

    /**
     * Counts remaining non-rest study days in `[start, targetDayKey)` excluding weekdays set in
     * [plannedRestWeekdaysMask]. Returns `0` once [todayKey] has reached or passed [targetDayKey].
     */
    fun remainingStudyDaysFrom(
        todayKey: StudyDayKey,
        includeToday: Boolean = true,
    ): Int {
        val firstDay = if (includeToday) todayKey else todayKey.plusDays(1)
        if (firstDay >= targetDayKey) return 0
        var count = 0
        var cursor = firstDay
        while (cursor < targetDayKey) {
            if (!RecurrenceMask.isScheduledForDay(plannedRestWeekdaysMask, cursor)) {
                count += 1
            }
            cursor = cursor.plusDays(1)
        }
        return count
    }

    /**
     * Simple deterministic daily hours required from [todayKey] onward given [completedHours] so far.
     * Returns `null` when [targetTotalHours] is unset.
     */
    fun requiredDailyHoursFrom(
        todayKey: StudyDayKey,
        completedHours: Double,
        includeToday: Boolean = true,
    ): Double? {
        val target = targetTotalHours ?: return null
        val remainingHours = (target - completedHours).coerceAtLeast(0.0)
        if (remainingHours <= 0.0) return 0.0
        val studyDays = remainingStudyDaysFrom(todayKey, includeToday = includeToday).coerceAtLeast(1)
        return remainingHours / studyDays.toDouble()
    }
}

/**
 * Immutable ad-hoc rest day marker protecting humane streaks and consistency rate (`CR_30`).
 */
@Serializable
data class RestDay(
    val studyDayKey: StudyDayKey,
    val note: String? = null,
    val createdAtUtcMs: Long,
)

/**
 * Composite session model pairing a finalized [StudySession] with its chronological
 * [SessionPause] intervals and attached [tagIds].
 */
@Serializable
data class SessionWithDetails(
    val session: StudySession,
    val pauses: List<SessionPause> = emptyList(),
    val tagIds: List<String> = emptyList(),
)
