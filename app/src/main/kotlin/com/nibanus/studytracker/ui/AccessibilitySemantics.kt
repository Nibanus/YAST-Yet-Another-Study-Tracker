package com.nibanus.studytracker.ui

import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.LiveTimerState

/**
 * Formats a millisecond duration into natural TalkBack-friendly English units
 * (e.g., `"1 hour 24 minutes 9 seconds"`, `"42 minutes 15 seconds"`, `"0 seconds"`).
 *
 * Avoids awkward `"00 colon 42 colon 15"` screen-reader synthesis while staying zero-allocation
 * friendly for on-demand semantics.
 */
fun formatSpokenDuration(
    durationMs: Long,
    includeSeconds: Boolean = true,
): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L)) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L

    val parts = ArrayList<String>(3)
    if (hours > 0L) {
        parts += if (hours == 1L) "1 hour" else "$hours hours"
    }
    if (minutes > 0L) {
        parts += if (minutes == 1L) "1 minute" else "$minutes minutes"
    }
    if (includeSeconds && (seconds > 0L || parts.isEmpty())) {
        parts += if (seconds == 1L) "1 second" else "$seconds seconds"
    } else if (!includeSeconds && parts.isEmpty()) {
        parts += "0 minutes"
    }
    return parts.joinToString(" ")
}

/**
 * Builds an on-demand TalkBack description for an active timer readout without using any
 * 1Hz `liveRegion` announcements (`03-design-system-ux.md` §7.1).
 *
 * Example: `"Active timer, Mathematics, 42 minutes 15 seconds, running"`.
 */
fun formatActiveTimerSpokenDescription(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
    showSeconds: Boolean = true,
    includeSubject: Boolean = true,
): String {
    val subjectLabel = liveTimerState.subjectName.ifBlank { "Focus" }
    val statusWord = when {
        liveTimerState.isPaused -> "paused"
        liveTimerState.isBreak -> "on break"
        liveTimerState.isOvertime -> "in overtime, running"
        liveTimerState.isRunning -> "running"
        else -> "stopped"
    }

    val isCountdownPhase = liveTimerState.isBreak ||
        ((liveTimerState.mode == TimerMode.POMODORO || liveTimerState.mode == TimerMode.COUNTDOWN) &&
            liveTimerState.targetDurationMs != null &&
            !liveTimerState.isOvertime)

    val durationPhrase = when {
        !liveTimerState.isActive -> formatSpokenDuration(0L, includeSeconds = showSeconds)
        liveTimerState.isOvertime && !liveTimerState.isBreak -> {
            val overtimeMs = liveTimerState.computeOvertimeMs(nowElapsedMs)
            "plus ${formatSpokenDuration(overtimeMs, includeSeconds = showSeconds)}"
        }
        isCountdownPhase -> {
            val remainingMs = liveTimerState.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
            val displayMs = if (showSeconds && remainingMs > 0L) {
                ((remainingMs + 999L) / 1_000L) * 1_000L
            } else {
                remainingMs
            }
            "${formatSpokenDuration(displayMs, includeSeconds = showSeconds)} remaining"
        }
        else -> {
            val elapsedMs = liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
            formatSpokenDuration(elapsedMs, includeSeconds = showSeconds)
        }
    }

    return if (includeSubject) {
        val prefix = if (liveTimerState.isBreak) "Break timer" else "Active timer"
        "$prefix, $subjectLabel, $durationPhrase, $statusWord"
    } else {
        "$durationPhrase, $statusWord"
    }
}
