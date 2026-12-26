package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * Single chapter / syllabus unit allocated to a target study day by [ChapterSchedulePlanner].
 */
@Serializable
data class PlannedChapterItem(
    val title: String,
    val scheduledDayKey: StudyDayKey,
    val orderIndex: Int,
    val subjectId: String = "",
    val subTopicId: String? = null,
)

/**
 * 100% deterministic chapter / unit syllabus scheduler allocating ordered chapters evenly across
 * all non-rest study days in `[startDayKey..targetDayKey]`.
 *
 * Handles every calendar edge case cleanly:
 * - 1 day remaining (or `targetDayKey < startDayKey`): stacks all chapters cleanly on `startDayKey`
 * - More chapters than available study days: balanced round-even distribution (daily loads differ by <= 1)
 * - Fewer chapters than available study days: evenly spaced across `[firstStudyDay..lastStudyDay]`
 *   with zero collisions
 * - All days marked as rest days: graceful fallback to all calendar days in `[startDayKey..targetDayKey]`
 */
object ChapterSchedulePlanner {

    /**
     * Generates numbered syllabus unit labels (e.g., `"Chapter 1"` .. `"Chapter 12"`).
     * Returns an empty list when `end < start`.
     */
    fun generateNumberedChapters(
        prefix: String = "Chapter",
        start: Int = 1,
        end: Int = 12,
    ): List<String> {
        if (end < start) return emptyList()
        val cleanPrefix = prefix.trim().ifEmpty { "Chapter" }
        return (start..end).map { number -> "$cleanPrefix $number" }
    }

    /**
     * Allocates non-blank [chapterTitles] evenly across non-rest study days in
     * `[startDayKey..targetDayKey]`.
     *
     * @param subjectId Subject owning these chapters (stored on each [PlannedChapterItem]).
     * @param chapterTitles Ordered list of chapter/unit titles (blank entries are ignored).
     * @param startDayKey Inclusive first logical study day.
     * @param targetDayKey Inclusive final logical study day (clamped to `>= startDayKey`).
     * @param restWeekdaysMask 7-bit ISO weekday [RecurrenceMask] of recurring planned rest days.
     * @param existingSubTopicIds Optional map of existing sub-topic name -> sub-topic ID for
     *   case-insensitive linking without recreating sub-topics.
     * @param restDayKeys Optional ad-hoc [StudyDayKey] rest days to skip when non-rest days exist.
     */
    fun plan(
        subjectId: String,
        chapterTitles: List<String>,
        startDayKey: StudyDayKey,
        targetDayKey: StudyDayKey,
        restWeekdaysMask: Int = RecurrenceMask.NONE,
        existingSubTopicIds: Map<String, String> = emptyMap(),
        restDayKeys: Set<StudyDayKey> = emptySet(),
    ): List<PlannedChapterItem> {
        val cleanedChapters = chapterTitles.mapNotNull { raw ->
            raw.trim().takeIf { it.isNotEmpty() }
        }
        if (cleanedChapters.isEmpty()) return emptyList()

        val effectiveEndDayKey = if (targetDayKey < startDayKey) startDayKey else targetDayKey
        val startDate = startDayKey.toLocalDate()
        val endDate = effectiveEndDayKey.toLocalDate()

        val allCalendarDays = ArrayList<StudyDayKey>()
        val nonRestDays = ArrayList<StudyDayKey>()
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val dayKey = StudyDayKey.fromLocalDate(cursor)
            allCalendarDays.add(dayKey)
            val isRest = RecurrenceMask.isScheduledForDay(restWeekdaysMask, dayKey) ||
                dayKey in restDayKeys
            if (!isRest) {
                nonRestDays.add(dayKey)
            }
            cursor = cursor.plusDays(1)
        }

        // Graceful fallback if every single day in the window was marked as a rest day.
        val availableDays = if (nonRestDays.isNotEmpty()) nonRestDays else allCalendarDays
        val dayCount = availableDays.size
        val chapterCount = cleanedChapters.size

        val normalizedSubTopicLookup: Map<String, String> = if (existingSubTopicIds.isEmpty()) {
            emptyMap()
        } else {
            buildMap(existingSubTopicIds.size) {
                for ((name, id) in existingSubTopicIds) {
                    val key = name.trim().lowercase(Locale.ROOT)
                    if (key.isNotEmpty() && id.isNotBlank()) {
                        putIfAbsent(key, id)
                    }
                }
            }
        }

        val result = ArrayList<PlannedChapterItem>(chapterCount)
        for (i in 0 until chapterCount) {
            val dayIndex = when {
                dayCount == 1 -> 0
                chapterCount == 1 -> 0
                chapterCount <= dayCount ->
                    ((i.toLong() * (dayCount - 1).toLong()) / (chapterCount - 1).toLong()).toInt()
                else ->
                    ((i.toLong() * dayCount.toLong()) / chapterCount.toLong()).toInt()
            }.coerceIn(0, dayCount - 1)

            val title = cleanedChapters[i]
            val matchedSubTopicId = existingSubTopicIds[title]
                ?: normalizedSubTopicLookup[title.lowercase(Locale.ROOT)]

            result.add(
                PlannedChapterItem(
                    title = title,
                    scheduledDayKey = availableDays[dayIndex],
                    orderIndex = i,
                    subjectId = subjectId,
                    subTopicId = matchedSubTopicId,
                ),
            )
        }
        return result
    }
}
