package com.nibanus.studytracker.core.model

/**
 * Canonical Phase 0+ timer defaults locked for Nibanus's Study Tracker.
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
}
