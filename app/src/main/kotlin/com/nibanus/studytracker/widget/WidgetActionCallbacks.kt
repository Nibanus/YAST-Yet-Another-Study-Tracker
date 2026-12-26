package com.nibanus.studytracker.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.nibanus.studytracker.core.model.Subject
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

/**
 * Shared typed [ActionParameters] keys for home screen widget callbacks.
 */
object WidgetActionKeys {
    val SUBJECT_ID: ActionParameters.Key<String> = ActionParameters.Key("subject_id")
}

/**
 * Direct 1-tap Play / Pause / Resume / Switch callback for a specific subject tile inside
 * [TodayCommandCenterWidget] — executes cleanly in-process with zero Activity flash.
 */
class ToggleSubjectActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val subjectId = parameters[WidgetActionKeys.SUBJECT_ID] ?: return
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            // Ensure persisted active session is reconciled if launcher tap cold-started process.
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val current = timerEngine.liveState.value
            when {
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    if (current.isRunning) {
                        timerEngine.pause()
                    } else {
                        timerEngine.resume()
                    }
                }
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    timerEngine.switchSubject(newSubjectId = subjectId)
                }
                else -> {
                    timerEngine.start(subjectId = subjectId)
                }
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}

/**
 * Direct 1-tap Play / Pause / Resume callback for [CompactTimerPillWidget]:
 * toggles the active timer (or starts the top active subject when idle) with zero Activity flash.
 */
class TogglePlayPauseActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            val current = timerEngine.liveState.value
            when {
                current.isRunning -> timerEngine.pause()
                current.isPaused -> timerEngine.resume()
                else -> {
                    val activeSubjects = entryPoint.repository()
                        .observeActiveSubjects()
                        .first()
                        .filter { !it.isArchived && it.deletedAtMs == null }
                        .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs })
                    val requestedId = parameters[WidgetActionKeys.SUBJECT_ID]
                    val targetSubjectId = activeSubjects
                        .firstOrNull { it.id == requestedId }
                        ?.id
                        ?: activeSubjects.firstOrNull()?.id
                    if (targetSubjectId != null) {
                        timerEngine.start(subjectId = targetSubjectId)
                    }
                }
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}

/**
 * Direct 1-tap Stop & Save callback for active timers from either home screen widget.
 */
class StopTimerActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val timerEngine = entryPoint.timerEngine()
            runCatching { timerEngine.recoverOnStartupOrBoot() }

            if (timerEngine.liveState.value.isActive) {
                timerEngine.stop()
            }

            entryPoint.widgetUpdater().updateAllWidgets()
        }
    }
}
