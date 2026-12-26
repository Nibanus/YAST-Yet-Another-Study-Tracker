package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import kotlin.math.roundToInt

/**
 * Normalizes [value] into `[0f, 1f]` within [valueRange].
 */
fun fractionForSliderValue(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): Float {
    val span = valueRange.endInclusive - valueRange.start
    if (span <= 0f || value.isNaN()) return 0f
    return ((value - valueRange.start) / span).coerceIn(0f, 1f)
}

/**
 * Maps a normalized [fraction] in `[0f, 1f]` back into [valueRange], optionally quantizing
 * to `steps + 1` evenly spaced detents when [steps] `> 0`.
 */
fun valueForSliderFraction(
    fraction: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
): Float {
    val clamped = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    val quantized = if (steps > 0) {
        val intervals = steps + 1
        (clamped * intervals).roundToInt().toFloat() / intervals.toFloat()
    } else {
        clamped
    }
    return valueRange.start + quantized * (valueRange.endInclusive - valueRange.start)
}

/**
 * Apple Control Center-style tactile pill slider with generous `52.dp` height, borderless soft
 * tonal track, smooth optical fill sheen, embedded tabular readout (`tnum, lnum`), automatic
 * contrast inversion across the fill boundary, direct 1:1 horizontal drag tracking, and subtle
 * haptic detents at min/max/steps.
 *
 * - Frames [trackHeight] inside a `>= 48.dp` accessible vertical touch target with zero border clutter.
 * - Caches the tonal fill sheen in `drawWithCache` and reads live fraction via state so 120Hz drags
 *   emit zero per-frame allocations.
 * - Yields vertical scroll cleanly to parent `LazyColumn` / `ModalBottomSheet` containers.
 * - Optional [leadingPreview] slot lets Settings/Studio embed live previews (e.g. dimmed OLED clock)
 *   directly inside the slider capsule.
 */
@Composable
fun TactilePillSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    valueText: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    trackHeight: Dp = 52.dp,
    fillColor: Color = StudyTrackerThemeTokens.palette.accent,
    onFillColor: Color = StudyTrackerThemeTokens.palette.onAccent,
    trackColor: Color = if (StudyTrackerThemeTokens.palette.isDark) {
        StudyTrackerThemeTokens.palette.interactive
    } else {
        lerp(
            StudyTrackerThemeTokens.palette.ground,
            StudyTrackerThemeTokens.palette.interactive,
            0.58f,
        )
    },
    enabled: Boolean = true,
    leadingPreview: (@Composable () -> Unit)? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val hapticEngine = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)

    val fraction = fractionForSliderValue(value, valueRange)
    val currentFractionState = rememberUpdatedState(fraction)
    var isDragging by remember { mutableStateOf(false) }
    var lastHapticNotch by remember { mutableIntStateOf((fraction * 20f).roundToInt()) }

    val bloomScale = remember { Animatable(1f) }
    LaunchedEffect(isDragging, reducedMotion) {
        val target = if (isDragging && !reducedMotion) 1.018f else 1f
        if (reducedMotion) {
            bloomScale.snapTo(1f)
        } else {
            bloomScale.animateTo(
                targetValue = target,
                animationSpec = if (isDragging) StudyTrackerMotion.SpringPress else StudyTrackerMotion.SpringSettle,
            )
        }
    }

    fun applyRawFraction(rawFraction: Float) {
        val nextValue = valueForSliderFraction(
            fraction = rawFraction,
            valueRange = currentValueRange,
            steps = currentSteps,
        )
        val nextFraction = fractionForSliderValue(nextValue, currentValueRange)
        val notchCount = if (currentSteps > 0) currentSteps + 1 else 20
        val nextNotch = (nextFraction * notchCount).roundToInt()

        if (nextNotch != lastHapticNotch) {
            lastHapticNotch = nextNotch
            if (nextNotch == 0 || nextNotch == notchCount) {
                hapticEngine.modeDetent()
            } else {
                hapticEngine.scrubTick()
            }
        }
        currentOnValueChange(nextValue)
    }

    val tabularValueStyle = remember(typography.label) {
        typography.label.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
    }
    val shape = shapes.control
    val resolvedTrackColor = if (enabled) trackColor else trackColor.copy(alpha = 0.5f)
    val resolvedFillColor = if (enabled) fillColor else fillColor.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    range = valueRange,
                    steps = steps,
                )
                if (enabled) {
                    setProgress { targetValue ->
                        val clamped = targetValue.coerceIn(valueRange.start, valueRange.endInclusive)
                        currentOnValueChange(clamped)
                        currentOnFinished?.invoke()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .graphicsLayer {
                    val s = bloomScale.value
                    scaleY = s
                }
                .clip(shape)
                .background(
                    color = resolvedTrackColor,
                    shape = shape,
                )
                .drawWithCache {
                    val fillSheenBrush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = if (palette.isDark) 0.10f else 0.14f),
                        0.38f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = if (palette.isDark) 0.08f else 0.05f),
                    )
                    onDrawBehind {
                        val fillWidth = (size.width * currentFractionState.value).coerceIn(0f, size.width)
                        if (fillWidth > 0f) {
                            val fillSize = Size(width = fillWidth, height = size.height)
                            drawRect(
                                color = resolvedFillColor,
                                size = fillSize,
                            )
                            if (enabled) {
                                drawRect(
                                    brush = fillSheenBrush,
                                    size = fillSize,
                                )
                            }
                        }
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        if (size.width > 0) {
                            applyRawFraction(offset.x / size.width.toFloat())
                            currentOnFinished?.invoke()
                        }
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            if (size.width > 0) {
                                applyRawFraction(startOffset.x / size.width.toFloat())
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            if (size.width > 0) {
                                applyRawFraction(change.position.x / size.width.toFloat())
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            currentOnFinished?.invoke()
                        },
                        onDragCancel = {
                            isDragging = false
                            currentOnFinished?.invoke()
                        },
                    )
                },
        ) {
            // Base text layer over the unfilled track.
            PillSliderLabelsRow(
                label = label,
                valueText = valueText,
                textColor = if (enabled) palette.inkPrimary else palette.inkTertiary,
                valueColor = if (enabled) palette.inkSecondary else palette.inkTertiary,
                labelStyle = typography.label,
                valueStyle = tabularValueStyle,
                leadingPreview = leadingPreview,
            )

            // Contrast-inverted text layer clipped strictly to the active fill width.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val fillWidth = (size.width * currentFractionState.value).coerceIn(0f, size.width)
                        if (fillWidth > 0.5f) {
                            clipRect(left = 0f, top = 0f, right = fillWidth, bottom = size.height) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    },
            ) {
                PillSliderLabelsRow(
                    label = label,
                    valueText = valueText,
                    textColor = onFillColor,
                    valueColor = onFillColor.copy(alpha = 0.92f),
                    labelStyle = typography.label,
                    valueStyle = tabularValueStyle,
                    leadingPreview = leadingPreview,
                )
            }
        }
    }
}

@Composable
private fun PillSliderLabelsRow(
    label: String,
    valueText: String,
    textColor: Color,
    valueColor: Color,
    labelStyle: androidx.compose.ui.text.TextStyle,
    valueStyle: androidx.compose.ui.text.TextStyle,
    leadingPreview: (@Composable () -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingPreview != null) {
                leadingPreview()
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = label,
                style = labelStyle,
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = valueText,
            style = valueStyle,
            color = valueColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
