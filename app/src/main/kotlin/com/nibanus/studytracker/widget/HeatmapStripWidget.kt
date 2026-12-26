package com.nibanus.studytracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.nibanus.studytracker.MainActivity

/**
 * 4x2 (resizable down to 4x1 compact 7-day strip) Consistency Heatmap Strip home screen widget.
 *
 * Displays Weekly Consistency % (`"5/6 · 83%"`), Forgiving Streak (`"12d"`), Today's study total
 * (`"1h 45m"`), and either a 4-week (4 rows × 7 columns) consistency matrix or a compact 7-day
 * strip when resized down to 4x1.
 *
 * Strictly obeys Glance RemoteViews child limits (`<= 7` children per Row, `<= 4` rows per Column)
 * and updates purely on discrete state changes (zero 1Hz polling).
 */
class HeatmapStripWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            COMPACT_STRIP_SIZE,
            FULL_GRID_SIZE,
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetSnapshotLoader.loadHeatmapStripState(context)
        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                val currentSize = LocalSize.current
                val isCompactStrip = currentSize.height < COMPACT_HEIGHT_THRESHOLD
                HeatmapStripWidgetContent(
                    state = state,
                    isCompactStrip = isCompactStrip,
                )
            }
        }
    }

    companion object {
        private val COMPACT_STRIP_SIZE = DpSize(180.dp, 48.dp)
        private val FULL_GRID_SIZE = DpSize(180.dp, 100.dp)
        private val COMPACT_HEIGHT_THRESHOLD = 96.dp
    }
}

@Composable
private fun HeatmapStripWidgetContent(
    state: HeatmapStripWidgetState,
    isCompactStrip: Boolean,
) {
    val verticalPadding = if (isCompactStrip) 8.dp else 12.dp
    val corner = if (isCompactStrip) 20.dp else 24.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(corner)
            .background(WidgetThemeTokens.surfaceContainer)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 14.dp, vertical = verticalPadding),
    ) {
        HeatmapHeaderRow(
            state = state,
            isCompact = isCompactStrip,
        )

        Spacer(modifier = GlanceModifier.height(if (isCompactStrip) 6.dp else 8.dp))

        if (isCompactStrip) {
            HeatmapWeekRow(
                cells = state.recentSevenDays,
                cellCornerDp = 6,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
            )
        } else {
            // 4 rows × 7 columns: strictly 4 direct children in Column, 7 direct children per Row.
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
            ) {
                state.weeks.forEach { weekCells ->
                    HeatmapWeekRow(
                        cells = weekCells,
                        cellCornerDp = 5,
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeatmapHeaderRow(
    state: HeatmapStripWidgetState,
    isCompact: Boolean,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Weekly Consistency % headline (e.g., "5/6 · 83%")
        Text(
            text = state.weeklyConsistencyLabel,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkPrimary,
                fontSize = if (isCompact) 13.sp else 14.sp,
                fontWeight = FontWeight.Bold,
            ),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Forgiving Streak badge (e.g., "12d")
        val streakBg = if (state.forgivingStreakDays > 0) {
            WidgetThemeTokens.stateActiveContainer
        } else {
            WidgetThemeTokens.badgeSurface
        }
        val streakFg = if (state.forgivingStreakDays > 0) {
            WidgetThemeTokens.stateActive
        } else {
            WidgetThemeTokens.inkSecondary
        }
        Box(
            modifier = GlanceModifier
                .cornerRadius(10.dp)
                .background(streakBg)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.forgivingStreakLabel,
                maxLines = 1,
                style = TextStyle(
                    color = streakFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Today's study total (e.g., "1h 45m")
        Text(
            text = state.formattedTodayTotal,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkSecondary,
                fontSize = if (isCompact) 12.sp else 13.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

@Composable
private fun HeatmapWeekRow(
    cells: List<WidgetHeatmapCell>,
    cellCornerDp: Int,
    modifier: GlanceModifier = GlanceModifier,
) {
    // Strictly <= 7 direct Box children (zero Spacer siblings) to obey Glance RemoteViews limits.
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEach { cell ->
            HeatmapCellTile(
                cell = cell,
                cornerDp = cellCornerDp,
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .padding(2.dp),
            )
        }
    }
}

@Composable
private fun HeatmapCellTile(
    cell: WidgetHeatmapCell,
    cornerDp: Int,
    modifier: GlanceModifier = GlanceModifier,
) {
    val cellBg = when {
        cell.intensityLevel <= 0 && cell.isRestDay -> WidgetThemeTokens.heatmapRestSurface
        else -> WidgetThemeTokens.heatmapLevelColor(cell.intensityLevel)
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(cornerDp.dp)
                .background(cellBg),
            contentAlignment = Alignment.Center,
        ) {
            when {
                cell.isToday -> {
                    val todayDotColor = if (cell.intensityLevel >= 3) {
                        WidgetThemeTokens.onSolidAccent
                    } else {
                        WidgetThemeTokens.heatmapTodayIndicator
                    }
                    Box(
                        modifier = GlanceModifier
                            .size(4.dp)
                            .cornerRadius(2.dp)
                            .background(todayDotColor),
                    ) {}
                }
                cell.isRestDay -> {
                    val restDotColor = if (cell.intensityLevel >= 3) {
                        WidgetThemeTokens.onSolidAccent
                    } else {
                        WidgetThemeTokens.heatmapRestIndicator
                    }
                    Box(
                        modifier = GlanceModifier
                            .size(4.dp)
                            .cornerRadius(2.dp)
                            .background(restDotColor),
                    ) {}
                }
            }
        }
    }
}
