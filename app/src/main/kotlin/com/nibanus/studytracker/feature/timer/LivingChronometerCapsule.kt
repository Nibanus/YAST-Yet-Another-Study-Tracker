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
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextOverflow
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
 * Signature floating chronometer capsule hovering `10.dp` above the bottom nav bar inside
 * [FrostedSurface] (`<= 20.dp` blur, G2 squircle, subtle ambient subject glow) whenever a
 * study session or break is active.
 *
 * Consumer craft protections & polish:
 * - Centered top grabber pill signaling 1:1 upward swipe into full-screen [FocusModeScreen].
 * - `600 ms` [HoldToConfirmButton] Stop protection with radial progress ring, progressive haptic
 *   ticks, and gentle `"Hold to stop"` micro-hint on stray single-taps.
 * - Razor-thin `2.dp` bottom live progress hairline for Pomodoro / Countdown / Break sessions.
 * - Isolated leaf 1Hz chronometer ticking via [LiveSessionClockText].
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
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val hazeState = LocalHazeState.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val subjectSlot = StudyTrackerThemeTokens.subjectColorFor(liveTimerState.subjectColorSlot)
    val capsuleShape = shapes.capsule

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

    val ambientGlow = if (liveTimerState.isRunning && !liveTimerState.isBreak) {
        subjectSlot.glow.copy(alpha = if (palette.isDark) 0.24f else 0.16f)
    } else if (liveTimerState.isBreak) {
        palette.positive.copy(alpha = if (palette.isDark) 0.20f else 0.14f)
    } else {
        Color.Transparent
    }

    val morphBoundsSpec = remember(reducedMotion) {
        StudyTrackerMotion.springMorph<Rect>().respectingReducedMotion(reducedMotion)
    }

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
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .height(64.dp)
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
                    contentDescription = "Active timer ${liveTimerState.subjectName}. Tap or swipe up to open Focus Mode."
                }
                .clickable(role = Role.Button) {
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
                    .height(64.dp)
                    .padding(start = 16.dp, end = 6.dp),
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
                            text = liveTimerState.subjectName.ifBlank { "Focus" },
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
                            )
                        }
                    }
                }

                // Isolated leaf 1Hz ticking clock
                LiveSessionClockText(
                    liveTimerState = liveTimerState,
                    clock = clock,
                    style = typography.capsuleTimer,
                    color = if (liveTimerState.isOvertime) palette.warning else palette.inkPrimary,
                    modifier = Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = TimerMorphKeys.DIGITS),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ -> morphBoundsSpec },
                    ),
                )

                // Trailing Pause/Resume (48dp target)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .tactilePressScale(pressedScale = 0.90f)
                        .semantics {
                            contentDescription = if (liveTimerState.isRunning) "Pause timer" else "Resume timer"
                        }
                        .clickable(role = Role.Button) {
                            if (liveTimerState.isRunning) haptic.timerPause() else haptic.timerStart()
                            onTogglePauseResume()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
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

                // Trailing Hold-to-Stop (600ms radial safety ring, 48dp accessible touch box)
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HoldToConfirmButton(
                        onConfirm = onStop,
                        holdDurationMs = DEFAULT_HOLD_CONFIRM_DURATION_MS,
                        size = 38.dp,
                        ringStrokeWidth = 2.5.dp,
                        ringColor = palette.danger,
                        trackColor = palette.danger.copy(alpha = 0.22f),
                        containerColor = palette.interactive.copy(alpha = 0.78f),
                        contentDescription = "Hold to stop and save session",
                        onShortTap = {
                            haptic.subtleTap()
                            showHoldStopHint = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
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
