package com.nibanus.studytracker.core.model

import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * High-level runtime status of the active study timer.
 */
@Serializable
enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    OVERTIME,
}

/**
 * Semantic reason recorded alongside each session pause interval.
 */
@Serializable
enum class PauseReason {
    USER_MANUAL,
    PHONE_CALL,
    REBOOT_GAP,
    AUTO_IDLE,
}

/**
 * Available timer face visual styles.
 * v1.0 ships SWISS_MINIMALIST, CHRONOMETER_RING, and CALM_OLED_DIM;
 * MECHANICAL_SPLIT_FLAP and EDITORIAL_VERTICAL expand in v1.5.
 */
@Serializable
enum class TimerFaceId {
    SWISS_MINIMALIST,
    CHRONOMETER_RING,
    CALM_OLED_DIM,
    MECHANICAL_SPLIT_FLAP,
    EDITORIAL_VERTICAL,
}

/**
 * Top-level app appearance preference.
 */
@Serializable
enum class ThemeAppearanceMode {
    SYSTEM,
    DARK,
    LIGHT,
}

/**
 * Android 12+ Material You Dynamic Color integration posture.
 */
@Serializable
enum class DynamicColorMode {
    OFF,
    ACCENT_ONLY,
    FULL_TONAL,
}

/**
 * Self-reported qualitative feel recorded for a finalized study session.
 */
@Serializable
enum class FocusFeel(
    val code: Int,
    val label: String,
) {
    DEEP(code = 1, label = "Deep"),
    STEADY(code = 2, label = "Steady"),
    SCATTERED(code = 3, label = "Scattered"),
    ;

    companion object {
        fun fromCode(code: Int?): FocusFeel? =
            if (code == null) null else entries.firstOrNull { it.code == code }
    }
}

/**
 * Daily subjective sleep & energy context check-in keyed by logical [StudyDayKey].
 *
 * - [energyLevel]: optional `1..5` scale (`1` = drained, `5` = peak)
 * - [sleepHoursTenths]: optional sleep duration in tenths of an hour (e.g. `75` = `7.5h`)
 * - [bedtimeMinutes]: optional clock minute-of-day (`0..1439`, e.g. `23:30` = `1410`, `01:30` = `90`)
 * - [wakeTimeMinutes]: optional clock minute-of-day (`0..1439`, e.g. `08:00` = `480`)
 */
@Serializable
data class DailyCheckIn(
    val studyDayKey: StudyDayKey,
    val energyLevel: Int? = null,
    val sleepHoursTenths: Int? = null,
    val note: String? = null,
    val updatedAtUtcMs: Long,
    val bedtimeMinutes: Int? = null,
    val wakeTimeMinutes: Int? = null,
) {
    /**
     * Effective sleep duration in tenths of an hour: returns [sleepHoursTenths] if explicitly
     * recorded, otherwise derives it from [bedtimeMinutes] and [wakeTimeMinutes] when both are
     * present, or `null` if neither is available.
     */
    val effectiveSleepHoursTenths: Int?
        get() = sleepHoursTenths ?: if (bedtimeMinutes != null && wakeTimeMinutes != null) {
            computeSleepTenthsFromClockMinutes(bedtimeMinutes, wakeTimeMinutes)
        } else {
            null
        }

    /** Sleep duration in hours (`null` when unrecorded). */
    val sleepHours: Double?
        get() = effectiveSleepHoursTenths?.let { it / 10.0 }

    companion object {
        const val MIN_ENERGY_LEVEL: Int = 1
        const val MAX_ENERGY_LEVEL: Int = 5
        const val MIN_SLEEP_TENTHS: Int = 0
        const val MAX_SLEEP_TENTHS: Int = 240
        const val MIN_CLOCK_MINUTE: Int = 0
        const val MAX_CLOCK_MINUTE: Int = 1439

        private const val MINUTES_PER_DAY: Int = 1_440

        /**
         * Computes sleep duration in tenths of an hour from clock minutes-of-day with overnight
         * midnight wrap-around (`((wake - bedtime + 1440) % 1440)` rounded to nearest `0.1h`).
         */
        fun computeSleepTenthsFromClockMinutes(bedtimeMinutes: Int, wakeTimeMinutes: Int): Int {
            val normalizedBed = bedtimeMinutes.mod(MINUTES_PER_DAY)
            val normalizedWake = wakeTimeMinutes.mod(MINUTES_PER_DAY)
            val diffMin = (normalizedWake - normalizedBed).mod(MINUTES_PER_DAY)
            return ((diffMin * 10 + 30) / 60).coerceIn(MIN_SLEEP_TENTHS, MAX_SLEEP_TENTHS)
        }

        /**
         * Formats a clock minute-of-day (normalized into `0..1439`) as 24-hour `"HH:mm"`
         * (e.g. `90` -> `"01:30"`, `1425` -> `"23:45"`).
         */
        fun formatClockMinutes(minutes: Int): String {
            val normalized = minutes.mod(MINUTES_PER_DAY)
            val hours = normalized / 60
            val mins = normalized % 60
            return String.format(Locale.US, "%02d:%02d", hours, mins)
        }
    }
}

/**
 * User-imported local ambient sound file stored inside app-private storage.
 */
@Serializable
data class CustomSound(
    val id: String,
    val title: String,
    val filePath: String,
    val durationMs: Long,
    val createdAtUtcMs: Long,
)

/**
 * Immutable domain representation of a study subject.
 */
@Serializable
data class Subject(
    val id: String,
    val name: String,
    val colorSlotIndex: Int = 0,
    val colorHex: String,
    val iconKey: String = "book",
    val dailyGoalSec: Int = 0,
    val weeklyGoalSec: Int = 0,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long? = null,
)

/**
 * Immutable domain representation of a 1-level child sub-topic under a [Subject].
 */
@Serializable
data class SubTopic(
    val id: String,
    val subjectId: String,
    val name: String,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long? = null,
)

/**
 * Cross-cutting reusable tag assignable to study sessions.
 */
@Serializable
data class Tag(
    val id: String,
    val name: String,
    val colorHex: String? = null,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long? = null,
)

/**
 * Immutable domain representation of a finalized study session.
 */
@Serializable
data class StudySession(
    val id: String,
    val subjectId: String,
    val subTopicId: String? = null,
    val todoId: String? = null,
    val timerMode: TimerMode,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val activeDurationMs: Long,
    val overtimeMs: Long = 0L,
    val pausedDurationMs: Long = 0L,
    val pauseCount: Int = 0,
    val longestUninterruptedMs: Long,
    val studyDayKey: StudyDayKey,
    val timezoneId: String,
    val utcOffsetMin: Int,
    val dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    val splitGroupId: String? = null,
    val isManualEntry: Boolean = false,
    val note: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long? = null,
    val focusFeel: FocusFeel? = null,
)

/**
 * Immutable domain representation of a finalized pause interval inside a [StudySession].
 */
@Serializable
data class SessionPause(
    val id: String,
    val sessionId: String,
    val pauseStartUtcMs: Long,
    val pauseEndUtcMs: Long,
    val durationMs: Long,
    val reason: PauseReason = PauseReason.USER_MANUAL,
)

/**
 * Immutable snapshot of the active timer checkpoint (singleton row id = 1 in Room).
 */
@Serializable
data class ActiveTimerState(
    val sessionId: String,
    val splitGroupId: String? = null,
    val subjectId: String,
    val subTopicId: String? = null,
    val todoId: String? = null,
    val tagIds: List<String> = emptyList(),
    val timerMode: TimerMode,
    val status: TimerStatus,
    val isBreak: Boolean = false,
    val isOvertime: Boolean = false,
    val sessionStartUtcMs: Long,
    val segmentStartUtcMs: Long,
    val segmentStartElapsedMs: Long,
    val accumulatedActiveMs: Long = 0L,
    val accumulatedPausedMs: Long = 0L,
    val pauseCount: Int = 0,
    val currentBlockMs: Long = 0L,
    val longestBlockMs: Long = 0L,
    val targetDurationMs: Long? = null,
    val pomodoroCycleIndex: Int = 0,
    val bootCount: Int = 0,
    val lastCheckpointUtcMs: Long,
    val lastCheckpointElapsedMs: Long,
    val shutdownDetectedUtcMs: Long? = null,
    val timezoneId: String,
    val dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
)

/**
 * User settings backed by Jetpack DataStore Preferences.
 */
@Serializable
data class UserPreferences(
    val dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    val activeThemeId: String = TimerDefaults.DEFAULT_ACTIVE_THEME_ID,
    val oledTrueBlack: Boolean = false,
    val oledDimEnabled: Boolean = true,
    val oledDimTimeoutSec: Int = TimerDefaults.OLED_DIM_TIMEOUT_SEC,
    val oledDimLuminance: Float = TimerDefaults.OLED_DIM_LUMINANCE,
    val oledDimNightAmber: Boolean = false,
    val oledDimHideSeconds: Boolean = false,
    val activeTimerFace: TimerFaceId = TimerFaceId.SWISS_MINIMALIST,
    val minSessionDiscardSec: Int = TimerDefaults.MIN_SESSION_DISCARD_SEC,
    val pauseMergeGraceSec: Int = TimerDefaults.PAUSE_MERGE_GRACE_SEC,
    val dailyTotalGoalSec: Int = TimerDefaults.DEFAULT_DAILY_GOAL_SEC,
    val pomodoroFocusMin: Int = TimerDefaults.DEFAULT_POMODORO_FOCUS_MIN,
    val pomodoroBreakMin: Int = TimerDefaults.DEFAULT_POMODORO_BREAK_MIN,
    val pomodoroAutoOvertime: Boolean = TimerDefaults.DEFAULT_POMODORO_AUTO_OVERTIME,
    val countdownDefaultMin: Int = TimerDefaults.DEFAULT_COUNTDOWN_MIN,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnInFocus: Boolean = true,
    val reduceTransparency: Boolean = false,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.OFF,
    val appearanceMode: ThemeAppearanceMode = ThemeAppearanceMode.DARK,
    val hasSeededStarterSubjects: Boolean = false,
    val flowtimeBreakDivisor: Int = TimerDefaults.DEFAULT_FLOWTIME_BREAK_DIVISOR,
    val forgivingGraceDaysPerWeek: Int = TimerDefaults.DEFAULT_FORGIVING_GRACE_DAYS_PER_WEEK,
    val weeklyTargetDays: Int = TimerDefaults.DEFAULT_WEEKLY_TARGET_DAYS,
    val audioCuesEnabled: Boolean = true,
    val warningCueBeforeEndSec: Int = TimerDefaults.DEFAULT_WARNING_CUE_BEFORE_END_SEC,
    val selectedAmbientSoundId: String? = null,
    val ambientVolume: Float = TimerDefaults.DEFAULT_AMBIENT_VOLUME,
    val wallpaperPath: String? = null,
    val wallpaperScrimAlpha: Float = TimerDefaults.DEFAULT_WALLPAPER_SCRIM_ALPHA,
    val autoBackupTreeUri: String? = null,
    val autoBackupFrequencyDays: Int = 0,
    val lastAutoBackupUtcMs: Long = 0L,
    val lastStudiedSubjectId: String? = null,
    val calendarIcalFeedUrl: String? = null,
) {
    /** Brief pause grace window in milliseconds for uninterrupted-block continuity. */
    val pauseMergeGraceMs: Long
        get() = pauseMergeGraceSec.coerceAtLeast(0) * 1_000L
}

/**
 * Subject row projection paired with today's rollup totals for the Today Home screen.
 */
@Serializable
data class SubjectTodayProgress(
    val subject: Subject,
    val studyDayKey: StudyDayKey,
    val todayActiveMs: Long,
    val todaySessionCount: Int = 0,
    val longestUninterruptedMs: Long = 0L,
    val isActiveNow: Boolean = false,
) {
    val dailyGoalMs: Long
        get() = subject.dailyGoalSec.toLong() * 1_000L

    val progressFraction: Float
        get() = if (dailyGoalMs > 0L) {
            todayActiveMs.toFloat() / dailyGoalMs.toFloat()
        } else {
            0f
        }
}

/**
 * Precomputed per-day, per-subject rollup matching `daily_subject_rollups`.
 */
@Serializable
data class DailySubjectRollup(
    val studyDayKey: StudyDayKey,
    val subjectId: String,
    val totalActiveMs: Long,
    val totalPausedMs: Long,
    val sessionCount: Int,
    val pauseCount: Int,
    val segmentCount: Int,
    val longestUninterruptedMs: Long,
    val deepWorkMs25m: Long,
    val deepWorkMs45m: Long,
    val microUnder10Ms: Long,
    val firstStartUtcMs: Long,
    val lastEndUtcMs: Long,
    val updatedAtMs: Long,
)

/**
 * Materialized uninterrupted active segment matching `active_segments`.
 */
@Serializable
data class ActiveSegment(
    val id: Long = 0L,
    val sessionId: String,
    val subjectId: String,
    val studyDayKey: StudyDayKey,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val durationMs: Long,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val isDeep25: Boolean,
    val isDeep45: Boolean,
)

/**
 * Precomputed hourly activity slice matching `hourly_activity_rollups`.
 */
@Serializable
data class HourlyActivityRollup(
    val studyDayKey: StudyDayKey,
    val hourOfDay: Int,
    val isoWeekday: Int,
    val subjectId: String,
    val totalActiveMs: Long,
    val deepWorkMs25m: Long,
    val sessionCount: Int,
)

/**
 * Pre-bucketed daily duration histogram entry matching `daily_duration_buckets`.
 */
@Serializable
data class DailyDurationBucket(
    val studyDayKey: StudyDayKey,
    val subjectId: String,
    val bucketIdx: Int,
    val blockCount: Int,
    val totalMs: Long,
)
