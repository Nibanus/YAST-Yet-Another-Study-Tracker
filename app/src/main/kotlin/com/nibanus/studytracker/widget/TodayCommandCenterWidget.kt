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
 * 4x2 Today Command Center home screen widget.
 *
 * Displays today's total study duration, discrete live status indicator, pinned D-Day badge,
 * weighted multi-subject segmented progress bar, and a 2x2 quick-start grid of up to 4 active
 * subjects with direct 1-tap Start/Pause/Resume/Switch actions and zero Activity flash.
 */
class TodayCommandCenterWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetSnapshotLoader.loadCommandCenterState(context)
        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                TodayCommandCenterContent(state = state)
            }
        }
    }
}

@Composable
private fun TodayCommandCenterContent(state: CommandCenterWidgetState) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(WidgetThemeTokens.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Header row: Today total + live status pill + pinned D-Day badge (tapping opens MainActivity)
        CommandCenterHeaderRow(state = state)

        Spacer(modifier = GlanceModifier.height(8.dp))

        // Weighted multi-subject segmented progress bar (<= 10 Glance Box children)
        SegmentedProgressBar(barSlots = state.barSlots)

        Spacer(modifier = GlanceModifier.height(10.dp))

        // Quick-start subject tiles (up to 4 in a 2x2 grid) or calm empty state
        if (state.isEmpty) {
            EmptySubjectsSection(modifier = GlanceModifier.defaultWeight().fillMaxWidth())
        } else {
            QuickStartSubjectsGrid(
                subjects = state.topSubjects,
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CommandCenterHeaderRow(state: CommandCenterWidgetState) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Tapping header text area launches MainActivity cleanly
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.formattedTodayTotal,
                maxLines = 1,
                style = TextStyle(
                    color = WidgetThemeTokens.inkPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            val metaText = if (state.hasDailyGoal && state.todayTotalMs > 0L) {
                "${state.dailyGoalPercent}%"
            } else {
                "Today"
            }
            Text(
                text = metaText,
                maxLines = 1,
                style = TextStyle(
                    color = WidgetThemeTokens.inkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }

        // Active running/paused status pill + quick stop button when active
        val statusLabel = state.activeStatusLabel
        if (state.phase.isActive && statusLabel != null) {
            val pillBg = if (state.phase.isPaused) {
                WidgetThemeTokens.statePausedContainer
            } else {
                WidgetThemeTokens.stateActiveContainer
            }
            val pillFg = if (state.phase.isPaused) {
                WidgetThemeTokens.statePaused
            } else {
                WidgetThemeTokens.stateActive
            }
            Row(
                modifier = GlanceModifier
                    .cornerRadius(12.dp)
                    .background(pillBg)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(6.dp)
                        .cornerRadius(3.dp)
                        .background(pillFg),
                ) {}
                Spacer(modifier = GlanceModifier.width(5.dp))
                Text(
                    text = statusLabel,
                    maxLines = 1,
                    style = TextStyle(
                        color = pillFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Spacer(modifier = GlanceModifier.width(5.dp))
            Box(
                modifier = GlanceModifier
                    .size(24.dp)
                    .cornerRadius(12.dp)
                    .background(WidgetThemeTokens.stopButtonSurface)
                    .clickable(actionRunCallback<StopTimerActionCallback>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(WidgetIconBitmaps.stop),
                    contentDescription = "Stop timer",
                    colorFilter = ColorFilter.tint(WidgetThemeTokens.stopButtonTint),
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(11.dp),
                )
            }
        }

        // Pinned D-Day badge (compact countdown if active badge also visible, full label when idle)
        val dDayText = if (state.phase.isActive) {
            state.pinnedDDayCountdown
        } else {
            state.pinnedDDayLabel
        }
        if (dDayText != null) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .cornerRadius(12.dp)
                    .background(WidgetThemeTokens.badgeSurface)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = dDayText,
                    maxLines = 1,
                    style = TextStyle(
                        color = WidgetThemeTokens.inkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SegmentedProgressBar(barSlots: List<WidgetBarSlot>) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(6.dp)
            .cornerRadius(3.dp)
            .background(WidgetThemeTokens.progressTrack),
    ) {
        if (barSlots.isNotEmpty()) {
            barSlots.forEach { slot ->
                val slotColor = if (slot.isFilled && slot.lightColorArgb != null && slot.darkColorArgb != null) {
                    WidgetThemeTokens.adaptiveSubjectColor(
                        lightArgb = slot.lightColorArgb,
                        darkArgb = slot.darkColorArgb,
                    )
                } else {
                    WidgetThemeTokens.progressTrack
                }
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .background(slotColor),
                ) {}
            }
        }
    }
}

@Composable
private fun QuickStartSubjectsGrid(
    subjects: List<WidgetSubjectItem>,
    modifier: GlanceModifier = GlanceModifier,
) {
    val firstRow = subjects.take(2)
    val secondRow = subjects.drop(2).take(2)

    Column(modifier = modifier) {
        SubjectGridRow(
            items = firstRow,
            modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
        )
        if (secondRow.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            SubjectGridRow(
                items = secondRow,
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SubjectGridRow(
    items: List<WidgetSubjectItem>,
    modifier: GlanceModifier = GlanceModifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                Spacer(modifier = GlanceModifier.width(6.dp))
            }
            SubjectQuickStartTile(
                item = item,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            )
        }
        // Keep column width aligned when the second row has only 1 subject (3 total subjects)
        if (items.size == 1) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Spacer(modifier = GlanceModifier.defaultWeight().fillMaxHeight())
        }
    }
}

@Composable
private fun SubjectQuickStartTile(
    item: WidgetSubjectItem,
    modifier: GlanceModifier = GlanceModifier,
) {
    val subjectColor = WidgetThemeTokens.adaptiveSubjectColor(
        lightArgb = item.lightColorArgb,
        darkArgb = item.darkColorArgb,
    )
    val tileBackground = if (item.isActiveSubject) {
        WidgetThemeTokens.surfaceTileActive
    } else {
        WidgetThemeTokens.surfaceTile
    }
    val actionBg = when {
        item.isRunning -> subjectColor
        item.isPaused -> WidgetThemeTokens.statePaused
        else -> WidgetThemeTokens.badgeSurface
    }
    val actionIconTint = when {
        item.isRunning || item.isPaused -> WidgetThemeTokens.onSolidAccent
        else -> subjectColor
    }
    val actionBitmap = if (item.isRunning) {
        WidgetIconBitmaps.pause
    } else {
        WidgetIconBitmaps.play
    }
    val subtext = when {
        item.isRunning && item.todayDurationMs > 0L -> "Live · ${item.formattedTodayDuration}"
        item.isRunning -> "Running"
        item.isPaused && item.todayDurationMs > 0L -> "Paused · ${item.formattedTodayDuration}"
        item.isPaused -> "Paused"
        else -> item.formattedTodayDuration
    }
    val subtextColor = when {
        item.isRunning -> WidgetThemeTokens.stateActive
        item.isPaused -> WidgetThemeTokens.statePaused
        else -> WidgetThemeTokens.inkSecondary
    }

    Row(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(tileBackground)
            .clickable(
                actionRunCallback<ToggleSubjectActionCallback>(
                    actionParametersOf(WidgetActionKeys.SUBJECT_ID to item.subjectId),
                ),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .size(8.dp)
                .cornerRadius(4.dp)
                .background(subjectColor),
        ) {}

        Spacer(modifier = GlanceModifier.width(7.dp))

        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.name,
                maxLines = 1,
                style = TextStyle(
                    color = WidgetThemeTokens.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = if (item.isActiveSubject) FontWeight.Bold else FontWeight.Medium,
                ),
            )
            Text(
                text = subtext,
                maxLines = 1,
                style = TextStyle(
                    color = subtextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.width(6.dp))

        Box(
            modifier = GlanceModifier
                .size(26.dp)
                .cornerRadius(13.dp)
                .background(actionBg),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(actionBitmap),
                contentDescription = if (item.isRunning) "Pause ${item.name}" else "Start ${item.name}",
                colorFilter = ColorFilter.tint(actionIconTint),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun EmptySubjectsSection(modifier: GlanceModifier = GlanceModifier) {
    Box(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(WidgetThemeTokens.surfaceTile)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "No active subjects · Tap to add",
            maxLines = 1,
            style = TextStyle(
                color = WidgetThemeTokens.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}
