package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.TabularFormattedText
import com.nibanus.studytracker.core.designsystem.components.TabularTimerText
import com.nibanus.studytracker.core.designsystem.components.formatElapsedMillis
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Pure leaf monotonic tick state.
 *
 * Isolates all 1Hz (or 1/60Hz when [showSeconds] is `false`) timer updates strictly inside leaf
 * composables so parent screens (`TodayScreen`, `MainShell`, `FocusModeScreen`, `SubjectRow`)
 * NEVER recompose on timer ticks.
 */
@Composable
private fun rememberBoundaryAlignedTickMs(
    isTicking: Boolean,
    showSeconds: Boolean,
    clock: MonotonicClock,
    key: Any,
    nextBoundaryDelayMs: (nowElapsedMs: Long) -> Long,
): State<Long> = produceState(
    initialValue = clock.elapsedRealtimeMs(),
    key1 = isTicking,
    key2 = showSeconds,
    key3 = key,
) {
    val initialNow = clock.elapsedRealtimeMs()
    value = initialNow
    if (!isTicking) return@produceState

    val minDelay = if (showSeconds) 50L else 250L
    val maxDelay = if (showSeconds) 1_000L else 60_000L
    while (true) {
        val waitMs = nextBoundaryDelayMs(value).coerceIn(minDelay, maxDelay)
        delay(waitMs)
        value = clock.elapsedRealtimeMs()
    }
}

private fun countUpNextDelayMs(currentMs: Long, showSeconds: Boolean): Long {
    val step = if (showSeconds) 1_000L else 60_000L
    val remainder = currentMs.coerceAtLeast(0L) % step
    return (step - remainder) + if (showSeconds) 16L else 50L
}

private fun countDownNextDelayMs(remainingMs: Long, showSeconds: Boolean): Long {
    val clamped = remainingMs.coerceAtLeast(0L)
    if (clamped == 0L) return if (showSeconds) 500L else 5_000L
    val step = if (showSeconds) 1_000L else 60_000L
    val remainder = ((clamped - 1L) % step) + 1L
    return remainder + if (showSeconds) 16L else 50L
}

private fun formatLiveSessionClock(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
    showSeconds: Boolean,
    alwaysShowHoursForStopwatch: Boolean,
): String {
    if (!liveTimerState.isActive) {
        return formatElapsedMillis(
            elapsedMs = 0L,
            showSeconds = showSeconds,
            alwaysShowHours = alwaysShowHoursForStopwatch,
        )
    }

    if (liveTimerState.isOvertime && !liveTimerState.isBreak) {
        val overtimeMs = liveTimerState.computeOvertimeMs(nowElapsedMs)
        val formatted = formatElapsedMillis(
            elapsedMs = overtimeMs,
            showSeconds = showSeconds,
            alwaysShowHours = false,
        )
        return "+$formatted"
    }

    val isCountdownPhase = liveTimerState.isBreak ||
        ((liveTimerState.mode == TimerMode.POMODORO || liveTimerState.mode == TimerMode.COUNTDOWN) &&
            liveTimerState.targetDurationMs != null)

    if (isCountdownPhase) {
        val remainingMs = liveTimerState.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
        val displayMs = if (showSeconds && remainingMs > 0L) {
            ((remainingMs + 999L) / 1_000L) * 1_000L
        } else {
            remainingMs
        }
        val showHours = (liveTimerState.targetDurationMs ?: 0L) >= 3_600_000L
        return formatElapsedMillis(
            elapsedMs = displayMs,
            showSeconds = showSeconds,
            alwaysShowHours = showHours,
        )
    }

    val elapsedMs = liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
    return formatElapsedMillis(
        elapsedMs = elapsedMs,
        showSeconds = showSeconds,
        alwaysShowHours = alwaysShowHoursForStopwatch,
    )
}

/**
 * Isolated leaf chronometer readout for the active study session (Living Chronometer Capsule
 * and Active Focus Mode). Handles Stopwatch, Pomodoro countdown/overtime/break, and Countdown.
 *
 * Intentionally omits `LiveRegionMode.Polite` so TalkBack never interrupts itself at 1Hz
 * (03-design-system-ux.md §7.1).
 */
@Composable
fun LiveSessionClockText(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
    alwaysShowHoursForStopwatch: Boolean = true,
    textAlign: TextAlign? = null,
) {
    val nowElapsedMs by rememberBoundaryAlignedTickMs(
        isTicking = liveTimerState.isRunning,
        showSeconds = showSeconds,
        clock = clock,
        key = liveTimerState,
    ) { now ->
        when {
            liveTimerState.isOvertime && !liveTimerState.isBreak ->
                countUpNextDelayMs(liveTimerState.computeOvertimeMs(now), showSeconds)
            liveTimerState.isBreak || liveTimerState.targetDurationMs != null ->
                countDownNextDelayMs(liveTimerState.computeDisplayRemainingMs(now) ?: 0L, showSeconds)
            else ->
                countUpNextDelayMs(liveTimerState.computeContinuousSessionElapsedMs(now), showSeconds)
        }
    }

    TabularFormattedText(
        textProvider = {
            formatLiveSessionClock(
                liveTimerState = liveTimerState,
                nowElapsedMs = nowElapsedMs,
                showSeconds = showSeconds,
                alwaysShowHoursForStopwatch = alwaysShowHoursForStopwatch,
            )
        },
        modifier = modifier,
        style = style,
        color = color,
        textAlign = textAlign,
    )
}

/**
 * Isolated leaf hero readout for Today's cumulative study total (`committedRollups + activeElapsed`).
 * Ticks strictly inside this leaf ONLY while a non-break study session is actively running.
 */
@Composable
fun LiveTodayTotalText(
    baseCommittedTodayMs: Long,
    todayKey: StudyDayKey,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.todayHeroTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
) {
    val contributesToToday = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    val nowElapsedMs by rememberBoundaryAlignedTickMs(
        isTicking = contributesToToday && liveTimerState.isRunning,
        showSeconds = showSeconds,
        clock = clock,
        key = liveTimerState to baseCommittedTodayMs,
    ) { now ->
        val total = baseCommittedTodayMs + liveTimerState.computeActiveElapsedMs(now)
        countUpNextDelayMs(total, showSeconds)
    }

    TabularTimerText(
        elapsedMsProvider = {
            val liveDelta = if (contributesToToday) {
                liveTimerState.computeActiveElapsedMs(nowElapsedMs)
            } else {
                0L
            }
            baseCommittedTodayMs + liveDelta
        },
        modifier = modifier,
        style = style,
        color = color,
        showSeconds = showSeconds,
        alwaysShowHours = true,
    )
}

/**
 * Isolated leaf duration readout for a single subject row on TodayScreen.
 * Starts a 1Hz tick coroutine ONLY when [isActiveSubject] is `true` and the timer is running.
 */
@Composable
fun LiveSubjectDurationText(
    subjectId: String,
    baseTodayMs: Long,
    todayKey: StudyDayKey,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkSecondary,
) {
    val isActiveSubject = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        liveTimerState.subjectId == subjectId &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    if (!isActiveSubject) {
        TabularTimerText(
            elapsedMsProvider = { baseTodayMs },
            modifier = modifier,
            style = style,
            color = color,
            showSeconds = true,
            alwaysShowHours = true,
        )
        return
    }

    val nowElapsedMs by rememberBoundaryAlignedTickMs(
        isTicking = liveTimerState.isRunning,
        showSeconds = true,
        clock = clock,
        key = liveTimerState to baseTodayMs,
    ) { now ->
        val total = baseTodayMs + liveTimerState.computeActiveElapsedMs(now)
        countUpNextDelayMs(total, showSeconds = true)
    }

    TabularTimerText(
        elapsedMsProvider = {
            baseTodayMs + liveTimerState.computeActiveElapsedMs(nowElapsedMs)
        },
        modifier = modifier,
        style = style,
        color = color,
        showSeconds = true,
        alwaysShowHours = true,
    )
}

/**
 * Isolated leaf hairline progress indicator for Pomodoro focus, Pomodoro break, or Countdown.
 * Updates strictly inside this leaf at 2Hz (smooth yet ultra-low power) when active.
 */
@Composable
fun LiveTargetProgressBar(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    val hasTarget = liveTimerState.targetDurationMs != null && liveTimerState.targetDurationMs!! > 0L
    if (!hasTarget) return

    val progress by produceState(
        initialValue = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs()),
        key1 = liveTimerState,
    ) {
        value = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs())
        if (!liveTimerState.isRunning || liveTimerState.isOvertime) return@produceState
        while (true) {
            delay(500L)
            value = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs())
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = "${(progress * 100).toInt()} percent complete"
            },
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = radius,
        )
        val fillWidth = (size.width * progress.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (fillWidth > 0f) {
            drawRoundRect(
                color = activeColor,
                size = Size(fillWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * Isolated precision Chronometer Ring Canvas for the `CHRONOMETER_RING` timer face.
 * Renders 60 subtle horology tick marks + sweeping subject-colored progress arc around the center clock.
 */
@Composable
fun LiveChronometerRingCanvas(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    accentColor: Color,
    tickColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val sweepFraction by produceState(
        initialValue = computeRingSweepFraction(liveTimerState, clock.elapsedRealtimeMs()),
        key1 = liveTimerState,
    ) {
        value = computeRingSweepFraction(liveTimerState, clock.elapsedRealtimeMs())
        if (!liveTimerState.isRunning) return@produceState
        while (true) {
            delay(500L)
            value = computeRingSweepFraction(liveTimerState, clock.elapsedRealtimeMs())
        }
    }

    Canvas(modifier = modifier) {
        val strokePx = 3.dp.toPx()
        val tickOuterRadius = (size.minDimension / 2f) - 2.dp.toPx()
        val ringRadius = tickOuterRadius - 12.dp.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)

        // 60 radial horology dial ticks
        for (i in 0 until 60) {
            val isMajor = i % 5 == 0
            val angleRad = (i * 6.0 - 90.0) * (PI / 180.0)
            val tickLen = if (isMajor) 7.dp.toPx() else 3.5.dp.toPx()
            val innerR = tickOuterRadius - tickLen
            val start = Offset(
                x = center.x + (innerR * cos(angleRad)).toFloat(),
                y = center.y + (innerR * sin(angleRad)).toFloat(),
            )
            val end = Offset(
                x = center.x + (tickOuterRadius * cos(angleRad)).toFloat(),
                y = center.y + (tickOuterRadius * sin(angleRad)).toFloat(),
            )
            drawLine(
                color = tickColor.copy(alpha = if (isMajor) 0.28f else 0.12f),
                start = start,
                end = end,
                strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        val arcTopLeft = Offset(center.x - ringRadius, center.y - ringRadius)
        val arcSize = Size(ringRadius * 2f, ringRadius * 2f)

        drawArc(
            color = trackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )

        if (sweepFraction > 0.001f) {
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = 360f * sweepFraction.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

private fun computeRingSweepFraction(state: LiveTimerState, nowElapsedMs: Long): Float {
    if (!state.isActive) return 0f
    if (state.targetDurationMs != null && state.targetDurationMs!! > 0L) {
        return state.computeProgressFraction(nowElapsedMs)
    }
    // Stopwatch mode: 60-minute continuous horology revolution.
    val elapsedMs = state.computeContinuousSessionElapsedMs(nowElapsedMs)
    val withinHourMs = elapsedMs % 3_600_000L
    return (withinHourMs.toFloat() / 3_600_000f).coerceIn(0f, 1f)
}

/**
 * Crisp circular OKLCH subject dot with an optional subtle breathing glow when actively running.
 * Automatically renders static when [isPulsing] is `false` or [LocalPrefersReducedMotion] is active.
 */
@Composable
fun PulsingSubjectDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 10.dp,
) {
    val reducedMotion = LocalPrefersReducedMotion.current
    val shouldAnimate = isPulsing && !reducedMotion

    if (!shouldAnimate) {
        Canvas(modifier = modifier.size(dotSize)) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "subjectDotPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "subjectDotPulseAlpha",
    )
    val haloScale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "subjectDotHaloScale",
    )

    Box(modifier = modifier.size(dotSize)) {
        Canvas(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = (1f - (haloScale - 1f) / 0.75f).coerceIn(0f, 0.38f)
                },
        ) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
        Canvas(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer { alpha = pulseAlpha },
        ) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
    }
}
