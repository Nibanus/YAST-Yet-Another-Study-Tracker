package com.nibanus.studytracker.feature.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.analytics.SessionMosaicTile
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MOSAIC_INSPECT_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

internal const val DEFAULT_MOSAIC_UNITS_PER_ROW: Int = 12
private const val MOSAIC_ROW_HEIGHT_DP: Int = 22
private const val MOSAIC_ROW_GAP_DP: Int = 4

/**
 * Positioned geometric tile inside the Living Session Mosaic canvas.
 */
internal data class MosaicTileLayout(
    val tileIndex: Int,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val rowIndex: Int,
)

/**
 * Deterministically groups tile indices into visual rows whose combined `visualWeight` (`1..3`)
 * approaches [targetUnitsPerRow].
 */
internal fun packSessionMosaicRows(
    tiles: List<SessionMosaicTile>,
    targetUnitsPerRow: Int = DEFAULT_MOSAIC_UNITS_PER_ROW,
): List<List<Int>> {
    if (tiles.isEmpty()) return emptyList()
    val safeTarget = targetUnitsPerRow.coerceAtLeast(3)
    val rows = ArrayList<MutableList<Int>>()
    var currentRow = ArrayList<Int>()
    var currentUnits = 0

    for (i in tiles.indices) {
        val weight = tiles[i].visualWeight.coerceIn(1, 3)
        if (currentRow.isNotEmpty() && currentUnits + weight > safeTarget) {
            rows.add(currentRow)
            currentRow = ArrayList()
            currentUnits = 0
        }
        currentRow.add(i)
        currentUnits += weight
    }
    if (currentRow.isNotEmpty()) {
        rows.add(currentRow)
    }
    return rows
}

/**
 * Pure deterministic geometric layout packing every [SessionMosaicTile] into crisp full-width
 * rows scaled by `visualWeight` (`1..3`). Partial final rows avoid over-stretching single tiles.
 */
internal fun computeSessionMosaicGeometry(
    tiles: List<SessionMosaicTile>,
    canvasWidthPx: Float,
    rowHeightPx: Float,
    gapPx: Float,
    targetUnitsPerRow: Int = DEFAULT_MOSAIC_UNITS_PER_ROW,
): List<MosaicTileLayout> {
    if (tiles.isEmpty() || canvasWidthPx <= 0f || rowHeightPx <= 0f) return emptyList()
    val safeTarget = targetUnitsPerRow.coerceAtLeast(3)
    val rows = packSessionMosaicRows(tiles, safeTarget)
    val result = ArrayList<MosaicTileLayout>(tiles.size)

    rows.forEachIndexed { rowIdx, rowIndices ->
        val rowTop = rowIdx * (rowHeightPx + gapPx)
        val rowWeightSum = rowIndices.sumOf { tiles[it].visualWeight.coerceIn(1, 3) }.coerceAtLeast(1)
        val totalGap = gapPx * (rowIndices.size - 1).coerceAtLeast(0)
        val usableWidth = (canvasWidthPx - totalGap).coerceAtLeast(1f)
        val isLastRow = rowIdx == rows.lastIndex
        val shouldJustify = !isLastRow || rowWeightSum >= (safeTarget * 0.65f)
        val denominatorUnits = if (shouldJustify) rowWeightSum.toFloat() else safeTarget.toFloat()

        var cursorX = 0f
        rowIndices.forEachIndexed { posInRow, tileIdx ->
            val weight = tiles[tileIdx].visualWeight.coerceIn(1, 3)
            val rawW = if (shouldJustify && posInRow == rowIndices.lastIndex) {
                (canvasWidthPx - cursorX).coerceAtLeast(2f)
            } else {
                (usableWidth * (weight.toFloat() / denominatorUnits)).coerceAtLeast(2f)
            }
            val clampedW = rawW.coerceAtMost((canvasWidthPx - cursorX).coerceAtLeast(0f))
            result.add(
                MosaicTileLayout(
                    tileIndex = tileIdx,
                    left = cursorX,
                    top = rowTop,
                    width = clampedW,
                    height = rowHeightPx,
                    rowIndex = rowIdx,
                ),
            )
            cursorX += clampedW + gapPx
        }
    }

    return result
}

/**
 * Pure O(N) tap hit-test returning the index of the tapped tile or `-1` if outside all tiles.
 */
internal fun hitTestMosaicTile(
    x: Float,
    y: Float,
    rects: List<MosaicTileLayout>,
): Int {
    for (r in rects) {
        if (x >= r.left && x <= r.left + r.width && y >= r.top && y <= r.top + r.height) {
            return r.tileIndex
        }
    }
    return -1
}

/**
 * Pure footer prompt formatting helper for [SessionMosaicCard].
 */
internal fun formatMosaicCollectedFooter(tileCount: Int): String {
    val word = if (tileCount == 1) "session" else "sessions"
    return "$tileCount $word collected · tap a tile to inspect"
}

/**
 * Gallery-worthy FocusPomo-inspired Living Session Mosaic displaying up to 60 recent completed
 * study sessions as color-coded OKLCH geometric tiles (`visualWeight` `1..3` by duration, subtle
 * specular top-edge sheen on [FocusFeel.DEEP] sessions).
 *
 * Adreno-610 craft guarantees:
 * - Zero backdrop blur (`hazeSource`/`hazeEffect`).
 * - Zero per-frame allocations (`drawWithCache` + analytic `drawStudySquircle`).
 * - Draw-phase-only [MutableIntState] tile selection so tapping inspects without outer recomposition.
 */
@Composable
fun SessionMosaicCard(
    tiles: List<SessionMosaicTile>,
    subjectNameById: Map<String, String>,
    subjectColorSlotById: Map<String, Int>,
    modifier: Modifier = Modifier,
) {
    if (tiles.isEmpty()) return

    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val selectedTileIndex: MutableIntState = remember(tiles) { mutableIntStateOf(-1) }
    var cachedLayouts by remember(tiles) { mutableStateOf<List<MosaicTileLayout>>(emptyList()) }

    val rowCount = remember(tiles) {
        packSessionMosaicRows(tiles, DEFAULT_MOSAIC_UNITS_PER_ROW).size.coerceAtLeast(1)
    }
    val canvasHeightDp = remember(rowCount) {
        (rowCount * MOSAIC_ROW_HEIGHT_DP + (rowCount - 1).coerceAtLeast(0) * MOSAIC_ROW_GAP_DP)
            .coerceIn(MOSAIC_ROW_HEIGHT_DP, 260)
            .dp
    }
    val hasDeepSession = remember(tiles) { tiles.any { it.focusFeel == FocusFeel.DEEP } }
    val tileAccentColors = tiles.map { tile ->
        val slotIndex = subjectColorSlotById[tile.subjectId] ?: 0
        StudyTrackerThemeTokens.subjectColorFor(slotIndex).accent
    }

    val accessibilitySummary = remember(tiles) {
        val totalMs = tiles.sumOf { it.durationMs }
        val deepCount = tiles.count { it.focusFeel == FocusFeel.DEEP }
        val deepPhrase = if (deepCount > 0) ", including $deepCount deep focus" else ""
        "Living Session Mosaic: ${tiles.size} recent study sessions totaling " +
            "${formatSpokenDuration(totalMs, includeSeconds = false)}$deepPhrase. Tap any tile to inspect."
    }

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Session Mosaic",
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Recent study sessions sized by duration",
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (hasDeepSession) {
                    Row(
                        modifier = Modifier
                            .clip(shapes.pill)
                            .background(palette.elevated, shapes.pill)
                            .border(0.5.dp, palette.hairline, shapes.pill)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.positive),
                        )
                        Text(
                            text = "Deep sheen",
                            style = typography.caption,
                            color = palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Framed geometric mosaic gallery Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(
                        palette.ground.copy(alpha = if (palette.isDark) 0.56f else 0.72f),
                        shapes.control,
                    )
                    .border(0.5.dp, palette.hairline, shapes.control)
                    .padding(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(canvasHeightDp)
                        .semantics { contentDescription = accessibilitySummary }
                        .pointerInput(tiles) {
                            detectTapGestures { offset ->
                                val hit = hitTestMosaicTile(offset.x, offset.y, cachedLayouts)
                                if (hit >= 0) {
                                    if (selectedTileIndex.intValue == hit) {
                                        selectedTileIndex.intValue = -1
                                    } else {
                                        selectedTileIndex.intValue = hit
                                        haptic.scrubTick(
                                            emphasis = tiles[hit].focusFeel == FocusFeel.DEEP,
                                        )
                                    }
                                } else {
                                    selectedTileIndex.intValue = -1
                                }
                            }
                        }
                        .drawWithCache {
                            val rowHeightPx = MOSAIC_ROW_HEIGHT_DP.dp.toPx()
                            val gapPx = MOSAIC_ROW_GAP_DP.dp.toPx()
                            val cornerPx = 5.5.dp.toPx()
                            val layouts = computeSessionMosaicGeometry(
                                tiles = tiles,
                                canvasWidthPx = size.width,
                                rowHeightPx = rowHeightPx,
                                gapPx = gapPx,
                                targetUnitsPerRow = DEFAULT_MOSAIC_UNITS_PER_ROW,
                            )
                            cachedLayouts = layouts

                            val selectionOutlineColor = palette.inkPrimary
                            val selectionStroke = Stroke(width = 1.75.dp.toPx())
                            val deepPipColor = Color.White.copy(alpha = if (palette.isDark) 0.85f else 0.92f)
                            val sheenTopColor = Color.White.copy(alpha = if (palette.isDark) 0.30f else 0.36f)
                            val sheenMidColor = Color.Transparent
                            val deepPipRadius = 2.dp.toPx()
                            val deepPipInset = 4.5.dp.toPx()

                            val sheenBrushes = layouts.map { rect ->
                                val isDeep = tiles[rect.tileIndex].focusFeel == FocusFeel.DEEP
                                if (isDeep) {
                                    Brush.verticalGradient(
                                        0f to sheenTopColor,
                                        0.48f to sheenMidColor,
                                        startY = rect.top,
                                        endY = rect.top + rect.height,
                                    )
                                } else {
                                    null
                                }
                            }

                            val fillColors = layouts.map { rect ->
                                val tile = tiles[rect.tileIndex]
                                val base = tileAccentColors[rect.tileIndex]
                                val alphaFactor = when (tile.visualWeight) {
                                    3 -> if (palette.isDark) 0.96f else 0.94f
                                    2 -> if (palette.isDark) 0.84f else 0.82f
                                    else -> if (palette.isDark) 0.70f else 0.68f
                                }
                                base.copy(alpha = alphaFactor)
                            }

                            onDrawBehind {
                                val selectedIdx = selectedTileIndex.intValue
                                val hasSelection = selectedIdx >= 0

                                for (i in layouts.indices) {
                                    val rect = layouts[i]
                                    val isSelected = rect.tileIndex == selectedIdx
                                    val tileAlpha = if (hasSelection && !isSelected) 0.42f else 1f
                                    val tileSize = Size(rect.width, rect.height)
                                    val tileTopLeft = Offset(rect.left, rect.top)
                                    val effectiveCorner = cornerPx.coerceAtMost(minOf(rect.width, rect.height) / 2f)

                                    drawStudySquircle(
                                        color = fillColors[i],
                                        topLeft = tileTopLeft,
                                        size = tileSize,
                                        topLeftCornerPx = effectiveCorner,
                                        alpha = tileAlpha,
                                    )

                                    val sheen = sheenBrushes[i]
                                    if (sheen != null) {
                                        drawStudySquircle(
                                            brush = sheen,
                                            topLeft = tileTopLeft,
                                            size = tileSize,
                                            topLeftCornerPx = effectiveCorner,
                                            alpha = tileAlpha,
                                        )
                                        if (rect.width >= deepPipInset * 2.5f) {
                                            drawCircle(
                                                color = deepPipColor,
                                                radius = deepPipRadius,
                                                center = Offset(
                                                    x = rect.left + rect.width - deepPipInset,
                                                    y = rect.top + deepPipInset,
                                                ),
                                                alpha = tileAlpha,
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        drawStudySquircle(
                                            color = selectionOutlineColor,
                                            topLeft = Offset(rect.left - 0.5.dp.toPx(), rect.top - 0.5.dp.toPx()),
                                            size = Size(rect.width + 1.dp.toPx(), rect.height + 1.dp.toPx()),
                                            topLeftCornerPx = effectiveCorner + 0.5.dp.toPx(),
                                            style = selectionStroke,
                                        )
                                    }
                                }
                            }
                        },
                )
            }

            // Isolated tap-inspection footer so tile taps never recompose the canvas card
            MosaicFooterReadout(
                tiles = tiles,
                selectedTileIndexState = selectedTileIndex,
                subjectNameById = subjectNameById,
                subjectColorSlotById = subjectColorSlotById,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MosaicFooterReadout(
    tiles: List<SessionMosaicTile>,
    selectedTileIndexState: MutableIntState,
    subjectNameById: Map<String, String>,
    subjectColorSlotById: Map<String, Int>,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val selectedTile = tiles.getOrNull(selectedTileIndexState.intValue)

    if (selectedTile == null) {
        Text(
            text = formatMosaicCollectedFooter(tiles.size),
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        val subjectName = subjectNameById[selectedTile.subjectId] ?: "Study Session"
        val slotColor = StudyTrackerThemeTokens.subjectColorFor(
            subjectColorSlotById[selectedTile.subjectId] ?: 0,
        ).accent
        val dateText = remember(selectedTile.studyDayKey) {
            selectedTile.studyDayKey.toLocalDate().format(MOSAIC_INSPECT_DATE_FORMAT)
        }
        val durationText = remember(selectedTile.durationMs) {
            DurationFormatter.formatCompact(selectedTile.durationMs)
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.chip)
                .background(palette.elevated, shapes.chip)
                .border(0.5.dp, palette.hairline, shapes.chip)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(slotColor),
                )
                Text(
                    text = subjectName,
                    style = typography.label,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "· $dateText · $durationText",
                style = typography.bodyCompact.copy(fontFeatureSettings = "tnum, lnum"),
                color = palette.inkSecondary,
                maxLines = 1,
                softWrap = false,
            )

            selectedTile.focusFeel?.let { feel ->
                val feelTint = when (feel) {
                    FocusFeel.DEEP -> palette.positive
                    FocusFeel.STEADY -> palette.accent
                    FocusFeel.SCATTERED -> palette.warning
                }
                Box(
                    modifier = Modifier
                        .clip(shapes.pill)
                        .background(feelTint.copy(alpha = if (palette.isDark) 0.20f else 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = feel.label,
                        style = typography.caption,
                        color = feelTint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
