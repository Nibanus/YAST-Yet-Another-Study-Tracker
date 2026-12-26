package com.nibanus.studytracker.feature.timeline

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimelineBlock
import com.nibanus.studytracker.core.model.TimelineDayLayout
import com.nibanus.studytracker.core.model.TimelineGridCalculator
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal const val DEFAULT_TIMELINE_HOUR_HEIGHT_DP = 56f
internal const val TIMELINE_TOP_PADDING_DP = 12f
private const val MIN_HOUR_HEIGHT_DP = 36f
private const val ZOOMED_2X_HOUR_HEIGHT_DP = 112f
private const val MAX_HOUR_HEIGHT_DP = 120f
private const val PAUSE_CUTOUT_VISIBILITY_THRESHOLD_MS = 15_000L
private const val SCRUB_HOLD_ENGAGE_MS = 110L

private val BLOCK_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private val A11Y_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

private data class PositionedBlock(
    val block: TimelineBlock,
    val laneIndex: Int,
    val laneCount: Int,
)

private data class CachedAxisTick(
    val yPx: Float,
    val labelLayout: TextLayoutResult,
)

private data class CachedQuarterTick(
    val yPx: Float,
    val isHalfHour: Boolean,
)

private data class CachedPauseCutoutRect(
    val rect: Rect,
    val clipPath: Path,
)

private data class CachedBlockDrawItem(
    val sessionId: String,
    val subjectName: String,
    val rect: Rect,
    val porcelainBrush: Brush,
    val borderColor: Color,
    val specularTopColor: Color,
    val dotColor: Color,
    val dotCenter: Offset,
    val dotRadiusPx: Float,
    val pauseCutouts: List<CachedPauseCutoutRect>,
    val titleLayout: TextLayoutResult?,
    val titleOffset: Offset,
    val durationLayout: TextLayoutResult?,
    val durationOffset: Offset,
    val metaLayout: TextLayoutResult?,
    val metaOffset: Offset,
    val extraMetaLayout: TextLayoutResult?,
    val extraMetaOffset: Offset,
)

/**
 * Computes the smart auto-scroll target logical minute when opening Timeline or switching days:
 * - If blocks exist, lands `45m` before the first study block so work is centered immediately.
 * - Otherwise on Today, lands `2h` before current time (`now - 120m`).
 * - Otherwise `0f`.
 */
internal fun computeSmartTimelineTargetMinute(
    dayLayout: TimelineDayLayout,
    isViewingToday: Boolean,
    nowUtcMs: Long,
): Float {
    val firstStart = dayLayout.blocks.minOfOrNull { it.startMinuteOfLogicalDay }
    if (firstStart != null) {
        return (firstStart - 45f).coerceAtLeast(0f)
    }
    if (isViewingToday) {
        val nowMin = computeCurrentLogicalMinute(
            nowUtcMs = nowUtcMs,
            dayStartUtcMs = dayLayout.dayStartUtcMs,
            dayDurationMinutes = dayLayout.dayDurationMinutes,
        )
        if (nowMin >= 0f) {
            return (nowMin - 120f).coerceAtLeast(0f)
        }
    }
    return 0f
}

/**
 * High-FPS custom Canvas 24-hour continuous timeline anchored to `dayLayout.dayResetMinutes`
 * (05-ui-ux-craft-upgrade.md §3 Hit #9).
 *
 * Consumer craft upgrades:
 * - Porcelain G2 continuous squircle study blocks with subtle vertical luminance gradient +
 *   `1.dp` top inner specular catchlight.
 * - 120Hz draw-phase press-and-hold (`110ms`) vertical scrub hairline cursor displaying live
 *   `tnum` wall-clock timestamp pill + hovered subject/pause readout with `haptic.scrubTick()`
 *   on 10-minute notches — yielding cleanly to normal 1-finger vertical scrolling!
 * - Multi-touch pinch-to-zoom (`36..120 dp/hr`) activating strictly on `>= 2` pointers.
 * - Editorial [GeometricEmptyState] with `TIMELINE_HORIZON` motif when empty.
 */
@Composable
fun ContinuousTimelineCanvas(
    dayLayout: TimelineDayLayout,
    isViewingToday: Boolean,
    subjectsById: Map<String, Subject>,
    activeSubTopics: List<SubTopic>,
    activeTags: List<Tag>,
    clock: MonotonicClock,
    onBlockClick: (sessionId: String) -> Unit,
    onAddManualSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val subjectPalette = StudyTrackerThemeTokens.subjectPalette
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    var rawHourHeightDp by rememberSaveable { mutableFloatStateOf(DEFAULT_TIMELINE_HOUR_HEIGHT_DP) }
    var isPinchingNow by remember { mutableStateOf(false) }

    val animatedHourHeightDp by animateFloatAsState(
        targetValue = rawHourHeightDp,
        animationSpec = StudyTrackerMotion.SpringSettle.respectingReducedMotion(reducedMotion),
        label = "timelineHourHeight",
    )
    val effectiveHourHeightDp = if (isPinchingNow) rawHourHeightDp else animatedHourHeightDp
    val currentEffectiveHourHeightDp by rememberUpdatedState(effectiveHourHeightDp)

    if (dayLayout.blocks.isEmpty()) {
        ContinuousTimelineEmptyState(
            dayResetMinutes = dayLayout.dayResetMinutes,
            isViewingToday = isViewingToday,
            onAddManualSession = onAddManualSession,
            modifier = modifier,
        )
        return
    }

    val zoneId = remember(clock) { clock.systemZoneId() }
    val subTopicsById = remember(activeSubTopics) { activeSubTopics.associateBy { it.id } }
    val tagsById = remember(activeTags) { activeTags.associateBy { it.id } }

    // Live current-time logical minute (updated every 30s, read strictly in Draw phase).
    val currentLogicalMinute = remember(dayLayout.studyDayKey, dayLayout.dayStartUtcMs, isViewingToday) {
        mutableFloatStateOf(
            if (isViewingToday) {
                computeCurrentLogicalMinute(
                    nowUtcMs = clock.currentWallUtcMs(),
                    dayStartUtcMs = dayLayout.dayStartUtcMs,
                    dayDurationMinutes = dayLayout.dayDurationMinutes,
                )
            } else {
                -1f
            },
        )
    }

    // 120Hz press-and-hold vertical scrub cursor state (read strictly in Draw phase).
    val scrubMinuteState = remember(dayLayout.studyDayKey) { mutableFloatStateOf(-1f) }
    var lastScrubTenMinNotch by remember(dayLayout.studyDayKey) { mutableIntStateOf(-1) }

    LaunchedEffect(isViewingToday, dayLayout.dayStartUtcMs, dayLayout.dayDurationMinutes) {
        if (!isViewingToday) {
            currentLogicalMinute.floatValue = -1f
            return@LaunchedEffect
        }
        while (true) {
            currentLogicalMinute.floatValue = computeCurrentLogicalMinute(
                nowUtcMs = clock.currentWallUtcMs(),
                dayStartUtcMs = dayLayout.dayStartUtcMs,
                dayDurationMinutes = dayLayout.dayDurationMinutes,
            )
            delay(30_000L)
        }
    }

    val positionedBlocks = remember(dayLayout.blocks) {
        assignHorizontalLanes(dayLayout.blocks)
    }

    val midnightLogicalMinute = remember(dayLayout.studyDayKey, dayLayout.dayResetMinutes, dayLayout.dayStartUtcMs, zoneId) {
        if (dayLayout.dayResetMinutes > 0) {
            val nextMidnightUtcMs = dayLayout.studyDayKey.plusDays(1).dayStartUtcMs(zoneId, 0)
            val minute = ((nextMidnightUtcMs - dayLayout.dayStartUtcMs).toDouble() / 60_000.0).toFloat()
            minute.takeIf { it > 0f && it < dayLayout.dayDurationMinutes.toFloat() }
        } else {
            null
        }
    }

    val totalHours = ceil(dayLayout.dayDurationMinutes / 60.0).toInt().coerceAtLeast(24)
    val topPaddingDp = TIMELINE_TOP_PADDING_DP.dp
    val bottomPaddingDp = 16.dp
    val canvasHeightDp = topPaddingDp + bottomPaddingDp + (totalHours * effectiveHourHeightDp).dp

    val hitTestHolder = remember { mutableStateOf<List<Pair<String, Rect>>>(emptyList()) }

    val isZoomedIn = rawHourHeightDp >= 84f
    val zoomChipLabel = remember(rawHourHeightDp) {
        val rounded = (rawHourHeightDp / DEFAULT_TIMELINE_HOUR_HEIGHT_DP * 10f).roundToInt() / 10f
        if (abs(rounded - 1.0f) < 0.08f) "1×"
        else if (abs(rounded - 2.0f) < 0.1f) "2×"
        else "${rounded}×"
    }

    val axisStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkTertiary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val midnightBadgeStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkSecondary,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val scrubPillStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.onAccent,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val scrubInfoStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkPrimary,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val blockTitleStyle = remember(typography, palette) {
        TextStyle(
            fontFamily = typography.label.fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            color = palette.inkPrimary,
        )
    }
    val blockDurationStyle = remember(typography, palette) {
        TextStyle(
            fontFamily = typography.caption.fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.inkPrimary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val blockMetaStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkSecondary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val dstBadgeStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkTertiary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }

    val a11ySummary = remember(dayLayout.studyDayKey, dayLayout.blocks, dayLayout.dayResetMinutes) {
        val count = dayLayout.blocks.size
        val dateText = dayLayout.studyDayKey.toLocalDate().format(A11Y_DATE_FORMAT)
        val totalMs = dayLayout.blocks.sumOf { it.activeDurationMs }
        val durationText = formatSpokenDuration(totalMs, includeSeconds = false)
        val resetNote = if (dayLayout.dayResetMinutes > 0) {
            ", day anchored at ${formatMinutesAsClock(dayLayout.dayResetMinutes)}"
        } else {
            ""
        }
        "24-hour timeline for $dateText: $count ${if (count == 1) "session" else "sessions"} totaling $durationText$resetNote. Pinch with two fingers to zoom, hold to scrub times, tap a block to edit."
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Sub-header strip: logical-day span hint + one-handed zoom toggle chip (1× / 2×)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val rangeLabel = remember(dayLayout.dayResetMinutes, dayLayout.dayDurationMinutes) {
                val startClock = formatMinutesAsClock(dayLayout.dayResetMinutes)
                val endClock = if (dayLayout.dayResetMinutes == 0) "24:00" else startClock
                val dstNote = when {
                    dayLayout.dstGapStartMinute != null -> " · 23h DST"
                    dayLayout.dstRepeatedStartMinute != null -> " · 25h DST"
                    else -> ""
                }
                "$startClock – $endClock$dstNote · Hold to scrub"
            }
            Text(
                text = rangeLabel,
                style = typography.caption,
                color = palette.inkTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp)
                    .clip(shapes.chip)
                    .background(palette.elevated)
                    .border(0.5.dp, palette.hairline, shapes.chip)
                    .tactilePressScale(pressedScale = 0.95f)
                    .semantics {
                        contentDescription = "Timeline zoom $zoomChipLabel"
                    }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (isZoomedIn) "Zoom timeline out to 1x" else "Zoom timeline in to 2x",
                    ) {
                        haptic.modeDetent()
                        rawHourHeightDp = if (isZoomedIn) {
                            DEFAULT_TIMELINE_HOUR_HEIGHT_DP
                        } else {
                            ZOOMED_2X_HOUR_HEIGHT_DP
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = if (isZoomedIn) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                    contentDescription = null,
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = zoomChipLabel,
                    style = typography.caption,
                    color = palette.inkPrimary,
                    maxLines = 1,
                )
            }
        }

        // Main 24-hour Canvas container (single flat Level-1 tonal G2 squircle surface, zero blur)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeightDp)
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .semantics { contentDescription = a11ySummary }
                // Scroll-safe 2-finger pinch-to-zoom + 110ms press-and-hold 120Hz scrub cursor
                .pointerInput(dayLayout.studyDayKey, dayLayout.dayDurationMinutes) {
                    val topPadPx = topPaddingDp.toPx()
                    val touchSlopPx = viewConfiguration.touchSlop

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val downTime = down.uptimeMillis
                        var prevSpan = 0f
                        var pinchActive = false
                        var scrubActive = false
                        var abandonedHold = false
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }

                                if (pressed.size >= 2) {
                                    // Multi-touch pinch takes priority over hold-scrub.
                                    if (scrubActive) {
                                        scrubActive = false
                                        scrubMinuteState.floatValue = -1f
                                    }
                                    abandonedHold = true
                                    val p0 = pressed[0].position
                                    val p1 = pressed[1].position
                                    val span = hypot(p1.x - p0.x, p1.y - p0.y)
                                    if (!pinchActive) {
                                        if (span > 12f) {
                                            prevSpan = span
                                            pinchActive = true
                                            isPinchingNow = true
                                        }
                                    } else if (prevSpan > 12f && span > 12f) {
                                        val scaleDelta = span / prevSpan
                                        if (abs(scaleDelta - 1f) > 0.002f) {
                                            rawHourHeightDp = (rawHourHeightDp * scaleDelta)
                                                .coerceIn(MIN_HOUR_HEIGHT_DP, MAX_HOUR_HEIGHT_DP)
                                            prevSpan = span
                                        }
                                    }
                                    pressed.forEach { it.consume() }
                                } else if (pressed.size == 1) {
                                    if (pinchActive) {
                                        pinchActive = false
                                        isPinchingNow = false
                                        prevSpan = 0f
                                    }
                                    val pointer = pressed[0]
                                    if (!scrubActive && !abandonedHold) {
                                        val moved = hypot(
                                            pointer.position.x - downPos.x,
                                            pointer.position.y - downPos.y,
                                        )
                                        if (moved > touchSlopPx) {
                                            // User started scrolling before hold threshold -> yield cleanly!
                                            abandonedHold = true
                                        } else if (pointer.uptimeMillis - downTime >= SCRUB_HOLD_ENGAGE_MS) {
                                            scrubActive = true
                                            haptic.modeDetent()
                                            val pxPerMinute = (currentEffectiveHourHeightDp.dp.toPx() / 60f)
                                                .coerceAtLeast(0.1f)
                                            val minute = ((pointer.position.y - topPadPx) / pxPerMinute)
                                                .coerceIn(0f, dayLayout.dayDurationMinutes.toFloat())
                                            scrubMinuteState.floatValue = minute
                                            lastScrubTenMinNotch = (minute / 10f).toInt()
                                            pointer.consume()
                                        }
                                    } else if (scrubActive) {
                                        pointer.consume()
                                        val pxPerMinute = (currentEffectiveHourHeightDp.dp.toPx() / 60f)
                                            .coerceAtLeast(0.1f)
                                        val minute = ((pointer.position.y - topPadPx) / pxPerMinute)
                                            .coerceIn(0f, dayLayout.dayDurationMinutes.toFloat())
                                        scrubMinuteState.floatValue = minute
                                        val notch = (minute / 10f).toInt()
                                        if (notch != lastScrubTenMinNotch) {
                                            lastScrubTenMinNotch = notch
                                            haptic.scrubTick()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            isPinchingNow = false
                            if (scrubActive || scrubMinuteState.floatValue >= 0f) {
                                scrubMinuteState.floatValue = -1f
                                lastScrubTenMinNotch = -1
                            }
                        }
                    }
                }
                // Tap hit-testing against cached block bounds (with generous 8dp vertical slop)
                .pointerInput(dayLayout.studyDayKey, positionedBlocks) {
                    val slopPx = with(density) { 8.dp.toPx() }
                    detectTapGestures { tapOffset ->
                        val hit = hitTestHolder.value.lastOrNull { (_, rect) ->
                            tapOffset.x in (rect.left - slopPx)..(rect.right + slopPx) &&
                                tapOffset.y in (rect.top - slopPx)..(rect.bottom + slopPx)
                        }
                        if (hit != null) {
                            haptic.subtleTap()
                            onBlockClick(hit.first)
                        }
                    }
                }
                .drawWithCache {
                    val topPadPx = topPaddingDp.toPx()
                    val hourHeightPx = effectiveHourHeightDp.dp.toPx()
                    val pxPerMinute = hourHeightPx / 60f
                    val axisRailWidthPx = 52.dp.toPx()
                    val laneStartPx = axisRailWidthPx + 8.dp.toPx()
                    val laneEndPx = (size.width - 12.dp.toPx()).coerceAtLeast(laneStartPx + 24.dp.toPx())
                    val laneTotalWidthPx = (laneEndPx - laneStartPx).coerceAtLeast(1f)
                    val laneGapPx = 4.dp.toPx()
                    val blockCornerPx = shapes.blockCornerDp.toPx().coerceIn(4.dp.toPx(), 14.dp.toPx())
                    val hairlinePx = 0.5.dp.toPx()
                    val blockBorderStroke = Stroke(width = 0.85.dp.toPx())
                    val specularTopStrokePx = 1.dp.toPx()
                    val hatchStrokeWidthPx = 0.75.dp.toPx()
                    val hatchSpacingPx = 6.dp.toPx()
                    val dotRadiusPx = 3.5.dp.toPx()
                    val nowDotRadiusPx = 4.dp.toPx()
                    val nowLineStrokePx = 1.5.dp.toPx()

                    val hourLineColor = palette.hairline
                    val subGridLineColor = palette.hairline.copy(alpha = palette.hairline.alpha * 0.55f)
                    val midnightDashColor = palette.inkSecondary.copy(alpha = 0.65f)
                    val midnightDashEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(6.dp.toPx(), 4.dp.toPx()),
                        phase = 0f,
                    )
                    val pauseCutoutFill = palette.ground.copy(alpha = if (palette.isDark) 0.78f else 0.85f)
                    val pauseHatchColor = palette.inkTertiary.copy(alpha = if (palette.isDark) 0.40f else 0.32f)
                    val dstGapFill = palette.elevated.copy(alpha = 0.65f)
                    val dstHatchColor = palette.inkTertiary.copy(alpha = 0.25f)

                    // 1. Pre-measure hourly axis ticks
                    val hourTicks = ArrayList<CachedAxisTick>(totalHours + 1)
                    for (hourIdx in 0..totalHours) {
                        val logicalMin = hourIdx * 60
                        if (logicalMin > dayLayout.dayDurationMinutes) break
                        val label = if (logicalMin == dayLayout.dayDurationMinutes && dayLayout.dayResetMinutes == 0) {
                            "24:00"
                        } else {
                            TimelineGridCalculator.formatLogicalMinuteLabel(
                                logicalMinute = logicalMin,
                                dayStartUtcMs = dayLayout.dayStartUtcMs,
                                zoneId = zoneId,
                            )
                        }
                        val layoutResult = textMeasurer.measure(
                            text = label,
                            style = axisStyle,
                            maxLines = 1,
                        )
                        hourTicks += CachedAxisTick(
                            yPx = topPadPx + logicalMin * pxPerMinute,
                            labelLayout = layoutResult,
                        )
                    }

                    // 2. Precompute quarter/half-hour sub-ticks when zoomed in
                    val quarterTicks = ArrayList<CachedQuarterTick>()
                    if (effectiveHourHeightDp >= 72f) {
                        val stepMinutes = if (effectiveHourHeightDp >= 96f) 15 else 30
                        var m = stepMinutes
                        while (m < dayLayout.dayDurationMinutes) {
                            if (m % 60 != 0) {
                                quarterTicks += CachedQuarterTick(
                                    yPx = topPadPx + m * pxPerMinute,
                                    isHalfHour = (m % 30 == 0),
                                )
                            }
                            m += stepMinutes
                        }
                    }

                    // 3. Precompute midnight reference line & badge if dayResetMinutes > 0
                    val midnightYPx = midnightLogicalMinute?.let { topPadPx + it * pxPerMinute }
                    val midnightBadgeLayout = if (midnightYPx != null) {
                        textMeasurer.measure(
                            text = "00:00 +1d",
                            style = midnightBadgeStyle,
                            maxLines = 1,
                        )
                    } else {
                        null
                    }

                    // 4. Precompute DST spring-forward gap rect if applicable
                    val dstGapRect = dayLayout.dstGapStartMinute?.let { gapStart ->
                        val topY = topPadPx + gapStart * pxPerMinute
                        val bottomY = topPadPx + (gapStart + 60) * pxPerMinute
                        Rect(laneStartPx, topY, laneEndPx, bottomY)
                    }
                    val dstGapClipPath = dstGapRect?.let { r ->
                        Path().apply { addRect(r) }
                    }
                    val dstGapLabel = dstGapRect?.let {
                        textMeasurer.measure(
                            text = "DST +1h",
                            style = dstBadgeStyle,
                            maxLines = 1,
                        )
                    }

                    // 5. Precompute porcelain G2 squircle study blocks, pause cutouts & text layouts
                    val blockDrawItems = ArrayList<CachedBlockDrawItem>(positionedBlocks.size)
                    val hitTargets = ArrayList<Pair<String, Rect>>(positionedBlocks.size)

                    val blockInnerPadH = 10.dp.toPx()
                    val blockInnerPadV = 5.dp.toPx()
                    val minBlockHeightPx = 6.dp.toPx()
                    val dotGapPx = 7.dp.toPx()

                    for (pos in positionedBlocks) {
                        val block = pos.block
                        val subject = subjectsById[block.subjectId]
                        val slotIdx = Math.floorMod(subject?.colorSlotIndex ?: 0, subjectPalette.size)
                        val slot = subjectPalette[slotIdx]

                        val perLaneWidth = (laneTotalWidthPx - laneGapPx * (pos.laneCount - 1)) / pos.laneCount
                        val left = laneStartPx + pos.laneIndex * (perLaneWidth + laneGapPx)
                        val right = left + perLaneWidth
                        val rawTop = topPadPx + block.startMinuteOfLogicalDay * pxPerMinute
                        val rawBottom = topPadPx + block.endMinuteOfLogicalDay * pxPerMinute
                        val blockHeight = (rawBottom - rawTop).coerceAtLeast(minBlockHeightPx)
                        val rect = Rect(left = left, top = rawTop, right = right, bottom = rawTop + blockHeight)

                        hitTargets += block.sessionId to rect

                        val cutouts = block.pauseCutouts
                            .filter { it.durationMs > PAUSE_CUTOUT_VISIBILITY_THRESHOLD_MS }
                            .mapNotNull { pause ->
                                val pTop = (topPadPx + pause.startMinuteOfLogicalDay * pxPerMinute)
                                    .coerceIn(rect.top + 1.dp.toPx(), rect.bottom - 1.dp.toPx())
                                val pBottom = (topPadPx + pause.endMinuteOfLogicalDay * pxPerMinute)
                                    .coerceIn(pTop, rect.bottom - 1.dp.toPx())
                                val pHeight = (pBottom - pTop).coerceAtLeast(2.dp.toPx())
                                if (pTop + pHeight > rect.bottom) return@mapNotNull null
                                val cRect = Rect(
                                    left = rect.left + 1.dp.toPx(),
                                    top = pTop,
                                    right = rect.right - 1.dp.toPx(),
                                    bottom = (pTop + pHeight).coerceAtMost(rect.bottom - 1.dp.toPx()),
                                )
                                val cPath = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            rect = cRect,
                                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                        ),
                                    )
                                }
                                CachedPauseCutoutRect(rect = cRect, clipPath = cPath)
                            }

                        val subjectName = subject?.name ?: "Study Session"
                        val durationText = DurationFormatter.formatCompact(block.activeDurationMs)

                        val availWidth = (rect.width - blockInnerPadH * 2f).roundToInt().coerceAtLeast(0)
                        val canShowLine1 = rect.height >= 22.dp.toPx() && availWidth >= 48.dp.toPx()
                        val canShowLine2 = rect.height >= 40.dp.toPx() && availWidth >= 72.dp.toPx()
                        val canShowLine3 = rect.height >= 60.dp.toPx() && availWidth >= 84.dp.toPx()

                        var durationLayout: TextLayoutResult? = null
                        var durationOffset = Offset.Zero
                        var titleLayout: TextLayoutResult? = null
                        var titleOffset = Offset.Zero
                        var metaLayout: TextLayoutResult? = null
                        var metaOffset = Offset.Zero
                        var extraMetaLayout: TextLayoutResult? = null
                        var extraMetaOffset = Offset.Zero

                        val dotCenterX = rect.left + blockInnerPadH + dotRadiusPx
                        val textStartX = dotCenterX + dotRadiusPx + dotGapPx

                        if (canShowLine1) {
                            durationLayout = textMeasurer.measure(
                                text = durationText,
                                style = blockDurationStyle,
                                maxLines = 1,
                            )
                            val durW = durationLayout.size.width
                            val titleMaxW = (rect.right - blockInnerPadH - durW - 8.dp.toPx() - textStartX)
                                .roundToInt()
                                .coerceAtLeast(16)

                            titleLayout = textMeasurer.measure(
                                text = subjectName,
                                style = blockTitleStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = titleMaxW),
                            )

                            val line1Top = if (canShowLine2) {
                                rect.top + blockInnerPadV
                            } else {
                                rect.top + (rect.height - titleLayout.size.height) * 0.5f
                            }
                            titleOffset = Offset(textStartX, line1Top)
                            durationOffset = Offset(
                                x = rect.right - blockInnerPadH - durW,
                                y = line1Top + (titleLayout.size.height - durationLayout.size.height) * 0.5f,
                            )

                            if (canShowLine2) {
                                val startClock = Instant.ofEpochMilli(block.startUtcMs)
                                    .atZone(zoneId)
                                    .format(BLOCK_TIME_FORMAT)
                                val endClock = Instant.ofEpochMilli(block.endUtcMs)
                                    .atZone(zoneId)
                                    .format(BLOCK_TIME_FORMAT)
                                val pauseCount = block.pauseCutouts.count {
                                    it.durationMs > PAUSE_CUTOUT_VISIBILITY_THRESHOLD_MS
                                }
                                val line2Text = buildString {
                                    append(startClock)
                                    append(" – ")
                                    append(endClock)
                                    if (pauseCount > 0) {
                                        append(" · ")
                                        append(if (pauseCount == 1) "1 pause" else "$pauseCount pauses")
                                    }
                                    if (block.isManualEntry) {
                                        append(" · Manual")
                                    } else if (block.timerMode != TimerMode.STOPWATCH) {
                                        append(" · ")
                                        append(
                                            when (block.timerMode) {
                                                TimerMode.POMODORO -> "Pomodoro"
                                                TimerMode.COUNTDOWN -> "Countdown"
                                                TimerMode.FLOWMODORO -> "Flowmodoro"
                                                TimerMode.STOPWATCH -> ""
                                            },
                                        )
                                    }
                                }
                                val metaMaxW = (rect.right - blockInnerPadH - textStartX)
                                    .roundToInt()
                                    .coerceAtLeast(16)
                                metaLayout = textMeasurer.measure(
                                    text = line2Text,
                                    style = blockMetaStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(maxWidth = metaMaxW),
                                )
                                metaOffset = Offset(
                                    x = textStartX,
                                    y = line1Top + titleLayout.size.height + 2.dp.toPx(),
                                )

                                if (canShowLine3) {
                                    val subTopicName = block.subTopicId?.let { subTopicsById[it]?.name }
                                    val tagText = block.tagIds.mapNotNull { tagsById[it]?.name }
                                        .joinToString(" ") { "#$it" }
                                    val extraText = listOfNotNull(
                                        subTopicName,
                                        tagText.takeIf { it.isNotEmpty() },
                                        block.note?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (extraText.isNotEmpty()) {
                                        val candidateLayout = textMeasurer.measure(
                                            text = extraText,
                                            style = blockMetaStyle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            constraints = Constraints(maxWidth = metaMaxW),
                                        )
                                        val extraY = metaOffset.y + metaLayout.size.height + 2.dp.toPx()
                                        if (extraY + candidateLayout.size.height <= rect.bottom - 3.dp.toPx()) {
                                            extraMetaLayout = candidateLayout
                                            extraMetaOffset = Offset(textStartX, extraY)
                                        }
                                    }
                                }
                            }
                        }

                        val dotCenterY = if (titleLayout != null) {
                            titleOffset.y + titleLayout.size.height * 0.5f
                        } else {
                            rect.center.y
                        }

                        // Subtle vertical porcelain gradient + luminous top edge catchlight
                        val topAlpha = if (palette.isDark) 0.28f else 0.21f
                        val bottomAlpha = if (palette.isDark) 0.16f else 0.11f
                        val porcelainBrush = Brush.verticalGradient(
                            0.0f to slot.accent.copy(alpha = topAlpha),
                            1.0f to slot.accent.copy(alpha = bottomAlpha),
                            startY = rect.top,
                            endY = rect.bottom,
                        )
                        val specularTopColor = Color.White.copy(alpha = if (palette.isDark) 0.22f else 0.56f)

                        blockDrawItems += CachedBlockDrawItem(
                            sessionId = block.sessionId,
                            subjectName = subjectName,
                            rect = rect,
                            porcelainBrush = porcelainBrush,
                            borderColor = slot.accent.copy(alpha = if (palette.isDark) 0.62f else 0.48f),
                            specularTopColor = specularTopColor,
                            dotColor = slot.accent,
                            dotCenter = Offset(dotCenterX, dotCenterY),
                            dotRadiusPx = dotRadiusPx,
                            pauseCutouts = cutouts,
                            titleLayout = titleLayout,
                            titleOffset = titleOffset,
                            durationLayout = durationLayout,
                            durationOffset = durationOffset,
                            metaLayout = metaLayout,
                            metaOffset = metaOffset,
                            extraMetaLayout = extraMetaLayout,
                            extraMetaOffset = extraMetaOffset,
                        )
                    }

                    hitTestHolder.value = hitTargets

                    val accentColor = palette.accent
                    val labelRightPadPx = 6.dp.toPx()
                    val midnightBadgeBg = palette.elevated
                    val scrubBadgeBg = palette.interactive
                    val scrubBadgeBorder = palette.specularTopEdge
                    val scrubBadgeCornerPx = 6.dp.toPx()

                    onDrawBehind {
                        // 1. Sub-hour ticks (when zoomed in)
                        for (i in 0 until quarterTicks.size) {
                            val tick = quarterTicks[i]
                            drawLine(
                                color = subGridLineColor,
                                start = Offset(laneStartPx, tick.yPx),
                                end = Offset(laneEndPx, tick.yPx),
                                strokeWidth = hairlinePx,
                            )
                        }

                        // 2. Hourly axis labels & crisp 0.5dp horizontal rules
                        for (i in 0 until hourTicks.size) {
                            val tick = hourTicks[i]
                            drawLine(
                                color = hourLineColor,
                                start = Offset(laneStartPx, tick.yPx),
                                end = Offset(laneEndPx, tick.yPx),
                                strokeWidth = hairlinePx,
                            )
                            val labelX = (axisRailWidthPx - tick.labelLayout.size.width - labelRightPadPx)
                                .coerceAtLeast(4f)
                            val labelY = (tick.yPx - tick.labelLayout.size.height * 0.5f)
                                .coerceIn(2f, (size.height - tick.labelLayout.size.height - 2f).coerceAtLeast(2f))
                            drawText(
                                textLayoutResult = tick.labelLayout,
                                topLeft = Offset(labelX, labelY),
                            )
                        }

                        // 3. DST spring-forward unavailable hatched band
                        if (dstGapRect != null && dstGapClipPath != null) {
                            drawRect(
                                color = dstGapFill,
                                topLeft = dstGapRect.topLeft,
                                size = dstGapRect.size,
                            )
                            clipPath(dstGapClipPath) {
                                var x = dstGapRect.left - dstGapRect.height
                                while (x < dstGapRect.right) {
                                    drawLine(
                                        color = dstHatchColor,
                                        start = Offset(x, dstGapRect.bottom),
                                        end = Offset(x + dstGapRect.height, dstGapRect.top),
                                        strokeWidth = hatchStrokeWidthPx,
                                    )
                                    x += hatchSpacingPx * 2f
                                }
                            }
                            if (dstGapLabel != null) {
                                drawText(
                                    textLayoutResult = dstGapLabel,
                                    topLeft = Offset(
                                        x = dstGapRect.right - dstGapLabel.size.width - 8f,
                                        y = dstGapRect.center.y - dstGapLabel.size.height * 0.5f,
                                    ),
                                )
                            }
                        }

                        // 4. Crisp dashed 00:00 midnight reference line when dayResetMinutes > 0
                        if (midnightYPx != null) {
                            drawLine(
                                color = midnightDashColor,
                                start = Offset(laneStartPx, midnightYPx),
                                end = Offset(laneEndPx, midnightYPx),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = midnightDashEffect,
                            )
                            if (midnightBadgeLayout != null) {
                                val badgePadH = 5.dp.toPx()
                                val badgePadV = 2.dp.toPx()
                                val badgeW = midnightBadgeLayout.size.width + badgePadH * 2f
                                val badgeH = midnightBadgeLayout.size.height + badgePadV * 2f
                                val badgeLeft = laneEndPx - badgeW
                                val badgeTop = midnightYPx - badgeH * 0.5f
                                drawStudySquircle(
                                    color = midnightBadgeBg,
                                    topLeft = Offset(badgeLeft, badgeTop),
                                    size = Size(badgeW, badgeH),
                                    topLeftCornerPx = 4.dp.toPx(),
                                )
                                drawText(
                                    textLayoutResult = midnightBadgeLayout,
                                    topLeft = Offset(badgeLeft + badgePadH, badgeTop + badgePadV),
                                )
                            }
                        }

                        // 5. Porcelain G2 squircle study blocks + top specular hairline + pause cutouts
                        for (i in 0 until blockDrawItems.size) {
                            val item = blockDrawItems[i]
                            val effCorner = blockCornerPx.coerceAtMost(item.rect.height / 2f)

                            drawStudySquircle(
                                brush = item.porcelainBrush,
                                topLeft = item.rect.topLeft,
                                size = item.rect.size,
                                topLeftCornerPx = effCorner,
                            )

                            // Pause cutouts drawn as hatched recessed bands inside the study block
                            for (p in 0 until item.pauseCutouts.size) {
                                val cutout = item.pauseCutouts[p]
                                drawRect(
                                    color = pauseCutoutFill,
                                    topLeft = cutout.rect.topLeft,
                                    size = cutout.rect.size,
                                )
                                clipPath(cutout.clipPath) {
                                    var hx = cutout.rect.left - cutout.rect.height
                                    while (hx < cutout.rect.right) {
                                        drawLine(
                                            color = pauseHatchColor,
                                            start = Offset(hx, cutout.rect.bottom),
                                            end = Offset(hx + cutout.rect.height, cutout.rect.top),
                                            strokeWidth = hatchStrokeWidthPx,
                                        )
                                        hx += hatchSpacingPx
                                    }
                                }
                            }

                            // Crisp perimeter G2 squircle outline
                            drawStudySquircle(
                                color = item.borderColor,
                                topLeft = item.rect.topLeft,
                                size = item.rect.size,
                                topLeftCornerPx = effCorner,
                                style = blockBorderStroke,
                            )

                            // Subtle top inner specular hairline catchlight
                            if (item.rect.width > effCorner * 2.2f && item.rect.height >= 12.dp.toPx()) {
                                val insetX = (effCorner * 0.65f).coerceAtLeast(4.dp.toPx())
                                val specY = item.rect.top + specularTopStrokePx
                                drawLine(
                                    color = item.specularTopColor,
                                    start = Offset(item.rect.left + insetX, specY),
                                    end = Offset(item.rect.right - insetX, specY),
                                    strokeWidth = specularTopStrokePx,
                                )
                            }

                            if (item.titleLayout != null) {
                                drawCircle(
                                    color = item.dotColor,
                                    radius = item.dotRadiusPx,
                                    center = item.dotCenter,
                                )
                                drawText(
                                    textLayoutResult = item.titleLayout,
                                    topLeft = item.titleOffset,
                                )
                            }
                            if (item.durationLayout != null) {
                                drawText(
                                    textLayoutResult = item.durationLayout,
                                    topLeft = item.durationOffset,
                                )
                            }
                            if (item.metaLayout != null) {
                                drawText(
                                    textLayoutResult = item.metaLayout,
                                    topLeft = item.metaOffset,
                                )
                            }
                            if (item.extraMetaLayout != null) {
                                drawText(
                                    textLayoutResult = item.extraMetaLayout,
                                    topLeft = item.extraMetaOffset,
                                )
                            }
                        }

                        // 6. Live accent hairline current-time needle (today only; draw-phase read)
                        val nowMin = currentLogicalMinute.floatValue
                        if (nowMin >= 0f && nowMin <= dayLayout.dayDurationMinutes.toFloat()) {
                            val nowY = topPadPx + nowMin * pxPerMinute
                            drawCircle(
                                color = accentColor,
                                radius = nowDotRadiusPx,
                                center = Offset(laneStartPx, nowY),
                            )
                            drawLine(
                                color = accentColor,
                                start = Offset(laneStartPx, nowY),
                                end = Offset(laneEndPx, nowY),
                                strokeWidth = nowLineStrokePx,
                            )
                        }

                        // 7. 120Hz Press-and-hold floating time scrub cursor (draw-phase read)
                        val scrubMin = scrubMinuteState.floatValue
                        if (scrubMin >= 0f && scrubMin <= dayLayout.dayDurationMinutes.toFloat()) {
                            val scrubY = topPadPx + scrubMin * pxPerMinute
                            drawLine(
                                color = accentColor,
                                start = Offset(laneStartPx, scrubY),
                                end = Offset(laneEndPx, scrubY),
                                strokeWidth = 1.5.dp.toPx(),
                            )

                            val clockLabel = TimelineGridCalculator.formatLogicalMinuteLabel(
                                logicalMinute = scrubMin.roundToInt(),
                                dayStartUtcMs = dayLayout.dayStartUtcMs,
                                zoneId = zoneId,
                            )
                            val pillLayout = textMeasurer.measure(
                                text = clockLabel,
                                style = scrubPillStyle,
                                maxLines = 1,
                            )
                            val pillPadH = 6.dp.toPx()
                            val pillPadV = 3.dp.toPx()
                            val pillW = pillLayout.size.width + pillPadH * 2f
                            val pillH = pillLayout.size.height + pillPadV * 2f
                            val pillLeft = (axisRailWidthPx - pillW - 3.dp.toPx()).coerceAtLeast(3.dp.toPx())
                            val pillTop = (scrubY - pillH * 0.5f)
                                .coerceIn(2.dp.toPx(), (size.height - pillH - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()))
                            drawStudySquircle(
                                color = accentColor,
                                topLeft = Offset(pillLeft, pillTop),
                                size = Size(pillW, pillH),
                                topLeftCornerPx = scrubBadgeCornerPx,
                            )
                            drawText(
                                textLayoutResult = pillLayout,
                                topLeft = Offset(pillLeft + pillPadH, pillTop + pillPadV),
                            )

                            // Contextual subject / pause readout pill floating cleanly above the scrub hairline
                            val hoveredBlock = blockDrawItems.lastOrNull { scrubY in it.rect.top..it.rect.bottom }
                            if (hoveredBlock != null) {
                                val inPause = hoveredBlock.pauseCutouts.any { scrubY in it.rect.top..it.rect.bottom }
                                val readoutText = if (inPause) {
                                    "${hoveredBlock.subjectName} · Paused"
                                } else {
                                    hoveredBlock.subjectName
                                }
                                val infoLayout = textMeasurer.measure(
                                    text = readoutText,
                                    style = scrubInfoStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(
                                        maxWidth = (laneTotalWidthPx * 0.72f).roundToInt().coerceAtLeast(48),
                                    ),
                                )
                                val infoPadH = 8.dp.toPx()
                                val infoPadV = 4.dp.toPx()
                                val infoW = infoLayout.size.width + infoPadH * 2f
                                val infoH = infoLayout.size.height + infoPadV * 2f
                                val infoLeft = laneEndPx - infoW - 4.dp.toPx()
                                val infoTop = (scrubY - infoH - 6.dp.toPx())
                                    .coerceAtLeast(4.dp.toPx())
                                drawStudySquircle(
                                    color = scrubBadgeBg,
                                    topLeft = Offset(infoLeft, infoTop),
                                    size = Size(infoW, infoH),
                                    topLeftCornerPx = scrubBadgeCornerPx,
                                )
                                drawStudySquircle(
                                    color = scrubBadgeBorder,
                                    topLeft = Offset(infoLeft, infoTop),
                                    size = Size(infoW, infoH),
                                    topLeftCornerPx = scrubBadgeCornerPx,
                                    style = Stroke(width = hairlinePx),
                                )
                                drawText(
                                    textLayoutResult = infoLayout,
                                    topLeft = Offset(infoLeft + infoPadH, infoTop + infoPadV),
                                )
                            }
                        }
                    }
                },
        )
    }
}

@Composable
private fun ContinuousTimelineEmptyState(
    dayResetMinutes: Int,
    isViewingToday: Boolean,
    onAddManualSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes

    val bodyCopy = if (dayResetMinutes > 0) {
        "Your 24-hour timeline runs from ${formatMinutesAsClock(dayResetMinutes)} to ${formatMinutesAsClock(dayResetMinutes)} (+1d). Start a timer on Today or log an offline block."
    } else {
        "Your 24-hour study blocks and pause cutouts will appear here automatically, or you can log an offline session manually."
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .border(0.5.dp, palette.hairline, shapes.card),
    ) {
        GeometricEmptyState(
            headline = if (isViewingToday) "No study blocks yet today" else "No sessions recorded",
            supportingText = bodyCopy,
            motif = EmptyStateMotif.TIMELINE_HORIZON,
            actionLabel = "Log a manual session",
            onActionClick = onAddManualSession,
        )
    }
}

private fun computeCurrentLogicalMinute(
    nowUtcMs: Long,
    dayStartUtcMs: Long,
    dayDurationMinutes: Int,
): Float {
    val minutes = ((nowUtcMs - dayStartUtcMs).toDouble() / 60_000.0).toFloat()
    return if (minutes in 0f..dayDurationMinutes.toFloat()) minutes else -1f
}

/**
 * Assigns non-overlapping horizontal columns to study blocks within each connected overlap cluster
 * (handles DST repeated hours and overlapping manual entries cleanly).
 */
private fun assignHorizontalLanes(blocks: List<TimelineBlock>): List<PositionedBlock> {
    if (blocks.isEmpty()) return emptyList()
    val sorted = blocks.sortedWith(
        compareBy<TimelineBlock> { it.startMinuteOfLogicalDay }
            .thenByDescending { it.endMinuteOfLogicalDay },
    )

    val result = ArrayList<PositionedBlock>(sorted.size)
    var cluster = mutableListOf<TimelineBlock>()
    var clusterMaxEnd = -1f

    fun flushCluster() {
        if (cluster.isEmpty()) return
        val laneEndMinutes = mutableListOf<Float>()
        val assigned = ArrayList<Pair<TimelineBlock, Int>>(cluster.size)
        for (block in cluster) {
            var placedLane = -1
            for (laneIdx in laneEndMinutes.indices) {
                if (laneEndMinutes[laneIdx] <= block.startMinuteOfLogicalDay + 0.01f) {
                    placedLane = laneIdx
                    laneEndMinutes[laneIdx] = block.endMinuteOfLogicalDay
                    break
                }
            }
            if (placedLane == -1) {
                placedLane = laneEndMinutes.size
                laneEndMinutes += block.endMinuteOfLogicalDay
            }
            assigned += block to placedLane
        }
        val laneCount = laneEndMinutes.size.coerceAtLeast(1)
        for ((block, laneIdx) in assigned) {
            result += PositionedBlock(block = block, laneIndex = laneIdx, laneCount = laneCount)
        }
        cluster = mutableListOf()
        clusterMaxEnd = -1f
    }

    for (block in sorted) {
        if (cluster.isEmpty() || block.startMinuteOfLogicalDay < clusterMaxEnd - 0.01f) {
            cluster += block
            clusterMaxEnd = maxOf(clusterMaxEnd, block.endMinuteOfLogicalDay)
        } else {
            flushCluster()
            cluster += block
            clusterMaxEnd = block.endMinuteOfLogicalDay
        }
    }
    flushCluster()
    return result
}

internal fun formatMinutesAsClock(totalMinutes: Int): String {
    val clamped = totalMinutes.mod(1_440)
    val hour = clamped / 60
    val minute = clamped % 60
    return "%02d:%02d".format(Locale.US, hour, minute)
}
