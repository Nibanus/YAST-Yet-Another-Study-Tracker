package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.DEFAULT_HOLD_CONFIRM_DURATION_MS
import com.nibanus.studytracker.core.designsystem.components.FrostedSurface
import com.nibanus.studytracker.core.designsystem.components.HoldToConfirmButton
import com.nibanus.studytracker.core.designsystem.components.LocalHazeState
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.projectEndpoint
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.rubberBandOffset
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared-element keys linking [LivingChronometerCapsule] <-> [FocusModeScreen]. */
object TimerMorphKeys {
    const val CONTAINER: String = "timer_container"
    const val SUBJECT: String = "timer_subject"
    const val DIGITS: String = "timer_digits"
    const val PRIMARY_ACTION: String = "timer_primary_action"
}

/**
 * Signature floating chronometer capsule hovering `10.dp` above the bottom nav bar (or centered
 * bottom-docked on wide Navigation Rail screens) inside [FrostedSurface] (`<= 20.dp` blur, G2
 * squircle, subtle ambient subject glow) whenever a study session or break is active.
 *
 * Consumer craft, accessibility & font-scale protections:
 * - Centered top grabber pill signaling 1:1 upward swipe into full-screen [FocusModeScreen].
 * - `48.dp` `600 ms` [HoldToConfirmButton] Stop protection (1-tap fallback under TalkBack) with
 *   radial progress ring, progressive haptic ticks, and gentle `"Hold to stop"` micro-hint.
 * - Razor-thin `2.dp` bottom live progress hairline for Pomodoro / Countdown / Break sessions.
 * - Isolated leaf 1Hz chronometer ticking via [LiveSessionClockText] with zero `liveRegion` spam
 *   and clear on-demand TalkBack readout.
 * - `heightIn(min = 64.dp)` + bounded clock font-scale so `1.3×–1.5×` never clips or squeezes buttons.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LivingChronometerCapsule(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onExpandFocusMode: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 420.dp,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val reduceTransparency = StudyTrackerThemeTokens.reduceTransparency
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val hazeState = LocalHazeState.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val subjectSlot = StudyTrackerThemeTokens.subjectColorFor(liveTimerState.subjectColorSlot)
    val capsuleShape = shapes.capsule
    val subjectLabel = liveTimerState.subjectName.ifBlank { "Focus" }

    var showHoldStopHint by remember { mutableStateOf(false) }
    LaunchedEffect(showHoldStopHint) {
        if (showHoldStopHint) {
            delay(1_800L)
            showHoldStopHint = false
        }
    }

    val dragOffsetY = remember { Animatable(0f) }
    val expandThresholdPx = with(density) { 68.dp.toPx() }
    val dismissThresholdPx = with(density) { 64.dp.toPx() }
    val upVelocityThresholdPx = with(density) { 900.dp.toPx() }
    val rubberBandDimPx = with(density) { 96.dp.toPx() }

    val statusBadge: Pair<String, Color>? = when {
        showHoldStopHint -> "HOLD TO STOP" to palette.danger
        liveTimerState.isBreak -> "BREAK" to palette.positive
        liveTimerState.isOvertime -> "OVERTIME" to palette.warning
        liveTimerState.isPaused -> "PAUSED" to palette.warning
        else -> null
    }

    val ambientGlow = when {
        reduceTransparency || reducedMotion -> Color.Transparent
        liveTimerState.isRunning && !liveTimerState.isBreak ->
            subjectSlot.glow.copy(alpha = if (palette.isDark) 0.24f else 0.16f)
        liveTimerState.isBreak ->
            palette.positive.copy(alpha = if (palette.isDark) 0.20f else 0.14f)
        else -> Color.Transparent
    }

    val morphBoundsSpec = remember(reducedMotion) {
        StudyTrackerMotion.springMorph<Rect>().respectingReducedMotion(reducedMotion)
    }

    // Prevent extreme system font scaling from wrapping HH:MM:SS or crushing trailing 48dp controls.
    val capsuleClockDensity = remember(density) {
        Density(density = density.density, fontScale = density.fontScale.coerceAtMost(1.22f))
    }

    val capsuleStateLabel = if (liveTimerState.isBreak) "Break timer" else "Active timer"

    with(sharedTransitionScope) {
        FrostedSurface(
            hazeState = hazeState,
            shape = capsuleShape,
            blurRadius = StudyTrackerThemeTokens.blurRadius,
            borderColor = if (liveTimerState.isPaused) {
                palette.warning.copy(alpha = 0.42f)
            } else {
                palette.hairline
            },
            ambientGlowColor = ambientGlow,
            modifier = modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = TimerMorphKeys.CONTAINER),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> morphBoundsSpec },
                )
                .pointerInput(liveTimerState.isPaused, liveTimerState.isRunning) {
                    val velocityTracker = VelocityTracker()
                    var rawDragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            rawDragY = dragOffsetY.value
                            coroutineScope.launch { dragOffsetY.stop() }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            rawDragY += dragAmount
                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, rawDragY))
                            val mappedY = when {
                                rawDragY < 0f -> rawDragY.coerceAtLeast(-expandThresholdPx * 1.8f)
                                liveTimerState.isPaused -> rawDragY.coerceAtMost(dismissThresholdPx * 1.5f)
                                else -> rubberBandOffset(rawDragY, rubberBandDimPx)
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
                                decelRate = 0.992f,
                            )

                            when {
                                projectedY < -expandThresholdPx || velocityY < -upVelocityThresholdPx -> {
                                    haptic.gestureThreshold()
                                    coroutineScope.launch { dragOffsetY.snapTo(0f) }
                                    onExpandFocusMode()
                                }
                                liveTimerState.isPaused && projectedY > dismissThresholdPx -> {
                                    haptic.timerStop()
                                    coroutineScope.launch { dragOffsetY.snapTo(0f) }
                                    onStop()
                                }
                                else -> {
                                    if (!liveTimerState.isPaused && rawDragY > dismissThresholdPx * 0.75f) {
                                        haptic.actionRejected()
                                    }
                                    coroutineScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = StudyTrackerMotion.SpringMorphFlick
                                                .respectingReducedMotion(reducedMotion),
                                            initialVelocity = velocityY,
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                .graphicsLayer {
                    val y = dragOffsetY.value
                    translationY = y
                    if (y < 0f && !reducedMotion) {
                        val upFraction = (-y / (expandThresholdPx * 2f)).coerceIn(0f, 1f)
                        val s = 1f + upFraction * 0.03f
                        scaleX = s
                        scaleY = s
                    } else if (y > 0f && liveTimerState.isPaused) {
                        val downFraction = (y / (dismissThresholdPx * 1.6f)).coerceIn(0f, 0.45f)
                        alpha = 1f - downFraction
                    }
                }
                .tactilePressScale(pressedScale = 0.985f)
                .semantics {
                    stateDescription = capsuleStateLabel
                }
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Open Focus Mode",
                ) {
                    haptic.subtleTap()
                    onExpandFocusMode()
                },
        ) {
            // Subtle centered top grabber pill hinting swipe-up to Focus Mode
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .size(width = 22.dp, height = 2.5.dp)
                    .clip(shapes.pill)
                    .background(palette.inkTertiary.copy(alpha = 0.36f)),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Subject dot + title + optional status / hold-stop cue
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .sharedElement(
                            sharedContentState = rememberSharedContentState(key = TimerMorphKeys.SUBJECT),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> morphBoundsSpec },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PulsingSubjectDot(
                        color = if (liveTimerState.isPaused) palette.warning else subjectSlot.accent,
                        isPulsing = liveTimerState.isRunning,
                        dotSize = 9.dp,
                    )

                    Column(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = subjectLabel,
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (statusBadge != null) {
                            Text(
                                text = statusBadge.first,
                                style = typography.caption,
                                color = statusBadge.second,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Isolated leaf 1Hz ticking clock (on-demand spoken duration, zero liveRegion spam)
                CompositionLocalProvider(LocalDensity provides capsuleClockDensity) {
                    LiveSessionClockText(
                        liveTimerState = liveTimerState,
                        clock = clock,
                        style = typography.capsuleTimer,
                        color = if (liveTimerState.isOvertime) palette.warning else palette.inkPrimary,
                        includeSubjectInSemantics = false,
                        modifier = Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(key = TimerMorphKeys.DIGITS),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> morphBoundsSpec },
                        ),
                    )
                }

                // Trailing Pause/Resume (48dp accessible hit target)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .tactilePressScale(pressedScale = 0.90f)
                        .semantics {
                            contentDescription = if (liveTimerState.isRunning) {
                                "Pause $subjectLabel timer"
                            } else {
                                "Resume $subjectLabel timer"
                            }
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (liveTimerState.isRunning) "Pause timer" else "Resume timer",
                        ) {
                            if (liveTimerState.isRunning) haptic.timerPause() else haptic.timerStart()
                            onTogglePauseResume()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(key = TimerMorphKeys.PRIMARY_ACTION),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = { _, _ -> morphBoundsSpec },
                            )
                            .clip(CircleShape)
                            .background(
                                if (liveTimerState.isRunning) {
                                    subjectSlot.container
                                } else {
                                    palette.accent
                                },
                            )
                            .border(
                                width = 0.5.dp,
                                color = if (liveTimerState.isRunning) subjectSlot.accent.copy(alpha = 0.45f) else palette.accent,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (liveTimerState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (liveTimerState.isRunning) subjectSlot.onContainer else palette.onAccent,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                // Trailing Hold-to-Stop (true 48dp accessible touch box with 600ms radial safety ring)
                HoldToConfirmButton(
                    onConfirm = onStop,
                    holdDurationMs = DEFAULT_HOLD_CONFIRM_DURATION_MS,
                    size = 48.dp,
                    ringStrokeWidth = 2.5.dp,
                    ringColor = palette.danger,
                    trackColor = palette.danger.copy(alpha = 0.22f),
                    containerColor = if (reduceTransparency) {
                        palette.interactive
                    } else {
                        palette.interactive.copy(alpha = 0.78f)
                    },
                    contentDescription = "Hold to stop and save $subjectLabel session",
                    onShortTap = {
                        haptic.subtleTap()
                        showHoldStopHint = true
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Razor-thin bottom Pomodoro / Countdown / Break progress hairline
            if (liveTimerState.targetDurationMs != null && liveTimerState.targetDurationMs!! > 0L) {
                LiveTargetProgressBar(
                    liveTimerState = liveTimerState,
                    clock = clock,
                    activeColor = when {
                        liveTimerState.isBreak -> palette.positive
                        liveTimerState.isOvertime -> palette.warning
                        else -> subjectSlot.accent
                    },
                    trackColor = palette.hairline.copy(alpha = 0.45f),
                    height = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
            }
        }
    }
}
