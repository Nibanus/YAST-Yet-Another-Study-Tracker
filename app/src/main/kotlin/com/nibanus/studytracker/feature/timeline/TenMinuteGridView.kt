package com.nibanus.studytracker.feature.timeline

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TenMinuteCell
import com.nibanus.studytracker.core.model.TenMinuteGrid
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private const val GRID_ROWS = 24
private const val GRID_COLS = 6

private val GRID_A11Y_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

private data class CachedSliceDraw(
    val left: Float,
    val width: Float,
    val color: Color,
)

private data class CachedGridCellDraw(
    val rowIndex: Int,
    val colIndex: Int,
    val rect: Rect,
    val clipPath: Path,
    val isDstGap: Boolean,
    val isOccupied: Boolean,
    val slices: List<CachedSliceDraw>,
)

private data class CachedGridLabel(
    val layout: TextLayoutResult,
    val topLeft: Offset,
)

private data class GridHitGeometry(
    val gridLeft: Float,
    val gridTop: Float,
    val cellWidth: Float,
    val cellHeight: Float,
    val colGap: Float,
    val rowGap: Float,
)

/**
 * YPT-inspired 24×6 (10-minute proportional color) grid rendered on a single zero-allocation
 * Jetpack Compose `Canvas` (`drawWithCache` + `onDrawBehind`)
 * (05-ui-ux-craft-upgrade.md §3 Hit #10).
 *
 * Consumer craft upgrades:
 * - G2 continuous squircle cells (`drawStudySquircle`) inside a `shapes.card` container.
 * - Live current 10-minute slot accent squircle outline on Today with calm breathing pulse
 *   (automatically static under [LocalPrefersReducedMotion]).
 * - Smooth 160ms alpha & subtle vertical morph when switching between study days.
 */
@Composable
fun TenMinuteGridView(
    grid: TenMinuteGrid,
    subjectsById: Map<String, Subject>,
    subjectSummaries: List<TimelineSubjectSummary>,
    selectedCell: Pair<Int, Int>?,
    onCellTapped: (TenMinuteCell) -> Unit,
    onAddManualSession: () -> Unit,
    modifier: Modifier = Modifier,
    isViewingToday: Boolean = false,
    clock: MonotonicClock? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val subjectPalette = StudyTrackerThemeTokens.subjectPalette
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val textMeasurer = rememberTextMeasurer()

    val axisStyle = remember(typography, palette) {
        typography.caption.copy(
            color = palette.inkTertiary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }

    val colHeaders = remember(grid.dayResetMinutes) {
        val baseMin = grid.dayResetMinutes % 60
        List(GRID_COLS) { col ->
            ":%02d".format((baseMin + col * 10) % 60)
        }
    }

    // Smooth day-switch transition morph (draw-phase graphicsLayer)
    val dayMorphProgress = remember { Animatable(1f) }
    LaunchedEffect(grid.studyDayKey, reducedMotion) {
        if (reducedMotion) {
            dayMorphProgress.snapTo(1f)
        } else {
            dayMorphProgress.snapTo(0.45f)
            dayMorphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 160, easing = StudyTrackerMotion.DecelerateEasing),
            )
        }
    }

    // Live current 10-minute slot `(rowIndex, colIndex)` on Today (refreshed every 30s)
    val liveSlotState = remember(grid.studyDayKey, isViewingToday, clock) {
        mutableStateOf(
            if (isViewingToday && clock != null) {
                computeLiveTenMinuteSlot(grid = grid, clock = clock)
            } else {
                null
            },
        )
    }

    LaunchedEffect(grid.studyDayKey, grid.dayResetMinutes, isViewingToday, clock) {
        if (!isViewingToday || clock == null) {
            liveSlotState.value = null
            return@LaunchedEffect
        }
        while (true) {
            liveSlotState.value = computeLiveTenMinuteSlot(grid = grid, clock = clock)
            delay(30_000L)
        }
    }

    // Calm breathing pulse alpha for Today's live 10-minute cell outline (static when Reduced Motion)
    val livePulseAlpha: Float = if (isViewingToday && clock != null && !reducedMotion) {
        val pulseTransition = rememberInfiniteTransition(label = "tenMinLiveSlotPulse")
        val anim by pulseTransition.animateFloat(
            initialValue = 0.52f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tenMinLiveSlotAlpha",
        )
        anim
    } else {
        0.92f
    }

    val hitGeometryHolder = remember { mutableStateOf<GridHitGeometry?>(null) }

    val rowHeightDp = 18.dp
    val rowGapDp = 4.dp
    val headerHeightDp = 20.dp
    val verticalPadDp = 12.dp
    val canvasHeightDp = verticalPadDp * 2 + headerHeightDp + (rowHeightDp * GRID_ROWS) + (rowGapDp * (GRID_ROWS - 1))

    val a11yDescription = remember(grid.studyDayKey, grid.totalActiveMs, grid.rows, subjectSummaries) {
        val dateText = grid.studyDayKey.toLocalDate().format(GRID_A11Y_DATE_FORMAT)
        val occupiedCells = grid.rows.sumOf { row -> row.cells.count { it.isOccupied } }
        if (occupiedCells == 0) {
            "24-hour 10-minute grid for $dateText: no study blocks recorded."
        } else {
            val totalSpoken = formatSpokenDuration(grid.totalActiveMs, includeSeconds = false)
            val topSubject = subjectSummaries.maxByOrNull { it.activeMs }
            val topPhrase = topSubject?.let {
                " Top subject ${it.name} ${formatSpokenDuration(it.activeMs, includeSeconds = false)}."
            }.orEmpty()
            "24-hour 10-minute grid for $dateText: $totalSpoken across ${subjectSummaries.size} ${if (subjectSummaries.size == 1) "subject" else "subjects"}, $occupiedCells filled 10-minute blocks.$topPhrase Tap any filled cell to inspect or edit."
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 24×6 Canvas Matrix inside a single clean Level-1 G2 squircle surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeightDp)
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .graphicsLayer {
                    val m = dayMorphProgress.value
                    alpha = m
                    if (!reducedMotion) {
                        translationY = (1f - m) * 6.dp.toPx()
                    }
                }
                .semantics { contentDescription = a11yDescription }
                .pointerInput(grid) {
                    detectTapGestures { offset ->
                        val geo = hitGeometryHolder.value ?: return@detectTapGestures
                        val relX = offset.x - geo.gridLeft
                        val relY = offset.y - geo.gridTop
                        if (relX < 0f || relY < 0f) return@detectTapGestures
                        val colStride = geo.cellWidth + geo.colGap
                        val rowStride = geo.cellHeight + geo.rowGap
                        val col = (relX / colStride).toInt()
                        val row = (relY / rowStride).toInt()
                        if (row in 0 until grid.rows.size && col in 0 until GRID_COLS) {
                            val cell = grid.rows[row].cells[col]
                            if (cell.isOccupied) {
                                haptic.subtleTap()
                                onCellTapped(cell)
                            }
                        }
                    }
                }
                .drawWithCache {
                    val padH = 12.dp.toPx()
                    val padV = verticalPadDp.toPx()
                    val labelRailWidth = if (grid.dayResetMinutes % 60 == 0) 28.dp.toPx() else 42.dp.toPx()
                    val labelGap = 8.dp.toPx()
                    val colGap = 4.dp.toPx()
                    val rowGap = rowGapDp.toPx()
                    val cellHeight = rowHeightDp.toPx()
                    val headerH = headerHeightDp.toPx()
                    val gridLeft = padH + labelRailWidth + labelGap
                    val gridTop = padV + headerH
                    val gridWidth = (size.width - gridLeft - padH).coerceAtLeast(1f)
                    val cellWidth = ((gridWidth - colGap * (GRID_COLS - 1)) / GRID_COLS).coerceAtLeast(1f)
                    val cornerRadiusPx = 4.5.dp.toPx()
                    val cellCorner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                    val emptyStroke = Stroke(width = 0.5.dp.toPx())
                    val liveStroke = Stroke(width = 1.5.dp.toPx())
                    val selectedStroke = Stroke(width = 1.75.dp.toPx())
                    val hatchStrokeWidth = 0.75.dp.toPx()
                    val hatchStep = 5.dp.toPx()

                    hitGeometryHolder.value = GridHitGeometry(
                        gridLeft = gridLeft,
                        gridTop = gridTop,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        colGap = colGap,
                        rowGap = rowGap,
                    )

                    val emptyCellFill = palette.elevated.copy(alpha = if (palette.isDark) 0.78f else 0.72f)
                    val emptyCellBorder = palette.hairline
                    val dstGapFill = palette.interactive.copy(alpha = 0.45f)
                    val dstHatchColor = palette.inkTertiary.copy(alpha = 0.30f)
                    val selectedOutlineColor = palette.inkPrimary
                    val liveAccentColor = palette.accent

                    val cachedColLabels = ArrayList<CachedGridLabel>(GRID_COLS)
                    for (col in 0 until GRID_COLS) {
                        val layout = textMeasurer.measure(
                            text = colHeaders[col],
                            style = axisStyle,
                            maxLines = 1,
                        )
                        val cellLeft = gridLeft + col * (cellWidth + colGap)
                        cachedColLabels += CachedGridLabel(
                            layout = layout,
                            topLeft = Offset(
                                x = cellLeft + (cellWidth - layout.size.width) * 0.5f,
                                y = padV + (headerH - layout.size.height) * 0.3f,
                            ),
                        )
                    }

                    val cachedRowLabels = ArrayList<CachedGridLabel>(grid.rows.size)
                    val cachedCells = ArrayList<CachedGridCellDraw>(GRID_ROWS * GRID_COLS)

                    for (rowIdx in grid.rows.indices) {
                        val row = grid.rows[rowIdx]
                        val rowTop = gridTop + rowIdx * (cellHeight + rowGap)
                        val rowLabelLayout = textMeasurer.measure(
                            text = row.displayHourLabel,
                            style = axisStyle,
                            maxLines = 1,
                        )
                        cachedRowLabels += CachedGridLabel(
                            layout = rowLabelLayout,
                            topLeft = Offset(
                                x = (padH + labelRailWidth - rowLabelLayout.size.width).coerceAtLeast(padH),
                                y = rowTop + (cellHeight - rowLabelLayout.size.height) * 0.5f,
                            ),
                        )

                        for (colIdx in row.cells.indices) {
                            val cell = row.cells[colIdx]
                            val cellLeft = gridLeft + colIdx * (cellWidth + colGap)
                            val rect = Rect(
                                left = cellLeft,
                                top = rowTop,
                                right = cellLeft + cellWidth,
                                bottom = rowTop + cellHeight,
                            )
                            val clipPath = Path().apply {
                                addRoundRect(RoundRect(rect = rect, cornerRadius = cellCorner))
                            }

                            val slices = if (cell.slices.isEmpty()) {
                                emptyList()
                            } else {
                                cell.slices.map { slice ->
                                    val subject = subjectsById[slice.subjectId]
                                    val slotIdx = Math.floorMod(subject?.colorSlotIndex ?: 0, subjectPalette.size)
                                    val slot = subjectPalette[slotIdx]
                                    val sliceLeft = cellLeft + (slice.startFraction.coerceIn(0f, 1f) * cellWidth)
                                    val sliceRight = cellLeft + (slice.endFraction.coerceIn(0f, 1f) * cellWidth)
                                    val sliceWidth = (sliceRight - sliceLeft).coerceAtLeast(1.5.dp.toPx())
                                    CachedSliceDraw(
                                        left = sliceLeft,
                                        width = sliceWidth.coerceAtMost(rect.right - sliceLeft),
                                        color = slot.accent,
                                    )
                                }
                            }

                            cachedCells += CachedGridCellDraw(
                                rowIndex = rowIdx,
                                colIndex = colIdx,
                                rect = rect,
                                clipPath = clipPath,
                                isDstGap = cell.isDstGap,
                                isOccupied = cell.isOccupied,
                                slices = slices,
                            )
                        }
                    }

                    val midnightRowY = if (grid.dayResetMinutes > 0) {
                        val midnightRowIdx = grid.rows.indexOfFirst { it.logicalHourIndex > 0 && it.wallClockHour == 0 }
                        if (midnightRowIdx > 0) {
                            gridTop + midnightRowIdx * (cellHeight + rowGap) - rowGap * 0.5f
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                    val midnightRuleColor = palette.inkSecondary.copy(alpha = 0.45f)
                    val gridRight = gridLeft + gridWidth

                    onDrawBehind {
                        // 1. Column minute headers
                        for (i in 0 until cachedColLabels.size) {
                            val lbl = cachedColLabels[i]
                            drawText(textLayoutResult = lbl.layout, topLeft = lbl.topLeft)
                        }

                        // 2. Row hour labels
                        for (i in 0 until cachedRowLabels.size) {
                            val lbl = cachedRowLabels[i]
                            drawText(textLayoutResult = lbl.layout, topLeft = lbl.topLeft)
                        }

                        // 2b. Subtle midnight boundary line when dayResetMinutes > 0
                        if (midnightRowY != null) {
                            drawLine(
                                color = midnightRuleColor,
                                start = Offset(gridLeft, midnightRowY),
                                end = Offset(gridRight, midnightRowY),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }

                        val liveSlot = liveSlotState.value

                        // 3. 24×6 G2 squircle cells + proportional subject slices + live slot accent
                        for (i in 0 until cachedCells.size) {
                            val cell = cachedCells[i]
                            drawStudySquircle(
                                color = if (cell.isDstGap) dstGapFill else emptyCellFill,
                                topLeft = cell.rect.topLeft,
                                size = cell.rect.size,
                                topLeftCornerPx = cornerRadiusPx,
                            )

                            if (cell.isDstGap && !cell.isOccupied) {
                                clipPath(cell.clipPath) {
                                    var hx = cell.rect.left - cell.rect.height
                                    while (hx < cell.rect.right) {
                                        drawLine(
                                            color = dstHatchColor,
                                            start = Offset(hx, cell.rect.bottom),
                                            end = Offset(hx + cell.rect.height, cell.rect.top),
                                            strokeWidth = hatchStrokeWidth,
                                        )
                                        hx += hatchStep
                                    }
                                }
                            } else if (cell.isOccupied) {
                                clipPath(cell.clipPath) {
                                    for (s in 0 until cell.slices.size) {
                                        val slice = cell.slices[s]
                                        drawRect(
                                            color = slice.color,
                                            topLeft = Offset(slice.left, cell.rect.top),
                                            size = Size(slice.width, cell.rect.height),
                                        )
                                    }
                                }
                            }

                            val isSelected = selectedCell != null &&
                                selectedCell.first == cell.rowIndex &&
                                selectedCell.second == cell.colIndex
                            val isLiveCurrent = liveSlot != null &&
                                liveSlot.first == cell.rowIndex &&
                                liveSlot.second == cell.colIndex

                            when {
                                isSelected -> {
                                    drawStudySquircle(
                                        color = selectedOutlineColor,
                                        topLeft = cell.rect.topLeft,
                                        size = cell.rect.size,
                                        topLeftCornerPx = cornerRadiusPx,
                                        style = selectedStroke,
                                    )
                                }
                                isLiveCurrent -> {
                                    if (!cell.isOccupied) {
                                        drawStudySquircle(
                                            color = liveAccentColor.copy(alpha = 0.14f * livePulseAlpha),
                                            topLeft = cell.rect.topLeft,
                                            size = cell.rect.size,
                                            topLeftCornerPx = cornerRadiusPx,
                                        )
                                    }
                                    drawStudySquircle(
                                        color = liveAccentColor.copy(alpha = livePulseAlpha),
                                        topLeft = cell.rect.topLeft,
                                        size = cell.rect.size,
                                        topLeftCornerPx = cornerRadiusPx,
                                        style = liveStroke,
                                    )
                                }
                                !cell.isOccupied -> {
                                    drawStudySquircle(
                                        color = emptyCellBorder,
                                        topLeft = cell.rect.topLeft,
                                        size = cell.rect.size,
                                        topLeftCornerPx = cornerRadiusPx,
                                        style = emptyStroke,
                                    )
                                }
                            }
                        }
                    }
                },
        )

        // Compact horizontal subject color legend strip (or calm empty action)
        if (subjectSummaries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                subjectSummaries.forEach { summary ->
                    val slot = StudyTrackerThemeTokens.subjectColorFor(summary.colorSlotIndex)
                    Row(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(palette.raised)
                            .border(0.5.dp, palette.hairline, shapes.chip)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(slot.accent),
                        )
                        Text(
                            text = summary.name,
                            style = typography.caption,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = DurationFormatter.formatCompact(summary.activeMs),
                            style = typography.caption,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.control)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "No filled 10-minute blocks on this day",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(shapes.chip)
                        .tactilePressScale(pressedScale = 0.95f)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Log manual study session",
                        ) {
                            haptic.subtleTap()
                            onAddManualSession()
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Log",
                        style = typography.label,
                        color = palette.accent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun computeLiveTenMinuteSlot(
    grid: TenMinuteGrid,
    clock: MonotonicClock,
): Pair<Int, Int>? {
    val zoneId = clock.systemZoneId()
    val dayStartUtcMs = grid.studyDayKey.dayStartUtcMs(zoneId, grid.dayResetMinutes)
    val elapsedMinutes = ((clock.currentWallUtcMs() - dayStartUtcMs) / 60_000L).toInt()
    if (elapsedMinutes < 0) return null
    val row = elapsedMinutes / 60
    val col = (elapsedMinutes % 60) / 10
    if (row !in grid.rows.indices || col !in 0 until GRID_COLS) return null
    return row to col
}
