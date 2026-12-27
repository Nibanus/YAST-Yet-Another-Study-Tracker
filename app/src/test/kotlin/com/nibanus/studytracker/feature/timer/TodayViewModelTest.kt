package com.nibanus.studytracker.feature.timer

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.audio.BuiltInSoundCatalog
import com.nibanus.studytracker.audio.CustomAudioImporter
import com.nibanus.studytracker.core.database.export.ExportStats
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.export.RestoreResult
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.CustomSound
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailyDurationBucket
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.RecurrenceMask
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
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import com.nibanus.studytracker.core.timer.ActivePauseRecord
import com.nibanus.studytracker.core.timer.ActiveTimerSnapshot
import com.nibanus.studytracker.core.timer.BootCountProvider
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.NoOpTimerServiceController
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.core.timer.TimerPersistencePort
import com.nibanus.studytracker.data.StudyTrackerRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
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
class TodayViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val utcZone = ZoneId.of("UTC")
    // Saturday, Dec 26, 2026 at 10:00 UTC (ISO weekday = 6)
    private val initialWallUtcMs = LocalDate.of(2026, 12, 26)
        .atTime(10, 0)
        .atZone(utcZone)
        .toInstant()
        .toEpochMilli()

    private val mathSubject = Subject(
        id = UuidV7.generate(),
        name = "Mathematics",
        colorSlotIndex = 0,
        colorHex = "#6BA3FF",
        dailyGoalSec = 7_200,
        sortOrder = 0,
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )

    private val csSubject = Subject(
        id = UuidV7.generate(),
        name = "Computer Science",
        colorSlotIndex = 4,
        colorHex = "#A992FA",
        dailyGoalSec = 3_600,
        sortOrder = 1,
        createdAtMs = 2_000L,
        updatedAtMs = 2_000L,
    )

    private data class Fixture(
        val clock: FakeMonotonicClock,
        val store: InMemoryStudyStore,
        val timerEngine: TimerEngine,
        val audioBridge: NoOpTimerAudioBridge,
        val tempAudioDir: File,
        val viewModel: TodayViewModel,
    )

    private fun TestScope.createFixture(
        wallUtcMs: Long = initialWallUtcMs,
    ): Fixture {
        val clock = FakeMonotonicClock(
            scheduler = testScheduler,
            initialElapsedMs = 100_000L,
            initialWallUtcMs = wallUtcMs,
            zoneId = utcZone,
        )
        val store = InMemoryStudyStore(
            initialSubjects = listOf(mathSubject, csSubject),
            clock = clock,
        )
        val timerEngine = TimerEngine(
            clock = clock,
            bootCountProvider = object : BootCountProvider {
                override fun currentBootCount(): Int = 7
            },
            persistence = store,
            serviceController = NoOpTimerServiceController,
            engineScope = backgroundScope,
        )
        val audioBridge = NoOpTimerAudioBridge()
        val tempAudioDir = Files.createTempDirectory("yast_today_vm_audio").toFile().apply {
            deleteOnExit()
        }
        val importer = CustomAudioImporter(
            storageDir = tempAudioDir,
            ioDispatcher = testDispatcher,
        )
        val viewModel = TodayViewModel(
            repository = store,
            timerEngine = timerEngine,
            clock = clock,
            audioBridge = audioBridge,
            customAudioImporter = importer,
            ioDispatcher = testDispatcher,
        )
        return Fixture(clock, store, timerEngine, audioBridge, tempAudioDir, viewModel)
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
    fun subjectListing_combinesActiveSubjectsAndTodayRollups() = runTest(testDispatcher) {
        val f = createFixture()
        val todayKey = StudyDayKey.fromInstant(initialWallUtcMs, utcZone, 0)
        f.store.seedRollup(
            DailySubjectRollup(
                studyDayKey = todayKey,
                subjectId = mathSubject.id,
                totalActiveMs = 1_800_000L,
                totalPausedMs = 0L,
                sessionCount = 1,
                pauseCount = 0,
                segmentCount = 1,
                longestUninterruptedMs = 1_800_000L,
                deepWorkMs25m = 1_800_000L,
                deepWorkMs45m = 0L,
                microUnder10Ms = 0L,
                firstStartUtcMs = initialWallUtcMs - 3_600_000L,
                lastEndUtcMs = initialWallUtcMs - 1_800_000L,
                updatedAtMs = initialWallUtcMs,
            ),
        )

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) {
                state = awaitItem()
            }

            assertThat(state.isLoaded).isTrue()
            assertThat(state.todayKey).isEqualTo(todayKey)
            assertThat(state.todayCommittedTotalMs).isEqualTo(1_800_000L)
            assertThat(state.subjectProgressList.map { it.subject.name })
                .containsExactly("Mathematics", "Computer Science")
                .inOrder()
            assertThat(state.subjectProgressList[0].todayActiveMs).isEqualTo(1_800_000L)
            assertThat(state.subjectProgressList[1].todayActiveMs).isEqualTo(0L)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun startPauseResume_transitionsLiveTimerStateCleanly() = runTest(testDispatcher) {
        val f = createFixture()
        assertThat(f.viewModel.liveTimerState.value.status).isEqualTo(TimerStatus.IDLE)

        // 1. Start Mathematics
        f.viewModel.onSubjectPlayPause(mathSubject.id)
        runCurrent()

        val started = f.viewModel.liveTimerState.value
        assertThat(started.status).isEqualTo(TimerStatus.RUNNING)
        assertThat(started.subjectId).isEqualTo(mathSubject.id)
        assertThat(started.subjectName).isEqualTo("Mathematics")

        // Advance 25 seconds monotonically and pause
        f.clock.advanceMs(25_000L)
        f.viewModel.onSubjectPlayPause(mathSubject.id)
        runCurrent()

        val paused = f.viewModel.liveTimerState.value
        assertThat(paused.status).isEqualTo(TimerStatus.PAUSED)
        assertThat(paused.accumulatedActiveMs).isEqualTo(25_000L)

        // Advance 10s paused and resume via 1-tap play on same subject
        f.clock.advanceMs(10_000L)
        f.viewModel.onSubjectPlayPause(mathSubject.id)
        runCurrent()

        val resumed = f.viewModel.liveTimerState.value
        assertThat(resumed.status).isEqualTo(TimerStatus.RUNNING)
        assertThat(resumed.computeActiveElapsedMs(f.clock.elapsedRealtimeMs())).isEqualTo(25_000L)
    }

    @Test
    fun atomicSubjectSwitch_emitsUndoEventAndUndoSwitchRestoresPreviousSubject() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.events.test {
            // Start Mathematics and study for 30s (above 15s discard threshold so it commits to rollups)
            f.viewModel.onSubjectPlayPause(mathSubject.id)
            runCurrent()
            f.clock.advanceMs(30_000L)

            // 1-tap switch directly to Computer Science
            f.viewModel.onSubjectPlayPause(csSubject.id)
            runCurrent()

            val switchedEvent = awaitItem() as TodayUiEvent.SubjectSwitched
            assertThat(switchedEvent.previousSubjectName).isEqualTo("Mathematics")
            assertThat(switchedEvent.newSubjectName).isEqualTo("Computer Science")
            assertThat(f.viewModel.liveTimerState.value.subjectId).isEqualTo(csSubject.id)
            assertThat(f.viewModel.liveTimerState.value.status).isEqualTo(TimerStatus.RUNNING)
            assertThat(f.store.savedSessionsFor(mathSubject.id)).hasSize(1)

            // Tap Undo in Snackbar -> atomically rolls back committed session & restores Mathematics
            f.viewModel.undoSubjectSwitch(switchedEvent.undoToken)
            runCurrent()

            val undoneEvent = awaitItem() as TodayUiEvent.SwitchUndone
            assertThat(undoneEvent.restoredSubjectName).isEqualTo("Mathematics")
            assertThat(f.viewModel.liveTimerState.value.subjectId).isEqualTo(mathSubject.id)
            assertThat(f.viewModel.liveTimerState.value.status).isEqualTo(TimerStatus.RUNNING)
            assertThat(f.store.savedSessionsFor(mathSubject.id)).isEmpty()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun addSubject_persistsValidSubjectAndIgnoresBlankName() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.events.test {
            // Blank name must be ignored cleanly
            f.viewModel.addSubject(name = "   ", colorSlotIndex = 1, dailyGoalMinutes = 60)
            runCurrent()
            expectNoEvents()

            // Valid name with wrapping slot index (14 mod 12 == 2 -> Amber)
            f.viewModel.addSubject(name = "  Organic Chemistry  ", colorSlotIndex = 14, dailyGoalMinutes = 90)
            runCurrent()

            val addedEvent = awaitItem() as TodayUiEvent.SubjectAdded
            assertThat(addedEvent.subjectName).isEqualTo("Organic Chemistry")

            val allSubjects = f.store.currentSubjects()
            assertThat(allSubjects).hasSize(3)
            val created = allSubjects.last()
            assertThat(UuidV7.isValidV7(created.id)).isTrue()
            assertThat(created.name).isEqualTo("Organic Chemistry")
            assertThat(created.colorSlotIndex).isEqualTo(2)
            assertThat(created.colorHex).isEqualTo(TodayViewModel.SUBJECT_SLOT_HEX_CODES[2])
            assertThat(created.dailyGoalSec).isEqualTo(5_400)
            assertThat(created.sortOrder).isEqualTo(2)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun selectMode_excludesPomodoroFromActiveModes_andMapsLegacyPomodoroToFlowtime() = runTest(testDispatcher) {
        assertThat(TimerMode.ACTIVE_MODES)
            .containsExactly(TimerMode.STOPWATCH, TimerMode.FLOWMODORO, TimerMode.COUNTDOWN)
            .inOrder()
        assertThat(TimerMode.ACTIVE_MODES).doesNotContain(TimerMode.POMODORO)

        val f = createFixture()
        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            // Legacy POMODORO must map seamlessly to FLOWMODORO
            f.viewModel.selectMode(TimerMode.POMODORO)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.selectedMode).isEqualTo(TimerMode.FLOWMODORO)

            f.viewModel.onSubjectPlayPause(mathSubject.id)
            runCurrent()

            val live = f.viewModel.liveTimerState.value
            assertThat(live.mode).isEqualTo(TimerMode.FLOWMODORO)
            assertThat(live.targetDurationMs).isNull()
            assertThat(live.status).isEqualTo(TimerStatus.RUNNING)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun takeFlowtimeBreak_commitsFocusSessionAndStartsEarnedBreak_andFinishBreakResumesFlowtime() =
        runTest(testDispatcher) {
            val f = createFixture()
            f.viewModel.selectMode(TimerMode.FLOWMODORO)
            f.viewModel.onSubjectPlayPause(mathSubject.id)
            runCurrent()

            // Study 25 minutes in Flowtime (default divisor = 5 -> 5m earned break)
            f.clock.advanceMs(25L * 60_000L)
            assertThat(
                f.viewModel.liveTimerState.value.computeEarnedBreakMs(
                    nowElapsedMs = f.clock.elapsedRealtimeMs(),
                    divisor = 5,
                ),
            ).isEqualTo(5L * 60_000L)

            f.viewModel.takeFlowtimeBreak()
            runCurrent()

            // 25m focus session committed atomically; now in Flowtime break countdown for 5m
            assertThat(f.store.savedSessionsFor(mathSubject.id)).hasSize(1)
            assertThat(f.store.savedSessionsFor(mathSubject.id).single().activeDurationMs)
                .isEqualTo(25L * 60_000L)
            val breakState = f.viewModel.liveTimerState.value
            assertThat(breakState.isBreak).isTrue()
            assertThat(breakState.mode).isEqualTo(TimerMode.FLOWMODORO)
            assertThat(breakState.targetDurationMs).isEqualTo(5L * 60_000L)
            assertThat(breakState.status).isEqualTo(TimerStatus.RUNNING)

            // Back to Study resumes FLOWMODORO focus immediately
            f.viewModel.finishBreak(startNextFocus = true)
            runCurrent()
            val resumedFocus = f.viewModel.liveTimerState.value
            assertThat(resumedFocus.isBreak).isFalse()
            assertThat(resumedFocus.mode).isEqualTo(TimerMode.FLOWMODORO)
            assertThat(resumedFocus.subjectId).isEqualTo(mathSubject.id)
            assertThat(resumedFocus.status).isEqualTo(TimerStatus.RUNNING)
        }

    @Test
    fun dailyCheckIn_savesAndClearsReactivelyInUiState() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()
            assertThat(state.todayCheckIn).isNull()

            f.viewModel.saveDailyCheckIn(
                energyLevel = 4,
                sleepHoursTenths = 75,
                note = "Well rested",
                bedtimeMinutes = 23 * 60 + 30,
                wakeTimeMinutes = 7 * 60,
            )
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.todayCheckIn).isNotNull()
            assertThat(state.todayCheckIn?.energyLevel).isEqualTo(4)
            assertThat(state.todayCheckIn?.sleepHoursTenths).isEqualTo(75)
            assertThat(state.todayCheckIn?.sleepHours).isEqualTo(7.5)
            assertThat(state.todayCheckIn?.bedtimeMinutes).isEqualTo(23 * 60 + 30)
            assertThat(state.todayCheckIn?.wakeTimeMinutes).isEqualTo(7 * 60)
            assertThat(state.todayCheckIn?.note).isEqualTo("Well rested")
            assertThat(formatDailyCheckInPillText(state.todayCheckIn)).isEqualTo("Energy 4/5 · 7.5h")

            // Saving bedtime-only must NOT delete the check-in
            f.viewModel.saveDailyCheckIn(
                energyLevel = null,
                sleepHoursTenths = null,
                note = null,
                bedtimeMinutes = 90,
                wakeTimeMinutes = null,
            )
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.todayCheckIn).isNotNull()
            assertThat(state.todayCheckIn?.bedtimeMinutes).isEqualTo(90)
            assertThat(state.todayCheckIn?.energyLevel).isNull()

            // Saving all 5 fields null deletes the check-in cleanly
            f.viewModel.saveDailyCheckIn(
                energyLevel = null,
                sleepHoursTenths = null,
                note = null,
                bedtimeMinutes = null,
                wakeTimeMinutes = null,
            )
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.todayCheckIn).isNull()

            // Re-save wake-only and verify explicit deleteDailyCheckIn() clears it
            f.viewModel.saveDailyCheckIn(
                energyLevel = null,
                sleepHoursTenths = null,
                note = null,
                bedtimeMinutes = null,
                wakeTimeMinutes = 450,
            )
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.todayCheckIn?.wakeTimeMinutes).isEqualTo(450)

            f.viewModel.deleteDailyCheckIn()
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.todayCheckIn).isNull()
            assertThat(formatDailyCheckInPillText(null)).isEqualTo("Check in · Energy & sleep")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun postSessionFocusFeel_promptsOnlyForSessionsAtLeastOneMinute_andSavesFeel() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()
            assertThat(state.pendingFocusFeelPrompt).isNull()

            // Session of 30s (saved because >= 15s discard, but < 60s -> no Focus Feel prompt)
            f.viewModel.onSubjectPlayPause(mathSubject.id)
            runCurrent()
            f.clock.advanceMs(30_000L)
            f.viewModel.stopActiveTimer()
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.pendingFocusFeelPrompt).isNull()

            // Session of 5 minutes (>= 60s -> triggers non-blocking Focus Feel prompt)
            f.viewModel.onSubjectPlayPause(csSubject.id)
            runCurrent()
            f.clock.advanceMs(5L * 60_000L)
            f.viewModel.stopActiveTimer()
            runCurrent()
            state = expectMostRecentItem()

            val prompt = state.pendingFocusFeelPrompt
            assertThat(prompt).isNotNull()
            assertThat(prompt!!.subjectName).isEqualTo("Computer Science")
            assertThat(prompt.totalActiveMs).isEqualTo(5L * 60_000L)

            // 1-tap Deep updates saved session in repository and dismisses prompt
            f.viewModel.setSessionFocusFeel(prompt.sessionId, FocusFeel.DEEP)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.pendingFocusFeelPrompt).isNull()
            val savedCsSession = f.store.savedSessionsFor(csSubject.id).single()
            assertThat(savedCsSession.focusFeel).isEqualTo(FocusFeel.DEEP)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun audioMixer_togglesBuiltInAmbient_adjustsVolume_andImportsAndDeletesCustomSound() =
        runTest(testDispatcher) {
            val f = createFixture()
            f.viewModel.uiState.test {
                var state = awaitItem()
                if (!state.isLoaded) state = awaitItem()

                // Toggle built-in Rain on -> playing
                f.viewModel.toggleBuiltInAmbient(BuiltInSoundCatalog.ID_RAIN)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioPlaybackState.isPlaying).isTrue()
                assertThat(state.audioPlaybackState.activeSoundId).isEqualTo(BuiltInSoundCatalog.ID_RAIN)
                assertThat(state.preferences.selectedAmbientSoundId).isEqualTo(BuiltInSoundCatalog.ID_RAIN)

                // Adjust ambient volume
                f.viewModel.setAmbientVolume(0.72f)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioPlaybackState.volume).isWithin(0.001f).of(0.72f)
                assertThat(state.preferences.ambientVolume).isWithin(0.001f).of(0.72f)

                // Toggle Rain again -> stops cleanly
                f.viewModel.toggleBuiltInAmbient(BuiltInSoundCatalog.ID_RAIN)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioPlaybackState.isPlaying).isFalse()
                assertThat(state.audioPlaybackState.activeSoundId).isNull()

                // Import valid OggS stream as custom sound
                val fakeOgg = byteArrayOf(
                    'O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte(),
                    0, 2, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4,
                )
                f.viewModel.importCustomSound(
                    openStream = { ByteArrayInputStream(fakeOgg) },
                    suggestedDisplayName = "Cafe Rain.ogg",
                )
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioImportError).isNull()
                assertThat(state.customSounds).hasSize(1)
                val imported = state.customSounds.single()
                assertThat(imported.title).isEqualTo("Cafe Rain")
                assertThat(File(imported.filePath).exists()).isTrue()

                // Play custom sound -> active
                f.viewModel.playCustomAmbient(imported)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioPlaybackState.isPlaying).isTrue()
                assertThat(state.audioPlaybackState.activeSoundId).isEqualTo(imported.id)

                // Delete active custom sound -> stops playback, deletes file & Room entry
                f.viewModel.deleteCustomSound(imported)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.audioPlaybackState.isPlaying).isFalse()
                assertThat(state.customSounds).isEmpty()
                assertThat(File(imported.filePath).exists()).isFalse()

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun v15SettingsMutators_persistAndClampFlowtimeConsistencyAndAudioCues() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            f.viewModel.setFlowtimeBreakDivisor(3)
            f.viewModel.setWeeklyTargetDays(5)
            f.viewModel.setForgivingGraceDaysPerWeek(2)
            f.viewModel.setAudioCuesEnabled(false)
            f.viewModel.setWarningCueBeforeEndSec(120)
            runCurrent()

            state = expectMostRecentItem()
            assertThat(state.preferences.flowtimeBreakDivisor).isEqualTo(3)
            assertThat(state.preferences.weeklyTargetDays).isEqualTo(5)
            assertThat(state.preferences.forgivingGraceDaysPerWeek).isEqualTo(2)
            assertThat(state.preferences.audioCuesEnabled).isFalse()
            assertThat(state.preferences.warningCueBeforeEndSec).isEqualTo(120)

            // Out-of-range values clamp safely
            f.viewModel.setFlowtimeBreakDivisor(99)
            f.viewModel.setWeeklyTargetDays(0)
            f.viewModel.setForgivingGraceDaysPerWeek(9)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.preferences.flowtimeBreakDivisor).isEqualTo(6)
            assertThat(state.preferences.weeklyTargetDays).isEqualTo(1)
            assertThat(state.preferences.forgivingGraceDaysPerWeek).isEqualTo(2)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun setDayResetMinutes_updatesTodayKeyAndRequeriesRollups() = runTest(testDispatcher) {
        // 02:00 UTC on Dec 26: with 00:00 reset -> Dec 26; with 04:00 (240m) reset -> Dec 25.
        val twoAmUtcMs = LocalDate.of(2026, 12, 26)
            .atTime(2, 0)
            .atZone(utcZone)
            .toInstant()
            .toEpochMilli()
        val f = createFixture(wallUtcMs = twoAmUtcMs)
        val dec25 = StudyDayKey(20261225)
        val dec26 = StudyDayKey(20261226)
        f.store.seedRollup(sampleRollup(dec25, mathSubject.id, totalActiveMs = 1_200_000L, nowMs = twoAmUtcMs))
        f.store.seedRollup(sampleRollup(dec26, mathSubject.id, totalActiveMs = 600_000L, nowMs = twoAmUtcMs))

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            assertThat(state.todayKey).isEqualTo(dec26)
            assertThat(state.todayCommittedTotalMs).isEqualTo(600_000L)

            f.viewModel.setDayResetMinutes(240)
            runCurrent()

            var updated = awaitItem()
            if (updated.todayKey == dec26) {
                updated = awaitItem()
            }
            assertThat(updated.todayKey).isEqualTo(dec25)
            assertThat(updated.todayCommittedTotalMs).isEqualTo(1_200_000L)
            assertThat(updated.preferences.dayResetMinutes).isEqualTo(240)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun midnightRolloverWhileIdle_automaticallyAdvancesTodayKeyAndRollups() = runTest(testDispatcher) {
        // 23:59:30 UTC on Dec 26 (30s before 00:00 midnight rollover) while IDLE.
        val beforeMidnightUtcMs = LocalDate.of(2026, 12, 26)
            .atTime(23, 59, 30)
            .atZone(utcZone)
            .toInstant()
            .toEpochMilli()
        val f = createFixture(wallUtcMs = beforeMidnightUtcMs)
        val dec26 = StudyDayKey(20261226)
        val dec27 = StudyDayKey(20261227)
        f.store.seedRollup(sampleRollup(dec26, mathSubject.id, totalActiveMs = 900_000L, nowMs = beforeMidnightUtcMs))
        f.store.seedRollup(sampleRollup(dec27, mathSubject.id, totalActiveMs = 300_000L, nowMs = beforeMidnightUtcMs))

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            assertThat(state.todayKey).isEqualTo(dec26)
            assertThat(state.todayCommittedTotalMs).isEqualTo(900_000L)

            // 29s later (23:59:59): still Dec 26, zero polling emissions!
            advanceTimeBy(29_000L)
            runCurrent()
            expectNoEvents()

            // Cross 00:00:00 -> automatic zero-polling wake emits Dec 27 + requeries rollups.
            advanceTimeBy(2_000L)
            runCurrent()
            val rolledOver = awaitItem()
            assertThat(rolledOver.todayKey).isEqualTo(dec27)
            assertThat(rolledOver.todayCommittedTotalMs).isEqualTo(300_000L)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // -------------------------------------------------------------------------
    // Phase 2 Taxonomy, Planner, Todos, Rollover, D-Day & Rest Day Tests
    // -------------------------------------------------------------------------

    @Test
    fun subjectEditReorderArchiveAndRestore_updatesUiStateAndPreservesRollups() = runTest(testDispatcher) {
        val f = createFixture()
        val todayKey = StudyDayKey.fromInstant(initialWallUtcMs, utcZone, 0)
        f.store.seedRollup(sampleRollup(todayKey, mathSubject.id, totalActiveMs = 3_600_000L, nowMs = initialWallUtcMs))

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            // Create subject with weekly goal + initial sub-topics
            f.viewModel.createSubject(
                name = "Physics",
                colorSlotIndex = 1,
                dailyGoalMinutes = 60,
                weeklyGoalMinutes = 600,
                initialSubTopicNames = listOf("Mechanics", "Electromagnetism"),
            )
            runCurrent()
            state = expectMostRecentItem()
            val physics = state.subjectProgressList.first { it.subject.name == "Physics" }.subject
            assertThat(physics.weeklyGoalSec).isEqualTo(36_000)
            assertThat(state.subTopicsBySubject[physics.id]?.map { it.name })
                .containsExactly("Mechanics", "Electromagnetism")
                .inOrder()

            // Edit subject name, color slot, daily & weekly goals
            f.viewModel.updateSubject(
                subjectId = physics.id,
                name = "Classical Physics",
                colorSlotIndex = 5,
                dailyGoalMinutes = 90,
                weeklyGoalMinutes = 750,
            )
            runCurrent()
            state = expectMostRecentItem()
            val updatedPhysics = state.subjectProgressList.first { it.subject.id == physics.id }.subject
            assertThat(updatedPhysics.name).isEqualTo("Classical Physics")
            assertThat(updatedPhysics.colorSlotIndex).isEqualTo(5)
            assertThat(updatedPhysics.dailyGoalSec).isEqualTo(5_400)
            assertThat(updatedPhysics.weeklyGoalSec).isEqualTo(45_000)

            // Reorder active subjects: Physics -> CS -> Math
            f.viewModel.reorderSubjects(listOf(physics.id, csSubject.id, mathSubject.id))
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.subjectProgressList.map { it.subject.id })
                .containsExactly(physics.id, csSubject.id, mathSubject.id)
                .inOrder()

            // Archive Mathematics -> leaves active list, enters archivedSubjects, preserves todayCommittedTotalMs
            f.viewModel.archiveSubject(mathSubject.id, archived = true)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.subjectProgressList.map { it.subject.id })
                .containsExactly(physics.id, csSubject.id)
            assertThat(state.archivedSubjects.map { it.id }).containsExactly(mathSubject.id)
            assertThat(state.todayCommittedTotalMs).isEqualTo(3_600_000L)

            // Restore Mathematics -> returns to active subjects with rollup intact
            f.viewModel.archiveSubject(mathSubject.id, archived = false)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.archivedSubjects).isEmpty()
            val restoredMath = state.subjectProgressList.first { it.subject.id == mathSubject.id }
            assertThat(restoredMath.todayActiveMs).isEqualTo(3_600_000L)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun subTopicAndTagCrud_andScopedSessionStart_appliesSubTopicAndTags() = runTest(testDispatcher) {
        val f = createFixture()

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()

            // SubTopic CRUD: add -> rename -> archive
            f.viewModel.addSubTopic(mathSubject.id, "Linear Algebra")
            runCurrent()
            state = expectMostRecentItem()
            val subTopic = state.subTopicsBySubject[mathSubject.id]!!.single()
            assertThat(subTopic.name).isEqualTo("Linear Algebra")

            f.viewModel.renameSubTopic(subTopic, "Vector Spaces")
            runCurrent()
            state = expectMostRecentItem()
            val renamedSubTopic = state.subTopicsBySubject[mathSubject.id]!!.single()
            assertThat(renamedSubTopic.name).isEqualTo("Vector Spaces")

            // Tag CRUD: add (with '#' prefix stripping + case-insensitive dedup) -> rename -> delete
            f.viewModel.addTag("#past-paper")
            f.viewModel.addTag("PAST-PAPER") // duplicate ignored
            f.viewModel.addTag("lecture")
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.tags.map { it.name }).containsExactly("past-paper", "lecture").inOrder()

            val pastPaperTag = state.tags.first { it.name == "past-paper" }
            f.viewModel.renameTag(pastPaperTag, "#mock-exam")
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.tags.map { it.name }).containsExactly("mock-exam", "lecture").inOrder()

            // Start scoped session with sub-topic + tags
            val mockExamTag = state.tags.first { it.name == "mock-exam" }
            f.viewModel.startScopedSession(
                subjectId = mathSubject.id,
                subTopicId = renamedSubTopic.id,
                tagIds = listOf(mockExamTag.id),
            )
            runCurrent()

            val live = f.viewModel.liveTimerState.value
            assertThat(live.status).isEqualTo(TimerStatus.RUNNING)
            assertThat(live.subjectId).isEqualTo(mathSubject.id)
            assertThat(live.subTopicId).isEqualTo(renamedSubTopic.id)
            assertThat(f.store.activeTagIds()).containsExactly(mockExamTag.id)

            // Archive sub-topic & delete tag
            f.viewModel.archiveSubTopic(renamedSubTopic.id, archived = true)
            f.viewModel.deleteTag(mockExamTag.id)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.subTopicsBySubject[mathSubject.id]).isNull()
            assertThat(state.tags.map { it.name }).containsExactly("lecture")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun todoCreationRecurringProjectionAndOneTapTimerStart_linksTodoAndDoesNotBreakTomorrow() =
        runTest(testDispatcher) {
            val f = createFixture() // Saturday Dec 26, 2026 (ISO weekday 6)
            val satKey = StudyDayKey(20261226)
            val sunKey = StudyDayKey(20261227)

            f.viewModel.addSubTopic(mathSubject.id, "Eigenvalues")
            runCurrent()

            f.viewModel.uiState.test {
                var state = awaitItem()
                if (!state.isLoaded) state = awaitItem()
                val subTopic = state.subTopicsBySubject[mathSubject.id]!!.single()

                // Create recurring Sat+Sun todo linked to Math + Eigenvalues
                val weekendMask = RecurrenceMask.SATURDAY or RecurrenceMask.SUNDAY
                f.viewModel.saveTodo(
                    title = "Solve 5 eigenvalue proofs",
                    subjectId = mathSubject.id,
                    subTopicId = subTopic.id,
                    recurrenceMask = weekendMask,
                    notes = "Ch. 6 exercises",
                )
                runCurrent()
                state = expectMostRecentItem()

                assertThat(state.todayTodos).hasSize(1)
                val createdTodo = state.todayTodos.single()
                assertThat(createdTodo.isRecurring).isTrue()
                assertThat(createdTodo.isCompleted).isFalse()
                assertThat(createdTodo.subjectId).isEqualTo(mathSubject.id)
                assertThat(createdTodo.subTopicId).isEqualTo(subTopic.id)

                // 1-tap Play from Todo launches TimerEngine with subjectId + subTopicId + todoId
                f.viewModel.startTimerForTodo(createdTodo)
                runCurrent()
                val live = f.viewModel.liveTimerState.value
                assertThat(live.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(live.subjectId).isEqualTo(mathSubject.id)
                assertThat(live.subTopicId).isEqualTo(subTopic.id)
                assertThat(live.todoId).isEqualTo(createdTodo.id)

                // Complete recurring todo on Saturday -> completed on Saturday
                f.viewModel.toggleTodoCompleted(createdTodo.id, completed = true)
                runCurrent()
                state = expectMostRecentItem()
                assertThat(state.todayTodos.single().isCompleted).isTrue()

                // Verify single row in store (no duplication) and Sunday projection is uncompleted!
                assertThat(f.store.allRawTodos()).hasSize(1)
                val projectedForSunday = f.store.allRawTodos().single()
                    .projectedForDay(sunKey, utcZone, dayResetMinutes = 0)
                assertThat(projectedForSunday.isScheduledForDay(sunKey)).isTrue()
                assertThat(projectedForSunday.isCompleted).isFalse()
                assertThat(f.store.allRawTodos().single().isCompletedForDay(satKey, utcZone, 0)).isTrue()

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun yesterdayUnfinishedTray_moveToTodayUpdatesInPlaceWithoutDuplication_andDismissRemoves() =
        runTest(testDispatcher) {
            val f = createFixture()
            val todayKey = StudyDayKey(20261226)
            val yesterdayKey = StudyDayKey(20261225)

            val unfinishedOne = Todo(
                id = UuidV7.generate(),
                subjectId = mathSubject.id,
                title = "Review calculus notes",
                targetDayKey = yesterdayKey,
                isCompleted = false,
                recurrenceMask = RecurrenceMask.NONE,
                createdAtUtcMs = initialWallUtcMs - 86_400_000L,
                updatedAtUtcMs = initialWallUtcMs - 86_400_000L,
            )
            val unfinishedTwo = Todo(
                id = UuidV7.generate(),
                subjectId = csSubject.id,
                title = "Implement Dijkstra",
                targetDayKey = yesterdayKey,
                isCompleted = false,
                recurrenceMask = RecurrenceMask.NONE,
                createdAtUtcMs = initialWallUtcMs - 80_000_000L,
                updatedAtUtcMs = initialWallUtcMs - 80_000_000L,
            )
            // Recurring & completed items from yesterday must NOT appear in Yesterday's Unfinished
            val completedYesterday = Todo(
                id = UuidV7.generate(),
                subjectId = mathSubject.id,
                title = "Already done yesterday",
                targetDayKey = yesterdayKey,
                isCompleted = true,
                recurrenceMask = RecurrenceMask.NONE,
                createdAtUtcMs = initialWallUtcMs - 90_000_000L,
                updatedAtUtcMs = initialWallUtcMs - 90_000_000L,
            )
            f.store.seedTodos(listOf(unfinishedOne, unfinishedTwo, completedYesterday))

            f.viewModel.uiState.test {
                var state = awaitItem()
                if (!state.isLoaded) state = awaitItem()

                assertThat(state.yesterdayUnfinishedTodos.map { it.id })
                    .containsExactly(unfinishedOne.id, unfinishedTwo.id)
                assertThat(state.todayTodos).isEmpty()

                // Move unfinishedOne to Today -> in-place update, ZERO duplication!
                f.viewModel.moveYesterdayTodosToToday(listOf(unfinishedOne.id))
                runCurrent()
                state = expectMostRecentItem()

                assertThat(state.todayTodos.map { it.id }).containsExactly(unfinishedOne.id)
                assertThat(state.todayTodos.single().targetDayKey).isEqualTo(todayKey)
                assertThat(state.yesterdayUnfinishedTodos.map { it.id }).containsExactly(unfinishedTwo.id)
                assertThat(f.store.allRawTodos().count { it.id == unfinishedOne.id }).isEqualTo(1)
                assertThat(f.store.allRawTodos()).hasSize(3) // Total rows never grew!

                // Dismiss remaining unfinishedTwo -> soft-deleted & tray becomes empty
                f.viewModel.dismissYesterdayTodos()
                runCurrent()
                state = expectMostRecentItem()

                assertThat(state.yesterdayUnfinishedTodos).isEmpty()
                assertThat(state.todayTodos.map { it.id }).containsExactly(unfinishedOne.id)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun dDayGoalCreationMultiSubjectLinkAndPinning_updatesPinnedGoalExclusively() = runTest(testDispatcher) {
        val f = createFixture()
        val todayKey = StudyDayKey(20261226)
        val barExamTarget = todayKey.plusDays(42)
        val finalsTarget = todayKey.plusDays(14)

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()
            assertThat(state.pinnedDDayGoal).isNull()

            // Create first goal pinned with 250h target + linked subjects
            f.viewModel.saveDDayGoal(
                title = "Bar Exam",
                targetDayKey = barExamTarget,
                targetTotalHours = 250.0,
                linkedSubjectIds = setOf(mathSubject.id, csSubject.id),
                isPinned = true,
                colorHex = "#6BA3FF",
            )
            runCurrent()
            state = expectMostRecentItem()

            assertThat(state.activeDDayGoals).hasSize(1)
            val barExam = state.pinnedDDayGoal!!
            assertThat(barExam.title).isEqualTo("Bar Exam")
            assertThat(barExam.formatCountdownLabel(todayKey)).isEqualTo("D-42")
            assertThat(barExam.targetTotalHours).isEqualTo(250.0)
            assertThat(barExam.linkedSubjectIds).containsExactly(mathSubject.id, csSubject.id)

            // Create second goal unpinned, then pin it -> exclusively unpins Bar Exam
            f.viewModel.saveDDayGoal(
                title = "Midterms",
                targetDayKey = finalsTarget,
                targetTotalHours = null,
                linkedSubjectIds = emptySet(),
                isPinned = false,
                colorHex = "#4FD1A5",
            )
            runCurrent()
            state = expectMostRecentItem()
            val midterms = state.activeDDayGoals.first { it.title == "Midterms" }
            assertThat(state.pinnedDDayGoal?.id).isEqualTo(barExam.id)

            f.viewModel.setPinnedDDayGoal(midterms.id, pinned = true)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.pinnedDDayGoal?.id).isEqualTo(midterms.id)
            assertThat(state.pinnedDDayGoal?.formatCountdownLabel(todayKey)).isEqualTo("D-14")
            assertThat(state.activeDDayGoals.first { it.id == barExam.id }.isPinned).isFalse()

            // Unpin Midterms -> no pinned goal
            f.viewModel.setPinnedDDayGoal(midterms.id, pinned = false)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.pinnedDDayGoal).isNull()

            // Delete Bar Exam -> only Midterms remains
            f.viewModel.deleteDDayGoal(barExam.id)
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.activeDDayGoals.map { it.id }).containsExactly(midterms.id)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun toggleTodayRestDay_marksAndClearsRestDayOnCurrentStudyDay() = runTest(testDispatcher) {
        val f = createFixture()
        val todayKey = StudyDayKey(20261226)

        f.viewModel.uiState.test {
            var state = awaitItem()
            if (!state.isLoaded) state = awaitItem()
            assertThat(state.isRestDay).isFalse()
            assertThat(state.todayRestDay).isNull()

            f.viewModel.toggleTodayRestDay(note = "Recovery Sunday")
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.isRestDay).isTrue()
            assertThat(state.todayRestDay?.studyDayKey).isEqualTo(todayKey)
            assertThat(state.todayRestDay?.note).isEqualTo("Recovery Sunday")

            f.viewModel.toggleTodayRestDay()
            runCurrent()
            state = expectMostRecentItem()
            assertThat(state.isRestDay).isFalse()
            assertThat(state.todayRestDay).isNull()

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun sampleRollup(
        dayKey: StudyDayKey,
        subjectId: String,
        totalActiveMs: Long,
        nowMs: Long,
    ): DailySubjectRollup = DailySubjectRollup(
        studyDayKey = dayKey,
        subjectId = subjectId,
        totalActiveMs = totalActiveMs,
        totalPausedMs = 0L,
        sessionCount = 1,
        pauseCount = 0,
        segmentCount = 1,
        longestUninterruptedMs = totalActiveMs,
        deepWorkMs25m = if (totalActiveMs >= 1_500_000L) totalActiveMs else 0L,
        deepWorkMs45m = 0L,
        microUnder10Ms = 0L,
        firstStartUtcMs = nowMs - totalActiveMs,
        lastEndUtcMs = nowMs,
        updatedAtMs = nowMs,
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
private class FakeMonotonicClock(
    private val scheduler: TestCoroutineScheduler,
    private val initialElapsedMs: Long,
    private val initialWallUtcMs: Long,
    private val zoneId: ZoneId,
) : MonotonicClock {
    private var manualOffsetMs: Long = 0L

    override fun elapsedRealtimeMs(): Long = initialElapsedMs + scheduler.currentTime + manualOffsetMs
    override fun currentWallUtcMs(): Long = initialWallUtcMs + scheduler.currentTime + manualOffsetMs
    override fun systemZoneId(): ZoneId = zoneId

    fun advanceMs(deltaMs: Long) {
        manualOffsetMs += deltaMs
    }
}

private class InMemoryStudyStore(
    initialSubjects: List<Subject>,
    private val clock: MonotonicClock,
) : StudyTrackerRepository, TimerPersistencePort {

    private val _preferences = MutableStateFlow(UserPreferences())
    private val _subjects = MutableStateFlow(initialSubjects)
    private val _subTopics = MutableStateFlow<List<SubTopic>>(emptyList())
    private val _tags = MutableStateFlow<List<Tag>>(emptyList())
    private val _todos = MutableStateFlow<List<Todo>>(emptyList())
    private val _dDayGoals = MutableStateFlow<List<DDayGoal>>(emptyList())
    private val _restDays = MutableStateFlow<Map<Int, RestDay>>(emptyMap())
    private val _dailyCheckIns = MutableStateFlow<Map<Int, DailyCheckIn>>(emptyMap())
    private val _customSounds = MutableStateFlow<List<CustomSound>>(emptyList())
    private val _sessions = MutableStateFlow<List<StudySession>>(emptyList())
    private val _rollups = MutableStateFlow<List<DailySubjectRollup>>(emptyList())
    private var activeSnapshot: ActiveTimerSnapshot? = null

    override val preferences: Flow<UserPreferences> = _preferences

    fun currentSubjects(): List<Subject> = _subjects.value

    fun allRawTodos(): List<Todo> = _todos.value

    fun activeTagIds(): List<String> = activeSnapshot?.state?.tagIds.orEmpty()

    fun savedSessionsFor(subjectId: String): List<StudySession> =
        _sessions.value.filter { it.subjectId == subjectId && it.deletedAtMs == null }

    fun seedRollup(rollup: DailySubjectRollup) {
        _rollups.update { existing ->
            existing.filterNot {
                it.studyDayKey == rollup.studyDayKey && it.subjectId == rollup.subjectId
            } + rollup
        }
    }

    fun seedTodos(todos: List<Todo>) {
        _todos.update { existing ->
            val newIds = todos.map { it.id }.toSet()
            existing.filterNot { it.id in newIds } + todos
        }
    }

    // StudyTrackerRepository — Subjects, Sub-Topics & Tags

    override fun observeActiveSubjects(): Flow<List<Subject>> =
        _subjects.map { list ->
            list.filter { !it.isArchived && it.deletedAtMs == null }
                .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        }

    override fun observeAllSubjects(): Flow<List<Subject>> =
        _subjects.map { list ->
            list.filter { it.deletedAtMs == null }
                .sortedWith(compareBy({ it.isArchived }, { it.sortOrder }, { it.createdAtMs }))
        }

    override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> =
        _rollups.map { list -> list.filter { it.studyDayKey == dayKey } }

    override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> =
        _sessions.map { list ->
            list.filter { it.studyDayKey == dayKey && it.deletedAtMs == null }
        }

    override suspend fun upsertSubject(subject: Subject) {
        _subjects.update { current ->
            current.filterNot { it.id == subject.id } + subject
        }
    }

    override suspend fun archiveSubject(subjectId: String, archived: Boolean) {
        _subjects.update { current ->
            current.map { if (it.id == subjectId) it.copy(isArchived = archived) else it }
        }
    }

    override suspend fun reorderSubjects(orderedIds: List<String>) {
        val rankById = orderedIds.withIndex().associate { it.value to it.index }
        _subjects.update { current ->
            current.map { s -> rankById[s.id]?.let { s.copy(sortOrder = it) } ?: s }
        }
    }

    override suspend fun nextSubjectSortOrder(): Int =
        (_subjects.value.maxOfOrNull { it.sortOrder } ?: -1) + 1

    override fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>> =
        _subTopics.map { list ->
            list.filter { it.subjectId == subjectId && !it.isArchived && it.deletedAtMs == null }
                .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        }

    override fun observeAllActiveSubTopics(): Flow<List<SubTopic>> =
        _subTopics.map { list ->
            list.filter { !it.isArchived && it.deletedAtMs == null }
                .sortedWith(compareBy({ it.subjectId }, { it.sortOrder }, { it.createdAtMs }))
        }

    override suspend fun upsertSubTopic(subTopic: SubTopic) {
        _subTopics.update { current ->
            current.filterNot { it.id == subTopic.id } + subTopic
        }
    }

    override suspend fun archiveSubTopic(subTopicId: String, archived: Boolean) {
        _subTopics.update { current ->
            current.map { if (it.id == subTopicId) it.copy(isArchived = archived) else it }
        }
    }

    override fun observeActiveTags(): Flow<List<Tag>> =
        _tags.map { list ->
            list.filter { !it.isArchived && it.deletedAtMs == null }
                .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        }

    override suspend fun upsertTag(tag: Tag) {
        _tags.update { current ->
            current.filterNot { it.id == tag.id } + tag
        }
    }

    override suspend fun deleteTag(tagId: String) {
        val now = clock.currentWallUtcMs()
        _tags.update { current ->
            current.map { if (it.id == tagId) it.copy(deletedAtMs = now) else it }
        }
    }

    override fun observeTagsForSession(sessionId: String): Flow<List<Tag>> =
        MutableStateFlow(emptyList())

    override suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) = Unit

    // StudyTrackerRepository — Todos & Explicit Rollover

    override fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>> =
        combine(_todos, _preferences) { todos, prefs ->
            todos
                .filter { it.deletedAtUtcMs == null && it.isScheduledForDay(dayKey) }
                .map { it.projectedForDay(dayKey, clock.systemZoneId(), prefs.dayResetMinutes) }
                .sortedWith(
                    compareBy<Todo> { it.isCompleted }
                        .thenBy { it.sortOrder }
                        .thenBy { it.createdAtUtcMs },
                )
        }

    override fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>> =
        _todos.map { todos ->
            todos
                .filter {
                    it.deletedAtUtcMs == null &&
                        !it.isRecurring &&
                        !it.isCompleted &&
                        it.targetDayKey == yesterdayKey
                }
                .sortedWith(compareBy({ it.sortOrder }, { it.createdAtUtcMs }))
        }

    override fun observeBacklogTodos(): Flow<List<Todo>> =
        _todos.map { todos ->
            todos.filter { it.deletedAtUtcMs == null && !it.isRecurring && it.targetDayKey == null }
        }

    override suspend fun getAllActiveTodos(): List<Todo> =
        _todos.value.filter { it.deletedAtUtcMs == null }

    override suspend fun upsertTodo(todo: Todo) {
        _todos.update { current ->
            current.filterNot { it.id == todo.id } + todo
        }
    }

    override suspend fun setTodoCompleted(todoId: String, completed: Boolean, forDayKey: StudyDayKey) {
        val now = clock.currentWallUtcMs()
        val completedAt = Todo.resolveCompletedAtUtcMsForDay(
            isCompleted = completed,
            forDayKey = forDayKey,
            nowUtcMs = now,
            zoneId = clock.systemZoneId(),
            dayResetMinutes = _preferences.value.dayResetMinutes,
        )
        _todos.update { current ->
            current.map {
                if (it.id == todoId) {
                    it.copy(
                        isCompleted = completed,
                        completedAtUtcMs = completedAt,
                        updatedAtUtcMs = now,
                    )
                } else {
                    it
                }
            }
        }
    }

    override suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey) {
        val idSet = todoIds.toSet()
        val now = clock.currentWallUtcMs()
        _todos.update { current ->
            current.map { todo ->
                if (todo.id in idSet && todo.deletedAtUtcMs == null && !todo.isRecurring) {
                    todo.copy(targetDayKey = targetDayKey, updatedAtUtcMs = now)
                } else {
                    todo
                }
            }
        }
    }

    override suspend fun dismissTodos(todoIds: List<String>) {
        val idSet = todoIds.toSet()
        val now = clock.currentWallUtcMs()
        _todos.update { current ->
            current.map { todo ->
                if (todo.id in idSet && todo.deletedAtUtcMs == null) {
                    todo.copy(deletedAtUtcMs = now, updatedAtUtcMs = now)
                } else {
                    todo
                }
            }
        }
    }

    override suspend fun deleteTodo(todoId: String) {
        dismissTodos(listOf(todoId))
    }

    // StudyTrackerRepository — D-Day Goals

    override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> =
        _dDayGoals.map { list ->
            list.filter { it.deletedAtUtcMs == null }
                .sortedWith(compareByDescending<DDayGoal> { it.isPinned }.thenBy { it.targetDayKey }.thenBy { it.sortOrder })
        }

    override fun observePinnedDDayGoal(): Flow<DDayGoal?> =
        observeActiveDDayGoals().map { list -> list.firstOrNull { it.isPinned } }

    override suspend fun upsertDDayGoal(goal: DDayGoal) {
        _dDayGoals.update { current ->
            val cleared = if (goal.isPinned) {
                current.map { if (it.id != goal.id && it.isPinned) it.copy(isPinned = false) else it }
            } else {
                current
            }
            cleared.filterNot { it.id == goal.id } + goal
        }
    }

    override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) {
        val now = clock.currentWallUtcMs()
        _dDayGoals.update { current ->
            current.map { goal ->
                when {
                    goal.id == goalId -> goal.copy(isPinned = pinned, updatedAtUtcMs = now)
                    pinned && goal.isPinned -> goal.copy(isPinned = false, updatedAtUtcMs = now)
                    else -> goal
                }
            }
        }
    }

    override suspend fun deleteDDayGoal(goalId: String) {
        val now = clock.currentWallUtcMs()
        _dDayGoals.update { current ->
            current.map {
                if (it.id == goalId) it.copy(isPinned = false, deletedAtUtcMs = now, updatedAtUtcMs = now) else it
            }
        }
    }

    // StudyTrackerRepository — Rest Days

    override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> =
        _restDays.map { it[dayKey.value] }

    override fun observeRestDaysInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<RestDay>> =
        _restDays.map { map ->
            map.values
                .filter { it.studyDayKey.value in startKey.value..endKey.value }
                .sortedBy { it.studyDayKey.value }
        }

    override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean {
        var nowMarked = false
        val now = clock.currentWallUtcMs()
        _restDays.update { current ->
            if (current.containsKey(dayKey.value)) {
                nowMarked = false
                current - dayKey.value
            } else {
                nowMarked = true
                current + (
                    dayKey.value to RestDay(
                        studyDayKey = dayKey,
                        note = note?.trim()?.takeIf { it.isNotEmpty() },
                        createdAtUtcMs = now,
                    )
                    )
            }
        }
        return nowMarked
    }

    // StudyTrackerRepository — Sessions & Preferences

    override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> =
        observeSessionsForDay(dayKey).map { list -> list.map { SessionWithDetails(session = it) } }

    override fun observeDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailySubjectRollup>> =
        _rollups.map { list -> list.filter { it.studyDayKey in startKey..endKey } }

    override suspend fun getDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<DailySubjectRollup> =
        _rollups.value.filter { it.studyDayKey in startKey..endKey }

    override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> =
        MutableStateFlow(emptyList())

    override fun observeActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<ActiveSegment>> = MutableStateFlow(emptyList())

    override suspend fun getActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<ActiveSegment> = emptyList()

    override suspend fun getActiveSegmentDurationsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
        subjectId: String?,
    ): List<Long> = emptyList()

    override fun observeDurationBucketsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailyDurationBucket>> = MutableStateFlow(emptyList())

    override fun observeHourlyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<HourlyActivityRollup>> = MutableStateFlow(emptyList())

    override suspend fun getEarliestStudyDayKey(): StudyDayKey? =
        _rollups.value.minOfOrNull { it.studyDayKey }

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
        _sessions.value.firstOrNull { it.id == sessionId }?.let { SessionWithDetails(session = it) }

    override suspend fun addManualSession(
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
        startUtcMs: Long,
        endUtcMs: Long,
        note: String?,
        zoneId: ZoneId,
    ): List<String> = emptyList()

    override suspend fun editSession(
        sessionId: String,
        newSubjectId: String,
        newSubTopicId: String?,
        newTagIds: List<String>,
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String?,
        zoneId: ZoneId,
    ): List<String> = listOf(sessionId)

    override suspend fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String?,
        zoneId: ZoneId,
    ): Pair<String, String> = sessionId to UuidV7.generate()

    override suspend fun softDeleteSession(sessionId: String): Boolean = false

    override suspend fun restoreDeletedSession(sessionId: String): Boolean = false

    override suspend fun setDayResetMinutes(minutes: Int) {
        _preferences.update { it.copy(dayResetMinutes = minutes) }
    }

    override suspend fun setActiveThemeId(themeId: String) {
        _preferences.update { it.copy(activeThemeId = themeId) }
    }

    override suspend fun setOledTrueBlack(enabled: Boolean) {
        _preferences.update { it.copy(oledTrueBlack = enabled) }
    }

    override suspend fun setOledDimEnabled(enabled: Boolean) {
        _preferences.update { it.copy(oledDimEnabled = enabled) }
    }

    override suspend fun setOledDimTimeoutSec(seconds: Int) {
        _preferences.update { it.copy(oledDimTimeoutSec = seconds) }
    }

    override suspend fun setOledDimLuminance(luminance: Float) {
        _preferences.update { it.copy(oledDimLuminance = luminance) }
    }

    override suspend fun setOledDimNightAmber(enabled: Boolean) {
        _preferences.update { it.copy(oledDimNightAmber = enabled) }
    }

    override suspend fun setOledDimHideSeconds(hide: Boolean) {
        _preferences.update { it.copy(oledDimHideSeconds = hide) }
    }

    override suspend fun setActiveTimerFace(faceId: TimerFaceId) {
        _preferences.update { it.copy(activeTimerFace = faceId) }
    }

    override suspend fun setPomodoroFocusMin(minutes: Int) {
        _preferences.update { it.copy(pomodoroFocusMin = minutes) }
    }

    override suspend fun setPomodoroBreakMin(minutes: Int) {
        _preferences.update { it.copy(pomodoroBreakMin = minutes) }
    }

    override suspend fun setPomodoroAutoOvertime(enabled: Boolean) {
        _preferences.update { it.copy(pomodoroAutoOvertime = enabled) }
    }

    override suspend fun setCountdownDefaultMin(minutes: Int) {
        _preferences.update { it.copy(countdownDefaultMin = minutes) }
    }

    override suspend fun setDailyTotalGoalSec(seconds: Int) {
        _preferences.update { it.copy(dailyTotalGoalSec = seconds) }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        _preferences.update { it.copy(hapticsEnabled = enabled) }
    }

    override suspend fun setKeepScreenOnInFocus(enabled: Boolean) {
        _preferences.update { it.copy(keepScreenOnInFocus = enabled) }
    }

    override suspend fun setReduceTransparency(enabled: Boolean) {
        _preferences.update { it.copy(reduceTransparency = enabled) }
    }

    override suspend fun setDynamicColorMode(mode: DynamicColorMode) {
        _preferences.update { it.copy(dynamicColorMode = mode) }
    }

    override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) {
        _preferences.update { it.copy(appearanceMode = mode) }
    }

    override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> =
        _dailyCheckIns.map { it[dayKey.value] }

    override fun observeDailyCheckInsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailyCheckIn>> =
        _dailyCheckIns.map { map ->
            map.values
                .filter { it.studyDayKey.value in startKey.value..endKey.value }
                .sortedBy { it.studyDayKey.value }
        }

    override suspend fun getDailyCheckInsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<DailyCheckIn> =
        _dailyCheckIns.value.values
            .filter { it.studyDayKey.value in startKey.value..endKey.value }
            .sortedBy { it.studyDayKey.value }

    override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) {
        _dailyCheckIns.update { it + (checkIn.studyDayKey.value to checkIn) }
    }

    override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) {
        _dailyCheckIns.update { it - dayKey.value }
    }

    override fun observeCustomSounds(): Flow<List<CustomSound>> = _customSounds

    override suspend fun getCustomSound(soundId: String): CustomSound? =
        _customSounds.value.firstOrNull { it.id == soundId }

    override suspend fun upsertCustomSound(sound: CustomSound) {
        _customSounds.update { current ->
            current.filterNot { it.id == sound.id } + sound
        }
    }

    override suspend fun deleteCustomSound(soundId: String) {
        _customSounds.update { current -> current.filterNot { it.id == soundId } }
    }

    override suspend fun scheduleChapterTodos(subjectId: String, plannedItems: List<PlannedChapterItem>): List<Todo> = emptyList()
    override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> =
        _sessions.map { list -> list.filter { it.deletedAtMs == null && it.studyDayKey in startKey..endKey } }
    override suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession> =
        _sessions.value.filter { it.deletedAtMs == null && it.studyDayKey in startKey..endKey }
    override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> =
        _sessions.map { list -> list.filter { it.deletedAtMs == null }.sortedByDescending { it.startUtcMs }.take(limit) }

    override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean {
        var updated = false
        _sessions.update { list ->
            list.map { session ->
                if (session.id == sessionId) {
                    updated = true
                    session.copy(focusFeel = focusFeel)
                } else {
                    session
                }
            }
        }
        return updated
    }
    override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun setFlowtimeBreakDivisor(divisor: Int) { _preferences.update { it.copy(flowtimeBreakDivisor = divisor) } }
    override suspend fun setForgivingGraceDaysPerWeek(days: Int) { _preferences.update { it.copy(forgivingGraceDaysPerWeek = days) } }
    override suspend fun setWeeklyTargetDays(days: Int) { _preferences.update { it.copy(weeklyTargetDays = days) } }
    override suspend fun setAudioCuesEnabled(enabled: Boolean) { _preferences.update { it.copy(audioCuesEnabled = enabled) } }
    override suspend fun setWarningCueBeforeEndSec(seconds: Int) { _preferences.update { it.copy(warningCueBeforeEndSec = seconds) } }
    override suspend fun setSelectedAmbientSoundId(soundId: String?) { _preferences.update { it.copy(selectedAmbientSoundId = soundId) } }
    override suspend fun setAmbientVolume(volume: Float) { _preferences.update { it.copy(ambientVolume = volume) } }
    override suspend fun setWallpaperPath(path: String?) { _preferences.update { it.copy(wallpaperPath = path) } }
    override suspend fun setWallpaperScrimAlpha(alpha: Float) { _preferences.update { it.copy(wallpaperScrimAlpha = alpha) } }
    override suspend fun setAutoBackupTreeUri(treeUri: String?) { _preferences.update { it.copy(autoBackupTreeUri = treeUri) } }
    override suspend fun setAutoBackupFrequencyDays(days: Int) { _preferences.update { it.copy(autoBackupFrequencyDays = days) } }
    override suspend fun setLastAutoBackupUtcMs(utcMs: Long) { _preferences.update { it.copy(lastAutoBackupUtcMs = utcMs) } }
    override suspend fun setLastStudiedSubjectId(subjectId: String?) { _preferences.update { it.copy(lastStudiedSubjectId = subjectId) } }
    override suspend fun setCalendarIcalFeedUrl(url: String?) { _preferences.update { it.copy(calendarIcalFeedUrl = url) } }

    override fun observeActiveHabits(): Flow<List<Habit>> = MutableStateFlow(emptyList())
    override fun observeArchivedHabits(): Flow<List<Habit>> = MutableStateFlow(emptyList())
    override fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>> = MutableStateFlow(emptyList())
    override suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog> = emptyList()
    override suspend fun upsertHabit(habit: Habit) = Unit
    override suspend fun setHabitArchived(habitId: String, archived: Boolean) = Unit
    override suspend fun deleteHabit(habitId: String) = Unit
    override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int = 0
    override suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String?) = Unit
    override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> =
        _rollups.map { list ->
            list.filter { it.studyDayKey in startKey..endKey }
                .groupBy { it.studyDayKey }
                .mapValues { (_, items) -> items.sumOf { it.totalActiveMs } }
        }
    override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> =
        _rollups.value.filter { it.studyDayKey in startKey..endKey }
            .groupBy { it.studyDayKey }
            .mapValues { (_, items) -> items.sumOf { it.totalActiveMs } }

    // TimerPersistencePort

    override suspend fun getUserPreferences(): UserPreferences = _preferences.value

    override suspend fun getSubject(subjectId: String): Subject? =
        _subjects.value.firstOrNull { it.id == subjectId }

    override suspend fun loadActiveTimer(): ActiveTimerSnapshot? = activeSnapshot

    override suspend fun saveActiveTimer(state: ActiveTimerState, pauses: List<ActivePauseRecord>) {
        activeSnapshot = ActiveTimerSnapshot(state = state, pauses = pauses)
    }

    override suspend fun updateActiveCheckpoint(
        lastCheckpointUtcMs: Long,
        lastCheckpointElapsedMs: Long,
        currentBlockMs: Long,
        longestBlockMs: Long,
    ) {
        val current = activeSnapshot ?: return
        activeSnapshot = current.copy(
            state = current.state.copy(
                lastCheckpointUtcMs = lastCheckpointUtcMs,
                lastCheckpointElapsedMs = lastCheckpointElapsedMs,
                currentBlockMs = currentBlockMs,
                longestBlockMs = longestBlockMs,
            ),
        )
    }

    override suspend fun markShutdownDetected(shutdownUtcMs: Long) {
        val current = activeSnapshot ?: return
        activeSnapshot = current.copy(
            state = current.state.copy(shutdownDetectedUtcMs = shutdownUtcMs),
        )
    }

    override suspend fun clearActiveTimer() {
        activeSnapshot = null
    }

    override suspend fun commitFinalizedSessions(
        sessions: List<StudySession>,
        pauses: List<SessionPause>,
        tagIdsBySessionId: Map<String, List<String>>,
        affectedDayKeys: Set<Int>,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
        clearActiveTimer: Boolean,
        nextActiveTimer: ActiveTimerSnapshot?,
    ) {
        _sessions.update { existing ->
            val newIds = sessions.map { it.id }.toSet()
            existing.filterNot { it.id in newIds } + sessions
        }
        rebuildRollupsForDays(affectedDayKeys, nowUtcMs)
        activeSnapshot = when {
            nextActiveTimer != null -> nextActiveTimer
            clearActiveTimer -> null
            else -> activeSnapshot
        }
    }

    override suspend fun rollbackSessionsAndRestoreActive(
        sessionIdsToRollback: List<String>,
        affectedDayKeys: Set<Int>,
        restoredActiveTimer: ActiveTimerSnapshot,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
    ) {
        val rollbackSet = sessionIdsToRollback.toSet()
        _sessions.update { existing ->
            existing.map { s ->
                if (s.id in rollbackSet) s.copy(deletedAtMs = nowUtcMs) else s
            }
        }
        rebuildRollupsForDays(affectedDayKeys, nowUtcMs)
        activeSnapshot = restoredActiveTimer
    }

    private fun rebuildRollupsForDays(affectedDayKeys: Set<Int>, nowUtcMs: Long) {
        _rollups.update { existing ->
            val untouched = existing.filterNot { it.studyDayKey.value in affectedDayKeys }
            val activeSessions = _sessions.value.filter {
                it.deletedAtMs == null && it.studyDayKey.value in affectedDayKeys
            }
            val recomputed = activeSessions
                .groupBy { it.studyDayKey to it.subjectId }
                .map { (key, list) ->
                    DailySubjectRollup(
                        studyDayKey = key.first,
                        subjectId = key.second,
                        totalActiveMs = list.sumOf { it.activeDurationMs },
                        totalPausedMs = list.sumOf { it.pausedDurationMs },
                        sessionCount = list.size,
                        pauseCount = list.sumOf { it.pauseCount },
                        segmentCount = list.size,
                        longestUninterruptedMs = list.maxOf { it.longestUninterruptedMs },
                        deepWorkMs25m = list.filter { it.longestUninterruptedMs >= 1_500_000L }
                            .sumOf { it.activeDurationMs },
                        deepWorkMs45m = list.filter { it.longestUninterruptedMs >= 2_700_000L }
                            .sumOf { it.activeDurationMs },
                        microUnder10Ms = list.filter { it.activeDurationMs < 600_000L }
                            .sumOf { it.activeDurationMs },
                        firstStartUtcMs = list.minOf { it.startUtcMs },
                        lastEndUtcMs = list.maxOf { it.endUtcMs },
                        updatedAtMs = nowUtcMs,
                    )
                }
            untouched + recomputed
        }
    }
}
