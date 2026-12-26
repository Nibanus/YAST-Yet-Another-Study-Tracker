package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.feature.planner.DDayGoalsSheet
import com.nibanus.studytracker.feature.planner.NoOpTodayPlannerActions
import com.nibanus.studytracker.feature.planner.OemBatteryReliabilitySheet
import com.nibanus.studytracker.feature.planner.PinnedDDayPill
import com.nibanus.studytracker.feature.planner.QuickStartScopeSheet
import com.nibanus.studytracker.feature.planner.RestDayStatusPill
import com.nibanus.studytracker.feature.planner.SubjectEditorSheet
import com.nibanus.studytracker.feature.planner.SubjectManagerSheet
import com.nibanus.studytracker.feature.planner.TagManagerSheet
import com.nibanus.studytracker.feature.planner.TodayPlannerActions
import com.nibanus.studytracker.feature.planner.TodayTodosHeader
import com.nibanus.studytracker.feature.planner.TodoChecklistRow
import com.nibanus.studytracker.feature.planner.TodoEditorSheet
import com.nibanus.studytracker.feature.planner.YesterdayUnfinishedTray
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TODAY_HEADER_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private val PHASE1_MODES: List<TimerMode> = listOf(
    TimerMode.STOPWATCH,
    TimerMode.POMODORO,
    TimerMode.COUNTDOWN,
)

/**
 * Primary Today / Timer Home screen (03-design-system-ux.md §4.1 & 05-ui-ux-craft-upgrade.md §3).
 *
 * Craft & performance invariants:
 * - Zero-recomposition 1Hz ticking: observes only discrete [TodayUiState] & [LiveTimerState];
 *   all 1Hz chronometer loops, live goal ring progress, and live multi-segment progress bar stay
 *   strictly isolated inside leaf composables.
 * - Inset G2 continuous squircle grouping (`shapes.card`, `0.5.dp` hairline border, zero blur)
 *   for Subjects and Today's Tasks + editorial [GeometricEmptyState] motifs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    uiState: TodayUiState,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    bottomContentPadding: Dp,
    onSelectMode: (TimerMode) -> Unit,
    onSubjectPlayPause: (subjectId: String) -> Unit,
    onBeforeFirstTimerStart: () -> Unit,
    onAddSubject: (name: String, colorSlotIndex: Int, dailyGoalMinutes: Int) -> Unit,
    onDayResetMinutesChange: (Int) -> Unit,
    onPomodoroFocusMinChange: (Int) -> Unit,
    onPomodoroBreakMinChange: (Int) -> Unit,
    onPomodoroAutoOvertimeChange: (Boolean) -> Unit,
    onCountdownDefaultMinChange: (Int) -> Unit,
    onOledDimTimeoutOptionChange: (Int?) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onDailyTotalGoalSecChange: (Int) -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val plannerActions: TodayPlannerActions = if (LocalInspectionMode.current) {
        NoOpTodayPlannerActions
    } else {
        hiltViewModel<TodayViewModel>()
    }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateSubjectSheet by rememberSaveable { mutableStateOf(false) }
    var editingSubjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var quickScopeSubjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSubjectManagerSheet by rememberSaveable { mutableStateOf(false) }
    var showTagManagerSheet by rememberSaveable { mutableStateOf(false) }
    var showTodoEditorSheet by rememberSaveable { mutableStateOf(false) }
    var editingTodoId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDDayGoalsSheet by rememberSaveable { mutableStateOf(false) }
    var openDDayDirectlyToNew by rememberSaveable { mutableStateOf(false) }
    var showTimerSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showBatteryReliabilitySheet by rememberSaveable { mutableStateOf(false) }

    var isTodosExpanded by rememberSaveable { mutableStateOf(true) }

    val formattedDate = remember(uiState.todayKey) {
        uiState.todayKey.toLocalDate().format(TODAY_HEADER_DATE_FORMAT)
    }

    val activeSubjects = remember(uiState.subjectProgressList) {
        uiState.subjectProgressList.map { it.subject }
    }
    val allSubjectsById = remember(uiState.subjectProgressList, uiState.archivedSubjects) {
        buildMap {
            uiState.subjectProgressList.forEach { put(it.subject.id, it.subject) }
            uiState.archivedSubjects.forEach { put(it.id, it) }
        }
    }
    val subTopicsById = remember(uiState.subTopicsBySubject) {
        uiState.subTopicsBySubject.values.flatten().associateBy { it.id }
    }

    val completedTodoCount = remember(uiState.todayTodos) {
        uiState.todayTodos.count { it.isCompleted }
    }

    val hasActiveStatusStrip = uiState.pinnedDDayGoal != null ||
        uiState.isRestDay ||
        uiState.preferences.dayResetMinutes > 0

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.ground),
        contentPadding = PaddingValues(
            start = spacing.screenHorizontal,
            end = spacing.screenHorizontal,
            top = 12.dp,
            bottom = bottomContentPadding,
        ),
    ) {
        // 1. Header: Logical Date + tucked D-Day action (when none pinned) + Overflow + Settings
        item(key = "today_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formattedDate,
                        style = typography.headline,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.pinnedDDayGoal == null) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .tactilePressScale(pressedScale = 0.92f)
                                    .semantics { contentDescription = "Add D-Day goal" }
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        openDDayDirectlyToNew = true
                                        showDDayGoalsSheet = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .tactilePressScale(pressedScale = 0.92f)
                                    .semantics { contentDescription = "More Today actions" }
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        showOverflowMenu = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = if (palette.isDark) palette.elevated else palette.raised,
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Manage Subjects & Order",
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        haptic.subtleTap()
                                        showSubjectManagerSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Manage Tags",
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Label,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        haptic.subtleTap()
                                        showTagManagerSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "D-Day Goals",
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Flag,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        haptic.subtleTap()
                                        openDDayDirectlyToNew = false
                                        showDDayGoalsSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (uiState.isRestDay) {
                                                "Clear Rest Day"
                                            } else {
                                                "Mark Today as Rest Day"
                                            },
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Bedtime,
                                            contentDescription = null,
                                            tint = if (uiState.isRestDay) palette.positive else palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        haptic.subtleTap()
                                        plannerActions.toggleTodayRestDay()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Background Timer Reliability",
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.BatteryChargingFull,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        haptic.subtleTap()
                                        showBatteryReliabilitySheet = true
                                    },
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .tactilePressScale(pressedScale = 0.92f)
                                .semantics { contentDescription = "Timer settings" }
                                .clickable(role = Role.Button) {
                                    haptic.subtleTap()
                                    showTimerSettingsSheet = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                // Contextual status strip blooms ONLY when a pinned D-Day, Rest Day, or custom Day-Reset is active.
                if (hasActiveStatusStrip) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val pinnedGoal = uiState.pinnedDDayGoal
                        if (pinnedGoal != null) {
                            PinnedDDayPill(
                                goal = pinnedGoal,
                                todayKey = uiState.todayKey,
                                onClick = {
                                    haptic.subtleTap()
                                    openDDayDirectlyToNew = false
                                    showDDayGoalsSheet = true
                                },
                            )
                        }

                        if (uiState.isRestDay) {
                            RestDayStatusPill(
                                onClick = {
                                    haptic.subtleTap()
                                    plannerActions.toggleTodayRestDay()
                                },
                            )
                        }

                        if (uiState.preferences.dayResetMinutes > 0) {
                            val resetClockText = formatDayResetTime(uiState.preferences.dayResetMinutes)
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 34.dp)
                                    .clip(shapes.pill)
                                    .background(palette.elevated)
                                    .border(0.5.dp, palette.hairline, shapes.pill)
                                    .semantics {
                                        contentDescription = "Study day resets at $resetClockText. Tap to configure."
                                    }
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Configure day reset hour",
                                    ) {
                                        haptic.subtleTap()
                                        showTimerSettingsSheet = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Resets $resetClockText",
                                    style = typography.caption,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Hero Today Total (Rolling Odometer Digits w/ dimmed :SS + Compact 48dp ConicalActivityRing + Live Multi-Segment Bar)
        item(key = "today_hero") {
            TodayHeroSection(
                todayCommittedTotalMs = uiState.todayCommittedTotalMs,
                todayKey = uiState.todayKey,
                dailyGoalSec = uiState.preferences.dailyTotalGoalSec,
                subjects = uiState.subjectProgressList,
                liveTimerState = liveTimerState,
                clock = clock,
            )
            Spacer(modifier = Modifier.height(20.dp))
        }

        // 3. Mode Selector (Stopwatch | Pomodoro | Countdown) + compact inline parameter strip
        item(key = "today_mode_selector") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SegmentedPillBar(
                    options = PHASE1_MODES,
                    selectedOption = uiState.selectedMode,
                    onOptionSelected = onSelectMode,
                    labelProvider = { mode ->
                        when (mode) {
                            TimerMode.STOPWATCH -> "Stopwatch"
                            TimerMode.POMODORO -> "Pomodoro"
                            TimerMode.COUNTDOWN -> "Countdown"
                            TimerMode.FLOWMODORO -> "Flowmodoro"
                        }
                    },
                )

                AnimatedVisibility(
                    visible = uiState.selectedMode != TimerMode.STOPWATCH,
                    enter = if (reducedMotion) fadeIn(tween(140)) else expandVertically() + fadeIn(),
                    exit = if (reducedMotion) fadeOut(tween(120)) else shrinkVertically() + fadeOut(),
                ) {
                    ModeParameterStrip(
                        mode = uiState.selectedMode,
                        preferences = uiState.preferences,
                        onOpenSettings = {
                            haptic.subtleTap()
                            showTimerSettingsSheet = true
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // 4. Subjects Section Header (no eyebrow above!) + Manage shortcut
        item(key = "subjects_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Subjects",
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${uiState.subjectProgressList.size}",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                        maxLines = 1,
                    )
                }

                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(shapes.chip)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Manage subjects and order",
                        ) {
                            haptic.subtleTap()
                            showSubjectManagerSheet = true
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Manage",
                        style = typography.label,
                        color = palette.accent,
                        maxLines = 1,
                    )
                }
            }
        }

        // 5. Inset G2 Squircle Grouped Subject Rows (0.5dp hairline border, zero blur) or Editorial Empty State
        if (uiState.isLoaded && uiState.subjectProgressList.isEmpty()) {
            item(key = "subjects_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, shapes.card),
                ) {
                    GeometricEmptyState(
                        headline = "No subjects yet",
                        supportingText = "Create your first subject to start tracking focused study sessions.",
                        motif = EmptyStateMotif.SUBJECT_STACK,
                        actionLabel = "Add Subject",
                        onActionClick = { showCreateSubjectSheet = true },
                    )
                }
            }
        } else if (uiState.subjectProgressList.isNotEmpty()) {
            item(key = "subjects_grouped_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, shapes.card)
                        .padding(vertical = 4.dp),
                ) {
                    uiState.subjectProgressList.forEachIndexed { index, item ->
                        key(item.subject.id) {
                            val isActiveSubject = liveTimerState.isActive &&
                                !liveTimerState.isBreak &&
                                liveTimerState.subjectId == item.subject.id
                            val isRunningThisSubject = isActiveSubject && liveTimerState.isRunning
                            val activeSubTopicName = if (isActiveSubject) {
                                liveTimerState.subTopicId?.let { subTopicsById[it]?.name }
                            } else {
                                null
                            }

                            SubjectTimerRow(
                                item = item,
                                todayKey = uiState.todayKey,
                                isActiveSubject = isActiveSubject,
                                isRunningThisSubject = isRunningThisSubject,
                                activeSubTopicName = activeSubTopicName,
                                liveTimerState = liveTimerState,
                                clock = clock,
                                onRowInspect = {
                                    haptic.subtleTap()
                                    quickScopeSubjectId = item.subject.id
                                },
                                onPlayPauseClick = {
                                    when {
                                        isRunningThisSubject -> haptic.timerPause()
                                        isActiveSubject -> {
                                            onBeforeFirstTimerStart()
                                            haptic.timerStart()
                                        }
                                        liveTimerState.isActive && !liveTimerState.isBreak -> {
                                            onBeforeFirstTimerStart()
                                            haptic.subjectSwitch()
                                        }
                                        else -> {
                                            onBeforeFirstTimerStart()
                                            haptic.timerStart()
                                        }
                                    }
                                    onSubjectPlayPause(item.subject.id)
                                },
                            )

                            if (index < uiState.subjectProgressList.lastIndex) {
                                HairlineDivider(startIndent = 34.dp)
                            }
                        }
                    }
                }
            }

            // 6. + Add Subject action button
            item(key = "add_subject_button") {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(shapes.control)
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, shapes.control)
                        .tactilePressScale(pressedScale = 0.98f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            showCreateSubjectSheet = true
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Add Subject",
                        style = typography.label,
                        color = palette.inkPrimary,
                    )
                }
            }
        }

        // 7. Explicit "Yesterday's Unfinished" Rollover Tray (never silently duplicates!)
        if (uiState.yesterdayUnfinishedTodos.isNotEmpty()) {
            item(key = "yesterday_unfinished_tray") {
                Spacer(modifier = Modifier.height(22.dp))
                YesterdayUnfinishedTray(
                    todos = uiState.yesterdayUnfinishedTodos,
                    subjectsById = allSubjectsById,
                    subTopicsById = subTopicsById,
                    onMoveAllToToday = { plannerActions.moveYesterdayTodosToToday(null) },
                    onDismissAll = { plannerActions.dismissYesterdayTodos(null) },
                    onMoveSingleToToday = { id -> plannerActions.moveYesterdayTodosToToday(listOf(id)) },
                    onDismissSingle = { id -> plannerActions.dismissYesterdayTodos(listOf(id)) },
                )
            }
        }

        // 8. Collapsible Subject-Linked Todos Checklist on Today
        item(key = "today_todos_header") {
            Spacer(modifier = Modifier.height(22.dp))
            TodayTodosHeader(
                totalCount = uiState.todayTodos.size,
                completedCount = completedTodoCount,
                isExpanded = isTodosExpanded,
                onToggleExpanded = { isTodosExpanded = !isTodosExpanded },
                onAddTodoClick = {
                    editingTodoId = null
                    showTodoEditorSheet = true
                },
            )
        }

        if (isTodosExpanded) {
            if (uiState.todayTodos.isEmpty()) {
                item(key = "today_todos_empty") {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.raised)
                            .border(0.5.dp, palette.hairline, shapes.card),
                    ) {
                        GeometricEmptyState(
                            headline = "Clear desk for today",
                            supportingText = "Add a subject-linked task to start a focused timer in one tap.",
                            motif = EmptyStateMotif.TASK_LEDGER,
                            actionLabel = "Add Task",
                            onActionClick = {
                                editingTodoId = null
                                showTodoEditorSheet = true
                            },
                            illustrationSize = 60.dp,
                        )
                    }
                }
            } else {
                item(key = "today_todos_grouped_card") {
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.raised)
                            .border(0.5.dp, palette.hairline, shapes.card)
                            .padding(vertical = 4.dp),
                    ) {
                        uiState.todayTodos.forEachIndexed { index, todo ->
                            key(todo.id) {
                                val linkedSubject = todo.subjectId?.let { allSubjectsById[it] }
                                val linkedSubTopic = todo.subTopicId?.let { subTopicsById[it] }
                                val isRunningThisTodo = liveTimerState.isActive &&
                                    !liveTimerState.isBreak &&
                                    liveTimerState.todoId == todo.id &&
                                    liveTimerState.isRunning

                                TodoChecklistRow(
                                    todo = todo,
                                    subject = linkedSubject,
                                    subTopic = linkedSubTopic,
                                    liveTimerState = liveTimerState,
                                    onToggleCompleted = { completed ->
                                        plannerActions.toggleTodoCompleted(todo.id, completed)
                                    },
                                    onEditClick = {
                                        editingTodoId = todo.id
                                        showTodoEditorSheet = true
                                    },
                                    onStartTimerClick = {
                                        when {
                                            isRunningThisTodo -> haptic.timerPause()
                                            liveTimerState.isActive &&
                                                !liveTimerState.isBreak &&
                                                liveTimerState.subjectId != todo.subjectId -> {
                                                onBeforeFirstTimerStart()
                                                haptic.subjectSwitch()
                                            }
                                            else -> {
                                                onBeforeFirstTimerStart()
                                                haptic.timerStart()
                                            }
                                        }
                                        plannerActions.startTimerForTodo(todo)
                                    },
                                )

                                if (index < uiState.todayTodos.lastIndex) {
                                    HairlineDivider(startIndent = 52.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Non-Blurred Modal Bottom Sheets
    // -------------------------------------------------------------------------

    if (showCreateSubjectSheet) {
        SubjectEditorSheet(
            subject = null,
            initialSlotIndex = uiState.subjectProgressList.size,
            subTopics = emptyList(),
            onDismiss = { showCreateSubjectSheet = false },
            onCreateSubject = { name, slot, dailyMin, weeklyMin, subTopics ->
                if (weeklyMin == 0 && subTopics.isEmpty()) {
                    onAddSubject(name, slot, dailyMin)
                } else {
                    plannerActions.createSubject(name, slot, dailyMin, weeklyMin, subTopics)
                }
            },
        )
    }

    val editingSubject = editingSubjectId?.let { allSubjectsById[it] }
    if (editingSubject != null) {
        SubjectEditorSheet(
            subject = editingSubject,
            initialSlotIndex = editingSubject.colorSlotIndex,
            subTopics = uiState.subTopicsBySubject[editingSubject.id].orEmpty(),
            onDismiss = { editingSubjectId = null },
            onCreateSubject = { name, slot, dailyMin, weeklyMin, subTopics ->
                plannerActions.createSubject(name, slot, dailyMin, weeklyMin, subTopics)
            },
            onUpdateSubject = plannerActions::updateSubject,
            onArchiveSubject = plannerActions::archiveSubject,
            onAddSubTopic = plannerActions::addSubTopic,
            onRenameSubTopic = plannerActions::renameSubTopic,
            onArchiveSubTopic = { id -> plannerActions.archiveSubTopic(id, archived = true) },
        )
    }

    val quickScopeSubject = quickScopeSubjectId?.let { allSubjectsById[it] }
    if (quickScopeSubject != null) {
        val progress = uiState.subjectProgressList.firstOrNull { it.subject.id == quickScopeSubject.id }
        val isSwitching = liveTimerState.isActive &&
            !liveTimerState.isBreak &&
            liveTimerState.subjectId != quickScopeSubject.id
        QuickStartScopeSheet(
            subject = quickScopeSubject,
            todayActiveMs = progress?.todayActiveMs ?: 0L,
            subTopics = uiState.subTopicsBySubject[quickScopeSubject.id].orEmpty(),
            tags = uiState.tags,
            isSwitchingFromOtherSubject = isSwitching,
            onDismiss = { quickScopeSubjectId = null },
            onStartScopedSession = { subjectId, subTopicId, tagIds ->
                onBeforeFirstTimerStart()
                if (isSwitching) {
                    haptic.subjectSwitch()
                } else {
                    haptic.timerStart()
                }
                plannerActions.startScopedSession(
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    tagIds = tagIds,
                )
            },
            onQuickAddSubTopic = plannerActions::addSubTopic,
            onEditSubject = { subject ->
                quickScopeSubjectId = null
                editingSubjectId = subject.id
            },
            onOpenTagManager = {
                quickScopeSubjectId = null
                showTagManagerSheet = true
            },
        )
    }

    if (showSubjectManagerSheet) {
        SubjectManagerSheet(
            activeSubjects = activeSubjects,
            archivedSubjects = uiState.archivedSubjects,
            subTopicsBySubject = uiState.subTopicsBySubject,
            tags = uiState.tags,
            onDismiss = { showSubjectManagerSheet = false },
            onReorderSubjects = plannerActions::reorderSubjects,
            onEditSubject = { subject ->
                showSubjectManagerSheet = false
                editingSubjectId = subject.id
            },
            onCreateSubjectClick = {
                showSubjectManagerSheet = false
                showCreateSubjectSheet = true
            },
            onRestoreSubject = { subjectId ->
                plannerActions.archiveSubject(subjectId, archived = false)
            },
            onOpenTagManager = {
                showSubjectManagerSheet = false
                showTagManagerSheet = true
            },
        )
    }

    if (showTagManagerSheet) {
        TagManagerSheet(
            tags = uiState.tags,
            onDismiss = { showTagManagerSheet = false },
            onAddTag = plannerActions::addTag,
            onRenameTag = plannerActions::renameTag,
            onDeleteTag = plannerActions::deleteTag,
        )
    }

    if (showTodoEditorSheet) {
        val editingTodo = editingTodoId?.let { id ->
            uiState.todayTodos.firstOrNull { it.id == id }
        }
        TodoEditorSheet(
            todo = editingTodo,
            activeSubjects = activeSubjects,
            subTopicsBySubject = uiState.subTopicsBySubject,
            onDismiss = {
                showTodoEditorSheet = false
                editingTodoId = null
            },
            onSaveTodo = { id, title, subjectId, subTopicId, recurrenceMask, notes ->
                plannerActions.saveTodo(
                    todoId = id,
                    title = title,
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    recurrenceMask = recurrenceMask,
                    notes = notes,
                )
            },
            onDeleteTodo = plannerActions::deleteTodo,
        )
    }

    if (showDDayGoalsSheet) {
        DDayGoalsSheet(
            todayKey = uiState.todayKey,
            goals = uiState.activeDDayGoals,
            activeSubjects = activeSubjects,
            openDirectlyToNew = openDDayDirectlyToNew,
            onDismiss = {
                showDDayGoalsSheet = false
                openDDayDirectlyToNew = false
            },
            onSaveGoal = plannerActions::saveDDayGoal,
            onSetPinned = plannerActions::setPinnedDDayGoal,
            onDeleteGoal = plannerActions::deleteDDayGoal,
        )
    }

    if (showTimerSettingsSheet) {
        TimerSettingsSheet(
            preferences = uiState.preferences,
            onDismiss = { showTimerSettingsSheet = false },
            onDayResetMinutesChange = onDayResetMinutesChange,
            onPomodoroFocusMinChange = onPomodoroFocusMinChange,
            onPomodoroBreakMinChange = onPomodoroBreakMinChange,
            onPomodoroAutoOvertimeChange = onPomodoroAutoOvertimeChange,
            onCountdownDefaultMinChange = onCountdownDefaultMinChange,
            onOledDimTimeoutOptionChange = onOledDimTimeoutOptionChange,
            onOledDimLuminanceChange = onOledDimLuminanceChange,
            onOledDimNightAmberChange = onOledDimNightAmberChange,
            onOledDimHideSecondsChange = onOledDimHideSecondsChange,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onDailyTotalGoalSecChange = onDailyTotalGoalSecChange,
            isRestDayToday = uiState.isRestDay,
            onToggleRestDay = { plannerActions.toggleTodayRestDay() },
            onOpenBatteryReliability = {
                showTimerSettingsSheet = false
                showBatteryReliabilitySheet = true
            },
        )
    }

    if (showBatteryReliabilitySheet) {
        OemBatteryReliabilitySheet(
            onDismiss = { showBatteryReliabilitySheet = false },
        )
    }
}

@Composable
private fun TodayHeroSection(
    todayCommittedTotalMs: Long,
    todayKey: StudyDayKey,
    dailyGoalSec: Int,
    subjects: List<SubjectTodayProgress>,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val goalMs = dailyGoalSec.toLong() * 1_000L

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiveTodayTotalText(
                baseCommittedTodayMs = todayCommittedTotalMs,
                todayKey = todayKey,
                liveTimerState = liveTimerState,
                clock = clock,
                style = typography.todayHeroTimer,
                color = palette.inkPrimary,
                useRollingDigits = true,
                dimTrailingSeconds = true,
                autoSizeMinFontSize = 28.sp,
                modifier = Modifier.weight(1f),
            )

            if (goalMs > 0L) {
                Spacer(modifier = Modifier.width(12.dp))
                LiveTodayGoalRing(
                    baseCommittedTodayMs = todayCommittedTotalMs,
                    todayKey = todayKey,
                    dailyGoalSec = dailyGoalSec,
                    liveTimerState = liveTimerState,
                    clock = clock,
                )
            }
        }

        // Leaf-isolated 6dp live-updating multi-segment G2 squircle progress bar
        LiveMultiSegmentProgressBar(
            subjects = subjects,
            todayCommittedTotalMs = todayCommittedTotalMs,
            todayKey = todayKey,
            goalMs = goalMs,
            liveTimerState = liveTimerState,
            clock = clock,
            height = 6.dp,
        )
    }
}

@Composable
private fun ModeParameterStrip(
    mode: TimerMode,
    preferences: UserPreferences,
    onOpenSettings: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val summary = when (mode) {
        TimerMode.POMODORO -> buildString {
            append("${preferences.pomodoroFocusMin}m focus · ${preferences.pomodoroBreakMin}m break")
            if (preferences.pomodoroAutoOvertime) append(" · Overtime")
        }
        TimerMode.COUNTDOWN -> "${preferences.countdownDefaultMin}m countdown target"
        else -> ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shapes.chip)
            .clickable(
                role = Role.Button,
                onClickLabel = "Configure timer mode settings",
                onClick = onOpenSettings,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summary,
            style = typography.bodyCompact,
            color = palette.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Configure",
            style = typography.label,
            color = palette.accent,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubjectTimerRow(
    item: SubjectTodayProgress,
    todayKey: StudyDayKey,
    isActiveSubject: Boolean,
    isRunningThisSubject: Boolean,
    activeSubTopicName: String?,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    onRowInspect: () -> Unit,
    onPlayPauseClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val subjectSlot = StudyTrackerThemeTokens.subjectColorFor(item.subject.colorSlotIndex)
    val stackDurationBelow = LocalDensity.current.fontScale >= 1.35f

    val rowBackground by animateColorAsState(
        targetValue = if (isActiveSubject) {
            subjectSlot.container.copy(alpha = if (palette.isDark) 0.45f else 0.55f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 220, easing = StudyTrackerMotion.DecelerateEasing),
        label = "subjectRowActiveBg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = spacing.rowHeight.coerceAtLeast(60.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(shapes.control)
            .background(rowBackground)
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Leading subject dot + name/goal body (tap or long-press opens Quick Sub-Topic/Tag & Edit sheet)
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(shapes.chip)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = "Scope or edit ${item.subject.name}",
                    onClick = onRowInspect,
                    onLongClick = onRowInspect,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PulsingSubjectDot(
                color = if (isActiveSubject && liveTimerState.isPaused) palette.warning else subjectSlot.accent,
                isPulsing = isRunningThisSubject,
                dotSize = 10.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.subject.name,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (activeSubTopicName != null) {
                    Text(
                        text = activeSubTopicName,
                        style = typography.caption,
                        color = subjectSlot.onContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (stackDurationBelow) {
                    LiveSubjectDurationText(
                        subjectId = item.subject.id,
                        baseTodayMs = item.todayActiveMs,
                        todayKey = todayKey,
                        liveTimerState = liveTimerState,
                        clock = clock,
                        style = typography.capsuleTimer,
                        color = if (isActiveSubject) subjectSlot.onContainer else palette.inkSecondary,
                    )
                }

                if (item.subject.dailyGoalSec > 0) {
                    val goalMs = item.dailyGoalMs
                    val ratio = item.progressFraction.coerceIn(0f, 1f)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .width(72.dp)
                                .height(2.5.dp),
                        ) {
                            val corner = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(
                                color = palette.hairline,
                                size = size,
                                cornerRadius = corner,
                            )
                            if (ratio > 0f) {
                                drawRoundRect(
                                    color = subjectSlot.accent,
                                    size = Size(size.width * ratio, size.height),
                                    cornerRadius = corner,
                                )
                            }
                        }
                        Text(
                            text = DurationFormatter.formatCompact(goalMs),
                            style = typography.caption,
                            color = palette.inkTertiary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (item.subject.weeklyGoalSec > 0) {
                    Text(
                        text = "${DurationFormatter.formatCompact(item.subject.weeklyGoalSec * 1_000L)}/wk",
                        style = typography.caption,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!stackDurationBelow) {
            LiveSubjectDurationText(
                subjectId = item.subject.id,
                baseTodayMs = item.todayActiveMs,
                todayKey = todayKey,
                liveTimerState = liveTimerState,
                clock = clock,
                style = typography.capsuleTimer,
                color = if (isActiveSubject) subjectSlot.onContainer else palette.inkSecondary,
            )
        }

        // 48dp accessible touch target framing a crisp 38dp circular tactile Play/Pause button
        val actionLabel = when {
            isRunningThisSubject -> "Pause ${item.subject.name}"
            isActiveSubject -> "Resume ${item.subject.name}"
            else -> "Start ${item.subject.name}"
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .tactilePressScale(pressedScale = 0.90f)
                .semantics { contentDescription = actionLabel }
                .clickable(
                    role = Role.Button,
                    onClickLabel = actionLabel,
                    onClick = onPlayPauseClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isRunningThisSubject) {
                            subjectSlot.accent
                        } else if (isActiveSubject) {
                            subjectSlot.container
                        } else {
                            palette.elevated
                        },
                    )
                    .border(
                        width = 0.5.dp,
                        color = if (isActiveSubject) subjectSlot.accent.copy(alpha = 0.5f) else palette.hairline,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isRunningThisSubject) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = when {
                        isRunningThisSubject -> if (palette.isDark) palette.pureOledBlack else palette.raised
                        isActiveSubject -> subjectSlot.onContainer
                        else -> palette.inkPrimary
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
