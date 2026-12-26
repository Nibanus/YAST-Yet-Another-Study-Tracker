package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Editorial minimalist geometric Canvas motifs for [GeometricEmptyState].
 */
@Immutable
enum class EmptyStateMotif {
    /** Concentric horology watch dial with 12 precision hairline markers. */
    CHRONOMETER_DIAL,

    /** Stacked G2 squircle subject layers with a single subtle accent node. */
    SUBJECT_STACK,

    /** Horizontal 24h ribbon markers suggesting calm unscheduled hours. */
    TIMELINE_HORIZON,

    /** Ascending minimal column silhouette for empty Insights ranges. */
    INSIGHTS_SPARK,

    /** Precision ruled ledger lines with a single geometric check circle. */
    TASK_LEDGER,
}

/**
 * Calm, editorial empty state combining a minimalist `drawWithCache` geometric Canvas
 * illustration, crisp headline, restrained supporting copy, and an optional single primary
 * action button.
 */
@Composable
fun GeometricEmptyState(
    headline: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    motif: EmptyStateMotif = EmptyStateMotif.CHRONOMETER_DIAL,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    accentColor: Color = StudyTrackerThemeTokens.palette.accent,
    illustrationSize: Dp = 76.dp,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val hapticEngine = LocalHapticEngine.current

    val primaryRing = accentColor.copy(alpha = if (palette.isDark) 0.42f else 0.34f)
    val subtleRing = palette.inkTertiary.copy(alpha = if (palette.isDark) 0.28f else 0.24f)
    val softFill = accentColor.copy(alpha = if (palette.isDark) 0.14f else 0.10f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(illustrationSize)
                .drawWithCache {
                    val hairlinePx = 1.dp.toPx()
                    val emphasisStrokePx = 1.75.dp.toPx()
                    val hairlineStroke = Stroke(width = hairlinePx, cap = StrokeCap.Round)
                    val emphasisStroke = Stroke(width = emphasisStrokePx, cap = StrokeCap.Round)

                    onDrawBehind {
                        when (motif) {
                            EmptyStateMotif.CHRONOMETER_DIAL -> drawChronometerDialMotif(
                                primary = primaryRing,
                                subtle = subtleRing,
                                softFill = softFill,
                                hairlineStroke = hairlineStroke,
                                emphasisStroke = emphasisStroke,
                                accentDot = accentColor,
                            )

                            EmptyStateMotif.SUBJECT_STACK -> drawSubjectStackMotif(
                                primary = primaryRing,
                                subtle = subtleRing,
                                softFill = softFill,
                                hairlineStroke = hairlineStroke,
                                accentDot = accentColor,
                            )

                            EmptyStateMotif.TIMELINE_HORIZON -> drawTimelineHorizonMotif(
                                primary = primaryRing,
                                subtle = subtleRing,
                                softFill = softFill,
                                hairlineStroke = hairlineStroke,
                                accentDot = accentColor,
                            )

                            EmptyStateMotif.INSIGHTS_SPARK -> drawInsightsSparkMotif(
                                primary = primaryRing,
                                subtle = subtleRing,
                                softFill = softFill,
                                hairlineStroke = hairlineStroke,
                                accentDot = accentColor,
                            )

                            EmptyStateMotif.TASK_LEDGER -> drawTaskLedgerMotif(
                                primary = primaryRing,
                                subtle = subtleRing,
                                softFill = softFill,
                                hairlineStroke = hairlineStroke,
                                accentDot = accentColor,
                            )
                        }
                    }
                },
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = headline,
            style = typography.title,
            color = palette.inkPrimary,
            textAlign = TextAlign.Center,
        )

        if (!supportingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = supportingText,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                textAlign = TextAlign.Center,
            )
        }

        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Spacer(modifier = Modifier.height(18.dp))
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tactilePressScale(interactionSource = interactionSource)
                    .clip(shapes.pill)
                    .background(color = palette.accentContainer, shape = shapes.pill)
                    .border(
                        width = 0.5.dp,
                        color = accentColor.copy(alpha = 0.35f),
                        shape = shapes.pill,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            hapticEngine.subtleTap()
                            onActionClick()
                        },
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = typography.label,
                    color = accentColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun DrawScope.drawChronometerDialMotif(
    primary: Color,
    subtle: Color,
    softFill: Color,
    hairlineStroke: Stroke,
    emphasisStroke: Stroke,
    accentDot: Color,
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val center = Offset(cx, cy)
    val outerR = size.minDimension * 0.44f
    val innerR = size.minDimension * 0.28f

    drawCircle(color = softFill, radius = innerR, center = center)
    drawCircle(color = subtle, radius = outerR, center = center, style = hairlineStroke)
    drawCircle(color = primary, radius = innerR, center = center, style = hairlineStroke)

    for (i in 0 until 12) {
        val angleRad = (i * 30.0 - 90.0) * (PI / 180.0)
        val isCardinal = i % 3 == 0
        val tickInner = outerR - (if (isCardinal) 6.dp.toPx() else 3.5.dp.toPx())
        drawLine(
            color = if (isCardinal) primary else subtle,
            start = Offset(cx + (tickInner * cos(angleRad)).toFloat(), cy + (tickInner * sin(angleRad)).toFloat()),
            end = Offset(cx + (outerR * cos(angleRad)).toFloat(), cy + (outerR * sin(angleRad)).toFloat()),
            strokeWidth = if (isCardinal) emphasisStroke.width else hairlineStroke.width,
            cap = StrokeCap.Round,
        )
    }

    // Quiet horology pointer at 12:00.
    drawLine(
        color = accentDot,
        start = center,
        end = Offset(cx, cy - innerR * 0.72f),
        strokeWidth = emphasisStroke.width,
        cap = StrokeCap.Round,
    )
    drawCircle(color = accentDot, radius = 2.5.dp.toPx(), center = center)
}

private fun DrawScope.drawSubjectStackMotif(
    primary: Color,
    subtle: Color,
    softFill: Color,
    hairlineStroke: Stroke,
    accentDot: Color,
) {
    val w = size.width
    val h = size.height
    val corner = 8.dp.toPx()

    drawStudySquircle(
        color = subtle.copy(alpha = subtle.alpha * 0.6f),
        topLeft = Offset(w * 0.18f, h * 0.14f),
        size = Size(w * 0.64f, h * 0.22f),
        topLeftCornerPx = corner,
        style = hairlineStroke,
    )
    drawStudySquircle(
        color = softFill,
        topLeft = Offset(w * 0.12f, h * 0.36f),
        size = Size(w * 0.76f, h * 0.26f),
        topLeftCornerPx = corner,
    )
    drawStudySquircle(
        color = primary,
        topLeft = Offset(w * 0.12f, h * 0.36f),
        size = Size(w * 0.76f, h * 0.26f),
        topLeftCornerPx = corner,
        style = hairlineStroke,
    )
    drawStudySquircle(
        color = subtle,
        topLeft = Offset(w * 0.18f, h * 0.66f),
        size = Size(w * 0.64f, h * 0.20f),
        topLeftCornerPx = corner,
        style = hairlineStroke,
    )
    drawCircle(
        color = accentDot,
        radius = 3.5.dp.toPx(),
        center = Offset(w * 0.25f, h * 0.49f),
    )
}

private fun DrawScope.drawTimelineHorizonMotif(
    primary: Color,
    subtle: Color,
    softFill: Color,
    hairlineStroke: Stroke,
    accentDot: Color,
) {
    val w = size.width
    val h = size.height
    val corner = 5.dp.toPx()

    for (row in 0..2) {
        val y = h * (0.24f + row * 0.26f)
        drawLine(
            color = subtle,
            start = Offset(w * 0.10f, y),
            end = Offset(w * 0.90f, y),
            strokeWidth = hairlineStroke.width,
            cap = StrokeCap.Round,
        )
    }

    drawStudySquircle(
        color = softFill,
        topLeft = Offset(w * 0.20f, h * 0.16f),
        size = Size(w * 0.36f, h * 0.16f),
        topLeftCornerPx = corner,
    )
    drawStudySquircle(
        color = primary,
        topLeft = Offset(w * 0.20f, h * 0.16f),
        size = Size(w * 0.36f, h * 0.16f),
        topLeftCornerPx = corner,
        style = hairlineStroke,
    )
    drawStudySquircle(
        color = softFill,
        topLeft = Offset(w * 0.44f, h * 0.42f),
        size = Size(w * 0.38f, h * 0.16f),
        topLeftCornerPx = corner,
    )
    drawCircle(color = accentDot, radius = 3.dp.toPx(), center = Offset(w * 0.24f, h * 0.76f))
}

private fun DrawScope.drawInsightsSparkMotif(
    primary: Color,
    subtle: Color,
    softFill: Color,
    hairlineStroke: Stroke,
    accentDot: Color,
) {
    val w = size.width
    val h = size.height
    val heights = floatArrayOf(0.28f, 0.46f, 0.34f, 0.62f, 0.50f)
    val barWidth = w * 0.11f
    val gap = w * 0.06f
    val startX = (w - (heights.size * barWidth + (heights.size - 1) * gap)) / 2f
    val baselineY = h * 0.82f
    val corner = 4.dp.toPx()

    drawLine(
        color = subtle,
        start = Offset(w * 0.10f, baselineY),
        end = Offset(w * 0.90f, baselineY),
        strokeWidth = hairlineStroke.width,
        cap = StrokeCap.Round,
    )

    heights.forEachIndexed { idx, frac ->
        val barH = h * frac * 0.85f
        val left = startX + idx * (barWidth + gap)
        val top = baselineY - barH
        val isPeak = idx == 3
        drawStudySquircle(
            color = if (isPeak) softFill else subtle.copy(alpha = subtle.alpha * 0.5f),
            topLeft = Offset(left, top),
            size = Size(barWidth, barH),
            topLeftCornerPx = corner,
            topRightCornerPx = corner,
            bottomLeftCornerPx = 0f,
            bottomRightCornerPx = 0f,
        )
        drawStudySquircle(
            color = if (isPeak) primary else subtle,
            topLeft = Offset(left, top),
            size = Size(barWidth, barH),
            topLeftCornerPx = corner,
            topRightCornerPx = corner,
            bottomLeftCornerPx = 0f,
            bottomRightCornerPx = 0f,
            style = hairlineStroke,
        )
        if (isPeak) {
            drawCircle(
                color = accentDot,
                radius = 2.5.dp.toPx(),
                center = Offset(left + barWidth / 2f, top - 6.dp.toPx()),
            )
        }
    }
}

private fun DrawScope.drawTaskLedgerMotif(
    primary: Color,
    subtle: Color,
    softFill: Color,
    hairlineStroke: Stroke,
    accentDot: Color,
) {
    val w = size.width
    val h = size.height
    val rows = floatArrayOf(0.28f, 0.50f, 0.72f)
    val circleR = 5.5.dp.toPx()

    rows.forEachIndexed { idx, yFrac ->
        val y = h * yFrac
        val cx = w * 0.22f
        if (idx == 0) {
            drawCircle(color = softFill, radius = circleR, center = Offset(cx, y))
            drawCircle(color = primary, radius = circleR, center = Offset(cx, y), style = hairlineStroke)
            drawCircle(color = accentDot, radius = 2.dp.toPx(), center = Offset(cx, y))
        } else {
            drawCircle(color = subtle, radius = circleR, center = Offset(cx, y), style = hairlineStroke)
        }
        val lineEnd = w * (if (idx == 1) 0.74f else 0.84f)
        drawLine(
            color = if (idx == 0) primary else subtle,
            start = Offset(w * 0.36f, y),
            end = Offset(lineEnd, y),
            strokeWidth = hairlineStroke.width * 1.4f,
            cap = StrokeCap.Round,
        )
    }
}
