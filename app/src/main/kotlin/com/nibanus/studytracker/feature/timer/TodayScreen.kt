package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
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
 * Primary Today / Timer Home screen (03-design-system-ux.md §4.1).
 *
 * Craft & performance invariants:
 * - Zero-recomposition 1Hz ticking: observes only discrete [TodayUiState] & [LiveTimerState];
 *   all 1Hz chronometer loops are strictly isolated inside [LiveTodayTotalText] and the active
 *   row's [LiveSubjectDurationText].
 * - Zero eyebrows above headings, zero nested cards, zero one-sided accent stripes, and ZERO
 *   Haze frosted blur on scrolling list items or modal bottom sheets.
 */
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
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current

    var showAddSubjectSheet by rememberSaveable { mutableStateOf(false) }
    var showTimerSettingsSheet by rememberSaveable { mutableStateOf(false) }

    val formattedDate = remember(uiState.todayKey) {
        uiState.todayKey.toLocalDate().format(TODAY_HEADER_DATE_FORMAT)
    }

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
        // 1. Header: Logical Date + optional custom reset chip + Settings gear
        item(key = "today_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = formattedDate,
                        style = typography.headline,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.preferences.dayResetMinutes > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.elevated)
                                .border(0.5.dp, palette.hairline, RoundedCornerShape(999.dp))
                                .clickable {
                                    haptic.subtleTap()
                                    showTimerSettingsSheet = true
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "Resets ${formatDayResetTime(uiState.preferences.dayResetMinutes)}",
                                style = typography.caption,
                                color = palette.inkSecondary,
                                maxLines = 1,
                            )
                        }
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

        // 2. Hero Today Total + Subject-Proportional Segmented Progress Bar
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
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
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
            Spacer(modifier = Modifier.height(24.dp))
        }

        // 4. Subjects Section Header (no eyebrow above!)
        item(key = "subjects_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Subjects",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = "${uiState.subjectProgressList.size}",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }

        // 5. Flat, high-FPS Subject Rows (0.5dp hairline dividers, zero blur, zero nested cards)
        if (uiState.isLoaded && uiState.subjectProgressList.isEmpty()) {
            item(key = "subjects_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                ) {
                    Text(
                        text = "Add your first subject below to start tracking.",
                        style = typography.body,
                        color = palette.inkSecondary,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = uiState.subjectProgressList,
                key = { _, item -> item.subject.id },
            ) { index, item ->
                val isActiveSubject = liveTimerState.isActive &&
                    !liveTimerState.isBreak &&
                    liveTimerState.subjectId == item.subject.id
                val isRunningThisSubject = isActiveSubject && liveTimerState.isRunning

                SubjectTimerRow(
                    item = item,
                    todayKey = uiState.todayKey,
                    isActiveSubject = isActiveSubject,
                    isRunningThisSubject = isRunningThisSubject,
                    liveTimerState = liveTimerState,
                    clock = clock,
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
                    HairlineDivider(startIndent = 30.dp)
                }
            }
        }

        // 6. + Add Subject action button
        item(key = "add_subject_button") {
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                    .tactilePressScale(pressedScale = 0.98f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        showAddSubjectSheet = true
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

    if (showAddSubjectSheet) {
        AddSubjectSheet(
            initialSlotIndex = uiState.subjectProgressList.size,
            onDismiss = { showAddSubjectSheet = false },
            onCreateSubject = onAddSubject,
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiveTodayTotalText(
                baseCommittedTodayMs = todayCommittedTotalMs,
                todayKey = todayKey,
                liveTimerState = liveTimerState,
                clock = clock,
                style = typography.todayHeroTimer,
                color = palette.inkPrimary,
            )

            if (goalMs > 0L) {
                val committedPct = ((todayCommittedTotalMs.toFloat() / goalMs.toFloat()) * 100f)
                    .toInt()
                    .coerceAtLeast(0)
                Text(
                    text = "$committedPct% · ${DurationFormatter.formatCompact(goalMs)}",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }

        // Sleek 4dp multi-segment subject progress bar
        val segments = remember(subjects, palette.isDark) {
            subjects
                .filter { it.todayActiveMs > 0L }
                .map { item ->
                    item.todayActiveMs to subjectColorForSlot(item.subject.colorSlotIndex, palette.isDark).accent
                }
        }
        val denominatorMs = maxOf(goalMs, todayCommittedTotalMs, 1L)
        val trackColor = palette.elevated

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
        ) {
            val corner = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = corner,
            )
            var currentX = 0f
            val gapPx = 2.dp.toPx()
            segments.forEachIndexed { idx, (ms, color) ->
                val rawWidth = (ms.toFloat() / denominatorMs.toFloat()) * size.width
                val drawWidth = (rawWidth - if (idx < segments.lastIndex) gapPx else 0f)
                    .coerceIn(0f, (size.width - currentX).coerceAtLeast(0f))
                if (drawWidth > 0.5f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(currentX, 0f),
                        size = Size(drawWidth, size.height),
                        cornerRadius = corner,
                    )
                    currentX += drawWidth + gapPx
                }
            }
        }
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
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onOpenSettings)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summary,
            style = typography.bodyCompact,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Configure",
            style = typography.label,
            color = palette.accent,
        )
    }
}

@Composable
private fun SubjectTimerRow(
    item: SubjectTodayProgress,
    todayKey: StudyDayKey,
    isActiveSubject: Boolean,
    isRunningThisSubject: Boolean,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    onPlayPauseClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val subjectSlot = subjectColorForSlot(item.subject.colorSlotIndex, palette.isDark)

    val rowBackground = if (isActiveSubject) {
        subjectSlot.container.copy(alpha = if (palette.isDark) 0.45f else 0.55f)
    } else {
        Color.Transparent
    }
    val rowShape = RoundedCornerShape(16.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(rowShape)
            .background(rowBackground)
            .padding(
                start = if (isActiveSubject) 12.dp else 4.dp,
                end = 4.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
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
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.subject.name,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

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
                            .height(2.dp),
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
                    )
                }
            }
        }

        LiveSubjectDurationText(
            subjectId = item.subject.id,
            baseTodayMs = item.todayActiveMs,
            todayKey = todayKey,
            liveTimerState = liveTimerState,
            clock = clock,
            style = typography.capsuleTimer,
            color = if (isActiveSubject) subjectSlot.onContainer else palette.inkSecondary,
        )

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
                .clickable(role = Role.Button, onClick = onPlayPauseClick),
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
