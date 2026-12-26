package com.nibanus.studytracker.core.model

import kotlinx.serialization.Serializable

/**
 * Supported study timer modes.
 *
 * Active v1.5 UX exposes three modes: [STOPWATCH], [FLOWMODORO] (Flowtime), and [COUNTDOWN].
 * [POMODORO] is retained strictly for backwards-compatible deserialization of legacy Room rows
 * and maps cleanly to [FLOWMODORO] via [toActiveUiMode].
 */
@Serializable
enum class TimerMode {
    STOPWATCH,
    POMODORO,
    COUNTDOWN,
    FLOWMODORO,
    ;

    /** Maps deprecated legacy [POMODORO] rows/defaults cleanly to [FLOWMODORO] in active UX. */
    fun toActiveUiMode(): TimerMode = if (this == POMODORO) FLOWMODORO else this

    companion object {
        /** The 3 active timer modes exposed in YAST v1.5 UI (Pomodoro removed from UX). */
        val ACTIVE_MODES: List<TimerMode> = listOf(STOPWATCH, FLOWMODORO, COUNTDOWN)
    }
}
