package com.nibanus.studytracker.feature.timeline

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.export.ExportStats
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.export.RestoreResult
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.CustomSound
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailyDurationBucket
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import java.io.InputStream
import java.io.OutputStream
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val utcZone = ZoneId.of("UTC")

    private val dec26TenAmUtcMs = LocalDate.of(2026, 12, 26)
        .atTime(10, 0)
        .atZone(utcZone)
        .toInstant()
        .toEpochMilli()

    private val dec26Key = StudyDayKey(20261226)
    private val dec25Key = StudyDayKey(20261225)
    private val dec27Key = StudyDayKey(20261227)

    private val mathSubject = Subject(
        id = UuidV7.generate(),
        name = "Mathematics",
        colorSlotIndex = 0,
        colorHex = "#6BA3FF",
        sortOrder = 0,
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )

    private val chemistrySubject = Subject(
        id = UuidV7.generate(),
        name = "Organic Chemistry",
        colorSlotIndex = 1,
        colorHex = "#4FD1A5",
        sortOrder = 1,
        createdAtMs = 2_000L,
        updatedAtMs = 2_000L,
    )

    private val subTopicCalc = SubTopic(
        id = UuidV7.generate(),
        subjectId = mathSubject.id,
        name = "Eigenvalues",
        sortOrder = 0,
        createdAtMs = 3_000L,
        updatedAtMs = 3_000L,
    )

    private val tagDeep = Tag(
        id = UuidV7.generate(),
        name = "ExamPrep",
        sortOrder = 0,
        createdAtMs = 4_000L,
        updatedAtMs = 4_000L,
    )

    private data class Fixture(
        val clock: FakeTimelineClock,
        val repo: FakeTimelineRepository,
        val viewModel: TimelineViewModel,
    )

    private fun TestScope.createFixture(
        wallUtcMs: Long = dec26TenAmUtcMs,
        preferences: UserPreferences = UserPreferences(),
    ): Fixture {
        val clock = FakeTimelineClock(
            scheduler = testScheduler,
            initialWallUtcMs = wallUtcMs,
            zoneId = utcZone,
        )
        val repo = FakeTimelineRepository(
            initialPreferences = preferences,
            initialSubjects = listOf(mathSubject, chemistrySubject),
            initialSubTopics = listOf(subTopicCalc),
            initialTags = listOf(tagDeep),
        )
        val viewModel = TimelineViewModel(
            repository = repo,
            clock = clock,
            computationDispatcher = testDispatcher,
        )
        return Fixture(clock, repo, viewModel)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_computesTimelineLayoutTenMinuteGridAndRestDay() = runTest(testDispatcher) {
        val f = createFixture()
        // Seed a 08:00..09:00 session with a 5-minute pause (08:25..08:30)
        val startMs = dec26Key.dayStartUtcMs(utcZone, 0) + 8 * 3_600_000L
        val pauseStartMs = startMs + 25 * 60_000L
        val pauseEndMs = startMs + 30 * 60_000L
        val endMs = startMs + 60 * 60_000L
        val sessionId = UuidV7.generate()

        f.repo.seedSession(
            SessionWithDetails(
                session = StudySession(
                    id = sessionId,
                    subjectId = mathSubject.id,
                    subTopicId = subTopicCalc.id,
                    timerMode = TimerMode.STOPWATCH,
                    startUtcMs = startMs,
                    endUtcMs = endMs,
                    activeDurationMs = 55 * 60_000L,
                    pausedDurationMs = 5 * 60_000L,
                    pauseCount = 1,
                    longestUninterruptedMs = 30 * 60_000L,
                    studyDayKey = dec26Key,
                    timezoneId = utcZone.id,
                    utcOffsetMin = 0,
                    createdAtMs = endMs,
                    updatedAtMs = endMs,
                ),
                pauses = listOf(
                    SessionPause(
                        id = UuidV7.generate(),
                        sessionId = sessionId,
                        pauseStartUtcMs = pauseStartMs,
                        pauseEndUtcMs = pauseEndMs,
                        durationMs = 5 * 60_000L,
                        reason = PauseReason.USER_MANUAL,
                    ),
                ),
                tagIds = listOf(tagDeep.id),
            ),
        )
        f.repo.seedRestDay(RestDay(studyDayKey = dec26Key, note = "Recovery", createdAtUtcMs = dec26TenAmUtcMs))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            assertThat(state.todayKey).isEqualTo(dec26Key)
            assertThat(state.selectedDayKey).isEqualTo(dec26Key)
            assertThat(state.isViewingToday).isTrue()
            assertThat(state.canNavigateNext).isFalse()
            assertThat(state.isRestDay).isTrue()
            assertThat(state.totalActiveMs).isEqualTo(55 * 60_000L)
            assertThat(state.sessionCount).isEqualTo(1)

            // Continuous layout contains block + pause cutout
            assertThat(state.dayLayout.blocks).hasSize(1)
            assertThat(state.dayLayout.blocks.first().pauseCutouts).hasSize(1)

            // 24x6 10-minute grid reflects active segments (08:20..08:30 has 0.5 fraction before pause)
            assertThat(state.tenMinuteGrid.rows).hasSize(24)
            val cell0820 = state.tenMinuteGrid.cellAt(logicalHourIndex = 8, slotIndex = 2)
            assertThat(cell0820.isOccupied).isTrue()
            assertThat(cell0820.totalFraction).isWithin(0.01f).of(0.5f)

            // Enriched metadata
            val row = state.sessions.single()
            assertThat(row.subjectName).isEqualTo("Mathematics")
            assertThat(row.subTopicName).isEqualTo("Eigenvalues")
            assertThat(row.tagNames).containsExactly("ExamPrep")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun dayNavigation_prevNextTodayAndFutureClamp() = runTest(testDispatcher) {
        val f = createFixture()
        val dec25Start = dec25Key.dayStartUtcMs(utcZone, 0) + 9 * 3_600_000L
        f.repo.seedSession(
            SessionWithDetails(
                session = StudySession(
                    id = UuidV7.generate(),
                    subjectId = chemistrySubject.id,
                    timerMode = TimerMode.POMODORO,
                    startUtcMs = dec25Start,
                    endUtcMs = dec25Start + 25 * 60_000L,
                    activeDurationMs = 25 * 60_000L,
                    longestUninterruptedMs = 25 * 60_000L,
                    studyDayKey = dec25Key,
                    timezoneId = utcZone.id,
                    utcOffsetMin = 0,
                    createdAtMs = dec25Start,
                    updatedAtMs = dec25Start,
                ),
            ),
        )

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()
            assertThat(state.selectedDayKey).isEqualTo(dec26Key)
            assertThat(state.sessionCount).isEqualTo(0)

            // Attempt nextDay() on today -> blocked (never enters future)
            f.viewModel.nextDay()
            runCurrent()
            expectNoEvents()

            // Attempt selectDay(future) -> clamped to today
            f.viewModel.selectDay(dec27Key)
            runCurrent()
            expectNoEvents()

            // previousDay() -> steps to Dec 25 and reactively loads Dec 25 sessions via flatMapLatest
            f.viewModel.previousDay()
            val dec25State = awaitItem()
            assertThat(dec25State.selectedDayKey).isEqualTo(dec25Key)
            assertThat(dec25State.isViewingToday).isFalse()
            assertThat(dec25State.canNavigateNext).isTrue()
            assertThat(dec25State.sessionCount).isEqualTo(1)
            assertThat(dec25State.sessions.single().subjectName).isEqualTo("Organic Chemistry")

            // Step back one more day (Dec 24) then jumpToToday()
            f.viewModel.previousDay()
            val dec24State = awaitItem()
            assertThat(dec24State.selectedDayKey).isEqualTo(StudyDayKey(20261224))

            f.viewModel.jumpToToday()
            val backToday = awaitItem()
            assertThat(backToday.selectedDayKey).isEqualTo(dec26Key)
            assertThat(backToday.isViewingToday).isTrue()

            // Step back to Dec 25 then nextDay() snaps cleanly back to today
            f.viewModel.previousDay()
            awaitItem()
            f.viewModel.nextDay()
            val nextToday = awaitItem()
            assertThat(nextToday.selectedDayKey).isEqualTo(dec26Key)
            assertThat(nextToday.canNavigateNext).isFalse()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun midnightRollover_advancesTodayAndSelectedDayWhenFollowingToday() = runTest(testDispatcher) {
        val beforeMidnightMs = LocalDate.of(2026, 12, 26)
            .atTime(23, 59, 40)
            .atZone(utcZone)
            .toInstant()
            .toEpochMilli()
        val f = createFixture(wallUtcMs = beforeMidnightMs)

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()
            assertThat(state.todayKey).isEqualTo(dec26Key)
            assertThat(state.selectedDayKey).isEqualTo(dec26Key)

            advanceTimeBy(25_000L)
            runCurrent()

            val rolled = awaitItem()
            assertThat(rolled.todayKey).isEqualTo(dec27Key)
            assertThat(rolled.selectedDayKey).isEqualTo(dec27Key)
            assertThat(rolled.isViewingToday).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun viewModeToggle_switchesBetweenContinuousAndTenMinuteGrid() = runTest(testDispatcher) {
        val f = createFixture()

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()
            assertThat(state.viewMode).isEqualTo(TimelineViewMode.CONTINUOUS)

            f.viewModel.setViewMode(TimelineViewMode.TEN_MINUTE_GRID)
            assertThat(awaitItem().viewMode).isEqualTo(TimelineViewMode.TEN_MINUTE_GRID)

            f.viewModel.toggleViewMode()
            assertThat(awaitItem().viewMode).isEqualTo(TimelineViewMode.CONTINUOUS)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun addManualSession_validatesInputAndDelegatesToRepository() = runTest(testDispatcher) {
        val f = createFixture()
        val startMs = dec26Key.dayStartUtcMs(utcZone, 0) + 14 * 3_600_000L
        val endMs = startMs + 45 * 60_000L

        f.viewModel.events.test {
            // Invalid: blank subject
            val blankResult = f.viewModel.addManualSession(
                subjectId = "   ",
                startUtcMs = startMs,
                endUtcMs = endMs,
            )
            assertThat(blankResult).isFalse()
            assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.ActionErrorEvent::class.java)
            assertThat(f.repo.addManualCalls).isEmpty()

            // Invalid: end <= start
            val badRangeResult = f.viewModel.addManualSession(
                subjectId = mathSubject.id,
                startUtcMs = endMs,
                endUtcMs = startMs,
            )
            assertThat(badRangeResult).isFalse()
            assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.ActionErrorEvent::class.java)
            assertThat(f.repo.addManualCalls).isEmpty()

            // Valid manual session
            val okResult = f.viewModel.addManualSession(
                subjectId = mathSubject.id,
                subTopicId = subTopicCalc.id,
                tagIds = listOf(tagDeep.id),
                startUtcMs = startMs,
                endUtcMs = endMs,
                note = "  Problem set 4  ",
            )
            runCurrent()
            assertThat(okResult).isTrue()
            assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.SessionSavedEvent::class.java)
            assertThat(f.repo.addManualCalls).hasSize(1)

            val call = f.repo.addManualCalls.single()
            assertThat(call.subjectId).isEqualTo(mathSubject.id)
            assertThat(call.subTopicId).isEqualTo(subTopicCalc.id)
            assertThat(call.tagIds).containsExactly(tagDeep.id)
            assertThat(call.startUtcMs).isEqualTo(startMs)
            assertThat(call.endUtcMs).isEqualTo(endMs)
            assertThat(call.note).isEqualTo("Problem set 4")
            assertThat(call.zoneId).isEqualTo(utcZone)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun editSession_validatesRangeAndDelegatesToRepository() = runTest(testDispatcher) {
        val f = createFixture()
        val sessionId = UuidV7.generate()
        val startMs = dec26Key.dayStartUtcMs(utcZone, 0) + 10 * 3_600_000L
        val endMs = startMs + 60 * 60_000L

        f.viewModel.events.test {
            val invalid = f.viewModel.editSession(
                sessionId = sessionId,
                subjectId = mathSubject.id,
                startUtcMs = endMs,
                endUtcMs = startMs,
            )
            assertThat(invalid).isFalse()
            assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.ActionErrorEvent::class.java)
            assertThat(f.repo.editCalls).isEmpty()

            val valid = f.viewModel.editSession(
                sessionId = sessionId,
                subjectId = chemistrySubject.id,
                subTopicId = null,
                tagIds = listOf(tagDeep.id),
                startUtcMs = startMs,
                endUtcMs = endMs,
                note = "Trimmed session",
            )
            runCurrent()
            assertThat(valid).isTrue()
            assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.SessionSavedEvent::class.java)

            val call = f.repo.editCalls.single()
            assertThat(call.sessionId).isEqualTo(sessionId)
            assertThat(call.newSubjectId).isEqualTo(chemistrySubject.id)
            assertThat(call.newTagIds).containsExactly(tagDeep.id)
            assertThat(call.newStartUtcMs).isEqualTo(startMs)
            assertThat(call.newEndUtcMs).isEqualTo(endMs)
            assertThat(call.newNote).isEqualTo("Trimmed session")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun splitSession_validatesSplitBoundsAndDelegatesToRepository() = runTest(testDispatcher) {
        val f = createFixture()
        val sessionId = UuidV7.generate()
        val startMs = dec26Key.dayStartUtcMs(utcZone, 0) + 11 * 3_600_000L
        val endMs = startMs + 60 * 60_000L
        val splitMs = startMs + 25 * 60_000L

        f.repo.seedSession(
            SessionWithDetails(
                session = StudySession(
                    id = sessionId,
                    subjectId = mathSubject.id,
                    timerMode = TimerMode.STOPWATCH,
                    startUtcMs = startMs,
                    endUtcMs = endMs,
                    activeDurationMs = 60 * 60_000L,
                    longestUninterruptedMs = 60 * 60_000L,
                    studyDayKey = dec26Key,
                    timezoneId = utcZone.id,
                    utcOffsetMin = 0,
                    createdAtMs = endMs,
                    updatedAtMs = endMs,
                ),
            ),
        )

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded || state.sessions.isEmpty()) state = awaitItem()

            f.viewModel.events.test {
                // Out-of-bounds split rejected immediately
                val rejected = f.viewModel.splitSession(
                    sessionId = sessionId,
                    splitUtcMs = startMs,
                    secondHalfSubjectId = chemistrySubject.id,
                )
                assertThat(rejected).isFalse()
                assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.ActionErrorEvent::class.java)
                assertThat(f.repo.splitCalls).isEmpty()

                // Valid split delegates with optional secondHalfSubjectId
                val ok = f.viewModel.splitSession(
                    sessionId = sessionId,
                    splitUtcMs = splitMs,
                    secondHalfSubjectId = chemistrySubject.id,
                )
                runCurrent()
                assertThat(ok).isTrue()
                assertThat(awaitItem()).isInstanceOf(TimelineUiEvent.SessionSavedEvent::class.java)

                val call = f.repo.splitCalls.single()
                assertThat(call.sessionId).isEqualTo(sessionId)
                assertThat(call.splitUtcMs).isEqualTo(splitMs)
                assertThat(call.secondHalfSubjectId).isEqualTo(chemistrySubject.id)
                assertThat(call.zoneId).isEqualTo(utcZone)

                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deleteSession_emitsUndoEventAndUndoRestoresDeletedSession() = runTest(testDispatcher) {
        val f = createFixture()
        val sessionId = UuidV7.generate()
        val startMs = dec26Key.dayStartUtcMs(utcZone, 0) + 9 * 3_600_000L
        val endMs = startMs + 30 * 60_000L

        f.repo.seedSession(
            SessionWithDetails(
                session = StudySession(
                    id = sessionId,
                    subjectId = chemistrySubject.id,
                    timerMode = TimerMode.STOPWATCH,
                    startUtcMs = startMs,
                    endUtcMs = endMs,
                    activeDurationMs = 30 * 60_000L,
                    longestUninterruptedMs = 30 * 60_000L,
                    studyDayKey = dec26Key,
                    timezoneId = utcZone.id,
                    utcOffsetMin = 0,
                    createdAtMs = endMs,
                    updatedAtMs = endMs,
                ),
            ),
        )

        f.viewModel.uiState.test {
            val stateTurbine = this
            var state = stateTurbine.awaitItem()
            while (!state.isLoaded || state.sessions.isEmpty()) state = stateTurbine.awaitItem()
            assertThat(state.sessionCount).isEqualTo(1)

            f.viewModel.events.test {
                f.viewModel.deleteSession(sessionId)
                runCurrent()

                val undoEvent = awaitItem() as TimelineUiEvent.UndoDeleteEvent
                assertThat(undoEvent.sessionId).isEqualTo(sessionId)
                assertThat(undoEvent.subjectName).isEqualTo("Organic Chemistry")
                assertThat(f.repo.deletedIds).containsExactly(sessionId)

                val afterDeleteState = stateTurbine.awaitItem()
                assertThat(afterDeleteState.sessionCount).isEqualTo(0)

                // Trigger Undo -> calls restoreDeletedSession and brings session back!
                f.viewModel.undoDeleteSession(undoEvent.sessionId)
                runCurrent()

                val restoredEvent = awaitItem() as TimelineUiEvent.SessionRestoredEvent
                assertThat(restoredEvent.subjectName).isEqualTo("Organic Chemistry")
                assertThat(f.repo.restoredIds).containsExactly(sessionId)

                val afterRestoreState = stateTurbine.awaitItem()
                assertThat(afterRestoreState.sessionCount).isEqualTo(1)
                assertThat(afterRestoreState.sessions.single().session.id).isEqualTo(sessionId)

                cancelAndIgnoreRemainingEvents()
            }

            stateTurbine.cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun customDayResetMinutes_anchorsTenMinuteGridAndLayout() = runTest(testDispatcher) {
        val f = createFixture(preferences = UserPreferences(dayResetMinutes = 240))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            assertThat(state.dayLayout.dayResetMinutes).isEqualTo(240)
            assertThat(state.tenMinuteGrid.dayResetMinutes).isEqualTo(240)
            assertThat(state.tenMinuteGrid.rows.first().displayHourLabel).isEqualTo("04")
            assertThat(state.tenMinuteGrid.rows.last().displayHourLabel).isEqualTo("03")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun timePickerMapping_preservesExactWallClockAcrossDstSpringForwardFallBackAndReset() {
        val nyZone = ZoneId.of("America/New_York")

        // 1. DST Spring-Forward (2026-03-08: 23h day = 1380 min, 02:00 jumps to 03:00)
        val springDay = StudyDayKey(20260308)
        val springStartUtc = springDay.dayStartUtcMs(nyZone, 0)
        val springEndUtc = springDay.dayEndUtcMs(nyZone, 0)
        val springDurationMin = ((springEndUtc - springStartUtc) / 60_000L).toInt()
        assertThat(springDurationMin).isEqualTo(1_380)

        val springNineAmLogical = mapWallClockToLogicalMinute(
            hour = 9,
            minute = 0,
            selectedDayKey = springDay,
            dayStartUtcMs = springStartUtc,
            dayDurationMinutes = springDurationMin,
            dayResetMinutes = 0,
            zoneId = nyZone,
            isEndField = false,
            startLogicalMin = 0,
        )
        assertThat(springNineAmLogical).isEqualTo(480)
        assertThat(
            formatLogicalBoundaryClock(
                logicalMin = springNineAmLogical,
                selectedDayKey = springDay,
                dayDurationMinutes = springDurationMin,
                dayStartUtcMs = springStartUtc,
                dayResetMinutes = 0,
                zoneId = nyZone,
            ),
        ).isEqualTo("09:00")

        // 2. DST Fall-Back (2026-11-01: 25h day = 1500 min, 01:00..02:00 repeats)
        val fallDay = StudyDayKey(20261101)
        val fallStartUtc = fallDay.dayStartUtcMs(nyZone, 0)
        val fallEndUtc = fallDay.dayEndUtcMs(nyZone, 0)
        val fallDurationMin = ((fallEndUtc - fallStartUtc) / 60_000L).toInt()
        assertThat(fallDurationMin).isEqualTo(1_500)

        val fallNineAmLogical = mapWallClockToLogicalMinute(
            hour = 9,
            minute = 0,
            selectedDayKey = fallDay,
            dayStartUtcMs = fallStartUtc,
            dayDurationMinutes = fallDurationMin,
            dayResetMinutes = 0,
            zoneId = nyZone,
            isEndField = false,
            startLogicalMin = 0,
        )
        assertThat(fallNineAmLogical).isEqualTo(600)
        assertThat(
            formatLogicalBoundaryClock(
                logicalMin = fallNineAmLogical,
                selectedDayKey = fallDay,
                dayDurationMinutes = fallDurationMin,
                dayStartUtcMs = fallStartUtc,
                dayResetMinutes = 0,
                zoneId = nyZone,
            ),
        ).isEqualTo("09:00")

        // 3. DST Spring-Forward eve (2026-03-07) with 04:00 (240m) custom reset -> post-midnight 01:30 & 03:30
        val springEve = StudyDayKey(20260307)
        val eveStartUtc = springEve.dayStartUtcMs(nyZone, 240)
        val eveEndUtc = springEve.dayEndUtcMs(nyZone, 240)
        val eveDurationMin = ((eveEndUtc - eveStartUtc) / 60_000L).toInt()
        assertThat(eveDurationMin).isEqualTo(1_380)

        val eve2330 = mapWallClockToLogicalMinute(
            hour = 23,
            minute = 30,
            selectedDayKey = springEve,
            dayStartUtcMs = eveStartUtc,
            dayDurationMinutes = eveDurationMin,
            dayResetMinutes = 240,
            zoneId = nyZone,
            isEndField = false,
            startLogicalMin = 0,
        )
        assertThat(
            formatLogicalBoundaryClock(
                logicalMin = eve2330,
                selectedDayKey = springEve,
                dayDurationMinutes = eveDurationMin,
                dayStartUtcMs = eveStartUtc,
                dayResetMinutes = 240,
                zoneId = nyZone,
            ),
        ).isEqualTo("23:30")

        val postMidnight0130 = mapWallClockToLogicalMinute(
            hour = 1,
            minute = 30,
            selectedDayKey = springEve,
            dayStartUtcMs = eveStartUtc,
            dayDurationMinutes = eveDurationMin,
            dayResetMinutes = 240,
            zoneId = nyZone,
            isEndField = false,
            startLogicalMin = 0,
        )
        assertThat(
            formatLogicalBoundaryClock(
                logicalMin = postMidnight0130,
                selectedDayKey = springEve,
                dayDurationMinutes = eveDurationMin,
                dayStartUtcMs = eveStartUtc,
                dayResetMinutes = 240,
                zoneId = nyZone,
            ),
        ).isEqualTo("01:30 +1")

        val postMidnight0330 = mapWallClockToLogicalMinute(
            hour = 3,
            minute = 30,
            selectedDayKey = springEve,
            dayStartUtcMs = eveStartUtc,
            dayDurationMinutes = eveDurationMin,
            dayResetMinutes = 240,
            zoneId = nyZone,
            isEndField = true,
            startLogicalMin = postMidnight0130,
        )
        assertThat(
            formatLogicalBoundaryClock(
                logicalMin = postMidnight0330,
                selectedDayKey = springEve,
                dayDurationMinutes = eveDurationMin,
                dayStartUtcMs = eveStartUtc,
                dayResetMinutes = 240,
                zoneId = nyZone,
            ),
        ).isEqualTo("03:30 +1")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class FakeTimelineClock(
    private val scheduler: TestCoroutineScheduler,
    private val initialWallUtcMs: Long,
    private val zoneId: ZoneId,
) : MonotonicClock {
    override fun elapsedRealtimeMs(): Long = 100_000L + scheduler.currentTime
    override fun currentWallUtcMs(): Long = initialWallUtcMs + scheduler.currentTime
    override fun systemZoneId(): ZoneId = zoneId
}

private data class AddManualCall(
    val subjectId: String,
    val subTopicId: String?,
    val tagIds: List<String>,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val note: String?,
    val zoneId: ZoneId,
)

private data class EditSessionCall(
    val sessionId: String,
    val newSubjectId: String,
    val newSubTopicId: String?,
    val newTagIds: List<String>,
    val newStartUtcMs: Long,
    val newEndUtcMs: Long,
    val newNote: String?,
    val zoneId: ZoneId,
)

private data class SplitSessionCall(
    val sessionId: String,
    val splitUtcMs: Long,
    val secondHalfSubjectId: String?,
    val zoneId: ZoneId,
)

private class FakeTimelineRepository(
    initialPreferences: UserPreferences,
    initialSubjects: List<Subject>,
    initialSubTopics: List<SubTopic>,
    initialTags: List<Tag>,
) : StudyTrackerRepository {

    private val _preferences = MutableStateFlow(initialPreferences)
    private val _subjects = MutableStateFlow(initialSubjects)
    private val _subTopics = MutableStateFlow(initialSubTopics)
    private val _tags = MutableStateFlow(initialTags)
    private val _sessions = MutableStateFlow<List<SessionWithDetails>>(emptyList())
    private val _segments = MutableStateFlow<List<ActiveSegment>>(emptyList())
    private val _restDays = MutableStateFlow<Map<StudyDayKey, RestDay>>(emptyMap())

    val addManualCalls = mutableListOf<AddManualCall>()
    val editCalls = mutableListOf<EditSessionCall>()
    val splitCalls = mutableListOf<SplitSessionCall>()
    val deletedIds = mutableListOf<String>()
    val restoredIds = mutableListOf<String>()

    override val preferences: Flow<UserPreferences> = _preferences

    fun seedSession(details: SessionWithDetails) {
        _sessions.update { list -> list.filterNot { it.session.id == details.session.id } + details }
    }

    fun seedRestDay(restDay: RestDay) {
        _restDays.update { it + (restDay.studyDayKey to restDay) }
    }

    override fun observeActiveSubjects(): Flow<List<Subject>> =
        _subjects.map { list -> list.filter { !it.isArchived && it.deletedAtMs == null } }

    override fun observeAllSubjects(): Flow<List<Subject>> = _subjects

    override suspend fun upsertSubject(subject: Subject) = Unit
    override suspend fun archiveSubject(subjectId: String, archived: Boolean) = Unit
    override suspend fun reorderSubjects(orderedIds: List<String>) = Unit
    override suspend fun nextSubjectSortOrder(): Int = _subjects.value.size

    override fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>> =
        _subTopics.map { list -> list.filter { it.subjectId == subjectId } }

    override fun observeAllActiveSubTopics(): Flow<List<SubTopic>> = _subTopics
    override suspend fun upsertSubTopic(subTopic: SubTopic) = Unit
    override suspend fun archiveSubTopic(subTopicId: String, archived: Boolean) = Unit

    override fun observeActiveTags(): Flow<List<Tag>> = _tags
    override suspend fun upsertTag(tag: Tag) = Unit
    override suspend fun deleteTag(tagId: String) = Unit
    override fun observeTagsForSession(sessionId: String): Flow<List<Tag>> = MutableStateFlow(emptyList())
    override suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) = Unit

    override fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>> = MutableStateFlow(emptyList())
    override fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>> =
        MutableStateFlow(emptyList())
    override fun observeBacklogTodos(): Flow<List<Todo>> = MutableStateFlow(emptyList())
    override suspend fun getAllActiveTodos(): List<Todo> = emptyList()
    override suspend fun upsertTodo(todo: Todo) = Unit
    override suspend fun setTodoCompleted(todoId: String, completed: Boolean, forDayKey: StudyDayKey) = Unit
    override suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey) = Unit
    override suspend fun dismissTodos(todoIds: List<String>) = Unit
    override suspend fun deleteTodo(todoId: String) = Unit

    override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> = MutableStateFlow(emptyList())
    override fun observePinnedDDayGoal(): Flow<DDayGoal?> = MutableStateFlow(null)
    override suspend fun upsertDDayGoal(goal: DDayGoal) = Unit
    override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) = Unit
    override suspend fun deleteDDayGoal(goalId: String) = Unit

    override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> =
        _restDays.map { it[dayKey] }

    override fun observeRestDaysInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<RestDay>> =
        _restDays.map { map -> map.values.filter { it.studyDayKey in startKey..endKey } }

    override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean = false

    override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> =
        MutableStateFlow(emptyList())

    override fun observeDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailySubjectRollup>> = MutableStateFlow(emptyList())

    override suspend fun getDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<DailySubjectRollup> = emptyList()

    override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> =
        observeSessionsWithDetailsForDay(dayKey).map { list -> list.map { it.session } }

    override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> =
        _sessions.map { list ->
            list.filter { it.session.studyDayKey == dayKey && it.session.deletedAtMs == null }
        }

    override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> =
        _segments.map { list -> list.filter { it.studyDayKey == dayKey } }

    override fun observeActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<ActiveSegment>> =
        _segments.map { list -> list.filter { it.studyDayKey in startKey..endKey } }

    override suspend fun getActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<ActiveSegment> =
        _segments.value.filter { it.studyDayKey in startKey..endKey }

    override suspend fun getActiveSegmentDurationsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
        subjectId: String?,
    ): List<Long> =
        _segments.value
            .filter { it.studyDayKey in startKey..endKey && (subjectId == null || it.subjectId == subjectId) }
            .map { it.durationMs }
            .sorted()

    override fun observeDurationBucketsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailyDurationBucket>> = MutableStateFlow(emptyList())

    override fun observeHourlyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<HourlyActivityRollup>> = MutableStateFlow(emptyList())

    override suspend fun getEarliestStudyDayKey(): StudyDayKey? = null

    override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> = MutableStateFlow(emptyList())
    override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? = null
    override suspend fun saveCustomTheme(theme: ThemeSpecV1) = Unit
    override suspend fun deleteCustomTheme(themeId: String) = Unit

    override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun exportJson(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun restoreBackup(inputStream: InputStream): RestoreResult =
        RestoreResult.Failure("Not supported in test double", RestoreErrorCode.INVALID_FORMAT)

    override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? =
        _sessions.value.firstOrNull { it.session.id == sessionId }

    override suspend fun addManualSession(
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
        startUtcMs: Long,
        endUtcMs: Long,
        note: String?,
        zoneId: ZoneId,
    ): List<String> {
        addManualCalls += AddManualCall(subjectId, subTopicId, tagIds, startUtcMs, endUtcMs, note, zoneId)
        val id = UuidV7.generate()
        val dayKey = StudyDayKey.fromInstant(startUtcMs, zoneId, _preferences.value.dayResetMinutes)
        seedSession(
            SessionWithDetails(
                session = StudySession(
                    id = id,
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    timerMode = TimerMode.STOPWATCH,
                    startUtcMs = startUtcMs,
                    endUtcMs = endUtcMs,
                    activeDurationMs = endUtcMs - startUtcMs,
                    longestUninterruptedMs = endUtcMs - startUtcMs,
                    studyDayKey = dayKey,
                    timezoneId = zoneId.id,
                    utcOffsetMin = 0,
                    isManualEntry = true,
                    note = note,
                    createdAtMs = endUtcMs,
                    updatedAtMs = endUtcMs,
                ),
                tagIds = tagIds,
            ),
        )
        return listOf(id)
    }

    override suspend fun editSession(
        sessionId: String,
        newSubjectId: String,
        newSubTopicId: String?,
        newTagIds: List<String>,
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String?,
        zoneId: ZoneId,
    ): List<String> {
        editCalls += EditSessionCall(
            sessionId = sessionId,
            newSubjectId = newSubjectId,
            newSubTopicId = newSubTopicId,
            newTagIds = newTagIds,
            newStartUtcMs = newStartUtcMs,
            newEndUtcMs = newEndUtcMs,
            newNote = newNote,
            zoneId = zoneId,
        )
        return listOf(sessionId)
    }

    override suspend fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String?,
        zoneId: ZoneId,
    ): Pair<String, String> {
        splitCalls += SplitSessionCall(sessionId, splitUtcMs, secondHalfSubjectId, zoneId)
        return sessionId to UuidV7.generate()
    }

    override suspend fun softDeleteSession(sessionId: String): Boolean {
        val exists = _sessions.value.any { it.session.id == sessionId && it.session.deletedAtMs == null }
        if (!exists) return false
        deletedIds += sessionId
        _sessions.update { list ->
            list.map { item ->
                if (item.session.id == sessionId) {
                    item.copy(session = item.session.copy(deletedAtMs = 999_999L))
                } else {
                    item
                }
            }
        }
        return true
    }

    override suspend fun restoreDeletedSession(sessionId: String): Boolean {
        val exists = _sessions.value.any { it.session.id == sessionId && it.session.deletedAtMs != null }
        if (!exists) return false
        restoredIds += sessionId
        _sessions.update { list ->
            list.map { item ->
                if (item.session.id == sessionId) {
                    item.copy(session = item.session.copy(deletedAtMs = null))
                } else {
                    item
                }
            }
        }
        return true
    }

    override suspend fun setDayResetMinutes(minutes: Int) {
        _preferences.update { it.copy(dayResetMinutes = minutes) }
    }

    override suspend fun setActiveThemeId(themeId: String) = Unit
    override suspend fun setOledTrueBlack(enabled: Boolean) = Unit
    override suspend fun setOledDimEnabled(enabled: Boolean) = Unit
    override suspend fun setOledDimTimeoutSec(seconds: Int) = Unit
    override suspend fun setOledDimLuminance(luminance: Float) = Unit
    override suspend fun setOledDimNightAmber(enabled: Boolean) = Unit
    override suspend fun setOledDimHideSeconds(hide: Boolean) = Unit
    override suspend fun setActiveTimerFace(faceId: TimerFaceId) = Unit
    override suspend fun setPomodoroFocusMin(minutes: Int) = Unit
    override suspend fun setPomodoroBreakMin(minutes: Int) = Unit
    override suspend fun setPomodoroAutoOvertime(enabled: Boolean) = Unit
    override suspend fun setCountdownDefaultMin(minutes: Int) = Unit
    override suspend fun setDailyTotalGoalSec(seconds: Int) = Unit
    override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
    override suspend fun setKeepScreenOnInFocus(enabled: Boolean) = Unit
    override suspend fun setReduceTransparency(enabled: Boolean) = Unit
    override suspend fun setDynamicColorMode(mode: DynamicColorMode) = Unit
    override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) = Unit
    override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> = MutableStateFlow(null)
    override fun observeDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyCheckIn>> = MutableStateFlow(emptyList())
    override suspend fun getDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailyCheckIn> = emptyList()
    override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) = Unit
    override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) = Unit
    override fun observeCustomSounds(): Flow<List<CustomSound>> = MutableStateFlow(emptyList())
    override suspend fun getCustomSound(soundId: String): CustomSound? = null
    override suspend fun upsertCustomSound(sound: CustomSound) = Unit
    override suspend fun deleteCustomSound(soundId: String) = Unit
    override suspend fun scheduleChapterTodos(subjectId: String, plannedItems: List<PlannedChapterItem>): List<Todo> = emptyList()
    override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> =
        _sessions.map { list -> list.filter { it.session.deletedAtMs == null && it.session.studyDayKey in startKey..endKey }.map { it.session } }
    override suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession> =
        _sessions.value.filter { it.session.deletedAtMs == null && it.session.studyDayKey in startKey..endKey }.map { it.session }
    override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> =
        _sessions.map { list -> list.filter { it.session.deletedAtMs == null }.map { it.session }.sortedByDescending { it.startUtcMs }.take(limit) }
    override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean = false
    override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun setFlowtimeBreakDivisor(divisor: Int) = Unit
    override suspend fun setForgivingGraceDaysPerWeek(days: Int) = Unit
    override suspend fun setWeeklyTargetDays(days: Int) = Unit
    override suspend fun setAudioCuesEnabled(enabled: Boolean) = Unit
    override suspend fun setWarningCueBeforeEndSec(seconds: Int) = Unit
    override suspend fun setSelectedAmbientSoundId(soundId: String?) = Unit
    override suspend fun setAmbientVolume(volume: Float) = Unit
    override suspend fun setWallpaperPath(path: String?) = Unit
    override suspend fun setWallpaperScrimAlpha(alpha: Float) = Unit
    override suspend fun setAutoBackupTreeUri(treeUri: String?) = Unit
    override suspend fun setAutoBackupFrequencyDays(days: Int) = Unit
    override suspend fun setLastAutoBackupUtcMs(utcMs: Long) = Unit
    override suspend fun setLastStudiedSubjectId(subjectId: String?) = Unit
    override suspend fun setCalendarIcalFeedUrl(url: String?) = Unit
    override fun observeActiveHabits(): Flow<List<Habit>> = MutableStateFlow(emptyList())
    override fun observeArchivedHabits(): Flow<List<Habit>> = MutableStateFlow(emptyList())
    override fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>> = MutableStateFlow(emptyList())
    override suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog> = emptyList()
    override suspend fun upsertHabit(habit: Habit) = Unit
    override suspend fun setHabitArchived(habitId: String, archived: Boolean) = Unit
    override suspend fun deleteHabit(habitId: String) = Unit
    override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int = 0
    override suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String?) = Unit
    override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> = MutableStateFlow(emptyMap())
    override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> = emptyMap()
}
