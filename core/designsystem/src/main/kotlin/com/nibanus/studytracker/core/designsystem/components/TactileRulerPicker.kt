package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure snapping & clamping math for [TactileRulerPicker].
 *
 * Snaps [rawValue] to the nearest valid integer multiple of `step` from [minValue],
 * strictly clamped to `[minValue, maxValue]`.
 */
fun snapRulerValue(
    rawValue: Float,
    minValue: Int,
    maxValue: Int,
    step: Int = 1,
): Int {
    val safeMin = minOf(minValue, maxValue)
    val safeMax = maxOf(minValue, maxValue)
    val safeStep = step.coerceAtLeast(1)
    if (rawValue.isNaN()) return safeMin

    val maxIndex = (safeMax - safeMin) / safeStep
    val snappedIndex = ((rawValue - safeMin) / safeStep.toFloat())
        .roundToInt()
        .coerceIn(0, maxIndex)
    return (safeMin + snappedIndex * safeStep).coerceIn(safeMin, safeMax)
}

/**
 * Total number of discrete tick marks on a ruler spanning `[minValue, maxValue]` by [step].
 */
fun rulerStepCount(
    minValue: Int,
    maxValue: Int,
    step: Int = 1,
): Int {
    val safeMin = minOf(minValue, maxValue)
    val safeMax = maxOf(minValue, maxValue)
    val safeStep = step.coerceAtLeast(1)
    return ((safeMax - safeMin) / safeStep) + 1
}

/**
 * Returns the discrete value corresponding to zero-based tick [index], clamped into bounds.
 */
fun rulerValueAtIndex(
    index: Int,
    minValue: Int,
    maxValue: Int,
    step: Int = 1,
): Int {
    val count = rulerStepCount(minValue, maxValue, step)
    val safeMin = minOf(minValue, maxValue)
    val safeStep = step.coerceAtLeast(1)
    val clampedIndex = index.coerceIn(0, (count - 1).coerceAtLeast(0))
    return safeMin + clampedIndex * safeStep
}

/**
 * Returns the zero-based tick index nearest to [value].
 */
fun rulerIndexForValue(
    value: Int,
    minValue: Int,
    maxValue: Int,
    step: Int = 1,
): Int {
    val safeMin = minOf(minValue, maxValue)
    val safeStep = step.coerceAtLeast(1)
    val snapped = snapRulerValue(value.toFloat(), minValue, maxValue, safeStep)
    return (snapped - safeMin) / safeStep
}

/**
 * Returns `true` when tick [index] represents a major labeled graduation mark.
 */
fun isMajorRulerTick(index: Int, majorTickInterval: Int): Boolean {
    val interval = majorTickInterval.coerceAtLeast(1)
    return index % interval == 0
}

/**
 * Smooth iOS / Braun vernier-style horizontal scrolling tick ruler with center indicator needle,
 * inertial fling + spring snap-to-step physics, and frame-synchronized [HapticEngine.scrubTick] /
 * [HapticEngine.modeDetent] haptics on every discrete step crossing.
 *
 * Renders entirely inside `drawWithCache` + draw-phase [Animatable] so 120Hz drags skip
 * Composition and Layout completely.
 */
@Composable
fun TactileRulerPicker(
    value: Int,
    onValueChange: (Int) -> Unit,
    minValue: Int,
    maxValue: Int,
    modifier: Modifier = Modifier,
    step: Int = 1,
    majorTickInterval: Int = 5,
    tickSpacing: Dp = 12.dp,
    labelFormatter: (Int) -> String = { it.toString() },
    majorTickLabelFormatter: (Int) -> String = { it.toString() },
    showHeaderReadout: Boolean = true,
    accentColor: Color = StudyTrackerThemeTokens.palette.accent,
    readoutStyle: TextStyle = StudyTrackerThemeTokens.typography.metric,
    enabled: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val hapticEngine = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val decaySpec = rememberSplineBasedDecay<Float>()
    val textMeasurer = rememberTextMeasurer()

    val safeStep = step.coerceAtLeast(1)
    val safeMin = minOf(minValue, maxValue)
    val safeMax = maxOf(minValue, maxValue)
    val maxIndex = (rulerStepCount(safeMin, safeMax, safeStep) - 1).coerceAtLeast(0)
    val tickSpacingPx = with(density) { tickSpacing.toPx().coerceAtLeast(6f) }

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val externalIndex = rulerIndexForValue(value, safeMin, safeMax, safeStep)
    val scrollIndexAnim = remember { Animatable(externalIndex.toFloat()) }
    var lastReportedIndex by remember { mutableIntStateOf(externalIndex) }

    // Keep internal scroll index synced when caller updates `value` externally (e.g. preset chip tap).
    LaunchedEffect(externalIndex, maxIndex, reducedMotion) {
        if (externalIndex != lastReportedIndex) {
            lastReportedIndex = externalIndex
            val target = externalIndex.toFloat().coerceIn(0f, maxIndex.toFloat())
            if (reducedMotion) {
                scrollIndexAnim.snapTo(target)
            } else {
                scrollIndexAnim.animateTo(
                    targetValue = target,
                    animationSpec = StudyTrackerMotion.SpringDetent.respectingReducedMotion(false),
                )
            }
        }
    }

    fun emitIndexCrossingIfNeeded(rawIndexFloat: Float) {
        val nearest = rawIndexFloat.roundToInt().coerceIn(0, maxIndex)
        if (nearest != lastReportedIndex) {
            lastReportedIndex = nearest
            if (isMajorRulerTick(nearest, majorTickInterval)) {
                hapticEngine.modeDetent()
            } else {
                hapticEngine.scrubTick()
            }
            currentOnValueChange(rulerValueAtIndex(nearest, safeMin, safeMax, safeStep))
        }
    }

    val displayedValue = rulerValueAtIndex(lastReportedIndex, safeMin, safeMax, safeStep)
    val majorTickColor = palette.inkSecondary
    val minorTickColor = palette.inkTertiary.copy(alpha = 0.55f)
    val tickLabelStyle = remember(typography.caption, palette.inkTertiary) {
        typography.caption.copy(
            color = palette.inkTertiary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                stateDescription = labelFormatter(displayedValue)
                customActions = listOf(
                    CustomAccessibilityAction("Increase") {
                        val next = (lastReportedIndex + 1).coerceAtMost(maxIndex)
                        if (next != lastReportedIndex) {
                            lastReportedIndex = next
                            hapticEngine.modeDetent()
                            currentOnValueChange(rulerValueAtIndex(next, safeMin, safeMax, safeStep))
                            scope.launch { scrollIndexAnim.snapTo(next.toFloat()) }
                            true
                        } else {
                            false
                        }
                    },
                    CustomAccessibilityAction("Decrease") {
                        val prev = (lastReportedIndex - 1).coerceAtLeast(0)
                        if (prev != lastReportedIndex) {
                            lastReportedIndex = prev
                            hapticEngine.modeDetent()
                            currentOnValueChange(rulerValueAtIndex(prev, safeMin, safeMax, safeStep))
                            scope.launch { scrollIndexAnim.snapTo(prev.toFloat()) }
                            true
                        } else {
                            false
                        }
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showHeaderReadout) {
            RollingTabularText(
                textProvider = { labelFormatter(displayedValue) },
                style = readoutStyle,
                color = palette.inkPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .pointerInput(enabled, maxIndex, tickSpacingPx, reducedMotion) {
                    if (!enabled || maxIndex == 0) return@pointerInput
                    val velocityTracker = VelocityTracker()
                    var dragIndex = scrollIndexAnim.value
                    var flingJob: Job? = null
                    detectHorizontalDragGestures(
                        onDragStart = {
                            flingJob?.cancel()
                            flingJob = null
                            velocityTracker.resetTracking()
                            dragIndex = scrollIndexAnim.value
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val deltaIndex = -dragAmount / tickSpacingPx
                            dragIndex = (dragIndex + deltaIndex).coerceIn(0f, maxIndex.toFloat())
                            val target = dragIndex
                            scope.launch {
                                scrollIndexAnim.snapTo(target)
                            }
                            emitIndexCrossingIfNeeded(target)
                        },
                        onDragEnd = {
                            val velocityPxPerSec = velocityTracker.calculateVelocity().x
                            val velocityIndicesPerSec = -velocityPxPerSec / tickSpacingPx
                            val startIndex = dragIndex
                            flingJob?.cancel()
                            flingJob = scope.launch {
                                scrollIndexAnim.snapTo(startIndex)
                                if (!reducedMotion && kotlin.math.abs(velocityIndicesPerSec) > 0.8f) {
                                    try {
                                        scrollIndexAnim.updateBounds(
                                            lowerBound = 0f,
                                            upperBound = maxIndex.toFloat(),
                                        )
                                        scrollIndexAnim.animateDecay(
                                            initialVelocity = velocityIndicesPerSec,
                                            animationSpec = decaySpec,
                                        ) {
                                            emitIndexCrossingIfNeeded(this.value)
                                        }
                                    } finally {
                                        scrollIndexAnim.updateBounds(null, null)
                                    }
                                }
                                val snapped = scrollIndexAnim.value
                                    .roundToInt()
                                    .coerceIn(0, maxIndex)
                                emitIndexCrossingIfNeeded(snapped.toFloat())
                                scrollIndexAnim.animateTo(
                                    targetValue = snapped.toFloat(),
                                    animationSpec = StudyTrackerMotion.SpringDetent
                                        .respectingReducedMotion(reducedMotion),
                                )
                            }
                        },
                        onDragCancel = {
                            val startIndex = dragIndex
                            flingJob?.cancel()
                            flingJob = scope.launch {
                                val snapped = startIndex
                                    .roundToInt()
                                    .coerceIn(0, maxIndex)
                                emitIndexCrossingIfNeeded(snapped.toFloat())
                                scrollIndexAnim.animateTo(
                                    targetValue = snapped.toFloat(),
                                    animationSpec = StudyTrackerMotion.SpringSettle,
                                )
                            }
                        },
                    )
                }
                .drawWithCache {
                    val majorHeightPx = 20.dp.toPx()
                    val minorHeightPx = 10.dp.toPx()
                    val needleHeightPx = 28.dp.toPx()
                    val majorStrokePx = 1.5.dp.toPx()
                    val minorStrokePx = 1.dp.toPx()
                    val needleStrokePx = 2.5.dp.toPx()
                    val labelTopOffsetPx = 28.dp.toPx()
                    val baselineTopPx = 8.dp.toPx()

                    val fadeBrush = Brush.horizontalGradient(
                        0.00f to Color.Transparent,
                        0.16f to Color.Black,
                        0.84f to Color.Black,
                        1.00f to Color.Transparent,
                    )

                    onDrawBehind {
                        val centerX = size.width / 2f
                        val currentScroll = scrollIndexAnim.value
                        val halfVisibleTicks = (size.width / 2f / tickSpacingPx) + 2f
                        val firstVisible = floor(currentScroll - halfVisibleTicks)
                            .toInt()
                            .coerceAtLeast(0)
                        val lastVisible = ceil(currentScroll + halfVisibleTicks)
                            .toInt()
                            .coerceAtMost(maxIndex)

                        for (idx in firstVisible..lastVisible) {
                            val x = centerX + (idx - currentScroll) * tickSpacingPx
                            val isMajor = isMajorRulerTick(idx, majorTickInterval)
                            val tickHeight = if (isMajor) majorHeightPx else minorHeightPx
                            val tickTop = baselineTopPx + (majorHeightPx - tickHeight) * 0.5f

                            drawLine(
                                color = if (isMajor) majorTickColor else minorTickColor,
                                start = Offset(x, tickTop),
                                end = Offset(x, tickTop + tickHeight),
                                strokeWidth = if (isMajor) majorStrokePx else minorStrokePx,
                                cap = StrokeCap.Round,
                            )

                            if (isMajor) {
                                val tickVal = rulerValueAtIndex(idx, safeMin, safeMax, safeStep)
                                val measured = textMeasurer.measure(
                                    text = majorTickLabelFormatter(tickVal),
                                    style = tickLabelStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(
                                        x = x - measured.size.width / 2f,
                                        y = baselineTopPx + labelTopOffsetPx,
                                    ),
                                )
                            }
                        }

                        // Soft horizontal edge fade mask via Offscreen DstIn.
                        drawRect(
                            brush = fadeBrush,
                            blendMode = BlendMode.DstIn,
                        )

                        // Fixed luminous center indicator needle drawn crisp on top of the fade.
                        val needleTop = baselineTopPx - 4.dp.toPx()
                        drawLine(
                            color = accentColor,
                            start = Offset(centerX, needleTop),
                            end = Offset(centerX, needleTop + needleHeightPx),
                            strokeWidth = needleStrokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                },
        )
    }
}
