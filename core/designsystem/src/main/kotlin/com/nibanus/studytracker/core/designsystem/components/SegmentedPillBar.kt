package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens

/**
 * Apple-caliber segmented pill selector with a zero-layout-thrash sliding spring indicator
 * ([StudyTrackerMotion.SpringDetent]) and frame-synchronized [HapticEngine.modeDetent] feedback.
 *
 * - Isolates the sliding pill in its own `RenderNode` (`Modifier.graphicsLayer {}`) and caches
 *   all geometry, strokes, and specular rim [Brush]es in `drawWithCache` so sliding frames
 *   dirty only this `48.dp` control with zero per-frame allocations and zero label recompositions.
 * - Guarantees a full `>= 48.dp` accessible vertical touch target on every segment while
 *   visually framing a sleek `40.dp` pill track with crisp `0.5.dp` hairline & top-specular rim.
 * - Respects [LocalPrefersReducedMotion] by clamping spring overshoot to a critically damped settle.
 */
@Composable
fun <T> SegmentedPillBar(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return

    val selectedIndex = options.indexOf(selectedOption).coerceAtLeast(0)
    SegmentedPillBar(
        options = options.map(labelProvider),
        selectedIndex = selectedIndex,
        onOptionSelected = { index ->
            options.getOrNull(index)?.let(onOptionSelected)
        },
        modifier = modifier,
        enabled = enabled,
    )
}

/**
 * String-label overload of [SegmentedPillBar] backed by an integer [selectedIndex].
 */
@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onOptionSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return

    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val hapticEngine = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val clampedSelected = selectedIndex.coerceIn(0, options.lastIndex)
    val animatedIndex = remember { Animatable(clampedSelected.toFloat()) }

    LaunchedEffect(clampedSelected, reducedMotion, options.size) {
        val target = clampedSelected.toFloat()
        if (animatedIndex.value !in 0f..options.lastIndex.toFloat()) {
            animatedIndex.snapTo(target)
        } else {
            animatedIndex.animateTo(
                targetValue = target,
                animationSpec = StudyTrackerMotion.SpringDetent.respectingReducedMotion(reducedMotion),
            )
        }
    }

    val trackFill = palette.elevated
    val trackBorder = palette.hairline
    val indicatorColor = if (palette.isDark) palette.interactive else palette.raised
    val indicatorBorderTop = palette.specularTopEdge
    val indicatorBorderBottom = palette.hairline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectableGroup()
            .graphicsLayer {}
            .drawWithCache {
                val count = options.size
                val verticalTrackInset = 4.dp.toPx()
                val trackHeight = (size.height - verticalTrackInset * 2f).coerceAtLeast(24.dp.toPx())
                val trackTop = (size.height - trackHeight) / 2f
                val trackSize = Size(size.width, trackHeight)
                val trackCorner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val strokePx = 0.5.dp.toPx()
                val halfStroke = strokePx * 0.5f
                val hairlineStroke = Stroke(width = strokePx)
                val trackBorderTopLeft = Offset(halfStroke, trackTop + halfStroke)
                val trackBorderSize = Size(
                    width = (size.width - strokePx).coerceAtLeast(0f),
                    height = (trackHeight - strokePx).coerceAtLeast(0f),
                )

                val innerPadding = 3.dp.toPx()
                val usableWidth = (size.width - innerPadding * 2f).coerceAtLeast(0f)
                val pillHeight = (trackHeight - innerPadding * 2f).coerceAtLeast(0f)
                val segmentWidth = if (count > 0) usableWidth / count else 0f
                val maxPillOffset = (usableWidth - segmentWidth).coerceAtLeast(0f)
                val pillTop = trackTop + innerPadding
                val pillCorner = CornerRadius(pillHeight / 2f, pillHeight / 2f)
                val pillSize = Size(segmentWidth, pillHeight)
                val pillStrokeSize = Size(
                    width = (segmentWidth - strokePx).coerceAtLeast(0f),
                    height = (pillHeight - strokePx).coerceAtLeast(0f),
                )
                val rimBrush = Brush.verticalGradient(
                    0.0f to indicatorBorderTop,
                    0.45f to indicatorBorderBottom,
                    1.0f to indicatorBorderBottom,
                    startY = pillTop,
                    endY = pillTop + pillHeight,
                )

                onDrawBehind {
                    if (count <= 0) return@onDrawBehind

                    // 1. Sleek 40dp visual pill track centered inside the 48dp accessible hit target.
                    drawRoundRect(
                        color = trackFill,
                        topLeft = Offset(0f, trackTop),
                        size = trackSize,
                        cornerRadius = trackCorner,
                    )
                    drawRoundRect(
                        color = trackBorder,
                        topLeft = trackBorderTopLeft,
                        size = trackBorderSize,
                        cornerRadius = trackCorner,
                        style = hairlineStroke,
                    )

                    // 2. Sliding spring pill indicator drawn strictly in draw phase (zero allocations).
                    val pillLeft = innerPadding + (animatedIndex.value * segmentWidth)
                        .coerceIn(0f, maxPillOffset)

                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(pillLeft, pillTop),
                        size = pillSize,
                        cornerRadius = pillCorner,
                    )
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(pillLeft + halfStroke, pillTop + halfStroke),
                        size = pillStrokeSize,
                        cornerRadius = pillCorner,
                        style = hairlineStroke,
                    )
                }
            }
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == clampedSelected
            val textColor = when {
                !enabled -> palette.inkTertiary
                isSelected -> palette.inkPrimary
                else -> palette.inkSecondary
            }
            val interactionSource = remember { MutableInteractionSource() }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .semantics {
                        selected = isSelected
                        role = Role.Tab
                    }
                    .clickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        indication = null,
                    ) {
                        if (index != clampedSelected) {
                            hapticEngine.modeDetent()
                            onOptionSelected(index)
                        }
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = typography.label,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
