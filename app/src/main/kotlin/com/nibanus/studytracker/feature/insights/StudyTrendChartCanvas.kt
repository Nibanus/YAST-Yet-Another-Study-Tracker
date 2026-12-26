package com.nibanus.studytracker.feature.insights

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.FrostedSurface
import com.nibanus.studytracker.core.designsystem.components.LocalHazeState
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.analytics.PeriodSeriesBucket
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val TOOLTIP_DAY_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
private val TOOLTIP_MONTH_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
private val A11Y_WEEKDAY_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())
private val A11Y_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM d", Locale.getDefault())

private val ChartMorphSpring = spring<Float>(
    dampingRatio = 1.0f,
    stiffness = 400f,
)

private const val SCRUB_TOUCH_SLOP_DP = 8f
private const val SCRUB_HORIZONTAL_LOCK_RATIO = 1.25f

private data class CachedBarRect(
    val left: Float,
    val width: Float,
    val centerX: Float,
    val fullTop: Float,
    val fullHeight: Float,
    val cornerPx: Float,
    val isRestDay: Boolean,
    val activeMs: Long,
)

/**
 * Apple-Health-grade 120Hz interactive study trend chart rendered via zero-allocation
 * `drawWithCache` + draw-phase-only scrub state.
 *
 * Craft guarantees:
 * - G2 continuous squircle vertical bars (`drawStudySquircle`) with subtle vertical gradient fills.
 * - Optional smooth cubic-Bézier `SMA_7` rolling trend overlay curve on `WEEK` & `MONTH`.
 * - Crisp Y-axis `tnum` gridlines + dashed daily goal reference line.
 * - Scroll-safe horizontal touch-scrub (`8.dp` touch slop + `1.25x` horizontal/vertical ratio lock)
 *   firing rate-limited `haptics.scrubTick()` on every bucket crossing.
 * - Non-occluding [FrostedSurface] floating inspection pill positioned strictly above the plot area.
 */
@Composable
fun StudyTrendChartCanvas(
    buckets: List<PeriodSeriesBucket>,
    period: AnalyticsPeriod,
    dailyGoalMs: Long,
    dailyAverageMs: Long,
    accentColor: Color,
    seriesSma7Ms: List<Long> = emptyList(),
    showSma7Curve: Boolean = period == AnalyticsPeriod.WEEK || period == AnalyticsPeriod.MONTH,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    // Draw-phase-only scrub state — NEVER read inside outer chart composition!
    val scrubbedIndex: MutableIntState = remember(buckets, period) { mutableIntStateOf(-1) }
    val scrubAnchorX: MutableFloatState = remember(buckets, period) { mutableFloatStateOf(0f) }
    var chartPlotLeftPx by remember { mutableFloatStateOf(0f) }
    var chartPlotWidthPx by remember { mutableFloatStateOf(1f) }

    val morphProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(buckets, period, accentColor, reducedMotion) {
        if (reducedMotion) {
            morphProgress.snapTo(1f)
        } else {
            morphProgress.snapTo(0.15f)
            morphProgress.animateTo(1f, animationSpec = ChartMorphSpring)
        }
    }

    val touchSlopPx = with(density) { SCRUB_TOUCH_SLOP_DP.dp.toPx() }
    val showGoalLine = (period == AnalyticsPeriod.WEEK || period == AnalyticsPeriod.MONTH) && dailyGoalMs > 0L

    val maxBucketMs = remember(buckets, seriesSma7Ms, dailyGoalMs, showGoalLine, showSma7Curve) {
        var peak = 0L
        for (b in buckets) {
            if (b.totalActiveMs > peak) peak = b.totalActiveMs
        }
        if (showSma7Curve) {
            for (s in seriesSma7Ms) {
                if (s > peak) peak = s
            }
        }
        if (showGoalLine && dailyGoalMs > peak) {
            peak = dailyGoalMs
        }
        computeNiceYAxisMaxMs(peak, period)
    }

    val chartAccessibilityDesc = remember(buckets, period, dailyGoalMs, showGoalLine) {
        val periodName = period.name.lowercase(Locale.US)
        val total = buckets.sumOf { it.totalActiveMs }
        if (total <= 0L) {
            "Study trend for $periodName: no study sessions recorded."
        } else {
            val totalSpoken = formatSpokenDuration(total, includeSeconds = false)
            val peak = buckets.maxByOrNull { it.totalActiveMs }
            val peakPhrase = if (peak != null && peak.totalActiveMs > 0L) {
                val peakLabel = when (period) {
                    AnalyticsPeriod.DAY -> {
                        val hr = peak.label.toIntOrNull() ?: 0
                        String.format(Locale.US, "%02d:00", hr)
                    }
                    AnalyticsPeriod.WEEK -> peak.startDayKey.toLocalDate().format(A11Y_WEEKDAY_FORMAT)
                    AnalyticsPeriod.MONTH -> peak.startDayKey.toLocalDate().format(A11Y_DATE_FORMAT)
                    AnalyticsPeriod.YEAR -> peak.startDayKey.toLocalDate().format(TOOLTIP_MONTH_FORMAT)
                }
                ", peak $peakLabel ${formatSpokenDuration(peak.totalActiveMs, includeSeconds = false)}"
            } else {
                ""
            }
            val goalPhrase = if (showGoalLine && dailyGoalMs > 0L) {
                val metDays = buckets.count { it.totalActiveMs >= dailyGoalMs }
                if (metDays > 0) ", $metDays ${if (metDays == 1) "day" else "days"} met daily goal" else ""
            } else {
                ""
            }
            "Study trend for $periodName: total $totalSpoken$peakPhrase$goalPhrase. Touch and slide horizontally to inspect individual bars."
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = chartAccessibilityDesc },
    ) {
        // Isolated non-occluding floating tooltip header rail above the chart plot area.
        TrendTooltipRail(
            buckets = buckets,
            period = period,
            dailyAverageMs = dailyAverageMs,
            accentColor = accentColor,
            scrubbedIndexState = scrubbedIndex,
            scrubAnchorXState = scrubAnchorX,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .pointerInput(buckets, dailyGoalMs, touchSlopPx) {
                    if (buckets.isEmpty()) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var lockedToScrub = false
                        var yieldedToScroll = false
                        var movedPastSlop = false
                        var lastBucketIdx = -1

                        fun updateScrubAt(x: Float) {
                            val idx = mapXToBucketIndex(
                                x = x,
                                plotLeft = chartPlotLeftPx,
                                plotWidth = chartPlotWidthPx,
                                count = buckets.size,
                            )
                            val centerX = bucketCenterX(
                                index = idx,
                                plotLeft = chartPlotLeftPx,
                                plotWidth = chartPlotWidthPx,
                                count = buckets.size,
                            )
                            scrubAnchorX.floatValue = centerX
                            if (idx != lastBucketIdx) {
                                lastBucketIdx = idx
                                scrubbedIndex.intValue = idx
                                val bucketMs = buckets[idx].totalActiveMs
                                haptic.scrubTick(
                                    emphasis = showGoalLine && bucketMs >= dailyGoalMs,
                                )
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!lockedToScrub && !yieldedToScroll && !movedPastSlop) {
                                    // Clean single tap toggles inspection on that bucket.
                                    val tappedIdx = mapXToBucketIndex(
                                        x = change.position.x,
                                        plotLeft = chartPlotLeftPx,
                                        plotWidth = chartPlotWidthPx,
                                        count = buckets.size,
                                    )
                                    if (scrubbedIndex.intValue == tappedIdx) {
                                        scrubbedIndex.intValue = -1
                                    } else {
                                        scrubAnchorX.floatValue = bucketCenterX(
                                            index = tappedIdx,
                                            plotLeft = chartPlotLeftPx,
                                            plotWidth = chartPlotWidthPx,
                                            count = buckets.size,
                                        )
                                        scrubbedIndex.intValue = tappedIdx
                                        haptic.scrubTick(
                                            emphasis = showGoalLine &&
                                                buckets[tappedIdx].totalActiveMs >= dailyGoalMs,
                                        )
                                    }
                                } else if (lockedToScrub) {
                                    scrubbedIndex.intValue = -1
                                }
                                break
                            }

                            val dx = abs(change.position.x - downPos.x)
                            val dy = abs(change.position.y - downPos.y)
                            val distance = hypot(dx, dy)

                            if (!lockedToScrub && !yieldedToScroll) {
                                if (distance >= touchSlopPx) {
                                    movedPastSlop = true
                                    if (dy > dx * SCRUB_HORIZONTAL_LOCK_RATIO) {
                                        // Vertical scroll intent: yield immediately to LazyColumn.
                                        yieldedToScroll = true
                                    } else if (dx >= dy * SCRUB_HORIZONTAL_LOCK_RATIO) {
                                        lockedToScrub = true
                                        change.consume()
                                        updateScrubAt(change.position.x)
                                    }
                                }
                            } else if (lockedToScrub) {
                                change.consume()
                                updateScrubAt(change.position.x)
                            }
                        }
                    }
                }
                .drawWithCache {
                    val captionStyle = typography.caption
                    val yLabelColor = palette.inkTertiary
                    val xLabelColor = palette.inkSecondary
                    val hairlineColor = palette.hairline
                    val goalLineColor = accentColor.copy(alpha = if (palette.isDark) 0.42f else 0.36f)
                    val smaColor = palette.positive
                    val restMarkerColor = palette.inkTertiary.copy(alpha = 0.45f)
                    val haloColor = accentColor.copy(alpha = 0.26f)
                    val coreDotColor = palette.raised
                    val scrubHairlineColor = accentColor.copy(alpha = 0.72f)
                    val activeOutlineColor = if (palette.isDark) {
                        Color.White.copy(alpha = 0.45f)
                    } else {
                        accentColor
                    }

                    // Measure Y-axis ticks (0, mid, max) once in cache.
                    val yTickValues = longArrayOf(0L, maxBucketMs / 2L, maxBucketMs)
                    val yLabelLayouts: List<TextLayoutResult> = yTickValues.map { tickMs ->
                        textMeasurer.measure(
                            text = formatYAxisTick(tickMs),
                            style = captionStyle.copy(color = yLabelColor),
                            maxLines = 1,
                        )
                    }
                    val maxYLabelWidth = yLabelLayouts.maxOfOrNull { it.size.width } ?: 0

                    val topPadPx = 10.dp.toPx()
                    val bottomLabelSpacePx = 22.dp.toPx()
                    val plotLeft = maxYLabelWidth + 10.dp.toPx()
                    val plotRight = size.width - 4.dp.toPx()
                    val plotWidth = (plotRight - plotLeft).coerceAtLeast(1f)
                    val plotBottom = size.height - bottomLabelSpacePx
                    val plotHeight = (plotBottom - topPadPx).coerceAtLeast(1f)

                    chartPlotLeftPx = plotLeft
                    chartPlotWidthPx = plotWidth

                    val count = buckets.size
                    val slotWidth = if (count > 0) plotWidth / count else plotWidth
                    val barFillRatio = when {
                        count <= 7 -> 0.56f
                        count <= 12 -> 0.62f
                        else -> 0.70f
                    }
                    val barWidth = (slotWidth * barFillRatio).coerceIn(3.dp.toPx(), 30.dp.toPx())
                    val maxCorner = (barWidth * 0.36f).coerceIn(2.dp.toPx(), 7.dp.toPx())
                    val minVisibleHeight = 3.dp.toPx()

                    val bars = ArrayList<CachedBarRect>(count)
                    for (i in 0 until count) {
                        val b = buckets[i]
                        val centerX = plotLeft + (i + 0.5f) * slotWidth
                        val left = centerX - barWidth / 2f
                        val frac = if (maxBucketMs > 0L) {
                            (b.totalActiveMs.toDouble() / maxBucketMs.toDouble()).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val h = if (b.totalActiveMs > 0L) {
                            (plotHeight * frac).coerceAtLeast(minVisibleHeight)
                        } else {
                            0f
                        }
                        bars.add(
                            CachedBarRect(
                                left = left,
                                width = barWidth,
                                centerX = centerX,
                                fullTop = plotBottom - h,
                                fullHeight = h,
                                cornerPx = maxCorner.coerceAtMost(h / 2f),
                                isRestDay = b.isRestDay,
                                activeMs = b.totalActiveMs,
                            ),
                        )
                    }

                    // Pre-build reusable vertical gradient brushes (full & dimmed sibling).
                    val barTopColor = lerp(accentColor, Color.White, if (palette.isDark) 0.12f else 0.05f)
                    val barBottomColor = accentColor.copy(alpha = if (palette.isDark) 0.62f else 0.78f)
                    val activeBarBrush = Brush.verticalGradient(
                        0f to barTopColor,
                        1f to barBottomColor,
                        startY = topPadPx,
                        endY = plotBottom,
                    )
                    val dimmedBarBrush = Brush.verticalGradient(
                        0f to barTopColor.copy(alpha = 0.32f),
                        1f to barBottomColor.copy(alpha = 0.18f),
                        startY = topPadPx,
                        endY = plotBottom,
                    )

                    // Pre-build smooth cubic-Bézier Path for SMA_7 trend overlay on WEEK/MONTH.
                    val smaPath: Path? = if (
                        showSma7Curve &&
                        seriesSma7Ms.size == count &&
                        count >= 2 &&
                        seriesSma7Ms.any { it > 0L }
                    ) {
                        val pts = ArrayList<Offset>(count)
                        for (i in 0 until count) {
                            val smaMs = seriesSma7Ms[i]
                            if (smaMs <= 0L && i > 0 && buckets[i].totalActiveMs == 0L) continue
                            val frac = (smaMs.toDouble() / maxBucketMs.toDouble()).toFloat().coerceIn(0f, 1f)
                            pts.add(Offset(bars[i].centerX, plotBottom - plotHeight * frac))
                        }
                        if (pts.size >= 2) buildSmoothCubicPath(pts) else null
                    } else {
                        null
                    }

                    // Pre-measure visible X-axis tick labels.
                    val xLabelEntries = ArrayList<Pair<Float, TextLayoutResult>>()
                    val xStep = when (period) {
                        AnalyticsPeriod.DAY -> 6
                        AnalyticsPeriod.WEEK -> 1
                        AnalyticsPeriod.MONTH -> 7
                        AnalyticsPeriod.YEAR -> 2
                    }
                    for (i in 0 until count) {
                        val isLastLabel = period == AnalyticsPeriod.MONTH && i == count - 1 && (count - 1) % xStep >= 4
                        if (i % xStep == 0 || isLastLabel) {
                            val labelText = if (period == AnalyticsPeriod.YEAR) {
                                buckets[i].label.take(3)
                            } else {
                                buckets[i].label
                            }
                            val layout = textMeasurer.measure(
                                text = labelText,
                                style = captionStyle.copy(color = xLabelColor),
                                maxLines = 1,
                            )
                            xLabelEntries.add(bars[i].centerX to layout)
                        }
                    }

                    val gridStrokePx = 0.5.dp.toPx()
                    val goalDashEffect = PathEffect.dashPathEffect(
                        floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                        0f,
                    )
                    val goalStrokePx = 1.dp.toPx()
                    val smaStroke = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    val activeOutlineStroke = Stroke(width = 1.dp.toPx())
                    val scrubHairlineWidth = 1.dp.toPx()
                    val restPillHeight = 2.5.dp.toPx()
                    val haloRadius = 7.dp.toPx()
                    val dotRadius = 3.5.dp.toPx()
                    val coreRadius = 1.5.dp.toPx()

                    val goalY = if (showGoalLine && maxBucketMs > 0L) {
                        val frac = (dailyGoalMs.toDouble() / maxBucketMs.toDouble()).toFloat().coerceIn(0f, 1f)
                        plotBottom - plotHeight * frac
                    } else {
                        -1f
                    }

                    onDrawBehind {
                        val progress = morphProgress.value.coerceIn(0f, 1f)
                        val activeIdx = scrubbedIndex.intValue

                        // 1. Horizontal Y-axis gridlines & cached tnum labels.
                        for (t in yTickValues.indices) {
                            val frac = t / 2f
                            val y = plotBottom - plotHeight * frac
                            drawLine(
                                color = hairlineColor,
                                start = Offset(plotLeft, y),
                                end = Offset(plotRight, y),
                                strokeWidth = gridStrokePx,
                            )
                            val layout = yLabelLayouts[t]
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(
                                    x = (plotLeft - layout.size.width - 8.dp.toPx()).coerceAtLeast(0f),
                                    y = (y - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height),
                                ),
                            )
                        }

                        // 2. Dashed daily goal reference line.
                        if (goalY in topPadPx..plotBottom) {
                            drawLine(
                                color = goalLineColor,
                                start = Offset(plotLeft, goalY),
                                end = Offset(plotRight, goalY),
                                strokeWidth = goalStrokePx,
                                pathEffect = goalDashEffect,
                            )
                        }

                        // 3. G2 squircle vertical bars with sibling dimming during scrub.
                        for (i in bars.indices) {
                            val bar = bars[i]
                            val isSelected = activeIdx == i
                            val hasScrub = activeIdx >= 0

                            if (bar.fullHeight > 0f) {
                                val animatedH = (bar.fullHeight * progress).coerceAtLeast(1.5f)
                                val top = plotBottom - animatedH
                                val corner = bar.cornerPx.coerceAtMost(animatedH / 2f)
                                val brush = if (hasScrub && !isSelected) dimmedBarBrush else activeBarBrush

                                drawStudySquircle(
                                    brush = brush,
                                    topLeft = Offset(bar.left, top),
                                    size = Size(bar.width, animatedH),
                                    topLeftCornerPx = corner,
                                    topRightCornerPx = corner,
                                    bottomLeftCornerPx = 1.dp.toPx().coerceAtMost(corner),
                                    bottomRightCornerPx = 1.dp.toPx().coerceAtMost(corner),
                                )

                                if (isSelected) {
                                    drawStudySquircle(
                                        color = activeOutlineColor,
                                        topLeft = Offset(bar.left, top),
                                        size = Size(bar.width, animatedH),
                                        topLeftCornerPx = corner,
                                        topRightCornerPx = corner,
                                        bottomLeftCornerPx = 1.dp.toPx().coerceAtMost(corner),
                                        bottomRightCornerPx = 1.dp.toPx().coerceAtMost(corner),
                                        style = activeOutlineStroke,
                                    )
                                }
                            } else if (bar.isRestDay) {
                                // Subtle humane Rest Day baseline marker.
                                val restW = (bar.width * 0.65f).coerceAtLeast(3.dp.toPx())
                                drawStudySquircle(
                                    color = restMarkerColor,
                                    topLeft = Offset(bar.centerX - restW / 2f, plotBottom - restPillHeight),
                                    size = Size(restW, restPillHeight),
                                    topLeftCornerPx = restPillHeight / 2f,
                                )
                            }
                        }

                        // 4. Optional smooth cubic-Bézier SMA_7 rolling trend curve.
                        if (smaPath != null && progress > 0.25f) {
                            drawPath(
                                path = smaPath,
                                color = smaColor.copy(alpha = (if (activeIdx >= 0) 0.45f else 0.90f) * progress),
                                style = smaStroke,
                            )
                        }

                        // 5. Active scrub hairline + glowing anchor dot.
                        if (activeIdx in bars.indices) {
                            val activeBar = bars[activeIdx]
                            val anchorY = if (activeBar.fullHeight > 0f) {
                                plotBottom - (activeBar.fullHeight * progress)
                            } else {
                                plotBottom
                            }
                            drawLine(
                                color = scrubHairlineColor,
                                start = Offset(activeBar.centerX, topPadPx),
                                end = Offset(activeBar.centerX, plotBottom),
                                strokeWidth = scrubHairlineWidth,
                            )
                            val dotCenter = Offset(activeBar.centerX, anchorY)
                            drawCircle(color = haloColor, radius = haloRadius, center = dotCenter)
                            drawCircle(color = accentColor, radius = dotRadius, center = dotCenter)
                            drawCircle(color = coreDotColor, radius = coreRadius, center = dotCenter)
                        }

                        // 6. Cached X-axis tick labels.
                        val xLabelTop = plotBottom + 6.dp.toPx()
                        for ((centerX, layout) in xLabelEntries) {
                            val clampedX = (centerX - layout.size.width / 2f)
                                .coerceIn(plotLeft, (size.width - layout.size.width).coerceAtLeast(plotLeft))
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(clampedX, xLabelTop),
                            )
                        }
                    }
                },
        )
    }
}

/**
 * Isolated floating tooltip leaf rail reading [scrubbedIndexState] & [scrubAnchorXState]
 * strictly inside this small composable so scrubbing never recomposes the chart canvas!
 */
@Composable
private fun TrendTooltipRail(
    buckets: List<PeriodSeriesBucket>,
    period: AnalyticsPeriod,
    dailyAverageMs: Long,
    accentColor: Color,
    scrubbedIndexState: MutableIntState,
    scrubAnchorXState: MutableFloatState,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val hazeState = LocalHazeState.current

    val activeIdx = scrubbedIndexState.intValue
    val activeBucket = buckets.getOrNull(activeIdx)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val maxWidthPx = constraints.maxWidth.toFloat()

        if (activeBucket == null) {
            Text(
                text = "Touch & slide across bars to inspect",
                style = typography.caption,
                color = palette.inkTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            var tooltipWidthPx by remember { mutableIntStateOf(0) }
            val dateLabel = formatTooltipBucketLabel(activeBucket, period)
            val durationLabel = DurationFormatter.formatCompact(activeBucket.totalActiveMs)
            val comparisonText = buildTooltipComparison(
                bucket = activeBucket,
                period = period,
                dailyAverageMs = dailyAverageMs,
            )

            FrostedSurface(
                hazeState = hazeState,
                shape = shapes.pill,
                blurRadius = 18.dp,
                ambientGlowColor = accentColor.copy(alpha = 0.14f),
                modifier = Modifier
                    .onSizeChanged { tooltipWidthPx = it.width }
                    .graphicsLayer {
                        val anchorX = scrubAnchorXState.floatValue
                        val targetX = anchorX - (tooltipWidthPx / 2f)
                        val maxOffset = (maxWidthPx - tooltipWidthPx).coerceAtLeast(0f)
                        translationX = targetX.coerceIn(0f, maxOffset)
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dateLabel,
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "·",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                    Text(
                        text = durationLabel,
                        style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
                        color = palette.inkPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (comparisonText != null) {
                        Text(
                            text = "·",
                            style = typography.caption,
                            color = palette.inkTertiary,
                        )
                        Text(
                            text = comparisonText,
                            style = typography.caption,
                            color = if (comparisonText.startsWith("+")) palette.positive else palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun formatTooltipBucketLabel(
    bucket: PeriodSeriesBucket,
    period: AnalyticsPeriod,
): String = when (period) {
    AnalyticsPeriod.DAY -> {
        val hour = bucket.label.toIntOrNull() ?: 0
        val nextHour = (hour + 1) % 24
        String.format(Locale.US, "%02d:00–%02d:00", hour, nextHour)
    }

    AnalyticsPeriod.WEEK, AnalyticsPeriod.MONTH -> {
        bucket.startDayKey.toLocalDate().format(TOOLTIP_DAY_FORMAT)
    }

    AnalyticsPeriod.YEAR -> {
        bucket.startDayKey.toLocalDate().format(TOOLTIP_MONTH_FORMAT)
    }
}

private fun buildTooltipComparison(
    bucket: PeriodSeriesBucket,
    period: AnalyticsPeriod,
    dailyAverageMs: Long,
): String? {
    if (bucket.totalActiveMs <= 0L) {
        return if (bucket.isRestDay) "Rest day" else null
    }
    if (period == AnalyticsPeriod.DAY || period == AnalyticsPeriod.YEAR) return null
    if (dailyAverageMs <= 0L) return null
    val pctDelta = (((bucket.totalActiveMs - dailyAverageMs).toDouble() / dailyAverageMs.toDouble()) * 100.0)
        .roundToInt()
    return when {
        pctDelta > 0 -> "+$pctDelta% vs avg"
        pctDelta < 0 -> "$pctDelta% vs avg"
        else -> "On avg"
    }
}

private fun mapXToBucketIndex(
    x: Float,
    plotLeft: Float,
    plotWidth: Float,
    count: Int,
): Int {
    if (count <= 1) return 0
    val rel = ((x - plotLeft) / plotWidth.coerceAtLeast(1f)).coerceIn(0f, 0.9999f)
    return (rel * count).toInt().coerceIn(0, count - 1)
}

private fun bucketCenterX(
    index: Int,
    plotLeft: Float,
    plotWidth: Float,
    count: Int,
): Float {
    if (count <= 0) return plotLeft
    val slotWidth = plotWidth / count
    return plotLeft + (index + 0.5f) * slotWidth
}

private fun buildSmoothCubicPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    if (points.size == 1) return path
    if (points.size == 2) {
        path.lineTo(points[1].x, points[1].y)
        return path
    }
    val tension = 0.25f
    for (i in 0 until points.lastIndex) {
        val p0 = points[(i - 1).coerceAtLeast(0)]
        val p1 = points[i]
        val p2 = points[i + 1]
        val p3 = points[(i + 2).coerceAtMost(points.lastIndex)]

        val c1x = p1.x + (p2.x - p0.x) * tension
        val c1y = (p1.y + (p2.y - p0.y) * tension).coerceIn(minOf(p1.y, p2.y), maxOf(p1.y, p2.y))
        val c2x = p2.x - (p3.x - p1.x) * tension
        val c2y = (p2.y - (p3.y - p1.y) * tension).coerceIn(minOf(p1.y, p2.y), maxOf(p1.y, p2.y))

        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
    return path
}

private fun computeNiceYAxisMaxMs(peakMs: Long, period: AnalyticsPeriod): Long {
    val minCeiling = when (period) {
        AnalyticsPeriod.DAY -> 30L * 60_000L
        AnalyticsPeriod.WEEK, AnalyticsPeriod.MONTH -> 60L * 60_000L
        AnalyticsPeriod.YEAR -> 10L * 3_600_000L
    }
    val target = maxOf(peakMs, minCeiling)
    val candidates = when (period) {
        AnalyticsPeriod.DAY -> longArrayOf(
            30L * 60_000L,
            60L * 60_000L,
        )

        AnalyticsPeriod.YEAR -> longArrayOf(
            10L * 3_600_000L,
            20L * 3_600_000L,
            40L * 3_600_000L,
            60L * 3_600_000L,
            80L * 3_600_000L,
            100L * 3_600_000L,
            150L * 3_600_000L,
            200L * 3_600_000L,
            300L * 3_600_000L,
            400L * 3_600_000L,
        )

        else -> longArrayOf(
            60L * 60_000L,
            2L * 3_600_000L,
            4L * 3_600_000L,
            6L * 3_600_000L,
            8L * 3_600_000L,
            10L * 3_600_000L,
            12L * 3_600_000L,
            16L * 3_600_000L,
            20L * 3_600_000L,
            24L * 3_600_000L,
        )
    }
    for (c in candidates) {
        if (target <= c) return c
    }
    // Round up to next even hour multiple beyond largest preset.
    val hours = ((target + 3_599_999L) / 3_600_000L)
    val step = if (period == AnalyticsPeriod.YEAR) 50L else 2L
    val niceHours = ((hours + step - 1L) / step) * step
    return niceHours * 3_600_000L
}

private fun formatYAxisTick(ms: Long): String {
    if (ms <= 0L) return "0h"
    val mins = ms / 60_000L
    return if (mins < 60L) {
        "${mins}m"
    } else if (mins % 60L == 0L) {
        "${mins / 60L}h"
    } else {
        String.format(Locale.US, "%.1fh", mins / 60.0)
    }
}
