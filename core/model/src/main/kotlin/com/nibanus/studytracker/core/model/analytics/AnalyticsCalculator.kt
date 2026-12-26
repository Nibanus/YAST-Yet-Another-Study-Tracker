package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerDefaults
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 100% deterministic, zero-AI, pure-JVM analytics calculation engine for Yet Another Study Tracker (YAST).
 *
 * Implements `docs/plan/04-analytics-themes.md` §1.1–§1.4:
 * - Hamilton Largest-Remainder share apportionment (exact sum to 100% / 100.0%)
 * - Daily / Weekly / Monthly / Yearly breakdowns & chart series
 * - Contribution Calendar Heatmap (`GOAL_RELATIVE` & `ADAPTIVE_QUARTILE`) with Rest-Day markers
 * - Focus Quality metrics (exact Type-7 median & P90, DWR 25m/45m, pauses/hr, `<10m` fragmentation)
 * - Rolling 7d / 30d Momentum (`SMA_7`, `SMA_30`, `EWMA_7`, OLS slope, `CR_30`, Rest-Day-bridged streaks)
 * - D-Day simple daily-pace readout
 *
 * Designed for O(N) single-pass primitive-array execution (`< 10 ms` on 3-year / 25,000-segment datasets).
 */
object AnalyticsCalculator {

    private const val MIN_ACTIVE_FOR_PAUSE_RATE_MS: Long = 15L * 60_000L
    private const val MIN_SMA30_FOR_MOMENTUM_MS: Long = 5L * 60_000L
    private const val DEFAULT_CONSISTENCY_THRESHOLD_MS: Long = 15L * 60_000L
    private const val EWMA_ALPHA: Double = 0.25
    private const val OLS_14_DENOMINATOR: Double = 227.5
    private const val MILLIS_PER_MINUTE: Double = 60_000.0
    private const val MILLIS_PER_HOUR: Double = 3_600_000.0

    private val WEEKDAY_SHORT_LABELS: Array<String> = arrayOf(
        "Mon",
        "Tue",
        "Wed",
        "Thu",
        "Fri",
        "Sat",
        "Sun",
    )

    private val MONTH_SHORT_LABELS: Array<String> = arrayOf(
        "Jan",
        "Feb",
        "Mar",
        "Apr",
        "May",
        "Jun",
        "Jul",
        "Aug",
        "Sep",
        "Oct",
        "Nov",
        "Dec",
    )

    // -------------------------------------------------------------------------
    // Date Range Helpers
    // -------------------------------------------------------------------------

    /**
     * Resolves the canonical inclusive [AnalyticsDateRange] containing [anchorDayKey] for [period]:
     * - [AnalyticsPeriod.DAY]: `[anchor, anchor]`
     * - [AnalyticsPeriod.WEEK]: Monday..Sunday week containing `anchor`
     * - [AnalyticsPeriod.MONTH]: 1st..last day of `anchor`'s month
     * - [AnalyticsPeriod.YEAR]: Jan 1..Dec 31 of `anchor`'s year
     */
    fun dateRangeForPeriod(
        anchorDayKey: StudyDayKey,
        period: AnalyticsPeriod,
    ): AnalyticsDateRange {
        val date = anchorDayKey.toLocalDate()
        return when (period) {
            AnalyticsPeriod.DAY -> AnalyticsDateRange(
                startDayKey = anchorDayKey,
                endDayKey = anchorDayKey,
                period = period,
            )

            AnalyticsPeriod.WEEK -> {
                val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val sunday = monday.plusDays(6)
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(monday),
                    endDayKey = StudyDayKey.fromLocalDate(sunday),
                    period = period,
                )
            }

            AnalyticsPeriod.MONTH -> {
                val ym = YearMonth.from(date)
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(ym.atDay(1)),
                    endDayKey = StudyDayKey.fromLocalDate(ym.atEndOfMonth()),
                    period = period,
                )
            }

            AnalyticsPeriod.YEAR -> {
                val start = LocalDate.of(date.year, Month.JANUARY, 1)
                val end = LocalDate.of(date.year, Month.DECEMBER, 31)
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(start),
                    endDayKey = StudyDayKey.fromLocalDate(end),
                    period = period,
                )
            }
        }
    }

    /**
     * Resolves the immediately preceding comparison range of the same [AnalyticsPeriod]
     * (previous day, previous Mon–Sun week, previous calendar month, or previous calendar year).
     */
    fun priorDateRange(range: AnalyticsDateRange): AnalyticsDateRange {
        val startDate = range.startDayKey.toLocalDate()
        return when (range.period) {
            AnalyticsPeriod.DAY -> {
                val prev = StudyDayKey.fromLocalDate(startDate.minusDays(1))
                AnalyticsDateRange(prev, prev, AnalyticsPeriod.DAY)
            }

            AnalyticsPeriod.WEEK -> {
                val prevMon = startDate.minusWeeks(1)
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(prevMon),
                    endDayKey = StudyDayKey.fromLocalDate(prevMon.plusDays(6)),
                    period = AnalyticsPeriod.WEEK,
                )
            }

            AnalyticsPeriod.MONTH -> {
                val prevYm = YearMonth.from(startDate).minusMonths(1)
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(prevYm.atDay(1)),
                    endDayKey = StudyDayKey.fromLocalDate(prevYm.atEndOfMonth()),
                    period = AnalyticsPeriod.MONTH,
                )
            }

            AnalyticsPeriod.YEAR -> {
                val prevYear = startDate.year - 1
                AnalyticsDateRange(
                    startDayKey = StudyDayKey.fromLocalDate(LocalDate.of(prevYear, Month.JANUARY, 1)),
                    endDayKey = StudyDayKey.fromLocalDate(LocalDate.of(prevYear, Month.DECEMBER, 31)),
                    period = AnalyticsPeriod.YEAR,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Hamilton Largest-Remainder Share Apportionment
    // -------------------------------------------------------------------------

    /**
     * Apportions [totalUnits] (e.g., `100` for whole `%`, `1000` for `0.1%` tenths) across
     * [weights] using the Hamilton / Largest-Remainder method.
     *
     * Guarantees:
     * - When any weight is `> 0`, `result.sum() == totalUnits` strictly.
     * - Entries with weight `<= 0` always receive `0`.
     * - Deterministic tie-breaking: larger remainder, then larger weight, then lower index.
     */
    fun apportionHamilton(weights: List<Long>, totalUnits: Int = 100): List<Int> {
        require(totalUnits >= 0) { "totalUnits must be >= 0, got $totalUnits" }
        if (weights.isEmpty()) return emptyList()
        if (totalUnits == 0) return List(weights.size) { 0 }

        var sum = 0L
        for (w in weights) {
            if (w > 0L) sum += w
        }
        if (sum <= 0L) return List(weights.size) { 0 }

        val n = weights.size
        val floors = IntArray(n)
        val remainders = DoubleArray(n)
        val canUseExactLong = sum <= (Long.MAX_VALUE / totalUnits.toLong())
        val exactRemainders = if (canUseExactLong) LongArray(n) else null
        var assigned = 0

        for (i in 0 until n) {
            val w = weights[i].coerceAtLeast(0L)
            if (w == 0L) continue
            if (canUseExactLong) {
                val numerator = w * totalUnits.toLong()
                val q = (numerator / sum).toInt()
                floors[i] = q
                exactRemainders!![i] = numerator % sum
                assigned += q
            } else {
                val exact = (w.toDouble() / sum.toDouble()) * totalUnits.toDouble()
                val q = floor(exact).toInt()
                floors[i] = q
                remainders[i] = exact - q.toDouble()
                assigned += q
            }
        }

        val deficit = totalUnits - assigned
        if (deficit > 0) {
            val positiveIndices = ArrayList<Int>(n)
            for (i in 0 until n) {
                if (weights[i] > 0L) positiveIndices.add(i)
            }
            positiveIndices.sortWith { a, b ->
                val remCmp = if (exactRemainders != null) {
                    exactRemainders[b].compareTo(exactRemainders[a])
                } else {
                    remainders[b].compareTo(remainders[a])
                }
                if (remCmp != 0) return@sortWith remCmp
                val weightCmp = weights[b].compareTo(weights[a])
                if (weightCmp != 0) return@sortWith weightCmp
                a.compareTo(b)
            }
            val extras = deficit.coerceAtMost(positiveIndices.size)
            for (k in 0 until extras) {
                floors[positiveIndices[k]] += 1
            }
        }

        return floors.toList()
    }

    // -------------------------------------------------------------------------
    // Period Breakdown & Series (Day / Week / Month / Year)
    // -------------------------------------------------------------------------

    /**
     * Computes a full [PeriodBreakdown] for [range], including:
     * - Totals, active days, daily average, active-day average, and prior-period comparison delta
     * - Subject breakdown sorted descending by active time with Hamilton-apportioned `100%` / `100.0%` shares
     * - Chart series buckets: 24h for [AnalyticsPeriod.DAY], 7d Mon–Sun for [AnalyticsPeriod.WEEK],
     *   28–31d for [AnalyticsPeriod.MONTH], 12m for [AnalyticsPeriod.YEAR].
     */
    fun computePeriodBreakdown(
        range: AnalyticsDateRange,
        rollups: List<DailySubjectRollup>,
        subjectsById: Map<String, Subject>,
        priorRollups: List<DailySubjectRollup> = emptyList(),
        hourlyRollupsForDay: List<HourlyActivityRollup> = emptyList(),
        restDayKeys: Set<StudyDayKey> = emptySet(),
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        subjectFilterId: String? = null,
    ): PeriodBreakdown {
        val startVal = range.startDayKey.value
        val endVal = range.endDayKey.value

        var totalActiveMs = 0L
        var totalPausedMs = 0L
        var totalSessions = 0
        var longestUninterruptedMs = 0L

        val activeDaySet = HashSet<Int>()
        val subjectActiveMap = LinkedHashMap<String, Long>()
        val subjectPausedMap = HashMap<String, Long>()
        val subjectSessionsMap = HashMap<String, Int>()
        val dailySubjectTotals = HashMap<Int, HashMap<String, Long>>()

        for (r in rollups) {
            val dayVal = r.studyDayKey.value
            if (dayVal < startVal || dayVal > endVal) continue
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            if (r.totalActiveMs <= 0L && r.sessionCount <= 0) continue

            totalActiveMs += r.totalActiveMs
            totalPausedMs += r.totalPausedMs
            totalSessions += r.sessionCount
            if (r.longestUninterruptedMs > longestUninterruptedMs) {
                longestUninterruptedMs = r.longestUninterruptedMs
            }
            if (r.totalActiveMs > 0L) {
                activeDaySet.add(dayVal)
            }

            subjectActiveMap[r.subjectId] = (subjectActiveMap[r.subjectId] ?: 0L) + r.totalActiveMs
            subjectPausedMap[r.subjectId] = (subjectPausedMap[r.subjectId] ?: 0L) + r.totalPausedMs
            subjectSessionsMap[r.subjectId] = (subjectSessionsMap[r.subjectId] ?: 0) + r.sessionCount

            val dayMap = dailySubjectTotals.getOrPut(dayVal) { HashMap() }
            dayMap[r.subjectId] = (dayMap[r.subjectId] ?: 0L) + r.totalActiveMs
        }

        // Prior period totals & subject shares for delta & drift
        var priorTotalActiveMs = 0L
        val priorSubjectActiveMap = HashMap<String, Long>()
        for (r in priorRollups) {
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            if (r.totalActiveMs <= 0L) continue
            priorTotalActiveMs += r.totalActiveMs
            priorSubjectActiveMap[r.subjectId] =
                (priorSubjectActiveMap[r.subjectId] ?: 0L) + r.totalActiveMs
        }

        val priorShareTenthsBySubject: Map<String, Int> = if (priorTotalActiveMs > 0L) {
            val priorEntries = priorSubjectActiveMap.entries
                .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            val apportioned = apportionHamilton(priorEntries.map { it.value }, totalUnits = 1_000)
            buildMap(priorEntries.size) {
                for (i in priorEntries.indices) {
                    put(priorEntries[i].key, apportioned[i])
                }
            }
        } else {
            emptyMap()
        }

        // Subject breakdown sorted descending by activeMs, then name/id
        val sortedSubjects = subjectActiveMap.entries
            .filter { it.value > 0L }
            .sortedWith(
                compareByDescending<Map.Entry<String, Long>> { it.value }
                    .thenBy { subjectsById[it.key]?.name ?: it.key }
                    .thenBy { it.key },
            )

        val weights = sortedSubjects.map { it.value }
        val wholePercents = apportionHamilton(weights, totalUnits = 100)
        val tenthsPercents = apportionHamilton(weights, totalUnits = 1_000)

        val subjectBreakdown = ArrayList<SubjectShare>(sortedSubjects.size)
        for (i in sortedSubjects.indices) {
            val (subjectId, activeMs) = sortedSubjects[i]
            val subject = subjectsById[subjectId]
            subjectBreakdown.add(
                SubjectShare(
                    subjectId = subjectId,
                    subjectName = subject?.name ?: "Unknown",
                    colorSlotIndex = subject?.colorSlotIndex ?: 0,
                    colorHex = subject?.colorHex ?: "#6BA3FF",
                    activeMs = activeMs,
                    pausedMs = subjectPausedMap[subjectId] ?: 0L,
                    sessionCount = subjectSessionsMap[subjectId] ?: 0,
                    sharePercent = wholePercents[i],
                    shareTenthsPercent = tenthsPercents[i],
                    priorShareTenthsPercent = if (priorTotalActiveMs > 0L) {
                        priorShareTenthsBySubject[subjectId] ?: 0
                    } else {
                        null
                    },
                ),
            )
        }

        val totalDaysInRange = range.totalDays
        val activeDays = activeDaySet.size
        val dailyAverageMs = if (totalDaysInRange > 0) totalActiveMs / totalDaysInRange else 0L
        val activeDayAverageMs = if (activeDays > 0) totalActiveMs / activeDays else 0L
        val deltaMs = totalActiveMs - priorTotalActiveMs
        val deltaPercent = if (priorTotalActiveMs > 0L) {
            ((deltaMs.toDouble() / priorTotalActiveMs.toDouble()) * 100.0).toFloat()
        } else {
            null
        }

        val series = buildPeriodSeries(
            range = range,
            dailySubjectTotals = dailySubjectTotals,
            hourlyRollupsForDay = hourlyRollupsForDay,
            restDayKeys = restDayKeys,
            dayResetMinutes = dayResetMinutes,
            subjectFilterId = subjectFilterId,
        )

        return PeriodBreakdown(
            range = range,
            totalActiveMs = totalActiveMs,
            totalPausedMs = totalPausedMs,
            totalSessions = totalSessions,
            activeDays = activeDays,
            totalDaysInRange = totalDaysInRange,
            dailyAverageMs = dailyAverageMs,
            activeDayAverageMs = activeDayAverageMs,
            priorPeriodActiveMs = priorTotalActiveMs,
            deltaMs = deltaMs,
            deltaPercent = deltaPercent,
            longestUninterruptedMs = longestUninterruptedMs,
            subjectBreakdown = subjectBreakdown,
            series = series,
        )
    }

    private fun buildPeriodSeries(
        range: AnalyticsDateRange,
        dailySubjectTotals: Map<Int, Map<String, Long>>,
        hourlyRollupsForDay: List<HourlyActivityRollup>,
        restDayKeys: Set<StudyDayKey>,
        dayResetMinutes: Int,
        subjectFilterId: String?,
    ): List<PeriodSeriesBucket> = when (range.period) {
        AnalyticsPeriod.DAY -> {
            val targetDay = range.startDayKey
            val resetHour = (dayResetMinutes.coerceIn(0, 360) / 60) % 24
            val hourSubjectMaps = Array(24) { LinkedHashMap<String, Long>() }
            val hourTotals = LongArray(24)
            for (h in hourlyRollupsForDay) {
                if (h.studyDayKey != targetDay) continue
                if (subjectFilterId != null && h.subjectId != subjectFilterId) continue
                val clockHour = h.hourOfDay.coerceIn(0, 23)
                val slot = (clockHour - resetHour).mod(24)
                hourTotals[slot] += h.totalActiveMs
                val map = hourSubjectMaps[slot]
                map[h.subjectId] = (map[h.subjectId] ?: 0L) + h.totalActiveMs
            }
            val isRest = targetDay in restDayKeys
            List(24) { slot ->
                val displayHour = (resetHour + slot) % 24
                PeriodSeriesBucket(
                    label = String.format(Locale.US, "%02d", displayHour),
                    startDayKey = targetDay,
                    endDayKey = targetDay,
                    totalActiveMs = hourTotals[slot],
                    subjectActiveMs = hourSubjectMaps[slot],
                    isRestDay = isRest,
                )
            }
        }

        AnalyticsPeriod.WEEK -> {
            val startDate = range.startDayKey.toLocalDate()
            List(7) { offset ->
                val date = startDate.plusDays(offset.toLong())
                val key = StudyDayKey.fromLocalDate(date)
                val map = dailySubjectTotals[key.value].orEmpty()
                val total = map.values.sum()
                PeriodSeriesBucket(
                    label = WEEKDAY_SHORT_LABELS[date.dayOfWeek.value - 1],
                    startDayKey = key,
                    endDayKey = key,
                    totalActiveMs = total,
                    subjectActiveMs = map,
                    isRestDay = key in restDayKeys,
                )
            }
        }

        AnalyticsPeriod.MONTH -> {
            val startDate = range.startDayKey.toLocalDate()
            val days = range.totalDays
            List(days) { offset ->
                val date = startDate.plusDays(offset.toLong())
                val key = StudyDayKey.fromLocalDate(date)
                val map = dailySubjectTotals[key.value].orEmpty()
                val total = map.values.sum()
                PeriodSeriesBucket(
                    label = date.dayOfMonth.toString(),
                    startDayKey = key,
                    endDayKey = key,
                    totalActiveMs = total,
                    subjectActiveMs = map,
                    isRestDay = key in restDayKeys,
                )
            }
        }

        AnalyticsPeriod.YEAR -> {
            val year = range.startDayKey.year
            val monthTotals = LongArray(12)
            val monthSubjectMaps = Array(12) { LinkedHashMap<String, Long>() }
            for ((dayVal, subjMap) in dailySubjectTotals) {
                val dYear = dayVal / 10_000
                if (dYear != year) continue
                val monthIdx = ((dayVal / 100) % 100) - 1
                if (monthIdx !in 0..11) continue
                val dest = monthSubjectMaps[monthIdx]
                for ((sid, ms) in subjMap) {
                    monthTotals[monthIdx] += ms
                    dest[sid] = (dest[sid] ?: 0L) + ms
                }
            }
            List(12) { monthIdx ->
                val ym = YearMonth.of(year, monthIdx + 1)
                PeriodSeriesBucket(
                    label = MONTH_SHORT_LABELS[monthIdx],
                    startDayKey = StudyDayKey.fromLocalDate(ym.atDay(1)),
                    endDayKey = StudyDayKey.fromLocalDate(ym.atEndOfMonth()),
                    totalActiveMs = monthTotals[monthIdx],
                    subjectActiveMs = monthSubjectMaps[monthIdx],
                    isRestDay = false,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Contribution Calendar Heatmap
    // -------------------------------------------------------------------------

    /**
     * Builds a chronological [ContributionHeatmap] across `[startDayKey, endDayKey]` (e.g., 16-week /
     * 112-day or 52-week / 365-day grid) with optional [subjectFilterId], both [HeatmapMode.GOAL_RELATIVE]
     * and [HeatmapMode.ADAPTIVE_QUARTILE] intensity levels (`0..4`), and `isRestDay` markers.
     */
    fun computeContributionHeatmap(
        startDayKey: StudyDayKey,
        endDayKey: StudyDayKey,
        rollups: List<DailySubjectRollup>,
        mode: HeatmapMode = HeatmapMode.GOAL_RELATIVE,
        dailyGoalMs: Long = TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L,
        subjectFilterId: String? = null,
        restDayKeys: Set<StudyDayKey> = emptySet(),
        plannedRestWeekdaysMask: Int = RecurrenceMask.NONE,
    ): ContributionHeatmap {
        val startDate = startDayKey.toLocalDate()
        val endDate = endDayKey.toLocalDate()
        require(!endDate.isBefore(startDate)) {
            "endDayKey ($endDayKey) must be >= startDayKey ($startDayKey)"
        }

        val startEpoch = startDate.toEpochDay()
        val totalDays = (endDate.toEpochDay() - startEpoch).toInt() + 1
        val dailyTotals = LongArray(totalDays)

        val startVal = startDayKey.value
        val endVal = endDayKey.value
        for (r in rollups) {
            val dayVal = r.studyDayKey.value
            if (dayVal < startVal || dayVal > endVal) continue
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            if (r.totalActiveMs <= 0L) continue
            val idx = (r.studyDayKey.toLocalDate().toEpochDay() - startEpoch).toInt()
            if (idx in 0 until totalDays) {
                dailyTotals[idx] += r.totalActiveMs
            }
        }

        var maxActiveMs = 0L
        var nonZeroCount = 0
        for (i in 0 until totalDays) {
            val ms = dailyTotals[i]
            if (ms > 0L) {
                nonZeroCount += 1
                if (ms > maxActiveMs) maxActiveMs = ms
            }
        }

        val quartiles: List<Long> = if (mode == HeatmapMode.ADAPTIVE_QUARTILE && nonZeroCount > 0) {
            val nonZero = LongArray(nonZeroCount)
            var cursor = 0
            for (i in 0 until totalDays) {
                if (dailyTotals[i] > 0L) nonZero[cursor++] = dailyTotals[i]
            }
            nonZero.sort()
            listOf(
                computeType7Quantile(nonZero, 0.25),
                computeType7Quantile(nonZero, 0.50),
                computeType7Quantile(nonZero, 0.75),
            )
        } else {
            emptyList()
        }

        val effectiveGoalMs = dailyGoalMs.coerceAtLeast(1L)
        val tier2GoalThreshold = (effectiveGoalMs * 0.35).roundToLong()
        val tier3GoalThreshold = (effectiveGoalMs * 0.70).roundToLong()
        val bonusGoalThreshold = (effectiveGoalMs * 1.25).roundToLong()

        val cells = ArrayList<HeatmapCell>(totalDays)
        var restDaysCount = 0
        for (i in 0 until totalDays) {
            val date = LocalDate.ofEpochDay(startEpoch + i)
            val key = StudyDayKey.fromLocalDate(date)
            val ms = dailyTotals[i]
            val isRest = key in restDayKeys ||
                RecurrenceMask.isScheduledForIsoWeekday(plannedRestWeekdaysMask, date.dayOfWeek.value)
            if (isRest) restDaysCount += 1

            val level = when {
                ms <= 0L -> 0
                mode == HeatmapMode.GOAL_RELATIVE -> when {
                    ms >= effectiveGoalMs -> 4
                    ms >= tier3GoalThreshold -> 3
                    ms >= tier2GoalThreshold -> 2
                    else -> 1
                }

                else -> {
                    val q1 = quartiles[0]
                    val q2 = quartiles[1]
                    val q3 = quartiles[2]
                    when {
                        ms >= q3 && q3 > 0L -> 4
                        ms >= q2 && q2 > 0L -> 3
                        ms >= q1 && q1 > 0L -> 2
                        else -> 1
                    }
                }
            }

            cells.add(
                HeatmapCell(
                    dayKey = key,
                    activeMs = ms,
                    intensityLevel = level,
                    isRestDay = isRest,
                    exceedsBonusGoal = mode == HeatmapMode.GOAL_RELATIVE && ms >= bonusGoalThreshold,
                ),
            )
        }

        return ContributionHeatmap(
            startDayKey = startDayKey,
            endDayKey = endDayKey,
            mode = mode,
            subjectFilterId = subjectFilterId,
            dailyGoalMs = dailyGoalMs,
            cells = cells,
            maxActiveMs = maxActiveMs,
            activeDaysCount = nonZeroCount,
            restDaysCount = restDaysCount,
            quartileThresholdsMs = quartiles,
        )
    }

    // -------------------------------------------------------------------------
    // Focus Quality Metrics (Type-7 Quantiles, DWR 25m/45m, Pauses/hr, Fragmentation)
    // -------------------------------------------------------------------------

    /**
     * Computes exact Type-7 linear-interpolated quantile (`R` / `NumPy` default) over a sorted
     * primitive [LongArray]. Returns `0L` if empty.
     */
    fun computeType7Quantile(sortedValues: LongArray, p: Double): Long {
        if (sortedValues.isEmpty()) return 0L
        if (sortedValues.size == 1) return sortedValues[0]
        val clampedP = p.coerceIn(0.0, 1.0)
        val r = clampedP * (sortedValues.size - 1)
        val k = floor(r).toInt().coerceIn(0, sortedValues.size - 1)
        val f = r - k
        if (k >= sortedValues.size - 1 || f == 0.0) return sortedValues[k]
        val lower = sortedValues[k]
        val upper = sortedValues[k + 1]
        return (lower + f * (upper - lower)).roundToLong()
    }

    /**
     * Computes [FocusQualityMetrics] from materialized daily rollups + active segment durations.
     *
     * Fast path: accepts pre-sorted [segmentDurationsMs] directly from `RollupDao.getActiveSegmentDurationsInRange`
     * (verifying sortedness in O(N) before sorting a copy if needed).
     */
    fun computeFocusQuality(
        rollups: List<DailySubjectRollup>,
        segmentDurationsMs: LongArray,
        subjectFilterId: String? = null,
    ): FocusQualityMetrics {
        var totalSessions = 0
        var totalSegmentsFromRollups = 0
        var totalActiveMs = 0L
        var totalPausedMs = 0L
        var totalPauseCount = 0
        var longestFromRollups = 0L
        var deep25Ms = 0L
        var deep45Ms = 0L
        var micro10Ms = 0L

        for (r in rollups) {
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            totalSessions += r.sessionCount
            totalSegmentsFromRollups += r.segmentCount
            totalActiveMs += r.totalActiveMs
            totalPausedMs += r.totalPausedMs
            totalPauseCount += r.pauseCount
            if (r.longestUninterruptedMs > longestFromRollups) {
                longestFromRollups = r.longestUninterruptedMs
            }
            deep25Ms += r.deepWorkMs25m
            deep45Ms += r.deepWorkMs45m
            micro10Ms += r.microUnder10Ms
        }

        // Filter non-positive durations if any and ensure ascending order for Type-7 quantiles.
        var validCount = 0
        var alreadySorted = true
        var prev = Long.MIN_VALUE
        var segmentSumMs = 0L
        var segDeep25Ms = 0L
        var segDeep45Ms = 0L
        var segMicro10Ms = 0L
        var segLongestMs = 0L

        for (i in segmentDurationsMs.indices) {
            val d = segmentDurationsMs[i]
            if (d <= 0L) continue
            validCount += 1
            if (d < prev) alreadySorted = false
            prev = d
            segmentSumMs += d
            if (d > segLongestMs) segLongestMs = d
            if (d >= TimerDefaults.DEEP_WORK_THRESHOLD_25M_MS) segDeep25Ms += d
            if (d >= TimerDefaults.DEEP_WORK_THRESHOLD_45M_MS) segDeep45Ms += d
            if (d < TimerDefaults.MICRO_FRAGMENTATION_THRESHOLD_10M_MS) segMicro10Ms += d
        }

        val sortedDurations: LongArray = when {
            validCount == 0 -> LongArray(0)
            validCount == segmentDurationsMs.size && alreadySorted -> segmentDurationsMs
            else -> {
                val copy = LongArray(validCount)
                var idx = 0
                for (i in segmentDurationsMs.indices) {
                    val d = segmentDurationsMs[i]
                    if (d > 0L) copy[idx++] = d
                }
                copy.sort()
                copy
            }
        }

        val effectiveActiveMs = if (totalActiveMs > 0L) totalActiveMs else segmentSumMs
        val effectiveDeep25Ms = if (totalActiveMs > 0L) deep25Ms else segDeep25Ms
        val effectiveDeep45Ms = if (totalActiveMs > 0L) deep45Ms else segDeep45Ms
        val effectiveMicro10Ms = if (totalActiveMs > 0L) micro10Ms else segMicro10Ms
        val effectiveSegments = if (sortedDurations.isNotEmpty()) sortedDurations.size else totalSegmentsFromRollups
        val longestUninterruptedMs = maxOf(longestFromRollups, segLongestMs)

        val medianBlockMs = computeType7Quantile(sortedDurations, 0.50)
        val p90BlockMs = computeType7Quantile(sortedDurations, 0.90)

        val pausesPerHour = if (effectiveActiveMs >= MIN_ACTIVE_FOR_PAUSE_RATE_MS) {
            (totalPauseCount.toDouble() / (effectiveActiveMs.toDouble() / MILLIS_PER_HOUR)).toFloat()
        } else {
            null
        }

        val dwr25 = if (effectiveActiveMs > 0L) {
            (effectiveDeep25Ms.toDouble() / effectiveActiveMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val dwr45 = if (effectiveActiveMs > 0L) {
            (effectiveDeep45Ms.toDouble() / effectiveActiveMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val microRatio = if (effectiveActiveMs > 0L) {
            (effectiveMicro10Ms.toDouble() / effectiveActiveMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        return FocusQualityMetrics(
            totalSessions = totalSessions,
            totalSegments = effectiveSegments,
            totalActiveMs = effectiveActiveMs,
            totalPausedMs = totalPausedMs,
            totalPauseCount = totalPauseCount,
            medianBlockMs = medianBlockMs,
            p90BlockMs = p90BlockMs,
            longestUninterruptedMs = longestUninterruptedMs,
            pausesPerHour = pausesPerHour,
            deepWorkRatio25m = dwr25,
            deepWorkRatio45m = dwr45,
            microFragmentationRatio = microRatio,
        )
    }

    /**
     * Convenience overload accepting materialized [ActiveSegment] models.
     */
    fun computeFocusQuality(
        rollups: List<DailySubjectRollup>,
        segments: List<ActiveSegment>,
        subjectFilterId: String? = null,
    ): FocusQualityMetrics {
        val filtered = if (subjectFilterId == null) {
            LongArray(segments.size) { segments[it].durationMs }
        } else {
            val matching = segments.filter { it.subjectId == subjectFilterId }
            LongArray(matching.size) { matching[it].durationMs }
        }
        return computeFocusQuality(
            rollups = rollups,
            segmentDurationsMs = filtered,
            subjectFilterId = subjectFilterId,
        )
    }

    // -------------------------------------------------------------------------
    // Rolling 7d / 30d Momentum, Consistency (CR_30) & Rest-Day-Bridged Streaks
    // -------------------------------------------------------------------------

    /**
     * Computes rolling 7d/30d momentum metrics, `CR_30`, `CV_30`, 14-day OLS slope, humane
     * Rest-Day-bridged current & longest streaks, and daily [RollingTrendPoint]s for charting.
     *
     * Runs in O(N) over the dense calendar span using sliding-window sums.
     */
    fun computeMomentum(
        anchorDayKey: StudyDayKey,
        rollups: List<DailySubjectRollup>,
        restDayKeys: Set<StudyDayKey> = emptySet(),
        plannedRestWeekdaysMask: Int = RecurrenceMask.NONE,
        dailyGoalMs: Long = TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L,
        trendWindowDays: Int = 30,
        consistencyThresholdMs: Long = DEFAULT_CONSISTENCY_THRESHOLD_MS,
        streakActiveThresholdMs: Long = 1L,
        subjectFilterId: String? = null,
        graceDaysPerWeek: Int = TimerDefaults.DEFAULT_FORGIVING_GRACE_DAYS_PER_WEEK,
        weeklyTargetDays: Int = TimerDefaults.DEFAULT_WEEKLY_TARGET_DAYS,
    ): MomentumMetrics {
        val anchorDate = anchorDayKey.toLocalDate()
        val anchorEpoch = anchorDate.toEpochDay()
        val clampedTrendDays = trendWindowDays.coerceAtLeast(1)
        val anchorVal = anchorDayKey.value

        // Determine earliest relevant date across rollups, rest days, and required 30d lookback.
        var minEpoch = anchorEpoch - maxOf(clampedTrendDays + 29, 59).toLong()
        for (r in rollups) {
            if (r.studyDayKey.value > anchorVal) continue
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            val ep = r.studyDayKey.toLocalDate().toEpochDay()
            if (ep < minEpoch) minEpoch = ep
        }
        for (rk in restDayKeys) {
            if (rk.value > anchorVal) continue
            val ep = rk.toLocalDate().toEpochDay()
            if (ep < minEpoch) minEpoch = ep
        }

        val totalDays = (anchorEpoch - minEpoch).toInt() + 1
        val dailyMs = LongArray(totalDays)
        val isRestArray = BooleanArray(totalDays)

        for (r in rollups) {
            if (r.studyDayKey.value > anchorVal) continue
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            if (r.totalActiveMs <= 0L) continue
            val idx = (r.studyDayKey.toLocalDate().toEpochDay() - minEpoch).toInt()
            if (idx in 0 until totalDays) {
                dailyMs[idx] += r.totalActiveMs
            }
        }

        if (plannedRestWeekdaysMask != RecurrenceMask.NONE) {
            for (i in 0 until totalDays) {
                val isoWeekday = LocalDate.ofEpochDay(minEpoch + i).dayOfWeek.value
                if (RecurrenceMask.isScheduledForIsoWeekday(plannedRestWeekdaysMask, isoWeekday)) {
                    isRestArray[i] = true
                }
            }
        }
        for (rk in restDayKeys) {
            if (rk.value > anchorVal) continue
            val idx = (rk.toLocalDate().toEpochDay() - minEpoch).toInt()
            if (idx in 0 until totalDays) {
                isRestArray[idx] = true
            }
        }

        // O(N) sliding sums for SMA_7, SMA_30, and EWMA_7
        val trendStartIdx = (totalDays - clampedTrendDays).coerceAtLeast(0)
        val trendPoints = ArrayList<RollingTrendPoint>(totalDays - trendStartIdx)

        var sum7 = 0L
        var sum30 = 0L
        var ewma = 0.0
        var ewmaInitialized = false
        var anchorSma7 = 0L
        var anchorSma30 = 0L
        var anchorEwma7 = 0L

        for (i in 0 until totalDays) {
            val todayMs = dailyMs[i]
            sum7 += todayMs
            if (i >= 7) sum7 -= dailyMs[i - 7]

            sum30 += todayMs
            if (i >= 30) sum30 -= dailyMs[i - 30]

            ewma = if (!ewmaInitialized) {
                ewmaInitialized = true
                todayMs.toDouble()
            } else {
                EWMA_ALPHA * todayMs.toDouble() + (1.0 - EWMA_ALPHA) * ewma
            }

            val sma7 = sum7 / 7L
            val sma30 = sum30 / 30L
            val ewmaRounded = ewma.roundToLong()

            if (i == totalDays - 1) {
                anchorSma7 = sma7
                anchorSma30 = sma30
                anchorEwma7 = ewmaRounded
            }

            if (i >= trendStartIdx) {
                trendPoints.add(
                    RollingTrendPoint(
                        dayKey = StudyDayKey.fromLocalDate(LocalDate.ofEpochDay(minEpoch + i)),
                        activeMs = todayMs,
                        sma7Ms = sma7,
                        sma30Ms = sma30,
                        ewma7Ms = ewmaRounded,
                        isRestDay = isRestArray[i],
                    ),
                )
            }
        }

        // Momentum ratio (SMA_7 / SMA_30 when SMA_30 >= 5 min)
        val momentumRatio = if (anchorSma30 >= MIN_SMA30_FOR_MOMENTUM_MS) {
            (anchorSma7.toDouble() / anchorSma30.toDouble()).toFloat()
        } else {
            null
        }

        // 14-day OLS linear velocity slope (min/day per day)
        val olsStartIdx = totalDays - 14
        var mean14Min = 0.0
        for (k in 0 until 14) {
            val idx = olsStartIdx + k
            val v = if (idx >= 0) dailyMs[idx].toDouble() / MILLIS_PER_MINUTE else 0.0
            mean14Min += v
        }
        mean14Min /= 14.0
        var numerator14 = 0.0
        for (k in 0 until 14) {
            val idx = olsStartIdx + k
            val v = if (idx >= 0) dailyMs[idx].toDouble() / MILLIS_PER_MINUTE else 0.0
            numerator14 += (k.toDouble() - 6.5) * (v - mean14Min)
        }
        val slope14 = (numerator14 / OLS_14_DENOMINATOR).toFloat()

        // Consistency Rate CR_30 & Active-Day CV_30 over last 30 days
        var active30Count = 0
        var rest30Count = 0
        var nonZeroSumMin = 0.0
        var nonZeroCount = 0
        val nonZeroMinValues = DoubleArray(30)

        for (offset in 0 until 30) {
            val idx = totalDays - 1 - offset
            val ms = if (idx >= 0) dailyMs[idx] else 0L
            val isRest = if (idx >= 0) isRestArray[idx] else false
            if (ms >= consistencyThresholdMs) {
                active30Count += 1
            } else if (isRest) {
                rest30Count += 1
            }
            if (ms > 0L) {
                val mins = ms.toDouble() / MILLIS_PER_MINUTE
                nonZeroMinValues[nonZeroCount++] = mins
                nonZeroSumMin += mins
            }
        }

        val crDenominator = 30 - rest30Count
        val consistencyRate30 = when {
            crDenominator <= 0 -> if (active30Count > 0) 1f else 0f
            else -> (active30Count.toDouble() / crDenominator.toDouble()).toFloat().coerceIn(0f, 1f)
        }

        val cv30: Float? = if (nonZeroCount >= 2) {
            val mean = nonZeroSumMin / nonZeroCount.toDouble()
            if (mean > 0.0) {
                var sqDiffSum = 0.0
                for (k in 0 until nonZeroCount) {
                    val diff = nonZeroMinValues[k] - mean
                    sqDiffSum += diff * diff
                }
                val stdDev = sqrt(sqDiffSum / nonZeroCount.toDouble())
                (stdDev / mean).toFloat()
            } else {
                null
            }
        } else {
            null
        }

        // Humane Rest-Day-bridged streaks (Rest Days neither break nor inflate streaks!)
        val effectiveStreakThreshold = streakActiveThresholdMs.coerceAtLeast(1L)
        var longestStreak = 0
        var runningStreak = 0
        for (i in 0 until totalDays) {
            when {
                dailyMs[i] >= effectiveStreakThreshold -> {
                    runningStreak += 1
                    if (runningStreak > longestStreak) longestStreak = runningStreak
                }

                isRestArray[i] -> {
                    // Rest Day: preserve runningStreak without incrementing or breaking.
                }

                else -> {
                    runningStreak = 0
                }
            }
        }

        val currentStreak = computeCurrentBridgedStreak(
            dailyMs = dailyMs,
            isRestArray = isRestArray,
            thresholdMs = effectiveStreakThreshold,
        )

        val currentGoalStreak = if (dailyGoalMs > 0L) {
            computeCurrentBridgedStreak(
                dailyMs = dailyMs,
                isRestArray = isRestArray,
                thresholdMs = dailyGoalMs,
            )
        } else {
            0
        }

        // Humane forgiving streak (allows up to graceDaysPerWeek missed non-rest days per ISO week;
        // Rest Days remain neutral bridges that neither break, inflate, nor consume grace).
        val clampedGraceDays = graceDaysPerWeek.coerceIn(
            TimerDefaults.MIN_FORGIVING_GRACE_DAYS_PER_WEEK,
            TimerDefaults.MAX_FORGIVING_GRACE_DAYS_PER_WEEK,
        )
        val forgivingResult = computeForgivingStreak(
            minEpoch = minEpoch,
            anchorEpoch = anchorEpoch,
            dailyMs = dailyMs,
            isRestArray = isRestArray,
            thresholdMs = effectiveStreakThreshold,
            graceDaysPerWeek = clampedGraceDays,
        )

        // Guilt-free weekly consistency for current ISO week (Mon..anchorDayKey).
        val clampedWeeklyTarget = weeklyTargetDays.coerceIn(
            TimerDefaults.MIN_WEEKLY_TARGET_DAYS,
            TimerDefaults.MAX_WEEKLY_TARGET_DAYS,
        )
        val anchorMondayEpoch = isoWeekMondayEpoch(anchorEpoch)
        var weeklyActiveDays = 0
        var ep = anchorMondayEpoch
        while (ep <= anchorEpoch) {
            val idx = (ep - minEpoch).toInt()
            if (idx in 0 until totalDays && dailyMs[idx] >= effectiveStreakThreshold) {
                weeklyActiveDays += 1
            }
            ep += 1L
        }
        val weeklyConsistencyRatio =
            (weeklyActiveDays.toFloat() / clampedWeeklyTarget.toFloat()).coerceIn(0f, 1f)

        return MomentumMetrics(
            anchorDayKey = anchorDayKey,
            sma7Ms = anchorSma7,
            sma30Ms = anchorSma30,
            ewma7Ms = anchorEwma7,
            momentumRatio = momentumRatio,
            slope14MinPerDaySq = slope14,
            consistencyRate30 = consistencyRate30,
            coefficientOfVariation30 = cv30,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            currentGoalStreakDays = currentGoalStreak,
            trendPoints = trendPoints,
            forgivingStreakDays = forgivingResult.forgivingStreakDays,
            weeklyActiveDays = weeklyActiveDays,
            weeklyTargetDays = clampedWeeklyTarget,
            weeklyConsistencyRatio = weeklyConsistencyRatio,
            graceDaysUsedThisWeek = forgivingResult.graceDaysUsedThisWeek,
        )
    }

    private data class ForgivingStreakResult(
        val forgivingStreakDays: Int,
        val graceDaysUsedThisWeek: Int,
    )

    private fun isoWeekMondayEpoch(epochDay: Long): Long {
        val isoWeekday = LocalDate.ofEpochDay(epochDay).dayOfWeek.value // 1 = Mon .. 7 = Sun
        return epochDay - (isoWeekday - 1).toLong()
    }

    private fun computeForgivingStreak(
        minEpoch: Long,
        anchorEpoch: Long,
        dailyMs: LongArray,
        isRestArray: BooleanArray,
        thresholdMs: Long,
        graceDaysPerWeek: Int,
    ): ForgivingStreakResult {
        if (dailyMs.isEmpty()) return ForgivingStreakResult(0, 0)
        var cursor = dailyMs.size - 1

        // Allow today to remain in progress without consuming grace or breaking the streak.
        if (dailyMs[cursor] < thresholdMs && !isRestArray[cursor]) {
            cursor -= 1
        }

        val currentWeekMondayEpoch = isoWeekMondayEpoch(anchorEpoch)
        val graceUsedByWeek = HashMap<Long, Int>()
        var streak = 0
        var committedGraceThisWeek = 0

        while (cursor >= 0) {
            when {
                dailyMs[cursor] >= thresholdMs -> {
                    streak += 1
                    // Any grace days traversed in the current ISO week closer to today are now
                    // confirmed bridges to an earlier study day.
                    committedGraceThisWeek = graceUsedByWeek[currentWeekMondayEpoch] ?: 0
                }

                isRestArray[cursor] -> {
                    // Neutral bridge: neither breaks, inflates, nor consumes a grace day.
                }

                else -> {
                    val weekMonday = isoWeekMondayEpoch(minEpoch + cursor.toLong())
                    val usedInWeek = (graceUsedByWeek[weekMonday] ?: 0) + 1
                    if (usedInWeek > graceDaysPerWeek) {
                        break
                    }
                    graceUsedByWeek[weekMonday] = usedInWeek
                }
            }
            cursor -= 1
        }

        return ForgivingStreakResult(
            forgivingStreakDays = streak,
            graceDaysUsedThisWeek = committedGraceThisWeek,
        )
    }

    private fun computeCurrentBridgedStreak(
        dailyMs: LongArray,
        isRestArray: BooleanArray,
        thresholdMs: Long,
    ): Int {
        if (dailyMs.isEmpty()) return 0
        var cursor = dailyMs.size - 1

        // If today has not yet met threshold and is not a rest day, allow grace for today
        // (streak stays alive based on yesterday until today ends).
        if (dailyMs[cursor] < thresholdMs && !isRestArray[cursor]) {
            cursor -= 1
        }

        var streak = 0
        while (cursor >= 0) {
            when {
                dailyMs[cursor] >= thresholdMs -> streak += 1
                isRestArray[cursor] -> {
                    // Bridge over Rest Day without breaking or inflating.
                }

                else -> break
            }
            cursor -= 1
        }
        return streak
    }

    // -------------------------------------------------------------------------
    // D-Day Simple Daily-Pace Readout (v1.0)
    // -------------------------------------------------------------------------

    /**
     * Computes the deterministic v1.0 [DDayPaceReadout] for an active [DDayGoal] with
     * `targetTotalHours > 0`. Returns `null` if [goal] has no positive `targetTotalHours`.
     */
    fun computeDDayPaceReadout(
        goal: DDayGoal,
        todayKey: StudyDayKey,
        rollups: List<DailySubjectRollup>,
        restDayKeys: Set<StudyDayKey> = emptySet(),
    ): DDayPaceReadout? {
        val targetHours = goal.targetTotalHours ?: return null
        if (targetHours <= 0.0) return null

        val linkedSubjects = goal.linkedSubjectIds
        val startVal = goal.startDayKey.value
        val todayVal = todayKey.value
        val window7StartKey = todayKey.minusDays(7)
        val window14StartKey = todayKey.minusDays(14)

        var completedMs = 0L
        var todayCompletedMs = 0L
        var last7CompletedMs = 0L
        var last14CompletedMs = 0L

        for (r in rollups) {
            if (linkedSubjects.isNotEmpty() && r.subjectId !in linkedSubjects) continue
            val dayVal = r.studyDayKey.value
            if (dayVal > todayVal) continue

            if (dayVal >= startVal) {
                completedMs += r.totalActiveMs
                if (dayVal == todayVal) {
                    todayCompletedMs += r.totalActiveMs
                }
            }

            // Observed rolling pace uses the last k completed logical days [today - k, today - 1]
            // so an unfinished current morning does not artificially depress the pace.
            if (dayVal >= window7StartKey.value && dayVal < todayVal) {
                last7CompletedMs += r.totalActiveMs
            }
            if (dayVal >= window14StartKey.value && dayVal < todayVal) {
                last14CompletedMs += r.totalActiveMs
            }
        }

        val completedHours = completedMs.toDouble() / MILLIS_PER_HOUR
        val todayCompletedHours = todayCompletedMs.toDouble() / MILLIS_PER_HOUR
        val remainingHours = (targetHours - completedHours).coerceAtLeast(0.0)
        val daysLeft = goal.daysRemainingFrom(todayKey)

        // Count remaining non-rest study days respecting both plannedRestWeekdaysMask and ad-hoc restDayKeys.
        val remainingStudyDaysInclToday = countNonRestDays(
            startInclusive = todayKey,
            endExclusive = goal.targetDayKey,
            plannedRestWeekdaysMask = goal.plannedRestWeekdaysMask,
            restDayKeys = restDayKeys,
        )
        val remainingStudyDaysExclToday = countNonRestDays(
            startInclusive = todayKey.plusDays(1),
            endExclusive = goal.targetDayKey,
            plannedRestWeekdaysMask = goal.plannedRestWeekdaysMask,
            restDayKeys = restDayKeys,
        )

        val completedBeforeToday = (completedHours - todayCompletedHours).coerceAtLeast(0.0)
        val requiredDailyHours = if (remainingHours <= 0.0) {
            0.0
        } else {
            val denom = remainingStudyDaysInclToday.coerceAtLeast(1).toDouble()
            (targetHours - completedBeforeToday).coerceAtLeast(0.0) / denom
        }

        val requiredFutureDailyHours = if (remainingHours <= 0.0) {
            0.0
        } else {
            remainingHours / remainingStudyDaysExclToday.coerceAtLeast(1).toDouble()
        }

        // Study-day denominators in the last 7 / 14 completed days
        val studyDaysIn7 = countNonRestDays(
            startInclusive = window7StartKey,
            endExclusive = todayKey,
            plannedRestWeekdaysMask = goal.plannedRestWeekdaysMask,
            restDayKeys = restDayKeys,
        ).coerceAtLeast(1)
        val studyDaysIn14 = countNonRestDays(
            startInclusive = window14StartKey,
            endExclusive = todayKey,
            plannedRestWeekdaysMask = goal.plannedRestWeekdaysMask,
            restDayKeys = restDayKeys,
        ).coerceAtLeast(1)

        // If user has no prior completed days yet but studied today, use today's hours as initial pace.
        val rolling7dDailyHours = if (last7CompletedMs > 0L) {
            (last7CompletedMs.toDouble() / MILLIS_PER_HOUR) / studyDaysIn7.toDouble()
        } else if (todayCompletedMs > 0L) {
            todayCompletedHours
        } else {
            0.0
        }

        val rolling14dDailyHours = if (last14CompletedMs > 0L) {
            (last14CompletedMs.toDouble() / MILLIS_PER_HOUR) / studyDaysIn14.toDouble()
        } else if (todayCompletedMs > 0L) {
            todayCompletedHours
        } else {
            0.0
        }

        val paceDelta = rolling7dDailyHours - requiredDailyHours
        val formattedDelta = formatPaceDelta(
            remainingHours = remainingHours,
            paceDeltaHoursPerDay = paceDelta,
        )
        val progressFraction = (completedHours / targetHours).toFloat().coerceIn(0f, 1f)
        val isOnTrack = remainingHours <= 0.0 || paceDelta >= -0.05

        return DDayPaceReadout(
            goalId = goal.id,
            title = goal.title,
            targetDayKey = goal.targetDayKey,
            startDayKey = goal.startDayKey,
            targetTotalHours = targetHours,
            completedHours = completedHours,
            todayCompletedHours = todayCompletedHours,
            remainingHours = remainingHours,
            daysLeft = daysLeft,
            remainingStudyDays = remainingStudyDaysInclToday,
            requiredDailyHours = requiredDailyHours,
            requiredFutureDailyHours = requiredFutureDailyHours,
            rolling7dDailyHours = rolling7dDailyHours,
            rolling14dDailyHours = rolling14dDailyHours,
            paceDeltaHoursPerDay = paceDelta,
            progressFraction = progressFraction,
            formattedPaceDelta = formattedDelta,
            isOnTrack = isOnTrack,
        )
    }

    /**
     * Convenience helper computing [DDayPaceReadout] for every active [DDayGoal] with a positive
     * cumulative hour target.
     */
    fun computeDDayPaceReadouts(
        goals: List<DDayGoal>,
        todayKey: StudyDayKey,
        rollups: List<DailySubjectRollup>,
        restDayKeys: Set<StudyDayKey> = emptySet(),
    ): List<DDayPaceReadout> = goals.mapNotNull { goal ->
        if (goal.deletedAtUtcMs != null || goal.isCompleted) return@mapNotNull null
        computeDDayPaceReadout(
            goal = goal,
            todayKey = todayKey,
            rollups = rollups,
            restDayKeys = restDayKeys,
        )
    }

    private fun countNonRestDays(
        startInclusive: StudyDayKey,
        endExclusive: StudyDayKey,
        plannedRestWeekdaysMask: Int,
        restDayKeys: Set<StudyDayKey>,
    ): Int {
        val startDate = startInclusive.toLocalDate()
        val endDate = endExclusive.toLocalDate()
        if (!startDate.isBefore(endDate)) return 0
        var count = 0
        var cursor = startDate
        while (cursor.isBefore(endDate)) {
            val key = StudyDayKey.fromLocalDate(cursor)
            val isRest = key in restDayKeys ||
                RecurrenceMask.isScheduledForIsoWeekday(plannedRestWeekdaysMask, cursor.dayOfWeek.value)
            if (!isRest) count += 1
            cursor = cursor.plusDays(1)
        }
        return count
    }

    private fun formatPaceDelta(remainingHours: Double, paceDeltaHoursPerDay: Double): String {
        if (remainingHours <= 0.0) return "Target reached"
        val roundedTenths = (paceDeltaHoursPerDay * 10.0).roundToInt()
        return when {
            roundedTenths == 0 -> "On pace"
            roundedTenths > 0 -> String.format(Locale.US, "+%.1fh/d ahead", roundedTenths / 10.0)
            else -> String.format(Locale.US, "-%.1fh/d behind", abs(roundedTenths) / 10.0)
        }
    }
}
