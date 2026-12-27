package com.nibanus.studytracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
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
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.nibanus.studytracker.MainActivity
import com.nibanus.studytracker.R

/**
 * 4x1 YPT-style 3-Column Study Totals Pill home screen widget.
 *
 * Displays `Today | This Week | This Month` (localized, including Vietnamese `Hôm nay | Tuần này | Tháng này`)
 * with bold `HH:MM:SS` durations separated by crisp 1dp vertical hairlines inside a frosted
 * translucent 24dp rounded card matching [MonthlyCalendarWidget].
 */
class StudyTotalsPillWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetSnapshotLoader.loadStudyTotalsPillState(context)
        val todayLabel = context.getString(R.string.widget_totals_today)
        val weekLabel = context.getString(R.string.widget_totals_week)
        val monthLabel = context.getString(R.string.widget_totals_month)

        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                StudyTotalsPillContent(
                    state = state,
                    todayLabel = todayLabel,
                    weekLabel = weekLabel,
                    monthLabel = monthLabel,
                )
            }
        }
    }
}

@Composable
private fun StudyTotalsPillContent(
    state: StudyTotalsPillWidgetState,
    todayLabel: String,
    weekLabel: String,
    monthLabel: String,
) {
    // 5 direct children (<= 10): Col1 | Divider | Col2 | Divider | Col3
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(WidgetThemeTokens.frostedSurface)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TotalsColumn(
            label = todayLabel,
            value = state.formattedToday,
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight(),
        )

        Box(
            modifier = GlanceModifier
                .width(1.dp)
                .height(28.dp)
                .background(WidgetThemeTokens.frostedDivider),
        ) {}

        TotalsColumn(
            label = weekLabel,
            value = state.formattedWeek,
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight(),
        )

        Box(
            modifier = GlanceModifier
                .width(1.dp)
                .height(28.dp)
                .background(WidgetThemeTokens.frostedDivider),
        ) {}

        TotalsColumn(
            label = monthLabel,
            value = state.formattedMonth,
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun TotalsColumn(
    label: String,
    value: String,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = value,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
