package com.nibanus.studytracker.core.timer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.timer.BootRecoveryResult
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds zero-polling chronometer notifications for [TimerForegroundService] and recovery notices
 * for [com.nibanus.studytracker.core.timer.receiver.BootRecoveryReceiver].
 *
 * Android 16 (API 36 / Baklava) Promoted Live Updates compliance:
 * - Uses native `setUsesChronometer(true)` so SystemUI ticks the clock with zero 1Hz CPU wakeups.
 * - Sets `setRequestPromotedOngoing(true)`, `setColor(subjectArgb)`, and `setShortCriticalText(...)`
 *   when `Build.VERSION.SDK_INT >= 36` and `NotificationManager.canPostPromotedNotifications()`.
 * - NEVER calls `setColorized(true)` and NEVER attaches custom `RemoteViews`.
 * - Content intent resolves via `packageManager.getLaunchIntentForPackage(packageName)` (zero `:app` dependency).
 */
@Singleton
class TimerNotificationBuilder @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun ensureChannelsCreated() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val liveChannel = NotificationChannel(
            LIVE_CHANNEL_ID,
            "YAST · Active Timer",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing study timer and break status"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val recoveryChannel = NotificationChannel(
            RECOVERY_CHANNEL_ID,
            "YAST · Timer Recovery & Alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Session recovery notices after device restart"
            setShowBadge(true)
        }

        manager.createNotificationChannels(listOf(liveChannel, recoveryChannel))
    }

    fun buildActiveNotification(
        state: LiveTimerState,
        nowElapsedMs: Long,
        nowWallUtcMs: Long,
    ): Notification {
        val subjectLabel = state.subjectName.ifBlank { "Study Session" }
        val subjectArgb = parseSubjectColorArgb(state.subjectColorHex)

        val title = when {
            state.isBreak && state.isPaused -> "Break Paused · $subjectLabel"
            state.isBreak -> "Break · $subjectLabel"
            state.isPaused -> "Paused · $subjectLabel"
            state.isOvertime -> "Overtime · $subjectLabel"
            else -> subjectLabel
        }

        val contentText = buildContentText(state, nowElapsedMs)

        val builder = NotificationCompat.Builder(context, LIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setColor(subjectArgb)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        createLaunchPendingIntent()?.let { builder.setContentIntent(it) }

        if (state.isRunning) {
            builder.setUsesChronometer(true)
            builder.setShowWhen(true)
            when {
                state.isBreak -> {
                    val remainingMs = state.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
                    builder.setChronometerCountDown(true)
                    builder.setWhen(nowWallUtcMs + remainingMs)
                }
                state.isOvertime -> {
                    val overtimeMs = state.computeOvertimeMs(nowElapsedMs)
                    builder.setChronometerCountDown(false)
                    builder.setWhen(nowWallUtcMs - overtimeMs)
                }
                state.targetDurationMs != null -> {
                    val remainingMs = state.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
                    builder.setChronometerCountDown(true)
                    builder.setWhen(nowWallUtcMs + remainingMs)
                }
                else -> {
                    val activeMs = state.computeContinuousSessionElapsedMs(nowElapsedMs)
                    builder.setChronometerCountDown(false)
                    builder.setWhen(nowWallUtcMs - activeMs)
                }
            }
        } else {
            // Freeze display while paused so SystemUI does not tick the chronometer.
            builder.setUsesChronometer(false)
            builder.setShowWhen(false)
        }

        // Android 16 (API 36 / Baklava) Promoted Live Updates:
        // Strictly no setColorized(true) and no custom RemoteViews.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager?.canPostPromotedNotifications() == true) {
                builder.setRequestPromotedOngoing(true)
                builder.setShortCriticalText(buildShortCriticalText(state))
            }
        }

        addActionButtons(builder, state)
        return builder.build()
    }

    /**
     * Minimal transient notification used strictly if Android invokes `startForegroundService`
     * when the engine has already transitioned to IDLE, preventing `ForegroundServiceDidNotStartInTimeException`
     * before `stopSelf()` runs immediately on the next line.
     */
    fun buildTransientShutdownNotification(): Notification =
        NotificationCompat.Builder(context, LIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle("Finishing YAST timer")
            .setSilent(true)
            .setOngoing(false)
            .build()

    fun buildRecoveryNotification(result: BootRecoveryResult): Notification {
        val subjectLabel = result.subjectName.ifBlank { "Study session" }
        val durationText = DurationFormatter.formatCompact(result.recoveredActiveMs)
        val title = if (result.wasCleanShutdown) {
            "Saved $subjectLabel before shutdown"
        } else {
            "Recovered $subjectLabel after restart"
        }
        val body = "Saved $durationText cleanly up to your last checkpoint. Tap to open YAST."

        val builder = NotificationCompat.Builder(context, RECOVERY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        createLaunchPendingIntent()?.let { builder.setContentIntent(it) }
        return builder.build()
    }

    private fun buildContentText(state: LiveTimerState, nowElapsedMs: Long): String = when {
        state.isBreak && state.isPaused -> {
            val rem = state.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
            "Break paused · ${DurationFormatter.formatMmSs(rem)} remaining"
        }
        state.isBreak && state.mode == TimerMode.FLOWMODORO -> "Flowtime break in progress"
        state.isBreak -> "Break in progress"
        state.isPaused -> {
            val frozenMs = state.computeContinuousSessionElapsedMs(nowElapsedMs)
            "Paused at ${DurationFormatter.formatHhMmSs(frozenMs)}"
        }
        state.isOvertime -> "Target reached · counting overtime"
        state.mode == TimerMode.FLOWMODORO -> "Flowtime focus in progress"
        state.mode == TimerMode.COUNTDOWN -> "Countdown focus in progress"
        state.mode == TimerMode.POMODORO -> "Focus session in progress"
        else -> "Focus chronometer running"
    }

    private fun addActionButtons(
        builder: NotificationCompat.Builder,
        state: LiveTimerState,
    ) {
        if (state.isBreak) {
            if (state.isRunning) {
                builder.addAction(
                    0,
                    "Pause",
                    createServiceActionPendingIntent(TimerForegroundService.ACTION_PAUSE, REQ_PAUSE),
                )
            } else {
                builder.addAction(
                    0,
                    "Resume",
                    createServiceActionPendingIntent(TimerForegroundService.ACTION_RESUME, REQ_RESUME),
                )
            }
            builder.addAction(
                0,
                "End Break",
                createServiceActionPendingIntent(TimerForegroundService.ACTION_FINISH_BREAK, REQ_FINISH_BREAK),
            )
            return
        }

        if (state.isRunning) {
            builder.addAction(
                0,
                "Pause",
                createServiceActionPendingIntent(TimerForegroundService.ACTION_PAUSE, REQ_PAUSE),
            )
            if (state.mode == TimerMode.FLOWMODORO || (state.mode == TimerMode.POMODORO && state.isOvertime)) {
                builder.addAction(
                    0,
                    "Break",
                    createServiceActionPendingIntent(TimerForegroundService.ACTION_START_BREAK, REQ_START_BREAK),
                )
            }
            builder.addAction(
                0,
                "Stop",
                createServiceActionPendingIntent(TimerForegroundService.ACTION_STOP, REQ_STOP),
            )
        } else if (state.status == TimerStatus.PAUSED) {
            builder.addAction(
                0,
                "Resume",
                createServiceActionPendingIntent(TimerForegroundService.ACTION_RESUME, REQ_RESUME),
            )
            builder.addAction(
                0,
                "Stop",
                createServiceActionPendingIntent(TimerForegroundService.ACTION_STOP, REQ_STOP),
            )
        }
    }

    private fun createLaunchPendingIntent(): PendingIntent? {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            } ?: return null

        return PendingIntent.getActivity(
            context,
            REQ_LAUNCH_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createServiceActionPendingIntent(
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, TimerForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getForegroundService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun buildShortCriticalText(state: LiveTimerState): String = when {
        state.isBreak -> "Break"
        state.isPaused -> "Paused"
        state.isOvertime -> "+OT"
        else -> state.subjectName.trim().take(MAX_SHORT_CRITICAL_TEXT_LEN).ifBlank { "Study" }
    }

    internal fun parseSubjectColorArgb(hex: String): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(DEFAULT_ACCENT_ARGB)

    companion object {
        const val LIVE_CHANNEL_ID: String = "timer_live_channel"
        const val RECOVERY_CHANNEL_ID: String = "timer_recovery_channel"

        const val ACTIVE_NOTIFICATION_ID: Int = 1001
        const val RECOVERY_NOTIFICATION_ID: Int = 1002

        private const val DEFAULT_ACCENT_ARGB: Int = 0xFF6366F1.toInt()
        private const val MAX_SHORT_CRITICAL_TEXT_LEN: Int = 7

        private const val REQ_LAUNCH_APP: Int = 2000
        private const val REQ_PAUSE: Int = 2001
        private const val REQ_RESUME: Int = 2002
        private const val REQ_STOP: Int = 2003
        private const val REQ_START_BREAK: Int = 2004
        private const val REQ_FINISH_BREAK: Int = 2005
    }
}
