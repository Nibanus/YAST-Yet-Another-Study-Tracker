package com.nibanus.studytracker.core.model.habit

import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * Curated monochrome icon set for daily habits (rendered cleanly across light/dark themes and widgets).
 */
@Serializable
enum class HabitIcon(val label: String) {
    CHECK("Check"),
    BOOK("Reading"),
    WATER("Hydration"),
    FITNESS("Fitness"),
    MEDITATE("Meditate"),
    SLEEP("Sleep"),
    CODE("Coding"),
    LANGUAGE("Language"),
    WALK("Walk"),
    JOURNAL("Journal"),
    ;

    companion object {
        /**
         * Resolves a persisted icon key (case-insensitive) into [HabitIcon], defaulting to [CHECK].
         */
        fun fromKey(key: String?): HabitIcon {
            if (key.isNullOrBlank()) return CHECK
            val normalized = key.trim().uppercase(Locale.US)
            return entries.firstOrNull { it.name == normalized } ?: CHECK
        }
    }
}

/**
 * Dedicated recurring habit tracked independently of [com.nibanus.studytracker.core.model.Todo] items.
 *
 * Supports:
 * - Flexible weekly frequency targets (`targetDaysPerWeek` in `1..7`, e.g., `5×/week`)
 * - Optional specific-weekday schedule mask ([RecurrenceMask], default [RecurrenceMask.EVERY_DAY])
 * - 1-tap boolean (`dailyTargetCount = 1`) or multi-count (`dailyTargetCount > 1`, e.g., `8 glasses`)
 */
@Serializable
data class Habit(
    val id: String,
    val title: String,
    val colorSlotIndex: Int = 0,
    val icon: HabitIcon = HabitIcon.CHECK,
    val targetDaysPerWeek: Int = 7,
    val scheduleMask: Int = RecurrenceMask.EVERY_DAY,
    val dailyTargetCount: Int = 1,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
    val createdAtUtcMs: Long,
    val updatedAtUtcMs: Long,
    val deletedAtUtcMs: Long? = null,
) {
    /** True when this habit requires multiple increments per day (e.g. `8/8` glasses of water). */
    val isMultiCount: Boolean
        get() = dailyTargetCount > 1

    /** True when [dayKey]'s ISO weekday is enabled in [scheduleMask]. */
    fun isScheduledOn(dayKey: StudyDayKey): Boolean {
        val normalized = RecurrenceMask.normalize(scheduleMask)
        if (normalized == RecurrenceMask.NONE) return true
        return RecurrenceMask.isScheduledForDay(normalized, dayKey)
    }

    companion object {
        const val MIN_TARGET_DAYS_PER_WEEK: Int = 1
        const val MAX_TARGET_DAYS_PER_WEEK: Int = 7
        const val MIN_DAILY_TARGET_COUNT: Int = 1
        const val MAX_DAILY_TARGET_COUNT: Int = 99
    }
}

/**
 * Per-day completion log for a single [Habit], uniquely keyed by `(habitId, studyDayKey)`.
 */
@Serializable
data class HabitLog(
    val habitId: String,
    val studyDayKey: StudyDayKey,
    val completedCount: Int,
    val note: String? = null,
    val updatedAtUtcMs: Long,
)

/**
 * Humane, guilt-free statistics snapshot for a single [Habit] evaluated on a selected [StudyDayKey].
 */
@Serializable
data class HabitStats(
    /** Distinct completed days in the ISO week (Mon..Sun) containing the selected day. */
    val completedDaysThisWeek: Int,
    /** Clamped weekly target days (`1..7`). */
    val targetDaysPerWeek: Int,
    /** Clamped `[0f, 1f]` weekly target attainment (`completedDaysThisWeek / targetDaysPerWeek`). */
    val weeklyRatio: Float,
    /** Clamped `[0f, 1f]` 30-day consistency ratio respecting Rest Days, schedule mask, and weekly target. */
    val consistency30DayRatio: Float,
    /** Forgiving streak in completed days, bridging Rest Days and weekly target allowances. */
    val forgivingStreakDays: Int,
    /** Total lifetime completed days present in the supplied log history. */
    val totalCompletions: Int,
    /** True when `countOnSelectedDay >= habit.dailyTargetCount`. */
    val isCompletedOnSelectedDay: Boolean,
    /** Recorded count on the selected logical day (`0` if unlogged). */
    val countOnSelectedDay: Int,
)

/**
 * Single day cell in a habit's 12-week (84-day) mini contribution heatmap.
 */
@Serializable
data class HabitHeatmapCell(
    val dayKey: StudyDayKey,
    val completedCount: Int,
    val dailyTargetCount: Int,
    /** Discrete perceptual intensity level in `0..4`. */
    val intensityLevel: Int,
    val isCompleted: Boolean,
    val isRestDay: Boolean = false,
)
