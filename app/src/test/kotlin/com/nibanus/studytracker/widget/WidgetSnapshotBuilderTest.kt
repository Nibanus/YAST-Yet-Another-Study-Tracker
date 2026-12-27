package com.nibanus.studytracker.widget

import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.timer.LiveTimerState
import java.util.Locale
import org.junit.Test

class WidgetSnapshotBuilderTest {

    private val todayKey = StudyDayKey(20261226)
    private val defaultPrefs = UserPreferences(dailyTotalGoalSec = 4 * 3600) // 4h daily goal

    private fun subject(
        id: String,
        name: String,
        slot: Int = 0,
        sortOrder: Int = 0,
        isArchived: Boolean = false,
        deletedAtMs: Long? = null,
    ): Subject = Subject(
        id = id,
        name = name,
        colorSlotIndex = slot,
        colorHex = "#6BA3FF",
        sortOrder = sortOrder,
        isArchived = isArchived,
        createdAtMs = 1_000L + sortOrder,
        updatedAtMs = 1_000L + sortOrder,
        deletedAtMs = deletedAtMs,
    )

    private fun rollup(
        subjectId: String,
        activeMs: Long,
        dayKey: StudyDayKey = todayKey,
    ): DailySubjectRollup = DailySubjectRollup(
        studyDayKey = dayKey,
        subjectId = subjectId,
        totalActiveMs = activeMs,
        totalPausedMs = 0L,
        sessionCount = 1,
        pauseCount = 0,
        segmentCount = 1,
        longestUninterruptedMs = activeMs,
        deepWorkMs25m = if (activeMs >= 25 * 60_000L) activeMs else 0L,
        deepWorkMs45m = if (activeMs >= 45 * 60_000L) activeMs else 0L,
        microUnder10Ms = if (activeMs < 10 * 60_000L) activeMs else 0L,
        firstStartUtcMs = 1_700_000_000_000L,
        lastEndUtcMs = 1_700_000_000_000L + activeMs,
        updatedAtMs = 1_700_000_000_000L + activeMs,
    )

    @Test
    fun idleState_withRollupsAndSubjects_computesTotalsAndGoalFraction() {
        val math = subject("s1", "Calculus", slot = 0, sortOrder = 0)
        val physics = subject("s2", "Physics", slot = 1, sortOrder = 1)
        val rollups = listOf(
            rollup("s1", 90 * 60_000L), // 1h 30m
            rollup("s2", 30 * 60_000L), // 30m -> total 2h / 4h = 50%
        )

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = listOf(math, physics),
            todayRollups = rollups,
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 50_000L,
        )
        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = listOf(math, physics),
            todayRollups = rollups,
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 50_000L,
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.IDLE)
        assertThat(pill.title).isEqualTo("Calculus")
        assertThat(pill.subtitle).isEqualTo("Today 2h")
        assertThat(pill.showStopButton).isFalse()
        assertThat(pill.canTogglePlayPause).isTrue()
        assertThat(pill.quickStartSubjectId).isEqualTo("s1")
        assertThat(pill.subjectDarkColorArgb).isEqualTo(subjectColorForSlot(0, isDark = true).accent.toArgb())
        assertThat(pill.subjectLightColorArgb).isEqualTo(subjectColorForSlot(0, isDark = false).accent.toArgb())

        assertThat(cmd.phase).isEqualTo(WidgetTimerPhase.IDLE)
        assertThat(cmd.todayTotalMs).isEqualTo(120 * 60_000L)
        assertThat(cmd.formattedTodayTotal).isEqualTo("2h")
        assertThat(cmd.dailyGoalFraction).isWithin(0.0001f).of(0.5f)
        assertThat(cmd.dailyGoalPercent).isEqualTo(50)
        assertThat(cmd.activeStatusLabel).isNull()
        assertThat(cmd.topSubjects).hasSize(2)
        assertThat(cmd.topSubjects[0].formattedTodayDuration).isEqualTo("1h 30m")
        assertThat(cmd.topSubjects[1].formattedTodayDuration).isEqualTo("30m")
    }

    @Test
    fun activeRunningState_addsLiveElapsedToTodayTotalAndActiveSubject() {
        val math = subject("s1", "Calculus", slot = 0, sortOrder = 0)
        val chem = subject("s2", "Organic Chemistry", slot = 2, sortOrder = 1)
        val live = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "sess-1",
            subjectId = "s2",
            subjectName = "Organic Chemistry",
            subjectColorSlot = 2,
            anchorElapsedMs = 100_000L,
            accumulatedActiveMs = 20 * 60_000L, // 20m prior accumulated
            studyDayKey = todayKey,
        )
        val nowElapsed = 100_000L + 15 * 60_000L // +15m live -> 35m total live

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = live,
            subjects = listOf(math, chem),
            todayRollups = listOf(rollup("s1", 60 * 60_000L)), // 1h committed on s1
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = nowElapsed,
        )
        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = live,
            subjects = listOf(math, chem),
            todayRollups = listOf(rollup("s1", 60 * 60_000L)),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = nowElapsed,
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.RUNNING)
        assertThat(pill.title).isEqualTo("Organic Chemistry")
        assertThat(pill.subtitle).isEqualTo("Running · 35m")
        assertThat(pill.showStopButton).isTrue()
        assertThat(pill.activeElapsedMs).isEqualTo(35 * 60_000L)
        assertThat(pill.todayTotalMs).isEqualTo(95 * 60_000L)
        assertThat(pill.subjectDarkColorArgb).isEqualTo(subjectColorForSlot(2, isDark = true).accent.toArgb())

        assertThat(cmd.phase).isEqualTo(WidgetTimerPhase.RUNNING)
        assertThat(cmd.activeStatusLabel).isEqualTo("Running")
        assertThat(cmd.todayTotalMs).isEqualTo(95 * 60_000L)
        assertThat(cmd.formattedTodayTotal).isEqualTo("1h 35m")
        assertThat(cmd.topSubjects[0].subjectId).isEqualTo("s2")
        assertThat(cmd.topSubjects[0].isRunning).isTrue()
        assertThat(cmd.topSubjects[0].isPaused).isFalse()
        assertThat(cmd.topSubjects[0].formattedTodayDuration).isEqualTo("35m")
    }

    @Test
    fun pausedState_usesFrozenAccumulatedDurationAndPausedIndicators() {
        val math = subject("s1", "Calculus", slot = 4, sortOrder = 0)
        val paused = LiveTimerState(
            status = TimerStatus.PAUSED,
            mode = TimerMode.POMODORO,
            sessionId = "sess-2",
            subjectId = "s1",
            subjectName = "Calculus",
            subjectColorSlot = 4,
            anchorElapsedMs = 10_000L,
            accumulatedActiveMs = 18 * 60_000L,
            pauseStartedElapsedMs = 50_000L,
            studyDayKey = todayKey,
        )

        // Even though nowElapsedMs advances by 10m during pause, active duration stays frozen at 18m
        val nowElapsed = 50_000L + 10 * 60_000L

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = paused,
            subjects = listOf(math),
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = nowElapsed,
        )
        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = paused,
            subjects = listOf(math),
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = nowElapsed,
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.PAUSED)
        assertThat(pill.subtitle).isEqualTo("Paused · 18m")
        assertThat(pill.showStopButton).isTrue()
        assertThat(pill.activeElapsedMs).isEqualTo(18 * 60_000L)

        assertThat(cmd.phase).isEqualTo(WidgetTimerPhase.PAUSED)
        assertThat(cmd.activeStatusLabel).isEqualTo("Paused · 18m")
        assertThat(cmd.topSubjects[0].isActiveSubject).isTrue()
        assertThat(cmd.topSubjects[0].isPaused).isTrue()
        assertThat(cmd.topSubjects[0].isRunning).isFalse()
        assertThat(cmd.topSubjects[0].todayDurationMs).isEqualTo(18 * 60_000L)
    }

    @Test
    fun pomodoroBreakState_doesNotInflateTodayStudyTotal() {
        val math = subject("s1", "Calculus", slot = 0, sortOrder = 0)
        val onBreak = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.POMODORO,
            sessionId = "break-1",
            subjectId = "s1",
            subjectName = "Calculus",
            subjectColorSlot = 0,
            anchorElapsedMs = 10_000L,
            isBreak = true,
            breakAccumulatedMs = 2 * 60_000L,
            targetDurationMs = 5 * 60_000L,
            studyDayKey = todayKey,
        )

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = onBreak,
            subjects = listOf(math),
            todayRollups = listOf(rollup("s1", 25 * 60_000L)),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 10_000L + 60_000L,
        )
        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = onBreak,
            subjects = listOf(math),
            todayRollups = listOf(rollup("s1", 25 * 60_000L)),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 10_000L + 60_000L,
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.BREAK_RUNNING)
        assertThat(pill.title).isEqualTo("Break · Calculus")
        assertThat(pill.subtitle).isEqualTo("Break · Running")
        assertThat(pill.todayTotalMs).isEqualTo(25 * 60_000L)
        assertThat(cmd.todayTotalMs).isEqualTo(25 * 60_000L)
        assertThat(cmd.activeStatusLabel).isEqualTo("Break")
    }

    @Test
    fun topFourSubjects_prioritizesActiveSubjectFirstThenSortOrderAndExcludesArchived() {
        val subjects = listOf(
            subject("s1", "First", slot = 0, sortOrder = 0),
            subject("s2", "Second", slot = 1, sortOrder = 1),
            subject("s3", "Archived", slot = 2, sortOrder = 2, isArchived = true),
            subject("s4", "Third", slot = 3, sortOrder = 3),
            subject("s5", "Fourth", slot = 4, sortOrder = 4),
            subject("s6", "Fifth Active", slot = 5, sortOrder = 5),
        )
        val activeFifth = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "sess-5",
            subjectId = "s6",
            subjectName = "Fifth Active",
            subjectColorSlot = 5,
            anchorElapsedMs = 1_000L,
            studyDayKey = todayKey,
        )

        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = activeFifth,
            subjects = subjects,
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 61_000L,
        )

        assertThat(cmd.topSubjects).hasSize(4)
        assertThat(cmd.topSubjects.map { it.subjectId }).containsExactly("s6", "s1", "s2", "s4").inOrder()
        assertThat(cmd.topSubjects[0].isRunning).isTrue()
        assertThat(cmd.topSubjects[0].darkColorArgb).isEqualTo(subjectColorForSlot(5, isDark = true).accent.toArgb())
        assertThat(cmd.topSubjects[0].lightColorArgb).isEqualTo(subjectColorForSlot(5, isDark = false).accent.toArgb())
    }

    @Test
    fun multiSubjectSegments_sumCleanlyToOneAndQuantizeBarSlotsWithinLimit() {
        val subjects = (0..5).map { idx ->
            subject("s$idx", "Subject $idx", slot = idx, sortOrder = idx)
        }
        val rollups = listOf(
            rollup("s0", 60 * 60_000L), // 60m
            rollup("s1", 30 * 60_000L), // 30m
            rollup("s2", 20 * 60_000L), // 20m
            rollup("s3", 10 * 60_000L), // 10m
            rollup("s4", 5 * 60_000L),  // 5m
            rollup("s5", 5 * 60_000L),  // 5m -> overflow bucket (10m total with s4)
        ) // total = 130m, goal = 240m (~54.2% -> 5 filled slots out of 10)

        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = subjects,
            todayRollups = rollups,
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 1_000L,
        )

        assertThat(cmd.segments).hasSize(WidgetSnapshotBuilder.MAX_PROGRESS_SEGMENTS)
        assertThat(cmd.segments.last().subjectId).isEqualTo(WidgetSnapshotBuilder.OVERFLOW_SEGMENT_SUBJECT_ID)
        val fractionSum = cmd.segments.sumOf { it.fraction.toDouble() }
        assertThat(fractionSum).isWithin(0.0001).of(1.0)
        assertThat(cmd.segments.first().fraction).isWithin(0.001f).of(60f / 130f)

        // Bar slots stay strictly at 10 (Glance Row safe) and respect dailyGoalFraction
        assertThat(cmd.barSlots).hasSize(WidgetSnapshotBuilder.PROGRESS_BAR_SLOT_COUNT)
        val filledCount = cmd.barSlots.count { it.isFilled }
        assertThat(filledCount).isEqualTo(5)
    }

    @Test
    fun pinnedDDayLabel_formatsBeforeOnAndAfterTargetDateAndHandlesDeleted() {
        val futureGoal = DDayGoal(
            id = "g1",
            title = "Finals",
            targetDayKey = todayKey.plusDays(42),
            startDayKey = todayKey.minusDays(10),
            isPinned = true,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 1_000L,
        )
        val dDayGoal = futureGoal.copy(targetDayKey = todayKey, title = "SAT Exam")
        val pastGoal = futureGoal.copy(targetDayKey = todayKey.minusDays(3), title = "Midterm")
        val deletedGoal = futureGoal.copy(deletedAtUtcMs = 2_000L)

        val cmdFuture = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = emptyList(),
            todayRollups = emptyList(),
            pinnedDDayGoal = futureGoal,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )
        assertThat(cmdFuture.pinnedDDayLabel).isEqualTo("D-42 · Finals")
        assertThat(cmdFuture.pinnedDDayCountdown).isEqualTo("D-42")

        assertThat(WidgetSnapshotBuilder.resolvePinnedDDayLabel(dDayGoal, todayKey))
            .isEqualTo("D-Day · SAT Exam")
        assertThat(WidgetSnapshotBuilder.resolvePinnedDDayLabel(pastGoal, todayKey))
            .isEqualTo("D+3 · Midterm")
        assertThat(WidgetSnapshotBuilder.resolvePinnedDDayLabel(deletedGoal, todayKey))
            .isNull()
        assertThat(WidgetSnapshotBuilder.resolvePinnedDDayLabel(null, todayKey))
            .isNull()
    }

    @Test
    fun emptyOrAllArchivedSubjects_degradesGracefullyWithoutCrashing() {
        val archivedOnly = listOf(
            subject("s1", "Old Subject", slot = 3, sortOrder = 0, isArchived = true),
        )

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = archivedOnly,
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )
        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = archivedOnly,
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.IDLE)
        assertThat(pill.title).isEqualTo(WidgetSnapshotBuilder.APP_FALLBACK_TITLE)
        assertThat(pill.subtitle).isEqualTo("Open to add subject")
        assertThat(pill.canTogglePlayPause).isFalse()
        assertThat(pill.showStopButton).isFalse()
        assertThat(pill.quickStartSubjectId).isNull()

        assertThat(cmd.isEmpty).isTrue()
        assertThat(cmd.topSubjects).isEmpty()
        assertThat(cmd.segments).isEmpty()
        assertThat(cmd.barSlots).isEmpty()
        assertThat(cmd.todayTotalMs).isEqualTo(0L)
        assertThat(cmd.formattedTodayTotal).isEqualTo("0m")
        assertThat(cmd.dailyGoalFraction).isEqualTo(0f)
    }

    @Test
    fun overtimeState_reportsOvertimePhaseAndPositiveOvertimeDelta() {
        val math = subject("s1", "Algorithms", slot = 9, sortOrder = 0)
        val overtime = LiveTimerState(
            status = TimerStatus.OVERTIME,
            mode = TimerMode.POMODORO,
            sessionId = "sess-over",
            subjectId = "s1",
            subjectName = "Algorithms",
            subjectColorSlot = 9,
            anchorElapsedMs = 1_000L,
            accumulatedActiveMs = 25 * 60_000L,
            targetDurationMs = 25 * 60_000L,
            isOvertime = true,
            studyDayKey = todayKey,
        )

        val pill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = overtime,
            subjects = listOf(math),
            todayRollups = emptyList(),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 1_000L + 4 * 60_000L, // +4m overtime
        )

        assertThat(pill.phase).isEqualTo(WidgetTimerPhase.OVERTIME)
        assertThat(pill.subtitle).isEqualTo("Overtime · +4m")
        assertThat(pill.statusBadge).isEqualTo("OVER")
        assertThat(pill.showStopButton).isTrue()
    }

    @Test
    fun noDailyGoal_fillsAllProgressBarSlotsProportionallyAcrossSubjects() {
        val math = subject("s1", "Calculus", slot = 0, sortOrder = 0)
        val bio = subject("s2", "Biology", slot = 1, sortOrder = 1)
        val noGoalPrefs = UserPreferences(dailyTotalGoalSec = 0)

        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = listOf(math, bio),
            todayRollups = listOf(
                rollup("s1", 70 * 60_000L),
                rollup("s2", 30 * 60_000L),
            ),
            pinnedDDayGoal = null,
            preferences = noGoalPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )

        assertThat(cmd.hasDailyGoal).isFalse()
        assertThat(cmd.dailyGoalFraction).isEqualTo(0f)
        assertThat(cmd.barSlots).hasSize(WidgetSnapshotBuilder.PROGRESS_BAR_SLOT_COUNT)
        assertThat(cmd.barSlots.count { it.isFilled }).isEqualTo(WidgetSnapshotBuilder.PROGRESS_BAR_SLOT_COUNT)
        assertThat(cmd.barSlots.count { it.subjectId == "s1" }).isEqualTo(7)
        assertThat(cmd.barSlots.count { it.subjectId == "s2" }).isEqualTo(3)
    }

    @Test
    fun activeSubjectWithPriorRollup_combinesCommittedAndLiveTimeCleanly() {
        val math = subject("s1", "Calculus", slot = 0, sortOrder = 0)
        val archived = subject("s_arch", "Archived Lit", slot = 6, sortOrder = 1, isArchived = true)
        val live = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "sess-comb",
            subjectId = "s1",
            subjectName = "Calculus",
            subjectColorSlot = 0,
            anchorElapsedMs = 10_000L,
            accumulatedActiveMs = 0L,
            studyDayKey = todayKey,
        )

        val cmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = live,
            subjects = listOf(math, archived),
            todayRollups = listOf(
                rollup("s1", 40 * 60_000L),
                rollup("s_arch", 20 * 60_000L),
            ),
            pinnedDDayGoal = null,
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 10_000L + 20 * 60_000L, // +20m live -> 60m on s1, 20m on s_arch
        )

        assertThat(cmd.todayTotalMs).isEqualTo(80 * 60_000L)
        assertThat(cmd.topSubjects).hasSize(1) // Archived excluded from quick-start grid
        assertThat(cmd.topSubjects[0].todayDurationMs).isEqualTo(60 * 60_000L)
        assertThat(cmd.topSubjects[0].formattedTodayDuration).isEqualTo("1h")
        // Archived subject with rollups today keeps its OKLCH slot color in progress segments
        val archivedSeg = cmd.segments.first { it.subjectId == "s_arch" }
        assertThat(archivedSeg.fraction).isWithin(0.0001f).of(0.25f)
        assertThat(archivedSeg.darkColorArgb).isEqualTo(subjectColorForSlot(6, isDark = true).accent.toArgb())
    }

    @Test
    fun heatmapStrip_builds28Day4x7GridWithIntensityLevelsRestDaysAndTodayMarker() {
        // Daily goal = 4h (240m):
        // level 0 = 0m, level 1 < 35% (<84m), level 2 = 35..69% (84..167m),
        // level 3 = 70..99% (168..239m), level 4 >= 100% (>=240m)
        val dayLevel1 = todayKey.minusDays(4)
        val dayLevel2 = todayKey.minusDays(3)
        val dayRest = todayKey.minusDays(2)
        val dayLevel3 = todayKey.minusDays(1)
        val dayLevel4 = todayKey

        val rollups = listOf(
            rollup("s1", 30 * 60_000L, dayKey = dayLevel1),   // 12.5% -> level 1
            rollup("s1", 100 * 60_000L, dayKey = dayLevel2),  // 41.7% -> level 2
            rollup("s1", 180 * 60_000L, dayKey = dayLevel3),  // 75.0% -> level 3
            rollup("s1", 250 * 60_000L, dayKey = dayLevel4),  // 104.2% -> level 4
        )

        val state = WidgetSnapshotBuilder.buildHeatmapStripState(
            liveTimerState = LiveTimerState.IDLE,
            rollups = rollups,
            restDayKeys = setOf(dayRest),
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )

        assertThat(state.weeks).hasSize(4)
        state.weeks.forEach { row ->
            assertThat(row).hasSize(7)
        }
        assertThat(state.recentSevenDays).isEqualTo(state.weeks.last())

        val allCells = state.weeks.flatten()
        assertThat(allCells).hasSize(28)
        assertThat(allCells.first().dayKey).isEqualTo(todayKey.minusDays(27))
        assertThat(allCells.last().dayKey).isEqualTo(todayKey)

        // Only the final cell (todayKey) carries isToday = true
        assertThat(allCells.count { it.isToday }).isEqualTo(1)
        assertThat(allCells.last().isToday).isTrue()

        val byDay = allCells.associateBy { it.dayKey }
        assertThat(byDay.getValue(todayKey.minusDays(10)).intensityLevel).isEqualTo(0)
        assertThat(byDay.getValue(dayLevel1).intensityLevel).isEqualTo(1)
        assertThat(byDay.getValue(dayLevel2).intensityLevel).isEqualTo(2)
        assertThat(byDay.getValue(dayLevel3).intensityLevel).isEqualTo(3)
        assertThat(byDay.getValue(dayLevel4).intensityLevel).isEqualTo(4)

        assertThat(byDay.getValue(dayRest).isRestDay).isTrue()
        assertThat(byDay.getValue(dayRest).intensityLevel).isEqualTo(0)
        assertThat(byDay.getValue(dayLevel1).isRestDay).isFalse()
        assertThat(state.hasAnyActivity).isTrue()
    }

    @Test
    fun heatmapStrip_formatsWeeklyConsistencyForgivingStreakAndTodayTotalIncludingLiveSession() {
        // 2026-12-26 is Saturday (current ISO week: Mon Dec 21 .. Sat Dec 26).
        // Study 5 days this week (Mon, Tue, Thu, Fri, Sat; Wed missed -> 1 grace day used)
        // + 6 days prior week (Mon Dec 14..Fri Dec 18, Sun Dec 20; Sat Dec 19 logged Rest Day)
        // + 1 day Sun Dec 13 -> 12-day forgiving streak!
        val activeHistoryDays = listOf(
            todayKey.minusDays(13), // Sun Dec 13
            todayKey.minusDays(12), // Mon Dec 14
            todayKey.minusDays(11), // Tue Dec 15
            todayKey.minusDays(10), // Wed Dec 16
            todayKey.minusDays(9),  // Thu Dec 17
            todayKey.minusDays(8),  // Fri Dec 18
            todayKey.minusDays(6),  // Sun Dec 20 (Sat Dec 19 is Rest Day)
            todayKey.minusDays(5),  // Mon Dec 21
            todayKey.minusDays(4),  // Tue Dec 22 (Wed Dec 23 missed -> bridged by 1 grace day)
            todayKey.minusDays(2),  // Thu Dec 24
            todayKey.minusDays(1),  // Fri Dec 25
        )
        val rollups = activeHistoryDays.map { day ->
            rollup("s1", 60 * 60_000L, dayKey = day)
        } + rollup("s1", 60 * 60_000L, dayKey = todayKey) // 1h committed today

        // +45m live running session today -> 1h 45m total today!
        val liveRunning = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.FLOWMODORO,
            sessionId = "live-today",
            subjectId = "s1",
            subjectName = "Calculus",
            subjectColorSlot = 0,
            anchorElapsedMs = 10_000L,
            accumulatedActiveMs = 0L,
            studyDayKey = todayKey,
        )

        val prefs = defaultPrefs.copy(
            forgivingGraceDaysPerWeek = 1,
            weeklyTargetDays = 6,
        )

        val state = WidgetSnapshotBuilder.buildHeatmapStripState(
            liveTimerState = liveRunning,
            rollups = rollups,
            restDayKeys = setOf(todayKey.minusDays(7)), // Sat Dec 19 Rest Day
            preferences = prefs,
            todayKey = todayKey,
            nowElapsedMs = 10_000L + 45 * 60_000L,
        )

        assertThat(state.weeklyActiveDays).isEqualTo(5)
        assertThat(state.weeklyTargetDays).isEqualTo(6)
        assertThat(state.weeklyConsistencyPercent).isEqualTo(83)
        assertThat(state.weeklyConsistencyLabel).isEqualTo("5/6 · 83%")
        assertThat(state.forgivingStreakDays).isEqualTo(12)
        assertThat(state.forgivingStreakLabel).isEqualTo("12d")
        assertThat(state.graceDaysUsedThisWeek).isEqualTo(1)
        assertThat(state.todayTotalMs).isEqualTo(105 * 60_000L)
        assertThat(state.formattedTodayTotal).isEqualTo("1h 45m")
    }

    @Test
    fun heatmapStrip_emptyHistoryDegradesGracefully() {
        val state = WidgetSnapshotBuilder.buildHeatmapStripState(
            liveTimerState = LiveTimerState.IDLE,
            rollups = emptyList(),
            restDayKeys = emptySet(),
            preferences = defaultPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )

        assertThat(state.weeks).hasSize(4)
        assertThat(state.recentSevenDays).hasSize(7)
        assertThat(state.weeks.flatten().all { it.intensityLevel == 0 && !it.isRestDay }).isTrue()
        assertThat(state.weeks.flatten().last().isToday).isTrue()
        assertThat(state.weeklyConsistencyLabel).isEqualTo("0/6 · 0%")
        assertThat(state.forgivingStreakLabel).isEqualTo("0d")
        assertThat(state.formattedTodayTotal).isEqualTo("0m")
        assertThat(state.todayTotalMs).isEqualTo(0L)
        assertThat(state.hasAnyActivity).isFalse()
    }

    @Test
    fun heatmapStrip_noDailyGoalUsesAdaptiveQuartileIntensities() {
        val noGoalPrefs = defaultPrefs.copy(dailyTotalGoalSec = 0)
        val rollups = listOf(
            rollup("s1", 15 * 60_000L, dayKey = todayKey.minusDays(3)),
            rollup("s1", 45 * 60_000L, dayKey = todayKey.minusDays(2)),
            rollup("s1", 90 * 60_000L, dayKey = todayKey.minusDays(1)),
            rollup("s1", 180 * 60_000L, dayKey = todayKey),
        )

        val state = WidgetSnapshotBuilder.buildHeatmapStripState(
            liveTimerState = LiveTimerState.IDLE,
            rollups = rollups,
            restDayKeys = emptySet(),
            preferences = noGoalPrefs,
            todayKey = todayKey,
            nowElapsedMs = 0L,
        )

        val byDay = state.weeks.flatten().associateBy { it.dayKey }
        assertThat(byDay.getValue(todayKey.minusDays(3)).intensityLevel).isEqualTo(1)
        assertThat(byDay.getValue(todayKey.minusDays(2)).intensityLevel).isEqualTo(2)
        assertThat(byDay.getValue(todayKey.minusDays(1)).intensityLevel).isEqualTo(3)
        assertThat(byDay.getValue(todayKey).intensityLevel).isEqualTo(4)
    }

    // -------------------------------------------------------------------------
    // Wave 7B: Monthly Study Calendar, 3-Column Totals Pill & Habit Check-Off
    // -------------------------------------------------------------------------

    private fun habit(
        id: String,
        title: String,
        slot: Int = 0,
        sortOrder: Int = 0,
        targetDaysPerWeek: Int = 5,
        dailyTargetCount: Int = 1,
        isArchived: Boolean = false,
        deletedAtUtcMs: Long? = null,
    ): Habit = Habit(
        id = id,
        title = title,
        colorSlotIndex = slot,
        targetDaysPerWeek = targetDaysPerWeek,
        dailyTargetCount = dailyTargetCount,
        isArchived = isArchived,
        sortOrder = sortOrder,
        createdAtUtcMs = 1_000L + sortOrder,
        updatedAtUtcMs = 1_000L + sortOrder,
        deletedAtUtcMs = deletedAtUtcMs,
    )

    private fun habitLog(
        habitId: String,
        dayKey: StudyDayKey,
        count: Int = 1,
    ): HabitLog = HabitLog(
        habitId = habitId,
        studyDayKey = dayKey,
        completedCount = count,
        updatedAtUtcMs = 2_000L,
    )

    @Test
    fun monthlyCalendar_shiftYearMonthStepsCleanlyAcrossDecAndJanBoundaries() {
        assertThat(WidgetSnapshotBuilder.shiftYearMonth(2026, 12, +1)).isEqualTo(2027 to 1)
        assertThat(WidgetSnapshotBuilder.shiftYearMonth(2026, 1, -1)).isEqualTo(2025 to 12)
        assertThat(WidgetSnapshotBuilder.shiftYearMonth(2026, 12, -1)).isEqualTo(2026 to 11)
        assertThat(WidgetSnapshotBuilder.shiftYearMonth(2026, 6, +12)).isEqualTo(2027 to 6)
    }

    @Test
    fun monthlyCalendar_computesHeatLevelsTodayFlagHhMmLabelsAndLiveSessionContribution() {
        // Daily goal = 4h (240m):
        // level 1 < 84m, level 2 = 84..167m, level 3 = 168..239m, level 4 >= 240m
        val day10 = StudyDayKey(20261210)
        val day11 = StudyDayKey(20261211)
        val day12 = StudyDayKey(20261212)
        val day13 = StudyDayKey(20261213)
        val day14 = StudyDayKey(20261214)

        val dailyTotals = mapOf(
            day10 to 30_000L,           // 30s -> "00:01", level 1
            day11 to 22 * 60_000L,      // 22m -> "00:22", level 1
            day12 to 101 * 60_000L,     // 1h 41m -> "01:41", level 2
            day13 to 180 * 60_000L,     // 3h 00m -> "03:00", level 3
            day14 to 250 * 60_000L,     // 4h 10m -> "04:10", level 4
            todayKey to 53 * 60_000L,   // 53m committed today
        )

        // +60m live running session today -> 1h 53m ("01:53", level 2)
        val liveRunning = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "cal-live",
            subjectId = "s1",
            subjectName = "Calculus",
            anchorElapsedMs = 10_000L,
            accumulatedActiveMs = 0L,
            studyDayKey = todayKey,
        )

        val state = WidgetSnapshotBuilder.buildMonthlyCalendarState(
            displayYear = 2026,
            displayMonth = 12,
            todayKey = todayKey,
            dailyTotalsMs = dailyTotals,
            liveTimerState = liveRunning,
            preferences = defaultPrefs,
            nowElapsedMs = 10_000L + 60 * 60_000L,
            locale = Locale.US,
        )

        assertThat(state.headerLabel).isEqualTo("2026.12")
        assertThat(state.isViewingCurrentMonth).isTrue()
        assertThat(state.weekdayLabels).containsExactly("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").inOrder()
        assertThat(state.grid.weeks.size).isIn(5..6)
        state.grid.weeks.forEach { row -> assertThat(row).hasSize(7) }

        val byDay = state.grid.weeks.flatten().associateBy { it.dayKey }
        assertThat(byDay.values.count { it.isToday }).isEqualTo(1)
        assertThat(byDay.getValue(todayKey).isToday).isTrue()
        assertThat(byDay.getValue(todayKey).formattedHhMm).isEqualTo("01:53")
        assertThat(byDay.getValue(todayKey).intensityLevel).isEqualTo(2)

        assertThat(byDay.getValue(day10).formattedHhMm).isEqualTo("00:01")
        assertThat(byDay.getValue(day10).intensityLevel).isEqualTo(1)
        assertThat(byDay.getValue(day11).formattedHhMm).isEqualTo("00:22")
        assertThat(byDay.getValue(day11).intensityLevel).isEqualTo(1)
        assertThat(byDay.getValue(day12).formattedHhMm).isEqualTo("01:41")
        assertThat(byDay.getValue(day12).intensityLevel).isEqualTo(2)
        assertThat(byDay.getValue(day13).formattedHhMm).isEqualTo("03:00")
        assertThat(byDay.getValue(day13).intensityLevel).isEqualTo(3)
        assertThat(byDay.getValue(day14).formattedHhMm).isEqualTo("04:10")
        assertThat(byDay.getValue(day14).intensityLevel).isEqualTo(4)

        // Unstudied day has null formattedHhMm and level 0
        val emptyDay = StudyDayKey(20261205)
        assertThat(byDay.getValue(emptyDay).formattedHhMm).isNull()
        assertThat(byDay.getValue(emptyDay).intensityLevel).isEqualTo(0)

        // Browsing a different month (2027.01) marks isViewingCurrentMonth = false
        val nextMonthState = WidgetSnapshotBuilder.buildMonthlyCalendarState(
            displayYear = 2027,
            displayMonth = 1,
            todayKey = todayKey,
            dailyTotalsMs = emptyMap(),
            liveTimerState = LiveTimerState.IDLE,
            preferences = defaultPrefs,
            nowElapsedMs = 0L,
            locale = Locale.US,
        )
        assertThat(nextMonthState.headerLabel).isEqualTo("2027.01")
        assertThat(nextMonthState.isViewingCurrentMonth).isFalse()
        assertThat(nextMonthState.grid.weeks.flatten().none { it.isToday }).isTrue()
    }

    @Test
    fun studyTotalsPill_formatsTodayWeekMonthHhMmSsAndIncludesLiveActiveTime() {
        // 2026-12-26 is Saturday; ISO week is Mon Dec 21 .. Sun Dec 27; month is Dec 1 .. Dec 31.
        val earlierInMonth = StudyDayKey(20261205) // in month, outside ISO week
        val earlierInWeek = StudyDayKey(20261222)  // Tuesday, in ISO week and month
        val dailyTotals = mapOf(
            earlierInMonth to (3 * 3600_000L + 10 * 60_000L), // 03:10:00
            earlierInWeek to (2 * 3600_000L + 15 * 60_000L + 5_000L), // 02:15:05
            todayKey to (45 * 60_000L + 30_000L), // 00:45:30 committed today
        )

        // +1h 05m 12s live active session today
        val liveRunning = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "pill-live",
            subjectId = "s1",
            subjectName = "Calculus",
            anchorElapsedMs = 5_000L,
            accumulatedActiveMs = 60 * 60_000L, // 1h prior accumulated
            studyDayKey = todayKey,
        )
        val nowElapsed = 5_000L + (5 * 60_000L + 12_000L) // +5m 12s live -> 1h 05m 12s live total

        val state = WidgetSnapshotBuilder.buildStudyTotalsPillState(
            todayKey = todayKey,
            dailyTotalsMs = dailyTotals,
            liveTimerState = liveRunning,
            nowElapsedMs = nowElapsed,
        )

        // Today: 00:45:30 + 01:05:12 = 01:50:42
        // Week:  01:50:42 + 02:15:05 = 04:05:47
        // Month: 04:05:47 + 03:10:00 = 07:15:47
        assertThat(state.isTimerActive).isTrue()
        assertThat(state.formattedToday).isEqualTo("01:50:42")
        assertThat(state.formattedWeek).isEqualTo("04:05:47")
        assertThat(state.formattedMonth).isEqualTo("07:15:47")
    }

    @Test
    fun studyTotalsPill_handlesCrossMonthIsoWeekWithoutInflatingMonthTotal() {
        // 2026-12-02 is Wednesday; ISO week starts Mon 2026-11-30!
        val dec2 = StudyDayKey(20261202)
        val nov30 = StudyDayKey(20261130) // In ISO week, NOT in December!

        val dailyTotals = mapOf(
            nov30 to 2 * 3600_000L, // 02:00:00 in Nov (week only)
            dec2 to 1 * 3600_000L,  // 01:00:00 in Dec (today + week + month)
        )

        val state = WidgetSnapshotBuilder.buildStudyTotalsPillState(
            todayKey = dec2,
            dailyTotalsMs = dailyTotals,
            liveTimerState = LiveTimerState.IDLE,
            nowElapsedMs = 0L,
        )

        assertThat(state.isTimerActive).isFalse()
        assertThat(state.formattedToday).isEqualTo("01:00:00")
        assertThat(state.formattedWeek).isEqualTo("03:00:00")
        assertThat(state.formattedMonth).isEqualTo("01:00:00")
    }

    @Test
    fun habitTracker_capsAtTopFourComputesDoneCountMultiCountLabelsAndExcludesArchived() {
        val h1 = habit("h1", "Read 30m", slot = 0, sortOrder = 0, targetDaysPerWeek = 5, dailyTargetCount = 1)
        val h2 = habit("h2", "Drink Water", slot = 2, sortOrder = 1, targetDaysPerWeek = 7, dailyTargetCount = 8)
        val h3 = habit("h3", "Archived Habit", slot = 3, sortOrder = 2, isArchived = true)
        val h4 = habit("h4", "Anki Deck", slot = 4, sortOrder = 3, targetDaysPerWeek = 6, dailyTargetCount = 1)
        val h5 = habit("h5", "Walk Outside", slot = 5, sortOrder = 4, targetDaysPerWeek = 4, dailyTargetCount = 1)
        val h6 = habit("h6", "Fifth Active", slot = 6, sortOrder = 5, targetDaysPerWeek = 5, dailyTargetCount = 1)

        val mon = StudyDayKey(20261221)
        val tue = StudyDayKey(20261222)
        val wed = StudyDayKey(20261223)
        val thu = StudyDayKey(20261224)

        val logs = listOf(
            // h1 (boolean): done Mon, Tue, Wed, today (4/5 weekly, completed today)
            habitLog("h1", mon, 1),
            habitLog("h1", tue, 1),
            habitLog("h1", wed, 1),
            habitLog("h1", todayKey, 1),
            // h2 (multi-count target 8): 2/8 today (not yet completed), completed 8/8 on Mon & Tue (2/7 weekly)
            habitLog("h2", mon, 8),
            habitLog("h2", tue, 8),
            habitLog("h2", todayKey, 2),
            // h4 (boolean): completed today (1/6 weekly)
            habitLog("h4", todayKey, 1),
            // h5 (boolean): not done today, done Thu (1/4 weekly)
            habitLog("h5", thu, 1),
            // h6 (boolean, 5th active habit): completed today -> counts toward header "3 / 5"!
            habitLog("h6", todayKey, 1),
        )

        val state = WidgetSnapshotBuilder.buildHabitTrackerState(
            habits = listOf(h1, h2, h3, h4, h5, h6),
            weekLogs = logs,
            todayKey = todayKey,
        )

        assertThat(state.isEmpty).isFalse()
        assertThat(state.totalActiveHabits).isEqualTo(5)
        assertThat(state.completedTodayCount).isEqualTo(3)
        assertThat(state.headerProgressLabel).isEqualTo("3 / 5")
        assertThat(state.items).hasSize(4)
        assertThat(state.items.map { it.habitId }).containsExactly("h1", "h2", "h4", "h5").inOrder()

        // Boolean habit h1: todayCountLabel is null, completed today, weekly "4/5"
        val item1 = state.items[0]
        assertThat(item1.isMultiCount).isFalse()
        assertThat(item1.isCompletedToday).isTrue()
        assertThat(item1.todayCountLabel).isNull()
        assertThat(item1.weeklyRatioLabel).isEqualTo("4/5")
        assertThat(item1.darkColorArgb).isEqualTo(subjectColorForSlot(0, isDark = true).accent.toArgb())

        // Multi-count habit h2: todayCountLabel is "2/8", not completed yet, weekly "2/7"
        val item2 = state.items[1]
        assertThat(item2.isMultiCount).isTrue()
        assertThat(item2.isCompletedToday).isFalse()
        assertThat(item2.todayCountLabel).isEqualTo("2/8")
        assertThat(item2.weeklyRatioLabel).isEqualTo("2/7")
    }

    @Test
    fun habitTracker_emptyOrAllArchivedHabitsDegradeGracefully() {
        val archived = listOf(
            habit("h1", "Old Habit", isArchived = true),
            habit("h2", "Deleted Habit", deletedAtUtcMs = 9_999L),
        )

        val state = WidgetSnapshotBuilder.buildHabitTrackerState(
            habits = archived,
            weekLogs = emptyList(),
            todayKey = todayKey,
        )

        assertThat(state.isEmpty).isTrue()
        assertThat(state.totalActiveHabits).isEqualTo(0)
        assertThat(state.completedTodayCount).isEqualTo(0)
        assertThat(state.headerProgressLabel).isEqualTo("0 / 0")
        assertThat(state.items).isEmpty()
    }
}
