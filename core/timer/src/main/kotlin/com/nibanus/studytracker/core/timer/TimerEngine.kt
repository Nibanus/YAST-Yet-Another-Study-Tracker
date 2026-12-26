package com.nibanus.studytracker.core.timer

import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.DayBoundarySplitter
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.PauseSpan
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.SplitSessionPiece
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.timer.di.TimerEngineScope
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Bulletproof singleton study timer engine.
 *
 * Guarantees:
 * - **Zero-polling [liveState]:** Emits ONLY on discrete state transitions. Never emits 1Hz ticks.
 * - **Strict monotonic duration math:** Uses [MonotonicClock.elapsedRealtimeMs] for all elapsed
 *   and pause math, deriving session timeline instants from monotonic deltas so NTP sync, manual
 *   wall-clock jumps, and DST transitions never corrupt active durations.
 * - **Atomic persistence:** Serializes all mutations via an internal [Mutex], updates [liveState]
 *   optimistically, commits sessions + pauses + tags + rollups atomically via [TimerPersistencePort],
 *   and writes 60-second WAL heartbeats while running.
 * - **Automatic day-reset boundary splitting:** Schedules a single exact wake at
 *   [StudyDayKey.nextDayResetUtcMs], commits finished day pieces with a shared `splitGroupId`,
 *   and continues seamlessly in the new logical day.
 * - **Crash & reboot safety:** Distinguishes same-boot process death (100% lossless resume) from
 *   device reboot (`BOOT_COUNT` mismatch / shutdown marker -> caps elapsed time safely at last
 *   heartbeat or shutdown timestamp, zero phantom overnight logs).
 */
@Singleton
class TimerEngine @Inject constructor(
    private val clock: MonotonicClock,
    private val bootCountProvider: BootCountProvider,
    private val persistence: TimerPersistencePort,
    private val serviceController: TimerServiceController,
    @TimerEngineScope private val engineScope: CoroutineScope,
) {
    private val mutex = Mutex()

    private val _liveState = MutableStateFlow(LiveTimerState.IDLE)
    val liveState: StateFlow<LiveTimerState> = _liveState.asStateFlow()

    private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

    private var runtime: ActiveRuntime? = null
    private var lastSubjectForBreak: Subject? = null
    private var lastPomodoroCycleIndex: Int = 0

    private var heartbeatJob: Job? = null
    private var dayBoundaryJob: Job? = null
    private var targetPhaseJob: Job? = null

    /**
     * Starts a study timer for [subjectId].
     *
     * If another subject is currently active, atomically finalizes the previous session first.
     * If an active break is running, clears the break and starts the new study session.
     */
    suspend fun start(
        subjectId: String,
        mode: TimerMode? = null,
        targetDurationMs: Long? = null,
        subTopicId: String? = null,
        todoId: String? = null,
        tagIds: List<String> = emptyList(),
        allowOvertime: Boolean? = null,
    ): LiveTimerState = mutex.withLock {
        val current = runtime
        if (current != null && !current.activeState.isBreak) {
            val sameSubject = current.activeState.subjectId == subjectId
            val requestedMode = mode ?: current.activeState.timerMode
            if (sameSubject && requestedMode == current.activeState.timerMode) {
                if (current.activeState.status == TimerStatus.PAUSED) {
                    return@withLock resumeLocked()
                }
                return@withLock _liveState.value
            }
            return@withLock switchSubjectLocked(
                newSubjectId = subjectId,
                mode = mode,
                targetDurationMs = targetDurationMs,
                subTopicId = subTopicId,
                todoId = todoId,
                tagIds = tagIds,
                allowOvertime = allowOvertime,
            ).newState
        }

        val subject = requireSubject(subjectId)
        val prefs = persistence.getUserPreferences()
        val resolvedMode = mode ?: TimerMode.STOPWATCH
        val resolvedTargetMs = resolveTargetDurationMs(resolvedMode, targetDurationMs, prefs)
        val resolvedAllowOvertime = resolveAllowOvertime(resolvedMode, allowOvertime, prefs)

        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()
        val cycleIndex = if (current?.activeState?.isBreak == true &&
            current.activeState.subjectId == subjectId &&
            resolvedMode == TimerMode.POMODORO
        ) {
            current.activeState.pomodoroCycleIndex
        } else if (resolvedMode == TimerMode.POMODORO && lastSubjectForBreak?.id == subjectId) {
            lastPomodoroCycleIndex
        } else {
            0
        }

        val newState = ActiveTimerState(
            sessionId = UuidV7.generate(),
            splitGroupId = null,
            subjectId = subject.id,
            subTopicId = subTopicId,
            todoId = todoId,
            tagIds = tagIds,
            timerMode = resolvedMode,
            status = TimerStatus.RUNNING,
            isBreak = false,
            isOvertime = false,
            sessionStartUtcMs = nowWallUtc,
            segmentStartUtcMs = nowWallUtc,
            segmentStartElapsedMs = nowElapsed,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            pauseCount = 0,
            currentBlockMs = 0L,
            longestBlockMs = 0L,
            targetDurationMs = resolvedTargetMs,
            pomodoroCycleIndex = cycleIndex,
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = nowWallUtc,
            lastCheckpointElapsedMs = nowElapsed,
            shutdownDetectedUtcMs = null,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )

        val newRuntime = ActiveRuntime(
            activeState = newState,
            pauses = emptyList(),
            subjectName = subject.name,
            subjectColorSlot = subject.colorSlotIndex,
            subjectColorHex = subject.colorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = resolvedAllowOvertime,
        )

        lastSubjectForBreak = subject
        lastPomodoroCycleIndex = cycleIndex
        persistence.setLastStudiedSubjectId(subject.id)
        applyActiveRuntimeLocked(newRuntime, persist = true, syncService = true)
        _liveState.value
    }

    /**
     * Pauses the active study session or Pomodoro break, opening a pause interval tagged with [reason].
     */
    suspend fun pause(reason: PauseReason = PauseReason.USER_MANUAL): LiveTimerState = mutex.withLock {
        val current = runtime ?: return@withLock _liveState.value
        val s = current.activeState
        if (s.status != TimerStatus.RUNNING && s.status != TimerStatus.OVERTIME) {
            return@withLock _liveState.value
        }

        val nowElapsed = clock.elapsedRealtimeMs()
        val segmentElapsed = (nowElapsed - s.segmentStartElapsedMs).coerceAtLeast(0L)
        val pauseStartUtcMs = s.segmentStartUtcMs + segmentElapsed

        val newAccumulatedActive = s.accumulatedActiveMs + segmentElapsed
        val newCurrentBlock = if (s.isBreak) 0L else s.currentBlockMs + segmentElapsed
        val newLongestBlock = if (s.isBreak) 0L else maxOf(s.longestBlockMs, newCurrentBlock)

        val updatedPauses = if (s.isBreak) {
            current.pauses
        } else {
            current.pauses + ActivePauseRecord(
                id = UuidV7.generate(),
                sessionId = s.sessionId,
                pauseStartUtcMs = pauseStartUtcMs,
                pauseEndUtcMs = null,
                reason = reason,
            )
        }

        val pausedState = s.copy(
            status = TimerStatus.PAUSED,
            segmentStartUtcMs = pauseStartUtcMs,
            segmentStartElapsedMs = nowElapsed,
            accumulatedActiveMs = newAccumulatedActive,
            currentBlockMs = newCurrentBlock,
            longestBlockMs = newLongestBlock,
            lastCheckpointUtcMs = pauseStartUtcMs,
            lastCheckpointElapsedMs = nowElapsed,
        )

        val nextRuntime = current.copy(activeState = pausedState, pauses = updatedPauses)
        applyActiveRuntimeLocked(nextRuntime, persist = true, syncService = true)
        _liveState.value
    }

    /**
     * Resumes a paused study session or Pomodoro break, enforcing the `pauseMergeGraceSec` rule:
     * pauses `<= grace` merge seamlessly without resetting the uninterrupted block or incrementing
     * `pauseCount`; pauses `> grace` split the uninterrupted block and increment `pauseCount`.
     */
    suspend fun resume(): LiveTimerState = mutex.withLock {
        resumeLocked()
    }

    /**
     * Stops and finalizes the active study session (or ends an active break).
     *
     * Sessions with net active time `< UserPreferences.minSessionDiscardSec` (default `15s`) — or
     * when [discardOverride] is `true` — are discarded cleanly without creating `study_sessions` rows.
     * Sessions spanning logical day boundaries are split via [DayBoundarySplitter] and committed
     * atomically alongside materialized rollup rebuilds.
     */
    suspend fun stop(discardOverride: Boolean = false): StopSessionResult = mutex.withLock {
        stopLocked(discardOverride = discardOverride, capAtTarget = false)
    }

    /**
     * Atomically stops the currently active subject and starts [newSubjectId] at the exact same
     * monotonic timestamp (`0ms` gap), returning an [UndoSwitchToken] that can restore the prior
     * session and roll back its committed rows + rollups via [undoSwitch].
     */
    suspend fun switchSubject(
        newSubjectId: String,
        mode: TimerMode? = null,
        targetDurationMs: Long? = null,
        subTopicId: String? = null,
        todoId: String? = null,
        tagIds: List<String> = emptyList(),
        allowOvertime: Boolean? = null,
    ): SwitchSubjectResult = mutex.withLock {
        switchSubjectLocked(
            newSubjectId = newSubjectId,
            mode = mode,
            targetDurationMs = targetDurationMs,
            subTopicId = subTopicId,
            todoId = todoId,
            tagIds = tagIds,
            allowOvertime = allowOvertime,
        )
    }

    /**
     * Atomically rolls back a recent [switchSubject] call (soft-deleting any rows committed by the
     * switch, recomputing affected day rollups, and restoring the prior active session).
     *
     * Returns `true` if rollback succeeded, or `false` if [token] is stale (the active session no
     * longer matches `token.newSessionId`).
     */
    suspend fun undoSwitch(token: UndoSwitchToken): Boolean = mutex.withLock {
        val current = runtime ?: return@withLock false
        if (current.activeState.sessionId != token.newSessionId) return@withLock false

        val prefs = persistence.getUserPreferences()
        val nowWallUtc = clock.currentWallUtcMs()

        val restoredSessionId = UuidV7.generate()
        val restoredState = token.previousSnapshot.state.copy(sessionId = restoredSessionId)
        val restoredPauses = token.previousSnapshot.pauses.map { it.copy(sessionId = restoredSessionId) }
        val restoredSnapshot = ActiveTimerSnapshot(state = restoredState, pauses = restoredPauses)

        val restoredRuntime = ActiveRuntime(
            activeState = restoredState,
            pauses = restoredPauses,
            subjectName = token.previousSubjectName,
            subjectColorSlot = token.previousSubjectColorSlot,
            subjectColorHex = token.previousSubjectColorHex,
            priorSplitActiveMs = token.previousPriorSplitActiveMs,
            allowOvertime = token.previousAllowOvertime,
        )

        cancelScheduledJobsLocked()
        runtime = restoredRuntime
        _liveState.value = restoredRuntime.toLiveTimerState()

        persistence.rollbackSessionsAndRestoreActive(
            sessionIdsToRollback = token.committedSessionIds,
            affectedDayKeys = token.affectedDayKeys,
            restoredActiveTimer = restoredSnapshot,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
            nowUtcMs = nowWallUtc,
        )

        // If a day boundary or target elapsed during the undo window, reconcile immediately.
        reconcileElapsedBoundariesLocked(prefs)
        runtime?.let {
            scheduleJobsForRuntimeLocked(it)
            serviceController.syncService(_liveState.value)
        }
        true
    }

    /**
     * Transitions from an active Pomodoro focus/overtime session (or post-completion IDLE state)
     * into a Pomodoro break countdown. If a focus session is active, it is finalized and saved
     * atomically first; break time is never recorded as study duration.
     */
    suspend fun startBreak(
        breakDurationMs: Long? = null,
        subjectId: String? = null,
    ): LiveTimerState = mutex.withLock {
        val prefs = persistence.getUserPreferences()
        val current = runtime

        val targetSubject: Subject
        val nextCycleIndex: Int

        if (current != null && !current.activeState.isBreak) {
            val existingSubject = persistence.getSubject(current.activeState.subjectId)
                ?: Subject(
                    id = current.activeState.subjectId,
                    name = current.subjectName,
                    colorSlotIndex = current.subjectColorSlot,
                    colorHex = current.subjectColorHex,
                    createdAtMs = 0L,
                    updatedAtMs = 0L,
                )
            val completedCycle = current.activeState.pomodoroCycleIndex + 1
            // Finalize current focus session first so study + overtime time is safely committed.
            stopLocked(discardOverride = false, capAtTarget = false)
            targetSubject = existingSubject
            nextCycleIndex = completedCycle
        } else if (current != null && current.activeState.isBreak) {
            return@withLock _liveState.value
        } else {
            targetSubject = when {
                subjectId != null -> requireSubject(subjectId)
                lastSubjectForBreak != null -> lastSubjectForBreak!!
                else -> throw IllegalStateException("Cannot start break without an active or provided subjectId")
            }
            nextCycleIndex = lastPomodoroCycleIndex + 1
        }

        val resolvedBreakMs = (breakDurationMs ?: (prefs.pomodoroBreakMin.toLong() * 60_000L))
            .coerceAtLeast(1_000L)
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()

        val breakState = ActiveTimerState(
            sessionId = UuidV7.generate(),
            splitGroupId = null,
            subjectId = targetSubject.id,
            subTopicId = null,
            todoId = null,
            tagIds = emptyList(),
            timerMode = TimerMode.POMODORO,
            status = TimerStatus.RUNNING,
            isBreak = true,
            isOvertime = false,
            sessionStartUtcMs = nowWallUtc,
            segmentStartUtcMs = nowWallUtc,
            segmentStartElapsedMs = nowElapsed,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            pauseCount = 0,
            currentBlockMs = 0L,
            longestBlockMs = 0L,
            targetDurationMs = resolvedBreakMs,
            pomodoroCycleIndex = nextCycleIndex,
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = nowWallUtc,
            lastCheckpointElapsedMs = nowElapsed,
            shutdownDetectedUtcMs = null,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )

        val breakRuntime = ActiveRuntime(
            activeState = breakState,
            pauses = emptyList(),
            subjectName = targetSubject.name,
            subjectColorSlot = targetSubject.colorSlotIndex,
            subjectColorHex = targetSubject.colorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = false,
        )

        lastSubjectForBreak = targetSubject
        lastPomodoroCycleIndex = nextCycleIndex
        applyActiveRuntimeLocked(breakRuntime, persist = true, syncService = true)
        _liveState.value
    }

    /**
     * Atomically commits the active Flowtime focus session (saving/discarding per
     * `minSessionDiscardSec` and rebuilding rollups), computes the proportional earned break
     * duration via `prefs.flowtimeBreakDivisor` (`3..6`, minimum `60s` when `>= 60s` studied),
     * and transitions seamlessly into a Flowtime break countdown (emitting
     * [TimerEvent.WarningBeforeEnd] + [TimerEvent.BreakCompleted] as it completes).
     */
    suspend fun takeFlowtimeBreak(): LiveTimerState = mutex.withLock {
        val current = runtime ?: return@withLock _liveState.value
        val prevState = current.activeState
        if (prevState.isBreak) return@withLock _liveState.value

        val prefs = persistence.getUserPreferences()
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()

        val earnedBreakMs = _liveState.value
            .computeEarnedBreakMs(nowElapsedMs = nowElapsed, divisor = prefs.flowtimeBreakDivisor)
            .coerceAtLeast(1_000L)

        val nextCycleIndex = prevState.pomodoroCycleIndex + 1
        val finalization = prepareFinalization(
            runtime = current,
            nowElapsedMs = nowElapsed,
            nowWallUtcMs = nowWallUtc,
            prefs = prefs,
            discardOverride = false,
            capAtTarget = false,
        )

        val breakState = ActiveTimerState(
            sessionId = UuidV7.generate(),
            splitGroupId = null,
            subjectId = prevState.subjectId,
            subTopicId = null,
            todoId = null,
            tagIds = emptyList(),
            timerMode = TimerMode.FLOWMODORO,
            status = TimerStatus.RUNNING,
            isBreak = true,
            isOvertime = false,
            sessionStartUtcMs = nowWallUtc,
            segmentStartUtcMs = nowWallUtc,
            segmentStartElapsedMs = nowElapsed,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            pauseCount = 0,
            currentBlockMs = 0L,
            longestBlockMs = 0L,
            targetDurationMs = earnedBreakMs,
            pomodoroCycleIndex = nextCycleIndex,
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = nowWallUtc,
            lastCheckpointElapsedMs = nowElapsed,
            shutdownDetectedUtcMs = null,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )

        val breakRuntime = ActiveRuntime(
            activeState = breakState,
            pauses = emptyList(),
            subjectName = current.subjectName,
            subjectColorSlot = current.subjectColorSlot,
            subjectColorHex = current.subjectColorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = false,
            warningEmitted = false,
        )
        val breakSnapshot = ActiveTimerSnapshot(state = breakState, pauses = emptyList())

        cancelScheduledJobsLocked()
        runtime = breakRuntime
        _liveState.value = breakRuntime.toLiveTimerState()

        when (finalization) {
            is PreparedFinalization.ToSave -> {
                persistence.commitFinalizedSessions(
                    sessions = finalization.materialized.sessions,
                    pauses = finalization.materialized.pauses,
                    tagIdsBySessionId = finalization.materialized.tagIdsBySessionId,
                    affectedDayKeys = finalization.materialized.affectedDayKeys,
                    dayResetMinutes = prevState.dayResetMinutes,
                    pauseGraceMs = prefs.pauseMergeGraceMs,
                    nowUtcMs = nowWallUtc,
                    clearActiveTimer = false,
                    nextActiveTimer = breakSnapshot,
                )
            }
            is PreparedFinalization.ToDiscard -> {
                persistence.saveActiveTimer(breakState, emptyList())
            }
        }

        lastSubjectForBreak = persistence.getSubject(prevState.subjectId)
            ?: Subject(
                id = prevState.subjectId,
                name = current.subjectName,
                colorSlotIndex = current.subjectColorSlot,
                colorHex = current.subjectColorHex,
                createdAtMs = 0L,
                updatedAtMs = 0L,
            )
        lastPomodoroCycleIndex = nextCycleIndex
        scheduleJobsForRuntimeLocked(breakRuntime)
        serviceController.syncService(_liveState.value)
        _liveState.value
    }

    /**
     * Finishes an active break (Flowtime or legacy Pomodoro). Break time is never saved to
     * `study_sessions`. When [startNextFocus] is `true`, immediately starts the next focus session
     * for the same subject in the break's timer mode.
     */
    suspend fun finishBreak(startNextFocus: Boolean = false): LiveTimerState = mutex.withLock {
        val current = runtime
        if (current == null || !current.activeState.isBreak) {
            return@withLock _liveState.value
        }

        val subjectId = current.activeState.subjectId
        val cycleIndex = current.activeState.pomodoroCycleIndex
        val subjectName = current.subjectName
        val breakMode = current.activeState.timerMode

        cancelScheduledJobsLocked()
        runtime = null
        _liveState.value = LiveTimerState.IDLE
        persistence.clearActiveTimer()
        serviceController.syncService(LiveTimerState.IDLE)

        if (!startNextFocus) {
            _events.tryEmit(
                TimerEvent.BreakCompleted(
                    subjectId = subjectId,
                    subjectName = subjectName,
                    pomodoroCycleIndex = cycleIndex,
                ),
            )
            return@withLock LiveTimerState.IDLE
        }

        // Start next focus cycle immediately on the same subject.
        val subject = persistence.getSubject(subjectId)
            ?: Subject(
                id = subjectId,
                name = subjectName,
                colorSlotIndex = current.subjectColorSlot,
                colorHex = current.subjectColorHex,
                createdAtMs = 0L,
                updatedAtMs = 0L,
            )
        val prefs = persistence.getUserPreferences()
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()
        val nextFocusMode = if (breakMode == TimerMode.POMODORO) TimerMode.POMODORO else TimerMode.FLOWMODORO
        val nextTargetMs = if (nextFocusMode == TimerMode.POMODORO) {
            prefs.pomodoroFocusMin.toLong() * 60_000L
        } else {
            null
        }
        val nextAllowOvertime = nextFocusMode == TimerMode.POMODORO && prefs.pomodoroAutoOvertime

        val focusState = ActiveTimerState(
            sessionId = UuidV7.generate(),
            splitGroupId = null,
            subjectId = subject.id,
            timerMode = nextFocusMode,
            status = TimerStatus.RUNNING,
            isBreak = false,
            isOvertime = false,
            sessionStartUtcMs = nowWallUtc,
            segmentStartUtcMs = nowWallUtc,
            segmentStartElapsedMs = nowElapsed,
            targetDurationMs = nextTargetMs,
            pomodoroCycleIndex = cycleIndex,
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = nowWallUtc,
            lastCheckpointElapsedMs = nowElapsed,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )

        val focusRuntime = ActiveRuntime(
            activeState = focusState,
            pauses = emptyList(),
            subjectName = subject.name,
            subjectColorSlot = subject.colorSlotIndex,
            subjectColorHex = subject.colorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = nextAllowOvertime,
        )
        persistence.setLastStudiedSubjectId(subject.id)
        applyActiveRuntimeLocked(focusRuntime, persist = true, syncService = true)
        _liveState.value
    }

    /**
     * Flushes a durable WAL heartbeat checkpoint immediately (used by the 60s heartbeat loop,
     * `TimerForegroundService.onTimeout`, and `onTaskRemoved`). Never emits to [liveState].
     */
    suspend fun flushHeartbeatCheckpoint() = mutex.withLock {
        flushHeartbeatCheckpointLocked(markShutdown = false)
    }

    /**
     * Records a clean shutdown heartbeat & `shutdown_detected_utc_ms` marker when Android delivers
     * `Intent.ACTION_SHUTDOWN`, allowing zero-loss reboot recovery without phantom overnight hours.
     */
    suspend fun onDeviceShutdown() = mutex.withLock {
        flushHeartbeatCheckpointLocked(markShutdown = true)
    }

    /**
     * Re-evaluates active day-reset settings and boundary alarms when the user changes
     * `dayResetMinutes` mid-session or when the system clock/timezone changes, without mutating
     * monotonic elapsed duration.
     */
    suspend fun onSystemTimeOrTimezoneChanged() = mutex.withLock {
        val current = runtime ?: return@withLock
        val prefs = persistence.getUserPreferences()

        var updated = current
        if (prefs.dayResetMinutes != current.activeState.dayResetMinutes) {
            val syncedState = current.activeState.copy(dayResetMinutes = prefs.dayResetMinutes)
            updated = current.copy(activeState = syncedState)
            runtime = updated
            val emitted = updated.toLiveTimerState()
            _liveState.value = emitted
            persistence.saveActiveTimer(syncedState, updated.pauses)

            if (!syncedState.isBreak &&
                (syncedState.status == TimerStatus.RUNNING || syncedState.status == TimerStatus.OVERTIME)
            ) {
                reconcileElapsedBoundariesLocked(prefs)
            }
            serviceController.syncService(_liveState.value)
        }

        val afterReconcile = runtime ?: return@withLock
        if (!afterReconcile.activeState.isBreak &&
            (afterReconcile.activeState.status == TimerStatus.RUNNING ||
                afterReconcile.activeState.status == TimerStatus.OVERTIME)
        ) {
            scheduleDayBoundaryJobLocked(afterReconcile)
        }
    }

    /**
     * Reconciles any persisted `active_timer_state` on app startup or device boot (`BOOT_COMPLETED`).
     *
     * - **Already live in memory**: returns immediately without clobbering active `runtime`
     *   (`priorSplitActiveMs`, `allowOvertime`, active scheduled jobs) if concurrent startup paths
     *   or a fast user `start()` ran first.
     * - **Reboot detected** (`boot_count` mismatch, `shutdown_detected_utc_ms != null`, or
     *   `elapsedRealtime < segmentStartElapsedMs`): safely caps elapsed time at `shutdownDetectedUtcMs`
     *   or `lastCheckpointUtcMs` (zero phantom overnight hours), splits & saves in Room + triggers
     *   `RollupRebuilder`, clears `active_timer_state`, and returns [BootRecoveryResult].
     *   NEVER launches a foreground service.
     * - **Same boot (OEM process death without reboot)**: restores live monotonic state losslessly
     *   in memory, reconciles any day-reset or target boundaries passed while dead, restarts
     *   background jobs, and returns [BootRecoveryOutcome.RESUMED_IN_MEMORY].
     */
    suspend fun recoverOnStartupOrBoot(): BootRecoveryResult? = mutex.withLock {
        val existing = runtime
        if (existing != null && existing.activeState.status != TimerStatus.IDLE) {
            val activeMs = _liveState.value.computeActiveElapsedMs(clock.elapsedRealtimeMs())
            return@withLock BootRecoveryResult(
                outcome = BootRecoveryOutcome.RESUMED_IN_MEMORY,
                subjectId = existing.activeState.subjectId,
                subjectName = existing.subjectName,
                recoveredActiveMs = activeMs,
                wasCleanShutdown = false,
            )
        }

        val snapshot = persistence.loadActiveTimer()
        if (snapshot == null || snapshot.state.status == TimerStatus.IDLE) {
            cancelScheduledJobsLocked()
            runtime = null
            _liveState.value = LiveTimerState.IDLE
            return@withLock null
        }

        val saved = snapshot.state
        val prefs = persistence.getUserPreferences()
        val subject = persistence.getSubject(saved.subjectId)
        val subjectName = subject?.name.orEmpty()
        val subjectColorSlot = subject?.colorSlotIndex ?: 0
        val subjectColorHex = subject?.colorHex ?: LiveTimerState.DEFAULT_SUBJECT_COLOR_HEX

        val currentBootCount = bootCountProvider.currentBootCount()
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()

        val rebootDetected =
            (currentBootCount >= 0 && saved.bootCount >= 0 && currentBootCount != saved.bootCount) ||
                saved.shutdownDetectedUtcMs != null ||
                nowElapsed < saved.segmentStartElapsedMs

        if (rebootDetected) {
            cancelScheduledJobsLocked()
            runtime = null
            _liveState.value = LiveTimerState.IDLE

            if (saved.isBreak) {
                persistence.clearActiveTimer()
                return@withLock BootRecoveryResult(
                    outcome = BootRecoveryOutcome.BREAK_CLEARED,
                    subjectId = saved.subjectId,
                    subjectName = subjectName,
                    recoveredActiveMs = 0L,
                    wasCleanShutdown = saved.shutdownDetectedUtcMs != null,
                )
            }

            // Cap strictly at shutdown timestamp or last heartbeat — NEVER use post-boot wall clock!
            val cappedEndUtcMs = when (saved.status) {
                TimerStatus.PAUSED -> saved.segmentStartUtcMs
                else -> {
                    val heartbeatCap = saved.lastCheckpointUtcMs.coerceAtLeast(saved.segmentStartUtcMs)
                    val shutdownCap = saved.shutdownDetectedUtcMs
                    if (shutdownCap != null) {
                        shutdownCap.coerceAtLeast(heartbeatCap)
                    } else {
                        heartbeatCap
                    }
                }
            }

            val closedPauses = snapshot.pauses.mapNotNull { record ->
                val end = record.pauseEndUtcMs ?: return@mapNotNull null // Drop trailing open pause
                if (end > record.pauseStartUtcMs) {
                    PauseSpan(record.pauseStartUtcMs, end, record.reason)
                } else {
                    null
                }
            }

            val zoneId = resolveZoneId(saved.timezoneId)
            val pieces = DayBoundarySplitter.split(
                startUtcMs = saved.sessionStartUtcMs,
                endUtcMs = cappedEndUtcMs,
                pauses = closedPauses,
                zoneId = zoneId,
                dayResetMinutes = saved.dayResetMinutes,
                pauseMergeGraceSec = prefs.pauseMergeGraceSec,
                existingSplitGroupId = saved.splitGroupId,
            )

            val totalActiveMs = pieces.sumOf { it.activeDurationMs }
            val minDiscardMs = prefs.minSessionDiscardSec.toLong() * 1_000L
            val shouldSave = totalActiveMs >= minDiscardMs ||
                (saved.splitGroupId != null && totalActiveMs > 0L)

            if (!shouldSave || pieces.isEmpty()) {
                persistence.clearActiveTimer()
                return@withLock BootRecoveryResult(
                    outcome = BootRecoveryOutcome.DISCARDED_SHORT_SESSION,
                    subjectId = saved.subjectId,
                    subjectName = subjectName,
                    recoveredActiveMs = totalActiveMs,
                    wasCleanShutdown = saved.shutdownDetectedUtcMs != null,
                    cappedAtUtcMs = cappedEndUtcMs,
                )
            }

            val materialized = materializeSplitPieces(
                activeState = saved,
                pieces = pieces,
                nowWallUtcMs = nowWallUtc,
            )

            persistence.commitFinalizedSessions(
                sessions = materialized.sessions,
                pauses = materialized.pauses,
                tagIdsBySessionId = materialized.tagIdsBySessionId,
                affectedDayKeys = materialized.affectedDayKeys,
                dayResetMinutes = saved.dayResetMinutes,
                pauseGraceMs = prefs.pauseMergeGraceMs,
                nowUtcMs = nowWallUtc,
                clearActiveTimer = true,
                nextActiveTimer = null,
            )

            return@withLock BootRecoveryResult(
                outcome = BootRecoveryOutcome.FINALIZED_AFTER_REBOOT,
                subjectId = saved.subjectId,
                subjectName = subjectName,
                recoveredActiveMs = totalActiveMs,
                savedSessions = materialized.sessions,
                wasCleanShutdown = saved.shutdownDetectedUtcMs != null,
                cappedAtUtcMs = cappedEndUtcMs,
            )
        }

        // Same-boot process restart -> 100% lossless in-memory restoration.
        val allowOvertime = when (saved.timerMode) {
            TimerMode.POMODORO -> prefs.pomodoroAutoOvertime
            TimerMode.COUNTDOWN -> saved.isOvertime
            else -> false
        }
        val restoredRuntime = ActiveRuntime(
            activeState = saved,
            pauses = snapshot.pauses,
            subjectName = subjectName,
            subjectColorSlot = subjectColorSlot,
            subjectColorHex = subjectColorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = allowOvertime,
        )

        runtime = restoredRuntime
        _liveState.value = restoredRuntime.toLiveTimerState()

        reconcileElapsedBoundariesLocked(prefs)

        val currentAfterReconcile = runtime
        val recoveredMs = if (currentAfterReconcile != null) {
            scheduleJobsForRuntimeLocked(currentAfterReconcile)
            _liveState.value.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        } else {
            0L
        }

        BootRecoveryResult(
            outcome = BootRecoveryOutcome.RESUMED_IN_MEMORY,
            subjectId = saved.subjectId,
            subjectName = subjectName,
            recoveredActiveMs = recoveredMs,
            wasCleanShutdown = false,
        )
    }

    // -------------------------------------------------------------------------
    // Internal mutex-guarded transitions
    // -------------------------------------------------------------------------

    private suspend fun resumeLocked(): LiveTimerState {
        val current = runtime ?: return _liveState.value
        val s = current.activeState
        if (s.status != TimerStatus.PAUSED) return _liveState.value

        val prefs = persistence.getUserPreferences()
        val nowElapsed = clock.elapsedRealtimeMs()
        val pauseDurationMs = (nowElapsed - s.segmentStartElapsedMs).coerceAtLeast(0L)
        val resumeUtcMs = s.segmentStartUtcMs + pauseDurationMs
        val pauseGraceMs = prefs.pauseMergeGraceMs

        if (s.isBreak) {
            val resumedBreak = s.copy(
                status = TimerStatus.RUNNING,
                segmentStartUtcMs = resumeUtcMs,
                segmentStartElapsedMs = nowElapsed,
                accumulatedPausedMs = s.accumulatedPausedMs + pauseDurationMs,
                lastCheckpointUtcMs = resumeUtcMs,
                lastCheckpointElapsedMs = nowElapsed,
            )
            val nextRuntime = current.copy(activeState = resumedBreak)
            applyActiveRuntimeLocked(nextRuntime, persist = true, syncService = true)
            return _liveState.value
        }

        // Close open pause record.
        val closedPauses = current.pauses.mapIndexed { idx, record ->
            if (idx == current.pauses.lastIndex && record.pauseEndUtcMs == null) {
                if (pauseDurationMs > 0L) record.copy(pauseEndUtcMs = resumeUtcMs) else null
            } else {
                record
            }
        }.filterNotNull()

        val isInterrupting = pauseDurationMs > pauseGraceMs
        val newPauseCount = if (isInterrupting) s.pauseCount + 1 else s.pauseCount
        val newLongestBlock = if (isInterrupting) maxOf(s.longestBlockMs, s.currentBlockMs) else s.longestBlockMs
        val newCurrentBlock = if (isInterrupting) 0L else s.currentBlockMs
        val resumedStatus = if (s.isOvertime) TimerStatus.OVERTIME else TimerStatus.RUNNING

        val zoneId = resolveZoneId(s.timezoneId)
        val nextResetUtcMs = StudyDayKey.nextDayResetUtcMs(s.sessionStartUtcMs, zoneId, s.dayResetMinutes)

        // If the pause itself crossed one or more day-reset boundaries, split cleanly now.
        if (resumeUtcMs >= nextResetUtcMs) {
            val currentDayKey = StudyDayKey.fromInstant(resumeUtcMs, zoneId, s.dayResetMinutes)
            val newDayStartUtcMs = currentDayKey.dayStartUtcMs(zoneId, s.dayResetMinutes)
            val splitGroupId = s.splitGroupId ?: UuidV7.generate()

            val allPauseSpans = closedPauses.mapNotNull { rec ->
                val end = rec.pauseEndUtcMs ?: return@mapNotNull null
                if (end > rec.pauseStartUtcMs) PauseSpan(rec.pauseStartUtcMs, end, rec.reason) else null
            }

            val finishedPieces = DayBoundarySplitter.split(
                startUtcMs = s.sessionStartUtcMs,
                endUtcMs = newDayStartUtcMs,
                pauses = allPauseSpans,
                zoneId = zoneId,
                dayResetMinutes = s.dayResetMinutes,
                pauseMergeGraceSec = prefs.pauseMergeGraceSec,
                existingSplitGroupId = splitGroupId,
            )

            val committedActiveMs = finishedPieces.sumOf { it.activeDurationMs }
            val materialized = materializeSplitPieces(
                activeState = s.copy(splitGroupId = splitGroupId),
                pieces = finishedPieces,
                nowWallUtcMs = clock.currentWallUtcMs(),
            )

            val newSessionId = UuidV7.generate()
            // Preserve the post-boundary portion of any pause that straddled the boundary.
            val newDayPauses = allPauseSpans.mapNotNull { span ->
                val ps = maxOf(span.startUtcMs, newDayStartUtcMs)
                val pe = minOf(span.endUtcMs, resumeUtcMs)
                if (pe > ps) {
                    ActivePauseRecord(
                        id = UuidV7.generate(),
                        sessionId = newSessionId,
                        pauseStartUtcMs = ps,
                        pauseEndUtcMs = pe,
                        reason = span.reason,
                    )
                } else {
                    null
                }
            }
            val newDayPausedMs = newDayPauses.sumOf { (it.pauseEndUtcMs!! - it.pauseStartUtcMs).coerceAtLeast(0L) }

            val newDayState = s.copy(
                sessionId = newSessionId,
                splitGroupId = splitGroupId,
                status = resumedStatus,
                sessionStartUtcMs = newDayStartUtcMs,
                segmentStartUtcMs = resumeUtcMs,
                segmentStartElapsedMs = nowElapsed,
                accumulatedActiveMs = 0L,
                accumulatedPausedMs = newDayPausedMs,
                pauseCount = if (isInterrupting && newDayPausedMs > 0L) 1 else 0,
                currentBlockMs = 0L,
                longestBlockMs = 0L,
                targetDurationMs = materialized.remainingTargetDurationMs,
                lastCheckpointUtcMs = resumeUtcMs,
                lastCheckpointElapsedMs = nowElapsed,
            )

            val nextRuntime = current.copy(
                activeState = newDayState,
                pauses = newDayPauses,
                priorSplitActiveMs = current.priorSplitActiveMs + committedActiveMs,
            )

            cancelScheduledJobsLocked()
            runtime = nextRuntime
            _liveState.value = nextRuntime.toLiveTimerState()

            persistence.commitFinalizedSessions(
                sessions = materialized.sessions,
                pauses = materialized.pauses,
                tagIdsBySessionId = materialized.tagIdsBySessionId,
                affectedDayKeys = materialized.affectedDayKeys,
                dayResetMinutes = s.dayResetMinutes,
                pauseGraceMs = prefs.pauseMergeGraceMs,
                nowUtcMs = clock.currentWallUtcMs(),
                clearActiveTimer = false,
                nextActiveTimer = ActiveTimerSnapshot(newDayState, newDayPauses),
            )

            scheduleJobsForRuntimeLocked(nextRuntime)
            serviceController.syncService(_liveState.value)
            if (materialized.affectedDayKeys.isNotEmpty()) {
                _events.tryEmit(
                    TimerEvent.DayBoundarySplit(
                        subjectId = s.subjectId,
                        splitGroupId = splitGroupId,
                        committedDayKeys = materialized.affectedDayKeys.map(::StudyDayKey).toSet(),
                        newDayKey = currentDayKey,
                    ),
                )
            }
            return _liveState.value
        }

        val resumedState = s.copy(
            status = resumedStatus,
            segmentStartUtcMs = resumeUtcMs,
            segmentStartElapsedMs = nowElapsed,
            accumulatedPausedMs = s.accumulatedPausedMs + pauseDurationMs,
            pauseCount = newPauseCount,
            currentBlockMs = newCurrentBlock,
            longestBlockMs = newLongestBlock,
            lastCheckpointUtcMs = resumeUtcMs,
            lastCheckpointElapsedMs = nowElapsed,
        )

        val nextRuntime = current.copy(activeState = resumedState, pauses = closedPauses)
        applyActiveRuntimeLocked(nextRuntime, persist = true, syncService = true)
        return _liveState.value
    }

    private suspend fun stopLocked(
        discardOverride: Boolean,
        capAtTarget: Boolean,
    ): StopSessionResult {
        val current = runtime ?: return StopSessionResult.AlreadyIdle
        val s = current.activeState
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()

        if (s.isBreak) {
            val breakElapsed = _liveState.value.computeBreakElapsedMs(nowElapsed)
            cancelScheduledJobsLocked()
            runtime = null
            _liveState.value = LiveTimerState.IDLE
            persistence.clearActiveTimer()
            serviceController.syncService(LiveTimerState.IDLE)
            return StopSessionResult.BreakEnded(subjectId = s.subjectId, breakElapsedMs = breakElapsed)
        }

        val prefs = persistence.getUserPreferences()
        val finalization = prepareFinalization(
            runtime = current,
            nowElapsedMs = nowElapsed,
            nowWallUtcMs = nowWallUtc,
            prefs = prefs,
            discardOverride = discardOverride,
            capAtTarget = capAtTarget,
        )

        cancelScheduledJobsLocked()
        runtime = null
        _liveState.value = LiveTimerState.IDLE

        when (finalization) {
            is PreparedFinalization.ToSave -> {
                persistence.commitFinalizedSessions(
                    sessions = finalization.materialized.sessions,
                    pauses = finalization.materialized.pauses,
                    tagIdsBySessionId = finalization.materialized.tagIdsBySessionId,
                    affectedDayKeys = finalization.materialized.affectedDayKeys,
                    dayResetMinutes = s.dayResetMinutes,
                    pauseGraceMs = prefs.pauseMergeGraceMs,
                    nowUtcMs = nowWallUtc,
                    clearActiveTimer = true,
                    nextActiveTimer = null,
                )
                serviceController.syncService(LiveTimerState.IDLE)
                return StopSessionResult.Saved(
                    sessions = finalization.materialized.sessions,
                    totalActiveMs = finalization.totalActiveMs,
                    affectedDayKeys = finalization.materialized.affectedDayKeys.map(::StudyDayKey).toSet(),
                )
            }
            is PreparedFinalization.ToDiscard -> {
                persistence.clearActiveTimer()
                serviceController.syncService(LiveTimerState.IDLE)
                return StopSessionResult.Discarded(
                    subjectId = s.subjectId,
                    elapsedActiveMs = finalization.elapsedActiveMs,
                    reason = finalization.reason,
                )
            }
        }
    }

    private suspend fun switchSubjectLocked(
        newSubjectId: String,
        mode: TimerMode?,
        targetDurationMs: Long?,
        subTopicId: String?,
        todoId: String?,
        tagIds: List<String>,
        allowOvertime: Boolean?,
    ): SwitchSubjectResult {
        val current = runtime
        val newSubject = requireSubject(newSubjectId)
        val prefs = persistence.getUserPreferences()

        if (current == null) {
            val started = startNewFromIdleLocked(
                subject = newSubject,
                prefs = prefs,
                mode = mode ?: TimerMode.STOPWATCH,
                targetDurationMs = targetDurationMs,
                subTopicId = subTopicId,
                todoId = todoId,
                tagIds = tagIds,
                allowOvertime = allowOvertime,
            )
            return SwitchSubjectResult(
                previousStopResult = StopSessionResult.AlreadyIdle,
                newState = started,
                undoToken = null,
            )
        }

        val prevState = current.activeState
        if (!prevState.isBreak &&
            prevState.subjectId == newSubjectId &&
            (mode == null || mode == prevState.timerMode)
        ) {
            return SwitchSubjectResult(
                previousStopResult = StopSessionResult.AlreadyIdle,
                newState = _liveState.value,
                undoToken = null,
            )
        }

        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()

        val resolvedMode = mode ?: if (prevState.isBreak) TimerMode.STOPWATCH else prevState.timerMode
        val resolvedTargetMs = resolveTargetDurationMs(resolvedMode, targetDurationMs, prefs)
        val resolvedAllowOvertime = resolveAllowOvertime(resolvedMode, allowOvertime, prefs)

        // Preserve exact 0ms boundary between Session A end and Session B start when wall clock is sane.
        val derivedEndUtc = computeMonotonicEndUtc(prevState, nowElapsed)
        val newStartUtcMs = if (!prevState.isBreak &&
            prevState.status != TimerStatus.PAUSED &&
            kotlin.math.abs(nowWallUtc - derivedEndUtc) < WALL_ALIGNMENT_TOLERANCE_MS
        ) {
            derivedEndUtc
        } else {
            nowWallUtc
        }

        val newActiveState = ActiveTimerState(
            sessionId = UuidV7.generate(),
            splitGroupId = null,
            subjectId = newSubject.id,
            subTopicId = subTopicId,
            todoId = todoId,
            tagIds = tagIds,
            timerMode = resolvedMode,
            status = TimerStatus.RUNNING,
            isBreak = false,
            isOvertime = false,
            sessionStartUtcMs = newStartUtcMs,
            segmentStartUtcMs = newStartUtcMs,
            segmentStartElapsedMs = nowElapsed,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            pauseCount = 0,
            currentBlockMs = 0L,
            longestBlockMs = 0L,
            targetDurationMs = resolvedTargetMs,
            pomodoroCycleIndex = 0,
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = newStartUtcMs,
            lastCheckpointElapsedMs = nowElapsed,
            shutdownDetectedUtcMs = null,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )

        val newRuntime = ActiveRuntime(
            activeState = newActiveState,
            pauses = emptyList(),
            subjectName = newSubject.name,
            subjectColorSlot = newSubject.colorSlotIndex,
            subjectColorHex = newSubject.colorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = resolvedAllowOvertime,
        )
        val newSnapshot = ActiveTimerSnapshot(newActiveState, emptyList())
        val previousSnapshot = ActiveTimerSnapshot(prevState, current.pauses)

        val previousStopResult: StopSessionResult
        val committedSessionIds: List<String>
        val affectedDayKeys: Set<Int>

        if (prevState.isBreak) {
            val breakElapsed = _liveState.value.computeBreakElapsedMs(nowElapsed)
            previousStopResult = StopSessionResult.BreakEnded(prevState.subjectId, breakElapsed)
            committedSessionIds = emptyList()
            affectedDayKeys = emptySet()

            cancelScheduledJobsLocked()
            runtime = newRuntime
            _liveState.value = newRuntime.toLiveTimerState()
            persistence.saveActiveTimer(newActiveState, emptyList())
        } else {
            val finalization = prepareFinalization(
                runtime = current,
                nowElapsedMs = nowElapsed,
                nowWallUtcMs = nowWallUtc,
                prefs = prefs,
                discardOverride = false,
                capAtTarget = false,
            )

            cancelScheduledJobsLocked()
            runtime = newRuntime
            _liveState.value = newRuntime.toLiveTimerState()

            when (finalization) {
                is PreparedFinalization.ToSave -> {
                    committedSessionIds = finalization.materialized.sessions.map { it.id }
                    affectedDayKeys = finalization.materialized.affectedDayKeys
                    previousStopResult = StopSessionResult.Saved(
                        sessions = finalization.materialized.sessions,
                        totalActiveMs = finalization.totalActiveMs,
                        affectedDayKeys = affectedDayKeys.map(::StudyDayKey).toSet(),
                    )
                    persistence.commitFinalizedSessions(
                        sessions = finalization.materialized.sessions,
                        pauses = finalization.materialized.pauses,
                        tagIdsBySessionId = finalization.materialized.tagIdsBySessionId,
                        affectedDayKeys = affectedDayKeys,
                        dayResetMinutes = prevState.dayResetMinutes,
                        pauseGraceMs = prefs.pauseMergeGraceMs,
                        nowUtcMs = nowWallUtc,
                        clearActiveTimer = false,
                        nextActiveTimer = newSnapshot,
                    )
                }
                is PreparedFinalization.ToDiscard -> {
                    committedSessionIds = emptyList()
                    affectedDayKeys = emptySet()
                    previousStopResult = StopSessionResult.Discarded(
                        subjectId = prevState.subjectId,
                        elapsedActiveMs = finalization.elapsedActiveMs,
                        reason = finalization.reason,
                    )
                    persistence.saveActiveTimer(newActiveState, emptyList())
                }
            }
        }

        lastSubjectForBreak = newSubject
        lastPomodoroCycleIndex = 0
        persistence.setLastStudiedSubjectId(newSubject.id)
        scheduleJobsForRuntimeLocked(newRuntime)
        serviceController.syncService(_liveState.value)

        val undoToken = if (!prevState.isBreak) {
            UndoSwitchToken(
                tokenId = UuidV7.generate(),
                previousSubjectId = prevState.subjectId,
                previousSubjectName = current.subjectName,
                newSubjectId = newSubject.id,
                newSessionId = newActiveState.sessionId,
                switchedAtUtcMs = nowWallUtc,
                committedSessionIds = committedSessionIds,
                affectedDayKeys = affectedDayKeys,
                previousSnapshot = previousSnapshot,
                previousSubjectColorSlot = current.subjectColorSlot,
                previousSubjectColorHex = current.subjectColorHex,
                previousPriorSplitActiveMs = current.priorSplitActiveMs,
                previousAllowOvertime = current.allowOvertime,
            )
        } else {
            null
        }

        return SwitchSubjectResult(
            previousStopResult = previousStopResult,
            newState = _liveState.value,
            undoToken = undoToken,
        )
    }

    private suspend fun startNewFromIdleLocked(
        subject: Subject,
        prefs: UserPreferences,
        mode: TimerMode,
        targetDurationMs: Long?,
        subTopicId: String?,
        todoId: String?,
        tagIds: List<String>,
        allowOvertime: Boolean?,
    ): LiveTimerState {
        val nowElapsed = clock.elapsedRealtimeMs()
        val nowWallUtc = clock.currentWallUtcMs()
        val zoneId = clock.systemZoneId()

        val state = ActiveTimerState(
            sessionId = UuidV7.generate(),
            subjectId = subject.id,
            subTopicId = subTopicId,
            todoId = todoId,
            tagIds = tagIds,
            timerMode = mode,
            status = TimerStatus.RUNNING,
            sessionStartUtcMs = nowWallUtc,
            segmentStartUtcMs = nowWallUtc,
            segmentStartElapsedMs = nowElapsed,
            targetDurationMs = resolveTargetDurationMs(mode, targetDurationMs, prefs),
            bootCount = bootCountProvider.currentBootCount(),
            lastCheckpointUtcMs = nowWallUtc,
            lastCheckpointElapsedMs = nowElapsed,
            timezoneId = zoneId.id,
            dayResetMinutes = prefs.dayResetMinutes,
        )
        val newRuntime = ActiveRuntime(
            activeState = state,
            pauses = emptyList(),
            subjectName = subject.name,
            subjectColorSlot = subject.colorSlotIndex,
            subjectColorHex = subject.colorHex,
            priorSplitActiveMs = 0L,
            allowOvertime = resolveAllowOvertime(mode, allowOvertime, prefs),
        )
        lastSubjectForBreak = subject
        lastPomodoroCycleIndex = 0
        persistence.setLastStudiedSubjectId(subject.id)
        applyActiveRuntimeLocked(newRuntime, persist = true, syncService = true)
        return _liveState.value
    }

    private suspend fun applyActiveRuntimeLocked(
        nextRuntime: ActiveRuntime,
        persist: Boolean,
        syncService: Boolean,
    ) {
        cancelScheduledJobsLocked()
        runtime = nextRuntime
        // Optimistic <16ms RAM emit before WAL persistence.
        val emitted = nextRuntime.toLiveTimerState()
        _liveState.value = emitted

        if (persist) {
            persistence.saveActiveTimer(nextRuntime.activeState, nextRuntime.pauses)
        }
        scheduleJobsForRuntimeLocked(nextRuntime)
        if (syncService) {
            serviceController.syncService(emitted)
        }
    }

    // -------------------------------------------------------------------------
    // Background discrete wake schedulers (zero 1Hz polling!)
    // -------------------------------------------------------------------------

    private fun cancelScheduledJobsLocked() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        dayBoundaryJob?.cancel()
        dayBoundaryJob = null
        targetPhaseJob?.cancel()
        targetPhaseJob = null
    }

    private fun scheduleJobsForRuntimeLocked(current: ActiveRuntime) {
        val s = current.activeState
        val isTicking = s.status == TimerStatus.RUNNING || s.status == TimerStatus.OVERTIME
        if (!isTicking) return

        if (!s.isBreak) {
            scheduleHeartbeatJobLocked(s.sessionId)
            scheduleDayBoundaryJobLocked(current)
        }
        if (s.targetDurationMs != null && !s.isOvertime) {
            scheduleTargetPhaseJobLocked(current)
        }
    }

    private fun scheduleHeartbeatJobLocked(expectedSessionId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = engineScope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                mutex.withLock {
                    val current = runtime ?: return@launch
                    if (current.activeState.sessionId != expectedSessionId) return@launch
                    val status = current.activeState.status
                    if (status != TimerStatus.RUNNING && status != TimerStatus.OVERTIME) return@launch
                    flushHeartbeatCheckpointLocked(markShutdown = false)
                }
            }
        }
    }

    private fun scheduleDayBoundaryJobLocked(current: ActiveRuntime) {
        dayBoundaryJob?.cancel()
        val expectedSessionId = current.activeState.sessionId
        dayBoundaryJob = engineScope.launch {
            while (isActive) {
                val delayMs = mutex.withLock {
                    val active = runtime ?: return@launch
                    if (active.activeState.sessionId != expectedSessionId) return@launch
                    if (active.activeState.isBreak) return@launch
                    val st = active.activeState.status
                    if (st != TimerStatus.RUNNING && st != TimerStatus.OVERTIME) return@launch

                    val nowElapsed = clock.elapsedRealtimeMs()
                    val derivedNowUtc = computeMonotonicEndUtc(active.activeState, nowElapsed)
                    val zoneId = resolveZoneId(active.activeState.timezoneId)
                    val nextResetUtc = StudyDayKey.nextDayResetUtcMs(
                        nowUtcMs = active.activeState.sessionStartUtcMs,
                        zoneId = zoneId,
                        dayResetMinutes = active.activeState.dayResetMinutes,
                    )
                    val remaining = nextResetUtc - derivedNowUtc
                    if (remaining <= 0L) {
                        val prefs = persistence.getUserPreferences()
                        performDayBoundarySplitLocked(active, nowElapsed, prefs)
                        // Re-anchor changed sessionId; performDayBoundarySplitLocked schedules the next watcher.
                        return@launch
                    }
                    remaining
                }
                delay(delayMs.coerceAtLeast(1L))
            }
        }
    }

    private fun scheduleTargetPhaseJobLocked(current: ActiveRuntime) {
        targetPhaseJob?.cancel()
        val expectedSessionId = current.activeState.sessionId
        targetPhaseJob = engineScope.launch {
            while (isActive) {
                val delayMs = mutex.withLock {
                    val active = runtime ?: return@launch
                    val s = active.activeState
                    if (s.sessionId != expectedSessionId) return@launch
                    if (s.status != TimerStatus.RUNNING || s.isOvertime) return@launch
                    val targetMs = s.targetDurationMs ?: return@launch

                    val nowElapsed = clock.elapsedRealtimeMs()
                    val live = active.toLiveTimerState()
                    val elapsedMs = if (s.isBreak) {
                        live.computeBreakElapsedMs(nowElapsed)
                    } else {
                        live.computeActiveElapsedMs(nowElapsed)
                    }
                    val remaining = targetMs - elapsedMs
                    if (remaining <= 0L) {
                        handleTargetReachedLocked(active)
                        return@launch
                    }

                    val prefs = persistence.getUserPreferences()
                    val warningMs = prefs.warningCueBeforeEndSec.toLong() * 1_000L
                    if (!active.warningEmitted && warningMs > 0L && targetMs > warningMs) {
                        val timeUntilWarning = remaining - warningMs
                        if (timeUntilWarning <= 0L) {
                            runtime = active.copy(warningEmitted = true)
                            _events.tryEmit(
                                TimerEvent.WarningBeforeEnd(
                                    remainingMs = remaining,
                                    isBreak = s.isBreak,
                                ),
                            )
                            remaining
                        } else {
                            timeUntilWarning
                        }
                    } else {
                        remaining
                    }
                }
                delay(delayMs.coerceAtLeast(1L))
            }
        }
    }

    private suspend fun reconcileElapsedBoundariesLocked(prefs: UserPreferences) {
        val current = runtime ?: return
        val s = current.activeState
        if (s.status != TimerStatus.RUNNING && s.status != TimerStatus.OVERTIME) return

        val nowElapsed = clock.elapsedRealtimeMs()
        if (s.isBreak) {
            val targetMs = s.targetDurationMs ?: return
            val elapsed = current.toLiveTimerState().computeBreakElapsedMs(nowElapsed)
            if (elapsed >= targetMs) {
                handleTargetReachedLocked(current)
            }
            return
        }

        // 1. If a non-overtime target (e.g. Countdown) already completed before or across midnight,
        //    finalize strictly at the target first (DayBoundarySplitter handles any midnight split).
        val initialTargetMs = s.targetDurationMs
        if (initialTargetMs != null && !current.allowOvertime && !s.isOvertime && s.status == TimerStatus.RUNNING) {
            val activeMs = current.toLiveTimerState().computeActiveElapsedMs(nowElapsed)
            if (activeMs >= initialTargetMs) {
                handleTargetReachedLocked(current)
                return
            }
        }

        // 2. Check day boundary crossing while process was dead or during undo window.
        val derivedNowUtc = computeMonotonicEndUtc(s, nowElapsed)
        val zoneId = resolveZoneId(s.timezoneId)
        val nextResetUtc = StudyDayKey.nextDayResetUtcMs(s.sessionStartUtcMs, zoneId, s.dayResetMinutes)
        if (derivedNowUtc >= nextResetUtc) {
            performDayBoundarySplitLocked(current, nowElapsed, prefs)
        }

        // 3. Check target reached for overtime-enabled modes after any day-boundary split.
        val afterSplit = runtime ?: return
        val targetMs = afterSplit.activeState.targetDurationMs
        if (targetMs != null && !afterSplit.activeState.isOvertime && afterSplit.activeState.status == TimerStatus.RUNNING) {
            val activeMs = afterSplit.toLiveTimerState().computeActiveElapsedMs(clock.elapsedRealtimeMs())
            if (activeMs >= targetMs) {
                handleTargetReachedLocked(afterSplit)
            }
        }
    }

    private suspend fun performDayBoundarySplitLocked(
        current: ActiveRuntime,
        nowElapsedMs: Long,
        prefs: UserPreferences,
    ) {
        val s = current.activeState
        val zoneId = resolveZoneId(s.timezoneId)
        val derivedNowUtc = computeMonotonicEndUtc(s, nowElapsedMs)
        val newDayKey = StudyDayKey.fromInstant(derivedNowUtc, zoneId, s.dayResetMinutes)
        val newDayStartUtcMs = newDayKey.dayStartUtcMs(zoneId, s.dayResetMinutes)
        if (newDayStartUtcMs <= s.sessionStartUtcMs) return

        val overshootMs = (derivedNowUtc - newDayStartUtcMs).coerceAtLeast(0L)
        val boundaryElapsedMs = nowElapsedMs - overshootMs
        val splitGroupId = s.splitGroupId ?: UuidV7.generate()

        val closedPauses = current.pauses.mapNotNull { rec ->
            val end = rec.pauseEndUtcMs ?: return@mapNotNull null
            if (end > rec.pauseStartUtcMs) PauseSpan(rec.pauseStartUtcMs, end, rec.reason) else null
        }

        val pieces = DayBoundarySplitter.split(
            startUtcMs = s.sessionStartUtcMs,
            endUtcMs = newDayStartUtcMs,
            pauses = closedPauses,
            zoneId = zoneId,
            dayResetMinutes = s.dayResetMinutes,
            pauseMergeGraceSec = prefs.pauseMergeGraceSec,
            existingSplitGroupId = splitGroupId,
        )

        val nowWallUtc = clock.currentWallUtcMs()
        val materialized = materializeSplitPieces(
            activeState = s.copy(splitGroupId = splitGroupId),
            pieces = pieces,
            nowWallUtcMs = nowWallUtc,
        )
        val committedActiveMs = pieces.sumOf { it.activeDurationMs }

        val remainingTarget = materialized.remainingTargetDurationMs
        val isNowOvertime = s.isOvertime ||
            (remainingTarget != null && remainingTarget == 0L && current.allowOvertime)
        val newStatus = if (isNowOvertime) TimerStatus.OVERTIME else TimerStatus.RUNNING

        val newDayState = s.copy(
            sessionId = UuidV7.generate(),
            splitGroupId = splitGroupId,
            status = newStatus,
            isOvertime = isNowOvertime,
            sessionStartUtcMs = newDayStartUtcMs,
            segmentStartUtcMs = newDayStartUtcMs,
            segmentStartElapsedMs = boundaryElapsedMs,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            pauseCount = 0,
            currentBlockMs = overshootMs,
            longestBlockMs = overshootMs,
            targetDurationMs = remainingTarget,
            lastCheckpointUtcMs = derivedNowUtc,
            lastCheckpointElapsedMs = nowElapsedMs,
        )

        val nextRuntime = current.copy(
            activeState = newDayState,
            pauses = emptyList(),
            priorSplitActiveMs = current.priorSplitActiveMs + committedActiveMs,
        )

        cancelScheduledJobsLocked()
        runtime = nextRuntime
        _liveState.value = nextRuntime.toLiveTimerState()

        persistence.commitFinalizedSessions(
            sessions = materialized.sessions,
            pauses = materialized.pauses,
            tagIdsBySessionId = materialized.tagIdsBySessionId,
            affectedDayKeys = materialized.affectedDayKeys,
            dayResetMinutes = s.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
            nowUtcMs = nowWallUtc,
            clearActiveTimer = false,
            nextActiveTimer = ActiveTimerSnapshot(newDayState, emptyList()),
        )

        scheduleJobsForRuntimeLocked(nextRuntime)
        serviceController.syncService(_liveState.value)

        if (materialized.affectedDayKeys.isNotEmpty()) {
            _events.tryEmit(
                TimerEvent.DayBoundarySplit(
                    subjectId = s.subjectId,
                    splitGroupId = splitGroupId,
                    committedDayKeys = materialized.affectedDayKeys.map(::StudyDayKey).toSet(),
                    newDayKey = newDayKey,
                ),
            )
        }
    }

    private suspend fun handleTargetReachedLocked(current: ActiveRuntime) {
        val s = current.activeState
        val targetMs = s.targetDurationMs ?: return

        if (s.isBreak) {
            val subjectId = s.subjectId
            val subjectName = current.subjectName
            val cycleIndex = s.pomodoroCycleIndex
            cancelScheduledJobsLocked()
            runtime = null
            _liveState.value = LiveTimerState.IDLE
            persistence.clearActiveTimer()
            serviceController.syncService(LiveTimerState.IDLE)
            _events.tryEmit(
                TimerEvent.BreakCompleted(
                    subjectId = subjectId,
                    subjectName = subjectName,
                    pomodoroCycleIndex = cycleIndex,
                ),
            )
            return
        }

        if (current.allowOvertime) {
            val nowElapsed = clock.elapsedRealtimeMs()
            val derivedNowUtc = computeMonotonicEndUtc(s, nowElapsed)
            val overtimeState = s.copy(
                status = TimerStatus.OVERTIME,
                isOvertime = true,
                lastCheckpointUtcMs = derivedNowUtc,
                lastCheckpointElapsedMs = nowElapsed,
            )
            val nextRuntime = current.copy(activeState = overtimeState)
            applyActiveRuntimeLocked(nextRuntime, persist = true, syncService = true)
            _events.tryEmit(
                TimerEvent.OvertimeStarted(
                    sessionId = s.sessionId,
                    subjectId = s.subjectId,
                    subjectName = current.subjectName,
                    mode = s.timerMode,
                    targetDurationMs = targetMs,
                ),
            )
        } else {
            val subjectId = s.subjectId
            val subjectName = current.subjectName
            val mode = s.timerMode
            val stopResult = stopLocked(discardOverride = false, capAtTarget = true)
            _events.tryEmit(
                TimerEvent.TargetCompleted(
                    subjectId = subjectId,
                    subjectName = subjectName,
                    mode = mode,
                    stopResult = stopResult,
                ),
            )
        }
    }

    private suspend fun flushHeartbeatCheckpointLocked(markShutdown: Boolean) {
        val current = runtime
        val s = current?.activeState ?: persistence.loadActiveTimer()?.state ?: return
        if (s.status == TimerStatus.IDLE) return

        val nowElapsed = clock.elapsedRealtimeMs()
        val delta = if (s.status == TimerStatus.RUNNING || s.status == TimerStatus.OVERTIME) {
            (nowElapsed - s.segmentStartElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val checkpointUtc = if (s.status == TimerStatus.PAUSED) {
            s.segmentStartUtcMs
        } else {
            s.segmentStartUtcMs + delta
        }
        val currentBlock = if (s.isBreak) 0L else s.currentBlockMs + delta
        val longestBlock = if (s.isBreak) 0L else maxOf(s.longestBlockMs, currentBlock)

        if (current != null) {
            runtime = current.copy(
                activeState = s.copy(
                    lastCheckpointUtcMs = checkpointUtc,
                    lastCheckpointElapsedMs = nowElapsed,
                    currentBlockMs = currentBlock,
                    longestBlockMs = longestBlock,
                    shutdownDetectedUtcMs = if (markShutdown) checkpointUtc else s.shutdownDetectedUtcMs,
                ),
            )
        }

        persistence.updateActiveCheckpoint(
            lastCheckpointUtcMs = checkpointUtc,
            lastCheckpointElapsedMs = nowElapsed,
            currentBlockMs = currentBlock,
            longestBlockMs = longestBlock,
        )
        if (markShutdown) {
            persistence.markShutdownDetected(checkpointUtc)
        }
    }

    // -------------------------------------------------------------------------
    // Pure finalization helpers
    // -------------------------------------------------------------------------

    private fun prepareFinalization(
        runtime: ActiveRuntime,
        nowElapsedMs: Long,
        nowWallUtcMs: Long,
        prefs: UserPreferences,
        discardOverride: Boolean,
        capAtTarget: Boolean,
    ): PreparedFinalization {
        val s = runtime.activeState
        val rawEndUtcMs = when (s.status) {
            // Trim any trailing open pause so stopping while paused ends at actual study stop time.
            TimerStatus.PAUSED -> s.segmentStartUtcMs
            else -> computeMonotonicEndUtc(s, nowElapsedMs)
        }

        // If non-overtime target completed slightly late (e.g., Doze delay), cap excess strictly at target.
        val targetMs = s.targetDurationMs
        val endUtcMs = if (capAtTarget && targetMs != null && s.status != TimerStatus.PAUSED) {
            val liveActiveMs = runtime.toLiveTimerState().computeActiveElapsedMs(nowElapsedMs)
            val excessMs = (liveActiveMs - targetMs).coerceAtLeast(0L)
            (rawEndUtcMs - excessMs).coerceAtLeast(s.sessionStartUtcMs)
        } else {
            rawEndUtcMs
        }

        val closedPauses = runtime.pauses.mapNotNull { rec ->
            val end = rec.pauseEndUtcMs ?: return@mapNotNull null // Drop trailing open pause
            if (end > rec.pauseStartUtcMs) PauseSpan(rec.pauseStartUtcMs, end, rec.reason) else null
        }

        val zoneId = resolveZoneId(s.timezoneId)
        val pieces = DayBoundarySplitter.split(
            startUtcMs = s.sessionStartUtcMs,
            endUtcMs = endUtcMs,
            pauses = closedPauses,
            zoneId = zoneId,
            dayResetMinutes = s.dayResetMinutes,
            pauseMergeGraceSec = prefs.pauseMergeGraceSec,
            existingSplitGroupId = s.splitGroupId,
        )

        val totalActiveMs = pieces.sumOf { it.activeDurationMs }

        if (discardOverride) {
            return PreparedFinalization.ToDiscard(totalActiveMs, DiscardReason.USER_DISCARDED)
        }

        val minDiscardMs = prefs.minSessionDiscardSec.toLong() * 1_000L
        val meetsThreshold = totalActiveMs >= minDiscardMs ||
            (s.splitGroupId != null && totalActiveMs > 0L)

        if (!meetsThreshold || pieces.isEmpty()) {
            return PreparedFinalization.ToDiscard(totalActiveMs, DiscardReason.BELOW_MINIMUM_DURATION)
        }

        val materialized = materializeSplitPieces(
            activeState = s,
            pieces = pieces,
            nowWallUtcMs = nowWallUtcMs,
        )
        return PreparedFinalization.ToSave(materialized = materialized, totalActiveMs = totalActiveMs)
    }

    private fun materializeSplitPieces(
        activeState: ActiveTimerState,
        pieces: List<SplitSessionPiece>,
        nowWallUtcMs: Long,
    ): MaterializedSessions {
        var remainingTarget = activeState.targetDurationMs
        val sessions = ArrayList<StudySession>(pieces.size)
        val pauses = mutableListOf<SessionPause>()
        val tagIdsBySessionId = LinkedHashMap<String, List<String>>(pieces.size)
        val affectedDayKeys = LinkedHashSet<Int>(pieces.size)

        pieces.forEachIndexed { index, piece ->
            val pieceSessionId = if (index == 0) activeState.sessionId else UuidV7.generate()
            val pieceOvertimeMs = if (remainingTarget == null) {
                0L
            } else {
                val excess = (piece.activeDurationMs - remainingTarget).coerceAtLeast(0L)
                remainingTarget = (remainingTarget - piece.activeDurationMs).coerceAtLeast(0L)
                excess
            }

            sessions += StudySession(
                id = pieceSessionId,
                subjectId = activeState.subjectId,
                subTopicId = activeState.subTopicId,
                todoId = activeState.todoId,
                timerMode = activeState.timerMode,
                startUtcMs = piece.startUtcMs,
                endUtcMs = piece.endUtcMs,
                activeDurationMs = piece.activeDurationMs,
                overtimeMs = pieceOvertimeMs,
                pausedDurationMs = piece.pausedDurationMs,
                pauseCount = piece.pauseCount,
                longestUninterruptedMs = piece.longestUninterruptedMs,
                studyDayKey = piece.studyDayKey,
                timezoneId = activeState.timezoneId,
                utcOffsetMin = piece.utcOffsetMin,
                dayResetMinutes = activeState.dayResetMinutes,
                splitGroupId = piece.splitGroupId,
                isManualEntry = false,
                note = null,
                createdAtMs = nowWallUtcMs,
                updatedAtMs = nowWallUtcMs,
                deletedAtMs = null,
            )

            for (pauseSpan in piece.pauses) {
                pauses += SessionPause(
                    id = UuidV7.generate(),
                    sessionId = pieceSessionId,
                    pauseStartUtcMs = pauseSpan.startUtcMs,
                    pauseEndUtcMs = pauseSpan.endUtcMs,
                    durationMs = pauseSpan.durationMs,
                    reason = pauseSpan.reason,
                )
            }

            if (activeState.tagIds.isNotEmpty()) {
                tagIdsBySessionId[pieceSessionId] = activeState.tagIds
            }
            affectedDayKeys += piece.studyDayKey.value
        }

        return MaterializedSessions(
            sessions = sessions,
            pauses = pauses,
            tagIdsBySessionId = tagIdsBySessionId,
            affectedDayKeys = affectedDayKeys,
            remainingTargetDurationMs = remainingTarget,
        )
    }

    private suspend fun requireSubject(subjectId: String): Subject =
        persistence.getSubject(subjectId)
            ?: throw IllegalArgumentException("Subject not found: $subjectId")

    private fun resolveTargetDurationMs(
        mode: TimerMode,
        overrideMs: Long?,
        prefs: UserPreferences,
    ): Long? = when (mode) {
        TimerMode.STOPWATCH, TimerMode.FLOWMODORO -> null
        TimerMode.POMODORO -> (overrideMs ?: (prefs.pomodoroFocusMin.toLong() * 60_000L)).coerceAtLeast(1_000L)
        TimerMode.COUNTDOWN -> (overrideMs ?: (prefs.countdownDefaultMin.toLong() * 60_000L)).coerceAtLeast(1_000L)
    }

    private fun resolveAllowOvertime(
        mode: TimerMode,
        override: Boolean?,
        prefs: UserPreferences,
    ): Boolean = when (mode) {
        TimerMode.POMODORO -> override ?: prefs.pomodoroAutoOvertime
        TimerMode.COUNTDOWN -> override ?: false
        TimerMode.STOPWATCH, TimerMode.FLOWMODORO -> false
    }

    private fun computeMonotonicEndUtc(state: ActiveTimerState, nowElapsedMs: Long): Long {
        val delta = (nowElapsedMs - state.segmentStartElapsedMs).coerceAtLeast(0L)
        return state.segmentStartUtcMs + delta
    }

    private fun resolveZoneId(timezoneId: String): ZoneId =
        runCatching { ZoneId.of(timezoneId) }.getOrElse { clock.systemZoneId() }

    private fun ActiveRuntime.toLiveTimerState(): LiveTimerState {
        val s = activeState
        val zoneId = resolveZoneId(s.timezoneId)
        val dayKey = StudyDayKey.fromInstant(s.sessionStartUtcMs, zoneId, s.dayResetMinutes)
        return LiveTimerState(
            status = s.status,
            mode = s.timerMode,
            sessionId = s.sessionId,
            splitGroupId = s.splitGroupId,
            subjectId = s.subjectId,
            subjectName = subjectName,
            subjectColorSlot = subjectColorSlot,
            subjectColorHex = subjectColorHex,
            subTopicId = s.subTopicId,
            todoId = s.todoId,
            anchorElapsedMs = s.segmentStartElapsedMs,
            sessionStartUtcMs = s.sessionStartUtcMs,
            accumulatedActiveMs = if (s.isBreak) 0L else s.accumulatedActiveMs,
            priorSplitActiveMs = priorSplitActiveMs,
            pauseStartedElapsedMs = if (s.status == TimerStatus.PAUSED) s.segmentStartElapsedMs else null,
            accumulatedPausedMs = s.accumulatedPausedMs,
            targetDurationMs = s.targetDurationMs,
            isBreak = s.isBreak,
            isOvertime = s.isOvertime || s.status == TimerStatus.OVERTIME,
            breakAccumulatedMs = if (s.isBreak) s.accumulatedActiveMs else 0L,
            pomodoroCycleIndex = s.pomodoroCycleIndex,
            studyDayKey = dayKey,
        )
    }

    private data class ActiveRuntime(
        val activeState: ActiveTimerState,
        val pauses: List<ActivePauseRecord>,
        val subjectName: String,
        val subjectColorSlot: Int,
        val subjectColorHex: String,
        val priorSplitActiveMs: Long,
        val allowOvertime: Boolean,
        val warningEmitted: Boolean = false,
    )

    private data class MaterializedSessions(
        val sessions: List<StudySession>,
        val pauses: List<SessionPause>,
        val tagIdsBySessionId: Map<String, List<String>>,
        val affectedDayKeys: Set<Int>,
        val remainingTargetDurationMs: Long?,
    )

    private sealed interface PreparedFinalization {
        data class ToSave(
            val materialized: MaterializedSessions,
            val totalActiveMs: Long,
        ) : PreparedFinalization

        data class ToDiscard(
            val elapsedActiveMs: Long,
            val reason: DiscardReason,
        ) : PreparedFinalization
    }

    companion object {
        /** Periodic WAL heartbeat interval while running (60 seconds). */
        const val HEARTBEAT_INTERVAL_MS: Long = 60_000L

        /** Tolerance for aligning Session B startUtcMs identically to Session A endUtcMs on switch. */
        private const val WALL_ALIGNMENT_TOLERANCE_MS: Long = 5_000L
    }
}
