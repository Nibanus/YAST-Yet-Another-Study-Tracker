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
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.nibanus.studytracker.MainActivity

/**
 * 2x1 Compact Timer Pill home screen widget.
 *
 * Displays subject color indicator dot, active/top subject name, discrete status/duration readout,
 * and 1-tap Play/Pause (+ Stop when active) actions executing directly against [TimerEngine]
 * with zero Activity flash and zero 1Hz widget polling.
 */
class CompactTimerPillWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetSnapshotLoader.loadCompactPillState(context)
        provideContent {
            GlanceTheme(colors = WidgetThemeTokens.glanceColorProviders) {
                CompactTimerPillContent(state = state)
            }
        }
    }
}

@Composable
private fun CompactTimerPillContent(state: CompactPillWidgetState) {
    val subjectColor = WidgetThemeTokens.adaptiveSubjectColor(
        lightArgb = state.subjectLightColorArgb,
        darkArgb = state.subjectDarkColorArgb,
    )
    val statusDotColor = when (state.phase) {
        WidgetTimerPhase.PAUSED, WidgetTimerPhase.BREAK_PAUSED -> WidgetThemeTokens.statePaused
        WidgetTimerPhase.RUNNING, WidgetTimerPhase.OVERTIME, WidgetTimerPhase.BREAK_RUNNING -> subjectColor
        WidgetTimerPhase.IDLE -> subjectColor
    }
    val subtitleColor = when (state.phase) {
        WidgetTimerPhase.RUNNING, WidgetTimerPhase.OVERTIME -> WidgetThemeTokens.stateActive
        WidgetTimerPhase.PAUSED, WidgetTimerPhase.BREAK_PAUSED -> WidgetThemeTokens.statePaused
        else -> WidgetThemeTokens.inkSecondary
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(WidgetThemeTokens.surfaceContainer)
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Crisp circular subject indicator dot
        Box(
            modifier = GlanceModifier
                .size(10.dp)
                .cornerRadius(5.dp)
                .background(statusDotColor),
        ) {}

        Spacer(modifier = GlanceModifier.width(10.dp))

        // Subject title + status / duration readout (tapping opens MainActivity)
        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.title,
                maxLines = 1,
                style = TextStyle(
                    color = WidgetThemeTokens.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = state.subtitle,
                maxLines = 1,
                style = TextStyle(
                    color = subtitleColor,
                    fontSize = 12.sp,
                    fontWeight = if (state.phase.isActive) FontWeight.Medium else FontWeight.Normal,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.width(8.dp))

        // Compact Stop button shown only while a session or break is active
        if (state.showStopButton) {
            Box(
                modifier = GlanceModifier
                    .size(34.dp)
                    .cornerRadius(17.dp)
                    .background(WidgetThemeTokens.stopButtonSurface)
                    .clickable(actionRunCallback<StopTimerActionCallback>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(WidgetIconBitmaps.stop),
                    contentDescription = "Stop timer",
                    colorFilter = ColorFilter.tint(WidgetThemeTokens.stopButtonTint),
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(14.dp),
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
        }

        // Primary 1-tap Play / Pause action button
        val playPauseAction = if (state.canTogglePlayPause) {
            val targetId = state.quickStartSubjectId
            if (targetId != null) {
                actionRunCallback<TogglePlayPauseActionCallback>(
                    actionParametersOf(WidgetActionKeys.SUBJECT_ID to targetId),
                )
            } else {
                actionRunCallback<TogglePlayPauseActionCallback>()
            }
        } else {
            actionStartActivity<MainActivity>()
        }

        val actionBg = when {
            !state.canTogglePlayPause -> WidgetThemeTokens.disabledActionSurface
            state.phase.isPaused -> WidgetThemeTokens.statePaused
            else -> subjectColor
        }
        val actionIconTint = if (state.canTogglePlayPause) {
            WidgetThemeTokens.onSolidAccent
        } else {
            WidgetThemeTokens.disabledActionTint
        }
        val actionBitmap = if (state.phase.isRunning) {
            WidgetIconBitmaps.pause
        } else {
            WidgetIconBitmaps.play
        }
        val actionDescription = when {
            state.phase.isRunning -> "Pause timer"
            state.phase.isPaused -> "Resume timer"
            else -> "Start timer"
        }

        Box(
            modifier = GlanceModifier
                .size(38.dp)
                .cornerRadius(19.dp)
                .background(actionBg)
                .clickable(playPauseAction),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(actionBitmap),
                contentDescription = actionDescription,
                colorFilter = ColorFilter.tint(actionIconTint),
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(16.dp),
            )
        }
    }
}
