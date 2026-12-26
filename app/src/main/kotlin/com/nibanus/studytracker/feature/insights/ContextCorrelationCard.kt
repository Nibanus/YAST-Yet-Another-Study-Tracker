package com.nibanus.studytracker.feature.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.analytics.ContextCorrelationSummary
import com.nibanus.studytracker.core.model.analytics.FeelStat
import kotlin.math.roundToInt

internal const val CHECK_IN_EMPTY_PROMPT: String =
    "Log a couple of Energy & Sleep check-ins on Today to see your personal patterns here."

/**
 * Pure deterministic signed difference formatter for Sleep / Energy comparison headers
 * (e.g. `"+1h 15m"`, `"-25m"`, `"0m"`).
 */
internal fun formatCorrelationDiff(diffMs: Long): String =
    DurationFormatter.formatSignedDelta(diffMs)

/**
 * True when neither Sleep nor Energy yet has the minimum 2 sample days per side required for
 * noise-free comparison bars.
 */
internal fun needsMoreCheckInsForPatterns(summary: ContextCorrelationSummary): Boolean =
    !summary.hasSleepInsight && !summary.hasEnergyInsight

/**
 * Zero-AI, 100% deterministic Personal Sleep / Energy & Focus Feel Pattern Card for Insights v1.5.
 *
 * Surfaces strictly what has sufficient signal (`>= 2` days/side for Sleep and Energy comparisons;
 * stacked bar + counts + average durations for tagged [FocusFeel] sessions), falling back to a
 * calm 1-line check-in note before enough check-ins are logged.
 */
@Composable
fun ContextCorrelationCard(
    summary: ContextCorrelationSummary,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val showSleep = summary.hasSleepInsight &&
        summary.goodSleepAvgMs != null &&
        summary.shortSleepAvgMs != null
    val showEnergy = summary.hasEnergyInsight &&
        summary.highEnergyAvgMs != null &&
        summary.lowEnergyAvgMs != null
    val showFeels = summary.totalTaggedSessions > 0
    val showCheckInNote = needsMoreCheckInsForPatterns(summary)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Personal Patterns",
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Sleep · Energy · Feel",
                    style = typography.caption,
                    color = palette.inkTertiary,
                    maxLines = 1,
                )
            }

            if (showSleep) {
                val goodAvg = summary.goodSleepAvgMs ?: 0L
                val shortAvg = summary.shortSleepAvgMs ?: 0L
                ComparisonSection(
                    title = "Sleep vs Study Time",
                    topLabel = "7h+ sleep",
                    topAvgMs = goodAvg,
                    topDays = summary.goodSleepSampleDays,
                    bottomLabel = "<6h sleep",
                    bottomAvgMs = shortAvg,
                    bottomDays = summary.shortSleepSampleDays,
                    primaryBarColor = palette.positive,
                    secondaryBarColor = palette.inkSecondary.copy(alpha = 0.50f),
                )
            }

            if (showEnergy) {
                if (showSleep) HairlineDivider()
                val highAvg = summary.highEnergyAvgMs ?: 0L
                val lowAvg = summary.lowEnergyAvgMs ?: 0L
                ComparisonSection(
                    title = "Energy vs Study Time",
                    topLabel = "High energy (4–5)",
                    topAvgMs = highAvg,
                    topDays = summary.highEnergySampleDays,
                    bottomLabel = "Low energy (1–2)",
                    bottomAvgMs = lowAvg,
                    bottomDays = summary.lowEnergySampleDays,
                    primaryBarColor = accentColor,
                    secondaryBarColor = palette.inkSecondary.copy(alpha = 0.50f),
                )
            }

            if (showFeels) {
                if (showSleep || showEnergy) HairlineDivider()
                FocusFeelBreakdownSection(
                    feelStats = summary.feelBreakdown,
                    totalTaggedSessions = summary.totalTaggedSessions,
                )
            }

            if (showCheckInNote) {
                if (showFeels) HairlineDivider()
                Text(
                    text = CHECK_IN_EMPTY_PROMPT,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }
    }
}

@Composable
private fun ComparisonSection(
    title: String,
    topLabel: String,
    topAvgMs: Long,
    topDays: Int,
    bottomLabel: String,
    bottomAvgMs: Long,
    bottomDays: Int,
    primaryBarColor: Color,
    secondaryBarColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val diffMs = topAvgMs - bottomAvgMs
    val diffText = remember(diffMs) { formatCorrelationDiff(diffMs) }
    val diffTint = if (diffMs > 0L) palette.positive else palette.inkSecondary
    val maxAvg = maxOf(topAvgMs, bottomAvgMs, 1L)
    val topFraction = (topAvgMs.toDouble() / maxAvg.toDouble()).toFloat().coerceIn(0f, 1f)
    val bottomFraction = (bottomAvgMs.toDouble() / maxAvg.toDouble()).toFloat().coerceIn(0f, 1f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(shapes.chip)
                    .background(
                        if (diffMs > 0L) {
                            palette.positive.copy(alpha = if (palette.isDark) 0.16f else 0.12f)
                        } else {
                            palette.elevated
                        },
                        shapes.chip,
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "$diffText avg",
                    style = typography.caption.copy(fontFeatureSettings = "tnum, lnum"),
                    color = diffTint,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        ComparisonBarRow(
            label = topLabel,
            sampleDays = topDays,
            avgMs = topAvgMs,
            fillFraction = topFraction,
            barColor = primaryBarColor,
        )

        ComparisonBarRow(
            label = bottomLabel,
            sampleDays = bottomDays,
            avgMs = bottomAvgMs,
            fillFraction = bottomFraction,
            barColor = secondaryBarColor,
        )
    }
}

@Composable
private fun ComparisonBarRow(
    label: String,
    sampleDays: Int,
    avgMs: Long,
    fillFraction: Float,
    barColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val formattedAvg = remember(avgMs) { DurationFormatter.formatCompact(avgMs) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$label across $sampleDays days: average $formattedAvg per day"
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = label,
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "(${sampleDays}d)",
                    style = typography.caption,
                    color = palette.inkTertiary,
                    maxLines = 1,
                )
            }
            Text(
                text = "$formattedAvg/d",
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
                .drawWithCache {
                    val trackColor = palette.elevated
                    val cornerPx = size.height / 2f
                    val minFillW = if (fillFraction > 0f) 6.dp.toPx() else 0f
                    val fillW = (size.width * fillFraction).coerceAtLeast(minFillW).coerceAtMost(size.width)
                    onDrawBehind {
                        drawStudySquircle(
                            color = trackColor,
                            size = size,
                            topLeftCornerPx = cornerPx,
                        )
                        if (fillW > 0f) {
                            drawStudySquircle(
                                color = barColor,
                                size = Size(fillW, size.height),
                                topLeftCornerPx = cornerPx.coerceAtMost(fillW / 2f),
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun FocusFeelBreakdownSection(
    feelStats: List<FeelStat>,
    totalTaggedSessions: Int,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val stackFeelCards = LocalDensity.current.fontScale >= 1.3f

    val activeStats = remember(feelStats) { feelStats.filter { it.sessionCount > 0 } }
    val feelColors = mapOf(
        FocusFeel.DEEP to palette.positive,
        FocusFeel.STEADY to palette.accent,
        FocusFeel.SCATTERED to palette.warning,
    )
    val barSummary = remember(feelStats, totalTaggedSessions) {
        val parts = feelStats.filter { it.sessionCount > 0 }.joinToString(", ") { stat ->
            "${stat.feel.label}: ${stat.sessionCount} sessions averaging ${DurationFormatter.formatCompact(stat.averageDurationMs)}"
        }
        "Focus feel distribution across $totalTaggedSessions sessions: $parts"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Focus Feel",
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$totalTaggedSessions tagged",
                style = typography.caption,
                color = palette.inkTertiary,
                maxLines = 1,
            )
        }

        // Stacked proportional bar rendered via drawWithCache
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .semantics { contentDescription = barSummary }
                .drawWithCache {
                    val gapPx = 2.dp.toPx()
                    val count = activeStats.size
                    val totalGap = gapPx * (count - 1).coerceAtLeast(0)
                    val usableW = (size.width - totalGap).coerceAtLeast(1f)
                    val cornerPx = size.height / 2f
                    val total = totalTaggedSessions.coerceAtLeast(1).toFloat()

                    val segments = ArrayList<Triple<Float, Float, Color>>(count)
                    var cursorX = 0f
                    activeStats.forEachIndexed { idx, stat ->
                        val frac = stat.sessionCount.toFloat() / total
                        val segW = if (idx == activeStats.lastIndex) {
                            (size.width - cursorX).coerceAtLeast(3.dp.toPx())
                        } else {
                            (usableW * frac).coerceAtLeast(3.dp.toPx())
                        }.coerceAtMost((size.width - cursorX).coerceAtLeast(0f))
                        segments.add(
                            Triple(
                                cursorX,
                                segW,
                                feelColors[stat.feel] ?: palette.accent,
                            ),
                        )
                        cursorX += segW + gapPx
                    }

                    onDrawBehind {
                        for ((left, segW, color) in segments) {
                            if (segW > 0f) {
                                drawStudySquircle(
                                    color = color,
                                    topLeft = Offset(left, 0f),
                                    size = Size(segW, size.height),
                                    topLeftCornerPx = cornerPx.coerceAtMost(segW / 2f),
                                )
                            }
                        }
                    }
                },
        )

        // Counts & average duration per feel
        if (stackFeelCards) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                feelStats.forEach { stat ->
                    FocusFeelStatChip(
                        stat = stat,
                        tint = feelColors[stat.feel] ?: palette.accent,
                        totalTaggedSessions = totalTaggedSessions,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                feelStats.forEach { stat ->
                    FocusFeelStatChip(
                        stat = stat,
                        tint = feelColors[stat.feel] ?: palette.accent,
                        totalTaggedSessions = totalTaggedSessions,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusFeelStatChip(
    stat: FeelStat,
    tint: Color,
    totalTaggedSessions: Int,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val sharePct = if (totalTaggedSessions > 0) {
        ((stat.sessionCount.toFloat() / totalTaggedSessions.toFloat()) * 100f).roundToInt()
    } else {
        0
    }
    val avgText = if (stat.sessionCount > 0) {
        "avg ${DurationFormatter.formatCompact(stat.averageDurationMs)}"
    } else {
        "—"
    }

    Column(
        modifier = modifier
            .clip(shapes.chip)
            .background(palette.elevated, shapes.chip)
            .border(0.5.dp, palette.hairline, shapes.chip)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
            Text(
                text = stat.feel.label,
                style = typography.caption,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "${stat.sessionCount} · $sharePct%",
            style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = avgText,
            style = typography.caption.copy(fontFeatureSettings = "tnum, lnum"),
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
