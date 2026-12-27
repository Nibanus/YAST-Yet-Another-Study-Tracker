package com.nibanus.studytracker.core.model.calendar

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * Destination entity type when importing a calendar event into Yet Another Study Tracker.
 */
@Serializable
enum class CalendarImportTarget {
    STUDY_SESSION,
    TODO,
    D_DAY_GOAL,
}

/**
 * Selectable date window bounding which calendar events are fetched and expanded.
 */
@Serializable
enum class CalendarDateWindow(
    val label: String,
    val pastDays: Long,
    val futureDays: Long,
) {
    PAST_30_TO_NEXT_30("±30 days", 30L, 30L),
    PAST_90_TO_NEXT_90("±90 days", 90L, 90L),
    THIS_MONTH("This month", 0L, 0L),
    PAST_365_TO_NEXT_180("1 year", 365L, 180L),
    ;

    /**
     * Resolves inclusive `[startUtcMs, endUtcMs]` bounds around [nowUtcMs] in [zoneId].
     *
     * For [THIS_MONTH], spans from day 1 at `00:00:00.000` to the final day of the month at
     * `23:59:59.999` in [zoneId]. For rolling windows, subtracts [pastDays] and adds [futureDays]
     * around [nowUtcMs].
     */
    fun resolveBoundsUtcMs(nowUtcMs: Long, zoneId: ZoneId): Pair<Long, Long> {
        if (this == THIS_MONTH) {
            val today = Instant.ofEpochMilli(nowUtcMs).atZone(zoneId).toLocalDate()
            val firstDay = today.withDayOfMonth(1)
            val startUtcMs = firstDay.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val nextMonthStartUtcMs = firstDay.plusMonths(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            return startUtcMs to (nextMonthStartUtcMs - 1L).coerceAtLeast(startUtcMs)
        }
        return (nowUtcMs - pastDays * MILLIS_PER_DAY) to (nowUtcMs + futureDays * MILLIS_PER_DAY)
    }

    companion object {
        private const val MILLIS_PER_DAY: Long = 86_400_000L
    }
}

/**
 * Metadata for a calendar account exposed by the device's Android Calendar Provider.
 */
@Serializable
data class DeviceCalendarAccount(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val colorArgb: Int,
    val isPrimary: Boolean = false,
)

/**
 * Normalized calendar event parsed from either an RFC 5545 `.ics` feed/file or the device calendar.
 */
@Serializable
data class ParsedCalendarEvent(
    val uid: String,
    val title: String,
    val description: String? = null,
    val location: String? = null,
    val calendarName: String? = null,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val isAllDay: Boolean = false,
) {
    /** Non-negative event duration in milliseconds. */
    val durationMs: Long
        get() = (endUtcMs - startUtcMs).coerceAtLeast(0L)
}

/**
 * Reviewable import candidate produced by [CalendarImportPlanner] before committing to Room.
 */
@Serializable
data class CalendarImportCandidate(
    val key: String,
    val event: ParsedCalendarEvent,
    val target: CalendarImportTarget,
    val matchedSubjectId: String? = null,
    val isSelected: Boolean = true,
    val isDuplicate: Boolean = false,
    val duplicateReason: String? = null,
)

/**
 * Summary counts returned after committing a calendar import batch.
 */
@Serializable
data class CalendarImportResult(
    val importedSessions: Int,
    val importedTodos: Int,
    val importedDDays: Int,
    val skippedDuplicates: Int,
    val failedCount: Int = 0,
) {
    val totalImported: Int
        get() = importedSessions + importedTodos + importedDDays
}
