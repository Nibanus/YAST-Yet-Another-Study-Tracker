package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Primary metric mode displayed by the Hobonichi-style `1..31` Monthly Chronicle view.
 */
@Serializable
enum class ChronicleMetricMode {
    STUDY,
    SLEEP,
}

/**
 * Single calendar-day row (`1..lengthOfMonth`) inside [MonthlyChronicleReport].
 */
@Serializable
data class ChronicleDayRow(
    val dayKey: StudyDayKey,
    val dayOfMonth: Int,
    val isoWeekday: Int,
    val isWeekend: Boolean,
    val isToday: Boolean,
    val isFuture: Boolean,
    val isRestDay: Boolean,
    val isDDayMilestone: Boolean,
    val dDayTitle: String?,
    val studyDurationMs: Long,
    /** Earliest local wall-clock minute-of-day (`0..1439`) studied on this logical day. */
    val studyStartMinuteOfDay: Int?,
    /** Latest local wall-clock minute-of-day (`0..1439`) studied on this logical day. */
    val studyEndMinuteOfDay: Int?,
    val dominantSubjectColorSlot: Int?,
    val sessionCount: Int,
    /** Effective sleep duration in tenths of an hour (`DailyCheckIn.effectiveSleepHoursTenths`). */
    val sleepHoursTenths: Int?,
    /** Clock minute-of-day (`0..1439`) for bedtime. */
    val bedtimeMinutes: Int?,
    /** Clock minute-of-day (`0..1439`) for wake time. */
    val wakeTimeMinutes: Int?,
    /** Subjective energy rating (`1..5`). */
    val energyLevel: Int?,
    /** Trimmed daily journal/check-in note. */
    val note: String?,
    val completedHabitsCount: Int,
    val totalActiveHabitsCount: Int,
    val habitCompletionRatio: Float,
    /** Up to 6 color slot indices of active habits completed on this day (in habit sort order). */
    val habitCompletedColorSlots: List<Int>,
)

/**
 * Footer summary distribution bucket (e.g. `"< 1 AM" -> 12d` or `"Goal met" -> 18d`).
 */
@Serializable
data class ChronicleSummaryBucket(
    val label: String,
    val count: Int,
    val unit: String = "d",
)

/**
 * Complete deterministic Hobonichi-style `1..31` Monthly Chronicle projection ready for rendering.
 */
@Serializable
data class MonthlyChronicleReport(
    val year: Int,
    val month: Int,
    /** Uppercase 3-letter `Locale.US` month abbreviation (e.g. `"DEC"`, `"MAR"`). */
    val monthShortLabel: String,
    val mode: ChronicleMetricMode,
    /** Exact calendar days `1..yearMonth.lengthOfMonth()` in chronological order. */
    val days: List<ChronicleDayRow>,
    /** Sleep: `"Avg bedtime"`; Study: `"Avg start"`. */
    val primaryAverageLabel: String,
    /** Formatted average value (e.g. `"01:30"`) or `"—"` when unlogged. */
    val primaryAverageValue: String,
    /** Sleep: `"Avg wake"`; Study: `"Avg study"`. */
    val secondaryAverageLabel: String,
    /** Formatted average value (e.g. `"08:00"`, `"3h 40m"`) or `"—"` when unlogged. */
    val secondaryAverageValue: String,
    val loggedDaysCount: Int,
    /** Sleep: `11` (`0..11h` scale); Study: nice even ceiling in `[6, 14]`. */
    val maxBarHours: Int,
    /** Sleep: `22`; Study: `6`. */
    val clockAxisStartHour: Int,
    /** Sleep: `7` (`22..05`); Study: `18` (`06..24`). */
    val clockAxisSpanHours: Int,
    /** Sleep: `[22, 23, 0, 1, 2, 3, 4, 5]`; Study: `[6, 9, 12, 15, 18, 21, 0]`. */
    val clockAxisTicks: List<Int>,
    val leftBuckets: List<ChronicleSummaryBucket>,
    val rightBuckets: List<ChronicleSummaryBucket>,
)

/**
 * Pure-JVM, 100% deterministic calculator powering the Monthly Chronicle ledger across both
 * [ChronicleMetricMode.STUDY] and [ChronicleMetricMode.SLEEP] modes.
 */
object MonthlyChronicleCalculator {

    private const val MINUTES_PER_DAY: Int = 1_440
    private const val HOUR_MS: Long = 3_600_000L
    private const val FOUR_HOURS_MS: Long = 4L * HOUR_MS
    private const val MAX_HABIT_COLOR_DOTS: Int = 6
    private const val EM_DASH: String = "—"

    const val SLEEP_MAX_BAR_HOURS: Int = 11
    const val SLEEP_AXIS_START_HOUR: Int = 22
    const val SLEEP_AXIS_SPAN_HOURS: Int = 7
    val SLEEP_AXIS_TICKS: List<Int> = listOf(22, 23, 0, 1, 2, 3, 4, 5)

    const val STUDY_MIN_MAX_BAR_HOURS: Int = 6
    const val STUDY_MAX_BAR_HOURS: Int = 14
    const val STUDY_AXIS_START_HOUR: Int = 6
    const val STUDY_AXIS_SPAN_HOURS: Int = 18
    val STUDY_AXIS_TICKS: List<Int> = listOf(6, 9, 12, 15, 18, 21, 0)

    const val BEDTIME_AVERAGE_ANCHOR_HOUR: Int = 18
    const val WAKE_AVERAGE_ANCHOR_HOUR: Int = 0
    const val STUDY_START_AVERAGE_ANCHOR_HOUR: Int = 4

    /**
     * Computes a deterministic [MonthlyChronicleReport] for [yearMonth].
     */
    fun compute(
        yearMonth: YearMonth,
        todayKey: StudyDayKey,
        mode: ChronicleMetricMode,
        rollups: List<DailySubjectRollup>,
        activeSegments: List<ActiveSegment>,
        subjectsById: Map<String, Subject>,
        checkIns: List<DailyCheckIn>,
        habits: List<Habit>,
        habitLogs: List<HabitLog>,
        restDayKeys: Set<StudyDayKey>,
        activeGoals: List<DDayGoal>,
        dailyGoalMs: Long,
        dayResetMinutes: Int,
        zoneId: ZoneId,
        subjectFilterId: String? = null,
    ): MonthlyChronicleReport {
        val safeResetMinutes = dayResetMinutes.coerceIn(
            TimerDefaults.MIN_DAY_RESET_MINUTES,
            TimerDefaults.MAX_DAY_RESET_MINUTES,
        )
        val monthLength = yearMonth.lengthOfMonth()
        val monthStartKey = StudyDayKey.fromLocalDate(yearMonth.atDay(1))
        val monthEndKey = StudyDayKey.fromLocalDate(yearMonth.atDay(monthLength))

        // Index rollups in this month (respecting optional subject filter).
        val rollupsByDay = HashMap<StudyDayKey, MutableList<DailySubjectRollup>>()
        for (rollup in rollups) {
            if (rollup.studyDayKey < monthStartKey || rollup.studyDayKey > monthEndKey) continue
            if (subjectFilterId != null && rollup.subjectId != subjectFilterId) continue
            if (rollup.totalActiveMs <= 0L) continue
            rollupsByDay.getOrPut(rollup.studyDayKey) { mutableListOf() }.add(rollup)
        }

        // Index active segments in this month (respecting optional subject filter).
        val segmentsByDay = HashMap<StudyDayKey, MutableList<ActiveSegment>>()
        for (segment in activeSegments) {
            if (segment.studyDayKey < monthStartKey || segment.studyDayKey > monthEndKey) continue
            if (subjectFilterId != null && segment.subjectId != subjectFilterId) continue
            if (segment.durationMs <= 0L) continue
            segmentsByDay.getOrPut(segment.studyDayKey) { mutableListOf() }.add(segment)
        }

        // Index latest daily check-in per day in this month.
        val checkInByDay = HashMap<StudyDayKey, DailyCheckIn>()
        for (checkIn in checkIns) {
            if (checkIn.studyDayKey < monthStartKey || checkIn.studyDayKey > monthEndKey) continue
            val existing = checkInByDay[checkIn.studyDayKey]
            if (existing == null || checkIn.updatedAtUtcMs >= existing.updatedAtUtcMs) {
                checkInByDay[checkIn.studyDayKey] = checkIn
            }
        }

        // Index D-Day milestones by target day (prefer pinned, then sortOrder, then createdAtUtcMs).
        val milestoneGoalByDay = HashMap<StudyDayKey, DDayGoal>()
        val sortedGoals = activeGoals
            .filter {
                it.deletedAtUtcMs == null &&
                    it.targetDayKey >= monthStartKey &&
                    it.targetDayKey <= monthEndKey
            }
            .sortedWith(
                compareByDescending<DDayGoal> { it.isPinned }
                    .thenBy { it.sortOrder }
                    .thenBy { it.createdAtUtcMs }
                    .thenBy { it.id },
            )
        for (goal in sortedGoals) {
            milestoneGoalByDay.putIfAbsent(goal.targetDayKey, goal)
        }

        // Active habits sorted deterministically for dot color order.
        val activeHabits = habits
            .filter { !it.isArchived && it.deletedAtUtcMs == null }
            .sortedWith(
                compareBy<Habit> { it.sortOrder }
                    .thenBy { it.createdAtUtcMs }
                    .thenBy { it.id },
            )
        val totalActiveHabitsCount = activeHabits.size

        // Index max completed count per (dayKey, habitId) in this month.
        val habitCountsByDay = HashMap<StudyDayKey, HashMap<String, Int>>()
        if (activeHabits.isNotEmpty()) {
            for (log in habitLogs) {
                if (log.studyDayKey < monthStartKey || log.studyDayKey > monthEndKey) continue
                val sanitized = log.completedCount.coerceAtLeast(0)
                val perHabit = habitCountsByDay.getOrPut(log.studyDayKey) { HashMap() }
                val prev = perHabit[log.habitId]
                if (prev == null || sanitized > prev) {
                    perHabit[log.habitId] = sanitized
                }
            }
        }

        // Build exact days 1..lengthOfMonth.
        val days = ArrayList<ChronicleDayRow>(monthLength)
        for (dayOfMonth in 1..monthLength) {
            val localDate = yearMonth.atDay(dayOfMonth)
            val dayKey = StudyDayKey.fromLocalDate(localDate)
            val isoWeekday = localDate.dayOfWeek.value
            val isWeekend = isoWeekday == 6 || isoWeekday == 7

            val dayRollups = rollupsByDay[dayKey].orEmpty()
            val daySegments = segmentsByDay[dayKey].orEmpty()

            var studyDurationMs = 0L
            var sessionCount = 0
            val msBySubject = LinkedHashMap<String, Long>()
            for (r in dayRollups) {
                val activeMs = r.totalActiveMs.coerceAtLeast(0L)
                studyDurationMs += activeMs
                sessionCount += r.sessionCount.coerceAtLeast(0)
                msBySubject[r.subjectId] = (msBySubject[r.subjectId] ?: 0L) + activeMs
            }

            val dominantSubjectId = msBySubject.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Long>> { it.value }
                        .thenBy { it.key },
                )
                .firstOrNull()
                ?.key
            val dominantSubjectColorSlot = dominantSubjectId?.let { subjectsById[it]?.colorSlotIndex }

            val (studyStartMinuteOfDay, studyEndMinuteOfDay) = resolveStudyClockBounds(
                daySegments = daySegments,
                dayRollups = dayRollups,
                studyDurationMs = studyDurationMs,
                dayResetMinutes = safeResetMinutes,
                zoneId = zoneId,
            )

            val checkIn = checkInByDay[dayKey]
            val bedtimeMinutes = checkIn?.bedtimeMinutes?.coerceIn(
                DailyCheckIn.MIN_CLOCK_MINUTE,
                DailyCheckIn.MAX_CLOCK_MINUTE,
            )
            val wakeTimeMinutes = checkIn?.wakeTimeMinutes?.coerceIn(
                DailyCheckIn.MIN_CLOCK_MINUTE,
                DailyCheckIn.MAX_CLOCK_MINUTE,
            )
            val sleepHoursTenths = checkIn?.effectiveSleepHoursTenths?.coerceIn(
                DailyCheckIn.MIN_SLEEP_TENTHS,
                DailyCheckIn.MAX_SLEEP_TENTHS,
            )
            val energyLevel = checkIn?.energyLevel?.coerceIn(
                DailyCheckIn.MIN_ENERGY_LEVEL,
                DailyCheckIn.MAX_ENERGY_LEVEL,
            )
            val note = checkIn?.note?.trim()?.takeIf { it.isNotEmpty() }

            val dayHabitCounts = habitCountsByDay[dayKey]
            var completedHabitsCount = 0
            val completedSlots = ArrayList<Int>(MAX_HABIT_COLOR_DOTS)
            if (dayHabitCounts != null) {
                for (habit in activeHabits) {
                    val target = habit.dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
                    val count = dayHabitCounts[habit.id] ?: 0
                    if (count >= target) {
                        completedHabitsCount += 1
                        if (completedSlots.size < MAX_HABIT_COLOR_DOTS) {
                            completedSlots.add(habit.colorSlotIndex)
                        }
                    }
                }
            }
            val habitCompletionRatio = if (totalActiveHabitsCount > 0) {
                (completedHabitsCount.toFloat() / totalActiveHabitsCount.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            val milestone = milestoneGoalByDay[dayKey]

            days.add(
                ChronicleDayRow(
                    dayKey = dayKey,
                    dayOfMonth = dayOfMonth,
                    isoWeekday = isoWeekday,
                    isWeekend = isWeekend,
                    isToday = dayKey == todayKey,
                    isFuture = dayKey > todayKey,
                    isRestDay = dayKey in restDayKeys,
                    isDDayMilestone = milestone != null,
                    dDayTitle = milestone?.title?.trim()?.takeIf { it.isNotEmpty() },
                    studyDurationMs = studyDurationMs,
                    studyStartMinuteOfDay = studyStartMinuteOfDay,
                    studyEndMinuteOfDay = studyEndMinuteOfDay,
                    dominantSubjectColorSlot = dominantSubjectColorSlot,
                    sessionCount = sessionCount,
                    sleepHoursTenths = sleepHoursTenths,
                    bedtimeMinutes = bedtimeMinutes,
                    wakeTimeMinutes = wakeTimeMinutes,
                    energyLevel = energyLevel,
                    note = note,
                    completedHabitsCount = completedHabitsCount,
                    totalActiveHabitsCount = totalActiveHabitsCount,
                    habitCompletionRatio = habitCompletionRatio,
                    habitCompletedColorSlots = completedSlots,
                ),
            )
        }

        val monthShortLabel = yearMonth.month
            .getDisplayName(TextStyle.SHORT, Locale.US)
            .uppercase(Locale.US)

        return when (mode) {
            ChronicleMetricMode.SLEEP -> buildSleepReport(
                yearMonth = yearMonth,
                monthShortLabel = monthShortLabel,
                days = days,
            )

            ChronicleMetricMode.STUDY -> buildStudyReport(
                yearMonth = yearMonth,
                monthShortLabel = monthShortLabel,
                days = days,
                dailyGoalMs = dailyGoalMs,
            )
        }
    }

    /**
     * Computes a midnight-safe circular-window average clock minute (`0..1439`).
     *
     * Each input minute is unwrapped relative to [anchorHour]` * 60` into `[0, 1440)` via
     * `(m - anchorMin).mod(1440)`, linearly averaged (nearest minute), and wrapped back modulo
     * `1440`. For example, `23:30` (`1410`) and `00:30` (`30`) with `anchorHour = 18` average
     * cleanly to `00:00` (`0`).
     */
    fun computeWindowedAverageClockMinute(
        minutes: List<Int>,
        anchorHour: Int,
    ): Int? {
        if (minutes.isEmpty()) return null
        val anchorMin = anchorHour.mod(24) * 60
        var sumOffsets = 0L
        for (minute in minutes) {
            val normalized = minute.mod(MINUTES_PER_DAY)
            val unwrapped = (normalized - anchorMin).mod(MINUTES_PER_DAY)
            sumOffsets += unwrapped.toLong()
        }
        val avgOffset = (sumOffsets.toDouble() / minutes.size.toDouble()).roundToInt()
        return (anchorMin + avgOffset).mod(MINUTES_PER_DAY)
    }

    /**
     * Maps a wall-clock [minuteOfDay] (`0..1439`) onto `[0f, 1f]` across a potentially
     * midnight-spanning clock axis starting at [axisStartHour] and spanning [axisSpanHours].
     *
     * Values outside the visible window clamp to the nearer edge by splitting the unused circular
     * gap evenly in half (e.g., on the `22..05` sleep axis: `20:00` & `19:00` clamp to `0f`, while
     * `06:30` & `08:00` clamp to `1f`).
     */
    fun mapClockMinuteToAxisFraction(
        minuteOfDay: Int,
        axisStartHour: Int,
        axisSpanHours: Int,
    ): Float {
        val clampedSpanHours = axisSpanHours.coerceIn(1, 24)
        val startMin = axisStartHour.mod(24) * 60
        val spanMin = clampedSpanHours * 60
        val normalized = minuteOfDay.mod(MINUTES_PER_DAY)
        val offsetFromStart = (normalized - startMin).mod(MINUTES_PER_DAY)

        if (offsetFromStart <= spanMin) {
            return (offsetFromStart.toFloat() / spanMin.toFloat()).coerceIn(0f, 1f)
        }

        val gapMin = MINUTES_PER_DAY - spanMin
        val pastEnd = offsetFromStart - spanMin
        return if (pastEnd <= gapMin / 2) 1f else 0f
    }

    /**
     * Formats a bar study duration in ultra-compact ledger notation (`8h15m`, `4h`, `45m`, `0m`).
     */
    fun formatCompactBarDuration(durationMs: Long): String {
        val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
        if (totalSeconds == 0L) return "0m"
        if (totalSeconds < 60L) return "<1m"
        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours == 0L -> "${minutes}m"
            minutes == 0L -> "${hours}h"
            else -> "${hours}h${minutes}m"
        }
    }

    /**
     * Formats sleep duration stored in tenths of an hour (`tenths * 6` exact minutes) in compact
     * ledger notation (`75` -> `"7h30m"`, `80` -> `"8h"`, `83` -> `"8h18m"`, `0` -> `"0m"`).
     */
    fun formatSleepTenthsCompact(tenths: Int): String {
        val totalMinutes = tenths.coerceAtLeast(0) * 6
        if (totalMinutes == 0) return "0m"
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0 -> "${minutes}m"
            minutes == 0 -> "${hours}h"
            else -> "${hours}h${minutes}m"
        }
    }

    private fun resolveStudyClockBounds(
        daySegments: List<ActiveSegment>,
        dayRollups: List<DailySubjectRollup>,
        studyDurationMs: Long,
        dayResetMinutes: Int,
        zoneId: ZoneId,
    ): Pair<Int?, Int?> {
        if (daySegments.isNotEmpty()) {
            val earliestStart = daySegments.minOf { it.startMinuteOfDay }
            val latestEnd = daySegments.maxOf { it.endMinuteOfDay }
            val wallStart = (dayResetMinutes + earliestStart).mod(MINUTES_PER_DAY)
            val wallEnd = (dayResetMinutes + latestEnd).mod(MINUTES_PER_DAY)
            return wallStart to wallEnd
        }

        if (studyDurationMs > 0L) {
            val timedRollups = dayRollups.filter { it.lastEndUtcMs > it.firstStartUtcMs }
            if (timedRollups.isNotEmpty()) {
                val minStartUtc = timedRollups.minOf { it.firstStartUtcMs }
                val maxEndUtc = timedRollups.maxOf { it.lastEndUtcMs }
                val startZoned = Instant.ofEpochMilli(minStartUtc).atZone(zoneId)
                val endZoned = Instant.ofEpochMilli(maxEndUtc).atZone(zoneId)
                return (startZoned.hour * 60 + startZoned.minute) to
                    (endZoned.hour * 60 + endZoned.minute)
            }
        }

        return null to null
    }

    private fun buildSleepReport(
        yearMonth: YearMonth,
        monthShortLabel: String,
        days: List<ChronicleDayRow>,
    ): MonthlyChronicleReport {
        val bedtimes = days.mapNotNull { it.bedtimeMinutes }
        val wakeTimes = days.mapNotNull { it.wakeTimeMinutes }

        val avgBedtime = computeWindowedAverageClockMinute(bedtimes, BEDTIME_AVERAGE_ANCHOR_HOUR)
        val avgWake = computeWindowedAverageClockMinute(wakeTimes, WAKE_AVERAGE_ANCHOR_HOUR)

        val loggedDaysCount = days.count {
            it.sleepHoursTenths != null || it.bedtimeMinutes != null || it.wakeTimeMinutes != null
        }

        var before1AmCount = 0
        var oneToThreeAmCount = 0
        var after3AmCount = 0
        for (bed in bedtimes) {
            // Unwrap relative to 18:00 so 18:00..00:59 -> [0, 420), 01:00..02:59 -> [420, 540), 03:00..17:59 -> [540, 1440)
            val offsetFrom18 = (bed - 18 * 60).mod(MINUTES_PER_DAY)
            when {
                offsetFrom18 < 7 * 60 -> before1AmCount += 1
                offsetFrom18 < 9 * 60 -> oneToThreeAmCount += 1
                else -> after3AmCount += 1
            }
        }

        var shortSleepCount = 0
        var midSleepCount = 0
        var longSleepCount = 0
        for (day in days) {
            val tenths = day.sleepHoursTenths ?: continue
            when {
                tenths < 65 -> shortSleepCount += 1
                tenths <= 89 -> midSleepCount += 1
                else -> longSleepCount += 1
            }
        }

        return MonthlyChronicleReport(
            year = yearMonth.year,
            month = yearMonth.monthValue,
            monthShortLabel = monthShortLabel,
            mode = ChronicleMetricMode.SLEEP,
            days = days,
            primaryAverageLabel = "Avg bedtime",
            primaryAverageValue = avgBedtime?.let(DailyCheckIn::formatClockMinutes) ?: EM_DASH,
            secondaryAverageLabel = "Avg wake",
            secondaryAverageValue = avgWake?.let(DailyCheckIn::formatClockMinutes) ?: EM_DASH,
            loggedDaysCount = loggedDaysCount,
            maxBarHours = SLEEP_MAX_BAR_HOURS,
            clockAxisStartHour = SLEEP_AXIS_START_HOUR,
            clockAxisSpanHours = SLEEP_AXIS_SPAN_HOURS,
            clockAxisTicks = SLEEP_AXIS_TICKS,
            leftBuckets = listOf(
                ChronicleSummaryBucket(label = "< 1 AM", count = before1AmCount),
                ChronicleSummaryBucket(label = "1–3 AM", count = oneToThreeAmCount),
                ChronicleSummaryBucket(label = "> 3 AM", count = after3AmCount),
            ),
            rightBuckets = listOf(
                ChronicleSummaryBucket(label = "< 6.5h", count = shortSleepCount),
                ChronicleSummaryBucket(label = "6.5–9h", count = midSleepCount),
                ChronicleSummaryBucket(label = "≥ 9h", count = longSleepCount),
            ),
        )
    }

    private fun buildStudyReport(
        yearMonth: YearMonth,
        monthShortLabel: String,
        days: List<ChronicleDayRow>,
        dailyGoalMs: Long,
    ): MonthlyChronicleReport {
        val studyStarts = days.mapNotNull { it.studyStartMinuteOfDay }
        val avgStart = computeWindowedAverageClockMinute(studyStarts, STUDY_START_AVERAGE_ANCHOR_HOUR)

        val activeDays = days.filter { it.studyDurationMs > 0L }
        val loggedDaysCount = activeDays.size
        val avgStudyValue = if (activeDays.isEmpty()) {
            EM_DASH
        } else {
            val avgMs = activeDays.sumOf { it.studyDurationMs } / activeDays.size.toLong()
            DurationFormatter.formatCompact(avgMs, showSecondsUnderMinute = false)
        }

        val maxStudyMs = days.maxOfOrNull { it.studyDurationMs } ?: 0L
        val maxHoursCeil = ceil(maxStudyMs.toDouble() / HOUR_MS.toDouble()).toInt()
        val evenCeil = if (maxHoursCeil % 2 == 0) maxHoursCeil else maxHoursCeil + 1
        val maxBarHours = evenCeil.coerceIn(STUDY_MIN_MAX_BAR_HOURS, STUDY_MAX_BAR_HOURS)

        var morningCount = 0
        var afternoonCount = 0
        var eveningCount = 0
        for (startMin in studyStarts) {
            when (startMin) {
                in (4 * 60) until (12 * 60) -> morningCount += 1
                in (12 * 60) until (18 * 60) -> afternoonCount += 1
                else -> eveningCount += 1
            }
        }

        val goalMetCount = if (dailyGoalMs > 0L) {
            days.count { it.studyDurationMs >= dailyGoalMs }
        } else {
            0
        }
        val fourHoursPlusCount = days.count { it.studyDurationMs >= FOUR_HOURS_MS }

        return MonthlyChronicleReport(
            year = yearMonth.year,
            month = yearMonth.monthValue,
            monthShortLabel = monthShortLabel,
            mode = ChronicleMetricMode.STUDY,
            days = days,
            primaryAverageLabel = "Avg start",
            primaryAverageValue = avgStart?.let(DailyCheckIn::formatClockMinutes) ?: EM_DASH,
            secondaryAverageLabel = "Avg study",
            secondaryAverageValue = avgStudyValue,
            loggedDaysCount = loggedDaysCount,
            maxBarHours = maxBarHours,
            clockAxisStartHour = STUDY_AXIS_START_HOUR,
            clockAxisSpanHours = STUDY_AXIS_SPAN_HOURS,
            clockAxisTicks = STUDY_AXIS_TICKS,
            leftBuckets = listOf(
                ChronicleSummaryBucket(label = "Morning", count = morningCount),
                ChronicleSummaryBucket(label = "Afternoon", count = afternoonCount),
                ChronicleSummaryBucket(label = "Evening", count = eveningCount),
            ),
            rightBuckets = listOf(
                ChronicleSummaryBucket(label = "Goal met", count = goalMetCount),
                ChronicleSummaryBucket(label = "≥ 4h", count = fourHoursPlusCount),
                ChronicleSummaryBucket(label = "Active", count = loggedDaysCount),
            ),
        )
    }
}
