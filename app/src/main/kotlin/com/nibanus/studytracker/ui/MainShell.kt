package com.nibanus.studytracker.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewTimeline
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nibanus.studytracker.core.designsystem.components.FrostedSurface
import com.nibanus.studytracker.core.designsystem.components.LocalHazeState
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.timer.TimerEvent
import com.nibanus.studytracker.feature.insights.InsightsScreen
import com.nibanus.studytracker.feature.insights.InsightsViewModel
import com.nibanus.studytracker.feature.studio.StudioScreen
import com.nibanus.studytracker.feature.studio.StudioViewModel
import com.nibanus.studytracker.feature.timeline.TimelineScreen
import com.nibanus.studytracker.feature.timeline.TimelineViewModel
import com.nibanus.studytracker.feature.timer.FocusModeScreen
import com.nibanus.studytracker.feature.timer.LivingChronometerCapsule
import com.nibanus.studytracker.feature.timer.TodayScreen
import com.nibanus.studytracker.feature.timer.TodayUiEvent
import com.nibanus.studytracker.feature.timer.TodayViewModel
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.SharedFlow

enum class AppTab(
    val label: String,
    val icon: ImageVector,
) {
    TODAY("Today", Icons.Rounded.Timer),
    TIMELINE("Timeline", Icons.Rounded.ViewTimeline),
    INSIGHTS("Insights", Icons.Rounded.BarChart),
    STUDIO("Studio", Icons.Rounded.Tune),
}

/**
 * Root 4-tab application shell hosting:
 * - Bounded frosted [FloatingBottomNavBar] (`<= 20.dp` Haze blur over `hazeSource` content pane,
 *   G2 squircle dock, draw-phase sliding `SpringDetent` pill).
 * - [SharedTransitionLayout] seamlessly morphing [LivingChronometerCapsule] <-> [FocusModeScreen].
 * - Contextual Android 13+ `POST_NOTIFICATIONS` request triggered ONLY on the user's first tap of Start.
 * - Zero 1Hz recompositions: observes ONLY discrete `LiveTimerState` & tab/DB state.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainAppShell(
    timerEvents: SharedFlow<TimerEvent>,
    onFocusModeExpandedChanged: (Boolean) -> Unit,
    todayViewModel: TodayViewModel = hiltViewModel(),
    timelineViewModel: TimelineViewModel = hiltViewModel(),
    insightsViewModel: InsightsViewModel = hiltViewModel(),
    studioViewModel: StudioViewModel = hiltViewModel(),
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val hazeState = LocalHazeState.current
    val context = LocalContext.current

    val todayUiState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val liveTimerState by todayViewModel.liveTimerState.collectAsStateWithLifecycle()
    val timelineUiState by timelineViewModel.uiState.collectAsStateWithLifecycle()
    val insightsUiState by insightsViewModel.uiState.collectAsStateWithLifecycle()
    val studioPrefs by studioViewModel.preferences.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(AppTab.TODAY) }
    var isFocusModeExpanded by rememberSaveable { mutableStateOf(false) }
    var hasPromptedNotifications by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    // Contextual Android 13+ POST_NOTIFICATIONS launcher — NEVER requested on app launch,
    // NEVER blocks timer start!
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Permission outcome never blocks timing.
    }

    val requestNotificationsOnFirstStart: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPromptedNotifications) {
            hasPromptedNotifications = true
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!alreadyGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Reset focus expansion immediately whenever the timer becomes IDLE (e.g. Countdown completion
    // or Stop from the foreground notification) so the next Start never jumps straight to Focus Mode.
    LaunchedEffect(liveTimerState.isActive) {
        if (!liveTimerState.isActive) {
            isFocusModeExpanded = false
        }
    }

    // Keep system bar styling informed when Focus Mode enters/exits pure OLED mode.
    LaunchedEffect(isFocusModeExpanded) {
        onFocusModeExpandedChanged(isFocusModeExpanded)
    }

    // Discrete engine milestone haptics (Overtime / Target Completed / Break Completed).
    LaunchedEffect(timerEvents) {
        timerEvents.collect { event ->
            when (event) {
                is TimerEvent.OvertimeStarted,
                is TimerEvent.TargetCompleted,
                is TimerEvent.BreakCompleted,
                -> haptic.goalReached()
                is TimerEvent.DayBoundarySplit -> Unit
            }
        }
    }

    // Undo Snackbar for atomic subject switches + clean save/discard feedback.
    LaunchedEffect(todayViewModel.events) {
        todayViewModel.events.collect { event ->
            when (event) {
                is TodayUiEvent.SubjectSwitched -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = "Switched to ${event.newSubjectName}",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        haptic.subjectSwitch()
                        todayViewModel.undoSubjectSwitch(event.undoToken)
                    }
                }
                is TodayUiEvent.SwitchUndone -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = "Restored ${event.restoredSubjectName}",
                        duration = SnackbarDuration.Short,
                    )
                }
                is TodayUiEvent.SessionSaved -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = "Saved ${DurationFormatter.formatCompact(event.totalActiveMs)} · ${event.subjectName}",
                        duration = SnackbarDuration.Short,
                    )
                }
                is TodayUiEvent.SessionDiscarded -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = "Discarded session under ${event.minDiscardSec}s",
                        duration = SnackbarDuration.Short,
                    )
                }
                is TodayUiEvent.SubjectAdded -> Unit
            }
        }
    }

    // Dynamic bottom scroll clearance so list items never hide behind floating chrome.
    val bottomChromeClearance = if (liveTimerState.isActive) 176.dp else 104.dp

    SharedTransitionLayout(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.ground),
    ) {
        AnimatedContent(
            targetState = isFocusModeExpanded && liveTimerState.isActive,
            transitionSpec = {
                fadeIn(tween(220, easing = StudyTrackerMotion.DecelerateEasing)) togetherWith
                    fadeOut(tween(180, easing = StudyTrackerMotion.DecelerateEasing))
            },
            label = "capsuleToFocusMorph",
        ) { focusExpanded ->
            if (focusExpanded) {
                FocusModeScreen(
                    liveTimerState = liveTimerState,
                    todayCommittedTotalMs = todayUiState.todayCommittedTotalMs,
                    todayKey = todayUiState.todayKey,
                    preferences = todayUiState.preferences,
                    clock = todayViewModel.clock,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@AnimatedContent,
                    onCollapse = { isFocusModeExpanded = false },
                    onTogglePauseResume = todayViewModel::toggleActivePauseResume,
                    onStop = {
                        todayViewModel.stopActiveTimer()
                        isFocusModeExpanded = false
                    },
                    onStartBreak = todayViewModel::startPomodoroBreak,
                    onFinishBreak = todayViewModel::finishPomodoroBreak,
                    onTimerFaceChange = todayViewModel::setActiveTimerFace,
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Main content pane feeds the bounded Haze backdrop for floating chrome ONLY.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (hazeState != null) Modifier.hazeSource(state = hazeState) else Modifier),
                    ) {
                        when (selectedTab) {
                            AppTab.TODAY -> TodayScreen(
                                uiState = todayUiState,
                                liveTimerState = liveTimerState,
                                clock = todayViewModel.clock,
                                bottomContentPadding = bottomChromeClearance,
                                onSelectMode = todayViewModel::selectMode,
                                onSubjectPlayPause = todayViewModel::onSubjectPlayPause,
                                onBeforeFirstTimerStart = requestNotificationsOnFirstStart,
                                onAddSubject = todayViewModel::addSubject,
                                onDayResetMinutesChange = todayViewModel::setDayResetMinutes,
                                onPomodoroFocusMinChange = todayViewModel::setPomodoroFocusMin,
                                onPomodoroBreakMinChange = todayViewModel::setPomodoroBreakMin,
                                onPomodoroAutoOvertimeChange = todayViewModel::setPomodoroAutoOvertime,
                                onCountdownDefaultMinChange = todayViewModel::setCountdownDefaultMin,
                                onOledDimTimeoutOptionChange = todayViewModel::setOledDimTimeoutOption,
                                onOledDimLuminanceChange = todayViewModel::setOledDimLuminance,
                                onOledDimNightAmberChange = todayViewModel::setOledDimNightAmber,
                                onOledDimHideSecondsChange = todayViewModel::setOledDimHideSeconds,
                                onKeepScreenOnChange = todayViewModel::setKeepScreenOnInFocus,
                                onDailyTotalGoalSecChange = todayViewModel::setDailyTotalGoalSec,
                            )

                            AppTab.TIMELINE -> TimelineScreen(
                                uiState = timelineUiState,
                                bottomContentPadding = bottomChromeClearance,
                            )

                            AppTab.INSIGHTS -> InsightsScreen(
                                uiState = insightsUiState,
                                bottomContentPadding = bottomChromeClearance,
                            )

                            AppTab.STUDIO -> StudioScreen(
                                preferences = studioPrefs,
                                bottomContentPadding = bottomChromeClearance,
                                onAppearanceModeChange = studioViewModel::setAppearanceMode,
                                onApplyStarterTheme = studioViewModel::applyStarterTheme,
                                onDynamicColorChange = studioViewModel::setDynamicColorEnabled,
                                onReduceTransparencyChange = studioViewModel::setReduceTransparency,
                                onHapticsChange = studioViewModel::setHapticsEnabled,
                                onTimerFaceChange = studioViewModel::setActiveTimerFace,
                            )
                        }
                    }

                    // Bottom floating chrome stack: Snackbar -> LivingChronometerCapsule (10dp gap) -> FloatingBottomNavBar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SnackbarHost(hostState = snackbarHostState) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = palette.interactive,
                                contentColor = palette.inkPrimary,
                                actionColor = palette.accent,
                                shape = shapes.control,
                            )
                        }

                        AnimatedVisibility(
                            visible = liveTimerState.isActive,
                            enter = slideInVertically(initialOffsetY = { it / 2 }) +
                                fadeIn(tween(180, easing = StudyTrackerMotion.DecelerateEasing)),
                            exit = slideOutVertically(targetOffsetY = { it / 2 }) +
                                fadeOut(tween(140, easing = StudyTrackerMotion.DecelerateEasing)),
                        ) {
                            LivingChronometerCapsule(
                                liveTimerState = liveTimerState,
                                clock = todayViewModel.clock,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@AnimatedContent,
                                onExpandFocusMode = { isFocusModeExpanded = true },
                                onTogglePauseResume = todayViewModel::toggleActivePauseResume,
                                onStop = { todayViewModel.stopActiveTimer() },
                            )
                        }

                        FloatingBottomNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Bounded floating 4-tab navigation dock rendered inside [FrostedSurface] (`shapes.dock`,
 * `<= 20.dp` blur, AGSL `opticalSpecularRim`, `>= 48.dp` hit targets) with a 120Hz draw-phase
 * sliding [StudyTrackerMotion.SpringDetent] G2 squircle pill indicator.
 */
@Composable
private fun FloatingBottomNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val hazeState = LocalHazeState.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val tabs = AppTab.entries
    val selectedIndex = selectedTab.ordinal
    val animatedIndex = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, reducedMotion) {
        animatedIndex.animateTo(
            targetValue = selectedIndex.toFloat(),
            animationSpec = StudyTrackerMotion.SpringDetent.respectingReducedMotion(reducedMotion),
        )
    }

    val indicatorFill = palette.accentContainer
    val indicatorSpecularTop = palette.specularTopEdge
    val indicatorHairline = palette.hairline

    FrostedSurface(
        hazeState = hazeState,
        shape = shapes.dock,
        blurRadius = StudyTrackerThemeTokens.blurRadius,
        modifier = modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .height(64.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val count = tabs.size
                    if (count <= 0) return@drawBehind
                    val horizontalInset = 6.dp.toPx()
                    val verticalInset = 5.dp.toPx()
                    val usableWidth = (size.width - horizontalInset * 2f).coerceAtLeast(0f)
                    val segmentWidth = usableWidth / count
                    val pillHeight = (size.height - verticalInset * 2f).coerceAtLeast(0f)
                    val pillLeft = horizontalInset + (animatedIndex.value * segmentWidth)
                        .coerceIn(0f, (usableWidth - segmentWidth).coerceAtLeast(0f))
                    val pillCornerPx = (shapes.dockCornerDp.toPx() - verticalInset).coerceIn(14.dp.toPx(), pillHeight / 2f)
                    val strokePx = 0.5.dp.toPx()

                    drawStudySquircle(
                        color = indicatorFill,
                        topLeft = Offset(pillLeft, verticalInset),
                        size = Size(segmentWidth, pillHeight),
                        topLeftCornerPx = pillCornerPx,
                    )

                    val rimBrush = Brush.verticalGradient(
                        0.0f to indicatorSpecularTop,
                        0.45f to indicatorHairline,
                        1.0f to indicatorHairline.copy(alpha = indicatorHairline.alpha * 0.5f),
                        startY = verticalInset,
                        endY = verticalInset + pillHeight,
                    )
                    drawStudySquircle(
                        brush = rimBrush,
                        topLeft = Offset(pillLeft + strokePx / 2f, verticalInset + strokePx / 2f),
                        size = Size(
                            width = (segmentWidth - strokePx).coerceAtLeast(0f),
                            height = (pillHeight - strokePx).coerceAtLeast(0f),
                        ),
                        topLeftCornerPx = pillCornerPx,
                        style = Stroke(width = strokePx),
                    )
                }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val interactionSource = remember { MutableInteractionSource() }
                val iconTint by animateColorAsState(
                    targetValue = if (isSelected) palette.accent else palette.inkSecondary,
                    animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
                    label = "navIconTint",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) palette.inkPrimary else palette.inkSecondary,
                    animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
                    label = "navLabelColor",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (isSelected && !reducedMotion) 1.06f else 1.0f,
                    animationSpec = StudyTrackerMotion.SpringDetent.respectingReducedMotion(reducedMotion),
                    label = "navIconScale",
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(shapes.capsule)
                        .tactilePressScale(pressedScale = 0.94f, interactionSource = interactionSource)
                        .semantics { selected = isSelected }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            onSelectTab(tab)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    Text(
                        text = tab.label,
                        style = typography.navLabel,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
