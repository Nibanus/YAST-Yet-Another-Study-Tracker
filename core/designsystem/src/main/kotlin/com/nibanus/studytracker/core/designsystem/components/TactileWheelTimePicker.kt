package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

/**
 * Pure cylindrical 3D visual transform parameters for a single wheel drum row.
 */
@Immutable
data class WheelItemVisual(
    val rotationXDegrees: Float,
    val scaleY: Float,
    val alpha: Float,
)

/** Normalizes any integer hour cleanly into `0..23`. */
fun normalizeHour24(hour: Int): Int = Math.floorMod(hour, 24)

/** Normalizes any integer minute cleanly into `0..59`. */
fun normalizeMinute(minute: Int): Int = Math.floorMod(minute, 60)

/**
 * Computes smooth cylindrical 3D perspective parameters for a drum item located
 * [distanceFromCenterRows] rows away from the center selection band (`0f` = centered).
 */
fun computeWheelItemVisual(
    distanceFromCenterRows: Float,
    reducedMotion: Boolean = false,
): WheelItemVisual {
    val clamped = distanceFromCenterRows.coerceIn(-3f, 3f)
    val absDist = abs(clamped)
    val alpha = (1f - absDist * 0.30f).coerceIn(0.18f, 1f)
    if (reducedMotion) {
        return WheelItemVisual(
            rotationXDegrees = 0f,
            scaleY = 1f,
            alpha = alpha,
        )
    }
    val rotationX = if (clamped == 0f) 0f else (-clamped * 22f).coerceIn(-56f, 56f)
    val scaleY = (1f - absDist * 0.08f).coerceIn(0.76f, 1f)
    return WheelItemVisual(
        rotationXDegrees = rotationX,
        scaleY = scaleY,
        alpha = alpha,
    )
}

/**
 * Smooth inline 3D-perspective vertical snapping wheel time picker (`HH : MM`) with strict
 * tabular numerals (`tnum, lnum`), surface-agnostic top/bottom alpha fade masks, and
 * [HapticEngine.scrubTick] haptic feedback on every detent crossing.
 *
 * Designed to expand inline inside `SessionEditorSheet` — completely replacing stock
 * modal `AlertDialog(TimePicker)`.
 */
@Composable
fun TactileWheelTimePicker(
    hour: Int,
    minute: Int,
    onTimeChanged: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier,
    minuteStep: Int = 1,
    visibleRowCount: Int = 5,
    rowHeight: Dp = 40.dp,
    digitStyle: TextStyle = StudyTrackerThemeTokens.typography.focusSecondaryTimer,
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes
    val hapticEngine = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val safeVisibleRows = if (visibleRowCount % 2 == 1) visibleRowCount.coerceIn(3, 7) else 5
    val halfRows = safeVisibleRows / 2
    val safeMinuteStep = minuteStep.coerceIn(1, 30)

    val hours = remember { List(24) { it } }
    val minutes = remember(safeMinuteStep) {
        (0 until 60 step safeMinuteStep).toList()
    }

    val normalizedHour = normalizeHour24(hour)
    val normalizedMinute = normalizeMinute(minute)
    val initialMinuteIndex = remember(minutes, normalizedMinute) {
        minutes.indices.minByOrNull { abs(minutes[it] - normalizedMinute) } ?: 0
    }

    val hourListState = rememberLazyListState(initialFirstVisibleItemIndex = normalizedHour)
    val minuteListState = rememberLazyListState(initialFirstVisibleItemIndex = initialMinuteIndex)

    var selectedHour by remember { mutableIntStateOf(normalizedHour) }
    var selectedMinuteIndex by remember { mutableIntStateOf(initialMinuteIndex) }
    val currentOnTimeChanged by rememberUpdatedState(onTimeChanged)

    // Sync external hour/minute mutations without disrupting an active user drag.
    LaunchedEffect(normalizedHour) {
        if (normalizedHour != selectedHour && !hourListState.isScrollInProgress) {
            selectedHour = normalizedHour
            hourListState.scrollToItem(normalizedHour)
        }
    }
    LaunchedEffect(initialMinuteIndex) {
        if (initialMinuteIndex != selectedMinuteIndex && !minuteListState.isScrollInProgress) {
            selectedMinuteIndex = initialMinuteIndex
            minuteListState.scrollToItem(initialMinuteIndex)
        }
    }

    LaunchedEffect(hourListState) {
        snapshotFlow { centeredItemIndex(hourListState, hours.lastIndex) }
            .distinctUntilChanged()
            .drop(1)
            .collect { idx ->
                if (idx != selectedHour) {
                    selectedHour = idx
                    hapticEngine.scrubTick()
                    val resolvedMinute = minutes.getOrElse(selectedMinuteIndex) { 0 }
                    currentOnTimeChanged(hours[idx], resolvedMinute)
                }
            }
    }

    LaunchedEffect(minuteListState, minutes) {
        snapshotFlow { centeredItemIndex(minuteListState, minutes.lastIndex) }
            .distinctUntilChanged()
            .drop(1)
            .collect { idx ->
                if (idx != selectedMinuteIndex) {
                    selectedMinuteIndex = idx
                    hapticEngine.scrubTick()
                    currentOnTimeChanged(hours[selectedHour], minutes[idx])
                }
            }
    }

    val tabularDigitStyle = remember(digitStyle) {
        if (digitStyle.fontFeatureSettings?.contains("tnum") == true) {
            digitStyle
        } else {
            digitStyle.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
        }
    }

    val totalHeight = rowHeight * safeVisibleRows

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .semantics {
                contentDescription = "Time picker ${"%02d:%02d".format(selectedHour, minutes.getOrElse(selectedMinuteIndex) { 0 })}"
            },
        contentAlignment = Alignment.Center,
    ) {
        // Central selection highlight capsule with crisp 0.5dp perimeter hairline.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(rowHeight)
                .background(color = palette.interactive.copy(alpha = 0.72f), shape = shapes.control)
                .border(width = 0.5.dp, color = palette.hairline, shape = shapes.control),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WheelDrumColumn(
                items = hours,
                listState = hourListState,
                rowHeight = rowHeight,
                halfVisibleRows = halfRows,
                digitStyle = tabularDigitStyle,
                selectedColor = palette.inkPrimary,
                unselectedColor = palette.inkSecondary,
                reducedMotion = reducedMotion,
                modifier = Modifier.width(84.dp),
            )

            Text(
                text = ":",
                style = tabularDigitStyle,
                color = palette.inkPrimary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            WheelDrumColumn(
                items = minutes,
                listState = minuteListState,
                rowHeight = rowHeight,
                halfVisibleRows = halfRows,
                digitStyle = tabularDigitStyle,
                selectedColor = palette.inkPrimary,
                unselectedColor = palette.inkSecondary,
                reducedMotion = reducedMotion,
                modifier = Modifier.width(84.dp),
            )
        }
    }
}

@Composable
private fun WheelDrumColumn(
    items: List<Int>,
    listState: LazyListState,
    rowHeight: Dp,
    halfVisibleRows: Int,
    digitStyle: TextStyle,
    selectedColor: Color,
    unselectedColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val centeredIndex by remember(listState, items.size) {
        derivedStateOf { centeredItemIndex(listState, items.lastIndex) }
    }
    val verticalFadeBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.22f to Color.Black,
            0.78f to Color.Black,
            1.00f to Color.Transparent,
        )
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFlingBehavior,
        contentPadding = PaddingValues(vertical = rowHeight * halfVisibleRows),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .height(rowHeight * (halfVisibleRows * 2 + 1))
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = verticalFadeBrush,
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        items(
            count = items.size,
            key = { index -> items[index] },
        ) { index ->
            val value = items[index]
            val formatted = remember(value) { "%02d".format(value) }
            val isCentered = centeredIndex == index

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .graphicsLayer {
                        val layoutInfo = listState.layoutInfo
                        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
                        val distanceRows = if (itemInfo != null && itemInfo.size > 0) {
                            val itemCenter = itemInfo.offset + itemInfo.size / 2f
                            (itemCenter - viewportCenter) / itemInfo.size.toFloat()
                        } else {
                            (index - listState.firstVisibleItemIndex).toFloat()
                        }
                        val visual = computeWheelItemVisual(
                            distanceFromCenterRows = distanceRows,
                            reducedMotion = reducedMotion,
                        )
                        rotationX = visual.rotationXDegrees
                        scaleY = visual.scaleY
                        alpha = visual.alpha
                        cameraDistance = 12f * density
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatted,
                    style = digitStyle,
                    color = if (isCentered) selectedColor else unselectedColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun centeredItemIndex(listState: LazyListState, lastIndex: Int): Int {
    if (lastIndex <= 0) return 0
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return listState.firstVisibleItemIndex.coerceIn(0, lastIndex)
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    val closest = visible.minByOrNull { item ->
        val itemCenter = item.offset + item.size / 2
        abs(itemCenter - viewportCenter)
    }
    return (closest?.index ?: listState.firstVisibleItemIndex).coerceIn(0, lastIndex)
}
