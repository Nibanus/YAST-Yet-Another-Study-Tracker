package com.nibanus.studytracker.core.timer

import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerMode

/**
 * Reason why a stopped session was discarded instead of persisted to `study_sessions`.
 */
enum class DiscardReason {
    /** Net active duration fell below `UserPreferences.minSessionDiscardSec` (default 15s). */
    BELOW_MINIMUM_DURATION,

    /** Caller explicitly passed `discardOverride = true`. */
    USER_DISCARDED,
}

/**
 * Outcome returned by [TimerEngine.stop].
 */
sealed interface StopSessionResult {
    /** Session met save criteria and was committed atomically to Room + materialized rollups. */
    data class Saved(
        val sessions: List<StudySession>,
        val totalActiveMs: Long,
        val affectedDayKeys: Set<StudyDayKey>,
    ) : StopSessionResult

    /** Session was discarded cleanly without creating `study_sessions` rows. */
    data class Discarded(
        val subjectId: String,
        val elapsedActiveMs: Long,
        val reason: DiscardReason,
    ) : StopSessionResult

    /** An active Pomodoro break was ended (breaks are never stored as study sessions). */
    data class BreakEnded(
        val subjectId: String,
        val breakElapsedMs: Long,
    ) : StopSessionResult

    /** Timer was already [com.nibanus.studytracker.core.model.TimerStatus.IDLE]. */
    data object AlreadyIdle : StopSessionResult
}

/**
 * Single-use token returned by [TimerEngine.switchSubject] enabling instant atomic rollback
 * via [TimerEngine.undoSwitch] (e.g. from an accidental-tap Undo snackbar).
 */
data class UndoSwitchToken(
    val tokenId: String,
    val previousSubjectId: String,
    val previousSubjectName: String,
    val newSubjectId: String,
    val newSessionId: String,
    val switchedAtUtcMs: Long,
    internal val committedSessionIds: List<String>,
    internal val affectedDayKeys: Set<Int>,
    internal val previousSnapshot: ActiveTimerSnapshot,
    internal val previousSubjectColorSlot: Int,
    internal val previousSubjectColorHex: String,
    internal val previousPriorSplitActiveMs: Long,
    internal val previousAllowOvertime: Boolean,
)

/**
 * Atomic outcome returned by [TimerEngine.switchSubject].
 */
data class SwitchSubjectResult(
    val previousStopResult: StopSessionResult,
    val newState: LiveTimerState,
    val undoToken: UndoSwitchToken?,
)

/**
 * Outcome category returned by [TimerEngine.recoverOnStartupOrBoot].
 */
enum class BootRecoveryOutcome {
    /** Device rebooted mid-session; active duration was safely capped at last heartbeat/shutdown and saved. */
    FINALIZED_AFTER_REBOOT,

    /** Device rebooted mid-session, but safe capped duration was below the minimum discard threshold. */
    DISCARDED_SHORT_SESSION,

    /** Device rebooted during a Pomodoro break; transient break checkpoint was cleared cleanly. */
    BREAK_CLEARED,

    /** Same boot (process killed by OEM without reboot); active session restored losslessly in memory. */
    RESUMED_IN_MEMORY,
}

/**
 * Result produced by [TimerEngine.recoverOnStartupOrBoot] whenever a persisted `active_timer_state`
 * existed on startup or after device boot.
 */
data class BootRecoveryResult(
    val outcome: BootRecoveryOutcome,
    val subjectId: String,
    val subjectName: String,
    val recoveredActiveMs: Long,
    val savedSessions: List<StudySession> = emptyList(),
    val wasCleanShutdown: Boolean = false,
    val cappedAtUtcMs: Long? = null,
) {
    /** True when recovery resolved a device reboot rather than a same-boot process restart. */
    val wasRebootRecovery: Boolean
        get() = outcome != BootRecoveryOutcome.RESUMED_IN_MEMORY

    /** True when a user-facing recovery notification should be posted. */
    val shouldNotifyUser: Boolean
        get() = outcome == BootRecoveryOutcome.FINALIZED_AFTER_REBOOT
}

/**
 * Discrete one-shot engine events emitted via [TimerEngine.events] for haptics, chimes, and
 * service/notification reactions.
 */
sealed interface TimerEvent {
    data class OvertimeStarted(
        val sessionId: String,
        val subjectId: String,
        val subjectName: String,
        val mode: TimerMode,
        val targetDurationMs: Long,
    ) : TimerEvent

    data class TargetCompleted(
        val subjectId: String,
        val subjectName: String,
        val mode: TimerMode,
        val stopResult: StopSessionResult,
    ) : TimerEvent

    data class BreakCompleted(
        val subjectId: String,
        val subjectName: String,
        val pomodoroCycleIndex: Int,
    ) : TimerEvent

    data class DayBoundarySplit(
        val subjectId: String,
        val splitGroupId: String,
        val committedDayKeys: Set<StudyDayKey>,
        val newDayKey: StudyDayKey,
    ) : TimerEvent

    /**
     * Emitted once at `UserPreferences.warningCueBeforeEndSec` before a Countdown focus session
     * or Break countdown finishes (strictly when `targetDurationMs > warningMs && warningCueBeforeEndSec > 0`).
     */
    data class WarningBeforeEnd(
        val remainingMs: Long,
        val isBreak: Boolean,
    ) : TimerEvent
}
