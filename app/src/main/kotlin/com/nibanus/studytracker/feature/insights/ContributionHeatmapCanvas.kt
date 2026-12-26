package com.nibanus.studytracker.feature.insights

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.analytics.ContributionHeatmap
import com.nibanus.studytracker.core.model.analytics.HeatmapCell
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val HEATMAP_INSPECT_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
private val HEATMAP_MONTH_SHORT_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM", Locale.getDefault())

private const val HEATMAP_SLOP_DP = 8f
private const val HEATMAP_LOCK_RATIO = 1.25f

private data class CachedHeatmapTile(
    val cellIndex: Int,
    val left: Float,
    val top: Float,
    val side: Float,
    val level: Int,
    val isRestDay: Boolean,
    val exceedsBonusGoal: Boolean,
)

/**
 * Subject-filterable 16-week (112-day) × 7-row G2 squircle Contribution Calendar Heatmap
 * rendered with zero-allocation `drawWithCache`.
 *
 * Features:
 * - Tinted in the active subject's OKLCH hue (or active theme accent when All Subjects).
 * - 5 perceptual intensity levels (`0..4`) + subtle luminous inner rim for `>= 125%` goal days.
 * - Distinct calm ring marker for humane Rest Days so intentional rest never looks like a miss.
 * - `Goal | Adaptive` segmented mode toggle.
 * - Scroll-safe tap & horizontal/2D scrub inspection (`Tue, Dec 15 · 4h 20m · 108% goal`).
 */
@Composable
fun ContributionHeatmapCanvas(
    heatmap: ContributionHeatmap,
    mode: HeatmapMode,
    onModeChange: (HeatmapMode) -> Unit,
    tintColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    // Draw-phase-only selected cell index (-1 = none selected).
    val selectedCellIndex: MutableIntState = remember(heatmap.startDayKey, heatmap.endDayKey) {
        mutableIntStateOf(-1)
    }

    // Geometry coordinates captured inside drawWithCache for O(1) touch hit-testing.
    var gridLeftPx by remember { mutableFloatStateOf(0f) }
    var gridTopPx by remember { mutableFloatStateOf(0f) }
    var cellStepPx by remember { mutableFloatStateOf(1f) }
    var columnCountState by remember { mutableIntStateOf(16) }

    val cells = heatmap.cells
    val startWeekdayOffset = remember(cells) {
        cells.firstOrNull()?.dayKey?.isoWeekday?.minus(1)?.coerceIn(0, 6) ?: 0
    }
    val totalColumns = remember(cells, startWeekdayOffset) {
        if (cells.isEmpty()) 16 else ((startWeekdayOffset + cells.size - 1) / 7) + 1
    }

    val touchSlopPx = with(density) { HEATMAP_SLOP_DP.dp.toPx() }
    val levelColors = remember(tintColor, palette.elevated, palette.isDark) {
        buildHeatmapLevelColors(
            tintColor = tintColor,
            emptyColor = palette.elevated,
            isDark = palette.isDark,
        )
    }

    val heatmapSummary = remember(heatmap, cells) {
        val totalMs = cells.sumOf { it.activeMs }
        val peakCell = cells.maxByOrNull { it.activeMs }
        val restPhrase = if (heatmap.restDaysCount > 0) {
            ", ${heatmap.restDaysCount} rest ${if (heatmap.restDaysCount == 1) "day" else "days"}"
        } else {
            ""
        }
        val peakPhrase = if (peakCell != null && peakCell.activeMs > 0L) {
            val peakDate = peakCell.dayKey.toLocalDate().format(HEATMAP_INSPECT_DATE_FORMAT)
            ", peak $peakDate ${formatSpokenDuration(peakCell.activeMs, includeSeconds = false)}"
        } else {
            ""
        }
        "16-week consistency heatmap: ${heatmap.activeDaysCount} active days totaling ${formatSpokenDuration(totalMs, includeSeconds = false)}$restPhrase$peakPhrase. Tap or slide across tiles to inspect individual days."
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row: title + active day count + compact Goal | Adaptive toggle.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Consistency Calendar",
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val restSuffix = if (heatmap.restDaysCount > 0) {
                    " · ${heatmap.restDaysCount} rest"
                } else {
                    ""
                }
                Text(
                    text = "${heatmap.activeDaysCount} active days · 16 weeks$restSuffix",
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HeatmapModeToggle(
                mode = mode,
                onModeChange = onModeChange,
            )
        }

        // High-FPS drawWithCache G2 squircle matrix canvas.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .semantics {
                    contentDescription = heatmapSummary
                }
                .pointerInput(cells, startWeekdayOffset, touchSlopPx) {
                    if (cells.isEmpty()) return@pointerInput

                    fun resolveCellAt(pos: Offset): Int {
                        val step = cellStepPx.coerceAtLeast(1f)
                        val col = ((pos.x - gridLeftPx) / step).toInt()
                        val row = ((pos.y - gridTopPx) / step).toInt()
                        if (col !in 0 until columnCountState || row !in 0..6) return -1
                        val idx = (col * 7 + row) - startWeekdayOffset
                        return if (idx in cells.indices) idx else -1
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var lockedToScrub = false
                        var yieldedToScroll = false
                        var movedPastSlop = false
                        var lastIdx = -1

                        fun selectAt(pos: Offset) {
                            val idx = resolveCellAt(pos)
                            if (idx >= 0 && idx != lastIdx) {
                                lastIdx = idx
                                selectedCellIndex.intValue = idx
                                haptic.scrubTick(emphasis = cells[idx].intensityLevel == 4)
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!lockedToScrub && !yieldedToScroll && !movedPastSlop) {
                                    val tapped = resolveCellAt(change.position)
                                    if (tapped >= 0) {
                                        if (selectedCellIndex.intValue == tapped) {
                                            selectedCellIndex.intValue = -1
                                        } else {
                                            selectedCellIndex.intValue = tapped
                                            haptic.scrubTick(emphasis = cells[tapped].intensityLevel == 4)
                                        }
                                    }
                                }
                                break
                            }

                            val dx = abs(change.position.x - downPos.x)
                            val dy = abs(change.position.y - downPos.y)
                            val dist = hypot(dx, dy)

                            if (!lockedToScrub && !yieldedToScroll) {
                                if (dist >= touchSlopPx) {
                                    movedPastSlop = true
                                    if (dy > dx * HEATMAP_LOCK_RATIO) {
                                        yieldedToScroll = true
                                    } else if (dx >= dy * HEATMAP_LOCK_RATIO) {
                                        lockedToScrub = true
                                        change.consume()
                                        selectAt(change.position)
                                    }
                                }
                            } else if (lockedToScrub) {
                                change.consume()
                                selectAt(change.position)
                            }
                        }
                    }
                }
                .drawWithCache {
                    val captionStyle = typography.caption
                    val labelColor = palette.inkTertiary
                    val selectionBorderColor = palette.inkPrimary
                    val restRingEmptyColor = palette.inkSecondary.copy(alpha = 0.72f)
                    val restRingFilledColor = palette.onAccent.copy(alpha = 0.80f)
                    val bonusRimColor = if (palette.isDark) {
                        Color.White.copy(alpha = 0.48f)
                    } else {
                        palette.onAccent.copy(alpha = 0.55f)
                    }

                    val weekdayRailWidth = 18.dp.toPx()
                    val monthHeaderHeight = 18.dp.toPx()
                    val gapPx = 3.dp.toPx()

                    val availW = (size.width - weekdayRailWidth).coerceAtLeast(1f)
                    val availH = (size.height - monthHeaderHeight).coerceAtLeast(1f)

                    val cols = totalColumns.coerceAtLeast(1)
                    val tileSideW = (availW - gapPx * (cols - 1)) / cols
                    val tileSideH = (availH - gapPx * 6) / 7f
                    val tileSide = minOf(tileSideW, tileSideH).coerceAtLeast(4.dp.toPx())
                    val step = tileSide + gapPx

                    val matrixWidth = cols * tileSide + (cols - 1) * gapPx
                    val matrixLeft = weekdayRailWidth + ((availW - matrixWidth) / 2f).coerceAtLeast(0f)
                    val matrixTop = monthHeaderHeight + ((availH - (7 * tileSide + 6 * gapPx)) / 2f).coerceAtLeast(0f)

                    gridLeftPx = matrixLeft
                    gridTopPx = matrixTop
                    cellStepPx = step
                    columnCountState = cols

                    val cornerPx = (tileSide * 0.28f).coerceIn(2.dp.toPx(), 4.5.dp.toPx())

                    val tiles = ArrayList<CachedHeatmapTile>(cells.size)
                    val monthHeaders = ArrayList<Pair<Float, TextLayoutResult>>()
                    var lastMonth = -1
                    var lastMonthHeaderRight = -100f

                    for (i in cells.indices) {
                        val cell = cells[i]
                        val gridSlot = startWeekdayOffset + i
                        val col = gridSlot / 7
                        val row = gridSlot % 7
                        val left = matrixLeft + col * step
                        val top = matrixTop + row * step

                        tiles.add(
                            CachedHeatmapTile(
                                cellIndex = i,
                                left = left,
                                top = top,
                                side = tileSide,
                                level = cell.intensityLevel.coerceIn(0, 4),
                                isRestDay = cell.isRestDay,
                                exceedsBonusGoal = cell.exceedsBonusGoal,
                            ),
                        )

                        val month = cell.dayKey.month
                        if (month != lastMonth) {
                            lastMonth = month
                            val label = cell.dayKey.toLocalDate().format(HEATMAP_MONTH_SHORT_FORMAT)
                            val layout = textMeasurer.measure(
                                text = label,
                                style = captionStyle.copy(color = labelColor),
                                maxLines = 1,
                            )
                            if (left >= lastMonthHeaderRight + 4.dp.toPx() &&
                                left + layout.size.width <= size.width + 2.dp.toPx()
                            ) {
                                monthHeaders.add(left to layout)
                                lastMonthHeaderRight = left + layout.size.width
                            }
                        }
                    }

                    // Weekday rail labels: M (row 0), W (row 2), F (row 4).
                    val weekdayRows = intArrayOf(0, 2, 4)
                    val weekdayTexts = arrayOf("M", "W", "F")
                    val weekdayLayouts = weekdayTexts.map { text ->
                        textMeasurer.measure(
                            text = text,
                            style = captionStyle.copy(color = labelColor),
                            maxLines = 1,
                        )
                    }

                    val bonusStroke = Stroke(width = 0.85.dp.toPx())
                    val selectionStroke = Stroke(width = 1.5.dp.toPx())
                    val restRingStroke = Stroke(width = 1.dp.toPx())

                    onDrawBehind {
                        val selectedIdx = selectedCellIndex.intValue

                        // 1. Month labels along top.
                        for ((x, layout) in monthHeaders) {
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(x, 0f),
                            )
                        }

                        // 2. Weekday labels along left rail.
                        for (k in weekdayRows.indices) {
                            val row = weekdayRows[k]
                            val layout = weekdayLayouts[k]
                            val rowCenterY = matrixTop + row * step + tileSide / 2f
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(
                                    x = 0f,
                                    y = (rowCenterY - layout.size.height / 2f).coerceAtLeast(0f),
                                ),
                            )
                        }

                        // 3. 16-week x 7-row G2 squircle tiles + Rest Day markers + bonus rims.
                        for (t in tiles) {
                            val fill = levelColors[t.level]
                            drawStudySquircle(
                                color = fill,
                                topLeft = Offset(t.left, t.top),
                                size = Size(t.side, t.side),
                                topLeftCornerPx = cornerPx,
                            )

                            if (t.exceedsBonusGoal) {
                                val inset = 1.dp.toPx()
                                val innerSide = (t.side - inset * 2f).coerceAtLeast(1f)
                                drawStudySquircle(
                                    color = bonusRimColor,
                                    topLeft = Offset(t.left + inset, t.top + inset),
                                    size = Size(innerSide, innerSide),
                                    topLeftCornerPx = (cornerPx - 0.5f).coerceAtLeast(1f),
                                    style = bonusStroke,
                                )
                            }

                            if (t.isRestDay) {
                                val center = Offset(t.left + t.side / 2f, t.top + t.side / 2f)
                                val ringRadius = (t.side * 0.24f).coerceAtLeast(1.8.dp.toPx())
                                drawCircle(
                                    color = if (t.level >= 3) restRingFilledColor else restRingEmptyColor,
                                    radius = ringRadius,
                                    center = center,
                                    style = restRingStroke,
                                )
                            }

                            if (t.cellIndex == selectedIdx) {
                                drawStudySquircle(
                                    color = selectionBorderColor,
                                    topLeft = Offset(t.left - 0.5.dp.toPx(), t.top - 0.5.dp.toPx()),
                                    size = Size(t.side + 1.dp.toPx(), t.side + 1.dp.toPx()),
                                    topLeftCornerPx = cornerPx + 0.5.dp.toPx(),
                                    style = selectionStroke,
                                )
                            }
                        }
                    }
                },
        )

        // Isolated day inspection readout / intensity legend footer.
        HeatmapFooterReadout(
            heatmap = heatmap,
            selectedCellIndexState = selectedCellIndex,
            levelColors = levelColors,
        )
    }
}

@Composable
private fun HeatmapModeToggle(
    mode: HeatmapMode,
    onModeChange: (HeatmapMode) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier
            .clip(shapes.pill)
            .background(palette.elevated, shapes.pill)
            .border(0.5.dp, palette.hairline, shapes.pill)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeatmapModeOption(
            label = "Goal",
            isSelected = mode == HeatmapMode.GOAL_RELATIVE,
            onClick = {
                if (mode != HeatmapMode.GOAL_RELATIVE) {
                    haptic.modeDetent()
                    onModeChange(HeatmapMode.GOAL_RELATIVE)
                }
            },
            typography = typography,
            palette = palette,
            shapes = shapes,
        )
        HeatmapModeOption(
            label = "Adaptive",
            isSelected = mode == HeatmapMode.ADAPTIVE_QUARTILE,
            onClick = {
                if (mode != HeatmapMode.ADAPTIVE_QUARTILE) {
                    haptic.modeDetent()
                    onModeChange(HeatmapMode.ADAPTIVE_QUARTILE)
                }
            },
            typography = typography,
            palette = palette,
            shapes = shapes,
        )
    }
}

@Composable
private fun HeatmapModeOption(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    typography: com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTypography,
    palette: com.nibanus.studytracker.core.designsystem.theme.StudyTrackerPalette,
    shapes: com.nibanus.studytracker.core.designsystem.theme.StudyTrackerShapes,
) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (palette.isDark) palette.interactive else palette.raised
        } else {
            Color.Transparent
        },
        animationSpec = tween(150, easing = StudyTrackerMotion.DecelerateEasing),
        label = "heatmapModeBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) palette.inkPrimary else palette.inkSecondary,
        animationSpec = tween(150, easing = StudyTrackerMotion.DecelerateEasing),
        label = "heatmapModeText",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .clip(shapes.pill)
            .background(bgColor, shapes.pill)
            .semantics {
                selected = isSelected
                contentDescription = "$label heatmap scaling mode"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClickLabel = "Use $label heatmap scaling",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = typography.caption,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeatmapFooterReadout(
    heatmap: ContributionHeatmap,
    selectedCellIndexState: MutableIntState,
    levelColors: List<Color>,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val selectedCell: HeatmapCell? = heatmap.cells.getOrNull(selectedCellIndexState.intValue)

    if (selectedCell != null) {
        val dateText = selectedCell.dayKey.toLocalDate().format(HEATMAP_INSPECT_DATE_FORMAT)
        val durationText = DurationFormatter.formatCompact(selectedCell.activeMs)
        val detailSuffix = when {
            selectedCell.isRestDay && selectedCell.activeMs <= 0L -> "Rest Day"
            heatmap.mode == HeatmapMode.GOAL_RELATIVE && heatmap.dailyGoalMs > 0L -> {
                val pct = ((selectedCell.activeMs.toDouble() / heatmap.dailyGoalMs.toDouble()) * 100.0)
                    .roundToInt()
                val restTag = if (selectedCell.isRestDay) " · Rest" else ""
                "$pct% goal$restTag"
            }

            selectedCell.activeMs > 0L -> {
                val restTag = if (selectedCell.isRestDay) " · Rest" else ""
                "Tier ${selectedCell.intensityLevel}/4$restTag"
            }

            else -> "No sessions"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.chip)
                .background(palette.elevated, shapes.chip)
                .border(0.5.dp, palette.hairline, shapes.chip)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$dateText · $durationText · $detailSuffix",
                style = typography.bodyCompact,
                color = palette.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            // Rest day legend indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .drawWithCache {
                            val ringColor = palette.inkSecondary.copy(alpha = 0.72f)
                            val tileColor = levelColors[0]
                            val corner = 2.5.dp.toPx()
                            val stroke = Stroke(width = 1.dp.toPx())
                            onDrawBehind {
                                drawStudySquircle(
                                    color = tileColor,
                                    topLeft = Offset.Zero,
                                    size = size,
                                    topLeftCornerPx = corner,
                                )
                                drawCircle(
                                    color = ringColor,
                                    radius = size.minDimension * 0.24f,
                                    center = center,
                                    style = stroke,
                                )
                            }
                        },
                )
                Text(
                    text = "Rest day",
                    style = typography.caption,
                    color = palette.inkTertiary,
                )
            }

            // 5-tier Less -> More perceptual ramp legend
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Less",
                    style = typography.caption,
                    color = palette.inkTertiary,
                )
                Spacer(modifier = Modifier.size(2.dp))
                levelColors.forEach { swatch ->
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(shapes.tile)
                            .background(swatch, shapes.tile),
                    )
                }
                Spacer(modifier = Modifier.size(2.dp))
                Text(
                    text = "More",
                    style = typography.caption,
                    color = palette.inkTertiary,
                )
            }
        }
    }
}

private fun buildHeatmapLevelColors(
    tintColor: Color,
    emptyColor: Color,
    isDark: Boolean,
): List<Color> = listOf(
    emptyColor,
    tintColor.copy(alpha = if (isDark) 0.24f else 0.20f),
    tintColor.copy(alpha = if (isDark) 0.46f else 0.42f),
    tintColor.copy(alpha = if (isDark) 0.72f else 0.68f),
    tintColor,
)
