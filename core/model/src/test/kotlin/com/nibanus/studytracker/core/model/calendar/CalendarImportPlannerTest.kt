package com.nibanus.studytracker.core.model.calendar

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Test

class CalendarImportPlannerTest {

    private val utc = ZoneOffset.UTC
    private val nowMs = Instant.parse("2026-05-15T12:00:00Z").toEpochMilli()

    private fun utcMs(iso: String): Long = Instant.parse(iso).toEpochMilli()

    private fun subject(
        id: String,
        name: String,
        isArchived: Boolean = false,
        deletedAtMs: Long? = null,
        sortOrder: Int = 0,
    ): Subject = Subject(
        id = id,
        name = name,
        colorHex = "#6BA3FF",
        sortOrder = sortOrder,
        isArchived = isArchived,
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
        deletedAtMs = deletedAtMs,
    )

    private fun event(
        uid: String = "evt-1",
        title: String = "Calculus Study",
        startIso: String = "2026-05-14T09:00:00Z",
        endIso: String = "2026-05-14T10:30:00Z",
        isAllDay: Boolean = false,
        calendarName: String? = null,
        location: String? = null,
        description: String? = null,
    ): ParsedCalendarEvent = ParsedCalendarEvent(
        uid = uid,
        title = title,
        description = description,
        location = location,
        calendarName = calendarName,
        startUtcMs = utcMs(startIso),
        endUtcMs = utcMs(endIso),
        isAllDay = isAllDay,
    )

    // -------------------------------------------------------------------------
    // Note formatting
    // -------------------------------------------------------------------------

    @Test
    fun formatImportedSessionNote_includesTitleLocationDescriptionAndDeterministicGcalTag() {
        val e = event(
            uid = "abc-123",
            title = "Organic Chemistry Lab",
            location = "  Lab 204  ",
            description = "Titration\n\nnotes and report prep",
        )

        val note = CalendarImportPlanner.formatImportedSessionNote(e)
        assertThat(note).contains("Organic Chemistry Lab")
        assertThat(note).contains("@ Lab 204")
        assertThat(note).contains("Titration notes and report prep")
        assertThat(note).contains(CalendarImportPlanner.GCAL_UID_TAG_PREFIX)
        assertThat(note).endsWith(CalendarImportPlanner.uidMarkerFor(e))

        // Different occurrences of same UID yield distinct markers
        val nextWeek = e.copy(
            startUtcMs = utcMs("2026-05-21T09:00:00Z"),
            endUtcMs = utcMs("2026-05-21T10:30:00Z"),
        )
        assertThat(CalendarImportPlanner.uidMarkerFor(nextWeek))
            .isNotEqualTo(CalendarImportPlanner.uidMarkerFor(e))
    }

    // -------------------------------------------------------------------------
    // Smart target classification
    // -------------------------------------------------------------------------

    @Test
    fun suggestTarget_classifiesPastTimedUpcomingExamAndFallbackEventsAccurately() {
        // Past timed 90m -> STUDY_SESSION
        assertThat(
            CalendarImportPlanner.suggestTarget(
                event(startIso = "2026-05-14T09:00:00Z", endIso = "2026-05-14T10:30:00Z"),
                nowMs,
            ),
        ).isEqualTo(CalendarImportTarget.STUDY_SESSION)

        // Past timed > 16h -> TODO fallback
        assertThat(
            CalendarImportPlanner.suggestTarget(
                event(startIso = "2026-05-13T00:00:00Z", endIso = "2026-05-13T18:00:00Z"),
                nowMs,
            ),
        ).isEqualTo(CalendarImportTarget.TODO)

        // Past timed < 1m -> TODO fallback
        assertThat(
            CalendarImportPlanner.suggestTarget(
                event(startIso = "2026-05-14T09:00:00Z", endIso = "2026-05-14T09:00:30Z"),
                nowMs,
            ),
        ).isEqualTo(CalendarImportTarget.TODO)

        // Past all-day -> TODO fallback
        assertThat(
            CalendarImportPlanner.suggestTarget(
                event(startIso = "2026-05-10T00:00:00Z", endIso = "2026-05-11T00:00:00Z", isAllDay = true),
                nowMs,
            ),
        ).isEqualTo(CalendarImportTarget.TODO)

        // Upcoming milestone / exam keywords (English + Vietnamese) -> D_DAY_GOAL
        val milestoneTitles = listOf(
            "Calculus Final Exam",
            "Physics Midterm",
            "Unit 3 Quiz",
            "IELTS Speaking Test",
            "TOEFL iBT",
            "SAT Morning",
            "JLPT N2",
            "Thesis Defense",
            "Project Deadline",
            "Thi cuối kỳ Giải tích",
            "Kiểm tra 15 phút",
            "Hạn nộp đồ án",
        )
        for (title in milestoneTitles) {
            val upcoming = event(
                title = title,
                startIso = "2026-05-20T09:00:00Z",
                endIso = "2026-05-20T11:00:00Z",
            )
            assertThat(CalendarImportPlanner.suggestTarget(upcoming, nowMs))
                .isEqualTo(CalendarImportTarget.D_DAY_GOAL)
        }

        // Ongoing all-day today matching keyword -> D_DAY_GOAL (endUtcMs > nowMs)
        val todayExamAllDay = event(
            title = "Final Exam",
            startIso = "2026-05-15T00:00:00Z",
            endIso = "2026-05-16T00:00:00Z",
            isAllDay = true,
        )
        assertThat(CalendarImportPlanner.suggestTarget(todayExamAllDay, nowMs))
            .isEqualTo(CalendarImportTarget.D_DAY_GOAL)

        // Non-milestone upcoming events (including words containing substrings "thi", "sat", "test") -> TODO
        val regularUpcomingTitles = listOf(
            "This week study review",
            "Ethics reading chapter 4",
            "Saturday group lecture",
            "Latest paper summary",
            "Algorithms Office Hours",
        )
        for (title in regularUpcomingTitles) {
            val upcoming = event(
                title = title,
                startIso = "2026-05-20T14:00:00Z",
                endIso = "2026-05-20T15:00:00Z",
            )
            assertThat(CalendarImportPlanner.suggestTarget(upcoming, nowMs))
                .isEqualTo(CalendarImportTarget.TODO)
        }
    }

    // -------------------------------------------------------------------------
    // Subject matching
    // -------------------------------------------------------------------------

    @Test
    fun matchSubjectId_prefersLongestTitleMatchThenCalendarNameThenDefault() {
        val subjects = listOf(
            subject(id = "s_math", name = "Math", sortOrder = 0),
            subject(id = "s_math_analysis", name = "Math Analysis", sortOrder = 1),
            subject(id = "s_physics", name = "Physics", sortOrder = 2),
            subject(id = "s_archived", name = "Chemistry", isArchived = true, sortOrder = 3),
            subject(id = "s_deleted", name = "Biology", deletedAtMs = 999L, sortOrder = 4),
        )

        // Longest subject name match in title wins ("Math Analysis" > "Math")
        assertThat(
            CalendarImportPlanner.matchSubjectId(
                event(title = "MATH ANALYSIS problem set"),
                subjects,
                defaultSubjectId = "s_physics",
            ),
        ).isEqualTo("s_math_analysis")

        // Calendar name fallback when title has no subject keyword
        assertThat(
            CalendarImportPlanner.matchSubjectId(
                event(title = "Lab Report Review", calendarName = "Physics 101"),
                subjects,
                defaultSubjectId = "s_math",
            ),
        ).isEqualTo("s_physics")

        // Archived / deleted subjects ignored -> falls back to valid defaultSubjectId
        assertThat(
            CalendarImportPlanner.matchSubjectId(
                event(title = "Chemistry & Biology notes"),
                subjects,
                defaultSubjectId = "s_physics",
            ),
        ).isEqualTo("s_physics")

        // Invalid default falls back to first active subject
        assertThat(
            CalendarImportPlanner.matchSubjectId(
                event(title = "General Reading"),
                subjects,
                defaultSubjectId = "s_archived",
            ),
        ).isEqualTo("s_math")

        // Empty active subject list returns null
        assertThat(
            CalendarImportPlanner.matchSubjectId(
                event(title = "Anything"),
                listOf(subject(id = "a", name = "A", isArchived = true)),
                defaultSubjectId = "a",
            ),
        ).isNull()
    }

    // -------------------------------------------------------------------------
    // Deduplication & selection defaults
    // -------------------------------------------------------------------------

    @Test
    fun buildCandidates_detectsSessionTodoAndDDayDuplicatesAndSetsDefaults() {
        val subjects = listOf(subject(id = "s_math", name = "Math"))

        val dupByTimeEvent = event(
            uid = "past-time-dup",
            title = "Math Drill",
            startIso = "2026-05-14T09:00:00Z",
            endIso = "2026-05-14T10:00:00Z",
        )
        val dupByMarkerEvent = event(
            uid = "past-marker-dup",
            title = "Math Edited Later",
            startIso = "2026-05-13T14:00:00Z",
            endIso = "2026-05-13T15:00:00Z",
        )
        val freshPastSessionEvent = event(
            uid = "past-fresh",
            title = "Math Fresh Block",
            startIso = "2026-05-12T08:00:00Z",
            endIso = "2026-05-12T09:00:00Z",
        )
        val pastAllDayHoliday = event(
            uid = "past-holiday",
            title = "Public Holiday",
            startIso = "2026-05-01T00:00:00Z",
            endIso = "2026-05-02T00:00:00Z",
            isAllDay = true,
        )
        val dupTodoEvent = event(
            uid = "todo-dup",
            title = "  Read Chapter 7  ",
            startIso = "2026-05-18T10:00:00Z",
            endIso = "2026-05-18T11:00:00Z",
        )
        val dupDDayEvent = event(
            uid = "dday-dup",
            title = "Math Final Exam",
            startIso = "2026-05-25T00:00:00Z",
            endIso = "2026-05-26T00:00:00Z",
            isAllDay = true,
        )
        val freshUpcomingDDay = event(
            uid = "dday-fresh",
            title = "IELTS Listening Test",
            startIso = "2026-05-28T09:00:00Z",
            endIso = "2026-05-28T11:00:00Z",
        )

        val existingSessions = listOf(
            // Within ±2 min tolerance (shifted +90s on start, -60s on end)
            StudySession(
                id = "sess-1",
                subjectId = "s_math",
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = dupByTimeEvent.startUtcMs + 90_000L,
                endUtcMs = dupByTimeEvent.endUtcMs - 60_000L,
                activeDurationMs = 3_450_000L,
                longestUninterruptedMs = 3_450_000L,
                studyDayKey = StudyDayKey(20260514),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
            // User shifted start/end by +15 min after import, but note keeps [gcal:<hash>]
            StudySession(
                id = "sess-2",
                subjectId = "s_math",
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = dupByMarkerEvent.startUtcMs + 15 * 60_000L,
                endUtcMs = dupByMarkerEvent.endUtcMs + 15 * 60_000L,
                activeDurationMs = 3_600_000L,
                longestUninterruptedMs = 3_600_000L,
                studyDayKey = StudyDayKey(20260513),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                note = CalendarImportPlanner.formatImportedSessionNote(dupByMarkerEvent),
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
            // Soft-deleted session at freshPastSessionEvent's exact time must NOT trigger duplicate
            StudySession(
                id = "sess-deleted",
                subjectId = "s_math",
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = freshPastSessionEvent.startUtcMs,
                endUtcMs = freshPastSessionEvent.endUtcMs,
                activeDurationMs = 3_600_000L,
                longestUninterruptedMs = 3_600_000L,
                studyDayKey = StudyDayKey(20260512),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                createdAtMs = 1L,
                updatedAtMs = 1L,
                deletedAtMs = 5_000L,
            ),
        )

        val existingTodos = listOf(
            Todo(
                id = "todo-1",
                title = "read chapter 7",
                targetDayKey = StudyDayKey(20260518),
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            ),
        )

        val existingDDays = listOf(
            DDayGoal(
                id = "dday-1",
                title = "math final exam",
                targetDayKey = StudyDayKey(20260525),
                startDayKey = StudyDayKey(20260501),
                createdAtUtcMs = 1L,
                updatedAtUtcMs = 1L,
            ),
        )

        val candidates = CalendarImportPlanner.buildCandidates(
            events = listOf(
                dupByTimeEvent,
                dupByMarkerEvent,
                freshPastSessionEvent,
                pastAllDayHoliday,
                dupTodoEvent,
                dupDDayEvent,
                freshUpcomingDDay,
            ),
            subjects = subjects,
            existingSessions = existingSessions,
            existingTodos = existingTodos,
            existingDDays = existingDDays,
            nowUtcMs = nowMs,
            dayResetMinutes = 240, // 04:00 AM reset: all-day D-Day on May 25 must still stay 20260525!
            zoneId = utc,
        )

        val byUid = candidates.associateBy { it.event.uid }

        // Unique keys across all candidates
        assertThat(candidates.map { it.key }.toSet()).hasSize(candidates.size)

        // Session duplicates
        assertThat(byUid.getValue("past-time-dup").isDuplicate).isTrue()
        assertThat(byUid.getValue("past-time-dup").isSelected).isFalse()
        assertThat(byUid.getValue("past-time-dup").duplicateReason).isNotNull()

        assertThat(byUid.getValue("past-marker-dup").isDuplicate).isTrue()
        assertThat(byUid.getValue("past-marker-dup").isSelected).isFalse()

        // Fresh past session (only soft-deleted match exists)
        assertThat(byUid.getValue("past-fresh").isDuplicate).isFalse()
        assertThat(byUid.getValue("past-fresh").isSelected).isTrue()
        assertThat(byUid.getValue("past-fresh").target).isEqualTo(CalendarImportTarget.STUDY_SESSION)

        // Past all-day holiday -> TODO, not duplicate, unselected by default!
        val holiday = byUid.getValue("past-holiday")
        assertThat(holiday.target).isEqualTo(CalendarImportTarget.TODO)
        assertThat(holiday.isDuplicate).isFalse()
        assertThat(holiday.isSelected).isFalse()

        // Todo duplicate
        val todoDup = byUid.getValue("todo-dup")
        assertThat(todoDup.target).isEqualTo(CalendarImportTarget.TODO)
        assertThat(todoDup.isDuplicate).isTrue()
        assertThat(todoDup.isSelected).isFalse()

        // D-Day duplicate (verified even with dayResetMinutes = 240!)
        val ddayDup = byUid.getValue("dday-dup")
        assertThat(ddayDup.target).isEqualTo(CalendarImportTarget.D_DAY_GOAL)
        assertThat(ddayDup.isDuplicate).isTrue()
        assertThat(ddayDup.isSelected).isFalse()

        // Fresh upcoming D-Day
        val ddayFresh = byUid.getValue("dday-fresh")
        assertThat(ddayFresh.target).isEqualTo(CalendarImportTarget.D_DAY_GOAL)
        assertThat(ddayFresh.isDuplicate).isFalse()
        assertThat(ddayFresh.isSelected).isTrue()
    }
}
