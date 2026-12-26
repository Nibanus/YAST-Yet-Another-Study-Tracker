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
