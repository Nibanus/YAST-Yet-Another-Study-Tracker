package com.nibanus.studytracker.widget

import androidx.compose.ui.graphics.toArgb
import com.nibanus.studytracker.core.designsystem.theme.normalizeSubjectSlotIndex
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.analytics.AnalyticsCalculator
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.core.timer.LiveTimerState
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure-JVM deterministic projection builder for Home Screen Glance widgets.
 *
 * Computes compact-pill and command-center states strictly from discrete snapshots
 * (never driven by a 1Hz polling ticker).
 */
object WidgetSnapshotBuilder {

    const val APP_FALLBACK_TITLE: String = "YAST"
    const val MAX_QUICK_START_SUBJECTS: Int = 4
    const val MAX_PROGRESS_SEGMENTS: Int = 5
    const val PROGRESS_BAR_SLOT_COUNT: Int = 10
    const val OVERFLOW_SEGMENT_SUBJECT_ID: String = "__other__"
    const val HEATMAP_WEEK_ROWS: Int = 4
    const val HEATMAP_DAYS_PER_WEEK: Int = 7
    const val HEATMAP_TOTAL_DAYS: Int = HEATMAP_WEEK_ROWS * HEATMAP_DAYS_PER_WEEK
    private const val OVERFLOW_COLOR_SLOT: Int = 11 // Neutral Slate OKLCH slot

    /**
     * Builds the immutable [CompactPillWidgetState] for the 2x1 Compact Timer Pill widget.
     */
    fun buildCompactPillState(
        liveTimerState: LiveTimerState,
        subjects: List<Subject>,
        todayRollups: List<DailySubjectRollup>,
        pinnedDDayGoal: DDayGoal?,
        preferences: UserPreferences,
        todayKey: StudyDayKey,
        nowElapsedMs: Long,
    ): CompactPillWidgetState {
        val phase = resolvePhase(liveTimerState)
        val activeSubjects = filterAndSortActiveSubjects(subjects)
        val subjectById = subjects.associateBy { it.id }

        val activeElapsedMs = resolveLiveActiveElapsedMs(liveTimerState, nowElapsedMs)
        val liveTodayContributionMs = resolveLiveTodayContributionMs(liveTimerState, todayKey, activeElapsedMs)
        val committedTotalMs = todayRollups.sumOf { it.totalActiveMs.coerceAtLeast(0L) }
        val todayTotalMs = committedTotalMs + liveTodayContributionMs

        val activeSubject = liveTimerState.subjectId?.let { subjectById[it] }
        val quickStartSubject = activeSubjects.firstOrNull()

        val displaySubjectSlot = when {
            phase.isActive -> normalizeSubjectSlotIndex(
                activeSubject?.colorSlotIndex ?: liveTimerState.subjectColorSlot,
            )
            quickStartSubject != null -> normalizeSubjectSlotIndex(quickStartSubject.colorSlotIndex)
            else -> 0
        }
        val darkArgb = subjectAccentArgb(displaySubjectSlot, isDark = true)
        val lightArgb = subjectAccentArgb(displaySubjectSlot, isDark = false)

        val resolvedActiveName = activeSubject?.name?.takeIf { it.isNotBlank() }
            ?: liveTimerState.subjectName.takeIf { it.isNotBlank() }

        val title = when {
            phase.isBreak -> if (resolvedActiveName != null) "Break · $resolvedActiveName" else "Break"
            phase.isActive -> resolvedActiveName ?: APP_FALLBACK_TITLE
            quickStartSubject != null -> quickStartSubject.name
            else -> APP_FALLBACK_TITLE
        }

        val formattedTodayTotal = DurationFormatter.formatCompact(todayTotalMs)
        val formattedActiveElapsed = DurationFormatter.formatCompact(activeElapsedMs)
        val overtimeMs = if (phase == WidgetTimerPhase.OVERTIME) {
            liveTimerState.computeOvertimeMs(nowElapsedMs)
        } else {
            0L
        }

        val subtitle = when (phase) {
            WidgetTimerPhase.RUNNING -> if (activeElapsedMs > 0L) {
                "Running · $formattedActiveElapsed"
            } else {
                "Running"
            }
            WidgetTimerPhase.OVERTIME -> if (overtimeMs > 0L) {
                "Overtime · +${DurationFormatter.formatCompact(overtimeMs)}"
            } else {
                "Overtime"
            }
            WidgetTimerPhase.PAUSED -> if (activeElapsedMs > 0L) {
                "Paused · $formattedActiveElapsed"
            } else {
                "Paused"
            }
            WidgetTimerPhase.BREAK_RUNNING -> "Break · Running"
            WidgetTimerPhase.BREAK_PAUSED -> "Break · Paused"
            WidgetTimerPhase.IDLE -> when {
                todayTotalMs > 0L -> "Today $formattedTodayTotal"
                quickStartSubject != null -> "Tap to start"
                else -> "Open to add subject"
            }
        }

        val statusBadge = when (phase) {
            WidgetTimerPhase.RUNNING -> "LIVE"
            WidgetTimerPhase.OVERTIME -> "OVER"
            WidgetTimerPhase.PAUSED -> "PAUSED"
            WidgetTimerPhase.BREAK_RUNNING, WidgetTimerPhase.BREAK_PAUSED -> "BREAK"
            WidgetTimerPhase.IDLE -> "IDLE"
        }

        val dDayCountdown = resolvePinnedDDayCountdown(pinnedDDayGoal, todayKey)

        return CompactPillWidgetState(
            phase = phase,
            activeSubjectId = if (phase.isActive) liveTimerState.subjectId else null,
            quickStartSubjectId = if (phase.isActive) liveTimerState.subjectId else quickStartSubject?.id,
            title = title,
            subtitle = subtitle,
            statusBadge = statusBadge,
            subjectColorSlot = displaySubjectSlot,
            subjectDarkColorArgb = darkArgb,
            subjectLightColorArgb = lightArgb,
            todayTotalMs = todayTotalMs,
            formattedTodayTotal = formattedTodayTotal,
            activeElapsedMs = activeElapsedMs,
            formattedActiveElapsed = formattedActiveElapsed,
            showStopButton = phase.isActive,
            canTogglePlayPause = phase.isActive || quickStartSubject != null,
            pinnedDDayCountdown = dDayCountdown,
        )
    }

    /**
     * Builds the immutable [CommandCenterWidgetState] for the 4x2 Today Command Center widget.
     */
    fun buildCommandCenterState(
        liveTimerState: LiveTimerState,
        subjects: List<Subject>,
        todayRollups: List<DailySubjectRollup>,
        pinnedDDayGoal: DDayGoal?,
        preferences: UserPreferences,
        todayKey: StudyDayKey,
        nowElapsedMs: Long,
    ): CommandCenterWidgetState {
        val phase = resolvePhase(liveTimerState)
        val activeSubjects = filterAndSortActiveSubjects(subjects)
        val allSubjectsById = subjects.associateBy { it.id }

        val activeElapsedMs = resolveLiveActiveElapsedMs(liveTimerState, nowElapsedMs)
        val liveTodayContributionMs = resolveLiveTodayContributionMs(liveTimerState, todayKey, activeElapsedMs)

        // Aggregate today's study milliseconds per subject (committed rollups + live active session).
        val todayMsBySubject = linkedMapOf<String, Long>()
        for (rollup in todayRollups) {
            val activeMs = rollup.totalActiveMs.coerceAtLeast(0L)
            if (activeMs > 0L) {
                todayMsBySubject[rollup.subjectId] = (todayMsBySubject[rollup.subjectId] ?: 0L) + activeMs
            }
        }
        val liveStudySubjectId = if (liveTodayContributionMs > 0L) liveTimerState.subjectId else null
        if (liveStudySubjectId != null) {
            todayMsBySubject[liveStudySubjectId] =
                (todayMsBySubject[liveStudySubjectId] ?: 0L) + liveTodayContributionMs
        }

        val todayTotalMs = todayMsBySubject.values.sum()
        val dailyGoalMs = preferences.dailyTotalGoalSec.coerceAtLeast(0).toLong() * 1_000L
        val hasDailyGoal = dailyGoalMs > 0L
        val dailyGoalFraction = if (hasDailyGoal) {
            (todayTotalMs.toFloat() / dailyGoalMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val dailyGoalPercent = (dailyGoalFraction * 100f).roundToInt().coerceIn(0, 100)

        val segments = buildProgressSegments(
            todayMsBySubject = todayMsBySubject,
            todayTotalMs = todayTotalMs,
            allSubjectsById = allSubjectsById,
            liveTimerState = liveTimerState,
        )
        val barSlots = quantizeSegmentsToBarSlots(
            segments = segments,
            dailyGoalFraction = dailyGoalFraction,
            hasDailyGoal = hasDailyGoal,
            slotCount = PROGRESS_BAR_SLOT_COUNT,
        )

        val topSubjects = buildTopSubjects(
            activeSubjects = activeSubjects,
            todayMsBySubject = todayMsBySubject,
            liveTimerState = liveTimerState,
            phase = phase,
            allSubjectsById = allSubjectsById,
        )

        val activeSubjectId = if (phase.isActive) liveTimerState.subjectId else null
        val activeSubjectObj = activeSubjectId?.let { allSubjectsById[it] }
        val activeSubjectSlot = activeSubjectId?.let {
            normalizeSubjectSlotIndex(activeSubjectObj?.colorSlotIndex ?: liveTimerState.subjectColorSlot)
        }
        val activeSubjectName = activeSubjectId?.let {
            activeSubjectObj?.name?.takeIf { name -> name.isNotBlank() }
                ?: liveTimerState.subjectName.takeIf { name -> name.isNotBlank() }
        }
        val activeStatusLabel = when (phase) {
            WidgetTimerPhase.RUNNING -> "Running"
            WidgetTimerPhase.OVERTIME -> "Overtime"
            WidgetTimerPhase.PAUSED -> if (activeElapsedMs > 0L) {
                "Paused · ${DurationFormatter.formatCompact(activeElapsedMs)}"
            } else {
                "Paused"
            }
            WidgetTimerPhase.BREAK_RUNNING -> "Break"
            WidgetTimerPhase.BREAK_PAUSED -> "Break paused"
            WidgetTimerPhase.IDLE -> null
        }

        val pinnedDDayCountdown = resolvePinnedDDayCountdown(pinnedDDayGoal, todayKey)
        val pinnedDDayLabel = resolvePinnedDDayLabel(pinnedDDayGoal, todayKey)

        return CommandCenterWidgetState(
            todayKey = todayKey,
            phase = phase,
            activeSubjectId = activeSubjectId,
            activeSubjectName = activeSubjectName,
            activeSubjectDarkColorArgb = activeSubjectSlot?.let { subjectAccentArgb(it, isDark = true) },
            activeSubjectLightColorArgb = activeSubjectSlot?.let { subjectAccentArgb(it, isDark = false) },
            activeStatusLabel = activeStatusLabel,
            todayTotalMs = todayTotalMs,
            formattedTodayTotal = DurationFormatter.formatCompact(todayTotalMs),
            dailyGoalMs = dailyGoalMs,
            dailyGoalFraction = dailyGoalFraction,
            dailyGoalPercent = dailyGoalPercent,
            hasDailyGoal = hasDailyGoal,
            pinnedDDayLabel = pinnedDDayLabel,
            pinnedDDayCountdown = pinnedDDayCountdown,
            segments = segments,
            barSlots = barSlots,
            topSubjects = topSubjects,
            isEmpty = topSubjects.isEmpty(),
        )
    }

    /**
     * Builds the immutable [HeatmapStripWidgetState] for the 4x2 (resizable to 4x1) Consistency
     * Strip widget covering the rolling last 28 days (4 rows × 7 columns ending on [todayKey]).
     */
    fun buildHeatmapStripState(
        liveTimerState: LiveTimerState,
        rollups: List<DailySubjectRollup>,
        restDayKeys: Set<StudyDayKey>,
        preferences: UserPreferences,
        todayKey: StudyDayKey,
        nowElapsedMs: Long,
    ): HeatmapStripWidgetState {
        val activeElapsedMs = resolveLiveActiveElapsedMs(liveTimerState, nowElapsedMs)
        val liveTodayContributionMs = resolveLiveTodayContributionMs(liveTimerState, todayKey, activeElapsedMs)
        val liveSubjectId = liveTimerState.subjectId

        val effectiveRollups = if (liveTodayContributionMs > 0L && liveSubjectId != null) {
            rollups + DailySubjectRollup(
                studyDayKey = todayKey,
                subjectId = liveSubjectId,
                totalActiveMs = liveTodayContributionMs,
                totalPausedMs = 0L,
                sessionCount = 1,
                pauseCount = 0,
                segmentCount = 1,
                longestUninterruptedMs = liveTodayContributionMs,
                deepWorkMs25m = 0L,
                deepWorkMs45m = 0L,
                microUnder10Ms = 0L,
                firstStartUtcMs = 0L,
                lastEndUtcMs = 0L,
                updatedAtMs = 0L,
            )
        } else {
            rollups
        }

        val dailyGoalMs = preferences.dailyTotalGoalSec.coerceAtLeast(0).toLong() * 1_000L
        val heatmapMode = if (dailyGoalMs > 0L) {
            HeatmapMode.GOAL_RELATIVE
        } else {
            HeatmapMode.ADAPTIVE_QUARTILE
        }
        val startDayKey = todayKey.minusDays((HEATMAP_TOTAL_DAYS - 1).toLong())

        val heatmap = AnalyticsCalculator.computeContributionHeatmap(
            startDayKey = startDayKey,
            endDayKey = todayKey,
            rollups = effectiveRollups,
            mode = heatmapMode,
            dailyGoalMs = dailyGoalMs,
            restDayKeys = restDayKeys,
        )

        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = todayKey,
            rollups = effectiveRollups,
            restDayKeys = restDayKeys,
            dailyGoalMs = dailyGoalMs,
            trendWindowDays = HEATMAP_TOTAL_DAYS,
            graceDaysPerWeek = preferences.forgivingGraceDaysPerWeek,
            weeklyTargetDays = preferences.weeklyTargetDays,
        )

        val todayTotalMs = effectiveRollups
            .asSequence()
            .filter { it.studyDayKey == todayKey }
            .sumOf { it.totalActiveMs.coerceAtLeast(0L) }

        val widgetCells = heatmap.cells.map { cell ->
            WidgetHeatmapCell(
                dayKey = cell.dayKey,
                activeMs = cell.activeMs,
                intensityLevel = cell.intensityLevel.coerceIn(0, 4),
                isRestDay = cell.isRestDay,
                isToday = cell.dayKey == todayKey,
            )
        }
        val weeks = widgetCells.chunked(HEATMAP_DAYS_PER_WEEK)
        val recentSevenDays = weeks.lastOrNull().orEmpty()

        val weeklyPercent = (momentum.weeklyConsistencyRatio * 100f).roundToInt().coerceIn(0, 100)
        val weeklyConsistencyLabel =
            "${momentum.weeklyActiveDays}/${momentum.weeklyTargetDays} · ${weeklyPercent}%"
        val forgivingStreakLabel = "${momentum.forgivingStreakDays}d"

        return HeatmapStripWidgetState(
            todayKey = todayKey,
            todayTotalMs = todayTotalMs,
            formattedTodayTotal = DurationFormatter.formatCompact(todayTotalMs),
            weeklyActiveDays = momentum.weeklyActiveDays,
            weeklyTargetDays = momentum.weeklyTargetDays,
            weeklyConsistencyPercent = weeklyPercent,
            weeklyConsistencyLabel = weeklyConsistencyLabel,
            forgivingStreakDays = momentum.forgivingStreakDays,
            forgivingStreakLabel = forgivingStreakLabel,
            graceDaysPerWeek = preferences.forgivingGraceDaysPerWeek,
            graceDaysUsedThisWeek = momentum.graceDaysUsedThisWeek,
            weeks = weeks,
            recentSevenDays = recentSevenDays,
            hasAnyActivity = heatmap.activeDaysCount > 0 || todayTotalMs > 0L,
        )
    }

    /**
     * Quantizes [segments] into [slotCount] equal-weight Glance progress bar slots via
     * Largest Remainder (Hamilton) apportionment so the Glance `Row` never exceeds RemoteViews'
     * 10-child limit while accurately depicting both daily goal completion and subject mix.
     */
    fun quantizeSegmentsToBarSlots(
        segments: List<WidgetProgressSegment>,
        dailyGoalFraction: Float,
        hasDailyGoal: Boolean,
        slotCount: Int = PROGRESS_BAR_SLOT_COUNT,
    ): List<WidgetBarSlot> {
        val safeSlots = slotCount.coerceIn(1, PROGRESS_BAR_SLOT_COUNT)
        if (segments.isEmpty()) return emptyList()

        val filledSlots = if (hasDailyGoal) {
            (dailyGoalFraction.coerceIn(0f, 1f) * safeSlots).roundToInt().coerceIn(1, safeSlots)
        } else {
            safeSlots
        }

        val rawQuotas = segments.map { it.fraction.coerceAtLeast(0f).toDouble() * filledSlots.toDouble() }
        val baseCounts = rawQuotas.map { floor(it).toInt() }.toMutableList()
        var remaining = (filledSlots - baseCounts.sum()).coerceAtLeast(0)

        if (remaining > 0) {
            val rankedByRemainder = rawQuotas.indices.sortedWith(
                compareByDescending<Int> { rawQuotas[it] - baseCounts[it] }
                    .thenBy { it },
            )
            var cursor = 0
            while (remaining > 0 && rankedByRemainder.isNotEmpty()) {
                val targetIndex = rankedByRemainder[cursor % rankedByRemainder.size]
                baseCounts[targetIndex] += 1
                remaining -= 1
                cursor += 1
            }
        }

        val result = ArrayList<WidgetBarSlot>(safeSlots)
        for (i in segments.indices) {
            val seg = segments[i]
            repeat(baseCounts[i]) {
                result += WidgetBarSlot(
                    subjectId = seg.subjectId,
                    isFilled = true,
                    darkColorArgb = seg.darkColorArgb,
                    lightColorArgb = seg.lightColorArgb,
                )
            }
        }
        while (result.size < safeSlots) {
            result += WidgetBarSlot(
                subjectId = null,
                isFilled = false,
                darkColorArgb = null,
                lightColorArgb = null,
            )
        }
        return result
    }

    /**
     * Formats the pinned D-Day badge label (`"D-42 · Exam"`, `"D-Day · Exam"`, `"D+3 · Exam"`),
     * or returns `null` when no active pinned D-Day goal exists.
     */
    fun resolvePinnedDDayLabel(
        pinnedDDayGoal: DDayGoal?,
        todayKey: StudyDayKey,
    ): String? {
        val goal = pinnedDDayGoal ?: return null
        if (goal.deletedAtUtcMs != null || goal.isCompleted) return null
        val countdown = goal.formatCountdownLabel(todayKey)
        val title = goal.title.trim()
        return if (title.isNotEmpty()) "$countdown · $title" else countdown
    }

    private fun resolvePinnedDDayCountdown(
        pinnedDDayGoal: DDayGoal?,
        todayKey: StudyDayKey,
    ): String? {
        val goal = pinnedDDayGoal ?: return null
        if (goal.deletedAtUtcMs != null || goal.isCompleted) return null
        return goal.formatCountdownLabel(todayKey)
    }

    private fun resolvePhase(liveTimerState: LiveTimerState): WidgetTimerPhase {
        if (!liveTimerState.isActive) return WidgetTimerPhase.IDLE
        if (liveTimerState.isBreak) {
            return if (liveTimerState.isPaused) {
                WidgetTimerPhase.BREAK_PAUSED
            } else {
                WidgetTimerPhase.BREAK_RUNNING
            }
        }
        return when {
            liveTimerState.isPaused -> WidgetTimerPhase.PAUSED
            liveTimerState.status == TimerStatus.OVERTIME || liveTimerState.isOvertime -> WidgetTimerPhase.OVERTIME
            else -> WidgetTimerPhase.RUNNING
        }
    }

    private fun resolveLiveActiveElapsedMs(
        liveTimerState: LiveTimerState,
        nowElapsedMs: Long,
    ): Long {
        if (!liveTimerState.isActive || liveTimerState.isBreak) return 0L
        return liveTimerState.computeActiveElapsedMs(nowElapsedMs).coerceAtLeast(0L)
    }

    private fun resolveLiveTodayContributionMs(
        liveTimerState: LiveTimerState,
        todayKey: StudyDayKey,
        activeElapsedMs: Long,
    ): Long {
        if (activeElapsedMs <= 0L || liveTimerState.subjectId == null) return 0L
        val sessionDay = liveTimerState.studyDayKey
        return if (sessionDay == null || sessionDay == todayKey) activeElapsedMs else 0L
    }

    private fun filterAndSortActiveSubjects(subjects: List<Subject>): List<Subject> =
        subjects
            .filter { !it.isArchived && it.deletedAtMs == null }
            .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs }.thenBy { it.id })

    private fun buildTopSubjects(
        activeSubjects: List<Subject>,
        todayMsBySubject: Map<String, Long>,
        liveTimerState: LiveTimerState,
        phase: WidgetTimerPhase,
        allSubjectsById: Map<String, Subject>,
    ): List<WidgetSubjectItem> {
        val orderedCandidates = mutableListOf<Subject>()
        val prioritizedSubjectId = if (phase.isActive && !phase.isBreak) liveTimerState.subjectId else null

        if (prioritizedSubjectId != null) {
            val activeFromList = activeSubjects.firstOrNull { it.id == prioritizedSubjectId }
            if (activeFromList != null) {
                orderedCandidates += activeFromList
            } else {
                val fallbackObj = allSubjectsById[prioritizedSubjectId]
                orderedCandidates += Subject(
                    id = prioritizedSubjectId,
                    name = fallbackObj?.name?.takeIf { it.isNotBlank() }
                        ?: liveTimerState.subjectName.ifBlank { APP_FALLBACK_TITLE },
                    colorSlotIndex = fallbackObj?.colorSlotIndex ?: liveTimerState.subjectColorSlot,
                    colorHex = fallbackObj?.colorHex ?: liveTimerState.subjectColorHex,
                    createdAtMs = fallbackObj?.createdAtMs ?: 0L,
                    updatedAtMs = fallbackObj?.updatedAtMs ?: 0L,
                )
            }
        }

        for (subject in activeSubjects) {
            if (orderedCandidates.size >= MAX_QUICK_START_SUBJECTS) break
            if (subject.id != prioritizedSubjectId) {
                orderedCandidates += subject
            }
        }

        return orderedCandidates.take(MAX_QUICK_START_SUBJECTS).map { subject ->
            val slot = normalizeSubjectSlotIndex(subject.colorSlotIndex)
            val durationMs = todayMsBySubject[subject.id] ?: 0L
            val isActiveStudySubject = phase.isActive && !phase.isBreak && liveTimerState.subjectId == subject.id
            WidgetSubjectItem(
                subjectId = subject.id,
                name = subject.name,
                colorSlotIndex = slot,
                darkColorArgb = subjectAccentArgb(slot, isDark = true),
                lightColorArgb = subjectAccentArgb(slot, isDark = false),
                todayDurationMs = durationMs,
                formattedTodayDuration = DurationFormatter.formatCompact(durationMs),
                isActiveSubject = isActiveStudySubject,
                isRunning = isActiveStudySubject && phase.isRunning,
                isPaused = isActiveStudySubject && phase.isPaused,
            )
        }
    }

    private fun buildProgressSegments(
        todayMsBySubject: Map<String, Long>,
        todayTotalMs: Long,
        allSubjectsById: Map<String, Subject>,
        liveTimerState: LiveTimerState,
    ): List<WidgetProgressSegment> {
        if (todayTotalMs <= 0L || todayMsBySubject.isEmpty()) return emptyList()

        val sortedEntries = todayMsBySubject.entries
            .filter { it.value > 0L }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })

        if (sortedEntries.isEmpty()) return emptyList()

        val rawSegments = if (sortedEntries.size <= MAX_PROGRESS_SEGMENTS) {
            sortedEntries.map { (subjectId, durationMs) ->
                val slot = resolveSubjectSlot(subjectId, allSubjectsById, liveTimerState)
                Triple(subjectId, slot, durationMs)
            }
        } else {
            val headCount = MAX_PROGRESS_SEGMENTS - 1
            val head = sortedEntries.take(headCount).map { (subjectId, durationMs) ->
                val slot = resolveSubjectSlot(subjectId, allSubjectsById, liveTimerState)
                Triple(subjectId, slot, durationMs)
            }
            val overflowMs = sortedEntries.drop(headCount).sumOf { it.value }
            head + Triple(OVERFLOW_SEGMENT_SUBJECT_ID, OVERFLOW_COLOR_SLOT, overflowMs)
        }

        val totalDouble = todayTotalMs.toDouble()
        val result = ArrayList<WidgetProgressSegment>(rawSegments.size)
        var accumulatedFraction = 0.0

        rawSegments.forEachIndexed { index, (subjectId, slot, durationMs) ->
            val fraction = if (index == rawSegments.lastIndex) {
                (1.0 - accumulatedFraction).coerceIn(0.0, 1.0).toFloat()
            } else {
                val f = (durationMs.toDouble() / totalDouble).coerceIn(0.0, 1.0)
                accumulatedFraction += f
                f.toFloat()
            }
            result += WidgetProgressSegment(
                subjectId = subjectId,
                colorSlotIndex = slot,
                darkColorArgb = subjectAccentArgb(slot, isDark = true),
                lightColorArgb = subjectAccentArgb(slot, isDark = false),
                durationMs = durationMs,
                fraction = fraction,
            )
        }
        return result
    }

    private fun resolveSubjectSlot(
        subjectId: String,
        allSubjectsById: Map<String, Subject>,
        liveTimerState: LiveTimerState,
    ): Int {
        val fromSubject = allSubjectsById[subjectId]?.colorSlotIndex
        if (fromSubject != null) return normalizeSubjectSlotIndex(fromSubject)
        if (liveTimerState.subjectId == subjectId) {
            return normalizeSubjectSlotIndex(liveTimerState.subjectColorSlot)
        }
        return 0
    }

    private fun subjectAccentArgb(slotIndex: Int, isDark: Boolean): Int =
        subjectColorForSlot(slotIndex, isDark = isDark).accent.toArgb()
}
