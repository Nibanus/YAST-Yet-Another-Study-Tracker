package com.nibanus.studytracker.core.timer

import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus

/**
 * Immutable monotonic state emitted by [TimerEngine.liveState] strictly on discrete transitions
 * (start, pause, resume, stop, subject switch, overtime entry, break cycle, day-boundary split).
 *
 * NEVER updated on a 1Hz ticker: UI leaf composables and notifications derive exact live
 * elapsed/remaining durations from [anchorElapsedMs] and `MonotonicClock.elapsedRealtimeMs()`
 * so parent composables experience zero per-second recompositions.
 *
 * All properties are immutable primitives, [String]s, enums, or value classes so Jetpack Compose
 * Strong Skipping treats [LiveTimerState] as stable automatically.
 */
data class LiveTimerState(
    val status: TimerStatus = TimerStatus.IDLE,
    val mode: TimerMode = TimerMode.STOPWATCH,
    val sessionId: String? = null,
    val splitGroupId: String? = null,
    val subjectId: String? = null,
    val subjectName: String = "",
    val subjectColorSlot: Int = 0,
    val subjectColorHex: String = DEFAULT_SUBJECT_COLOR_HEX,
    val subTopicId: String? = null,
    val todoId: String? = null,
    /** Monotonic `elapsedRealtimeMs` anchor when the current active/break segment started. */
    val anchorElapsedMs: Long = 0L,
    /** Wall-clock UTC epoch ms when the current session (or current split day piece) started. */
    val sessionStartUtcMs: Long = 0L,
    /** Net active study milliseconds accumulated in the current logical day before [anchorElapsedMs]. */
    val accumulatedActiveMs: Long = 0L,
    /** Active study ms already committed in earlier logical-day piece(s) of the same continuous run. */
    val priorSplitActiveMs: Long = 0L,
    /** Monotonic `elapsedRealtimeMs` when the current pause began (`null` when not paused). */
    val pauseStartedElapsedMs: Long? = null,
    /** Total paused milliseconds accumulated in the current piece before any open pause. */
    val accumulatedPausedMs: Long = 0L,
    /** Target duration in ms for POMODORO focus, POMODORO break, or COUNTDOWN (`null` for STOPWATCH). */
    val targetDurationMs: Long? = null,
    /** True while in a Pomodoro break phase (rest time, never recorded as study duration). */
    val isBreak: Boolean = false,
    /** True when POMODORO focus or COUNTDOWN crossed [targetDurationMs] and is counting overtime. */
    val isOvertime: Boolean = false,
    /** Break milliseconds accumulated before [anchorElapsedMs] while [isBreak] is true. */
    val breakAccumulatedMs: Long = 0L,
    /** Completed Pomodoro focus cycles in the current chain. */
    val pomodoroCycleIndex: Int = 0,
    /** Logical study day key (YYYYMMDD) of the currently active piece (`null` when IDLE). */
    val studyDayKey: StudyDayKey? = null,
) {
    /** True whenever a study session or break is running, paused, or in overtime. */
    val isActive: Boolean
        get() = status != TimerStatus.IDLE

    /** True whenever the monotonic clock is actively ticking (RUNNING or OVERTIME). */
    val isRunning: Boolean
        get() = status == TimerStatus.RUNNING || status == TimerStatus.OVERTIME

    /** True when the current study session or break is paused. */
    val isPaused: Boolean
        get() = status == TimerStatus.PAUSED

    /**
     * Pure deterministic computation of net active study milliseconds elapsed in the current
     * logical day as of monotonic timestamp [nowElapsedMs].
     *
     * Returns `0L` while [status] is [TimerStatus.IDLE] or while [isBreak] is true so break
     * periods never inflate study totals.
     */
    fun computeActiveElapsedMs(nowElapsedMs: Long): Long {
        if (status == TimerStatus.IDLE || isBreak) return 0L
        return when (status) {
            TimerStatus.RUNNING, TimerStatus.OVERTIME -> {
                val delta = (nowElapsedMs - anchorElapsedMs).coerceAtLeast(0L)
                accumulatedActiveMs + delta
            }
            TimerStatus.PAUSED -> accumulatedActiveMs
            TimerStatus.IDLE -> 0L
        }
    }

    /**
     * Total continuous study duration across any automatic day-reset boundary splits during this
     * uninterrupted run (`priorSplitActiveMs + computeActiveElapsedMs(nowElapsedMs)`).
     */
    fun computeContinuousSessionElapsedMs(nowElapsedMs: Long): Long =
        if (isBreak || status == TimerStatus.IDLE) 0L else priorSplitActiveMs + computeActiveElapsedMs(nowElapsedMs)

    /**
     * Pure computation of elapsed milliseconds in the active Pomodoro break phase (`0L` when not on break).
     */
    fun computeBreakElapsedMs(nowElapsedMs: Long): Long {
        if (!isBreak || status == TimerStatus.IDLE) return 0L
        return when (status) {
            TimerStatus.RUNNING, TimerStatus.OVERTIME -> {
                val delta = (nowElapsedMs - anchorElapsedMs).coerceAtLeast(0L)
                breakAccumulatedMs + delta
            }
            TimerStatus.PAUSED -> breakAccumulatedMs
            TimerStatus.IDLE -> 0L
        }
    }

    /**
     * Pure computation of remaining target milliseconds for POMODORO focus, POMODORO break, or
     * COUNTDOWN modes. Clamps to `0L` once target is reached; returns `null` for STOPWATCH or IDLE.
     */
    fun computeDisplayRemainingMs(nowElapsedMs: Long): Long? {
        if (status == TimerStatus.IDLE) return null
        val target = targetDurationMs ?: return null
        val elapsed = if (isBreak) {
            computeBreakElapsedMs(nowElapsedMs)
        } else {
            computeActiveElapsedMs(nowElapsedMs)
        }
        return (target - elapsed).coerceAtLeast(0L)
    }

    /**
     * Pure computation of overtime milliseconds accrued past [targetDurationMs] (non-break modes only).
     */
    fun computeOvertimeMs(nowElapsedMs: Long): Long {
        if (status == TimerStatus.IDLE || isBreak) return 0L
        val target = targetDurationMs ?: return 0L
        val active = computeActiveElapsedMs(nowElapsedMs)
        return if (isOvertime || active > target) {
            (active - target).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    /**
     * Pure computation of the currently open pause duration (`0L` when not paused).
     */
    fun computeCurrentPauseMs(nowElapsedMs: Long): Long {
        val started = pauseStartedElapsedMs ?: return 0L
        return if (status == TimerStatus.PAUSED) {
            (nowElapsedMs - started).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    /**
     * Pure computation of total paused milliseconds in the current piece (including any open pause).
     */
    fun computeTotalPausedMs(nowElapsedMs: Long): Long =
        accumulatedPausedMs + computeCurrentPauseMs(nowElapsedMs)

    /**
     * Pure computation of the Flowtime (Flowmodoro) earned break duration in milliseconds from
     * active focus time (`activeElapsedMs / divisor.coerceIn(3, 6)`), enforcing a minimum `60s`
     * break whenever at least `60s` (`60_000L`) has been studied.
     */
    fun computeEarnedBreakMs(nowElapsedMs: Long, divisor: Int): Long {
        if (status == TimerStatus.IDLE || isBreak) return 0L
        val activeMs = computeContinuousSessionElapsedMs(nowElapsedMs)
        if (activeMs <= 0L) return 0L
        val clampedDivisor = divisor.coerceIn(
            TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR,
            TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR,
        )
        val rawEarnedMs = activeMs / clampedDivisor.toLong()
        return if (activeMs >= TimerDefaults.MIN_FLOWTIME_EARNED_BREAK_MS) {
            rawEarnedMs.coerceAtLeast(TimerDefaults.MIN_FLOWTIME_EARNED_BREAK_MS)
        } else {
            rawEarnedMs
        }
    }

    /**
     * Pure target completion fraction in `[0f, 1f]` for Chronometer Ring / Flowtime Break / Countdown.
     */
    fun computeProgressFraction(nowElapsedMs: Long): Float {
        val target = targetDurationMs ?: return 0f
        if (target <= 0L || status == TimerStatus.IDLE) return if (isOvertime) 1f else 0f
        val elapsed = if (isBreak) computeBreakElapsedMs(nowElapsedMs) else computeActiveElapsedMs(nowElapsedMs)
        return (elapsed.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    }

    companion object {
        const val DEFAULT_SUBJECT_COLOR_HEX: String = "#6366F1"
        val IDLE: LiveTimerState = LiveTimerState()
    }
}
