package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Curated sizing presets for [ConicalActivityRing] across Today, Insights, and Focus Mode.
 */
@Immutable
enum class ConicalActivityRingSize(
    val diameter: Dp,
    val strokeWidth: Dp,
) {
    /** Per-subject inline goal ring (`24.dp` diameter, `2.5.dp` stroke). */
    MICRO(diameter = 24.dp, strokeWidth = 2.5.dp),

    /** Today hero compact daily ring beside the rolling clock (`48.dp` diameter, `5.dp` stroke). */
    COMPACT(diameter = 48.dp, strokeWidth = 5.dp),

    /** Insights primary goal hero ring (`132.dp` diameter, `14.dp` stroke). */
    HERO(diameter = 132.dp, strokeWidth = 14.dp),

    /** Focus Mode precision chronometer ring stage (`220.dp` diameter, `12.dp` stroke). */
    FOCUS_STAGE(diameter = 220.dp, strokeWidth = 12.dp),
}

/**
 * Deterministic geometry decomposition for [ConicalActivityRing] supporting `0%` through
 * multi-lap `> 100%` goal overflow.
 */
@Immutable
data class ConicalRingGeometry(
    /** Non-negative finite progress (`0f` = empty, `1f` = 100% goal, `1.5f` = 150% overlap). */
    val clampedProgress: Float,
    /** Number of full 360-degree revolutions completed (`0`, `1`, `2`, ...). */
    val completedLaps: Int,
    /** Base arc sweep in `[0f, 360f]`. */
    val primarySweepDegrees: Float,
    /** Overlap arc sweep drawn on top of the base lap in `[0f, 360f]` when `progress > 1f`. */
    val overflowSweepDegrees: Float,
    /** `true` strictly when `clampedProgress > 1f` (triggers leading-tip drop shadow & lap pass). */
    val hasOverflowLap: Boolean,
    /** Clockwise angle in standard Canvas degrees (`-90f` = 12 o'clock) of the luminous leading tip. */
    val tipAngleDegrees: Float,
)

/**
 * Pure math solver decomposing an arbitrary [progress] value into primary + overflow lap sweeps
 * and exact leading-cap angle. Handles `NaN`, negative values, and multi-lap overflow cleanly.
 */
fun computeConicalRingGeometry(progress: Float): ConicalRingGeometry {
    val safeProgress = if (progress.isNaN() || progress.isInfinite()) {
        if (progress == Float.POSITIVE_INFINITY) 2f else 0f
    } else {
        progress.coerceAtLeast(0f)
    }

    if (safeProgress <= 0f) {
        return ConicalRingGeometry(
            clampedProgress = 0f,
            completedLaps = 0,
            primarySweepDegrees = 0f,
            overflowSweepDegrees = 0f,
            hasOverflowLap = false,
            tipAngleDegrees = -90f,
        )
    }

    if (safeProgress <= 1f) {
        val sweep = safeProgress * 360f
        return ConicalRingGeometry(
            clampedProgress = safeProgress,
            completedLaps = if (safeProgress >= 1f) 1 else 0,
            primarySweepDegrees = sweep,
            overflowSweepDegrees = 0f,
            hasOverflowLap = false,
            tipAngleDegrees = -90f + sweep,
        )
    }

    val fullLaps = floor(safeProgress).toInt()
    val fractional = safeProgress - fullLaps
    val overflowSweep = if (fractional <= 0.0001f) 360f else fractional * 360f
    return ConicalRingGeometry(
        clampedProgress = safeProgress,
        completedLaps = fullLaps,
        primarySweepDegrees = 360f,
        overflowSweepDegrees = overflowSweep,
        hasOverflowLap = true,
        tipAngleDegrees = -90f + overflowSweep,
    )
}

private val ConicalRingEntranceSpring = spring<Float>(
    dampingRatio = 0.90f,
    stiffness = 260f,
)

/**
 * Apple-Fitness-caliber conical `SweepGradient` activity ring rendered via `drawWithCache`
 * with zero per-frame allocations.
 *
 * Features:
 * - Recessed full-circle track (`accent @ 16%` dark / `12%` light).
 * - Conical tonal sweep transitioning from [startColor] to luminous [endColor] starting at 12 o'clock.
 * - Realistic leading-tip drop shadow and glowing end-cap when [progress] exceeds `1.0f` (`> 100%`).
 * - Smooth weighted spring settle on mount & progress changes (instant snap under Reduced Motion).
 */
@Composable
fun ConicalActivityRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = ConicalActivityRingSize.HERO.diameter,
    strokeWidth: Dp = ConicalActivityRingSize.HERO.strokeWidth,
    startColor: Color = StudyTrackerThemeTokens.palette.accent,
    endColor: Color = lerp(startColor, Color.White, if (StudyTrackerThemeTokens.palette.isDark) 0.24f else 0.16f),
    trackColor: Color = startColor.copy(alpha = if (StudyTrackerThemeTokens.palette.isDark) 0.16f else 0.12f),
    animateOnEntry: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reducedMotion = LocalPrefersReducedMotion.current
    val targetProgress = if (progress.isFinite()) progress.coerceAtLeast(0f) else 0f
    val animatedProgress = remember {
        Animatable(if (animateOnEntry && !reducedMotion) 0f else targetProgress)
    }

    LaunchedEffect(targetProgress, reducedMotion) {
        if (reducedMotion) {
            animatedProgress.snapTo(targetProgress)
        } else {
            animatedProgress.animateTo(
                targetValue = targetProgress,
                animationSpec = ConicalRingEntranceSpring,
            )
        }
    }

    val ringShadowColor = Color.Black.copy(alpha = 0.42f)
    val capHighlightColor = Color.White.copy(alpha = 0.42f)

    Box(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val strokePx = strokeWidth.toPx().coerceIn(1f, this.size.minDimension / 2.2f)
                val arcInset = strokePx / 2f
                val arcSize = Size(
                    width = (this.size.width - strokePx).coerceAtLeast(0f),
                    height = (this.size.height - strokePx).coerceAtLeast(0f),
                )
                val arcTopLeft = Offset(arcInset, arcInset)
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val radius = (this.size.minDimension - strokePx) / 2f

                val trackStroke = Stroke(width = strokePx)
                val arcStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                val midColor = lerp(startColor, endColor, 0.52f)
                val conicalBrush = Brush.sweepGradient(
                    0.00f to startColor,
                    0.50f to midColor,
                    0.94f to endColor,
                    1.00f to startColor,
                    center = center,
                )

                onDrawBehind {
                    if (radius <= 0f) return@onDrawBehind

                    // 1. Recessed 360° background track.
                    drawCircle(
                        color = trackColor,
                        radius = radius,
                        center = center,
                        style = trackStroke,
                    )

                    val geometry = computeConicalRingGeometry(animatedProgress.value)
                    if (geometry.primarySweepDegrees <= 0.1f) return@onDrawBehind

                    // 2. Primary conical sweep rotated -90° so 0° sits at 12 o'clock.
                    rotate(degrees = -90f, pivot = center) {
                        drawArc(
                            brush = conicalBrush,
                            startAngle = 0f,
                            sweepAngle = geometry.primarySweepDegrees,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = arcStroke,
                        )
                    }

                    // 3. > 100% overlap lap with realistic leading-tip drop shadow.
                    if (geometry.hasOverflowLap) {
                        val tipRad = geometry.tipAngleDegrees * (PI / 180.0)
                        val shadowOffsetRad = (geometry.tipAngleDegrees + 5.5f) * (PI / 180.0)
                        val shadowCenter = Offset(
                            x = center.x + (radius * cos(shadowOffsetRad)).toFloat(),
                            y = center.y + (radius * sin(shadowOffsetRad)).toFloat(),
                        )
                        val shadowRadius = strokePx * 0.88f
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to ringShadowColor,
                                0.55f to ringShadowColor.copy(alpha = 0.22f),
                                1.0f to Color.Transparent,
                                center = shadowCenter,
                                radius = shadowRadius,
                            ),
                            radius = shadowRadius,
                            center = shadowCenter,
                        )

                        // Rotate brush along with the overflow lap so leading tip stays luminous.
                        rotate(degrees = -90f, pivot = center) {
                            drawArc(
                                brush = conicalBrush,
                                startAngle = 0f,
                                sweepAngle = geometry.overflowSweepDegrees,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = arcStroke,
                            )
                        }

                        // Crisp glowing leading end-cap dot on the overlap tip.
                        val tipCenter = Offset(
                            x = center.x + (radius * cos(tipRad)).toFloat(),
                            y = center.y + (radius * sin(tipRad)).toFloat(),
                        )
                        drawCircle(
                            color = endColor,
                            radius = strokePx * 0.50f,
                            center = tipCenter,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to capHighlightColor,
                                1.0f to Color.Transparent,
                                center = tipCenter,
                                radius = strokePx * 0.42f,
                            ),
                            radius = strokePx * 0.42f,
                            center = tipCenter,
                        )
                    } else if (geometry.primarySweepDegrees >= 6f) {
                        // Subtle luminous end-cap sheen for single-lap arcs.
                        val tipRad = geometry.tipAngleDegrees * (PI / 180.0)
                        val tipCenter = Offset(
                            x = center.x + (radius * cos(tipRad)).toFloat(),
                            y = center.y + (radius * sin(tipRad)).toFloat(),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to capHighlightColor,
                                1.0f to Color.Transparent,
                                center = tipCenter,
                                radius = strokePx * 0.40f,
                            ),
                            radius = strokePx * 0.40f,
                            center = tipCenter,
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}
