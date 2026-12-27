package com.nibanus.studytracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.nibanus.studytracker.MainActivity
import com.nibanus.studytracker.core.model.analytics.CalendarDayCell

/**
 * Per-instance Glance DataStore preference keys remembering which `(year, month)` a placed
 * [MonthlyCalendarWidget] is currently browsing.
 */
internal object MonthlyCalendarWidgetPrefs {
    val YEAR_KEY: Preferences.Key<Int> = intPreferencesKey("cal_year")
    val MONTH_KEY: Preferences.Key<Int> = intPreferencesKey("cal_month")
}

/**
 * 4x4 (resizable down to 4x3) YPT-style Monthly Study Calendar home screen widget.
 *
 * Renders a frosted translucent rounded card (`#E8FFFFFF` light / `#E613161D` dark) with:
 * - Interactive `< YYYY.MM > ↻` header navigating months cleanly per widget instance
 * - Localized Monday-first weekday headers (`Mon..Sun` / `T2..CN`)
 * - 5-or-6 week rows × 7 day cells with subtle hairlines, coral-red `#EF5350` Today pill,
 *   warm progressive peach/coral heat shading (`level 1..4`), and bold `HH:MM` durations
 *
 * Strictly obeys Glance RemoteViews child limits (`<= 7` children per Row, `<= 6` rows per Column).
 */
class MonthlyCalendarWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<Preferences> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = runCatching {
            getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        }.getOrNull()
        val savedYear = prefs?.get(MonthlyCalendarWidgetPrefs.YEAR_KEY)
        val savedMonth = prefs?.get(MonthlyCalendarWidgetPrefs.MONTH_KEY)

        val state = WidgetSnapshotLoader.loadMonthlyCalendarState(
            context = context,
            requestedYear = savedYear,
            requestedMonth = savedMonth,
        )

        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                MonthlyCalendarWidgetContent(state = state)
            }
        }
    }
}

@Composable
private fun MonthlyCalendarWidgetContent(state: MonthlyCalendarWidgetState) {
    // Outer Column: 6 direct children (<= 10)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(WidgetThemeTokens.frostedSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        CalendarHeaderBar(headerLabel = state.headerLabel)

        Spacer(modifier = GlanceModifier.height(6.dp))

        CalendarWeekdayHeaderRow(weekdayLabels = state.weekdayLabels)

        Spacer(modifier = GlanceModifier.height(4.dp))

        // Crisp hairline separating weekday header from day grid
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(WidgetThemeTokens.frostedDivider),
        ) {}

        // 5-or-6 week rows × 7 day cells (strictly <= 6 direct children in Column, 7 per Row)
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            val weeks = state.grid.weeks
            weeks.forEachIndexed { weekIndex, weekCells ->
                CalendarWeekRow(
                    cells = weekCells,
                    showBottomDivider = weekIndex < weeks.lastIndex,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CalendarHeaderBar(headerLabel: String) {
    // 7 direct children (<= 10): symmetrical spacer | weight | < | YYYY.MM | > | weight | ↻
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(modifier = GlanceModifier.width(28.dp))

        Spacer(modifier = GlanceModifier.defaultWeight())

        Box(
            modifier = GlanceModifier
                .size(26.dp)
                .cornerRadius(13.dp)
                .background(WidgetThemeTokens.frostedControlSurface)
                .clickable(
                    actionRunCallback<ChangeCalendarMonthActionCallback>(
                        actionParametersOf(WidgetActionKeys.CALENDAR_MONTH_DELTA to -1),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(WidgetIconBitmaps.chevronLeft),
                contentDescription = "Previous month",
                colorFilter = ColorFilter.tint(WidgetThemeTokens.inkPrimary),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(14.dp),
            )
        }

        Text(
            text = headerLabel,
            maxLines = 1,
            modifier = GlanceModifier
                .padding(horizontal = 12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            style = TextStyle(
                color = WidgetThemeTokens.inkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
        )

        Box(
            modifier = GlanceModifier
                .size(26.dp)
                .cornerRadius(13.dp)
                .background(WidgetThemeTokens.frostedControlSurface)
                .clickable(
                    actionRunCallback<ChangeCalendarMonthActionCallback>(
                        actionParametersOf(WidgetActionKeys.CALENDAR_MONTH_DELTA to 1),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(WidgetIconBitmaps.chevronRight),
                contentDescription = "Next month",
                colorFilter = ColorFilter.tint(WidgetThemeTokens.inkPrimary),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(14.dp),
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        Box(
            modifier = GlanceModifier
                .size(28.dp)
                .cornerRadius(14.dp)
                .background(WidgetThemeTokens.frostedControlSurface)
                .clickable(actionRunCallback<RefreshCalendarWidgetActionCallback>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(WidgetIconBitmaps.refresh),
                contentDescription = "Reset to current month and refresh",
                colorFilter = ColorFilter.tint(WidgetThemeTokens.inkSecondary),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun CalendarWeekdayHeaderRow(weekdayLabels: List<String>) {
    // Strictly 7 direct Box children (<= 10)
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        weekdayLabels.take(7).forEach { label ->
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    style = TextStyle(
                        color = WidgetThemeTokens.calendarWeekdayHeaderInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
    }
}

@Composable
private fun CalendarWeekRow(
    cells: List<CalendarDayCell>,
    showBottomDivider: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    // 1 or 2 direct children in Column; 7 direct children in inner Row (<= 10 everywhere)
    Column(modifier = modifier) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxWidth(),
        ) {
            cells.take(7).forEachIndexed { colIndex, cell ->
                CalendarDayCellSlot(
                    cell = cell,
                    showLeftDivider = colIndex > 0,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight(),
                )
            }
        }
        if (showBottomDivider) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(WidgetThemeTokens.frostedDivider),
            ) {}
        }
    }
}

@Composable
private fun CalendarDayCellSlot(
    cell: CalendarDayCell,
    showLeftDivider: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val heatBg = WidgetThemeTokens.calendarHeatLevelColor(cell.intensityLevel)
    val dayNumberColor = when {
        cell.isToday -> WidgetThemeTokens.calendarTodayText
        cell.isInDisplayedMonth -> WidgetThemeTokens.inkPrimary
        else -> WidgetThemeTokens.calendarOutsideMonthInk
    }
    val durationColor = if (cell.isInDisplayedMonth) {
        WidgetThemeTokens.inkPrimary
    } else {
        WidgetThemeTokens.calendarOutsideMonthInk
    }

    Row(modifier = modifier) {
        if (showLeftDivider) {
            Box(
                modifier = GlanceModifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(WidgetThemeTokens.frostedDivider),
            ) {}
        }

        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .background(heatBg)
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            // Top-left day number (coral-red #EF5350 circular pill when Today)
            if (cell.isToday) {
                Box(
                    modifier = GlanceModifier
                        .size(18.dp)
                        .cornerRadius(9.dp)
                        .background(WidgetThemeTokens.calendarTodayPill),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cell.dayOfMonth.toString(),
                        maxLines = 1,
                        style = TextStyle(
                            color = dayNumberColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            } else {
                Box(
                    modifier = GlanceModifier
                        .height(18.dp)
                        .padding(start = 2.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = cell.dayOfMonth.toString(),
                        maxLines = 1,
                        style = TextStyle(
                            color = dayNumberColor,
                            fontSize = 10.sp,
                            fontWeight = if (cell.isInDisplayedMonth) FontWeight.Medium else FontWeight.Normal,
                        ),
                    )
                }
            }

            // Centered bold HH:MM duration on studied days
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val formatted = cell.formattedHhMm
                if (formatted != null) {
                    Text(
                        text = formatted,
                        maxLines = 1,
                        style = TextStyle(
                            color = durationColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}
