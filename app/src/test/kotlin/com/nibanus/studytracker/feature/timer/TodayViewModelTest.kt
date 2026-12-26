package com.nibanus.studytracker.feature.timer

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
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
        val viewModel = TodayViewModel(
            repository = store,
            timerEngine = timerEngine,
            clock = clock,
        )
        return Fixture(clock, store, timerEngine, viewModel)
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
    fun selectMode_appliesPomodoroTargetWhenStartingSession() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.selectMode(TimerMode.POMODORO)
        f.viewModel.onSubjectPlayPause(mathSubject.id)
        runCurrent()

        val live = f.viewModel.liveTimerState.value
        assertThat(live.mode).isEqualTo(TimerMode.POMODORO)
        assertThat(live.targetDurationMs).isEqualTo(25L * 60_000L)
        assertThat(live.status).isEqualTo(TimerStatus.RUNNING)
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
) : StudyTrackerRepository, TimerPersistencePort {

    private val _preferences = MutableStateFlow(UserPreferences())
    private val _subjects = MutableStateFlow(initialSubjects)
    private val _sessions = MutableStateFlow<List<StudySession>>(emptyList())
    private val _rollups = MutableStateFlow<List<DailySubjectRollup>>(emptyList())
    private var activeSnapshot: ActiveTimerSnapshot? = null

    override val preferences: Flow<UserPreferences> = _preferences

    fun currentSubjects(): List<Subject> = _subjects.value

    fun savedSessionsFor(subjectId: String): List<StudySession> =
        _sessions.value.filter { it.subjectId == subjectId && it.deletedAtMs == null }

    fun seedRollup(rollup: DailySubjectRollup) {
        _rollups.update { existing ->
            existing.filterNot {
                it.studyDayKey == rollup.studyDayKey && it.subjectId == rollup.subjectId
            } + rollup
        }
    }

    // StudyTrackerRepository

    override fun observeActiveSubjects(): Flow<List<Subject>> =
        _subjects.map { list ->
            list.filter { !it.isArchived && it.deletedAtMs == null }
                .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        }

    override fun observeAllSubjects(): Flow<List<Subject>> = _subjects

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

    override suspend fun nextSubjectSortOrder(): Int =
        (_subjects.value.maxOfOrNull { it.sortOrder } ?: -1) + 1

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
