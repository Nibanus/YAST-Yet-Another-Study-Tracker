package com.nibanus.studytracker.core.timer

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.system.measureNanoTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Phase 4 deterministic 72-hour continuous soak test suite for [TimerEngine].
 *
 * Exercises multi-day midnight splits, DST spring-forward (23h) & fall-back (25h) transitions,
 * rapid atomic subject switches + Undo rollback, `<15s` auto-discard, `<=15s` pause merge grace
 * vs `>15s` pause split, Pomodoro Focus -> Overtime -> Break -> Focus cycling, mid-soak
 * `dayResetMinutes` (`00:00` -> `04:00`) reconciliation, 2 simulated OEM background process deaths
 * (same `BOOT_COUNT`), and 1 abrupt overnight device reboot (`BOOT_COUNT + 1`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngine72HourSoakTest {

    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    private fun epochMs(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = nyZone,
    ): Long = LocalDateTime.of(year, month, day, hour, minute, second)
        .atZone(zoneId)
        .toInstant()
        .toEpochMilli()

    private class SoakProcessHarness(
        private val dispatcher: TestDispatcher,
        val clock: FakeMonotonicClock,
        val boot: FakeBootCountProvider,
        val persistence: InMemoryTimerPersistencePort,
        val serviceController: RecordingTimerServiceController,
    ) {
        var processScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
            private set

        var engine: TimerEngine = TimerEngine(
            clock = clock,
            bootCountProvider = boot,
            persistence = persistence,
            serviceController = serviceController,
            engineScope = processScope,
        )
            private set

        var liveStateEmissions: Int = 0
            private set

        init {
            attachStateFlowCollector()
        }

        private fun attachStateFlowCollector() {
            val targetEngine = engine
            processScope.launch {
                targetEngine.liveState.collect {
                    liveStateEmissions += 1
                }
            }
        }

        /**
         * Simulates an abrupt Android process termination (OEM kill or battery loss), canceling all
         * active coroutines in the dead process without clearing persisted WAL state.
         */
        fun killProcess() {
            processScope.cancel()
        }

        /**
         * Spawns a fresh cold [TimerEngine] process backed by the same persisted database, clock,
         * and boot counter provider.
         */
        fun spawnFreshProcess() {
            processScope = CoroutineScope(SupervisorJob() + dispatcher)
            engine = TimerEngine(
                clock = clock,
                bootCountProvider = boot,
                persistence = persistence,
                serviceController = serviceController,
                engineScope = processScope,
            )
            attachStateFlowCollector()
        }

        fun shutdownHarness() {
            processScope.cancel()
        }
    }

    private fun TestScope.advanceUntilWallUtc(clock: FakeMonotonicClock, targetUtcMs: Long) {
        val delta = targetUtcMs - clock.currentWallUtcMs()
        require(delta >= 0L) {
            "Target wall UTC $targetUtcMs precedes current wall UTC ${clock.currentWallUtcMs()} (delta=$delta ms)"
        }
        if (delta > 0L) {
            advanceTimeBy(delta)
            runCurrent()
        }
    }

    private fun assertGlobalSessionInvariants(
        sessions: List<StudySession>,
        expectedTotalActiveMs: Long,
    ) {
        assertThat(sessions).isNotEmpty()

        // 1. Exact millisecond & whole-second conservation
        val actualActiveMs = sessions.sumOf { it.activeDurationMs }
        assertThat(actualActiveMs).isEqualTo(expectedTotalActiveMs)
        assertThat(sessions.sumOf { it.activeDurationMs / 1_000L })
            .isEqualTo(expectedTotalActiveMs / 1_000L)

        // 2. Zero negative or corrupted durations on every session
        for (s in sessions) {
            assertThat(s.deletedAtMs).isNull()
            assertThat(s.endUtcMs).isGreaterThan(s.startUtcMs)
            assertThat(s.activeDurationMs).isGreaterThan(0L)
            assertThat(s.pausedDurationMs).isAtLeast(0L)
            assertThat(s.overtimeMs).isAtLeast(0L)
            assertThat(s.overtimeMs).isAtMost(s.activeDurationMs)
            assertThat(s.pauseCount).isAtLeast(0)
            assertThat(s.longestUninterruptedMs).isAtLeast(1L)
            assertThat(s.longestUninterruptedMs).isAtMost(s.activeDurationMs)
            assertThat(s.activeDurationMs + s.pausedDurationMs).isEqualTo(s.endUtcMs - s.startUtcMs)
        }

        // 3. Zero overlapping sessions across the entire timeline
        val chronological = sessions.sortedBy { it.startUtcMs }
        for (i in 0 until chronological.lastIndex) {
            val current = chronological[i]
            val next = chronological[i + 1]
            assertThat(current.endUtcMs).isAtMost(next.startUtcMs)
        }
    }

    // -------------------------------------------------------------------------
    // 1. Full 72-Hour Continuous Soak Across DST Spring-Forward (23h Day)
    // -------------------------------------------------------------------------

    @Test
    fun seventyTwoHourSoak_springForward_allTransitionsAndFaults_conservesExactTimeWithZeroTickSpam() {
        val dispatcher = StandardTestDispatcher()
        var wallRuntimeNs = 0L

        runTest(dispatcher) {
            wallRuntimeNs = measureNanoTime {
                // Start: Friday 2026-03-06 09:00:00 EST (2026-03-06T14:00:00Z)
                // End:   Monday 2026-03-09 10:00:00 EDT (2026-03-09T14:00:00Z) -> exact 72.0 real hours!
                val startWallUtcMs = epochMs(2026, 3, 6, 9, 0, 0)
                val endTargetWallUtcMs = epochMs(2026, 3, 9, 10, 0, 0)
                assertThat(endTargetWallUtcMs - startWallUtcMs).isEqualTo(72L * 3_600_000L)

                // Verify Day 3 (2026-03-08) is a 23-hour DST spring-forward logical day
                val dstSpringDayDurationMs = StudyDayKey(20260308).dayEndUtcMs(nyZone, 0) -
                    StudyDayKey(20260308).dayStartUtcMs(nyZone, 0)
                assertThat(dstSpringDayDurationMs).isEqualTo(23L * 3_600_000L)

                val clock = FakeMonotonicClock(
                    scheduler = testScheduler,
                    initialElapsedMs = 50_000L,
                    initialWallUtcMs = startWallUtcMs,
                    zoneId = nyZone,
                )
                val boot = FakeBootCountProvider(bootCount = 100)
                val persistence = InMemoryTimerPersistencePort(
                    preferences = UserPreferences(
                        dayResetMinutes = 0,
                        minSessionDiscardSec = 15,
                        pauseMergeGraceSec = 15,
                        pomodoroFocusMin = 25,
                        pomodoroBreakMin = 5,
                        pomodoroAutoOvertime = true,
                    ),
                )
                val serviceController = RecordingTimerServiceController()
                val harness = SoakProcessHarness(dispatcher, clock, boot, persistence, serviceController)

                var expectedCommittedActiveMs = 0L

                try {
                    runCurrent() // Collect initial IDLE emission

                    // =========================================================================
                    // DAY 1 MORNING: <15s auto-discard, <=15s pause merge vs >15s pause split,
                    //                rapid atomic subject switches + Undo rollback
                    // =========================================================================
                    harness.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                    advanceTimeBy(14_000L) // < 15s -> must auto-discard
                    runCurrent()
                    val shortDiscard = harness.engine.stop()
                    assertThat(shortDiscard).isInstanceOf(StopSessionResult.Discarded::class.java)
                    assertThat((shortDiscard as StopSessionResult.Discarded).reason)
                        .isEqualTo(DiscardReason.BELOW_MINIMUM_DURATION)
                    assertThat(persistence.activeNonDeletedSessions()).isEmpty()

                    // Study 25m -> 15s grace pause (merged) -> 20m -> 16s interrupting pause (split) -> 15m
                    harness.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                    runCurrent()
                    val emissionsBefore25m = harness.liveStateEmissions
                    advanceTimeBy(25 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsBefore25m) // ZERO 1Hz ticks!

                    harness.engine.pause(PauseReason.USER_MANUAL)
                    advanceTimeBy(15_000L) // Exact 15s grace boundary -> merged
                    runCurrent()
                    harness.engine.resume()
                    runCurrent()

                    val emissionsBefore20m = harness.liveStateEmissions
                    advanceTimeBy(20 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsBefore20m)

                    harness.engine.pause(PauseReason.PHONE_CALL)
                    advanceTimeBy(16_000L) // > 15s grace -> interrupting split
                    runCurrent()
                    harness.engine.resume()
                    advanceTimeBy(15 * 60_000L)
                    runCurrent()

                    val mathSaved = harness.engine.stop() as StopSessionResult.Saved
                    val mathSession = mathSaved.sessions.single()
                    assertThat(mathSession.activeDurationMs).isEqualTo(60 * 60_000L)
                    assertThat(mathSession.pausedDurationMs).isEqualTo(31_000L)
                    assertThat(mathSession.pauseCount).isEqualTo(1)
                    assertThat(mathSession.longestUninterruptedMs).isEqualTo(45 * 60_000L) // 25m + 20m merged
                    expectedCommittedActiveMs += 60 * 60_000L

                    // Rapid atomic subject switch + Undo rollback + <15s switch discard
                    harness.engine.start(InMemoryTimerPersistencePort.CS_ID)
                    advanceTimeBy(30 * 60_000L)
                    runCurrent()

                    val accidentalSwitch = harness.engine.switchSubject(InMemoryTimerPersistencePort.LIT_ID)
                    assertThat(accidentalSwitch.previousStopResult).isInstanceOf(StopSessionResult.Saved::class.java)
                    val undoToken = accidentalSwitch.undoToken!!

                    advanceTimeBy(10_000L) // 10s elapsed before user taps Undo
                    runCurrent()
                    assertThat(harness.engine.undoSwitch(undoToken)).isTrue()
                    assertThat(harness.engine.liveState.value.subjectId).isEqualTo(InMemoryTimerPersistencePort.CS_ID)
                    assertThat(harness.engine.liveState.value.computeActiveElapsedMs(clock.elapsedRealtimeMs()))
                        .isEqualTo(30 * 60_000L + 10_000L)

                    advanceTimeBy(14 * 60_000L + 50_000L) // Complete 45m total on CS
                    runCurrent()
                    val cleanSwitch = harness.engine.switchSubject(InMemoryTimerPersistencePort.LIT_ID)
                    val committedCs = (cleanSwitch.previousStopResult as StopSessionResult.Saved).sessions.single()
                    assertThat(committedCs.activeDurationMs).isEqualTo(45 * 60_000L)
                    assertThat(cleanSwitch.newState.sessionStartUtcMs).isEqualTo(committedCs.endUtcMs) // 0ms gap
                    expectedCommittedActiveMs += 45 * 60_000L

                    // Stay on LIT only 12s (< 15s) then switch to MATH -> LIT auto-discards!
                    advanceTimeBy(12_000L)
                    runCurrent()
                    val rapidDiscardSwitch = harness.engine.switchSubject(InMemoryTimerPersistencePort.MATH_ID)
                    assertThat(rapidDiscardSwitch.previousStopResult)
                        .isInstanceOf(StopSessionResult.Discarded::class.java)

                    advanceTimeBy(15 * 60_000L)
                    runCurrent()
                    val mathMorning2 = harness.engine.stop() as StopSessionResult.Saved
                    assertThat(mathMorning2.totalActiveMs).isEqualTo(15 * 60_000L)
                    expectedCommittedActiveMs += 15 * 60_000L

                    // =========================================================================
                    // DAY 1 AFTERNOON: Pomodoro Focus -> Auto-Overtime -> Break -> Resume Focus
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 6, 14, 0, 0))

                    harness.engine.start(
                        subjectId = InMemoryTimerPersistencePort.CS_ID,
                        mode = TimerMode.POMODORO,
                    )
                    runCurrent()
                    val emissionsBeforePomo = harness.liveStateEmissions
                    advanceTimeBy(25 * 60_000L) // Exact target -> automatic OVERTIME transition (1 emission)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.status).isEqualTo(TimerStatus.OVERTIME)
                    assertThat(harness.engine.liveState.value.isOvertime).isTrue()
                    assertThat(harness.liveStateEmissions - emissionsBeforePomo).isEqualTo(1)

                    // Study 5m overtime (0 emissions during overtime ticking!)
                    val emissionsDuringOvertime = harness.liveStateEmissions
                    advanceTimeBy(5 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsDuringOvertime)
                    assertThat(harness.engine.liveState.value.computeOvertimeMs(clock.elapsedRealtimeMs()))
                        .isEqualTo(5 * 60_000L)

                    val breakState = harness.engine.startBreak()
                    assertThat(breakState.isBreak).isTrue()
                    assertThat(breakState.pomodoroCycleIndex).isEqualTo(1)
                    val savedPomo1 = persistence.activeNonDeletedSessions().last()
                    assertThat(savedPomo1.activeDurationMs).isEqualTo(30 * 60_000L)
                    assertThat(savedPomo1.overtimeMs).isEqualTo(5 * 60_000L)
                    expectedCommittedActiveMs += 30 * 60_000L

                    // Advance 3m into break (must never count as study time) then resume next Focus cycle
                    advanceTimeBy(3 * 60_000L)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.computeActiveElapsedMs(clock.elapsedRealtimeMs()))
                        .isEqualTo(0L)

                    val nextFocus = harness.engine.finishBreak(startNextFocus = true)
                    assertThat(nextFocus.isBreak).isFalse()
                    assertThat(nextFocus.pomodoroCycleIndex).isEqualTo(1)
                    advanceTimeBy(27 * 60_000L) // 25m focus + 2m overtime
                    runCurrent()
                    assertThat(harness.engine.liveState.value.status).isEqualTo(TimerStatus.OVERTIME)
                    val savedPomo2 = harness.engine.stop() as StopSessionResult.Saved
                    assertThat(savedPomo2.sessions.single().activeDurationMs).isEqualTo(27 * 60_000L)
                    assertThat(savedPomo2.sessions.single().overtimeMs).isEqualTo(2 * 60_000L)
                    expectedCommittedActiveMs += 27 * 60_000L

                    // =========================================================================
                    // DAY 1 -> DAY 2: Midnight 00:00 Boundary Auto-Split + OEM Process Death #1
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 6, 23, 20, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                    advanceTimeBy(20 * 60_000L) // 23:40 EST
                    runCurrent()

                    // OEM Process Death #1 (same BOOT_COUNT = 100) while timer crosses 00:00 midnight!
                    harness.killProcess()
                    advanceTimeBy(35 * 60_000L) // Process dead across 23:40 -> 00:15 (Day 2 = 20260307)
                    runCurrent()

                    harness.spawnFreshProcess()
                    val oemRecovery1 = harness.engine.recoverOnStartupOrBoot()!!
                    assertThat(oemRecovery1.outcome).isEqualTo(BootRecoveryOutcome.RESUMED_IN_MEMORY)
                    assertThat(oemRecovery1.wasRebootRecovery).isFalse()
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20260307))
                    assertThat(harness.engine.liveState.value.computeActiveElapsedMs(clock.elapsedRealtimeMs()))
                        .isEqualTo(15 * 60_000L)
                    val day1To2SplitGroupId = harness.engine.liveState.value.splitGroupId
                    assertThat(day1To2SplitGroupId).isNotNull()

                    val day1SplitPiece = persistence.activeNonDeletedSessions().last()
                    assertThat(day1SplitPiece.studyDayKey).isEqualTo(StudyDayKey(20260306))
                    assertThat(day1SplitPiece.activeDurationMs).isEqualTo(40 * 60_000L)
                    assertThat(day1SplitPiece.splitGroupId).isEqualTo(day1To2SplitGroupId)

                    // Continue studying 55m into Day 2 -> ZERO 1Hz ticks -> stop at 01:10 EST
                    runCurrent()
                    val emissionsBefore55m = harness.liveStateEmissions
                    advanceTimeBy(55 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsBefore55m)

                    val day2Stop = harness.engine.stop() as StopSessionResult.Saved
                    val day2SplitPiece = day2Stop.sessions.single()
                    assertThat(day2SplitPiece.studyDayKey).isEqualTo(StudyDayKey(20260307))
                    assertThat(day2SplitPiece.activeDurationMs).isEqualTo(70 * 60_000L)
                    assertThat(day2SplitPiece.splitGroupId).isEqualTo(day1To2SplitGroupId)
                    expectedCommittedActiveMs += 110 * 60_000L // 40m + 70m: ZERO lost seconds!

                    // =========================================================================
                    // DAY 2 MID-DAY: Wall-Clock Jump Immunity + OEM Process Death #2
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 7, 10, 0, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.LIT_ID)
                    advanceTimeBy(40 * 60_000L)
                    runCurrent()

                    // Backward NTP/user wall-clock jump then forward correction during active session
                    clock.jumpWallClock(-20 * 60_000L)
                    advanceTimeBy(20 * 60_000L)
                    runCurrent()
                    clock.jumpWallClock(+20 * 60_000L)
                    advanceTimeBy(10 * 60_000L)
                    runCurrent()

                    // OEM Process Death #2 (same BOOT_COUNT = 100) for 30 minutes
                    harness.killProcess()
                    advanceTimeBy(30 * 60_000L)
                    runCurrent()

                    harness.spawnFreshProcess()
                    val oemRecovery2 = harness.engine.recoverOnStartupOrBoot()!!
                    assertThat(oemRecovery2.outcome).isEqualTo(BootRecoveryOutcome.RESUMED_IN_MEMORY)
                    assertThat(oemRecovery2.recoveredActiveMs).isEqualTo(100 * 60_000L)

                    advanceTimeBy(20 * 60_000L)
                    runCurrent()
                    val litDay2Stop = harness.engine.stop() as StopSessionResult.Saved
                    assertThat(litDay2Stop.totalActiveMs).isEqualTo(120 * 60_000L) // Exact 2h!
                    expectedCommittedActiveMs += 120 * 60_000L

                    // =========================================================================
                    // DAY 2 -> DAY 3: Live Midnight Auto-Split + DST Spring-Forward (23h Day)
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 7, 23, 30, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.CS_ID)
                    runCurrent()

                    // Advance 30m -> live dayBoundaryJob fires at 2026-03-08 00:00:00 EST
                    advanceTimeBy(30 * 60_000L)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20260308))
                    val dstSplitGroupId = harness.engine.liveState.value.splitGroupId
                    assertThat(dstSplitGroupId).isNotNull()

                    val preDstPiece = persistence.activeNonDeletedSessions().last()
                    assertThat(preDstPiece.studyDayKey).isEqualTo(StudyDayKey(20260307))
                    assertThat(preDstPiece.activeDurationMs).isEqualTo(30 * 60_000L)

                    // Study 2h 30m continuously across 02:00 EST -> 03:00 EDT spring-forward jump!
                    // Wall clock jumps 00:00 EST -> 03:30 EDT (3.5 wall hours), real elapsed = 2.5h = 150m.
                    val emissionsBeforeSpringDst = harness.liveStateEmissions
                    val checkpointsBeforeSpringDst = persistence.checkpointWriteCount
                    advanceTimeBy(150 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsBeforeSpringDst) // ZERO 1Hz ticks!
                    assertThat(persistence.checkpointWriteCount - checkpointsBeforeSpringDst).isEqualTo(150)

                    val springDstStop = harness.engine.stop() as StopSessionResult.Saved
                    val postDstPiece = springDstStop.sessions.single()
                    assertThat(postDstPiece.studyDayKey).isEqualTo(StudyDayKey(20260308))
                    assertThat(postDstPiece.activeDurationMs).isEqualTo(150 * 60_000L)
                    assertThat(postDstPiece.splitGroupId).isEqualTo(dstSplitGroupId)
                    expectedCommittedActiveMs += 180 * 60_000L // 30m + 150m

                    // =========================================================================
                    // DAY 3 NIGHT -> DAY 4: Abrupt Overnight Device Reboot (BOOT_COUNT + 1)
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 8, 22, 0, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                    val checkpointsBeforeReboot = persistence.checkpointWriteCount
                    advanceTimeBy(15 * 60_000L + 27_000L) // 15m 27s -> 15 WAL heartbeats at 15m 00s
                    runCurrent()
                    assertThat(persistence.checkpointWriteCount - checkpointsBeforeReboot).isEqualTo(15)

                    val syncCountBeforeReboot = serviceController.syncedStates.size

                    // Abrupt battery death & 5h 15m overnight power-off across midnight -> 03:30:27 EDT
                    harness.killProcess()
                    clock.simulateReboot(
                        downtimeWallMs = 5 * 3_600_000L + 15 * 60_000L,
                        postBootElapsedMs = 4_000L,
                    )
                    boot.bootCount = 101

                    harness.spawnFreshProcess()
                    val rebootRecovery = harness.engine.recoverOnStartupOrBoot()!!
                    assertThat(rebootRecovery.outcome).isEqualTo(BootRecoveryOutcome.FINALIZED_AFTER_REBOOT)
                    assertThat(rebootRecovery.wasCleanShutdown).isFalse()
                    assertThat(rebootRecovery.shouldNotifyUser).isTrue()
                    // Strictly capped at 15th 60s WAL heartbeat -> ZERO phantom overnight hours!
                    assertThat(rebootRecovery.recoveredActiveMs).isEqualTo(15 * 60_000L)
                    assertThat(rebootRecovery.savedSessions).hasSize(1)
                    assertThat(rebootRecovery.savedSessions.single().studyDayKey).isEqualTo(StudyDayKey(20260308))
                    assertThat(persistence.activeSnapshot).isNull()
                    assertThat(harness.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                    // Boot recovery MUST NEVER invoke startForegroundService / syncService!
                    assertThat(serviceController.syncedStates.size).isEqualTo(syncCountBeforeReboot)
                    expectedCommittedActiveMs += 15 * 60_000L

                    // =========================================================================
                    // DAY 4 EARLY MORNING: Mid-Soak dayResetMinutes (00:00 -> 04:00) Change
                    //                      + onSystemTimeOrTimezoneChanged() Reconciliation
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 9, 3, 40, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.LIT_ID)
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20260309))

                    advanceTimeBy(10 * 60_000L) // 03:50:00 EDT
                    runCurrent()

                    // User changes Day-Reset Hour from 00:00 -> 04:00 AM mid-session!
                    persistence.preferences = persistence.preferences.copy(dayResetMinutes = 240)
                    harness.engine.onSystemTimeOrTimezoneChanged()

                    // 03:40..03:50 under 04:00 reset belongs to logical day 20260308!
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20260308))
                    assertThat(persistence.activeSnapshot!!.state.dayResetMinutes).isEqualTo(240)

                    // Advance 30m (03:50 -> 04:20 EDT) -> auto-splits cleanly at 04:00:00 EDT!
                    advanceTimeBy(30 * 60_000L)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20260309))
                    val customResetSplitGroupId = harness.engine.liveState.value.splitGroupId
                    assertThat(customResetSplitGroupId).isNotNull()

                    val customResetPiece1 = persistence.activeNonDeletedSessions().last()
                    assertThat(customResetPiece1.studyDayKey).isEqualTo(StudyDayKey(20260308))
                    assertThat(customResetPiece1.activeDurationMs).isEqualTo(20 * 60_000L)
                    assertThat(customResetPiece1.dayResetMinutes).isEqualTo(240)

                    val customResetStop = harness.engine.stop() as StopSessionResult.Saved
                    val customResetPiece2 = customResetStop.sessions.single()
                    assertThat(customResetPiece2.studyDayKey).isEqualTo(StudyDayKey(20260309))
                    assertThat(customResetPiece2.activeDurationMs).isEqualTo(20 * 60_000L)
                    assertThat(customResetPiece2.dayResetMinutes).isEqualTo(240)
                    assertThat(customResetPiece2.splitGroupId).isEqualTo(customResetSplitGroupId)
                    expectedCommittedActiveMs += 40 * 60_000L

                    // =========================================================================
                    // CLOSING BLOCK TO COMPLETE EXACT 72.0 SIMULATED HOURS
                    // =========================================================================
                    advanceUntilWallUtc(clock, epochMs(2026, 3, 9, 9, 30, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.CS_ID)
                    advanceTimeBy(30 * 60_000L) // Arrives at 2026-03-09 10:00:00 EDT (t = 72.0h)
                    runCurrent()
                    val closingStop = harness.engine.stop() as StopSessionResult.Saved
                    assertThat(closingStop.totalActiveMs).isEqualTo(30 * 60_000L)
                    expectedCommittedActiveMs += 30 * 60_000L

                    // =========================================================================
                    // GLOBAL 72-HOUR SOAK INVARIANTS
                    // =========================================================================
                    val simulatedSpanMs = clock.currentWallUtcMs() - startWallUtcMs
                    assertThat(simulatedSpanMs).isEqualTo(72L * 3_600_000L)

                    val committed = persistence.activeNonDeletedSessions()
                    assertGlobalSessionInvariants(committed, expectedCommittedActiveMs)

                    // Confirm 3 distinct splitGroupIds preserved across midnight, DST, and 04:00 reset
                    val groupedSplits = committed
                        .filter { it.splitGroupId != null }
                        .groupBy { it.splitGroupId!! }
                    assertThat(groupedSplits).hasSize(3)
                    groupedSplits.values.forEach { pieces ->
                        assertThat(pieces).hasSize(2)
                        assertThat(pieces.map { it.studyDayKey }.distinct()).hasSize(2)
                    }

                    // Zero 1Hz StateFlow tick spam across 259,200 simulated seconds!
                    assertThat(harness.liveStateEmissions).isLessThan(100)
                    assertThat(harness.engine.liveState.value).isEqualTo(LiveTimerState.IDLE)
                    assertThat(persistence.activeSnapshot).isNull()

                    println(
                        "72h Spring-Forward Soak PASS: simulatedHours=${simulatedSpanMs / 3_600_000.0}, " +
                            "sessions=${committed.size}, activeMin=${expectedCommittedActiveMs / 60_000L}, " +
                            "walHeartbeats=${persistence.checkpointWriteCount}, " +
                            "liveStateEmissions=${harness.liveStateEmissions} (vs 259,200s)",
                    )
                } finally {
                    harness.shutdownHarness()
                }
            }
        }

        val wallRuntimeMs = wallRuntimeNs / 1_000_000.0
        println("72h Spring-Forward Soak JVM execution time: ${"%.2f".format(wallRuntimeMs)} ms")
    }

    // -------------------------------------------------------------------------
    // 2. Separate DST Fall-Back (25-Hour Day) Continuous Soak Scenario
    // -------------------------------------------------------------------------

    @Test
    fun dstFallBack25HourSoak_crossesRepeatedHourMidnightAndOemKill_conservesExactTime() {
        val dispatcher = StandardTestDispatcher()
        var wallRuntimeNs = 0L

        runTest(dispatcher) {
            wallRuntimeNs = measureNanoTime {
                // 2026-11-01 in America/New_York is a 25-hour DST fall-back day (02:00 EDT -> 01:00 EST)
                val dstFallDayDurationMs = StudyDayKey(20261101).dayEndUtcMs(nyZone, 0) -
                    StudyDayKey(20261101).dayStartUtcMs(nyZone, 0)
                assertThat(dstFallDayDurationMs).isEqualTo(25L * 3_600_000L)

                val startWallUtcMs = epochMs(2026, 10, 31, 23, 15, 0) // EDT (-04:00)
                val clock = FakeMonotonicClock(
                    scheduler = testScheduler,
                    initialElapsedMs = 20_000L,
                    initialWallUtcMs = startWallUtcMs,
                    zoneId = nyZone,
                )
                val boot = FakeBootCountProvider(bootCount = 200)
                val persistence = InMemoryTimerPersistencePort(
                    preferences = UserPreferences(
                        dayResetMinutes = 0,
                        minSessionDiscardSec = 15,
                        pauseMergeGraceSec = 15,
                    ),
                )
                val serviceController = RecordingTimerServiceController()
                val harness = SoakProcessHarness(dispatcher, clock, boot, persistence, serviceController)

                var expectedCommittedActiveMs = 0L

                try {
                    runCurrent()

                    // Start at 23:15 EDT on Oct 31 -> auto-splits at 00:00 EDT on Nov 1 (45m)
                    harness.engine.start(InMemoryTimerPersistencePort.MATH_ID)
                    advanceTimeBy(45 * 60_000L)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261101))
                    val octToNovSplitGroupId = harness.engine.liveState.value.splitGroupId
                    assertThat(octToNovSplitGroupId).isNotNull()

                    val octPiece = persistence.activeNonDeletedSessions().single()
                    assertThat(octPiece.studyDayKey).isEqualTo(StudyDayKey(20261031))
                    assertThat(octPiece.activeDurationMs).isEqualTo(45 * 60_000L)
                    expectedCommittedActiveMs += 45 * 60_000L

                    // Study 90m to first 01:30 EDT -> 10s grace pause (merged!) -> resume
                    val emissionsBeforeFirstPass = harness.liveStateEmissions
                    advanceTimeBy(90 * 60_000L)
                    runCurrent()
                    assertThat(harness.liveStateEmissions).isEqualTo(emissionsBeforeFirstPass)

                    harness.engine.pause(PauseReason.USER_MANUAL)
                    advanceTimeBy(10_000L) // <= 15s grace -> MUST merge
                    runCurrent()
                    harness.engine.resume()
                    runCurrent()

                    // Advance 40m into repeated 01:00 EST hour -> simulate OEM kill across the second 01:30 EST!
                    advanceTimeBy(40 * 60_000L)
                    runCurrent()
                    harness.killProcess()
                    advanceTimeBy(30 * 60_000L) // Dead during repeated hour (zero lost seconds!)
                    runCurrent()

                    harness.spawnFreshProcess()
                    val oemRecovery = harness.engine.recoverOnStartupOrBoot()!!
                    assertThat(oemRecovery.outcome).isEqualTo(BootRecoveryOutcome.RESUMED_IN_MEMORY)
                    assertThat(oemRecovery.recoveredActiveMs).isEqualTo(160 * 60_000L) // 90m + 40m + 30m

                    // 25s interrupting pause (> 15s) -> study 50m more (total 210m real active on Nov 1)
                    harness.engine.pause(PauseReason.PHONE_CALL)
                    advanceTimeBy(25_000L) // > 15s -> interrupting split
                    runCurrent()
                    harness.engine.resume()
                    advanceTimeBy(50 * 60_000L)
                    runCurrent()

                    val novMorningStop = harness.engine.stop() as StopSessionResult.Saved
                    val novMorningPiece = novMorningStop.sessions.single()
                    assertThat(novMorningPiece.studyDayKey).isEqualTo(StudyDayKey(20261101))
                    assertThat(novMorningPiece.activeDurationMs).isEqualTo(210 * 60_000L)
                    assertThat(novMorningPiece.pausedDurationMs).isEqualTo(35_000L)
                    assertThat(novMorningPiece.pauseCount).isEqualTo(1) // 10s merged, 25s counted
                    assertThat(novMorningPiece.longestUninterruptedMs).isEqualTo(160 * 60_000L)
                    assertThat(novMorningPiece.splitGroupId).isEqualTo(octToNovSplitGroupId)
                    expectedCommittedActiveMs += 210 * 60_000L

                    // Advance through remainder of the 25-hour day to 2026-11-01 23:30 EST -> cross midnight into Nov 2!
                    advanceUntilWallUtc(clock, epochMs(2026, 11, 1, 23, 30, 0))
                    harness.engine.start(InMemoryTimerPersistencePort.CS_ID)
                    runCurrent() // Drain start() StateFlow emission before measuring the 60m crossing
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261101))

                    val emissionsBeforeNov2Split = harness.liveStateEmissions
                    advanceTimeBy(60 * 60_000L) // 23:30 EST -> 00:30 EST (auto-splits at exact 25h boundary!)
                    runCurrent()
                    assertThat(harness.engine.liveState.value.studyDayKey).isEqualTo(StudyDayKey(20261102))
                    // Exactly 1 StateFlow emission for the midnight auto-split (zero 1Hz ticks!)
                    assertThat(harness.liveStateEmissions - emissionsBeforeNov2Split).isEqualTo(1)

                    val nov2Stop = harness.engine.stop() as StopSessionResult.Saved
                    assertThat(nov2Stop.sessions.single().studyDayKey).isEqualTo(StudyDayKey(20261102))
                    assertThat(nov2Stop.sessions.single().activeDurationMs).isEqualTo(30 * 60_000L)
                    expectedCommittedActiveMs += 60 * 60_000L

                    val committed = persistence.activeNonDeletedSessions()
                    assertThat(committed).hasSize(4)
                    assertGlobalSessionInvariants(committed, expectedCommittedActiveMs)
                    assertThat(harness.liveStateEmissions).isLessThan(40)

                    println(
                        "25h DST Fall-Back Soak PASS: sessions=${committed.size}, " +
                            "activeMin=${expectedCommittedActiveMs / 60_000L}, " +
                            "liveStateEmissions=${harness.liveStateEmissions}",
                    )
                } finally {
                    harness.shutdownHarness()
                }
            }
        }

        val wallRuntimeMs = wallRuntimeNs / 1_000_000.0
        println("25h DST Fall-Back Soak JVM execution time: ${"%.2f".format(wallRuntimeMs)} ms")
    }
}
