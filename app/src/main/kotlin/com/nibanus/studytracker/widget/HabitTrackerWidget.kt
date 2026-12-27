package com.nibanus.studytracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.nibanus.studytracker.MainActivity
import com.nibanus.studytracker.R

/**
 * 4x2 Interactive Habit Check-Off home screen widget.
 *
 * Renders a frosted translucent rounded card (`24.dp` corners) with localized header (`"Habits"` /
 * `"Thói quen"` + `"3 / 4"` done today) and up to 4 active habits featuring OKLCH color dot,
 * title, weekly ratio (`"4/5"`), and 1-tap direct check-off/increment via
 * [ToggleHabitWidgetActionCallback] with zero Activity flash.
 */
class HabitTrackerWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetSnapshotLoader.loadHabitTrackerState(context)
        val headerTitle = context.getString(R.string.widget_habits_title)
        val emptyLabel = context.getString(R.string.widget_habits_empty)

        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                HabitTrackerWidgetContent(
                    state = state,
                    headerTitle = headerTitle,
                    emptyLabel = emptyLabel,
                )
            }
        }
    }
}

@Composable
private fun HabitTrackerWidgetContent(
    state: HabitTrackerWidgetState,
    headerTitle: String,
    emptyLabel: String,
) {
    // 3 direct children (<= 10)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(WidgetThemeTokens.frostedSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        HabitWidgetHeaderRow(
            title = headerTitle,
            progressLabel = state.headerProgressLabel,
            allCompleted = !state.isEmpty && state.completedTodayCount >= state.totalActiveHabits,
        )

        Spacer(modifier = GlanceModifier.height(6.dp))

        if (state.isEmpty) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth()
                    .cornerRadius(14.dp)
                    .background(WidgetThemeTokens.habitRowSurface)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emptyLabel,
                    maxLines = 1,
                    style = TextStyle(
                        color = WidgetThemeTokens.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        } else {
            // Up to 4 habit rows (strictly <= 4 direct children in Column)
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
            ) {
                state.items.take(WidgetSnapshotBuilder.MAX_WIDGET_HABITS).forEach { item ->
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HabitRowTile(item = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitWidgetHeaderRow(
    title: String,
    progressLabel: String,
    allCompleted: Boolean,
) {
    val badgeBg = if (allCompleted) {
        WidgetThemeTokens.stateActiveContainer
    } else {
        WidgetThemeTokens.frostedControlSurface
    }
    val badgeFg = if (allCompleted) {
        WidgetThemeTokens.stateActive
    } else {
        WidgetThemeTokens.inkSecondary
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            ),
        )

        Spacer(modifier = GlanceModifier.defaultWeight())

        Box(
            modifier = GlanceModifier
                .cornerRadius(10.dp)
                .background(badgeBg)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = progressLabel,
                maxLines = 1,
                style = TextStyle(
                    color = badgeFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }
}

@Composable
private fun HabitRowTile(item: WidgetHabitItem) {
    val habitColor = WidgetThemeTokens.adaptiveSubjectColor(
        lightArgb = item.lightColorArgb,
        darkArgb = item.darkColorArgb,
    )
    val rowBg = if (item.isCompletedToday) {
        WidgetThemeTokens.habitRowCompletedSurface
    } else {
        WidgetThemeTokens.habitRowSurface
    }

    // 7 direct children (<= 10)
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(12.dp)
            .background(rowBg)
            .clickable(
                actionRunCallback<ToggleHabitWidgetActionCallback>(
                    actionParametersOf(WidgetActionKeys.HABIT_ID to item.habitId),
                ),
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Adaptive OKLCH color dot
        Box(
            modifier = GlanceModifier
                .size(8.dp)
                .cornerRadius(4.dp)
                .background(habitColor),
        ) {}

        Spacer(modifier = GlanceModifier.width(8.dp))

        // Habit title
        Text(
            text = item.title,
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = WidgetThemeTokens.inkPrimary,
                fontSize = 12.sp,
                fontWeight = if (item.isCompletedToday) FontWeight.Bold else FontWeight.Medium,
            ),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Weekly ratio (e.g. "4/5")
        Text(
            text = item.weeklyRatioLabel,
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
        )

        Spacer(modifier = GlanceModifier.width(8.dp))

        // 1-tap check-off indicator (boolean circle or multi-count progress pill)
        val countLabel = item.todayCountLabel
        if (countLabel != null) {
            val pillBg = if (item.isCompletedToday) {
                habitColor
            } else {
                WidgetThemeTokens.habitUncheckedSurface
            }
            val pillFg = if (item.isCompletedToday) {
                WidgetThemeTokens.onSolidAccent
            } else {
                WidgetThemeTokens.inkPrimary
            }
            Box(
                modifier = GlanceModifier
                    .cornerRadius(10.dp)
                    .background(pillBg)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = countLabel,
                    maxLines = 1,
                    style = TextStyle(
                        color = pillFg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        } else {
            val circleBg = if (item.isCompletedToday) {
                habitColor
            } else {
                WidgetThemeTokens.habitUncheckedSurface
            }
            Box(
                modifier = GlanceModifier
                    .size(22.dp)
                    .cornerRadius(11.dp)
                    .background(circleBg),
                contentAlignment = Alignment.Center,
            ) {
                if (item.isCompletedToday) {
                    Image(
                        provider = ImageProvider(WidgetIconBitmaps.check),
                        contentDescription = "Completed ${item.title}",
                        colorFilter = ColorFilter.tint(WidgetThemeTokens.onSolidAccent),
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(13.dp),
                    )
                }
            }
        }
    }
}
