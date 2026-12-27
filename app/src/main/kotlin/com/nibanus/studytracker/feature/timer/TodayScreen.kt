package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerDensity
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.feature.calendar.CalendarImportScreen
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
import kotlinx.coroutines.delay

private val TODAY_HEADER_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private const val FOCUS_FEEL_AUTO_DISMISS_MS: Long = 30_000L
private val CHECK_IN_ICON_BADGE_SHAPE = RoundedCornerShape(9.dp)

/**
 * Primary Today / Timer Home screen (YAST v1.5).
 *
 * Craft & Adreno-610 performance invariants:
 * - Zero-recomposition 1Hz ticking: observes only discrete [TodayUiState] & [LiveTimerState];
 *   all 1Hz chronometer loops, live goal ring progress, and live multi-segment progress bar stay
 *   strictly isolated inside leaf composables.
 * - Zero root `.background(palette.ground)` (painted once by `MainShell` / `RootBackgroundLayer`).
 * - Pure tonal surfaces (`palette.raised`, analytic `shapes.card`, zero harsh outer borders, zero blur, zero FBO expanders).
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
    @Suppress("UNUSED_PARAMETER") onPomodoroFocusMinChange: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER") onPomodoroBreakMinChange: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER") onPomodoroAutoOvertimeChange: (Boolean) -> Unit,
    onCountdownDefaultMinChange: (Int) -> Unit,
    onOledDimTimeoutOptionChange: (Int?) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onDailyTotalGoalSecChange: (Int) -> Unit = {},
    onFlowtimeBreakDivisorChange: ((Int) -> Unit)? = null,
    onAudioCuesEnabledChange: ((Boolean) -> Unit)? = null,
    onWarningCueBeforeEndSecChange: ((Int) -> Unit)? = null,
    onWeeklyTargetDaysChange: ((Int) -> Unit)? = null,
    onForgivingGraceDaysChange: ((Int) -> Unit)? = null,
    onSaveDailyCheckIn: ((energyLevel: Int?, sleepHoursTenths: Int?, bedtimeMinutes: Int?, wakeTimeMinutes: Int?, note: String?) -> Unit)? = null,
    onDeleteDailyCheckIn: (() -> Unit)? = null,
    onSetSessionFocusFeel: ((sessionId: String, feel: FocusFeel) -> Unit)? = null,
    onDismissFocusFeelPrompt: (() -> Unit)? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val todayViewModel: TodayViewModel? = if (LocalInspectionMode.current) {
        null
    } else {
        hiltViewModel<TodayViewModel>()
    }
    val plannerActions: TodayPlannerActions = todayViewModel ?: NoOpTodayPlannerActions

    val effectiveFlowtimeDivisorChange: (Int) -> Unit = onFlowtimeBreakDivisorChange
        ?: { todayViewModel?.setFlowtimeBreakDivisor(it) }
    val effectiveAudioCuesChange: (Boolean) -> Unit = onAudioCuesEnabledChange
        ?: { todayViewModel?.setAudioCuesEnabled(it) }
    val effectiveWarningCueChange: (Int) -> Unit = onWarningCueBeforeEndSecChange
        ?: { todayViewModel?.setWarningCueBeforeEndSec(it) }
    val effectiveWeeklyTargetChange: (Int) -> Unit = onWeeklyTargetDaysChange
        ?: { todayViewModel?.setWeeklyTargetDays(it) }
    val effectiveGraceDaysChange: (Int) -> Unit = onForgivingGraceDaysChange
        ?: { todayViewModel?.setForgivingGraceDaysPerWeek(it) }
    val effectiveSaveCheckIn: (Int?, Int?, Int?, Int?, String?) -> Unit = onSaveDailyCheckIn
        ?: { energy, sleep, bedtime, wake, note ->
            todayViewModel?.saveDailyCheckIn(
                energyLevel = energy,
                sleepHoursTenths = sleep,
                note = note,
                bedtimeMinutes = bedtime,
                wakeTimeMinutes = wake,
            )
        }
    val effectiveDeleteCheckIn: () -> Unit = onDeleteDailyCheckIn
        ?: { todayViewModel?.deleteDailyCheckIn() }
    val effectiveSetFocusFeel: (String, FocusFeel) -> Unit = onSetSessionFocusFeel
        ?: { sessionId, feel -> todayViewModel?.setSessionFocusFeel(sessionId, feel) }
    val effectiveDismissFocusFeel: () -> Unit = onDismissFocusFeelPrompt
        ?: { todayViewModel?.dismissFocusFeelPrompt() }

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
    var showCalendarImportSheet by rememberSaveable { mutableStateOf(false) }
    var showBatteryReliabilitySheet by rememberSaveable { mutableStateOf(false) }
    var showDailyCheckInSheet by rememberSaveable { mutableStateOf(false) }

    var isTodosExpanded by rememberSaveable { mutableStateOf(true) }

    // Auto-dismiss post-session Focus Feel bar gracefully if user ignores it.
    val pendingFeelPrompt = uiState.pendingFocusFeelPrompt
    LaunchedEffect(pendingFeelPrompt?.sessionId) {
        if (pendingFeelPrompt != null) {
            delay(FOCUS_FEEL_AUTO_DISMISS_MS)
            effectiveDismissFocusFeel()
        }
    }

    val formattedDate = remember(uiState.todayKey) {
        uiState.todayKey.toLocalDate().format(TODAY_HEADER_DATE_FORMAT)
    }

    val activeMode = uiState.selectedMode.toActiveUiMode()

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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 22.dp,
            end = 22.dp,
            top = 14.dp,
            bottom = bottomContentPadding,
        ),
    ) {
        // 1. Calm Header: Logical Date on left + 2 quiet icons on right (More + Settings)
        item(key = "today_header") {
            val pinnedGoal = uiState.pinnedDDayGoal
            val hasStatusBadges = pinnedGoal != null ||
                uiState.isRestDay ||
                uiState.preferences.dayResetMinutes > 0

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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

                // Only show contextual status pills when genuinely active (keeps header serene!)
                if (hasStatusBadges) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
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
                                    .background(palette.raised)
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
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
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

        // 2. Serene Hero Today Total (24dp top / 28dp bottom breathing room + 52dp Ring + 3dp hairline)
        item(key = "today_hero") {
            TodayHeroSection(
                todayCommittedTotalMs = uiState.todayCommittedTotalMs,
                todayKey = uiState.todayKey,
                dailyGoalSec = uiState.preferences.dailyTotalGoalSec,
                subjects = uiState.subjectProgressList,
                liveTimerState = liveTimerState,
                clock = clock,
            )
        }

        // 3. Mode Selector (Stopwatch | Flowtime | Countdown) + whisper-quiet caption link
        item(key = "today_mode_selector") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SegmentedPillBar(
                    options = TimerMode.ACTIVE_MODES,
                    selectedOption = activeMode,
                    onOptionSelected = { onSelectMode(it.toActiveUiMode()) },
                    labelProvider = { mode ->
                        when (mode.toActiveUiMode()) {
                            TimerMode.STOPWATCH -> "Stopwatch"
                            TimerMode.FLOWMODORO -> "Flowtime"
                            TimerMode.COUNTDOWN -> "Countdown"
                            TimerMode.POMODORO -> "Flowtime"
                        }
                    },
                )

                if (activeMode != TimerMode.STOPWATCH) {
                    ModeParameterStrip(
                        mode = activeMode,
                        preferences = uiState.preferences,
                        onOpenSettings = {
                            haptic.subtleTap()
                            showTimerSettingsSheet = true
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(26.dp))
        }

        // 3b. Optional, non-blocking post-session Focus Feel 1-tap inline chip bar (>= 1 min saved)
        if (pendingFeelPrompt != null) {
            item(key = "focus_feel_prompt") {
                PostSessionFocusFeelBar(
                    prompt = pendingFeelPrompt,
                    onSelectFeel = { feel ->
                        haptic.modeDetent()
                        effectiveSetFocusFeel(pendingFeelPrompt.sessionId, feel)
                    },
                    onDismiss = {
                        haptic.subtleTap()
                        effectiveDismissFocusFeel()
                    },
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // 4. Subjects Section Header (calm sentence-case) + Manage shortcut
        item(key = "subjects_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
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
                        color = palette.inkTertiary,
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

        // 5. Pure Tonal Inset Subjects Card (zero outer border, 72dp rows, 46dp hairline indent)
        if (uiState.isLoaded && uiState.subjectProgressList.isEmpty()) {
            item(key = "subjects_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.raised),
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
                                HairlineDivider(startIndent = 46.dp)
                            }
                        }
                    }
                }
            }

            // 6. Calm borderless + Add Subject row
            item(key = "add_subject_button") {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clip(shapes.card)
                        .background(palette.raised)
                        .tactilePressScale(pressedScale = 0.985f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            showCreateSubjectSheet = true
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(19.dp),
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

        // 7. Quiet Secondary Control: Calm tonal Daily Check-in row (26dp section gap below Subjects)
        item(key = "daily_check_in_row") {
            Spacer(modifier = Modifier.height(26.dp))
            val hasLoggedCheckIn = uiState.todayCheckIn != null
            val statusSummary = if (hasLoggedCheckIn) {
                formatDailyCheckInPillText(uiState.todayCheckIn)
            } else {
                "Energy & sleep"
            }
            val badgeTint = if (hasLoggedCheckIn) palette.accent else palette.warning

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(shapes.card)
                    .background(palette.raised)
                    .tactilePressScale(pressedScale = 0.985f)
                    .semantics {
                        contentDescription = if (hasLoggedCheckIn) {
                            "Daily Check-in logged: $statusSummary. Tap to update."
                        } else {
                            "Daily Check-in, energy and sleep. Optional."
                        }
                    }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Open daily check-in",
                    ) {
                        haptic.subtleTap()
                        showDailyCheckInSheet = true
                    }
                    .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CHECK_IN_ICON_BADGE_SHAPE)
                        .background(badgeTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = badgeTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Daily Check-in",
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = statusSummary,
                    style = typography.bodyCompact.copy(fontSize = 14.sp),
                    color = if (hasLoggedCheckIn) palette.accent else palette.inkSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = palette.inkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 8. Calm Tasks Section: whisper-quiet "+ Add a task" when empty,
        // or full Yesterday's Unfinished tray + collapsible Today's Tasks checklist when populated.
        if (uiState.todayTodos.isEmpty() && uiState.yesterdayUnfinishedTodos.isEmpty()) {
            item(key = "today_todos_quiet_add") {
                Spacer(modifier = Modifier.height(16.dp))
                WhisperQuietAddTaskRow(
                    onClick = {
                        haptic.subtleTap()
                        editingTodoId = null
                        showTodoEditorSheet = true
                    },
                )
            }
        } else {
            // Explicit "Yesterday's Unfinished" Rollover Tray (never silently duplicates!)
            if (uiState.yesterdayUnfinishedTodos.isNotEmpty()) {
                item(key = "yesterday_unfinished_tray") {
                    Spacer(modifier = Modifier.height(26.dp))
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

            // Collapsible Subject-Linked Todos Checklist on Today
            item(key = "today_todos_header") {
                Spacer(modifier = Modifier.height(26.dp))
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
                        Spacer(modifier = Modifier.height(8.dp))
                        WhisperQuietAddTaskRow(
                            onClick = {
                                haptic.subtleTap()
                                editingTodoId = null
                                showTodoEditorSheet = true
                            },
                        )
                    }
                } else {
                    item(key = "today_todos_grouped_card") {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shapes.card)
                                .background(palette.raised)
                                .padding(vertical = 6.dp),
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
                                        HairlineDivider(startIndent = 56.dp)
                                    }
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
            onFlowtimeBreakDivisorChange = effectiveFlowtimeDivisorChange,
            onCountdownDefaultMinChange = onCountdownDefaultMinChange,
            onAudioCuesEnabledChange = effectiveAudioCuesChange,
            onWarningCueBeforeEndSecChange = effectiveWarningCueChange,
            onWeeklyTargetDaysChange = effectiveWeeklyTargetChange,
            onForgivingGraceDaysChange = effectiveGraceDaysChange,
            onOledDimTimeoutOptionChange = onOledDimTimeoutOptionChange,
            onOledDimLuminanceChange = onOledDimLuminanceChange,
            onOledDimNightAmberChange = onOledDimNightAmberChange,
            onOledDimHideSecondsChange = onOledDimHideSecondsChange,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onDailyTotalGoalSecChange = onDailyTotalGoalSecChange,
            isRestDayToday = uiState.isRestDay,
            onToggleRestDay = { plannerActions.toggleTodayRestDay() },
            onOpenCalendarImport = {
                showTimerSettingsSheet = false
                showCalendarImportSheet = true
            },
            onOpenBatteryReliability = {
                showTimerSettingsSheet = false
                showBatteryReliabilitySheet = true
            },
        )
    }

    if (showCalendarImportSheet) {
        CalendarImportScreen(
            onDismiss = { showCalendarImportSheet = false },
        )
    }

    if (showDailyCheckInSheet) {
        DailyCheckInSheet(
            todayKey = uiState.todayKey,
            existingCheckIn = uiState.todayCheckIn,
            onDismiss = { showDailyCheckInSheet = false },
            onSave = effectiveSaveCheckIn,
            onClear = effectiveDeleteCheckIn,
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
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer()
            .padding(top = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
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
                Spacer(modifier = Modifier.width(16.dp))
                LiveTodayGoalRing(
                    baseCommittedTodayMs = todayCommittedTotalMs,
                    todayKey = todayKey,
                    dailyGoalSec = dailyGoalSec,
                    liveTimerState = liveTimerState,
                    clock = clock,
                )
            }
        }

        // Leaf-isolated whisper-thin 3dp live-updating multi-segment progress hairline
        LiveMultiSegmentProgressBar(
            subjects = subjects,
            todayCommittedTotalMs = todayCommittedTotalMs,
            todayKey = todayKey,
            goalMs = goalMs,
            liveTimerState = liveTimerState,
            clock = clock,
            height = 3.dp,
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
    val clampedDivisor = preferences.flowtimeBreakDivisor.coerceIn(
        TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR,
        TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR,
    )

    val summaryPrefix = when (mode.toActiveUiMode()) {
        TimerMode.FLOWMODORO -> "Earned break: 1/$clampedDivisor of focus"
        TimerMode.COUNTDOWN -> "Default: ${preferences.countdownDefaultMin}m"
        else -> ""
    }

    val styledCaption = remember(summaryPrefix, palette.inkSecondary, palette.accent) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = palette.inkSecondary)) {
                append(summaryPrefix)
                append(" · ")
            }
            withStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.Medium)) {
                append("Edit")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shapes.chip)
            .semantics {
                contentDescription = "$summaryPrefix. Edit timer mode settings."
            }
            .clickable(
                role = Role.Button,
                onClickLabel = "Edit timer mode settings",
                onClick = onOpenSettings,
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = styledCaption,
            style = typography.bodyCompact,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WhisperQuietAddTaskRow(
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .tactilePressScale(pressedScale = 0.985f)
            .semantics { contentDescription = "Add a task for today" }
            .clickable(
                role = Role.Button,
                onClickLabel = "Add a task",
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = "+ Add a task",
            style = typography.bodyCompact.copy(fontSize = 14.sp),
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PostSessionFocusFeelBar(
    prompt: PendingFocusFeelPrompt,
    onSelectFeel: (FocusFeel) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "How did that feel?",
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                )
                Text(
                    text = "${prompt.subjectName} · ${DurationFormatter.formatCompact(prompt.totalActiveMs)}",
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Dismiss focus feel prompt" }
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = palette.inkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FocusFeel.entries.forEach { feel ->
                val chipTint = when (feel) {
                    FocusFeel.DEEP -> palette.accent
                    FocusFeel.STEADY -> palette.positive
                    FocusFeel.SCATTERED -> palette.warning
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(shapes.pill)
                        .background(if (palette.isDark) palette.elevated else palette.ground)
                        .tactilePressScale(pressedScale = 0.95f)
                        .clickable(role = Role.Button) { onSelectFeel(feel) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(chipTint),
                    )
                    Text(
                        text = feel.label,
                        style = typography.label,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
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
    val activeDensity = StudyTrackerThemeTokens.density
    val subjectSlot = StudyTrackerThemeTokens.subjectColorFor(item.subject.colorSlotIndex)
    val stackDurationBelow = LocalDensity.current.fontScale >= 1.35f
    val minRowHeight = if (activeDensity == StudyTrackerDensity.COMPACT) {
        spacing.rowHeight.coerceAtLeast(60.dp)
    } else {
        spacing.rowHeight.coerceAtLeast(72.dp)
    }

    val rowBackground by animateColorAsState(
        targetValue = if (isActiveSubject) {
            subjectSlot.container.copy(alpha = if (palette.isDark) 0.40f else 0.50f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 220, easing = StudyTrackerMotion.DecelerateEasing),
        label = "subjectRowActiveBg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minRowHeight)
            .background(rowBackground)
            .padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Leading 10dp subject dot + 16dp gap = exact 46dp hairline divider alignment with title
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
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PulsingSubjectDot(
                color = if (isActiveSubject && liveTimerState.isPaused) palette.warning else subjectSlot.accent,
                isPulsing = isRunningThisSubject,
                dotSize = 10.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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

        // 48dp accessible touch target framing a crisp 44dp circular tactile Play/Pause button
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
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isRunningThisSubject -> subjectSlot.accent
                            isActiveSubject -> subjectSlot.container
                            palette.isDark -> palette.elevated
                            else -> palette.ground
                        },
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
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}
