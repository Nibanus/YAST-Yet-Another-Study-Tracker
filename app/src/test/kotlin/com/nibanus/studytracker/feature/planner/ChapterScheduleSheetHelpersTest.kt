package com.nibanus.studytracker.feature.planner

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.feature.timeline.toggleFocusFeelSelection
import org.junit.Test

class ChapterScheduleSheetHelpersTest {

    @Test
    fun parseCustomChapterLines_trimsAndDropsBlankLines() {
        val raw = "\n  Chapter 1: Limits \r\n\n  Chapter 2: Derivatives\n   \nChapter 3: Integrals  "
        assertThat(parseCustomChapterLines(raw))
            .containsExactly(
                "Chapter 1: Limits",
                "Chapter 2: Derivatives",
                "Chapter 3: Integrals",
            )
            .inOrder()
    }

    @Test
    fun resolveEffectiveCustomChapters_combinesCommittedItemsAndUncommittedDraftLines() {
        val committed = listOf("Unit 1", "Unit 2")
        val draft = "Unit 3\n\nUnit 4"
        assertThat(resolveEffectiveCustomChapters(committed, draft))
            .containsExactly("Unit 1", "Unit 2", "Unit 3", "Unit 4")
            .inOrder()

        assertThat(resolveEffectiveCustomChapters(emptyList(), "Lecture A\nLecture B"))
            .containsExactly("Lecture A", "Lecture B")
            .inOrder()
    }

    @Test
    fun resolveChapterTitles_quickGenerateAndCustomList() {
        val generated = resolveChapterTitles(
            mode = ChapterInputMode.QUICK_GENERATE,
            prefix = "Unit",
            rangeStart = 1,
            rangeEnd = 4,
            customLines = emptyList(),
        )
        assertThat(generated)
            .containsExactly("Unit 1", "Unit 2", "Unit 3", "Unit 4")
            .inOrder()

        val invalidRange = resolveChapterTitles(
            mode = ChapterInputMode.QUICK_GENERATE,
            prefix = "Chapter",
            rangeStart = 10,
            rangeEnd = 5,
            customLines = emptyList(),
        )
        assertThat(invalidRange).isEmpty()

        val custom = resolveChapterTitles(
            mode = ChapterInputMode.CUSTOM_LIST,
            prefix = "Ignored",
            rangeStart = 1,
            rangeEnd = 10,
            customLines = listOf("  Intro  ", "", "Review"),
        )
        assertThat(custom).containsExactly("Intro", "Review").inOrder()
    }

    @Test
    fun computeChapterSchedulePreview_skipsRestWeekdaysLinksActiveSubTopicsAndFormatsSummary() {
        val subjectId = "subj-chem"
        // Mon Dec 28, 2026 .. Sun Jan 3, 2027 (skip Sat & Sun -> 5 weekday study days)
        val startDay = StudyDayKey(20261228)
        val targetDay = StudyDayKey(20270103)
        val existingSubTopics = listOf(
            SubTopic(
                id = "st-ch1",
                subjectId = subjectId,
                name = "chapter 1", // case-insensitive match
                createdAtMs = 1_000L,
                updatedAtMs = 1_000L,
            ),
            SubTopic(
                id = "st-archived",
                subjectId = subjectId,
                name = "Chapter 2",
                isArchived = true, // archived sub-topic should NOT be linked
                createdAtMs = 1_000L,
                updatedAtMs = 1_000L,
            ),
        )

        val plan = computeChapterSchedulePreview(
            subjectId = subjectId,
            mode = ChapterInputMode.QUICK_GENERATE,
            prefix = "Chapter",
            rangeStart = 1,
            rangeEnd = 5,
            customLines = emptyList(),
            startDayKey = startDay,
            targetDayKey = targetDay,
            restWeekdaysMask = RecurrenceMask.WEEKENDS,
            existingSubTopics = existingSubTopics,
        )

        assertThat(plan).hasSize(5)
        // None should land on Saturday (6) or Sunday (7)
        assertThat(plan.none { it.scheduledDayKey.isoWeekday in 6..7 }).isTrue()
        assertThat(plan.first().scheduledDayKey).isEqualTo(StudyDayKey(20261228))
        assertThat(plan.last().scheduledDayKey).isEqualTo(StudyDayKey(20270101))
        assertThat(plan[0].subTopicId).isEqualTo("st-ch1")
        assertThat(plan[1].subTopicId).isNull()
        assertThat(formatChapterScheduleSummary(plan)).isEqualTo("5 items · 5 study days")

        // Dense plan: 10 chapters across 5 study days -> up to 2/day
        val densePlan = computeChapterSchedulePreview(
            subjectId = subjectId,
            mode = ChapterInputMode.QUICK_GENERATE,
            prefix = "Chapter",
            rangeStart = 1,
            rangeEnd = 10,
            customLines = emptyList(),
            startDayKey = startDay,
            targetDayKey = targetDay,
            restWeekdaysMask = RecurrenceMask.WEEKENDS,
            existingSubTopics = emptyList(),
        )
        assertThat(densePlan).hasSize(10)
        assertThat(formatChapterScheduleSummary(densePlan))
            .isEqualTo("10 items · 5 study days · up to 2/day")
        assertThat(formatChapterScheduleSummary(emptyList()))
            .isEqualTo("Add chapters above to preview")
    }

    @Test
    fun toggleFocusFeelSelection_selectsSwitchesAndClearsActivePill() {
        assertThat(toggleFocusFeelSelection(null, FocusFeel.DEEP)).isEqualTo(FocusFeel.DEEP)
        assertThat(toggleFocusFeelSelection(FocusFeel.DEEP, FocusFeel.STEADY)).isEqualTo(FocusFeel.STEADY)
        assertThat(toggleFocusFeelSelection(FocusFeel.STEADY, FocusFeel.STEADY)).isNull()
        assertThat(toggleFocusFeelSelection(FocusFeel.SCATTERED, FocusFeel.SCATTERED)).isNull()
    }
}
