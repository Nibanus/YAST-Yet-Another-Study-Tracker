package com.nibanus.studytracker.feature.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.VerticalHairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.analytics.ChronicleDayRow
import com.nibanus.studytracker.core.model.analytics.ChronicleMetricMode
import com.nibanus.studytracker.core.model.analytics.ChronicleSummaryBucket
import com.nibanus.studytracker.core.model.analytics.MonthlyChronicleCalculator
import com.nibanus.studytracker.core.model.analytics.MonthlyChronicleReport
import kotlin.math.roundToInt

private val TOP_AXIS_HEIGHT = 22.dp
private val ROW_HEIGHT = 23.dp
private val BOTTOM_AXIS_HEIGHT = 20.dp
private val SPINE_WIDTH = 26.dp
private val LEFT_TO_SPINE_GAP = 4.dp
private val SPINE_TO_RIGHT_GAP = 6.dp
private const val LEFT_CHART_WIDTH_FRACTION = 0.51f
private const val NOTES_LANE_WIDTH_FRACTION = 0.62f
private const val STRIP_LANE_WIDTH_FRACTION = 0.34f
private const val SLEEP_STUDY_BAR_MAX_HOURS = 8.0

private val HOBONICHI_CORAL_LIGHT = Color(0xFFD64545)
private val HOBONICHI_CORAL_DARK = Color(0xFFFF7A6C)
private val HOBONICHI_SAGE_LIGHT = Color(0xFF88C067)
private val HOBONICHI_SAGE_DARK = Color(0xFF7BC468)
private val HOBONICHI_TAN_LIGHT = Color(0xFFC7A57A)
private val HOBONICHI_TAN_DARK = Color(0xFFD6B78E)

private data class ChroniclePlotPoint(
    val dayIndex: Int,
    val center: Offset,
)

/**
 * Pure row hit-tester mapping a vertical tap offset inside [MonthlyChronicleSpreadCanvas]
 * onto a `0..rowCount-1` day row index (or `-1` if tapped on top/bottom axis chrome).
 */
internal fun hitTestChronicleRowIndex(
    tapY: Float,
    headerPx: Float,
    rowPx: Float,
    rowCount: Int,
): Int {
    if (rowCount <= 0 || rowPx <= 0f) return -1
    val offset = tapY - headerPx
    if (offset < 0f) return -1
    val index = (offset / rowPx).toInt()
    return if (index in 0 until rowCount) index else -1
}

/**
 * Apple-calm × Hobonichi-inspired vertical `1..31` Monthly Chronicle spread rendered inside a
 * borderless tonal card (`palette.raised`).
 *
 * Uses a single hardware-accelerated Compose [Canvas] for the full month grid (zero nested
 * `31×15` layout trees), pure analytic rounded-rect bars, and crisp `tnum, lnum` typography.
 */
@Composable
fun MonthlyChronicleCard(
    report: MonthlyChronicleReport,
    activeAccentColor: Color,
    selectedDayKey: StudyDayKey?,
    onDayClick: (ChronicleDayRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val editorialCoral = if (palette.isDark) HOBONICHI_CORAL_DARK else HOBONICHI_CORAL_LIGHT

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Top Editorial Header Row (Left summary bullets + Right bold Hobonichi month numeral)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ChronicleAverageBulletRow(
                    label = report.primaryAverageLabel,
                    value = report.primaryAverageValue,
                )
                ChronicleAverageBulletRow(
                    label = report.secondaryAverageLabel,
                    value = report.secondaryAverageValue,
                )

                val loggedCaption = when (report.loggedDaysCount) {
                    0 -> "Tap any day row to log note or bedtime"
                    1 -> "1 day logged"
                    else -> "${report.loggedDaysCount} days logged"
                }
                Text(
                    text = loggedCaption,
                    style = typography.caption.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        letterSpacing = 0.1.sp,
                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                    ),
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = report.month.toString(),
                    style = typography.metric.copy(
                        fontSize = 36.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.0).sp,
                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                    ),
                    color = editorialCoral,
                    maxLines = 1,
                    softWrap = false,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = report.year.toString(),
                        style = typography.caption.copy(
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.sp,
                            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                        ),
                        color = palette.inkSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = report.monthShortLabel,
                        style = typography.caption.copy(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.8.sp,
                        ),
                        color = palette.inkSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 2. Single-Canvas 1..31 Hobonichi Spread
        MonthlyChronicleSpreadCanvas(
            report = report,
            activeAccentColor = activeAccentColor,
            editorialCoral = editorialCoral,
            selectedDayKey = selectedDayKey,
            onDayClick = onDayClick,
        )

        HairlineDivider()

        // 3. Footer Summary Ledger
        ChronicleFooterSummaryLedger(
            mode = report.mode,
            leftBuckets = report.leftBuckets,
            rightBuckets = report.rightBuckets,
        )

        Text(
            text = "Tap any row to edit note, sleep & bedtime",
            style = typography.caption.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.1.sp,
            ),
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun ChronicleAverageBulletRow(
    label: String,
    value: String,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "• $label",
            style = typography.bodyCompact.copy(
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp,
                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
            ),
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.bodyCompact.copy(
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
            ),
            color = palette.inkPrimary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ChronicleFooterSummaryLedger(
    mode: ChronicleMetricMode,
    leftBuckets: List<ChronicleSummaryBucket>,
    rightBuckets: List<ChronicleSummaryBucket>,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    val leftHeader = if (mode == ChronicleMetricMode.SLEEP) "Bedtime" else "Start rhythm"
    val rightHeader = if (mode == ChronicleMetricMode.SLEEP) "Sleep total" else "Daily output"

    val headerStyle = remember(typography.caption) {
        typography.caption.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
        )
    }
    val labelStyle = remember(typography.bodyCompact) {
        typography.bodyCompact.copy(
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            letterSpacing = 0.sp,
        )
    }
    val countStyle = remember(typography.bodyCompact) {
        typography.bodyCompact.copy(
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ChronicleBucketColumn(
            header = leftHeader,
            buckets = leftBuckets,
            headerStyle = headerStyle,
            labelStyle = labelStyle,
            countStyle = countStyle,
            modifier = Modifier.weight(1f),
        )

        VerticalHairlineDivider(
            topIndent = 2.dp,
            bottomIndent = 2.dp,
            color = palette.hairline,
        )

        ChronicleBucketColumn(
            header = rightHeader,
            buckets = rightBuckets,
            headerStyle = headerStyle,
            labelStyle = labelStyle,
            countStyle = countStyle,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ChronicleBucketColumn(
    header: String,
    buckets: List<ChronicleSummaryBucket>,
    headerStyle: TextStyle,
    labelStyle: TextStyle,
    countStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = header,
            style = headerStyle,
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        buckets.forEach { bucket ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bucket.label,
                    style = labelStyle,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${bucket.count}${bucket.unit}",
                    style = countStyle,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Single-Canvas `1..31` Hobonichi ledger drawing the left dual-axis duration bars + clock polyline,
 * center `1..31` day spine, and right journal notes + mini habit/study strip.
 */
@Composable
private fun MonthlyChronicleSpreadCanvas(
    report: MonthlyChronicleReport,
    activeAccentColor: Color,
    editorialCoral: Color,
    selectedDayKey: StudyDayKey?,
    onDayClick: (ChronicleDayRow) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val subjectPalette = StudyTrackerThemeTokens.subjectPalette
    val haptic = LocalHapticEngine.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val days = report.days
    val totalHeightDp = TOP_AXIS_HEIGHT + ROW_HEIGHT * days.size + BOTTOM_AXIS_HEIGHT
    val headerPx = with(density) { TOP_AXIS_HEIGHT.toPx() }
    val rowPx = with(density) { ROW_HEIGHT.toPx() }

    // Remembered text styles so Canvas draw passes allocate zero TextStyle instances.
    val axisLabelStyle = remember(typography.caption, palette.inkTertiary) {
        typography.caption.copy(
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = palette.inkTertiary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val subHeaderStyle = remember(typography.caption, palette.inkTertiary) {
        typography.caption.copy(
            fontSize = 8.5.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
            color = palette.inkTertiary,
        )
    }
    val barDurationStyle = remember(typography.caption, palette.inkPrimary) {
        typography.caption.copy(
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            color = palette.inkPrimary.copy(alpha = 0.90f),
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val dayNumberBaseStyle = remember(typography.caption) {
        typography.caption.copy(
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }
    val dayNumberTodayStyle = remember(dayNumberBaseStyle) {
        dayNumberBaseStyle.copy(
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
    val dayNumberFutureStyle = remember(dayNumberBaseStyle, palette.inkPrimary) {
        dayNumberBaseStyle.copy(
            color = palette.inkPrimary.copy(alpha = 0.36f),
        )
    }
    val dayNumberRegularStyle = remember(dayNumberBaseStyle, palette.inkPrimary) {
        dayNumberBaseStyle.copy(
            color = palette.inkPrimary.copy(alpha = 0.88f),
        )
    }
    val dayNumberMilestoneStyle = remember(dayNumberBaseStyle, editorialCoral) {
        dayNumberBaseStyle.copy(
            fontWeight = FontWeight.SemiBold,
            color = editorialCoral,
        )
    }
    val noteTextStyle = remember(typography.bodyCompact, palette.inkPrimary) {
        typography.bodyCompact.copy(
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = palette.inkPrimary.copy(alpha = 0.85f),
        )
    }
    val dDayNoteTextStyle = remember(noteTextStyle, editorialCoral) {
        noteTextStyle.copy(
            fontWeight = FontWeight.Medium,
            color = editorialCoral.copy(alpha = 0.90f),
        )
    }
    val overflowHabitStyle = remember(typography.caption, palette.inkSecondary) {
        typography.caption.copy(
            fontSize = 8.5.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp,
            color = palette.inkSecondary,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        )
    }

    val accessibilityDescription = remember(report) {
        val modeLabel = if (report.mode == ChronicleMetricMode.SLEEP) "sleep" else "study"
        "${report.monthShortLabel} ${report.year} $modeLabel chronicle, ${report.loggedDaysCount} days logged. " +
            "${report.primaryAverageLabel} ${report.primaryAverageValue}, " +
            "${report.secondaryAverageLabel} ${report.secondaryAverageValue}. " +
            "Tap any day row to edit note, sleep, or bedtime."
    }

    // Subtle Hobonichi Tomoe River paper gridlines derived cleanly from palette.hairline.
    val rowGridColor = remember(palette.hairline, palette.isDark) {
        val baseAlpha = (palette.hairline.alpha * 1.15f).coerceIn(0.055f, 0.12f)
        palette.hairline.copy(alpha = baseAlpha)
    }
    val axisRuleColor = remember(palette.hairline, palette.isDark) {
        val baseAlpha = (palette.hairline.alpha * 2.0f).coerceIn(0.10f, 0.22f)
        palette.hairline.copy(alpha = baseAlpha)
    }
    val microGridColor = remember(palette.hairline) {
        val baseAlpha = (palette.hairline.alpha * 0.95f).coerceIn(0.045f, 0.10f)
        palette.hairline.copy(alpha = baseAlpha)
    }

    val barFillColor = remember(report.mode, activeAccentColor, palette.isDark) {
        when (report.mode) {
            ChronicleMetricMode.SLEEP -> if (palette.isDark) {
                HOBONICHI_SAGE_DARK.copy(alpha = 0.40f)
            } else {
                HOBONICHI_SAGE_LIGHT.copy(alpha = 0.55f)
            }
            ChronicleMetricMode.STUDY -> activeAccentColor.copy(
                alpha = if (palette.isDark) 0.40f else 0.34f,
            )
        }
    }
    val sleepModeStudyBarColor = remember(palette.isDark) {
        if (palette.isDark) {
            HOBONICHI_TAN_DARK.copy(alpha = 0.55f)
        } else {
            HOBONICHI_TAN_LIGHT.copy(alpha = 0.72f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = accessibilityDescription },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp)
                .graphicsLayer {}
                .pointerInput(days, headerPx, rowPx) {
                    detectTapGestures { offset ->
                        val tappedIndex = hitTestChronicleRowIndex(
                            tapY = offset.y,
                            headerPx = headerPx,
                            rowPx = rowPx,
                            rowCount = days.size,
                        )
                        if (tappedIndex in days.indices) {
                            haptic.subtleTap()
                            onDayClick(days[tappedIndex])
                        }
                    }
                },
        ) {
            if (days.isEmpty() || size.width <= 0f) return@Canvas

            val w = size.width
            val gridTop = TOP_AXIS_HEIGHT.toPx()
            val rowH = ROW_HEIGHT.toPx()
            val gridBottom = gridTop + days.size * rowH
            val bottomAxisH = BOTTOM_AXIS_HEIGHT.toPx()

            val leftW = w * LEFT_CHART_WIDTH_FRACTION
            val spineX = leftW + LEFT_TO_SPINE_GAP.toPx()
            val spineW = SPINE_WIDTH.toPx()
            val rightX = spineX + spineW + SPINE_TO_RIGHT_GAP.toPx()
            val rightW = (w - rightX).coerceAtLeast(1f)
            val notesW = rightW * NOTES_LANE_WIDTH_FRACTION
            val stripW = rightW * STRIP_LANE_WIDTH_FRACTION
            val stripX = (w - stripW).coerceAtLeast(rightX + notesW + 2.dp.toPx())

            val hairlineStrokePx = 0.6.dp.toPx()
            val axisRuleStrokePx = 0.9.dp.toPx()
            val barInsetY = 3.dp.toPx()
            val barH = (rowH - barInsetY * 2f).coerceAtLeast(4f)
            val barRadiusPx = 4.dp.toPx()
            val barLabelX = 4.dp.toPx()
            val dotRadiusPx = 2.7.dp.toPx()
            val dotStroke = Stroke(width = 1.4.dp.toPx())
            val lineStrokePx = 1.35.dp.toPx()
            val milestoneStroke = Stroke(width = 1.2.dp.toPx())

            val weekendWashColor = palette.inkSecondary.copy(alpha = 0.11f)
            val selectedRowWash = palette.accentContainer.copy(alpha = (palette.accentContainer.alpha * 0.45f).coerceAtMost(0.14f))
            val consecutiveLineColor = palette.inkPrimary.copy(alpha = 0.80f)
            val gapLineColor = palette.inkPrimary.copy(alpha = 0.38f)

            // -----------------------------------------------------------------
            // LAYER 1: Paper Gridlines, Weekend/Selected Washes & Axis Borders
            // -----------------------------------------------------------------
            // Vertical clock-axis gridlines in left chart
            for (tickHour in report.clockAxisTicks) {
                val frac = MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(
                    minuteOfDay = tickHour * 60,
                    axisStartHour = report.clockAxisStartHour,
                    axisSpanHours = report.clockAxisSpanHours,
                )
                val x = (frac * leftW).coerceIn(0f, leftW)
                drawLine(
                    color = rowGridColor,
                    start = Offset(x, gridTop),
                    end = Offset(x, gridBottom),
                    strokeWidth = hairlineStrokePx,
                )
            }

            // Center spine vertical boundaries
            drawLine(
                color = axisRuleColor,
                start = Offset(spineX, gridTop),
                end = Offset(spineX, gridBottom),
                strokeWidth = hairlineStrokePx,
            )
            drawLine(
                color = axisRuleColor,
                start = Offset(spineX + spineW, gridTop),
                end = Offset(spineX + spineW, gridBottom),
                strokeWidth = hairlineStrokePx,
            )

            // Far-right Hobonichi micro-gridlines (boundary + 3 interior vertical guides)
            drawLine(
                color = microGridColor,
                start = Offset(stripX, gridTop),
                end = Offset(stripX, gridBottom),
                strokeWidth = hairlineStrokePx,
            )
            for (guideIdx in 1..3) {
                val gx = stripX + stripW * (guideIdx / 4f)
                drawLine(
                    color = microGridColor,
                    start = Offset(gx, gridTop),
                    end = Offset(gx, gridBottom),
                    strokeWidth = hairlineStrokePx,
                )
            }

            // Row washes (weekend spine & selected row) + horizontal row hairlines
            for (idx in days.indices) {
                val row = days[idx]
                val rowTop = gridTop + idx * rowH

                if (selectedDayKey != null && row.dayKey == selectedDayKey) {
                    drawRect(
                        color = selectedRowWash,
                        topLeft = Offset(0f, rowTop),
                        size = Size(w, rowH),
                    )
                    drawRect(
                        color = palette.accentContainer,
                        topLeft = Offset(spineX, rowTop),
                        size = Size(spineW, rowH),
                    )
                } else if (row.isWeekend) {
                    drawRect(
                        color = weekendWashColor,
                        topLeft = Offset(spineX, rowTop),
                        size = Size(spineW, rowH),
                    )
                }

                if (idx > 0) {
                    drawLine(
                        color = rowGridColor,
                        start = Offset(0f, rowTop),
                        end = Offset(w, rowTop),
                        strokeWidth = hairlineStrokePx,
                    )
                }
            }

            // Crisp top & bottom axis baseline hairlines
            drawLine(
                color = axisRuleColor,
                start = Offset(0f, gridTop),
                end = Offset(w, gridTop),
                strokeWidth = axisRuleStrokePx,
            )
            drawLine(
                color = axisRuleColor,
                start = Offset(0f, gridBottom),
                end = Offset(w, gridBottom),
                strokeWidth = axisRuleStrokePx,
            )

            // -----------------------------------------------------------------
            // LAYER 2: Top Clock Axis Labels & Right Sub-Headers
            // -----------------------------------------------------------------
            val tickCount = report.clockAxisTicks.size
            report.clockAxisTicks.forEachIndexed { tickIndex, tickHour ->
                val frac = MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(
                    minuteOfDay = tickHour * 60,
                    axisStartHour = report.clockAxisStartHour,
                    axisSpanHours = report.clockAxisSpanHours,
                )
                val layout = textMeasurer.measure(
                    text = tickHour.toString(),
                    style = axisLabelStyle,
                    maxLines = 1,
                )
                val rawX = when (tickIndex) {
                    0 -> 0f
                    tickCount - 1 -> (leftW - layout.size.width).coerceAtLeast(0f)
                    else -> (frac * leftW - layout.size.width * 0.5f)
                        .coerceIn(0f, (leftW - layout.size.width).coerceAtLeast(0f))
                }
                val labelY = ((gridTop - layout.size.height) * 0.5f).coerceAtLeast(0f)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(rawX, labelY),
                )
            }

            // Right zone top sub-headers: NOTES and HABITS / STUDY
            val notesHeaderLayout = textMeasurer.measure(
                text = "NOTES",
                style = subHeaderStyle,
                maxLines = 1,
            )
            drawText(
                textLayoutResult = notesHeaderLayout,
                topLeft = Offset(
                    x = rightX,
                    y = ((gridTop - notesHeaderLayout.size.height) * 0.5f).coerceAtLeast(0f),
                ),
            )

            val stripHeaderText = if (report.mode == ChronicleMetricMode.STUDY) "HABITS" else "STUDY"
            val stripHeaderLayout = textMeasurer.measure(
                text = stripHeaderText,
                style = subHeaderStyle,
                maxLines = 1,
            )
            drawText(
                textLayoutResult = stripHeaderLayout,
                topLeft = Offset(
                    x = (w - stripHeaderLayout.size.width).coerceAtLeast(stripX),
                    y = ((gridTop - stripHeaderLayout.size.height) * 0.5f).coerceAtLeast(0f),
                ),
            )

            // -----------------------------------------------------------------
            // LAYER 3: Horizontal Duration Bars & Inline Compact Labels
            // -----------------------------------------------------------------
            val maxBarHoursFloat = report.maxBarHours.coerceAtLeast(1).toFloat()
            val plottedPoints = ArrayList<ChroniclePlotPoint>(days.size)

            for (idx in days.indices) {
                val row = days[idx]
                val rowTop = gridTop + idx * rowH
                val rowCenterY = rowTop + rowH * 0.5f

                // Resolve bar hours & compact label for current mode
                val barHours: Float
                val durationLabel: String?
                when (report.mode) {
                    ChronicleMetricMode.SLEEP -> {
                        val tenths = row.sleepHoursTenths
                        if (tenths != null && tenths > 0) {
                            barHours = tenths / 10f
                            durationLabel = MonthlyChronicleCalculator.formatSleepTenthsCompact(tenths)
                        } else {
                            barHours = 0f
                            durationLabel = null
                        }
                    }

                    ChronicleMetricMode.STUDY -> {
                        if (row.studyDurationMs > 0L) {
                            barHours = row.studyDurationMs.toFloat() / 3_600_000f
                            durationLabel = MonthlyChronicleCalculator.formatCompactBarDuration(row.studyDurationMs)
                        } else {
                            barHours = 0f
                            durationLabel = null
                        }
                    }
                }

                if (barHours > 0f) {
                    val barFrac = (barHours / maxBarHoursFloat).coerceIn(0f, 1f)
                    val barW = (barFrac * leftW).coerceAtLeast(3.dp.toPx()).coerceAtMost(leftW)
                    val barTop = rowTop + barInsetY
                    val cornerPx = minOf(barRadiusPx, barH * 0.5f, barW * 0.5f)
                    // Flush left edge at x = 0 with smoothly rounded right tip (zero alpha seam).
                    clipRect(
                        left = 0f,
                        top = barTop,
                        right = barW,
                        bottom = barTop + barH,
                    ) {
                        drawRoundRect(
                            color = barFillColor,
                            topLeft = Offset(-cornerPx, barTop),
                            size = Size(barW + cornerPx, barH),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                        )
                    }
                }

                if (durationLabel != null) {
                    val labelLayout = textMeasurer.measure(
                        text = durationLabel,
                        style = barDurationStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        constraints = Constraints(maxWidth = (leftW - barLabelX).roundToInt().coerceAtLeast(1)),
                    )
                    drawText(
                        textLayoutResult = labelLayout,
                        topLeft = Offset(
                            x = barLabelX,
                            y = rowCenterY - labelLayout.size.height * 0.5f,
                        ),
                    )
                }

                // Collect clock polyline point for Layer 4
                val clockMinute = when (report.mode) {
                    ChronicleMetricMode.SLEEP -> row.bedtimeMinutes
                    ChronicleMetricMode.STUDY -> row.studyStartMinuteOfDay
                }
                if (clockMinute != null) {
                    val frac = MonthlyChronicleCalculator.mapClockMinuteToAxisFraction(
                        minuteOfDay = clockMinute,
                        axisStartHour = report.clockAxisStartHour,
                        axisSpanHours = report.clockAxisSpanHours,
                    )
                    val px = (frac * leftW).coerceIn(
                        dotRadiusPx,
                        (leftW - dotRadiusPx).coerceAtLeast(dotRadiusPx),
                    )
                    plottedPoints.add(ChroniclePlotPoint(dayIndex = idx, center = Offset(px, rowCenterY)))
                }
            }

            // -----------------------------------------------------------------
            // LAYER 4: Connected Clock Polyline (Lines FIRST, Hollow Dots ON TOP)
            // -----------------------------------------------------------------
            for (i in 1 until plottedPoints.size) {
                val prev = plottedPoints[i - 1]
                val curr = plottedPoints[i]
                val isConsecutive = (curr.dayIndex - prev.dayIndex) == 1
                drawLine(
                    color = if (isConsecutive) consecutiveLineColor else gapLineColor,
                    start = prev.center,
                    end = curr.center,
                    strokeWidth = lineStrokePx,
                    cap = StrokeCap.Round,
                )
            }
            for (pt in plottedPoints) {
                drawCircle(
                    color = palette.raised,
                    radius = dotRadiusPx,
                    center = pt.center,
                )
                drawCircle(
                    color = palette.inkPrimary,
                    radius = dotRadiusPx,
                    center = pt.center,
                    style = dotStroke,
                )
            }

            // -----------------------------------------------------------------
            // LAYER 5: Center 1..31 Day Spine & Right Notes + Hobonichi Strip
            // -----------------------------------------------------------------
            val spineCenterX = spineX + spineW * 0.5f
            val todayBadgeRadius = minOf(9.dp.toPx(), rowH * 0.42f, spineW * 0.42f)
            val restDotRadius = 1.8.dp.toPx()
            val milestoneInset = 2.dp.toPx()
            val milestoneCorner = 5.dp.toPx()
            val notesMaxPx = notesW.roundToInt().coerceAtLeast(1)

            val habitBlockW = 5.5.dp.toPx()
            val habitBlockH = 11.dp.toPx()
            val habitBlockGap = 2.dp.toPx()
            val habitBlockCorner = 1.8.dp.toPx()
            val sleepStudyInsetY = 5.dp.toPx()
            val sleepStudyBarH = (rowH - sleepStudyInsetY * 2f).coerceAtLeast(4f)
            val sleepStudyCorner = 2.5.dp.toPx()

            for (idx in days.indices) {
                val row = days[idx]
                val rowTop = gridTop + idx * rowH
                val rowCenterY = rowTop + rowH * 0.5f

                // D-Day milestone outline
                if (row.isDDayMilestone) {
                    drawRoundRect(
                        color = editorialCoral,
                        topLeft = Offset(spineX + milestoneInset, rowTop + milestoneInset),
                        size = Size(
                            width = (spineW - milestoneInset * 2f).coerceAtLeast(2f),
                            height = (rowH - milestoneInset * 2f).coerceAtLeast(2f),
                        ),
                        cornerRadius = CornerRadius(milestoneCorner, milestoneCorner),
                        style = milestoneStroke,
                    )
                }

                // Today coral circle badge
                if (row.isToday) {
                    drawCircle(
                        color = editorialCoral,
                        radius = todayBadgeRadius,
                        center = Offset(spineCenterX, rowCenterY),
                    )
                } else if (row.isRestDay) {
                    // Subtle teal rest-day indicator tucked in upper-right corner of spine cell
                    drawCircle(
                        color = palette.positive,
                        radius = restDotRadius,
                        center = Offset(
                            x = spineX + spineW - 3.5.dp.toPx(),
                            y = rowTop + 4.dp.toPx(),
                        ),
                    )
                }

                // Centered 1..31 day numeral
                val numStyle = when {
                    row.isToday -> dayNumberTodayStyle
                    row.isDDayMilestone -> dayNumberMilestoneStyle
                    row.isFuture -> dayNumberFutureStyle
                    else -> dayNumberRegularStyle
                }
                val dayLayout = textMeasurer.measure(
                    text = row.dayOfMonth.toString(),
                    style = numStyle,
                    maxLines = 1,
                )
                drawText(
                    textLayoutResult = dayLayout,
                    topLeft = Offset(
                        x = spineCenterX - dayLayout.size.width * 0.5f,
                        y = rowCenterY - dayLayout.size.height * 0.5f,
                    ),
                )

                // Right Notes lane (1-line ellipsized note, or D-Day title fallback)
                val displayNote = row.note ?: row.dDayTitle
                if (displayNote != null) {
                    val styleForNote = if (row.note != null) noteTextStyle else dDayNoteTextStyle
                    val noteLayout = textMeasurer.measure(
                        text = displayNote,
                        style = styleForNote,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = notesMaxPx),
                    )
                    drawText(
                        textLayoutResult = noteLayout,
                        topLeft = Offset(
                            x = rightX,
                            y = rowCenterY - noteLayout.size.height * 0.5f,
                        ),
                    )
                }

                // Far-right Hobonichi Block Strip
                when (report.mode) {
                    ChronicleMetricMode.STUDY -> {
                        val slots = row.habitCompletedColorSlots
                        if (slots.isNotEmpty()) {
                            val hasOverflow = row.completedHabitsCount > 4
                            val drawCount = if (hasOverflow) minOf(3, slots.size) else minOf(4, slots.size)
                            val blockTop = rowCenterY - habitBlockH * 0.5f
                            var cursorX = stripX + 2.dp.toPx()

                            for (sIdx in 0 until drawCount) {
                                val slotIdx = Math.floorMod(slots[sIdx], subjectPalette.size)
                                val blockColor = subjectPalette[slotIdx].accent
                                if (cursorX + habitBlockW <= w + 0.5f) {
                                    drawRoundRect(
                                        color = blockColor,
                                        topLeft = Offset(cursorX, blockTop),
                                        size = Size(habitBlockW, habitBlockH),
                                        cornerRadius = CornerRadius(habitBlockCorner, habitBlockCorner),
                                    )
                                }
                                cursorX += habitBlockW + habitBlockGap
                            }

                            if (hasOverflow) {
                                val overflowText = "+${row.completedHabitsCount - drawCount}"
                                val overflowLayout = textMeasurer.measure(
                                    text = overflowText,
                                    style = overflowHabitStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    constraints = Constraints(
                                        maxWidth = (w - cursorX).roundToInt().coerceAtLeast(1),
                                    ),
                                )
                                drawText(
                                    textLayoutResult = overflowLayout,
                                    topLeft = Offset(
                                        x = cursorX,
                                        y = rowCenterY - overflowLayout.size.height * 0.5f,
                                    ),
                                )
                            }
                        }
                    }

                    ChronicleMetricMode.SLEEP -> {
                        if (row.studyDurationMs > 0L) {
                            val studyRatio = (row.studyDurationMs.toDouble() / (SLEEP_STUDY_BAR_MAX_HOURS * 3_600_000.0))
                                .coerceIn(0.0, 1.0)
                                .toFloat()
                            val studyBarW = (studyRatio * stripW)
                                .coerceAtLeast(3.dp.toPx())
                                .coerceAtMost(stripW)
                            val cornerPx = minOf(sleepStudyCorner, sleepStudyBarH * 0.5f, studyBarW * 0.5f)
                            drawRoundRect(
                                color = sleepModeStudyBarColor,
                                topLeft = Offset(stripX, rowTop + sleepStudyInsetY),
                                size = Size(studyBarW, sleepStudyBarH),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                            )
                        }
                    }
                }
            }

            // -----------------------------------------------------------------
            // LAYER 6: Bottom Hours Axis (0 .. maxBarHours step 2)
            // -----------------------------------------------------------------
            val lastEvenHour = (report.maxBarHours / 2) * 2
            var hourTick = 0
            while (hourTick <= report.maxBarHours) {
                val frac = hourTick.toFloat() / maxBarHoursFloat
                val labelText = if (hourTick == lastEvenHour && hourTick > 0) "${hourTick}h" else hourTick.toString()
                val layout = textMeasurer.measure(
                    text = labelText,
                    style = axisLabelStyle,
                    maxLines = 1,
                )
                val x = when (hourTick) {
                    0 -> 0f
                    else -> (frac * leftW - layout.size.width * 0.5f)
                        .coerceIn(0f, (leftW - layout.size.width).coerceAtLeast(0f))
                }
                val y = gridBottom + ((bottomAxisH - layout.size.height) * 0.5f).coerceAtLeast(1.dp.toPx())
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(x, y),
                )
                hourTick += 2
            }
        }
    }
}
