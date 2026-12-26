package com.nibanus.studytracker.feature.timer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.projectEndpoint
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.rubberBandOffset
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Deterministic 12-point elliptical anti-burn-in orbit (`±12.dp` X, `±16.dp` Y). */
private val OLED_ORBIT_POINTS_DP: List<Pair<Float, Float>> = List(12) { idx ->
    val angle = idx * (2.0 * PI / 12.0)
    (12f * cos(angle).toFloat()) to (16f * sin(angle).toFloat())
}

/** 1px reduced-motion micro-drift cycle (`1px` step every `120s`). */
private val OLED_REDUCED_MOTION_PX_LOOP: List<Pair<Float, Float>> = listOf(
    0f to 0f,
    1f to 0f,
    1f to 1f,
    0f to 1f,
)

private val NIGHT_AMBER_BASE: Color = Color(0xFFFFB266)
private val DIM_NEUTRAL_BASE: Color = Color(0xFFF5F7FA)

/**
 * Full-screen Active Focus Mode & Burn-in-Safe Calm OLED Dim surface (03-design-system-ux.md §4.2).
 *
 * - Pure `#000000` OLED ground in dark mode (`#F7F6F3` in light mode); sets `FLAG_KEEP_SCREEN_ON`
 *   while running when `keepScreenOnInFocus = true`.
 * - 1:1 draggable downward collapse with momentum projection + [BackHandler] folding right back
 *   into [LivingChronometerCapsule] via [SharedTransitionScope].
 * - Landscape Desk Clock adaptation (wide horizontal clock + compact trailing rail).
 * - Swiss Minimalist & Chronometer Ring faces + burn-in-safe Calm OLED Dim Mode (auto timeout,
 *   tunable luminance, Night Amber, optional Hide Seconds `1/60Hz`, 12-point minute-rollover
 *   orbital drift, and accidental-tap-safe double-tap / upward-swipe wake).
 * - Zero parent 1Hz recomposition: all ticking is strictly inside leaf chronometer composables.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FocusModeScreen(
    liveTimerState: LiveTimerState,
    todayCommittedTotalMs: Long,
    todayKey: StudyDayKey,
    preferences: UserPreferences,
    clock: MonotonicClock,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    onStartBreak: () -> Unit,
    onFinishBreak: (startNextFocus: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val subjectSlot = subjectColorForSlot(liveTimerState.subjectColorSlot, isDark = palette.isDark)

    val isCalmOledFaceSelected = preferences.activeTimerFace == TimerFaceId.CALM_OLED_DIM
    var isDimMode by remember {
        mutableStateOf(isCalmOledFaceSelected && liveTimerState.isRunning)
    }
    var showWakePrompt by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    // Exit Focus Mode cleanly if timer becomes IDLE (e.g., Countdown completed or stopped from notification).
    LaunchedEffect(liveTimerState.isActive) {
        if (!liveTimerState.isActive) {
            isDimMode = false
            onCollapse()
        }
    }

    // Wake out of Dim Mode automatically if timer is paused externally.
    LaunchedEffect(liveTimerState.isRunning) {
        if (!liveTimerState.isRunning && isDimMode) {
            isDimMode = false
            showWakePrompt = false
        }
    }

    // Auto-engage Calm OLED Dim Mode after configured inactivity while running
    // (or after a short 15s calm idle window when TimerFaceId.CALM_OLED_DIM is selected).
    LaunchedEffect(
        liveTimerState.isRunning,
        preferences.oledDimEnabled,
        preferences.oledDimTimeoutSec,
        isCalmOledFaceSelected,
        interactionNonce,
        isDimMode,
    ) {
        val shouldAutoDim = preferences.oledDimEnabled || isCalmOledFaceSelected
        if (!isDimMode && liveTimerState.isRunning && shouldAutoDim) {
            val timeoutSec = when {
                isCalmOledFaceSelected && !preferences.oledDimEnabled -> 15
                isCalmOledFaceSelected -> minOf(preferences.oledDimTimeoutSec.coerceIn(15, 600), 15)
                else -> preferences.oledDimTimeoutSec.coerceIn(15, 600)
            }
            delay(timeoutSec * 1_000L)
            isDimMode = true
            showWakePrompt = false
        }
    }

    // Auto-hide "Tap again to wake" prompt after 2.5 seconds.
    LaunchedEffect(showWakePrompt) {
        if (showWakePrompt) {
            delay(2_500L)
            showWakePrompt = false
        }
    }

    // Manage Window FLAG_KEEP_SCREEN_ON cleanly while running in Focus Mode.
    DisposableEffect(context, liveTimerState.isRunning, preferences.keepScreenOnInFocus) {
        val window = context.findActivity()?.window
        val shouldKeepOn = liveTimerState.isRunning && preferences.keepScreenOnInFocus
        if (shouldKeepOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Gently lower screen brightness during Calm OLED Dim Mode, always restoring on wake/dispose.
    DisposableEffect(context, isDimMode) {
        val window = context.findActivity()?.window
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (isDimMode && window != null) {
            val lp = window.attributes
            lp.screenBrightness = 0.08f
            window.attributes = lp
        }
        onDispose {
            if (isDimMode && window != null) {
                val lp = window.attributes
                lp.screenBrightness = originalBrightness
                window.attributes = lp
            }
        }
    }

    // System Back always collapses cleanly back to the Living Chronometer Capsule.
    BackHandler {
        isDimMode = false
        showWakePrompt = false
        haptic.sheetSnap()
        onCollapse()
    }

    val targetBackground = when {
        isDimMode || isCalmOledFaceSelected -> palette.pureOledBlack
        palette.isDark -> palette.pureOledBlack
        else -> palette.ground
    }
    val animatedBackground by animateColorAsState(
        targetValue = targetBackground,
        animationSpec = tween(durationMillis = 450, easing = StudyTrackerMotion.DecelerateEasing),
        label = "focusGroundColor",
    )

    val dragOffsetY = remember { Animatable(0f) }
    val collapseThresholdPx = with(density) { 140.dp.toPx() }
    val downVelocityThresholdPx = with(density) { 1100.dp.toPx() }
    val rubberBandDimPx = with(density) { 110.dp.toPx() }

    val morphBoundsSpec = remember(reducedMotion) {
        StudyTrackerMotion.springMorph<Rect>().respectingReducedMotion(reducedMotion)
    }

    val statusText = remember(
        liveTimerState.mode,
        liveTimerState.isBreak,
        liveTimerState.isOvertime,
        liveTimerState.isPaused,
        liveTimerState.pomodoroCycleIndex,
    ) {
        when {
            liveTimerState.isBreak -> "Break · Cycle ${liveTimerState.pomodoroCycleIndex.coerceAtLeast(1)}"
            liveTimerState.isOvertime -> "Overtime · Flow Active"
            liveTimerState.isPaused -> "Paused"
            liveTimerState.mode == TimerMode.POMODORO -> "Pomodoro · Focus ${liveTimerState.pomodoroCycleIndex + 1}"
            liveTimerState.mode == TimerMode.COUNTDOWN -> "Countdown"
            else -> "Stopwatch"
        }
    }

    with(sharedTransitionScope) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = TimerMorphKeys.CONTAINER),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> morphBoundsSpec },
                )
                .pointerInput(isDimMode) {
                    if (isDimMode) return@pointerInput
                    val velocityTracker = VelocityTracker()
                    var rawDragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            interactionNonce++
                            velocityTracker.resetTracking()
                            rawDragY = dragOffsetY.value
                            coroutineScope.launch { dragOffsetY.stop() }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            rawDragY += dragAmount
                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, rawDragY))
                            val mappedY = if (rawDragY >= 0f) {
                                rawDragY
                            } else {
                                rubberBandOffset(rawDragY, rubberBandDimPx)
                            }
                            coroutineScope.launch { dragOffsetY.snapTo(mappedY) }
                        },
                        onDragCancel = {
                            coroutineScope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = StudyTrackerMotion.SpringMorphFlick
                                        .respectingReducedMotion(reducedMotion),
                                )
                            }
                        },
                        onDragEnd = {
                            val velocityY = velocityTracker.calculateVelocity().y
                            val currentY = dragOffsetY.value
                            val projectedY = projectEndpoint(
                                currentPx = currentY,
                                velocityPxPerSec = velocityY,
                                decelRate = 0.998f,
                            )
                            if (projectedY > collapseThresholdPx || velocityY > downVelocityThresholdPx) {
                                haptic.sheetSnap()
                                coroutineScope.launch { dragOffsetY.snapTo(0f) }
                                onCollapse()
                            } else {
                                coroutineScope.launch {
                                    dragOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = StudyTrackerMotion.SpringMorphFlick
                                            .respectingReducedMotion(reducedMotion),
                                        initialVelocity = velocityY,
                                    )
                                }
                            }
                        },
                    )
                }
                .graphicsLayer {
                    val y = dragOffsetY.value
                    translationY = y
                    if (y > 0f && !reducedMotion) {
                        val progress = (y / (collapseThresholdPx * 2.2f)).coerceIn(0f, 1f)
                        val s = 1f - progress * 0.10f
                        scaleX = s
                        scaleY = s
                        clip = true
                        shape = RoundedCornerShape((28f * progress).dp)
                    }
                }
                .background(animatedBackground),
        ) {
            // Interactive Awake Focus Surface
            if (!isDimMode) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    val isLandscapeDesk = maxWidth > maxHeight && maxWidth >= 560.dp

                    if (isLandscapeDesk) {
                        LandscapeDeskClockLayout(
                            liveTimerState = liveTimerState,
                            todayCommittedTotalMs = todayCommittedTotalMs,
                            todayKey = todayKey,
                            preferences = preferences,
                            statusText = statusText,
                            subjectAccent = subjectSlot.accent,
                            subjectContainer = subjectSlot.container,
                            subjectOnContainer = subjectSlot.onContainer,
                            clock = clock,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onCollapse = {
                                haptic.sheetSnap()
                                onCollapse()
                            },
                            onEnterDim = {
                                haptic.subtleTap()
                                isDimMode = true
                                showWakePrompt = false
                            },
                            onTogglePauseResume = {
                                interactionNonce++
                                if (liveTimerState.isRunning) haptic.timerPause() else haptic.timerStart()
                                onTogglePauseResume()
                            },
                            onStop = {
                                haptic.timerStop()
                                onStop()
                            },
                            onStartBreak = {
                                interactionNonce++
                                haptic.modeDetent()
                                onStartBreak()
                            },
                            onFinishBreak = { nextFocus ->
                                interactionNonce++
                                haptic.modeDetent()
                                onFinishBreak(nextFocus)
                            },
                        )
                    } else {
                        PortraitFocusLayout(
                            liveTimerState = liveTimerState,
                            todayCommittedTotalMs = todayCommittedTotalMs,
                            todayKey = todayKey,
                            preferences = preferences,
                            statusText = statusText,
                            subjectAccent = subjectSlot.accent,
                            subjectContainer = subjectSlot.container,
                            subjectOnContainer = subjectSlot.onContainer,
                            clock = clock,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onCollapse = {
                                haptic.sheetSnap()
                                onCollapse()
                            },
                            onEnterDim = {
                                haptic.subtleTap()
                                isDimMode = true
                                showWakePrompt = false
                            },
                            onTogglePauseResume = {
                                interactionNonce++
                                if (liveTimerState.isRunning) haptic.timerPause() else haptic.timerStart()
                                onTogglePauseResume()
                            },
                            onStop = {
                                haptic.timerStop()
                                onStop()
                            },
                            onStartBreak = {
                                interactionNonce++
                                haptic.modeDetent()
                                onStartBreak()
                            },
                            onFinishBreak = { nextFocus ->
                                interactionNonce++
                                haptic.modeDetent()
                                onFinishBreak(nextFocus)
                            },
                        )
                    }
                }
            }

            // Burn-in-Safe Calm OLED Dim Overlay (consumes all taps until double-tap or upward swipe!)
            AnimatedVisibility(
                visible = isDimMode,
                enter = fadeIn(tween(durationMillis = 450, easing = StudyTrackerMotion.DecelerateEasing)),
                exit = fadeOut(tween(durationMillis = 220, easing = StudyTrackerMotion.DecelerateEasing)),
            ) {
                CalmOledDimOverlay(
                    liveTimerState = liveTimerState,
                    preferences = preferences,
                    clock = clock,
                    showWakePrompt = showWakePrompt,
                    onFirstTap = {
                        haptic.subtleTap()
                        showWakePrompt = true
                    },
                    onWake = {
                        haptic.subtleTap()
                        isDimMode = false
                        showWakePrompt = false
                        interactionNonce++
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PortraitFocusLayout(
    liveTimerState: LiveTimerState,
    todayCommittedTotalMs: Long,
    todayKey: StudyDayKey,
    preferences: UserPreferences,
    statusText: String,
    subjectAccent: Color,
    subjectContainer: Color,
    subjectOnContainer: Color,
    clock: MonotonicClock,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onEnterDim: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    onStartBreak: () -> Unit,
    onFinishBreak: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val reducedMotion = LocalPrefersReducedMotion.current
    val timerFace = preferences.activeTimerFace
    val isCalmOledFace = timerFace == TimerFaceId.CALM_OLED_DIM
    val dimClockTint = (if (preferences.oledDimNightAmber) NIGHT_AMBER_BASE else DIM_NEUTRAL_BASE)
        .copy(alpha = (preferences.oledDimLuminance.coerceIn(0.15f, 0.45f) + 0.15f).coerceAtMost(0.65f))
    val morphBoundsSpec = remember(reducedMotion) {
        StudyTrackerMotion.springMorph<Rect>().respectingReducedMotion(reducedMotion)
    }

    val clampedClockDensity = LocalDensity.current.let { d ->
        Density(density = d.density, fontScale = d.fontScale.coerceAtMost(1.15f))
    }

    with(sharedTransitionScope) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: Drag handle + Subject pill + Dim & Collapse actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.hairline),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .tactilePressScale(pressedScale = 0.90f)
                            .semantics { contentDescription = "Collapse to chronometer capsule" }
                            .clickable(role = Role.Button, onClick = onCollapse),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(key = TimerMorphKeys.SUBJECT),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = { _, _ -> morphBoundsSpec },
                            )
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.raised)
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PulsingSubjectDot(
                            color = if (liveTimerState.isPaused) palette.warning else subjectAccent,
                            isPulsing = liveTimerState.isRunning,
                            dotSize = 9.dp,
                        )
                        Text(
                            text = liveTimerState.subjectName.ifBlank { "Focus" },
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .tactilePressScale(pressedScale = 0.90f)
                            .semantics { contentDescription = "Enter Calm OLED Dim mode" }
                            .clickable(role = Role.Button, onClick = onEnterDim),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Centerpiece: Optical Chronometer + Progress + Contextual Break Action
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = if (timerFace == TimerFaceId.CHRONOMETER_RING) {
                        Modifier.size(264.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    if (timerFace == TimerFaceId.CHRONOMETER_RING) {
                        LiveChronometerRingCanvas(
                            liveTimerState = liveTimerState,
                            clock = clock,
                            accentColor = if (liveTimerState.isOvertime) palette.warning else subjectAccent,
                            tickColor = palette.inkSecondary,
                            trackColor = palette.hairline,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    CompositionLocalProvider(LocalDensity provides clampedClockDensity) {
                        LiveSessionClockText(
                            liveTimerState = liveTimerState,
                            clock = clock,
                            style = when (timerFace) {
                                TimerFaceId.CHRONOMETER_RING ->
                                    typography.focusHeroTimer.copy(fontSize = typography.todayHeroTimer.fontSize)
                                TimerFaceId.CALM_OLED_DIM ->
                                    typography.focusHeroTimer.copy(fontWeight = FontWeight.Light)
                                else -> typography.focusHeroTimer
                            },
                            color = when {
                                liveTimerState.isOvertime -> palette.warning
                                isCalmOledFace -> dimClockTint
                                else -> palette.inkPrimary
                            },
                            showSeconds = !(isCalmOledFace && preferences.oledDimHideSeconds),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.sharedElement(
                                sharedContentState = rememberSharedContentState(key = TimerMorphKeys.DIGITS),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = { _, _ -> morphBoundsSpec },
                            ),
                        )
                    }
                }

                // Mode / Cycle / Overtime pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (liveTimerState.isOvertime) {
                                palette.warning.copy(alpha = 0.16f)
                            } else {
                                palette.raised
                            },
                        )
                        .border(
                            width = 0.5.dp,
                            color = if (liveTimerState.isOvertime) palette.warning.copy(alpha = 0.45f) else palette.hairline,
                            shape = RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = statusText,
                        style = typography.label,
                        color = if (liveTimerState.isOvertime) palette.warning else palette.inkSecondary,
                    )
                }

                // Hairline progress bar for Pomodoro / Countdown / Break
                if (liveTimerState.targetDurationMs != null && timerFace != TimerFaceId.CHRONOMETER_RING) {
                    LiveTargetProgressBar(
                        liveTimerState = liveTimerState,
                        clock = clock,
                        activeColor = if (liveTimerState.isOvertime) palette.warning else subjectAccent,
                        trackColor = palette.hairline,
                        modifier = Modifier.widthIn(max = 260.dp),
                    )
                }

                // Today cumulative secondary readout
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Today",
                        style = typography.bodyCompact,
                        color = palette.inkTertiary,
                    )
                    LiveTodayTotalText(
                        baseCommittedTodayMs = todayCommittedTotalMs,
                        todayKey = todayKey,
                        liveTimerState = liveTimerState,
                        clock = clock,
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }

                // Start Break button during Pomodoro Overtime (or Finish Break actions while on Break)
                if (liveTimerState.mode == TimerMode.POMODORO && liveTimerState.isOvertime && !liveTimerState.isBreak) {
                    FocusContextualActionPill(
                        label = "Start Break",
                        accent = subjectAccent,
                        container = subjectContainer,
                        onContainer = subjectOnContainer,
                        onClick = onStartBreak,
                    )
                } else if (liveTimerState.isBreak) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FocusContextualActionPill(
                            label = "Start Next Focus",
                            accent = subjectAccent,
                            container = subjectContainer,
                            onContainer = subjectOnContainer,
                            onClick = { onFinishBreak(true) },
                        )
                        FocusContextualActionPill(
                            label = "End Break",
                            accent = palette.hairline,
                            container = palette.raised,
                            onContainer = palette.inkSecondary,
                            onClick = { onFinishBreak(false) },
                        )
                    }
                }
            }

            // Bottom primary tactile controls: Pause/Resume & Stop
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .sharedElement(
                            sharedContentState = rememberSharedContentState(key = TimerMorphKeys.PRIMARY_ACTION),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> morphBoundsSpec },
                        )
                        .clip(CircleShape)
                        .background(if (liveTimerState.isRunning) subjectContainer else palette.accent)
                        .border(
                            width = 1.dp,
                            color = if (liveTimerState.isRunning) subjectAccent.copy(alpha = 0.55f) else palette.accent,
                            shape = CircleShape,
                        )
                        .tactilePressScale(pressedScale = 0.92f)
                        .semantics {
                            contentDescription = if (liveTimerState.isRunning) "Pause timer" else "Resume timer"
                        }
                        .clickable(role = Role.Button, onClick = onTogglePauseResume),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (liveTimerState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (liveTimerState.isRunning) subjectOnContainer else palette.onAccent,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, CircleShape)
                        .tactilePressScale(pressedScale = 0.92f)
                        .semantics { contentDescription = "Stop and save session" }
                        .clickable(role = Role.Button, onClick = onStop),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LandscapeDeskClockLayout(
    liveTimerState: LiveTimerState,
    todayCommittedTotalMs: Long,
    todayKey: StudyDayKey,
    preferences: UserPreferences,
    statusText: String,
    subjectAccent: Color,
    subjectContainer: Color,
    subjectOnContainer: Color,
    clock: MonotonicClock,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onEnterDim: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    onStartBreak: () -> Unit,
    onFinishBreak: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val reducedMotion = LocalPrefersReducedMotion.current
    val isCalmOledFace = preferences.activeTimerFace == TimerFaceId.CALM_OLED_DIM
    val dimClockTint = (if (preferences.oledDimNightAmber) NIGHT_AMBER_BASE else DIM_NEUTRAL_BASE)
        .copy(alpha = (preferences.oledDimLuminance.coerceIn(0.15f, 0.45f) + 0.15f).coerceAtMost(0.65f))
    val morphBoundsSpec = remember(reducedMotion) {
        StudyTrackerMotion.springMorph<Rect>().respectingReducedMotion(reducedMotion)
    }

    val clampedDeskDensity = LocalDensity.current.let { d ->
        Density(density = d.density, fontScale = d.fontScale.coerceAtMost(1.10f))
    }

    with(sharedTransitionScope) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Wide horizontal Desk Clock focal zone
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = TimerMorphKeys.SUBJECT),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ -> morphBoundsSpec },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PulsingSubjectDot(
                        color = if (liveTimerState.isPaused) palette.warning else subjectAccent,
                        isPulsing = liveTimerState.isRunning,
                        dotSize = 9.dp,
                    )
                    Text(
                        text = liveTimerState.subjectName.ifBlank { "Focus" },
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "·  $statusText",
                        style = typography.bodyCompact,
                        color = if (liveTimerState.isOvertime) palette.warning else palette.inkSecondary,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                CompositionLocalProvider(LocalDensity provides clampedDeskDensity) {
                    LiveSessionClockText(
                        liveTimerState = liveTimerState,
                        clock = clock,
                        style = typography.deskHeroTimer,
                        color = when {
                            liveTimerState.isOvertime -> palette.warning
                            isCalmOledFace -> dimClockTint
                            else -> palette.inkPrimary
                        },
                        showSeconds = !(isCalmOledFace && preferences.oledDimHideSeconds),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(key = TimerMorphKeys.DIGITS),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> morphBoundsSpec },
                        ),
                    )
                }

                if (liveTimerState.targetDurationMs != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LiveTargetProgressBar(
                        liveTimerState = liveTimerState,
                        clock = clock,
                        activeColor = if (liveTimerState.isOvertime) palette.warning else subjectAccent,
                        trackColor = palette.hairline,
                        modifier = Modifier.widthIn(max = 360.dp),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Today",
                            style = typography.bodyCompact,
                            color = palette.inkTertiary,
                        )
                        LiveTodayTotalText(
                            baseCommittedTodayMs = todayCommittedTotalMs,
                            todayKey = todayKey,
                            liveTimerState = liveTimerState,
                            clock = clock,
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }

                    if (liveTimerState.mode == TimerMode.POMODORO && liveTimerState.isOvertime && !liveTimerState.isBreak) {
                        FocusContextualActionPill(
                            label = "Start Break",
                            accent = subjectAccent,
                            container = subjectContainer,
                            onContainer = subjectOnContainer,
                            onClick = onStartBreak,
                        )
                    } else if (liveTimerState.isBreak) {
                        FocusContextualActionPill(
                            label = "Next Focus",
                            accent = subjectAccent,
                            container = subjectContainer,
                            onContainer = subjectOnContainer,
                            onClick = { onFinishBreak(true) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(20.dp))

            // Compact trailing vertical Desk Clock control rail
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .tactilePressScale(pressedScale = 0.90f)
                        .semantics { contentDescription = "Collapse focus mode" }
                        .clickable(role = Role.Button, onClick = onCollapse),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .sharedElement(
                            sharedContentState = rememberSharedContentState(key = TimerMorphKeys.PRIMARY_ACTION),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> morphBoundsSpec },
                        )
                        .clip(CircleShape)
                        .background(if (liveTimerState.isRunning) subjectContainer else palette.accent)
                        .border(
                            width = 1.dp,
                            color = if (liveTimerState.isRunning) subjectAccent.copy(alpha = 0.55f) else palette.accent,
                            shape = CircleShape,
                        )
                        .tactilePressScale(pressedScale = 0.92f)
                        .semantics {
                            contentDescription = if (liveTimerState.isRunning) "Pause timer" else "Resume timer"
                        }
                        .clickable(role = Role.Button, onClick = onTogglePauseResume),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (liveTimerState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (liveTimerState.isRunning) subjectOnContainer else palette.onAccent,
                        modifier = Modifier.size(28.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, CircleShape)
                        .tactilePressScale(pressedScale = 0.92f)
                        .semantics { contentDescription = "Stop and save session" }
                        .clickable(role = Role.Button, onClick = onStop),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .tactilePressScale(pressedScale = 0.90f)
                        .semantics { contentDescription = "Enter Calm OLED Dim mode" }
                        .clickable(role = Role.Button, onClick = onEnterDim),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusContextualActionPill(
    label: String,
    accent: Color,
    container: Color,
    onContainer: Color,
    onClick: () -> Unit,
) {
    val typography = StudyTrackerThemeTokens.typography
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(container)
            .border(0.5.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
            .tactilePressScale(pressedScale = 0.95f)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Coffee,
            contentDescription = null,
            tint = onContainer,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = typography.label,
            color = onContainer,
        )
    }
}

/**
 * Burn-in-safe pure `#000000` Calm OLED Dim Mode overlay.
 *
 * - Deterministic 12-point elliptical orbital drift (`±12.dp` X / `±16.dp` Y) on minute rollovers
 *   via draw-phase [graphicsLayer] (`1px / 120s` under Reduced Motion).
 * - Tunable luminance (`0.15..0.45`) or warm Night Amber tint.
 * - Honors `oledDimHideSeconds` (`HH:MM` 1/60Hz redraws).
 * - Accidental-tap-safe wake: first tap reveals `"Tap again to wake"` for `2.5s`; second tap or
 *   upward swipe wakes cleanly without touching timer controls.
 */
@Composable
private fun CalmOledDimOverlay(
    liveTimerState: LiveTimerState,
    preferences: UserPreferences,
    clock: MonotonicClock,
    showWakePrompt: Boolean,
    onFirstTap: () -> Unit,
    onWake: () -> Unit,
) {
    val typography = StudyTrackerThemeTokens.typography
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current

    val luminance = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f)
    val baseColor = if (preferences.oledDimNightAmber) NIGHT_AMBER_BASE else DIM_NEUTRAL_BASE
    val dimClockColor = baseColor.copy(alpha = luminance)
    val dimSubtleColor = baseColor.copy(alpha = (luminance * 0.72f).coerceIn(0.10f, 0.35f))

    val driftXPx = remember { Animatable(0f) }
    val driftYPx = remember { Animatable(0f) }

    // Deterministic minute-rollover 12-point orbital anti-burn-in drift (draw-phase only)
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            var idx = 0
            while (true) {
                delay(120_000L)
                idx = (idx + 1) % OLED_REDUCED_MOTION_PX_LOOP.size
                val (pxX, pxY) = OLED_REDUCED_MOTION_PX_LOOP[idx]
                driftXPx.snapTo(pxX)
                driftYPx.snapTo(pxY)
            }
        } else {
            var idx = ((clock.currentWallUtcMs() / 60_000L) % OLED_ORBIT_POINTS_DP.size).toInt()
            val (initX, initY) = OLED_ORBIT_POINTS_DP[idx]
            with(density) {
                driftXPx.snapTo(initX.dp.toPx())
                driftYPx.snapTo(initY.dp.toPx())
            }
            while (true) {
                val nowWall = clock.currentWallUtcMs()
                val waitUntilMinuteRollover = (60_000L - (nowWall % 60_000L)).coerceIn(1_000L, 60_000L)
                delay(waitUntilMinuteRollover)
                idx = (idx + 1) % OLED_ORBIT_POINTS_DP.size
                val (targetXDp, targetYDp) = OLED_ORBIT_POINTS_DP[idx]
                val targetXPx = with(density) { targetXDp.dp.toPx() }
                val targetYPx = with(density) { targetYDp.dp.toPx() }
                val driftSpec = tween<Float>(durationMillis = 2_000, easing = LinearEasing)
                launch { driftXPx.animateTo(targetXPx, animationSpec = driftSpec) }
                launch { driftYPx.animateTo(targetYPx, animationSpec = driftSpec) }
            }
        }
    }

    val wakeSwipeThresholdPx = with(density) { 48.dp.toPx() }
    val clampedClockDensity = LocalDensity.current.let { d ->
        Density(density = d.density, fontScale = d.fontScale.coerceAtMost(1.15f))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(showWakePrompt) {
                detectTapGestures(
                    onTap = {
                        if (showWakePrompt) {
                            onWake()
                        } else {
                            onFirstTap()
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                var cumulativeUpDrag = 0f
                var wakeTriggered = false
                detectVerticalDragGestures(
                    onDragStart = {
                        cumulativeUpDrag = 0f
                        wakeTriggered = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        if (!wakeTriggered && dragAmount < 0f) {
                            cumulativeUpDrag += -dragAmount
                            if (cumulativeUpDrag >= wakeSwipeThresholdPx) {
                                wakeTriggered = true
                                onWake()
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                translationX = driftXPx.value
                translationY = driftYPx.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CompositionLocalProvider(LocalDensity provides clampedClockDensity) {
                LiveSessionClockText(
                    liveTimerState = liveTimerState,
                    clock = clock,
                    style = typography.focusHeroTimer,
                    color = dimClockColor,
                    showSeconds = !preferences.oledDimHideSeconds,
                    textAlign = TextAlign.Center,
                )
            }

            Text(
                text = liveTimerState.subjectName.ifBlank { "Focus" },
                style = typography.bodyCompact,
                color = dimSubtleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        AnimatedVisibility(
            visible = showWakePrompt,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp),
        ) {
            Text(
                text = "Tap again to wake",
                style = typography.label,
                color = dimClockColor,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
