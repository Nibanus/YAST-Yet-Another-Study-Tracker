package com.nibanus.studytracker.feature.calendar

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.calendar.AndroidDeviceCalendarReader
import com.nibanus.studytracker.calendar.CalendarDeviceSource
import com.nibanus.studytracker.calendar.CalendarUrlSource
import com.nibanus.studytracker.calendar.readStreamBounded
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
import com.nibanus.studytracker.core.model.RestDay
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
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.model.calendar.CalendarImportPlanner
import com.nibanus.studytracker.core.model.calendar.CalendarImportResult
import com.nibanus.studytracker.core.model.calendar.CalendarImportTarget
import com.nibanus.studytracker.core.model.calendar.DeviceCalendarAccount
import com.nibanus.studytracker.core.model.calendar.ParsedCalendarEvent
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarImportViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val utcZone = ZoneId.of("UTC")

    // Saturday, Dec 26, 2026 12:00 UTC
    private val nowUtcMs = LocalDate.of(2026, 12, 26)
        .atTime(12, 0)
        .atZone(utcZone)
        .toInstant()
        .toEpochMilli()

    private val mathSubject = Subject(
        id = "subj_math",
        name = "Math",
        colorSlotIndex = 0,
        colorHex = "#6BA3FF",
        sortOrder = 0,
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )

    private val physicsSubject = Subject(
        id = "subj_physics",
        name = "Physics",
        colorSlotIndex = 1,
        colorHex = "#4FD1A5",
        sortOrder = 1,
        createdAtMs = 2_000L,
        updatedAtMs = 2_000L,
    )

    private data class Fixture(
        val repo: FakeCalendarImportRepository,
        val deviceSource: FakeCalendarDeviceSource,
        val urlSource: FakeCalendarUrlSource,
        val viewModel: CalendarImportViewModel,
        val widgetRefreshCount: () -> Int,
    )

    private fun createFixture(
        preferences: UserPreferences = UserPreferences(dayResetMinutes = 240),
        subjects: List<Subject> = listOf(mathSubject, physicsSubject),
        existingSessions: List<StudySession> = emptyList(),
        existingTodos: List<Todo> = emptyList(),
        existingDDays: List<DDayGoal> = emptyList(),
        hasCalendarPermission: Boolean = false,
        deviceCalendars: List<DeviceCalendarAccount> = emptyList(),
        deviceEvents: List<ParsedCalendarEvent> = emptyList(),
    ): Fixture {
        val repo = FakeCalendarImportRepository(
            initialPreferences = preferences,
            initialSubjects = subjects,
            initialSessions = existingSessions,
            initialTodos = existingTodos,
            initialDDays = existingDDays,
        )
        val deviceSource = FakeCalendarDeviceSource(
            permissionGranted = hasCalendarPermission,
            calendars = deviceCalendars,
            events = deviceEvents,
        )
        val urlSource = FakeCalendarUrlSource()
        val clock = FixedCalendarClock(nowUtcMs = nowUtcMs, zoneId = utcZone)
        var refreshCount = 0
        val vm = CalendarImportViewModel(
            repository = repo,
            deviceSource = deviceSource,
            urlSource = urlSource,
            clock = clock,
            refreshWidgets = { refreshCount += 1 },
            ioDispatcher = testDispatcher,
        )
        return Fixture(
            repo = repo,
            deviceSource = deviceSource,
            urlSource = urlSource,
            viewModel = vm,
            widgetRefreshCount = { refreshCount },
        )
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
    fun loadFromIcsStream_classifiesPastSessionUpcomingTodoExamDDayAndDetectsDuplicates() =
        runTest(testDispatcher) {
            val dupStartMs = LocalDate.of(2026, 12, 24).atTime(9, 0).atZone(utcZone).toInstant().toEpochMilli()
            val dupEndMs = LocalDate.of(2026, 12, 24).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli()
            val existingSession = StudySession(
                id = "sess_existing",
                subjectId = physicsSubject.id,
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = dupStartMs,
                endUtcMs = dupEndMs,
                activeDurationMs = 3_600_000L,
                longestUninterruptedMs = 3_600_000L,
                studyDayKey = StudyDayKey(20261224),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                createdAtMs = dupStartMs,
                updatedAtMs = dupEndMs,
            )
            val existingTodo = Todo(
                id = "todo_existing",
                subjectId = mathSubject.id,
                title = "Read Linear Algebra Notes",
                targetDayKey = StudyDayKey(20261228),
                createdAtUtcMs = nowUtcMs,
                updatedAtUtcMs = nowUtcMs,
            )

            val f = createFixture(
                existingSessions = listOf(existingSession),
                existingTodos = listOf(existingTodo),
            )
            advanceUntilIdle()

            val ics = """
                BEGIN:VCALENDAR
                VERSION:2.0
                X-WR-CALNAME:University Study
                BEGIN:VEVENT
                UID:ev-past-math
                SUMMARY:Math Calculus Practice
                DTSTART:20261225T140000Z
                DTEND:20261225T153000Z
                LOCATION:Library 2F
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-dup-physics
                SUMMARY:Physics Lab
                DTSTART:20261224T090000Z
                DTEND:20261224T100000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-upcoming-todo
                SUMMARY:Physics Problem Set 7
                DTSTART:20261227T160000Z
                DTEND:20261227T173000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-dup-todo
                SUMMARY:Read Linear Algebra Notes
                DTSTART:20261228T100000Z
                DTEND:20261228T110000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-upcoming-exam
                SUMMARY:Math Final Exam
                DTSTART;VALUE=DATE:20270110
                DTEND;VALUE=DATE:20270111
                END:VEVENT
                END:VCALENDAR
            """.trimIndent()

            f.viewModel.loadFromIcsStream("university.ics") {
                ByteArrayInputStream(ics.toByteArray(StandardCharsets.UTF_8))
            }
            advanceUntilIdle()

            val state = f.viewModel.uiState.value
            assertThat(state.step).isEqualTo(CalendarImportStep.PREVIEW)
            assertThat(state.sourceLabel).isEqualTo("University Study")
            assertThat(state.candidates).hasSize(5)
            assertThat(state.duplicateCount).isEqualTo(2)
            assertThat(state.selectedCount).isEqualTo(3)
            assertThat(state.selectedSessionCount).isEqualTo(1)
            assertThat(state.selectedTodoCount).isEqualTo(1)
            assertThat(state.selectedDDayCount).isEqualTo(1)

            val pastMath = state.candidates.first { it.event.uid == "ev-past-math" }
            assertThat(pastMath.target).isEqualTo(CalendarImportTarget.STUDY_SESSION)
            assertThat(pastMath.matchedSubjectId).isEqualTo(mathSubject.id)
            assertThat(pastMath.isSelected).isTrue()
            assertThat(pastMath.isDuplicate).isFalse()

            val dupPhysics = state.candidates.first { it.event.uid == "ev-dup-physics" }
            assertThat(dupPhysics.target).isEqualTo(CalendarImportTarget.STUDY_SESSION)
            assertThat(dupPhysics.isDuplicate).isTrue()
            assertThat(dupPhysics.isSelected).isFalse()

            val upcomingTodo = state.candidates.first { it.event.uid == "ev-upcoming-todo" }
            assertThat(upcomingTodo.target).isEqualTo(CalendarImportTarget.TODO)
            assertThat(upcomingTodo.matchedSubjectId).isEqualTo(physicsSubject.id)
            assertThat(upcomingTodo.isSelected).isTrue()

            val dupTodo = state.candidates.first { it.event.uid == "ev-dup-todo" }
            assertThat(dupTodo.target).isEqualTo(CalendarImportTarget.TODO)
            assertThat(dupTodo.isDuplicate).isTrue()
            assertThat(dupTodo.isSelected).isFalse()

            val examDDay = state.candidates.first { it.event.uid == "ev-upcoming-exam" }
            assertThat(examDDay.target).isEqualTo(CalendarImportTarget.D_DAY_GOAL)
            assertThat(examDDay.matchedSubjectId).isEqualTo(mathSubject.id)
            assertThat(examDDay.isSelected).isTrue()

            // Filter views match target counts
            f.viewModel.setPreviewFilter(PreviewFilter.D_DAYS)
            assertThat(f.viewModel.uiState.value.filteredCandidates).hasSize(1)
            f.viewModel.setPreviewFilter(PreviewFilter.SESSIONS)
            assertThat(f.viewModel.uiState.value.filteredCandidates).hasSize(2)
        }

    @Test
    fun toggleTargetAndSetDefaultSubject_updatesFallbackSessionsAndRecomputesDuplicates() =
        runTest(testDispatcher) {
            val existingDDay = DDayGoal(
                id = "dday_1",
                title = "Term Presentation",
                targetDayKey = StudyDayKey(20261230),
                startDayKey = StudyDayKey(20261220),
                createdAtUtcMs = nowUtcMs,
                updatedAtUtcMs = nowUtcMs,
            )
            val f = createFixture(existingDDays = listOf(existingDDay))
            advanceUntilIdle()

            val ics = """
                BEGIN:VCALENDAR
                VERSION:2.0
                BEGIN:VEVENT
                UID:ev-generic-session
                SUMMARY:Deep Focus Block
                DTSTART:20261225T100000Z
                DTEND:20261225T110000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-math-session
                SUMMARY:Math Problem Set
                DTSTART:20261225T140000Z
                DTEND:20261225T150000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-presentation
                SUMMARY:Term Presentation
                DTSTART:20261230T090000Z
                DTEND:20261230T100000Z
                END:VEVENT
                END:VCALENDAR
            """.trimIndent()

            f.viewModel.loadFromIcsStream("plan.ics") {
                ByteArrayInputStream(ics.toByteArray(StandardCharsets.UTF_8))
            }
            advanceUntilIdle()

            val initial = f.viewModel.uiState.value
            val genericKey = initial.candidates.first { it.event.uid == "ev-generic-session" }.key
            val mathKey = initial.candidates.first { it.event.uid == "ev-math-session" }.key
            val presKey = initial.candidates.first { it.event.uid == "ev-presentation" }.key

            assertThat(initial.defaultSubjectId).isEqualTo(mathSubject.id)
            assertThat(initial.candidates.first { it.key == genericKey }.matchedSubjectId)
                .isEqualTo(mathSubject.id)
            assertThat(initial.candidates.first { it.key == mathKey }.matchedSubjectId)
                .isEqualTo(mathSubject.id)
            assertThat(initial.candidates.first { it.key == presKey }.target)
                .isEqualTo(CalendarImportTarget.TODO)
            assertThat(initial.candidates.first { it.key == presKey }.isDuplicate).isFalse()

            // Switch default subject to Physics: generic fallback updates, explicit Math stays Math
            f.viewModel.setDefaultSubject(physicsSubject.id)
            val afterDefault = f.viewModel.uiState.value
            assertThat(afterDefault.defaultSubjectId).isEqualTo(physicsSubject.id)
            assertThat(afterDefault.candidates.first { it.key == genericKey }.matchedSubjectId)
                .isEqualTo(physicsSubject.id)
            assertThat(afterDefault.candidates.first { it.key == mathKey }.matchedSubjectId)
                .isEqualTo(mathSubject.id)

            // Cycle Term Presentation from TODO -> D_DAY_GOAL: duplicate check catches existing D-Day!
            f.viewModel.cycleCandidateTarget(presKey)
            val afterTargetCycle = f.viewModel.uiState.value.candidates.first { it.key == presKey }
            assertThat(afterTargetCycle.target).isEqualTo(CalendarImportTarget.D_DAY_GOAL)
            assertThat(afterTargetCycle.isDuplicate).isTrue()
            assertThat(afterTargetCycle.duplicateReason).contains("D-Day")
        }

    @Test
    fun executeImport_persistsSelectedItemsSkipsUnselectedDuplicatesAndRefreshesWidgets() =
        runTest(testDispatcher) {
            val dupStartMs = LocalDate.of(2026, 12, 24).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli()
            val dupEndMs = LocalDate.of(2026, 12, 24).atTime(11, 0).atZone(utcZone).toInstant().toEpochMilli()
            val existingSession = StudySession(
                id = "sess_existing",
                subjectId = mathSubject.id,
                timerMode = TimerMode.STOPWATCH,
                startUtcMs = dupStartMs,
                endUtcMs = dupEndMs,
                activeDurationMs = 3_600_000L,
                longestUninterruptedMs = 3_600_000L,
                studyDayKey = StudyDayKey(20261224),
                timezoneId = "UTC",
                utcOffsetMin = 0,
                createdAtMs = dupStartMs,
                updatedAtMs = dupEndMs,
            )

            val f = createFixture(existingSessions = listOf(existingSession))
            advanceUntilIdle()

            val ics = """
                BEGIN:VCALENDAR
                VERSION:2.0
                BEGIN:VEVENT
                UID:ev-new-session
                SUMMARY:Physics Mechanics Lab
                DTSTART:20261225T130000Z
                DTEND:20261225T143000Z
                LOCATION:Lab 301
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-dup-session
                SUMMARY:Math Old Review
                DTSTART:20261224T100000Z
                DTEND:20261224T110000Z
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-new-todo
                SUMMARY:Math Homework Sheet 9
                DTSTART:20261228T150000Z
                DTEND:20261228T160000Z
                LOCATION:Desk
                END:VEVENT
                BEGIN:VEVENT
                UID:ev-new-dday
                SUMMARY:Physics Midterm Exam
                DTSTART;VALUE=DATE:20270115
                DTEND;VALUE=DATE:20270116
                END:VEVENT
                END:VCALENDAR
            """.trimIndent()

            f.viewModel.loadFromIcsStream("study.ics") {
                ByteArrayInputStream(ics.toByteArray(StandardCharsets.UTF_8))
            }
            advanceUntilIdle()

            f.viewModel.executeImport()
            advanceUntilIdle()

            val state = f.viewModel.uiState.value
            assertThat(state.step).isEqualTo(CalendarImportStep.COMPLETE)
            assertThat(state.isImporting).isFalse()
            assertThat(state.importResult).isEqualTo(
                CalendarImportResult(
                    importedSessions = 1,
                    importedTodos = 1,
                    importedDDays = 1,
                    skippedDuplicates = 1,
                    failedCount = 0,
                ),
            )

            // Verify persisted manual session carries deterministic [gcal:...] deduplication marker
            assertThat(f.repo.addedManualSessions).hasSize(1)
            val addedSession = f.repo.addedManualSessions.single()
            assertThat(addedSession.subjectId).isEqualTo(physicsSubject.id)
            assertThat(addedSession.note).contains("Physics Mechanics Lab")
            assertThat(addedSession.note).contains("@ Lab 301")
            assertThat(addedSession.note).contains(CalendarImportPlanner.GCAL_UID_TAG_PREFIX)

            // Verify persisted todo
            assertThat(f.repo.upsertedTodos).hasSize(1)
            val addedTodo = f.repo.upsertedTodos.single()
            assertThat(addedTodo.title).isEqualTo("Math Homework Sheet 9")
            assertThat(addedTodo.subjectId).isEqualTo(mathSubject.id)
            assertThat(addedTodo.targetDayKey).isEqualTo(StudyDayKey(20261228))
            assertThat(addedTodo.estimatedMin).isEqualTo(60)
            assertThat(addedTodo.notes).contains("15:00–16:00")
            assertThat(addedTodo.notes).contains("@ Desk")

            // Verify persisted D-Day goal
            assertThat(f.repo.upsertedDDays).hasSize(1)
            val addedGoal = f.repo.upsertedDDays.single()
            assertThat(addedGoal.title).isEqualTo("Physics Midterm Exam")
            assertThat(addedGoal.targetDayKey).isEqualTo(StudyDayKey(20270115))
            assertThat(addedGoal.startDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(addedGoal.linkedSubjectIds).containsExactly(physicsSubject.id)

            // Verify Glance widgets refreshed once
            assertThat(f.widgetRefreshCount()).isEqualTo(1)
        }

    @Test
    fun loadFromIcalUrl_savesNormalizedUrlOnSuccessAndSurfacesCleanErrorOnFailure() =
        runTest(testDispatcher) {
            val f = createFixture()
            advanceUntilIdle()

            val sampleIcs = """
                BEGIN:VCALENDAR
                VERSION:2.0
                X-WR-CALNAME:My Google Study
                BEGIN:VEVENT
                UID:ev-url-1
                SUMMARY:Math Revision
                DTSTART:20261227T090000Z
                DTEND:20261227T100000Z
                END:VEVENT
                END:VCALENDAR
            """.trimIndent()

            // 1. Plain http:// is rejected cleanly before calling network
            f.viewModel.onIcalUrlInputChange("http://calendar.google.com/calendar/ical/test/basic.ics")
            f.viewModel.loadFromIcalUrl(saveUrlOnSuccess = true)
            advanceUntilIdle()
            assertThat(f.urlSource.requestedUrls).isEmpty()
            assertThat(f.viewModel.uiState.value.step).isEqualTo(CalendarImportStep.SOURCE)
            assertThat(f.viewModel.uiState.value.errorMessage).contains("https://")

            // 2. Network failure surfaces clean message and does NOT save URL
            f.urlSource.nextResult = Result.failure(IOException("Calendar link was not found (HTTP 404)."))
            f.viewModel.onIcalUrlInputChange("https://calendar.google.com/calendar/ical/bad/basic.ics")
            f.viewModel.loadFromIcalUrl(saveUrlOnSuccess = true)
            advanceUntilIdle()
            assertThat(f.viewModel.uiState.value.step).isEqualTo(CalendarImportStep.SOURCE)
            assertThat(f.viewModel.uiState.value.errorMessage).contains("HTTP 404")
            assertThat(f.repo.savedCalendarUrls).isEmpty()

            // 3. Valid webcal:// normalizes to https://, succeeds, saves URL, and enters PREVIEW
            f.urlSource.nextResult = Result.success(sampleIcs.toByteArray(StandardCharsets.UTF_8))
            f.viewModel.onIcalUrlInputChange("webcal://calendar.google.com/calendar/ical/study/basic.ics")
            f.viewModel.loadFromIcalUrl(saveUrlOnSuccess = true)
            advanceUntilIdle()

            val successState = f.viewModel.uiState.value
            val expectedNormalized = "https://calendar.google.com/calendar/ical/study/basic.ics"
            assertThat(successState.step).isEqualTo(CalendarImportStep.PREVIEW)
            assertThat(successState.sourceLabel).isEqualTo("My Google Study")
            assertThat(successState.icalUrlInput).isEqualTo(expectedNormalized)
            assertThat(successState.hasSavedIcalUrl).isTrue()
            assertThat(f.repo.savedCalendarUrls.last()).isEqualTo(expectedNormalized)

            // 4. Clearing saved URL clears both input and preference
            f.viewModel.clearSavedIcalUrl()
            advanceUntilIdle()
            assertThat(f.viewModel.uiState.value.icalUrlInput).isEmpty()
            assertThat(f.viewModel.uiState.value.hasSavedIcalUrl).isFalse()
            assertThat(f.repo.savedCalendarUrls.last()).isNull()
        }

    @Test
    fun deviceCalendarLoad_preselectsPrimaryCalendarAndLoadsEvents() = runTest(testDispatcher) {
        val primaryCal = DeviceCalendarAccount(
            id = 1L,
            displayName = "Study Calendar",
            accountName = "student@gmail.com",
            colorArgb = 0xFF4285F4.toInt(),
            isPrimary = true,
        )
        val secondaryCal = DeviceCalendarAccount(
            id = 2L,
            displayName = "Holidays",
            accountName = "student@gmail.com",
            colorArgb = 0xFF34A853.toInt(),
            isPrimary = false,
        )
        val deviceEvent = ParsedCalendarEvent(
            uid = "android-1-100-1798196400000",
            title = "Math Seminar",
            calendarName = "Study Calendar",
            startUtcMs = LocalDate.of(2026, 12, 27).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli(),
            endUtcMs = LocalDate.of(2026, 12, 27).atTime(11, 30).atZone(utcZone).toInstant().toEpochMilli(),
        )

        val f = createFixture(
            hasCalendarPermission = true,
            deviceCalendars = listOf(primaryCal, secondaryCal),
            deviceEvents = listOf(deviceEvent),
        )
        advanceUntilIdle()

        val loaded = f.viewModel.uiState.value
        assertThat(loaded.hasCalendarPermission).isTrue()
        assertThat(loaded.deviceCalendars).hasSize(2)
        assertThat(loaded.selectedCalendarIds).containsExactly(1L)

        f.viewModel.loadFromDeviceCalendars()
        advanceUntilIdle()

        val preview = f.viewModel.uiState.value
        assertThat(preview.step).isEqualTo(CalendarImportStep.PREVIEW)
        assertThat(preview.sourceLabel).isEqualTo("Study Calendar")
        assertThat(preview.candidates).hasSize(1)
        assertThat(preview.candidates.single().event.title).isEqualTo("Math Seminar")
    }

    @Test
    fun normalizeAllDayBoundsToLocal_preservesExactCalendarDateInUtcPlus7() {
        val hanoiZone = ZoneId.of("Asia/Ho_Chi_Minh")
        val utcJan12Midnight = LocalDate.of(2027, 1, 12)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val utcJan13Midnight = LocalDate.of(2027, 1, 13)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()

        val (startLocalMs, endLocalMs) = AndroidDeviceCalendarReader.normalizeAllDayBoundsToLocal(
            rawBeginUtcMs = utcJan12Midnight,
            rawEndUtcMs = utcJan13Midnight,
            zoneId = hanoiZone,
        )

        val startZoned = Instant.ofEpochMilli(startLocalMs).atZone(hanoiZone)
        val endZoned = Instant.ofEpochMilli(endLocalMs).atZone(hanoiZone)
        assertThat(startZoned.toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 12))
        assertThat(startZoned.hour).isEqualTo(0)
        assertThat(endZoned.toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 13))
        assertThat(endZoned.hour).isEqualTo(0)
    }

    @Test
    fun readStreamBounded_abortsWhenPayloadExceedsMaxBytes() {
        val oversized = ByteArray(1_025) { 0x41 }
        val result = readStreamBounded(
            inputStream = ByteArrayInputStream(oversized),
            maxBytes = 1_024,
        )
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("safety limit")
    }

    @Test
    fun executeImport_skipsAllDayZeroDurationAndExcessiveDurationEventsForcedToStudySession() =
        runTest(testDispatcher) {
            val allDayHoliday = ParsedCalendarEvent(
                uid = "ev-all-day-holiday",
                title = "Winter Break",
                startUtcMs = LocalDate.of(2026, 12, 27).atStartOfDay(utcZone).toInstant().toEpochMilli(),
                endUtcMs = LocalDate.of(2027, 1, 10).atStartOfDay(utcZone).toInstant().toEpochMilli(),
                isAllDay = true,
            )
            val zeroDurationPing = ParsedCalendarEvent(
                uid = "ev-zero-dur",
                title = "Submission Ping",
                startUtcMs = LocalDate.of(2026, 12, 27).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli(),
                endUtcMs = LocalDate.of(2026, 12, 27).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli(),
                isAllDay = false,
            )
            val excessiveConference = ParsedCalendarEvent(
                uid = "ev-excessive-20h",
                title = "20h Hackathon Block",
                startUtcMs = LocalDate.of(2026, 12, 24).atTime(8, 0).atZone(utcZone).toInstant().toEpochMilli(),
                endUtcMs = LocalDate.of(2026, 12, 25).atTime(4, 0).atZone(utcZone).toInstant().toEpochMilli(),
                isAllDay = false,
            )

            val cal = DeviceCalendarAccount(
                id = 1L,
                displayName = "Primary",
                accountName = "student@gmail.com",
                colorArgb = 0xFF4285F4.toInt(),
                isPrimary = true,
            )
            val f = createFixture(
                hasCalendarPermission = true,
                deviceCalendars = listOf(cal),
                deviceEvents = listOf(allDayHoliday, zeroDurationPing, excessiveConference),
            )
            advanceUntilIdle()

            f.viewModel.loadFromDeviceCalendars()
            advanceUntilIdle()

            val preview = f.viewModel.uiState.value
            assertThat(preview.step).isEqualTo(CalendarImportStep.PREVIEW)
            assertThat(preview.candidates).hasSize(3)

            // cycleCandidateTarget must skip STUDY_SESSION for all-day, zero-duration, and >16h events
            for (candidate in preview.candidates) {
                assertThat(candidate.target).isEqualTo(CalendarImportTarget.TODO)
                f.viewModel.cycleCandidateTarget(candidate.key)
                assertThat(
                    f.viewModel.uiState.value.candidates.first { it.key == candidate.key }.target,
                ).isEqualTo(CalendarImportTarget.D_DAY_GOAL)
                f.viewModel.cycleCandidateTarget(candidate.key)
                assertThat(
                    f.viewModel.uiState.value.candidates.first { it.key == candidate.key }.target,
                ).isEqualTo(CalendarImportTarget.TODO)
            }

            // Even if forced to STUDY_SESSION programmatically, executeImport() guards and counts failedCount
            for (candidate in f.viewModel.uiState.value.candidates) {
                f.viewModel.setCandidateTarget(candidate.key, CalendarImportTarget.STUDY_SESSION)
                if (!f.viewModel.uiState.value.candidates.first { it.key == candidate.key }.isSelected) {
                    f.viewModel.toggleCandidateSelection(candidate.key)
                }
            }

            f.viewModel.executeImport()
            advanceUntilIdle()

            val completed = f.viewModel.uiState.value
            assertThat(completed.step).isEqualTo(CalendarImportStep.COMPLETE)
            assertThat(f.repo.addedManualSessions).isEmpty()
            assertThat(completed.importResult).isEqualTo(
                CalendarImportResult(
                    importedSessions = 0,
                    importedTodos = 0,
                    importedDDays = 0,
                    skippedDuplicates = 0,
                    failedCount = 3,
                ),
            )
        }

    @Test
    fun onScreenOpened_afterCompleteResetsCleanlyToSource() = runTest(testDispatcher) {
        val f = createFixture()
        advanceUntilIdle()

        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:ev-reopen-test
            SUMMARY:Math Review
            DTSTART:20261225T100000Z
            DTEND:20261225T110000Z
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        f.viewModel.loadFromIcsStream("reopen.ics") {
            ByteArrayInputStream(ics.toByteArray(StandardCharsets.UTF_8))
        }
        advanceUntilIdle()

        f.viewModel.executeImport()
        advanceUntilIdle()
        assertThat(f.viewModel.uiState.value.step).isEqualTo(CalendarImportStep.COMPLETE)
        assertThat(f.viewModel.uiState.value.importResult?.importedSessions).isEqualTo(1)

        // Simulates reopening CalendarImportScreen in the same Activity session
        f.viewModel.onScreenOpened()
        advanceUntilIdle()

        val reopened = f.viewModel.uiState.value
        assertThat(reopened.step).isEqualTo(CalendarImportStep.SOURCE)
        assertThat(reopened.candidates).isEmpty()
        assertThat(reopened.importResult).isNull()
        assertThat(reopened.errorMessage).isNull()
    }

    // -------------------------------------------------------------------------
    // Pure-JVM Test Doubles
    // -------------------------------------------------------------------------

    private class FixedCalendarClock(
        private val nowUtcMs: Long,
        private val zoneId: ZoneId,
    ) : MonotonicClock {
        override fun elapsedRealtimeMs(): Long = 10_000L
        override fun currentWallUtcMs(): Long = nowUtcMs
        override fun systemZoneId(): ZoneId = zoneId
    }

    private class FakeCalendarDeviceSource(
        var permissionGranted: Boolean,
        var calendars: List<DeviceCalendarAccount> = emptyList(),
        var events: List<ParsedCalendarEvent> = emptyList(),
    ) : CalendarDeviceSource {
        override fun hasCalendarPermission(): Boolean = permissionGranted
        override suspend fun loadCalendars(): Result<List<DeviceCalendarAccount>> = Result.success(calendars)
        override suspend fun loadEvents(
            calendarIds: Set<Long>,
            windowStartUtcMs: Long,
            windowEndUtcMs: Long,
        ): Result<List<ParsedCalendarEvent>> = Result.success(events)
    }

    private class FakeCalendarUrlSource : CalendarUrlSource {
        val requestedUrls = mutableListOf<String>()
        var nextResult: Result<ByteArray> = Result.failure(IOException("Not stubbed"))

        override suspend fun fetch(rawUrl: String): Result<ByteArray> {
            requestedUrls.add(rawUrl)
            return nextResult
        }
    }

    private data class RecordedManualSession(
        val subjectId: String,
        val startUtcMs: Long,
        val endUtcMs: Long,
        val note: String?,
        val zoneId: ZoneId,
    )

    private class FakeCalendarImportRepository(
        initialPreferences: UserPreferences,
        initialSubjects: List<Subject>,
        initialSessions: List<StudySession>,
        initialTodos: List<Todo>,
        initialDDays: List<DDayGoal>,
    ) : StudyTrackerRepository {

        private val prefsFlow = MutableStateFlow(initialPreferences)
        private val subjectsFlow = MutableStateFlow(initialSubjects)
        private val sessionsFlow = MutableStateFlow(initialSessions)
        private val todosFlow = MutableStateFlow(initialTodos)
        private val dDaysFlow = MutableStateFlow(initialDDays)

        val addedManualSessions = mutableListOf<RecordedManualSession>()
        val upsertedTodos = mutableListOf<Todo>()
        val upsertedDDays = mutableListOf<DDayGoal>()
        val savedCalendarUrls = mutableListOf<String?>()

        override val preferences: Flow<UserPreferences> = prefsFlow

        override fun observeActiveSubjects(): Flow<List<Subject>> =
            subjectsFlow.map { list -> list.filter { !it.isArchived && it.deletedAtMs == null } }

        override fun observeAllSubjects(): Flow<List<Subject>> = subjectsFlow

        override suspend fun getAllActiveTodos(): List<Todo> =
            todosFlow.value.filter { it.deletedAtUtcMs == null }

        override suspend fun upsertTodo(todo: Todo) {
            upsertedTodos.add(todo)
            todosFlow.update { it.filterNot { existing -> existing.id == todo.id } + todo }
        }

        override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> =
            dDaysFlow.map { list -> list.filter { it.deletedAtUtcMs == null } }

        override suspend fun upsertDDayGoal(goal: DDayGoal) {
            upsertedDDays.add(goal)
            dDaysFlow.update { it.filterNot { existing -> existing.id == goal.id } + goal }
        }

        override suspend fun getSessionsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): List<StudySession> = sessionsFlow.value.filter {
            it.deletedAtMs == null && it.studyDayKey >= startKey && it.studyDayKey <= endKey
        }

        override suspend fun addManualSession(
            subjectId: String,
            subTopicId: String?,
            tagIds: List<String>,
            startUtcMs: Long,
            endUtcMs: Long,
            note: String?,
            zoneId: ZoneId,
        ): List<String> {
            addedManualSessions.add(
                RecordedManualSession(
                    subjectId = subjectId,
                    startUtcMs = startUtcMs,
                    endUtcMs = endUtcMs,
                    note = note,
                    zoneId = zoneId,
                ),
            )
            return listOf("manual_${addedManualSessions.size}")
        }

        override suspend fun setCalendarIcalFeedUrl(url: String?) {
            savedCalendarUrls.add(url)
            prefsFlow.update { it.copy(calendarIcalFeedUrl = url) }
        }

        // Unused StudyTrackerRepository stubs
        override suspend fun upsertSubject(subject: Subject) = Unit
        override suspend fun archiveSubject(subjectId: String, archived: Boolean) = Unit
        override suspend fun reorderSubjects(orderedIds: List<String>) = Unit
        override suspend fun nextSubjectSortOrder(): Int = 0
        override fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>> = flowOf(emptyList())
        override fun observeAllActiveSubTopics(): Flow<List<SubTopic>> = flowOf(emptyList())
        override suspend fun upsertSubTopic(subTopic: SubTopic) = Unit
        override suspend fun archiveSubTopic(subTopicId: String, archived: Boolean) = Unit
        override fun observeActiveTags(): Flow<List<Tag>> = flowOf(emptyList())
        override suspend fun upsertTag(tag: Tag) = Unit
        override suspend fun deleteTag(tagId: String) = Unit
        override fun observeTagsForSession(sessionId: String): Flow<List<Tag>> = flowOf(emptyList())
        override suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) = Unit
        override fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>> = flowOf(emptyList())
        override fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>> = flowOf(emptyList())
        override fun observeBacklogTodos(): Flow<List<Todo>> = flowOf(emptyList())
        override suspend fun setTodoCompleted(todoId: String, completed: Boolean, forDayKey: StudyDayKey) = Unit
        override suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey) = Unit
        override suspend fun dismissTodos(todoIds: List<String>) = Unit
        override suspend fun deleteTodo(todoId: String) = Unit
        override fun observePinnedDDayGoal(): Flow<DDayGoal?> = flowOf(null)
        override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) = Unit
        override suspend fun deleteDDayGoal(goalId: String) = Unit
        override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> = flowOf(null)
        override fun observeRestDaysInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<RestDay>> = flowOf(emptyList())
        override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean = false
        override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> = flowOf(null)
        override fun observeDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyCheckIn>> = flowOf(emptyList())
        override suspend fun getDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailyCheckIn> = emptyList()
        override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) = Unit
        override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) = Unit
        override fun observeCustomSounds(): Flow<List<CustomSound>> = flowOf(emptyList())
        override suspend fun getCustomSound(soundId: String): CustomSound? = null
        override suspend fun upsertCustomSound(sound: CustomSound) = Unit
        override suspend fun deleteCustomSound(soundId: String) = Unit
        override fun observeActiveHabits(): Flow<List<Habit>> = flowOf(emptyList())
        override fun observeArchivedHabits(): Flow<List<Habit>> = flowOf(emptyList())
        override fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>> = flowOf(emptyList())
        override suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog> = emptyList()
        override suspend fun upsertHabit(habit: Habit) = Unit
        override suspend fun setHabitArchived(habitId: String, archived: Boolean) = Unit
        override suspend fun deleteHabit(habitId: String) = Unit
        override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int = 0
        override suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String?) = Unit
        override suspend fun scheduleChapterTodos(subjectId: String, plannedItems: List<PlannedChapterItem>): List<Todo> = emptyList()
        override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
        override fun observeDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
        override suspend fun getDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailySubjectRollup> = emptyList()
        override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> = flowOf(emptyMap())
        override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> = emptyMap()
        override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> = flowOf(emptyList())
        override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean = false
        override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
        override fun observeActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
        override suspend fun getActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<ActiveSegment> = emptyList()
        override suspend fun getActiveSegmentDurationsInRange(startKey: StudyDayKey, endKey: StudyDayKey, subjectId: String?): List<Long> = emptyList()
        override fun observeDurationBucketsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyDurationBucket>> = flowOf(emptyList())
        override fun observeHourlyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HourlyActivityRollup>> = flowOf(emptyList())
        override suspend fun getEarliestStudyDayKey(): StudyDayKey? = null
        override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? = null
        override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> = flowOf(emptyList())
        override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? = null
        override suspend fun saveCustomTheme(theme: ThemeSpecV1) = Unit
        override suspend fun deleteCustomTheme(themeId: String) = Unit
        override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun exportJson(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats = ExportStats(0, 0)
        override suspend fun restoreBackup(inputStream: InputStream): RestoreResult =
            RestoreResult.Failure("unused", RestoreErrorCode.IO_ERROR)
        override suspend fun editSession(
            sessionId: String,
            newSubjectId: String,
            newSubTopicId: String?,
            newTagIds: List<String>,
            newStartUtcMs: Long,
            newEndUtcMs: Long,
            newNote: String?,
            zoneId: ZoneId,
        ): List<String> = emptyList()
        override suspend fun splitSession(
            sessionId: String,
            splitUtcMs: Long,
            secondHalfSubjectId: String?,
            zoneId: ZoneId,
        ): Pair<String, String> = "" to ""
        override suspend fun softDeleteSession(sessionId: String): Boolean = false
        override suspend fun restoreDeletedSession(sessionId: String): Boolean = false
        override suspend fun setDayResetMinutes(minutes: Int) = Unit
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
    }
}
