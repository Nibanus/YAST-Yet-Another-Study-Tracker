package com.nibanus.studytracker.core.model

import kotlinx.serialization.Serializable

/**
 * Supported study timer modes.
 * v1.0 ships STOPWATCH, POMODORO, and COUNTDOWN; FLOWMODORO activates in v1.5.
 */
@Serializable
enum class TimerMode {
    STOPWATCH,
    POMODORO,
    COUNTDOWN,
    FLOWMODORO,
}
