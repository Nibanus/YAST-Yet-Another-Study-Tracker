package com.nibanus.studytracker.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * BroadcastReceiver hosting the 2x1 [CompactTimerPillWidget].
 */
class CompactTimerPillWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompactTimerPillWidget()
}

/**
 * BroadcastReceiver hosting the 4x2 [TodayCommandCenterWidget].
 */
class TodayCommandCenterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayCommandCenterWidget()
}

/**
 * BroadcastReceiver hosting the 4x2 (resizable to 4x1) [HeatmapStripWidget].
 */
class HeatmapStripWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeatmapStripWidget()
}

/**
 * BroadcastReceiver hosting the 4x4 (resizable to 4x3) [MonthlyCalendarWidget].
 */
class MonthlyCalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthlyCalendarWidget()
}

/**
 * BroadcastReceiver hosting the 4x1 3-Column [StudyTotalsPillWidget].
 */
class StudyTotalsPillWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StudyTotalsPillWidget()
}

/**
 * BroadcastReceiver hosting the 4x2 interactive [HabitTrackerWidget].
 */
class HabitTrackerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitTrackerWidget()
}
