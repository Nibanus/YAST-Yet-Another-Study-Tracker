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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
 * - Uses pure borderless tonal contrast for the outer pill well (`palette.elevated` on dark,
 *   soft paper well on light) paired with a crisp floating pill and a whisper-quiet `0.5.dp`
 *   top specular sheen — zero wireframe border clutter.
 * - Guarantees a full `>= 48.dp` accessible vertical touch target on every segment.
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

    val trackFill = if (palette.isDark) {
        palette.elevated
    } else {
        lerp(palette.ground, palette.interactive, 0.55f)
    }
    val indicatorColor = if (palette.isDark) palette.interactive else palette.raised
    val indicatorSpecularTop = palette.specularTopEdge
    val indicatorHairline = palette.hairline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectableGroup()
            .graphicsLayer {}
            .drawWithCache {
                val count = options.size
                val verticalTrackInset = 3.dp.toPx()
                val trackHeight = (size.height - verticalTrackInset * 2f).coerceAtLeast(24.dp.toPx())
                val trackTop = (size.height - trackHeight) / 2f
                val trackSize = Size(size.width, trackHeight)
                val trackCorner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val strokePx = 0.5.dp.toPx()
                val halfStroke = strokePx * 0.5f
                val specularStroke = Stroke(width = strokePx)

                val innerPadding = 3.dp.toPx()
                val usableWidth = (size.width - innerPadding * 2f).coerceAtLeast(0f)
                val pillHeight = (trackHeight - innerPadding * 2f).coerceAtLeast(0f)
                val segmentWidth = if (count > 0) usableWidth / count else 0f
                val maxPillOffset = (usableWidth - segmentWidth).coerceAtLeast(0f)
                val pillTop = trackTop + innerPadding
                val pillCorner = CornerRadius(pillHeight / 2f, pillHeight / 2f)
                val pillStrokeCorner = CornerRadius(
                    x = (pillCorner.x - halfStroke).coerceAtLeast(0f),
                    y = (pillCorner.y - halfStroke).coerceAtLeast(0f),
                )
                val pillSize = Size(segmentWidth, pillHeight)
                val pillStrokeSize = Size(
                    width = (segmentWidth - strokePx).coerceAtLeast(0f),
                    height = (pillHeight - strokePx).coerceAtLeast(0f),
                )
                val pillRimBrush = if (palette.isDark) {
                    Brush.verticalGradient(
                        0.0f to indicatorSpecularTop,
                        0.48f to indicatorHairline.copy(alpha = indicatorHairline.alpha * 0.45f),
                        1.0f to Color.Transparent,
                        startY = pillTop,
                        endY = pillTop + pillHeight,
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to indicatorSpecularTop,
                        0.38f to indicatorHairline,
                        1.0f to indicatorHairline.copy(alpha = (indicatorHairline.alpha * 1.25f).coerceAtMost(0.11f)),
                        startY = pillTop,
                        endY = pillTop + pillHeight,
                    )
                }

                onDrawBehind {
                    if (count <= 0) return@onDrawBehind

                    // 1. Borderless tonal pill well centered inside the 48dp accessible hit target.
                    drawRoundRect(
                        color = trackFill,
                        topLeft = Offset(0f, trackTop),
                        size = trackSize,
                        cornerRadius = trackCorner,
                    )

                    // 2. Sliding spring pill indicator with whisper-quiet 0.5dp top specular sheen.
                    val pillLeft = innerPadding + (animatedIndex.value * segmentWidth)
                        .coerceIn(0f, maxPillOffset)

                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(pillLeft, pillTop),
                        size = pillSize,
                        cornerRadius = pillCorner,
                    )
                    drawRoundRect(
                        brush = pillRimBrush,
                        topLeft = Offset(pillLeft + halfStroke, pillTop + halfStroke),
                        size = pillStrokeSize,
                        cornerRadius = pillStrokeCorner,
                        style = specularStroke,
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
