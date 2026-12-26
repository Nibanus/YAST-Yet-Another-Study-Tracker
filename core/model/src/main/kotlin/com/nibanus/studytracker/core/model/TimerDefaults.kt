package com.nibanus.studytracker.core.model

/**
 * Canonical Phase 0+ timer, display, and analytics defaults locked for Yet Another Study Tracker (YAST).
 */
object TimerDefaults {
    /** Default logical day-reset boundary: 00:00 midnight (configurable 0..360 in 30m steps). */
    const val DEFAULT_DAY_RESET_MINUTES: Int = 0
    const val MIN_DAY_RESET_MINUTES: Int = 0
    const val MAX_DAY_RESET_MINUTES: Int = 360
    const val DAY_RESET_STEP_MINUTES: Int = 30

    /** Sessions shorter than this threshold are eligible for clean discard. */
    const val MIN_SESSION_DISCARD_SEC: Int = 15

    /** Brief pauses up to this threshold merge adjacent uninterrupted focus blocks. */
    const val PAUSE_MERGE_GRACE_SEC: Int = 15
    const val PAUSE_MERGE_GRACE_MS: Long = PAUSE_MERGE_GRACE_SEC * 1_000L

    /** Default daily cumulative study target (4 hours). */
    const val DEFAULT_DAILY_GOAL_SEC: Int = 14_400

    /** Locked OLED Dim Mode defaults. */
    const val OLED_DIM_TIMEOUT_SEC: Int = 60
    const val OLED_DIM_LUMINANCE: Float = 0.28f

    /** Default Pomodoro & Countdown durations. */
    const val DEFAULT_POMODORO_FOCUS_MIN: Int = 25
    const val DEFAULT_POMODORO_BREAK_MIN: Int = 5
    const val DEFAULT_POMODORO_AUTO_OVERTIME: Boolean = true
    const val DEFAULT_COUNTDOWN_MIN: Int = 45

    /** Default built-in starter theme ID. */
    const val DEFAULT_ACTIVE_THEME_ID: String = "obsidian_studio"

    /** Deterministic focus-quality thresholds (milliseconds). */
    const val MICRO_FRAGMENTATION_THRESHOLD_10M_MS: Long = 10L * 60_000L
    const val DEEP_WORK_THRESHOLD_25M_MS: Long = 25L * 60_000L
    const val DEEP_WORK_THRESHOLD_45M_MS: Long = 45L * 60_000L

    /** Number of OKLCH-balanced subject palette slots (0..11). */
    const val SUBJECT_COLOR_SLOT_COUNT: Int = 12
}
