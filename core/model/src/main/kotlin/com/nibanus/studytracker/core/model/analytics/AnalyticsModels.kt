package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/**
 * Top-level analytics granularity selector aligned with `04-analytics-themes.md` §1.2.2.
 */
@Serializable
enum class AnalyticsPeriod {
    DAY,
    WEEK,
    MONTH,
    YEAR,
}

/**
 * Contribution calendar heatmap intensity scaling mode (`04-analytics-themes.md` §1.2.3).
 */
@Serializable
enum class HeatmapMode {
    /** Fixed tiers relative to the user's daily study goal (`0%`, `<35%`, `<70%`, `<100%`, `>=100%`). */
    GOAL_RELATIVE,

    /** Empirical quartiles (`Q1`, `Q2`, `Q3`) computed over non-zero study days in the window. */
    ADAPTIVE_QUARTILE,
}

/**
 * Inclusive logical study-day range `[startDayKey, endDayKey]` for an [AnalyticsPeriod].
 */
@Serializable
data class AnalyticsDateRange(
    val startDayKey: StudyDayKey,
    val endDayKey: StudyDayKey,
    val period: AnalyticsPeriod,
) {
    /** Number of calendar logical days covered by this inclusive range (at least 1). */
    val totalDays: Int
        get() = (ChronoUnit.DAYS.between(startDayKey.toLocalDate(), endDayKey.toLocalDate()).toInt() + 1)
            .coerceAtLeast(1)
}

/**
 * Subject slice inside a period breakdown, with Hamilton-apportioned percentages guaranteed to sum
 * to exact `100%` (`sharePercent`) and `100.0%` (`shareTenthsPercent` == 1000) when total > 0.
 */
@Serializable
data class SubjectShare(
    val subjectId: String,
    val subjectName: String,
    val colorSlotIndex: Int,
    val colorHex: String,
    val activeMs: Long,
    val pausedMs: Long,
    val sessionCount: Int,
    val sharePercent: Int,
    val shareTenthsPercent: Int,
    val priorShareTenthsPercent: Int? = null,
) {
    /** Normalized share in `[0f, 1f]` derived from [shareTenthsPercent]. */
    val shareFraction: Float
        get() = shareTenthsPercent / 1_000f

    /** Signed drift in tenths of a percentage point vs the prior period (`+114` = `+11.4pp`). */
    val driftTenthsPp: Int?
        get() = priorShareTenthsPercent?.let { shareTenthsPercent - it }
}

/**
 * Single bar/point in a Period chart series:
 * - `DAY`: 24 hourly buckets (ordered from `dayResetMinutes`)
 * - `WEEK`: 7 daily buckets (Mon..Sun)
 * - `MONTH`: 28..31 daily buckets (`1..N`)
 * - `YEAR`: 12 monthly buckets (`Jan..Dec`)
 */
@Serializable
data class PeriodSeriesBucket(
    val label: String,
    val startDayKey: StudyDayKey,
    val endDayKey: StudyDayKey,
    val totalActiveMs: Long,
    val subjectActiveMs: Map<String, Long> = emptyMap(),
    val isRestDay: Boolean = false,
)

/**
 * Complete deterministic period breakdown (totals, averages, prior-period delta, subject shares,
 * and chart bar/point series).
 */
@Serializable
data class PeriodBreakdown(
    val range: AnalyticsDateRange,
    val totalActiveMs: Long,
    val totalPausedMs: Long,
    val totalSessions: Int,
    val activeDays: Int,
    val totalDaysInRange: Int,
    val dailyAverageMs: Long,
    val activeDayAverageMs: Long,
    val priorPeriodActiveMs: Long,
    val deltaMs: Long,
    val deltaPercent: Float?,
    val longestUninterruptedMs: Long,
    val subjectBreakdown: List<SubjectShare>,
    val series: List<PeriodSeriesBucket>,
)

/**
 * Single logical day cell in a multi-month or full-year Contribution Calendar Heatmap.
 */
@Serializable
data class HeatmapCell(
    val dayKey: StudyDayKey,
    val activeMs: Long,
    /** Discrete perceptual intensity level in `0..4`. */
    val intensityLevel: Int,
    val isRestDay: Boolean = false,
    /** True when `activeMs >= 125%` of `dailyGoalMs` (goal-relative bonus indicator). */
    val exceedsBonusGoal: Boolean = false,
)

/**
 * Chronological contribution calendar heatmap grid (`[startDayKey..endDayKey]`).
 */
@Serializable
data class ContributionHeatmap(
    val startDayKey: StudyDayKey,
    val endDayKey: StudyDayKey,
    val mode: HeatmapMode,
    val subjectFilterId: String?,
    val dailyGoalMs: Long,
    val cells: List<HeatmapCell>,
    val maxActiveMs: Long,
    val activeDaysCount: Int,
    val restDaysCount: Int,
    /** Quartile boundaries `[Q1, Q2, Q3]` in ms when [mode] == [HeatmapMode.ADAPTIVE_QUARTILE]. */
    val quartileThresholdsMs: List<Long> = emptyList(),
)

/**
 * Deterministic focus quality and fragmentation telemetry (`04-analytics-themes.md` §1.3.2).
 */
@Serializable
data class FocusQualityMetrics(
    val totalSessions: Int,
    val totalSegments: Int,
    val totalActiveMs: Long,
    val totalPausedMs: Long,
    val totalPauseCount: Int,
    /** Exact Type-7 linear-interpolated median uninterrupted block duration. */
    val medianBlockMs: Long,
    /** Exact Type-7 linear-interpolated 90th-percentile uninterrupted block duration. */
    val p90BlockMs: Long,
    val longestUninterruptedMs: Long,
    /** Null when `totalActiveMs < 15m` to avoid small-denominator spikes. */
    val pausesPerHour: Float?,
    /** Share (`0f..1f`) of total active time inside uninterrupted segments `>= 25m`. */
    val deepWorkRatio25m: Float,
    /** Share (`0f..1f`) of total active time inside uninterrupted segments `>= 45m`. */
    val deepWorkRatio45m: Float,
    /** Share (`0f..1f`) of total active time inside fragmented `< 10m` segments. */
    val microFragmentationRatio: Float,
)

/**
 * Daily point along the rolling 7d/30d momentum trend curve.
 */
@Serializable
data class RollingTrendPoint(
    val dayKey: StudyDayKey,
    val activeMs: Long,
    val sma7Ms: Long,
    val sma30Ms: Long,
    val ewma7Ms: Long,
    val isRestDay: Boolean = false,
)

/**
 * Rolling 7-day & 30-day momentum, consistency (`CR_30`), and humane Rest-Day-bridged streaks
 * (`04-analytics-themes.md` §1.3.3).
 */
@Serializable
data class MomentumMetrics(
    val anchorDayKey: StudyDayKey,
    val sma7Ms: Long,
    val sma30Ms: Long,
    val ewma7Ms: Long,
    /** `sma7Ms / sma30Ms` when `sma30Ms >= 5m`, otherwise `null`. */
    val momentumRatio: Float?,
    /** 14-day OLS linear velocity slope in minutes/day per day. */
    val slope14MinPerDaySq: Float,
    /** Consistency rate (`0f..1f`) over last 30 days respecting planned & ad-hoc Rest Days. */
    val consistencyRate30: Float,
    /** Coefficient of variation over non-zero active days in the last 30d (lower = steadier). */
    val coefficientOfVariation30: Float?,
    /** Current study streak in days; Rest Days neither break nor inflate the count. */
    val currentStreakDays: Int,
    /** Longest study streak across the supplied history; Rest Days neither break nor inflate. */
    val longestStreakDays: Int,
    /** Current consecutive days meeting `>= dailyGoalMs` (bridging Rest Days). */
    val currentGoalStreakDays: Int,
    val trendPoints: List<RollingTrendPoint>,
    /** Forgiving streak allowing up to `graceDaysPerWeek` missed non-rest days per ISO week (Rest Days remain neutral bridges). */
    val forgivingStreakDays: Int = currentStreakDays,
    /** Distinct active study days in the current ISO week (Mon..Sun containing [anchorDayKey]). */
    val weeklyActiveDays: Int = 0,
    /** User's target active study days per week (`1..7`). */
    val weeklyTargetDays: Int = TimerDefaults.DEFAULT_WEEKLY_TARGET_DAYS,
    /** Guilt-free weekly consistency ratio in `[0f, 1f]`. */
    val weeklyConsistencyRatio: Float = 0f,
    /** Number of forgiving grace days consumed in the current ISO week. */
    val graceDaysUsedThisWeek: Int = 0,
)

/**
 * Deterministic D-Day daily-pace readout for v1.0 (`04-analytics-themes.md` §1.3.4).
 */
@Serializable
data class DDayPaceReadout(
    val goalId: String,
    val title: String,
    val targetDayKey: StudyDayKey,
    val startDayKey: StudyDayKey,
    val targetTotalHours: Double,
    val completedHours: Double,
    val todayCompletedHours: Double,
    val remainingHours: Double,
    /** Signed calendar days from `todayKey` to `targetDayKey` (`>0` left, `0` today, `<0` past). */
    val daysLeft: Int,
    /** Non-rest study days remaining in `[todayKey, targetDayKey)`. */
    val remainingStudyDays: Int,
    /** Required daily study hours from today onward to hit [targetTotalHours]. */
    val requiredDailyHours: Double,
    /** Live updated required daily hours for tomorrow onward after accounting for today's study. */
    val requiredFutureDailyHours: Double,
    /** Observed rolling 7-day daily study pace (hours/day). */
    val rolling7dDailyHours: Double,
    /** Observed rolling 14-day daily study pace (hours/day). */
    val rolling14dDailyHours: Double,
    /** Signed pace delta (`rolling7dDailyHours - requiredDailyHours`): positive = ahead, negative = behind. */
    val paceDeltaHoursPerDay: Double,
    /** Clamped `[0f, 1f]` completion progress. */
    val progressFraction: Float,
    /** Concise deterministic status label (e.g., `"+0.4h/d ahead"`, `"-0.3h/d behind"`, `"On pace"`). */
    val formattedPaceDelta: String,
    val isOnTrack: Boolean,
)
