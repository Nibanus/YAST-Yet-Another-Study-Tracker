package com.nibanus.studytracker.feature.timeline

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TenMinuteCell
import com.nibanus.studytracker.core.model.TenMinuteGrid

private const val GRID_ROWS = 24
private const val GRID_COLS = 6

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
 * Jetpack Compose `Canvas` (`drawWithCache` + `onDrawBehind`).
 *
 * - 24 rows anchored to `grid.dayResetMinutes` (`00..23` or shifted reset hour, `tnum` labels).
 * - 6 columns (`:00`, `:10`, `:20`, `:30`, `:40`, `:50`).
 * - Occupied cells render exact proportional horizontal OKLCH subject slices clipped cleanly
 *   inside `4.dp` rounded cells so micro-breaks and multi-subject transitions stay razor sharp.
 * - Tapping any occupied cell highlights it (`subtleTap()` haptic) and triggers [onCellTapped].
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
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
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

    val hitGeometryHolder = remember { mutableStateOf<GridHitGeometry?>(null) }

    val rowHeightDp = 18.dp
    val rowGapDp = 4.dp
    val headerHeightDp = 20.dp
    val verticalPadDp = 12.dp
    val canvasHeightDp = verticalPadDp * 2 + headerHeightDp + (rowHeightDp * GRID_ROWS) + (rowGapDp * (GRID_ROWS - 1))

    val a11yDescription = remember(grid.totalActiveMs, subjectSummaries.size) {
        val totalText = DurationFormatter.formatCompact(grid.totalActiveMs)
        "24 by 6 ten-minute study grid. Total recorded $totalText across ${subjectSummaries.size} subjects. Tap any filled cell to inspect or edit its session."
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 24×6 Canvas Matrix inside a single clean Level-1 tonal surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeightDp)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(18.dp))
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
                    val cornerRadiusPx = 4.dp.toPx()
                    val cellCorner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                    val emptyStroke = Stroke(width = 0.5.dp.toPx())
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

                    // Pre-measure column headers (:00..:50)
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

                    // Pre-measure row hour labels & 144 cells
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
                                    val slot = subjectColorForSlot(subject?.colorSlotIndex ?: 0, palette.isDark)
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

                    // Optional midnight crossing divider when dayResetMinutes > 0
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

                        // 3. 24×6 rounded cells + proportional subject color slices
                        for (i in 0 until cachedCells.size) {
                            val cell = cachedCells[i]
                            drawRoundRect(
                                color = if (cell.isDstGap) dstGapFill else emptyCellFill,
                                topLeft = cell.rect.topLeft,
                                size = cell.rect.size,
                                cornerRadius = cellCorner,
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
                            if (isSelected) {
                                drawRoundRect(
                                    color = selectedOutlineColor,
                                    topLeft = cell.rect.topLeft,
                                    size = cell.rect.size,
                                    cornerRadius = cellCorner,
                                    style = selectedStroke,
                                )
                            } else if (!cell.isOccupied) {
                                drawRoundRect(
                                    color = emptyCellBorder,
                                    topLeft = cell.rect.topLeft,
                                    size = cell.rect.size,
                                    cornerRadius = cellCorner,
                                    style = emptyStroke,
                                )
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
                    val slot = subjectColorForSlot(summary.colorSlotIndex, palette.isDark)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.raised)
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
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
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "No filled 10-minute blocks on this day",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .tactilePressScale(pressedScale = 0.95f)
                        .clickable(role = Role.Button) {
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
                    )
                }
            }
        }
    }
}
