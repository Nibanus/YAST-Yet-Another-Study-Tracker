package com.nibanus.studytracker.core.timer.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.TimerEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * `specialUse` Foreground Service hosting the ongoing zero-polling chronometer notification
 * (and Android 16 Promoted Live Updates pill chip) for an active study timer.
 *
 * - Updates the notification ONLY on discrete [TimerEngine.liveState] transitions (zero 1Hz polling).
 * - Handles Pause / Resume / Stop / Break notification actions via [PendingIntent].
 * - Overrides [onTimeout] defensively to flush a Room WAL heartbeat checkpoint and stop cleanly
 *   without throwing `RemoteServiceException` on Android 15/16.
 * - Never started from `BOOT_COMPLETED` (strictly user-initiated or same-boot `START_STICKY`).
 */
@AndroidEntryPoint
class TimerForegroundService : Service() {

    @Inject
    lateinit var timerEngine: TimerEngine

    @Inject
    lateinit var clock: MonotonicClock

    @Inject
    lateinit var notificationBuilder: TimerNotificationBuilder

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isInForeground: Boolean = false
    private var stateObserverStarted: Boolean = false

    override fun onCreate() {
        super.onCreate()
        notificationBuilder.ensureChannelsCreated()
        startObservingTimerState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val currentState = timerEngine.liveState.value
        val action = intent?.action

        // Satisfy Android's startForeground() contract immediately on foreground service entry,
        // guarding defensively against ForegroundServiceStartNotAllowedException on API 31-36.
        val promoted = when {
            currentState.isActive -> promoteToForeground(currentState)
            !isInForeground -> promoteTransientForSafeStop()
            else -> true
        }
        if (!promoted) {
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_PAUSE,
            ACTION_RESUME,
            ACTION_STOP,
            ACTION_START_BREAK,
            ACTION_FINISH_BREAK,
            -> {
                serviceScope.launch {
                    // Guard against process-death action race: recover persisted session before acting.
                    if (!timerEngine.liveState.value.isActive) {
                        timerEngine.recoverOnStartupOrBoot()
                    }
                    when (action) {
                        ACTION_PAUSE -> timerEngine.pause()
                        ACTION_RESUME -> timerEngine.resume()
                        ACTION_STOP -> timerEngine.stop()
                        ACTION_START_BREAK -> {
                            if (timerEngine.liveState.value.mode == TimerMode.FLOWMODORO) {
                                timerEngine.takeFlowtimeBreak()
                            } else {
                                timerEngine.startBreak()
                            }
                        }
                        ACTION_FINISH_BREAK -> timerEngine.finishBreak(startNextFocus = false)
                    }
                    reconcileForegroundAfterAction()
                }
            }
            ACTION_SYNC -> {
                serviceScope.launch {
                    if (!timerEngine.liveState.value.isActive) {
                        timerEngine.recoverOnStartupOrBoot()
                    }
                    reconcileForegroundAfterAction()
                }
            }
            null -> {
                // START_STICKY restart after OEM process death: restore losslessly from Room WAL.
                serviceScope.launch {
                    timerEngine.recoverOnStartupOrBoot()
                    reconcileForegroundAfterAction()
                }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Flush durable WAL checkpoint if the user swipes the task card away while studying.
        serviceScope.launch {
            timerEngine.flushHeartbeatCheckpoint()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Defensive Android 15/16 FGS timeout handler: flush WAL checkpoint & stop cleanly.
        serviceScope.launch {
            runCatching { timerEngine.flushHeartbeatCheckpoint() }
            stopForegroundAndSelf(startId)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        isInForeground = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startObservingTimerState() {
        if (stateObserverStarted) return
        stateObserverStarted = true
        serviceScope.launch {
            timerEngine.liveState.collectLatest { state ->
                if (state.isActive) {
                    updateOrPromoteNotification(state)
                } else if (isInForeground) {
                    stopForegroundAndSelf()
                }
            }
        }
    }

    private fun reconcileForegroundAfterAction() {
        val latest = timerEngine.liveState.value
        if (latest.isActive) {
            updateOrPromoteNotification(latest)
        } else {
            stopForegroundAndSelf()
        }
    }

    private fun updateOrPromoteNotification(state: LiveTimerState) {
        if (!isInForeground) {
            promoteToForeground(state)
            return
        }
        val notification = notificationBuilder.buildActiveNotification(
            state = state,
            nowElapsedMs = clock.elapsedRealtimeMs(),
            nowWallUtcMs = clock.currentWallUtcMs(),
        )
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(TimerNotificationBuilder.ACTIVE_NOTIFICATION_ID, notification)
        }
    }

    private fun promoteToForeground(state: LiveTimerState): Boolean {
        val notification = notificationBuilder.buildActiveNotification(
            state = state,
            nowElapsedMs = clock.elapsedRealtimeMs(),
            nowWallUtcMs = clock.currentWallUtcMs(),
        )
        return startForegroundSafely(notification)
    }

    private fun promoteTransientForSafeStop(): Boolean {
        val notification = notificationBuilder.buildTransientShutdownNotification()
        return startForegroundSafely(notification)
    }

    private fun startForegroundSafely(notification: Notification): Boolean =
        try {
            ServiceCompat.startForeground(
                this,
                TimerNotificationBuilder.ACTIVE_NOTIFICATION_ID,
                notification,
                resolveFgsType(),
            )
            isInForeground = true
            true
        } catch (_: ForegroundServiceStartNotAllowedException) {
            isInForeground = false
            stopForegroundAndSelf()
            false
        } catch (_: SecurityException) {
            isInForeground = false
            stopForegroundAndSelf()
            false
        } catch (_: IllegalStateException) {
            isInForeground = false
            stopForegroundAndSelf()
            false
        }

    private fun stopForegroundAndSelf(startId: Int? = null) {
        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.cancel(TimerNotificationBuilder.ACTIVE_NOTIFICATION_ID)
        if (startId != null) {
            stopSelf(startId)
        } else {
            stopSelf()
        }
    }

    private fun resolveFgsType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    companion object {
        const val ACTION_SYNC: String = "com.nibanus.studytracker.core.timer.action.SYNC"
        const val ACTION_PAUSE: String = "com.nibanus.studytracker.core.timer.action.PAUSE"
        const val ACTION_RESUME: String = "com.nibanus.studytracker.core.timer.action.RESUME"
        const val ACTION_STOP: String = "com.nibanus.studytracker.core.timer.action.STOP"
        const val ACTION_START_BREAK: String = "com.nibanus.studytracker.core.timer.action.START_BREAK"
        const val ACTION_FINISH_BREAK: String = "com.nibanus.studytracker.core.timer.action.FINISH_BREAK"
    }
}
