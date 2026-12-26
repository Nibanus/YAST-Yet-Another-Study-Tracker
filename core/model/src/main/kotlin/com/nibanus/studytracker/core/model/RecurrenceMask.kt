package com.nibanus.studytracker.core.model

/**
 * 7-bit ISO-8601 weekday recurrence bitmask utilities (Monday = bit 0 .. Sunday = bit 6).
 *
 * Used by both recurring [Todo] items and [DDayGoal.plannedRestWeekdaysMask].
 */
object RecurrenceMask {
    const val NONE: Int = 0
    const val MONDAY: Int = 1 shl 0
    const val TUESDAY: Int = 1 shl 1
    const val WEDNESDAY: Int = 1 shl 2
    const val THURSDAY: Int = 1 shl 3
    const val FRIDAY: Int = 1 shl 4
    const val SATURDAY: Int = 1 shl 5
    const val SUNDAY: Int = 1 shl 6

    const val WEEKDAYS: Int = MONDAY or TUESDAY or WEDNESDAY or THURSDAY or FRIDAY
    const val WEEKENDS: Int = SATURDAY or SUNDAY
    const val EVERY_DAY: Int = WEEKDAYS or WEEKENDS

    private const val ALL_BITS_MASK: Int = EVERY_DAY

    private val SHORT_DAY_NAMES: List<String> = listOf(
        "Mon",
        "Tue",
        "Wed",
        "Thu",
        "Fri",
        "Sat",
        "Sun",
    )

    /** Masks [mask] down to the valid 7 weekday bits (`0..127`). */
    fun normalize(mask: Int): Int = mask and ALL_BITS_MASK

    /** Returns the single-bit mask (`1 shl (isoWeekday - 1)`) for ISO weekday `1` (Mon) .. `7` (Sun). */
    fun bitForIsoWeekday(isoWeekday: Int): Int {
        require(isoWeekday in 1..7) { "isoWeekday must be in 1..7 (Mon..Sun), got $isoWeekday" }
        return 1 shl (isoWeekday - 1)
    }

    /** Returns the single-bit mask corresponding to [dayKey]'s ISO weekday. */
    fun bitForDay(dayKey: StudyDayKey): Int = bitForIsoWeekday(dayKey.isoWeekday)

    /** True when at least one weekday bit is enabled. */
    fun isRecurring(mask: Int): Boolean = normalize(mask) != NONE

    /** True when [isoWeekday] (`1..7`) is enabled in [mask]. */
    fun isScheduledForIsoWeekday(mask: Int, isoWeekday: Int): Boolean =
        (normalize(mask) and bitForIsoWeekday(isoWeekday)) != 0

    /** True when [dayKey]'s ISO weekday is enabled in [mask]. */
    fun isScheduledForDay(mask: Int, dayKey: StudyDayKey): Boolean =
        isScheduledForIsoWeekday(mask, dayKey.isoWeekday)

    /** Toggles [isoWeekday] (`1..7`) in [mask] and returns the normalized 7-bit result. */
    fun toggleWeekday(mask: Int, isoWeekday: Int): Int =
        normalize(mask) xor bitForIsoWeekday(isoWeekday)

    /** Explicitly enables or disables [isoWeekday] (`1..7`) in [mask]. */
    fun setWeekday(mask: Int, isoWeekday: Int, enabled: Boolean): Int {
        val normalized = normalize(mask)
        val bit = bitForIsoWeekday(isoWeekday)
        return if (enabled) normalized or bit else normalized and bit.inv()
    }

    /** Builds a 7-bit recurrence mask from ISO weekdays (`1..7`). */
    fun fromIsoWeekdays(isoWeekdays: Iterable<Int>): Int {
        var acc = NONE
        for (day in isoWeekdays) {
            acc = acc or bitForIsoWeekday(day)
        }
        return acc
    }

    /** Returns enabled ISO weekdays (`1..7`) in Monday-to-Sunday order. */
    fun toIsoWeekdays(mask: Int): List<Int> {
        val normalized = normalize(mask)
        if (normalized == NONE) return emptyList()
        val result = ArrayList<Int>(7)
        for (isoWeekday in 1..7) {
            if ((normalized and bitForIsoWeekday(isoWeekday)) != 0) {
                result += isoWeekday
            }
        }
        return result
    }

    /**
     * Human-compact recurrence summary:
     * - `NONE` -> `"None"`
     * - `EVERY_DAY` -> `"Every day"`
     * - `WEEKDAYS` -> `"Weekdays"`
     * - `WEEKENDS` -> `"Weekends"`
     * - Other combinations -> `"Mon, Wed, Fri"`
     */
    fun labelSummary(mask: Int): String = when (val normalized = normalize(mask)) {
        NONE -> "None"
        EVERY_DAY -> "Every day"
        WEEKDAYS -> "Weekdays"
        WEEKENDS -> "Weekends"
        else -> toIsoWeekdays(normalized).joinToString(separator = ", ") { isoDay ->
            SHORT_DAY_NAMES[isoDay - 1]
        }
    }
}
