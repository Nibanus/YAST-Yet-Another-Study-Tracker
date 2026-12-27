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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircleOutline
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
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
import com.nibanus.studytracker.feature.habits.HabitsScreen
import com.nibanus.studytracker.feature.habits.HabitsViewModel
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
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

enum class AppTab(
    val label: String,
    val icon: ImageVector,
) {
    TODAY("Today", Icons.Rounded.Timer),
    HABITS("Habits", Icons.Rounded.CheckCircleOutline),
    TIMELINE("Timeline", Icons.Rounded.ViewTimeline),
    INSIGHTS("Insights", Icons.Rounded.BarChart),
    STUDIO("Studio", Icons.Rounded.Tune),
}

private val FLOATING_RAIL_WIDTH = 80.dp
private val FLOATING_RAIL_OUTER_MARGIN = 12.dp
private val FLOATING_RAIL_CONTENT_START_CLEARANCE = 100.dp

/**
 * Root 5-tab adaptive application shell (`03-design-system-ux.md` §3.1) hosting:
 * - **Compact width (`< 600.dp`):** sleek Satin-Glass [FloatingBottomNavBar] (`58.dp` min height,
 *   draw-phase sliding `SpringDetent` pill) + [LivingChronometerCapsule] `8.dp` above.
 * - **Medium/Expanded width (`>= 600.dp`):** Satin-Glass [FloatingNavigationRail] docked on the
 *   start edge, bottom-centered [LivingChronometerCapsule] (`widthIn(max = 460.dp)`), and gracefully
 *   centered content (`widthIn(max = 840.dp)`, or `1180.dp` for Studio side-by-side split view).
 * - [SharedTransitionLayout] seamlessly morphing [LivingChronometerCapsule] <-> [FocusModeScreen].
 * - Contextual Android 13+ `POST_NOTIFICATIONS` request triggered ONLY on the user's first tap of Start.
 * - Strict tab-scoped state collection: collects ONLY `todayUiState` & `liveTimerState` at root;
 *   `Habits`, `Timeline`, `Insights`, and `Studio` collect their ViewModels strictly inside their
 *   active tab routes so Today interactions NEVER trigger background cross-tab recompositions.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainAppShell(
    timerEvents: SharedFlow<TimerEvent>,
    onFocusModeExpandedChanged: (Boolean) -> Unit,
    todayViewModel: TodayViewModel = hiltViewModel(),
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val context = LocalContext.current

    val todayUiState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val liveTimerState by todayViewModel.liveTimerState.collectAsStateWithLifecycle()

    val selectedTabState = rememberSaveable { mutableStateOf(AppTab.TODAY) }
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
                is TimerEvent.DayBoundarySplit,
                is TimerEvent.WarningBeforeEnd,
                -> Unit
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

    val capsuleEnter = remember(reducedMotion) {
        if (reducedMotion) {
            fadeIn(tween(150, easing = StudyTrackerMotion.DecelerateEasing))
        } else {
            slideInVertically(initialOffsetY = { it / 2 }) +
                fadeIn(tween(180, easing = StudyTrackerMotion.DecelerateEasing))
        }
    }
    val capsuleExit = remember(reducedMotion) {
        if (reducedMotion) {
            fadeOut(tween(120, easing = StudyTrackerMotion.DecelerateEasing))
        } else {
            slideOutVertically(targetOffsetY = { it / 2 }) +
                fadeOut(tween(140, easing = StudyTrackerMotion.DecelerateEasing))
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        RootBackgroundLayer(
            wallpaperPath = todayUiState.preferences.wallpaperPath,
            scrimAlpha = todayUiState.preferences.wallpaperScrimAlpha,
            groundColor = palette.ground,
            modifier = Modifier.fillMaxSize(),
        )

        val adaptiveLayout = remember(maxWidth, maxHeight) {
            computeStudyAdaptiveLayout(maxWidth = maxWidth, maxHeight = maxHeight)
        }

        // Dynamic bottom scroll clearance so list items never hide behind floating chrome.
        val bottomChromeClearance = when {
            adaptiveLayout.useNavigationRail -> if (liveTimerState.isActive) 96.dp else 32.dp
            else -> if (liveTimerState.isActive) 152.dp else 92.dp
        }

        CompositionLocalProvider(LocalStudyAdaptiveLayout provides adaptiveLayout) {
            SharedTransitionLayout(
                modifier = Modifier.fillMaxSize(),
            ) {
                AnimatedContent(
                    targetState = isFocusModeExpanded && liveTimerState.isActive,
                    transitionSpec = {
                        val enterMs = if (reducedMotion) 140 else 220
                        val exitMs = if (reducedMotion) 120 else 180
                        fadeIn(tween(enterMs, easing = StudyTrackerMotion.DecelerateEasing)) togetherWith
                            fadeOut(tween(exitMs, easing = StudyTrackerMotion.DecelerateEasing))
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
                        // Lazily warm visited tabs (starts with ONLY selectedTab on cold start)
                        // and keep visited tab trees measured & RenderNode-cached in place:
                        // toggling selectedTabState runs ONLY placement (< 1 ms, zero recompose,
                        // zero re-measure!).
                        val visitedTabs = remember { mutableStateListOf(selectedTabState.value) }
                        val selectTab: (AppTab) -> Unit = remember {
                            { tab ->
                                if (tab !in visitedTabs) {
                                    visitedTabs.add(tab)
                                }
                                selectedTabState.value = tab
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            // Main content pane (zero full-screen offscreen hazeSource capture;
                            // single ground fill already painted on the root BoxWithConstraints).
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (adaptiveLayout.useNavigationRail) {
                                            Modifier
                                                .displayCutoutPadding()
                                                .padding(start = FLOATING_RAIL_CONTENT_START_CLEARANCE)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                visitedTabs.forEach { tab ->
                                    key(tab) {
                                        val isVisibleProvider = remember(tab) {
                                            { selectedTabState.value == tab }
                                        }
                                        val tabMaxWidth = if (tab == AppTab.STUDIO) {
                                            adaptiveLayout.studioContentMaxWidth
                                        } else {
                                            adaptiveLayout.contentMaxWidth
                                        }
                                        Box(
                                            modifier = Modifier
                                                .tabVisibility(visibleProvider = isVisibleProvider)
                                                .graphicsLayer()
                                                .fillMaxHeight()
                                                .then(
                                                    if (tabMaxWidth != Dp.Unspecified) {
                                                        Modifier.widthIn(max = tabMaxWidth)
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .fillMaxWidth(),
                                        ) {
                                            when (tab) {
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

                                                AppTab.HABITS -> HabitsTabRoute(
                                                    isActiveProvider = isVisibleProvider,
                                                    bottomContentPadding = bottomChromeClearance,
                                                )

                                                AppTab.TIMELINE -> TimelineTabRoute(
                                                    isActiveProvider = isVisibleProvider,
                                                    bottomContentPadding = bottomChromeClearance,
                                                )

                                                AppTab.INSIGHTS -> InsightsTabRoute(
                                                    isActiveProvider = isVisibleProvider,
                                                    bottomContentPadding = bottomChromeClearance,
                                                )

                                                AppTab.STUDIO -> StudioTabRoute(
                                                    isActiveProvider = isVisibleProvider,
                                                    bottomContentPadding = bottomChromeClearance,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (adaptiveLayout.useNavigationRail) {
                                // Medium / Expanded (>= 600.dp): Sleek frosted Floating Navigation Rail on start edge
                                FloatingNavigationRail(
                                    selectedTabProvider = { selectedTabState.value },
                                    isCompactHeight = adaptiveLayout.isCompactHeight,
                                    onSelectTab = selectTab,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .displayCutoutPadding()
                                        .padding(start = FLOATING_RAIL_OUTER_MARGIN, top = 8.dp, bottom = 8.dp),
                                )

                                // Bottom-centered Snackbar + LivingChronometerCapsule (max 460.dp) aligned to content pane
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .displayCutoutPadding()
                                        .padding(start = FLOATING_RAIL_CONTENT_START_CLEARANCE)
                                        .navigationBarsPadding()
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SnackbarHost(
                                        hostState = snackbarHostState,
                                        modifier = Modifier.widthIn(max = adaptiveLayout.capsuleMaxWidth),
                                    ) { data ->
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
                                        enter = capsuleEnter,
                                        exit = capsuleExit,
                                    ) {
                                        LivingChronometerCapsule(
                                            liveTimerState = liveTimerState,
                                            clock = todayViewModel.clock,
                                            sharedTransitionScope = this@SharedTransitionLayout,
                                            animatedVisibilityScope = this@AnimatedContent,
                                            onExpandFocusMode = { isFocusModeExpanded = true },
                                            onTogglePauseResume = todayViewModel::toggleActivePauseResume,
                                            onStop = { todayViewModel.stopActiveTimer() },
                                            maxWidth = adaptiveLayout.capsuleMaxWidth,
                                        )
                                    }
                                }
                            } else {
                                // Compact (< 600.dp): Snackbar -> LivingChronometerCapsule (8dp gap) -> FloatingBottomNavBar
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                        enter = capsuleEnter,
                                        exit = capsuleExit,
                                    ) {
                                        LivingChronometerCapsule(
                                            liveTimerState = liveTimerState,
                                            clock = todayViewModel.clock,
                                            sharedTransitionScope = this@SharedTransitionLayout,
                                            animatedVisibilityScope = this@AnimatedContent,
                                            onExpandFocusMode = { isFocusModeExpanded = true },
                                            onTogglePauseResume = todayViewModel::toggleActivePauseResume,
                                            onStop = { todayViewModel.stopActiveTimer() },
                                            maxWidth = adaptiveLayout.capsuleMaxWidth,
                                        )
                                    }

                                    FloatingBottomNavBar(
                                        selectedTabProvider = { selectedTabState.value },
                                        onSelectTab = selectTab,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * True placement-only tab visibility: measures the tab once (keeping `LazyColumn` / `HorizontalPager`
 * measurement caches warm!) and reads [visibleProvider] strictly inside the placement block so
 * toggling tabs skips BOTH recomposition and re-measurement (`< 1 ms` warm switches), with zero
 * draw and zero hit-testing when hidden.
 */
private fun Modifier.tabVisibility(visibleProvider: () -> Boolean): Modifier =
    this.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (visibleProvider()) {
                placeable.place(0, 0)
            }
        }
    }

/**
 * Collects a [StateFlow] strictly while [isActiveProvider] returns `true` and lifecycle is
 * `STARTED`, holding the last rendered snapshot while hidden so background DB/timer writes never
 * recompose off-screen tabs — and never reading `selectedTab` during composition.
 */
@Composable
private fun <T> StateFlow<T>.collectAsStateWhileActive(
    isActiveProvider: () -> Boolean,
): State<T> {
    val state = remember(this) { mutableStateOf(value) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(this, lifecycleOwner) {
        snapshotFlow { isActiveProvider() }
            .distinctUntilChanged()
            .collectLatest { active ->
                if (!active) return@collectLatest
                lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    collect { state.value = it }
                }
            }
    }
    return state
}

/**
 * Tab-scoped routes that collect each feature ViewModel strictly while that tab is visible,
 * eliminating background Room/analytics recompositions when the user is on Today while staying
 * warm in composition and measurement for `< 1 ms` tab returns.
 */
@Composable
private fun HabitsTabRoute(
    isActiveProvider: () -> Boolean,
    bottomContentPadding: Dp,
    habitsViewModel: HabitsViewModel = hiltViewModel(),
) {
    val habitsUiState by habitsViewModel.uiState.collectAsStateWhileActive(isActiveProvider)
    HabitsScreen(
        uiState = habitsUiState,
        bottomContentPadding = bottomContentPadding,
        viewModel = habitsViewModel,
    )
}

@Composable
private fun TimelineTabRoute(
    isActiveProvider: () -> Boolean,
    bottomContentPadding: Dp,
    timelineViewModel: TimelineViewModel = hiltViewModel(),
) {
    val timelineUiState by timelineViewModel.uiState.collectAsStateWhileActive(isActiveProvider)
    TimelineScreen(
        uiState = timelineUiState,
        bottomContentPadding = bottomContentPadding,
        viewModel = timelineViewModel,
    )
}

@Composable
private fun InsightsTabRoute(
    isActiveProvider: () -> Boolean,
    bottomContentPadding: Dp,
    insightsViewModel: InsightsViewModel = hiltViewModel(),
) {
    val insightsUiState by insightsViewModel.uiState.collectAsStateWhileActive(isActiveProvider)
    InsightsScreen(
        uiState = insightsUiState,
        bottomContentPadding = bottomContentPadding,
        viewModel = insightsViewModel,
    )
}

@Composable
private fun StudioTabRoute(
    isActiveProvider: () -> Boolean,
    bottomContentPadding: Dp,
    studioViewModel: StudioViewModel = hiltViewModel(),
) {
    val studioPrefs by studioViewModel.preferences.collectAsStateWhileActive(isActiveProvider)
    val studioUiState by studioViewModel.uiState.collectAsStateWhileActive(isActiveProvider)
    StudioScreen(
        preferences = studioPrefs,
        bottomContentPadding = bottomContentPadding,
        onAppearanceModeChange = studioViewModel::setAppearanceMode,
        onApplyStarterTheme = studioViewModel::applyStarterTheme,
        onDynamicColorChange = studioViewModel::setDynamicColorEnabled,
        onReduceTransparencyChange = studioViewModel::setReduceTransparency,
        onHapticsChange = studioViewModel::setHapticsEnabled,
        onTimerFaceChange = studioViewModel::setActiveTimerFace,
        viewModel = studioViewModel,
        uiStateOverride = studioUiState,
    )
}

/**
 * Bounded floating 5-tab navigation dock rendered inside an isolated [Modifier.graphicsLayer]
 * `RenderNode` + Satin Glass [FrostedSurface] (`58.dp` min height, `>= 48.dp` hit targets) with
 * a zero-allocation `drawWithCache` sliding [StudyTrackerMotion.SpringDetent] pill indicator.
 */
@Composable
private fun FloatingBottomNavBar(
    selectedTabProvider: () -> AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedTab = selectedTabProvider()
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
    val navBarLabelStyle = remember(typography.navLabel) {
        typography.navLabel.copy(
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.sp,
        )
    }

    FrostedSurface(
        hazeState = hazeState,
        shape = shapes.dock,
        blurRadius = StudyTrackerThemeTokens.blurRadius,
        shadowElevation = 0.dp,
        modifier = modifier
            .graphicsLayer()
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .heightIn(min = 58.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .selectableGroup()
                .drawWithCache {
                    val count = tabs.size
                    val horizontalInset = 5.dp.toPx()
                    val verticalInset = 4.dp.toPx()
                    val usableWidth = (size.width - horizontalInset * 2f).coerceAtLeast(0f)
                    val segmentWidth = if (count > 0) usableWidth / count else 0f
                    val pillHeight = (size.height - verticalInset * 2f).coerceAtLeast(0f)
                    val maxCorner = (minOf(segmentWidth, pillHeight) / 2f).coerceAtLeast(0f)
                    val minCorner = minOf(14.dp.toPx(), maxCorner)
                    val pillCornerPx = (shapes.dockCornerDp.toPx() - verticalInset)
                        .coerceIn(minCorner, maxCorner)
                    val strokePx = 0.5.dp.toPx()
                    val strokeStyle = Stroke(width = strokePx)
                    val pillSize = Size(segmentWidth, pillHeight)
                    val strokeSize = Size(
                        width = (segmentWidth - strokePx).coerceAtLeast(0f),
                        height = (pillHeight - strokePx).coerceAtLeast(0f),
                    )
                    val rimBrush = Brush.verticalGradient(
                        0.0f to indicatorSpecularTop,
                        0.45f to indicatorHairline,
                        1.0f to indicatorHairline.copy(alpha = indicatorHairline.alpha * 0.5f),
                        startY = verticalInset,
                        endY = verticalInset + pillHeight,
                    )

                    onDrawBehind {
                        if (segmentWidth <= 0f || pillHeight <= 0f) return@onDrawBehind
                        val pillLeft = horizontalInset + (animatedIndex.value * segmentWidth)
                            .coerceIn(0f, (usableWidth - segmentWidth).coerceAtLeast(0f))

                        drawStudySquircle(
                            color = indicatorFill,
                            topLeft = Offset(pillLeft, verticalInset),
                            size = pillSize,
                            topLeftCornerPx = pillCornerPx,
                        )
                        drawStudySquircle(
                            brush = rimBrush,
                            topLeft = Offset(pillLeft + strokePx / 2f, verticalInset + strokePx / 2f),
                            size = strokeSize,
                            topLeftCornerPx = pillCornerPx,
                            style = strokeStyle,
                        )
                    }
                }
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val interactionSource = remember { MutableInteractionSource() }
                val iconTint = if (isSelected) palette.accent else palette.inkSecondary
                val labelColor = if (isSelected) palette.inkPrimary else palette.inkSecondary

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .clip(shapes.capsule)
                        .tactilePressScale(pressedScale = 0.94f, interactionSource = interactionSource)
                        .semantics {
                            selected = isSelected
                            contentDescription = tab.label
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            onSelectTab(tab)
                        }
                        .padding(horizontal = 1.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = tab.label,
                        style = navBarLabelStyle,
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Sleek Satin-Glass Floating Navigation Rail for Medium/Expanded viewports (`>= 600.dp`) inside
 * an isolated [Modifier.graphicsLayer] `RenderNode` with zero-allocation `drawWithCache` pill.
 */
@Composable
private fun FloatingNavigationRail(
    selectedTabProvider: () -> AppTab,
    isCompactHeight: Boolean,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedTab = selectedTabProvider()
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
    val itemMinHeight = if (isCompactHeight) 48.dp else 56.dp
    val railLabelStyle = remember(typography.navLabel) {
        typography.navLabel.copy(
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.sp,
        )
    }

    FrostedSurface(
        hazeState = hazeState,
        shape = shapes.dock,
        blurRadius = StudyTrackerThemeTokens.blurRadius,
        shadowElevation = 0.dp,
        modifier = modifier
            .graphicsLayer()
            .width(FLOATING_RAIL_WIDTH),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .selectableGroup()
                .drawWithCache {
                    val count = tabs.size
                    val horizontalInset = 6.dp.toPx()
                    val verticalInset = 6.dp.toPx()
                    val usableHeight = (size.height - verticalInset * 2f).coerceAtLeast(0f)
                    val segmentHeight = if (count > 0) usableHeight / count else 0f
                    val pillWidth = (size.width - horizontalInset * 2f).coerceAtLeast(0f)
                    val maxCorner = (minOf(pillWidth, segmentHeight) / 2f).coerceAtLeast(0f)
                    val minCorner = minOf(14.dp.toPx(), maxCorner)
                    val pillCornerPx = (shapes.dockCornerDp.toPx() - horizontalInset)
                        .coerceIn(minCorner, maxCorner)
                    val strokePx = 0.5.dp.toPx()
                    val strokeStyle = Stroke(width = strokePx)
                    val pillSize = Size(pillWidth, segmentHeight)
                    val strokeSize = Size(
                        width = (pillWidth - strokePx).coerceAtLeast(0f),
                        height = (segmentHeight - strokePx).coerceAtLeast(0f),
                    )
                    val rimBrush = Brush.verticalGradient(
                        0.0f to indicatorSpecularTop,
                        0.45f to indicatorHairline,
                        1.0f to indicatorHairline.copy(alpha = indicatorHairline.alpha * 0.5f),
                        startY = 0f,
                        endY = segmentHeight,
                    )

                    onDrawBehind {
                        if (pillWidth <= 0f || segmentHeight <= 0f) return@onDrawBehind
                        val pillTop = verticalInset + (animatedIndex.value * segmentHeight)
                            .coerceIn(0f, (usableHeight - segmentHeight).coerceAtLeast(0f))

                        translate(left = horizontalInset, top = pillTop) {
                            drawStudySquircle(
                                color = indicatorFill,
                                topLeft = Offset.Zero,
                                size = pillSize,
                                topLeftCornerPx = pillCornerPx,
                            )
                            drawStudySquircle(
                                brush = rimBrush,
                                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                size = strokeSize,
                                topLeftCornerPx = pillCornerPx,
                                style = strokeStyle,
                            )
                        }
                    }
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val interactionSource = remember { MutableInteractionSource() }
                val iconTint = if (isSelected) palette.accent else palette.inkSecondary
                val labelColor = if (isSelected) palette.inkPrimary else palette.inkSecondary

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = itemMinHeight)
                        .clip(shapes.control)
                        .tactilePressScale(pressedScale = 0.94f, interactionSource = interactionSource)
                        .semantics {
                            selected = isSelected
                            contentDescription = tab.label
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            onSelectTab(tab)
                        }
                        .padding(horizontal = 2.dp, vertical = if (isCompactHeight) 4.dp else 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = tab.label,
                        style = railLabelStyle,
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
