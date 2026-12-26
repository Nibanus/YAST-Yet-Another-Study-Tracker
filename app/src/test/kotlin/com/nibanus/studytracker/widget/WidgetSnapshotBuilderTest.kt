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
import com.nibanus.studytracker.core.timer.LiveTimerState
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
}
