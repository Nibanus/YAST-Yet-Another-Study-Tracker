package com.nibanus.studytracker.core.timer

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineTest {

    private fun utcMs(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = ZoneId.of("UTC"),
    ): Long = LocalDateTime.of(year, month, day, hour, minute, second)
        .atZone(zoneId)
        .toInstant()
        .toEpochMilli()

    private fun TestScope.createEngine(
        initialWallUtcMs: Long = utcMs(2026, 12, 26, 10, 0, 0),
        zoneId: ZoneId = ZoneId.of("UTC"),
        preferences: UserPreferences = UserPreferences(),
        bootCount: Int = 1,
        serviceController: TimerServiceController = NoOpTimerServiceController,
    ): EngineFixture {
        val clock = FakeMonotonicClock(
            scheduler = testScheduler,
            initialElapsedMs = 10_000L,
            initialWallUtcMs = initialWallUtcMs,
            zoneId = zoneId,
        )
        val boot = FakeBootCountProvider(bootCount = bootCount)
        val persistence = InMemoryTimerPersistencePort(preferences = preferences)
        val engine = TimerEngine(
            clock = clock,
            bootCountProvider = boot,
            persistence = persistence,
            serviceController = serviceController,
            engineScope = backgroundScope,
        )
        return EngineFixture(engine, clock, boot, persistence)
    }

    private data class EngineFixture(
        val engine: TimerEngine,
        val clock: FakeMonotonicClock,
        val boot: FakeBootCountProvider,
        val persistence: InMemoryTimerPersistencePort,
    )

    // -------------------------------------------------------------------------
    // 1. Stopwatch lifecycle + Zero-polling StateFlow guarantee
    // -------------------------------------------------------------------------

    @Test
    fun stopwatchStartAdvancePauseResumeStop_savesSessionRebuildsRollup_andNeverPollsStateFlow() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.liveState.test {
                assertThat(awaitItem()).isEqualTo(LiveTimerState.IDLE)

                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.MATH_ID,
                    mode = TimerMode.STOPWATCH,
                    subTopicId = "sub-1",
                    todoId = "todo-1",
                    tagIds = listOf("tag-a", "tag-b"),
                )
                val running = awaitItem()
                assertThat(running.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(running.subjectName).isEqualTo("Mathematics")
                assertThat(running.subjectColorSlot).isEqualTo(0)

                // Advance 5 full minutes: heartbeats fire (5x), but StateFlow emits ZERO ticks!
                advanceTimeBy(300_000L)
                runCurrent()
                expectNoEvents()
                assertThat(f.persistence.checkpointWriteCount).isEqualTo(5)
                assertThat(running.computeActiveElapsedMs(f.clock.elapsedRealtimeMs())).isEqualTo(300_000L)

                f.engine.pause(PauseReason.PHONE_CALL)
                val paused = awaitItem()
                assertThat(paused.status).isEqualTo(TimerStatus.PAUSED)
                assertThat(paused.accumulatedActiveMs).isEqualTo(300_000L)
                assertThat(paused.pauseStartedElapsedMs).isNotNull()

                // Pause 30 seconds (> 15s grace -> interrupting pause)
                advanceTimeBy(30_000L)
                runCurrent()
                expectNoEvents()
                assertThat(paused.computeActiveElapsedMs(f.clock.elapsedRealtimeMs())).isEqualTo(300_000L)
                assertThat(paused.computeCurrentPauseMs(f.clock.elapsedRealtimeMs())).isEqualTo(30_000L)

                f.engine.resume()
                val resumed = awaitItem()
                assertThat(resumed.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(resumed.pauseStartedElapsedMs).isNull()
                assertThat(resumed.accumulatedPausedMs).isEqualTo(30_000L)

                // Study 2 more minutes
                advanceTimeBy(120_000L)
                runCurrent()
                expectNoEvents()

                val stopResult = f.engine.stop()
                assertThat(awaitItem()).isEqualTo(LiveTimerState.IDLE)
                cancelAndIgnoreRemainingEvents()

                assertThat(stopResult).isInstanceOf(StopSessionResult.Saved::class.java)
                val saved = stopResult as StopSessionResult.Saved
                assertThat(saved.totalActiveMs).isEqualTo(420_000L)
                assertThat(saved.sessions).hasSize(1)

                val session = saved.sessions.single()
                assertThat(session.subjectId).isEqualTo(InMemoryTimerPersistencePort.MATH_ID)
                assertThat(session.subTopicId).isEqualTo("sub-1")
                assertThat(session.todoId).isEqualTo("todo-1")
                assertThat(session.activeDurationMs).isEqualTo(420_000L)
                assertThat(session.pausedDurationMs).isEqualTo(30_000L)
                assertThat(session.pauseCount).isEqualTo(1)
                assertThat(session.longestUninterruptedMs).isEqualTo(300_000L)
                assertThat(session.studyDayKey).isEqualTo(StudyDayKey(20261226))
                assertThat(f.persistence.savedPauses).hasSize(1)
                assertThat(f.persistence.savedPauses.single().reason).isEqualTo(PauseReason.PHONE_CALL)
                assertThat(f.persistence.savedTagsBySessionId[session.id]).containsExactly("tag-a", "tag-b")
                assertThat(f.persistence.rebuiltDayKeyBatches).containsExactly(setOf(20261226))
                assertThat(f.persistence.activeSnapshot).isNull()
            }
        }

    // -------------------------------------------------------------------------
    // 2. <15s auto-discard & exact 15s save boundary & discardOverride
    // -------------------------------------------------------------------------

    @Test
    fun stopBelowMinimumDiscardThreshold_autoDiscardsWithoutSavingOrRebuildingRollups() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(14_999L)
            runCurrent()

            val result = f.engine.stop()
            assertThat(result).isInstanceOf(StopSessionResult.Discarded::class.java)
            val discarded = result as StopSessionResult.Discarded
            assertThat(discarded.reason).isEqualTo(DiscardReason.BELOW_MINIMUM_DURATION)
            assertThat(discarded.elapsedActiveMs).isEqualTo(14_999L)
            assertThat(f.persistence.savedSessions).isEmpty()
            assertThat(f.persistence.rebuiltDayKeyBatches).isEmpty()
            assertThat(f.persistence.activeSnapshot).isNull()
            assertThat(f.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
        }

    @Test
    fun stopAtExact15sSaves_andDiscardOverrideDiscardsLongSession() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(15_000L)
            runCurrent()
            val savedResult = f.engine.stop()
            assertThat(savedResult).isInstanceOf(StopSessionResult.Saved::class.java)
            assertThat((savedResult as StopSessionResult.Saved).totalActiveMs).isEqualTo(15_000L)

            f.engine.start(InMemoryTimerPersistencePort.CS_ID)
            advanceTimeBy(60_000L)
            runCurrent()
            val overrideResult = f.engine.stop(discardOverride = true)
            assertThat(overrideResult).isInstanceOf(StopSessionResult.Discarded::class.java)
            assertThat((overrideResult as StopSessionResult.Discarded).reason)
                .isEqualTo(DiscardReason.USER_DISCARDED)
            assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
        }

    // -------------------------------------------------------------------------
    // 3. <=15s pause merge grace vs >15s pause split
    // -------------------------------------------------------------------------

    @Test
    fun pauseAtOrUnder15sGrace_mergesUninterruptedBlockWithoutInflatingActiveTime() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(30_000L)
            runCurrent()

            f.engine.pause()
            advanceTimeBy(15_000L) // Exact 15s grace boundary -> MUST merge
            runCurrent()

            f.engine.resume()
            advanceTimeBy(30_000L)
            runCurrent()

            val saved = f.engine.stop() as StopSessionResult.Saved
            val session = saved.sessions.single()
            assertThat(session.activeDurationMs).isEqualTo(60_000L)
            assertThat(session.pausedDurationMs).isEqualTo(15_000L)
            assertThat(session.pauseCount).isEqualTo(0)
            assertThat(session.longestUninterruptedMs).isEqualTo(60_000L)
            // Lossless pause history preserved even when merged for deep-work continuity
            assertThat(f.persistence.savedPauses).hasSize(1)
            assertThat(f.persistence.savedPauses.single().durationMs).isEqualTo(15_000L)
        }

    @Test
    fun pauseOver15sGrace_splitsUninterruptedBlockAndIncrementsPauseCount() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(30_000L)
            runCurrent()

            f.engine.pause()
            advanceTimeBy(15_001L) // 1ms past 15s grace -> MUST split
            runCurrent()

            f.engine.resume()
            advanceTimeBy(45_000L)
            runCurrent()

            val saved = f.engine.stop() as StopSessionResult.Saved
            val session = saved.sessions.single()
            assertThat(session.activeDurationMs).isEqualTo(75_000L)
            assertThat(session.pausedDurationMs).isEqualTo(15_001L)
            assertThat(session.pauseCount).isEqualTo(1)
            assertThat(session.longestUninterruptedMs).isEqualTo(45_000L)
        }

    // -------------------------------------------------------------------------
    // 4. Atomic switchSubject + undoSwitch (saved AND discarded old sessions)
    // -------------------------------------------------------------------------

    @Test
    fun switchSubject_commitsOldSessionAtomicallyWithZeroGap_andUndoRestoresSessionAndRollups() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(60_000L)
            runCurrent()

            val switchResult = f.engine.switchSubject(InMemoryTimerPersistencePort.CS_ID)
            val savedOld = switchResult.previousStopResult as StopSessionResult.Saved
            val oldSession = savedOld.sessions.single()
            assertThat(oldSession.subjectId).isEqualTo(InMemoryTimerPersistencePort.MATH_ID)
            assertThat(oldSession.activeDurationMs).isEqualTo(60_000L)
            assertThat(switchResult.newState.subjectId).isEqualTo(InMemoryTimerPersistencePort.CS_ID)
            // Exact 0ms timestamp handoff between Subject A end and Subject B start
            assertThat(switchResult.newState.sessionStartUtcMs).isEqualTo(oldSession.endUtcMs)
            assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
            assertThat(f.persistence.rebuiltDayKeyBatches).hasSize(1)

            val token = switchResult.undoToken!!
            // User notices accidental switch 4 seconds later and taps Undo!
            advanceTimeBy(4_000L)
            runCurrent()

            val undone = f.engine.undoSwitch(token)
            assertThat(undone).isTrue()
            // Old session rolled back (soft-deleted) + day rollup rebuilt cleanly
            assertThat(f.persistence.activeNonDeletedSessions()).isEmpty()
            assertThat(f.persistence.rebuiltDayKeyBatches).hasSize(2)
            assertThat(f.engine.liveState.value.subjectId).isEqualTo(InMemoryTimerPersistencePort.MATH_ID)
            // Seamless continuation: 60s + 4s = 64s with zero lost seconds
            assertThat(f.engine.liveState.value.computeActiveElapsedMs(f.clock.elapsedRealtimeMs()))
                .isEqualTo(64_000L)

            // Reusing the same token must safely fail
            assertThat(f.engine.undoSwitch(token)).isFalse()

            // Continue 16s more and stop -> commits single clean 80s Math session
            advanceTimeBy(16_000L)
            runCurrent()
            val finalStop = f.engine.stop() as StopSessionResult.Saved
            assertThat(finalStop.totalActiveMs).isEqualTo(80_000L)
            assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
            assertThat(f.persistence.activeNonDeletedSessions().single().activeDurationMs).isEqualTo(80_000L)
        }

    @Test
    fun switchSubjectWhenOldDiscarded_undoRestoresShortSessionSoContinuingSavesIt() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(10_000L) // < 15s
            runCurrent()

            val switchResult = f.engine.switchSubject(InMemoryTimerPersistencePort.CS_ID)
            assertThat(switchResult.previousStopResult).isInstanceOf(StopSessionResult.Discarded::class.java)
            assertThat(f.persistence.savedSessions).isEmpty()

            val token = switchResult.undoToken!!
            advanceTimeBy(2_000L)
            runCurrent()

            assertThat(f.engine.undoSwitch(token)).isTrue()
            assertThat(f.engine.liveState.value.subjectId).isEqualTo(InMemoryTimerPersistencePort.MATH_ID)

            // Study 8s more -> total 20s >= 15s -> saves cleanly!
            advanceTimeBy(8_000L)
            runCurrent()
            val saved = f.engine.stop() as StopSessionResult.Saved
            assertThat(saved.totalActiveMs).isEqualTo(20_000L)
        }

    // -------------------------------------------------------------------------
    // 5. Pomodoro focus -> automatic OVERTIME + break cycle
    // -------------------------------------------------------------------------

    @Test
    fun pomodoroAutoOvertime_transitionsAtTarget_commitsOvertimeOnStartBreak_andCompletesBreakWithoutSavingStudy() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                preferences = UserPreferences(
                    pomodoroFocusMin = 25,
                    pomodoroBreakMin = 5,
                    pomodoroAutoOvertime = true,
                ),
            )

            f.engine.events.test {
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.CS_ID,
                    mode = TimerMode.POMODORO,
                )
                assertThat(f.engine.liveState.value.targetDurationMs).isEqualTo(25 * 60_000L)
                assertThat(f.engine.liveState.value.isOvertime).isFalse()

                // Advance to exact 25m -> WarningBeforeEnd at 24m, then automatic OVERTIME at 25m
                advanceTimeBy(25 * 60_000L)
                runCurrent()

                val focusWarning = awaitItem() as TimerEvent.WarningBeforeEnd
                assertThat(focusWarning.isBreak).isFalse()
                assertThat(focusWarning.remainingMs).isEqualTo(60_000L)

                val overtimeEvent = awaitItem()
                assertThat(overtimeEvent).isInstanceOf(TimerEvent.OvertimeStarted::class.java)
                assertThat(f.engine.liveState.value.status).isEqualTo(TimerStatus.OVERTIME)
                assertThat(f.engine.liveState.value.isOvertime).isTrue()

                // Keep studying 3 minutes into overtime
                advanceTimeBy(3 * 60_000L)
                runCurrent()
                assertThat(f.engine.liveState.value.computeActiveElapsedMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(28 * 60_000L)
                assertThat(f.engine.liveState.value.computeOvertimeMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(3 * 60_000L)
                assertThat(f.engine.liveState.value.computeDisplayRemainingMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(0L)

                // Start 5m break -> commits 28m focus session (3m overtime) and enters break
                val breakState = f.engine.startBreak()
                assertThat(breakState.isBreak).isTrue()
                assertThat(breakState.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(breakState.pomodoroCycleIndex).isEqualTo(1)
                assertThat(breakState.targetDurationMs).isEqualTo(5 * 60_000L)

                val savedFocus = f.persistence.activeNonDeletedSessions().single()
                assertThat(savedFocus.activeDurationMs).isEqualTo(28 * 60_000L)
                assertThat(savedFocus.overtimeMs).isEqualTo(3 * 60_000L)

                // Advance 2m into break -> active study elapsed must remain 0L!
                advanceTimeBy(2 * 60_000L)
                runCurrent()
                assertThat(breakState.computeActiveElapsedMs(f.clock.elapsedRealtimeMs())).isEqualTo(0L)
                assertThat(breakState.computeDisplayRemainingMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(3 * 60_000L)

                // Finish break early and start next focus cycle -> cycle index preserved, no extra session
                val nextFocus = f.engine.finishBreak(startNextFocus = true)
                assertThat(nextFocus.isBreak).isFalse()
                assertThat(nextFocus.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(nextFocus.pomodoroCycleIndex).isEqualTo(1)
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)

                // Now start break again (discards 0s focus) and let full 5m break auto-complete
                f.engine.startBreak(breakDurationMs = 5 * 60_000L)
                advanceTimeBy(5 * 60_000L)
                runCurrent()

                val breakWarning = awaitItem() as TimerEvent.WarningBeforeEnd
                assertThat(breakWarning.isBreak).isTrue()
                assertThat(breakWarning.remainingMs).isEqualTo(60_000L)

                val breakDone = awaitItem()
                assertThat(breakDone).isInstanceOf(TimerEvent.BreakCompleted::class.java)
                assertThat(f.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // -------------------------------------------------------------------------
    // 6. Countdown completion & optional Countdown overtime
    // -------------------------------------------------------------------------

    @Test
    fun countdownCompletesCleanlyAtZero_andOptionalOvertimeContinuesCounting() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.events.test {
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.LIT_ID,
                    mode = TimerMode.COUNTDOWN,
                    targetDurationMs = 10 * 60_000L,
                )

                advanceTimeBy(4 * 60_000L)
                runCurrent()
                assertThat(f.engine.liveState.value.computeDisplayRemainingMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(6 * 60_000L)

                advanceTimeBy(6 * 60_000L)
                runCurrent()

                val countdownWarning = awaitItem() as TimerEvent.WarningBeforeEnd
                assertThat(countdownWarning.isBreak).isFalse()
                assertThat(countdownWarning.remainingMs).isEqualTo(60_000L)

                val completed = awaitItem() as TimerEvent.TargetCompleted
                assertThat(completed.mode).isEqualTo(TimerMode.COUNTDOWN)
                assertThat(f.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                val saved = completed.stopResult as StopSessionResult.Saved
                assertThat(saved.totalActiveMs).isEqualTo(10 * 60_000L)
                assertThat(saved.sessions.single().overtimeMs).isEqualTo(0L)

                // Now start Countdown with optional overtime enabled
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.LIT_ID,
                    mode = TimerMode.COUNTDOWN,
                    targetDurationMs = 60_000L,
                    allowOvertime = true,
                )
                advanceTimeBy(60_000L)
                runCurrent()
                assertThat(awaitItem()).isInstanceOf(TimerEvent.OvertimeStarted::class.java)
                assertThat(f.engine.liveState.value.status).isEqualTo(TimerStatus.OVERTIME)

                advanceTimeBy(20_000L)
                runCurrent()
                val overtimeSaved = f.engine.stop() as StopSessionResult.Saved
                assertThat(overtimeSaved.sessions.single().activeDurationMs).isEqualTo(80_000L)
                assertThat(overtimeSaved.sessions.single().overtimeMs).isEqualTo(20_000L)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // -------------------------------------------------------------------------
    // 7. 00:00 Midnight auto-split AND 04:00 Custom day-reset auto-split
    // -------------------------------------------------------------------------

    @Test
    fun midnightDayResetAutoSplit_commitsDay1At0000_andPreservesSplitGroupIdIntoDay2() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 23, 50, 0),
                preferences = UserPreferences(dayResetMinutes = 0),
            )

            f.engine.events.test {
                f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261226))

                // Advance 10m to 00:00:00 -> automatic split fires!
                advanceTimeBy(10 * 60_000L)
                runCurrent()

                val splitEvent = awaitItem() as TimerEvent.DayBoundarySplit
                assertThat(splitEvent.committedDayKeys).containsExactly(StudyDayKey(20261226))
                assertThat(splitEvent.newDayKey).isEqualTo(StudyDayKey(20261227))

                val liveDay2 = f.engine.liveState.value
                assertThat(liveDay2.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(liveDay2.studyDayKey).isEqualTo(StudyDayKey(20261227))
                assertThat(liveDay2.splitGroupId).isEqualTo(splitEvent.splitGroupId)
                assertThat(liveDay2.priorSplitActiveMs).isEqualTo(10 * 60_000L)

                // Day 1 piece already committed and rollup rebuilt
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
                val day1Piece = f.persistence.activeNonDeletedSessions().single()
                assertThat(day1Piece.studyDayKey).isEqualTo(StudyDayKey(20261226))
                assertThat(day1Piece.activeDurationMs).isEqualTo(10 * 60_000L)
                assertThat(day1Piece.splitGroupId).isEqualTo(splitEvent.splitGroupId)

                // Continue 5m into Day 2 and stop
                advanceTimeBy(5 * 60_000L)
                runCurrent()
                assertThat(liveDay2.computeActiveElapsedMs(f.clock.elapsedRealtimeMs())).isEqualTo(5 * 60_000L)
                assertThat(liveDay2.computeContinuousSessionElapsedMs(f.clock.elapsedRealtimeMs()))
                    .isEqualTo(15 * 60_000L)

                val stopResult = f.engine.stop() as StopSessionResult.Saved
                assertThat(stopResult.sessions).hasSize(1)
                val day2Piece = stopResult.sessions.single()
                assertThat(day2Piece.studyDayKey).isEqualTo(StudyDayKey(20261227))
                assertThat(day2Piece.activeDurationMs).isEqualTo(5 * 60_000L)
                assertThat(day2Piece.splitGroupId).isEqualTo(splitEvent.splitGroupId)

                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(2)
                assertThat(f.persistence.rebuiltDayKeyBatches)
                    .containsExactly(setOf(20261226), setOf(20261227))
                    .inOrder()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun custom0400DayResetAutoSplit_splitsAt0400WithSharedSplitGroupId() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 3, 50, 0),
                preferences = UserPreferences(dayResetMinutes = 240), // 04:00 AM
            )

            f.engine.start(InMemoryTimerPersistencePort.CS_ID)
            // 03:50 under 04:00 reset belongs to logical day 2026-12-25!
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261225))

            // Cross 04:00 AM boundary + study 10m into 2026-12-26
            advanceTimeBy(20 * 60_000L)
            runCurrent()

            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261226))
            val splitGroupId = f.engine.liveState.value.splitGroupId
            assertThat(splitGroupId).isNotNull()

            f.engine.stop()

            val allSessions = f.persistence.activeNonDeletedSessions()
            assertThat(allSessions).hasSize(2)
            assertThat(allSessions[0].studyDayKey).isEqualTo(StudyDayKey(20261225))
            assertThat(allSessions[0].activeDurationMs).isEqualTo(10 * 60_000L)
            assertThat(allSessions[0].dayResetMinutes).isEqualTo(240)
            assertThat(allSessions[0].splitGroupId).isEqualTo(splitGroupId)

            assertThat(allSessions[1].studyDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(allSessions[1].activeDurationMs).isEqualTo(10 * 60_000L)
            assertThat(allSessions[1].dayResetMinutes).isEqualTo(240)
            assertThat(allSessions[1].splitGroupId).isEqualTo(splitGroupId)
        }

    // -------------------------------------------------------------------------
    // 8. Wall-clock jump & DST spring-forward / fall-back immunity
    // -------------------------------------------------------------------------

    @Test
    fun manualWallClockBackwardAndForwardJumps_neverCorruptMonotonicDuration() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(10 * 60_000L)
            runCurrent()

            // Jump device wall clock BACKWARD by 2 hours mid-session!
            f.clock.jumpWallClock(-2 * 3_600_000L)
            advanceTimeBy(5 * 60_000L)
            runCurrent()

            // Pause 10s (<=15s grace) while wall clock jumps FORWARD by 5 hours!
            f.engine.pause()
            f.clock.jumpWallClock(5 * 3_600_000L)
            advanceTimeBy(10_000L)
            runCurrent()

            f.engine.resume()
            advanceTimeBy(15 * 60_000L)
            runCurrent()

            val saved = f.engine.stop() as StopSessionResult.Saved
            val session = saved.sessions.single()
            // Exact monotonic sum: 10m + 5m + 15m = 30m; pause = 10s (merged, pauseCount = 0)
            assertThat(session.activeDurationMs).isEqualTo(30 * 60_000L)
            assertThat(session.pausedDurationMs).isEqualTo(10_000L)
            assertThat(session.pauseCount).isEqualTo(0)
            assertThat(session.longestUninterruptedMs).isEqualTo(30 * 60_000L)
        }

    @Test
    fun dstSpringForwardAndFallBack_preserveExactRealElapsedMilliseconds() =
        runTest(StandardTestDispatcher()) {
            val nyZone = ZoneId.of("America/New_York")

            // Spring-forward: 2026-03-08 01:30 EST -> 02:00 jumps to 03:00 EDT; 60 real min ends at 03:30 EDT.
            val spring = createEngine(
                initialWallUtcMs = utcMs(2026, 3, 8, 1, 30, 0, nyZone),
                zoneId = nyZone,
            )
            spring.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(60 * 60_000L)
            runCurrent()
            val springSaved = spring.engine.stop() as StopSessionResult.Saved
            assertThat(springSaved.totalActiveMs).isEqualTo(60 * 60_000L)

            // Fall-back: 2026-11-01 01:30 EDT -> 02:00 falls back to 01:00 EST; 60 real min ends at 01:30 EST.
            val fall = createEngine(
                initialWallUtcMs = utcMs(2026, 11, 1, 1, 30, 0, nyZone),
                zoneId = nyZone,
            )
            fall.engine.start(InMemoryTimerPersistencePort.CS_ID)
            advanceTimeBy(60 * 60_000L)
            runCurrent()
            val fallSaved = fall.engine.stop() as StopSessionResult.Saved
            assertThat(fallSaved.totalActiveMs).isEqualTo(60 * 60_000L)
        }

    // -------------------------------------------------------------------------
    // 9. Reboot recovery (BOOT_COUNT mismatch, clean shutdown, same-boot restart)
    // -------------------------------------------------------------------------

    @Test
    fun abruptRebootOvernight_capsAtLastHeartbeat_zeroPhantomHours_andRebuildsRollups() =
        runTest(StandardTestDispatcher()) {
            val serviceController = RecordingTimerServiceController()
            val f = createEngine(bootCount = 10, serviceController = serviceController)

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            // Study 3m 25s -> 3 WAL heartbeats written at 60s, 120s, 180s
            advanceTimeBy(205_000L)
            runCurrent()
            assertThat(f.persistence.checkpointWriteCount).isEqualTo(3)

            // Sudden battery death & device stays off for 10 hours, then reboots (bootCount 10 -> 11)
            f.clock.simulateReboot(downtimeWallMs = 10 * 3_600_000L, postBootElapsedMs = 3_000L)
            f.boot.bootCount = 11

            // New engine instance created after reboot (cold process)
            val postBootEngine = TimerEngine(
                clock = f.clock,
                bootCountProvider = f.boot,
                persistence = f.persistence,
                serviceController = serviceController,
                engineScope = backgroundScope,
            )
            val syncCallsBeforeRecovery = serviceController.syncedStates.size

            val recovery = postBootEngine.recoverOnStartupOrBoot()
            assertThat(recovery).isNotNull()
            assertThat(recovery!!.outcome).isEqualTo(BootRecoveryOutcome.FINALIZED_AFTER_REBOOT)
            assertThat(recovery.wasCleanShutdown).isFalse()
            assertThat(recovery.shouldNotifyUser).isTrue()
            // Strictly capped at 3rd 60s heartbeat (180s) — ZERO 10-hour phantom log!
            assertThat(recovery.recoveredActiveMs).isEqualTo(180_000L)
            assertThat(recovery.savedSessions).hasSize(1)
            assertThat(recovery.savedSessions.single().activeDurationMs).isEqualTo(180_000L)

            assertThat(f.persistence.activeSnapshot).isNull()
            assertThat(f.persistence.rebuiltDayKeyBatches).containsExactly(setOf(20261226))
            assertThat(postBootEngine.liveState.value).isEqualTo(LiveTimerState.IDLE)
            // NEVER calls syncService / startForegroundService during reboot recovery!
            assertThat(serviceController.syncedStates.size).isEqualTo(syncCallsBeforeRecovery)
        }

    @Test
    fun cleanDeviceShutdownAndReboot_recoversExactSecondsUpToShutdown() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(bootCount = 5)

            f.engine.start(InMemoryTimerPersistencePort.CS_ID)
            advanceTimeBy(205_000L) // 3m 25s
            runCurrent()

            // Android delivers ACTION_SHUTDOWN right before power-off
            f.engine.onDeviceShutdown()

            // Phone stays powered off for 8 hours, then boots (bootCount 5 -> 6)
            f.clock.simulateReboot(downtimeWallMs = 8 * 3_600_000L, postBootElapsedMs = 2_000L)
            f.boot.bootCount = 6

            val postBootEngine = TimerEngine(
                clock = f.clock,
                bootCountProvider = f.boot,
                persistence = f.persistence,
                serviceController = NoOpTimerServiceController,
                engineScope = backgroundScope,
            )

            val recovery = postBootEngine.recoverOnStartupOrBoot()!!
            assertThat(recovery.outcome).isEqualTo(BootRecoveryOutcome.FINALIZED_AFTER_REBOOT)
            assertThat(recovery.wasCleanShutdown).isTrue()
            assertThat(recovery.recoveredActiveMs).isEqualTo(205_000L)
            assertThat(f.persistence.activeSnapshot).isNull()
        }

    @Test
    fun sameBootProcessDeath_resumesLosslesslyInMemoryWithZeroLostSeconds() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(bootCount = 7)

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(90_000L)
            runCurrent()

            // Simulate OEM process kill while timer keeps running for 45 more seconds (NO reboot)
            val revivedEngine = TimerEngine(
                clock = f.clock,
                bootCountProvider = f.boot,
                persistence = f.persistence,
                serviceController = NoOpTimerServiceController,
                engineScope = backgroundScope,
            )
            advanceTimeBy(45_000L)
            runCurrent()

            val recovery = revivedEngine.recoverOnStartupOrBoot()!!
            assertThat(recovery.outcome).isEqualTo(BootRecoveryOutcome.RESUMED_IN_MEMORY)
            assertThat(recovery.wasRebootRecovery).isFalse()
            assertThat(recovery.shouldNotifyUser).isFalse()
            assertThat(recovery.recoveredActiveMs).isEqualTo(135_000L)
            assertThat(revivedEngine.liveState.value.status).isEqualTo(TimerStatus.RUNNING)
            assertThat(revivedEngine.liveState.value.computeActiveElapsedMs(f.clock.elapsedRealtimeMs()))
                .isEqualTo(135_000L)

            val stopResult = revivedEngine.stop() as StopSessionResult.Saved
            assertThat(stopResult.totalActiveMs).isEqualTo(135_000L)
        }

    // -------------------------------------------------------------------------
    // 10. LiveTimerState pure calculation helpers
    // -------------------------------------------------------------------------

    @Test
    fun liveTimerStatePureHelpers_computeElapsedRemainingOvertimeProgressAndClampSkew() {
        val state = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.POMODORO,
            anchorElapsedMs = 5_000L,
            accumulatedActiveMs = 10_000L,
            targetDurationMs = 60_000L,
            isBreak = false,
            isOvertime = false,
        )

        // Negative clock skew clamps cleanly to accumulatedActiveMs
        assertThat(state.computeActiveElapsedMs(4_000L)).isEqualTo(10_000L)
        assertThat(state.computeActiveElapsedMs(25_000L)).isEqualTo(30_000L)
        assertThat(state.computeDisplayRemainingMs(25_000L)).isEqualTo(30_000L)
        assertThat(state.computeProgressFraction(25_000L)).isWithin(0.001f).of(0.5f)
        assertThat(state.computeOvertimeMs(25_000L)).isEqualTo(0L)

        // Past target
        assertThat(state.computeDisplayRemainingMs(70_000L)).isEqualTo(0L)
        assertThat(state.computeOvertimeMs(70_000L)).isEqualTo(15_000L)
        assertThat(state.computeProgressFraction(70_000L)).isEqualTo(1f)
    }

    @Test
    fun pomodoroWithAutoOvertimeDisabled_autoCompletesAtExactTarget() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                preferences = UserPreferences(
                    pomodoroFocusMin = 25,
                    pomodoroBreakMin = 5,
                    pomodoroAutoOvertime = false,
                ),
            )

            f.engine.events.test {
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.MATH_ID,
                    mode = TimerMode.POMODORO,
                )
                advanceTimeBy(25 * 60_000L)
                runCurrent()

                assertThat(awaitItem()).isInstanceOf(TimerEvent.WarningBeforeEnd::class.java)
                val completed = awaitItem() as TimerEvent.TargetCompleted
                assertThat(completed.mode).isEqualTo(TimerMode.POMODORO)
                val saved = completed.stopResult as StopSessionResult.Saved
                assertThat(saved.totalActiveMs).isEqualTo(25 * 60_000L)
                assertThat(saved.sessions.single().overtimeMs).isEqualTo(0L)
                assertThat(f.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun stopWhilePaused_trimsTrailingOpenPauseAndSavesExactActiveDuration() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(60_000L)
            runCurrent()

            f.engine.pause()
            // User stays paused for 10 minutes then taps Stop without resuming
            advanceTimeBy(10 * 60_000L)
            runCurrent()

            val saved = f.engine.stop() as StopSessionResult.Saved
            val session = saved.sessions.single()
            assertThat(session.activeDurationMs).isEqualTo(60_000L)
            assertThat(session.pausedDurationMs).isEqualTo(0L)
            assertThat(session.pauseCount).isEqualTo(0)
            assertThat(session.endUtcMs - session.startUtcMs).isEqualTo(60_000L)
            assertThat(f.persistence.savedPauses).isEmpty()
        }

    @Test
    fun pauseStraddlingMidnight_splitsCleanlyOnResumeWithSharedSplitGroupId() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 23, 55, 0),
                preferences = UserPreferences(dayResetMinutes = 0),
            )

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            advanceTimeBy(4 * 60_000L) // 23:59:00
            runCurrent()

            f.engine.pause()
            advanceTimeBy(2 * 60_000L) // Paused from 23:59:00 -> 00:01:00 across midnight
            runCurrent()

            f.engine.resume()
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261227))
            val splitGroupId = f.engine.liveState.value.splitGroupId
            assertThat(splitGroupId).isNotNull()

            advanceTimeBy(5 * 60_000L) // Study 5m on Day 2 (00:01:00 -> 00:06:00)
            runCurrent()
            f.engine.stop()

            val sessions = f.persistence.activeNonDeletedSessions()
            assertThat(sessions).hasSize(2)
            assertThat(sessions[0].studyDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(sessions[0].activeDurationMs).isEqualTo(4 * 60_000L)
            assertThat(sessions[0].splitGroupId).isEqualTo(splitGroupId)

            assertThat(sessions[1].studyDayKey).isEqualTo(StudyDayKey(20261227))
            assertThat(sessions[1].activeDurationMs).isEqualTo(5 * 60_000L)
            assertThat(sessions[1].splitGroupId).isEqualTo(splitGroupId)
        }

    // -------------------------------------------------------------------------
    // 11. Concurrent startup recovery guard & mid-session dayResetMinutes sync
    // -------------------------------------------------------------------------

    @Test
    fun recoverOnStartupOrBoot_whenAlreadyLiveInMemory_doesNotClobberPriorSplitOrAllowOvertime() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 23, 55, 0),
                preferences = UserPreferences(dayResetMinutes = 0),
            )

            // Start Countdown with optional allowOvertime = true and cross midnight so priorSplitActiveMs = 5m
            f.engine.start(
                subjectId = InMemoryTimerPersistencePort.MATH_ID,
                mode = TimerMode.COUNTDOWN,
                targetDurationMs = 10 * 60_000L,
                allowOvertime = true,
            )
            advanceTimeBy(6 * 60_000L) // 00:01:00 on Day 2 (5m committed on Day 1, 1m elapsed on Day 2)
            runCurrent()
            assertThat(f.engine.liveState.value.priorSplitActiveMs).isEqualTo(5 * 60_000L)

            // Concurrent startup / FGS recovery call while already running in memory MUST NOT clobber runtime!
            val redundant = f.engine.recoverOnStartupOrBoot()!!
            assertThat(redundant.outcome).isEqualTo(BootRecoveryOutcome.RESUMED_IN_MEMORY)
            assertThat(f.engine.liveState.value.priorSplitActiveMs).isEqualTo(5 * 60_000L)
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261227))

            // Remaining 4m of Countdown target -> must still enter OVERTIME (allowOvertime preserved!)
            advanceTimeBy(4 * 60_000L)
            runCurrent()
            assertThat(f.engine.liveState.value.status).isEqualTo(TimerStatus.OVERTIME)
            assertThat(f.engine.liveState.value.isOvertime).isTrue()
        }

    @Test
    fun onSystemTimeOrTimezoneChanged_syncsDayResetMinutesMidSession_updatesStudyDayKeyAndReschedulesSplit() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 2, 30, 0),
                preferences = UserPreferences(dayResetMinutes = 0),
            )

            f.engine.start(InMemoryTimerPersistencePort.MATH_ID)
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261226))

            // 15 minutes in (02:45), user switches Day-Reset Hour to 04:00 (240m) in Settings
            advanceTimeBy(15 * 60_000L)
            runCurrent()
            f.persistence.preferences = f.persistence.preferences.copy(dayResetMinutes = 240)
            f.engine.onSystemTimeOrTimezoneChanged()

            // Active timer immediately reflects logical day 20261225 and persisted dayResetMinutes = 240
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261225))
            assertThat(f.persistence.activeSnapshot!!.state.dayResetMinutes).isEqualTo(240)

            // Advance 85 minutes (02:45 -> 04:10) -> auto-splits cleanly at 04:00!
            advanceTimeBy(85 * 60_000L)
            runCurrent()
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
            assertThat(f.persistence.activeNonDeletedSessions().single().studyDayKey)
                .isEqualTo(StudyDayKey(20261225))
            assertThat(f.persistence.activeNonDeletedSessions().single().activeDurationMs)
                .isEqualTo(90 * 60_000L)

            f.engine.stop()
            val all = f.persistence.activeNonDeletedSessions()
            assertThat(all).hasSize(2)
            assertThat(all[1].studyDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(all[1].activeDurationMs).isEqualTo(10 * 60_000L)
            assertThat(all[0].splitGroupId).isEqualTo(all[1].splitGroupId)
        }

    @Test
    fun onSystemTimeOrTimezoneChanged_whenNewResetBoundaryAlreadyPassed_splitsImmediately() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                initialWallUtcMs = utcMs(2026, 12, 26, 3, 50, 0),
                preferences = UserPreferences(dayResetMinutes = 0),
            )

            f.engine.start(InMemoryTimerPersistencePort.CS_ID)
            // Advance 20m to 04:10 under 00:00 reset (still single day 20261226)
            advanceTimeBy(20 * 60_000L)
            runCurrent()
            assertThat(f.persistence.activeNonDeletedSessions()).isEmpty()

            // User switches Day-Reset Hour to 04:00 (240m) at 04:10 -> 04:00 boundary already crossed!
            f.persistence.preferences = f.persistence.preferences.copy(dayResetMinutes = 240)
            f.engine.onSystemTimeOrTimezoneChanged()

            // [03:50, 04:00) committed immediately on 20261225; active timer sits on 20261226 with 10m live!
            assertThat(f.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261226))
            assertThat(f.engine.liveState.value.computeActiveElapsedMs(f.clock.elapsedRealtimeMs()))
                .isEqualTo(10 * 60_000L)
            assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
            assertThat(f.persistence.activeNonDeletedSessions().single().studyDayKey)
                .isEqualTo(StudyDayKey(20261225))
            assertThat(f.persistence.activeNonDeletedSessions().single().activeDurationMs)
                .isEqualTo(10 * 60_000L)
        }

    // -------------------------------------------------------------------------
    // 12. YAST v1.5: Flowtime (Flowmodoro), WarningBeforeEnd & lastStudiedSubjectId
    // -------------------------------------------------------------------------

    @Test
    fun liveTimerStateComputeEarnedBreakMs_appliesDivisorsClampingAnd60sMinimum() {
        val state = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.FLOWMODORO,
            anchorElapsedMs = 1_000L,
            accumulatedActiveMs = 0L,
        )

        // 50m focus across divisors 5, 4, 3, 6
        val fiftyMinNow = 1_000L + 50 * 60_000L
        assertThat(state.computeEarnedBreakMs(fiftyMinNow, divisor = 5)).isEqualTo(10 * 60_000L)
        assertThat(state.computeEarnedBreakMs(fiftyMinNow, divisor = 4)).isEqualTo(12 * 60_000L + 30_000L)
        assertThat(state.computeEarnedBreakMs(fiftyMinNow, divisor = 3)).isEqualTo((50 * 60_000L) / 3L)
        assertThat(state.computeEarnedBreakMs(fiftyMinNow, divisor = 6)).isEqualTo((50 * 60_000L) / 6L)

        // Out-of-bounds divisors clamp cleanly to [3..6]
        assertThat(state.computeEarnedBreakMs(1_000L + 30 * 60_000L, divisor = 1)).isEqualTo(10 * 60_000L)
        assertThat(state.computeEarnedBreakMs(1_000L + 60 * 60_000L, divisor = 99)).isEqualTo(10 * 60_000L)

        // Minimum 60s earned break whenever activeElapsedMs >= 60_000L (e.g., 2m / 5 = 24s -> 60s)
        assertThat(state.computeEarnedBreakMs(1_000L + 2 * 60_000L, divisor = 5)).isEqualTo(60_000L)
        assertThat(state.computeEarnedBreakMs(1_000L + 60_000L, divisor = 6)).isEqualTo(60_000L)

        // Under 60s studied: proportional without inflating past studied time
        assertThat(state.computeEarnedBreakMs(1_000L + 30_000L, divisor = 5)).isEqualTo(6_000L)

        // Idle or already on break -> 0L
        assertThat(LiveTimerState.IDLE.computeEarnedBreakMs(fiftyMinNow, divisor = 5)).isEqualTo(0L)
        assertThat(state.copy(isBreak = true).computeEarnedBreakMs(fiftyMinNow, divisor = 5)).isEqualTo(0L)
    }

    @Test
    fun takeFlowtimeBreak_div5Div4Div3_commitsFocusRebuildsRollupsAndRunsEarnedBreakWithEvents() =
        runTest(StandardTestDispatcher()) {
            // 1. Divisor = 5: 25m Flowtime focus -> 5m earned break
            val f = createEngine(
                preferences = UserPreferences(
                    flowtimeBreakDivisor = 5,
                    warningCueBeforeEndSec = 60,
                ),
            )

            f.engine.events.test {
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.MATH_ID,
                    mode = TimerMode.FLOWMODORO,
                )
                assertThat(f.engine.liveState.value.mode).isEqualTo(TimerMode.FLOWMODORO)
                assertThat(f.engine.liveState.value.targetDurationMs).isNull()

                advanceTimeBy(25 * 60_000L)
                runCurrent()
                expectNoEvents()

                val breakState = f.engine.takeFlowtimeBreak()
                assertThat(breakState.mode).isEqualTo(TimerMode.FLOWMODORO)
                assertThat(breakState.isBreak).isTrue()
                assertThat(breakState.status).isEqualTo(TimerStatus.RUNNING)
                assertThat(breakState.targetDurationMs).isEqualTo(5 * 60_000L)

                // Focus session committed atomically & day rollup rebuilt
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)
                val committed = f.persistence.activeNonDeletedSessions().single()
                assertThat(committed.timerMode).isEqualTo(TimerMode.FLOWMODORO)
                assertThat(committed.activeDurationMs).isEqualTo(25 * 60_000L)
                assertThat(f.persistence.rebuiltDayKeyBatches).containsExactly(setOf(20261226))

                // Advance 4m -> WarningBeforeEnd(60s, isBreak = true) fires at exact 4m!
                advanceTimeBy(4 * 60_000L)
                runCurrent()
                val warn = awaitItem() as TimerEvent.WarningBeforeEnd
                assertThat(warn.isBreak).isTrue()
                assertThat(warn.remainingMs).isEqualTo(60_000L)

                // Advance final 1m -> BreakCompleted fires & returns to IDLE (zero study rows added for break)
                advanceTimeBy(60_000L)
                runCurrent()
                val breakDone = awaitItem() as TimerEvent.BreakCompleted
                assertThat(breakDone.subjectId).isEqualTo(InMemoryTimerPersistencePort.MATH_ID)
                assertThat(f.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(1)

                // 2. Divisor = 4: 40m focus -> 10m earned break; finishBreak(startNextFocus = true) resumes FLOWMODORO
                f.persistence.preferences = f.persistence.preferences.copy(flowtimeBreakDivisor = 4)
                f.engine.start(InMemoryTimerPersistencePort.CS_ID, mode = TimerMode.FLOWMODORO)
                advanceTimeBy(40 * 60_000L)
                runCurrent()
                val breakDiv4 = f.engine.takeFlowtimeBreak()
                assertThat(breakDiv4.targetDurationMs).isEqualTo(10 * 60_000L)
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(2)

                val resumedFlowtime = f.engine.finishBreak(startNextFocus = true)
                assertThat(resumedFlowtime.mode).isEqualTo(TimerMode.FLOWMODORO)
                assertThat(resumedFlowtime.isBreak).isFalse()
                assertThat(resumedFlowtime.targetDurationMs).isNull()

                // 3. Divisor = 3: 30m focus -> 10m earned break
                f.persistence.preferences = f.persistence.preferences.copy(flowtimeBreakDivisor = 3)
                advanceTimeBy(30 * 60_000L)
                runCurrent()
                val breakDiv3 = f.engine.takeFlowtimeBreak()
                assertThat(breakDiv3.targetDurationMs).isEqualTo(10 * 60_000L)
                assertThat(f.persistence.activeNonDeletedSessions()).hasSize(3)
                assertThat(f.persistence.rebuiltDayKeyBatches).hasSize(3)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun warningBeforeEnd_emitsOnceAtExactCountdownTimingAcrossPauseResume_andRespectsGuards() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine(
                preferences = UserPreferences(warningCueBeforeEndSec = 60),
            )

            f.engine.events.test {
                // 5-minute Countdown with 60s warning -> fires at 4:00 elapsed (1:00 left)
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.LIT_ID,
                    mode = TimerMode.COUNTDOWN,
                    targetDurationMs = 5 * 60_000L,
                )

                // Pause before warning (at 2m elapsed) for 30s, then resume
                advanceTimeBy(2 * 60_000L)
                runCurrent()
                expectNoEvents()
                f.engine.pause()
                advanceTimeBy(30_000L)
                runCurrent()
                expectNoEvents()
                f.engine.resume()

                // 1m 59s later (3m 59s active, 61s remaining): still NO warning
                advanceTimeBy(119_000L)
                runCurrent()
                expectNoEvents()

                // 1s later (4m 00s active, 60s remaining): WarningBeforeEnd fires!
                advanceTimeBy(1_000L)
                runCurrent()
                val warning = awaitItem() as TimerEvent.WarningBeforeEnd
                assertThat(warning.isBreak).isFalse()
                assertThat(warning.remainingMs).isEqualTo(60_000L)

                // Pause & resume AFTER warning already fired -> MUST NOT emit duplicate warning!
                advanceTimeBy(20_000L)
                runCurrent()
                f.engine.pause()
                advanceTimeBy(15_000L)
                runCurrent()
                f.engine.resume()
                advanceTimeBy(40_000L)
                runCurrent()

                val completed = awaitItem() as TimerEvent.TargetCompleted
                assertThat(completed.mode).isEqualTo(TimerMode.COUNTDOWN)
                expectNoEvents()

                // Guard 1: targetDurationMs <= warningMs (60s target with 60s warning -> NO warning!)
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.LIT_ID,
                    mode = TimerMode.COUNTDOWN,
                    targetDurationMs = 60_000L,
                )
                advanceTimeBy(60_000L)
                runCurrent()
                assertThat(awaitItem()).isInstanceOf(TimerEvent.TargetCompleted::class.java)

                // Guard 2: warningCueBeforeEndSec == 0 -> NO warning even on long Countdown!
                f.persistence.preferences = f.persistence.preferences.copy(warningCueBeforeEndSec = 0)
                f.engine.start(
                    subjectId = InMemoryTimerPersistencePort.LIT_ID,
                    mode = TimerMode.COUNTDOWN,
                    targetDurationMs = 5 * 60_000L,
                )
                advanceTimeBy(5 * 60_000L)
                runCurrent()
                assertThat(awaitItem()).isInstanceOf(TimerEvent.TargetCompleted::class.java)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun lastStudiedSubjectId_persistsWheneverFocusSessionStartsOrSwitches() =
        runTest(StandardTestDispatcher()) {
            val f = createEngine()
            assertThat(f.persistence.preferences.lastStudiedSubjectId).isNull()

            // Start Math -> persists MATH_ID
            f.engine.start(InMemoryTimerPersistencePort.MATH_ID, mode = TimerMode.FLOWMODORO)
            assertThat(f.persistence.preferences.lastStudiedSubjectId)
                .isEqualTo(InMemoryTimerPersistencePort.MATH_ID)

            // Switch to CS -> persists CS_ID
            advanceTimeBy(20_000L)
            runCurrent()
            f.engine.switchSubject(InMemoryTimerPersistencePort.CS_ID)
            assertThat(f.persistence.preferences.lastStudiedSubjectId)
                .isEqualTo(InMemoryTimerPersistencePort.CS_ID)

            // Stop, then start LIT -> persists LIT_ID
            f.engine.stop()
            f.engine.start(InMemoryTimerPersistencePort.LIT_ID, mode = TimerMode.STOPWATCH)
            assertThat(f.persistence.preferences.lastStudiedSubjectId)
                .isEqualTo(InMemoryTimerPersistencePort.LIT_ID)
        }
}
