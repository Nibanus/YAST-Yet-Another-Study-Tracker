package com.nibanus.studytracker.core.designsystem.components

import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.HapticThrottle
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.haptics.SCRUB_HAPTIC_MIN_INTERVAL_MS
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Default hold duration (`600 ms`) protecting long sessions from stray 1-tap stops. */
const val DEFAULT_HOLD_CONFIRM_DURATION_MS: Long = 600L

/** Default rising haptic progress milestones during a hold-to-confirm gesture. */
val DEFAULT_HOLD_HAPTIC_THRESHOLDS: FloatArray = floatArrayOf(0.25f, 0.50f, 0.75f)

/**
 * Pure milestone helper returning the highest index in [thresholds] reached by [progress],
 * or `-1` if [progress] has not yet crossed the first milestone.
 */
fun computeHoldMilestoneIndex(
    progress: Float,
    thresholds: FloatArray = DEFAULT_HOLD_HAPTIC_THRESHOLDS,
): Int {
    if (progress.isNaN() || progress <= 0f) return -1
    var highest = -1
    for (i in thresholds.indices) {
        if (progress >= thresholds[i]) highest = i
    }
    return highest
}

/**
 * Tactile hold-to-confirm safety button with a `600 ms` radial progress ring, progressive
 * `>= 24 ms`-throttled [HapticEngine.holdTick] tension cues, and a decisive
 * [HapticEngine.timerStop] completion thud.
 *
 * - Protects multi-hour study sessions from accidental single-tap termination on both
 *   `LivingChronometerCapsule` and `FocusModeScreen`.
 * - Releasing early snaps the ring smoothly back via [StudyTrackerMotion.SpringSettle] and
 *   invokes [onShortTap] so callers can display an unobtrusive `"Hold to stop"` inline cue.
 * - **Accessibility Guard:** When Android Touch Exploration (TalkBack / Switch Access) is
 *   enabled, automatically permits single-tap confirmation so assistive-tech users are never
 *   blocked by a timed press-and-hold gesture.
 */
@Composable
fun HoldToConfirmButton(
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Long = DEFAULT_HOLD_CONFIRM_DURATION_MS,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    ringStrokeWidth: Dp = 3.dp,
    ringColor: Color = StudyTrackerThemeTokens.palette.danger,
    trackColor: Color = ringColor.copy(alpha = 0.18f),
    containerColor: Color = StudyTrackerThemeTokens.palette.interactive,
    contentDescription: String = "Hold to confirm",
    onShortTap: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val hapticEngine = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val scope = rememberCoroutineScope()

    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnShortTap by rememberUpdatedState(onShortTap)
    val safeDurationMs = holdDurationMs.coerceIn(150L, 3_000L)

    val touchExplorationEnabled = rememberIsTouchExplorationEnabled()

    val holdProgress = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(1f) }
    val hapticThrottle = remember { HapticThrottle(SCRUB_HAPTIC_MIN_INTERVAL_MS) }
    var lastMilestone by remember { mutableStateOf(-1) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            holdProgress.snapTo(0f)
            scaleAnim.snapTo(1f)
            lastMilestone = -1
        }
    }

    val gestureModifier = when {
        !enabled -> Modifier
        touchExplorationEnabled -> Modifier.clickable(
            role = Role.Button,
            onClick = {
                hapticEngine.timerStop()
                currentOnConfirm()
            },
        )
        else -> Modifier.pointerInput(safeDurationMs, reducedMotion) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                lastMilestone = -1
                hapticThrottle.reset()
                var confirmed = false

                val progressJob = scope.launch {
                    try {
                        if (!reducedMotion) {
                            launch {
                                scaleAnim.animateTo(0.94f, StudyTrackerMotion.SpringPress)
                            }
                        }
                        holdProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = safeDurationMs.toInt(),
                                easing = LinearEasing,
                            ),
                        ) {
                            val milestone = computeHoldMilestoneIndex(value)
                            if (milestone > lastMilestone) {
                                lastMilestone = milestone
                                if (hapticThrottle.tryAcquire(SystemClock.elapsedRealtime())) {
                                    hapticEngine.holdTick(value)
                                }
                            }
                        }
                        confirmed = true
                        hapticEngine.timerStop()
                        if (!reducedMotion) {
                            scaleAnim.animateTo(1.04f, StudyTrackerMotion.SpringPress)
                            scaleAnim.animateTo(1.0f, StudyTrackerMotion.SpringSettle)
                        }
                        currentOnConfirm()
                        holdProgress.snapTo(0f)
                    } catch (_: CancellationException) {
                        // Released or cancelled before reaching 100%.
                    }
                }

                val up = waitForUpOrCancellation()
                if (!confirmed) {
                    progressJob.cancel()
                    val reached = holdProgress.value
                    scope.launch {
                        holdProgress.animateTo(0f, StudyTrackerMotion.SpringSettle)
                    }
                    if (!reducedMotion) {
                        scope.launch {
                            scaleAnim.animateTo(1f, StudyTrackerMotion.SpringSettle)
                        }
                    }
                    if (up != null && reached < 0.95f) {
                        currentOnShortTap?.invoke()
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(containerColor)
            .drawWithCache {
                val strokePx = ringStrokeWidth.toPx().coerceAtLeast(1.5f)
                val inset = strokePx / 2f
                val arcSize = Size(
                    width = (this.size.width - strokePx).coerceAtLeast(0f),
                    height = (this.size.height - strokePx).coerceAtLeast(0f),
                )
                val topLeft = Offset(inset, inset)
                val trackStroke = Stroke(width = strokePx)
                val progressStroke = Stroke(width = strokePx, cap = StrokeCap.Round)

                onDrawWithContent {
                    drawContent()
                    val progress = holdProgress.value
                    if (progress > 0.005f) {
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = trackStroke,
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = progressStroke,
                        )
                    }
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .then(gestureModifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun rememberIsTouchExplorationEnabled(): Boolean {
    if (LocalInspectionMode.current) return false
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.getSystemService(AccessibilityManager::class.java)
                ?.isTouchExplorationEnabled == true
        }.getOrDefault(false)
    }
}
