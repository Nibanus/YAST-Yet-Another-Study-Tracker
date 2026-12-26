package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import org.junit.Test

class ChapterSchedulePlannerTest {

    @Test
    fun generateNumberedChapters_producesCleanRangeAndHandlesInvalidBounds() {
        val chapters = ChapterSchedulePlanner.generateNumberedChapters(prefix = "Chapter", start = 1, end = 12)
        assertThat(chapters).hasSize(12)
        assertThat(chapters.first()).isEqualTo("Chapter 1")
        assertThat(chapters.last()).isEqualTo("Chapter 12")

        val units = ChapterSchedulePlanner.generateNumberedChapters(prefix = "  Unit ", start = 3, end = 5)
        assertThat(units).containsExactly("Unit 3", "Unit 4", "Unit 5").inOrder()

        assertThat(ChapterSchedulePlanner.generateNumberedChapters(start = 5, end = 2)).isEmpty()
    }

    @Test
    fun moreChaptersThanDays_distributesBalancedLoadsSkippingRestDays() {
        // Mon Dec 21 .. Fri Dec 25, 2026 (5 calendar days), Wed & Fri are rest -> 3 study days (21, 22, 24)
        // 10 chapters across 3 study days -> loads [4, 3, 3]
        val chapters = ChapterSchedulePlanner.generateNumberedChapters("Ch", 1, 10)
        val plan = ChapterSchedulePlanner.plan(
            subjectId = "subj_bio",
            chapterTitles = chapters,
            startDayKey = StudyDayKey(20261221),
            targetDayKey = StudyDayKey(20261225),
            restWeekdaysMask = RecurrenceMask.WEDNESDAY or RecurrenceMask.FRIDAY,
            existingSubTopicIds = mapOf("ch 1" to "st-existing-1"),
        )

        assertThat(plan).hasSize(10)
        assertThat(plan.map { it.orderIndex }).containsExactlyElementsIn(0..9).inOrder()
        assertThat(plan.first().subTopicId).isEqualTo("st-existing-1")
        assertThat(plan[1].subTopicId).isNull()

        val countsByDay = plan.groupingBy { it.scheduledDayKey }.eachCount()
        assertThat(countsByDay.keys).containsExactly(
            StudyDayKey(20261221),
            StudyDayKey(20261222),
            StudyDayKey(20261224),
        )
        assertThat(countsByDay[StudyDayKey(20261221)]).isEqualTo(4)
        assertThat(countsByDay[StudyDayKey(20261222)]).isEqualTo(3)
        assertThat(countsByDay[StudyDayKey(20261224)]).isEqualTo(3)
    }

    @Test
    fun fewerChaptersThanDays_spacesChaptersEvenlyWithZeroCollisions() {
        // 10 consecutive days Dec 1..10, 4 chapters -> indices 0, 3, 6, 9 (Dec 1, 4, 7, 10)
        val plan = ChapterSchedulePlanner.plan(
            subjectId = "subj_hist",
            chapterTitles = listOf("Unit 1", "Unit 2", "Unit 3", "Unit 4"),
            startDayKey = StudyDayKey(20261201),
            targetDayKey = StudyDayKey(20261210),
        )

        assertThat(plan.map { it.scheduledDayKey }).containsExactly(
            StudyDayKey(20261201),
            StudyDayKey(20261204),
            StudyDayKey(20261207),
            StudyDayKey(20261210),
        ).inOrder()
    }

    @Test
    fun oneDayLeftAndPastTarget_schedulesAllChaptersOnStartDay() {
        val start = StudyDayKey(20261226)
        val sameDayPlan = ChapterSchedulePlanner.plan(
            subjectId = "subj_math",
            chapterTitles = listOf("Ch 1", "Ch 2", "Ch 3"),
            startDayKey = start,
            targetDayKey = start,
        )
        assertThat(sameDayPlan).hasSize(3)
        assertThat(sameDayPlan.map { it.scheduledDayKey }.distinct()).containsExactly(start)

        // Target earlier than start clamps safely to startDayKey
        val pastTargetPlan = ChapterSchedulePlanner.plan(
            subjectId = "subj_math",
            chapterTitles = listOf("Ch 1", "Ch 2"),
            startDayKey = start,
            targetDayKey = StudyDayKey(20261220),
        )
        assertThat(pastTargetPlan.map { it.scheduledDayKey }.distinct()).containsExactly(start)
    }

    @Test
    fun allRestDaysFallback_stillSchedulesAcrossCalendarWindow() {
        // Sat Dec 26 & Sun Dec 27 with WEEKENDS rest mask -> 0 non-rest days -> falls back to [Dec 26, Dec 27]
        val plan = ChapterSchedulePlanner.plan(
            subjectId = "subj_chem",
            chapterTitles = listOf("Ch 1", "Ch 2"),
            startDayKey = StudyDayKey(20261226),
            targetDayKey = StudyDayKey(20261227),
            restWeekdaysMask = RecurrenceMask.WEEKENDS,
        )

        assertThat(plan.map { it.scheduledDayKey }).containsExactly(
            StudyDayKey(20261226),
            StudyDayKey(20261227),
        ).inOrder()
    }

    @Test
    fun blankTitlesAreIgnoredCleanly() {
        val plan = ChapterSchedulePlanner.plan(
            subjectId = "subj_cs",
            chapterTitles = listOf("  ", "Intro", "", "  Graphs  "),
            startDayKey = StudyDayKey(20261221),
            targetDayKey = StudyDayKey(20261222),
        )
        assertThat(plan.map { it.title }).containsExactly("Intro", "Graphs").inOrder()
        assertThat(plan.map { it.orderIndex }).containsExactly(0, 1).inOrder()
    }
}
