package com.nibanus.studytracker.core.database.mapper

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.dao.DDayGoalWithSubjects
import com.nibanus.studytracker.core.database.dao.StudySessionWithPausesAndTags
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class RecurringTodoAndPlannerMappersTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun ms(year: Int, month: Int, day: Int, hour: Int, min: Int): Long =
        ZonedDateTime.of(year, month, day, hour, min, 0, 0, utc).toInstant().toEpochMilli()

    @Test
    fun recurringTodoCompletion_completesTodayWithoutBreakingTomorrow() {
        val today = StudyDayKey(20261226) // Saturday
        val tomorrow = StudyDayKey(20261227) // Sunday
        val yesterday = StudyDayKey(20261225) // Friday

        val recurring = Todo(
            id = "todo-anki",
            subjectId = "subj-bio",
            title = "Daily Anki cards",
            targetDayKey = today,
            isCompleted = false,
            completedAtUtcMs = null,
            recurrenceMask = RecurrenceMask.EVERY_DAY,
            sortOrder = 0,
            createdAtUtcMs = ms(2026, 12, 26, 8, 0),
            updatedAtUtcMs = ms(2026, 12, 26, 8, 0),
        )

        // Respects start anchor targetDayKey (not shown before creation date)
        assertThat(recurring.isScheduledForDay(yesterday)).isFalse()
        assertThat(recurring.isScheduledForDay(today)).isTrue()
        assertThat(recurring.isScheduledForDay(tomorrow)).isTrue()

        // Complete for today at 14:30 UTC
        val completedAt = Todo.resolveCompletedAtUtcMsForDay(
            isCompleted = true,
            forDayKey = today,
            nowUtcMs = ms(2026, 12, 26, 14, 30),
            zoneId = utc,
            dayResetMinutes = 0,
        )
        val completedRow = recurring.copy(isCompleted = true, completedAtUtcMs = completedAt)

        // Today projects as completed
        val projectedToday = completedRow.projectedForDay(today, utc, dayResetMinutes = 0)
        assertThat(projectedToday.isCompleted).isTrue()
        assertThat(projectedToday.completedAtUtcMs).isEqualTo(completedAt)

        // Tomorrow automatically projects as unchecked — zero row cloning!
        val projectedTomorrow = completedRow.projectedForDay(tomorrow, utc, dayResetMinutes = 0)
        assertThat(projectedTomorrow.isCompleted).isFalse()
        assertThat(projectedTomorrow.completedAtUtcMs).isNull()
    }

    @Test
    fun recurringTodoCompletion_clampsTimestampWhenCheckedOffOnViewedDayAndRespects0400Reset() {
        // With 04:00 reset, 2026-12-27 02:30 UTC belongs to logical day 20261226!
        val dec26 = StudyDayKey(20261226)
        val dec27 = StudyDayKey(20261227)
        val lateNightUtcMs = ms(2026, 12, 27, 2, 30)

        val completedAt = Todo.resolveCompletedAtUtcMsForDay(
            isCompleted = true,
            forDayKey = dec26,
            nowUtcMs = lateNightUtcMs,
            zoneId = utc,
            dayResetMinutes = 240,
        )
        assertThat(completedAt).isEqualTo(lateNightUtcMs)

        val todo = Todo(
            id = "todo-night",
            title = "Practice essays",
            isCompleted = true,
            completedAtUtcMs = completedAt,
            recurrenceMask = RecurrenceMask.EVERY_DAY,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 2_000L,
        )
        assertThat(todo.isCompletedForDay(dec26, utc, dayResetMinutes = 240)).isTrue()
        assertThat(todo.isCompletedForDay(dec27, utc, dayResetMinutes = 240)).isFalse()

        // Checking off while browsing a future day clamps into that day's window so it still resolves cleanly
        val futureCompletedAt = Todo.resolveCompletedAtUtcMsForDay(
            isCompleted = true,
            forDayKey = dec27,
            nowUtcMs = lateNightUtcMs,
            zoneId = utc,
            dayResetMinutes = 240,
        )
        val futureTodo = todo.copy(completedAtUtcMs = futureCompletedAt)
        assertThat(futureTodo.isCompletedForDay(dec27, utc, dayResetMinutes = 240)).isTrue()
        assertThat(futureTodo.isCompletedForDay(dec26, utc, dayResetMinutes = 240)).isFalse()
    }

    @Test
    fun oneOffTodo_staysCompletedRegardlessOfDayKey() {
        val dec25 = StudyDayKey(20261225)
        val dec26 = StudyDayKey(20261226)
        val oneOff = Todo(
            id = "todo-once",
            title = "Finish chapter 4",
            targetDayKey = dec25,
            isCompleted = true,
            completedAtUtcMs = ms(2026, 12, 25, 18, 0),
            recurrenceMask = RecurrenceMask.NONE,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 2_000L,
        )

        assertThat(oneOff.isScheduledForDay(dec25)).isTrue()
        assertThat(oneOff.isScheduledForDay(dec26)).isFalse()
        assertThat(oneOff.projectedForDay(dec25, utc).isCompleted).isTrue()
        assertThat(oneOff.projectedForDay(dec26, utc).isCompleted).isTrue()
    }

    @Test
    fun plannerEntities_roundTripCleanlyThroughDatabaseMappers() {
        val todo = Todo(
            id = "t-1",
            subjectId = "s-1",
            subTopicId = "st-1",
            title = "Solve past paper",
            targetDayKey = StudyDayKey(20261226),
            isCompleted = false,
            completedAtUtcMs = null,
            recurrenceMask = RecurrenceMask.WEEKDAYS,
            sortOrder = 2,
            createdAtUtcMs = 10_000L,
            updatedAtUtcMs = 20_000L,
            notes = "Timed 90m",
            priority = 2,
            estimatedMin = 90,
        )
        assertThat(todo.toEntity().toModel()).isEqualTo(todo)

        val goal = DDayGoal(
            id = "g-1",
            title = "Finals",
            targetDayKey = StudyDayKey(20270515),
            startDayKey = StudyDayKey(20261226),
            targetTotalHours = 250.5,
            linkedSubjectIds = setOf("s-1", "s-2"),
            isPinned = true,
            isCompleted = false,
            plannedRestWeekdaysMask = RecurrenceMask.SUNDAY,
            paceWindowDays = 14,
            createdAtUtcMs = 10_000L,
            updatedAtUtcMs = 20_000L,
            colorHex = "#4FD1A5",
            sortOrder = 1,
        )
        val joined = DDayGoalWithSubjects(goal = goal.toEntity(), subjectIds = listOf("s-1", "s-2"))
        assertThat(joined.toModel()).isEqualTo(goal)

        val restDay = RestDay(
            studyDayKey = StudyDayKey(20261227),
            note = "Recovery Sunday",
            createdAtUtcMs = 30_000L,
        )
        assertThat(restDay.toEntity().toModel()).isEqualTo(restDay)

        // SessionWithDetails sorts pauses chronologically and deduplicates tagIds
        val sessEntity = StudySessionEntity(
            id = "sess-1",
            subjectId = "s-1",
            timerMode = TimerMode.STOPWATCH.name,
            startUtcMs = 1_000L,
            endUtcMs = 10_000L,
            activeDurationMs = 7_000L,
            pausedDurationMs = 2_000L,
            pauseCount = 2,
            longestUninterruptedMs = 4_000L,
            studyDayKey = 20261226,
            timezoneId = "UTC",
            utcOffsetMin = 0,
            dayResetMinutes = 0,
            createdAtMs = 1_000L,
            updatedAtMs = 10_000L,
        )
        val relation = StudySessionWithPausesAndTags(
            session = sessEntity,
            pauses = listOf(
                SessionPauseEntity("p2", "sess-1", 6_000L, 7_000L, 1_000L),
                SessionPauseEntity("p1", "sess-1", 2_000L, 3_000L, 1_000L),
            ),
            tagIds = listOf("tag-b", "tag-a", "tag-b"),
        )
        val details = relation.toModel()
        assertThat(details.pauses.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(details.tagIds).containsExactly("tag-b", "tag-a").inOrder()
    }
}
