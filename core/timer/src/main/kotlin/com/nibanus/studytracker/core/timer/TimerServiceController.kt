package com.nibanus.studytracker.core.timer

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.nibanus.studytracker.core.timer.service.TimerForegroundService
import com.nibanus.studytracker.core.timer.service.TimerNotificationBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction bridging [TimerEngine] to Android's [TimerForegroundService] and notification layer.
 */
interface TimerServiceController {
    /**
     * Starts, updates, or stops [TimerForegroundService] to match the latest discrete [LiveTimerState].
     */
    fun syncService(state: LiveTimerState)

    /**
     * Posts a standard (non-FGS) notification reporting a recovered session after device reboot.
     * Implementations MUST NEVER call `startForegroundService()` from this method.
     */
    fun postRecoveryNotification(result: BootRecoveryResult)
}

/**
 * No-op implementation for pure JVM unit tests.
 */
object NoOpTimerServiceController : TimerServiceController {
    override fun syncService(state: LiveTimerState) = Unit

    override fun postRecoveryNotification(result: BootRecoveryResult) = Unit
}

@Singleton
class AndroidTimerServiceController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationBuilder: TimerNotificationBuilder,
) : TimerServiceController {

    override fun syncService(state: LiveTimerState) {
        if (state.isActive) {
            val intent = Intent(context, TimerForegroundService::class.java).apply {
                action = TimerForegroundService.ACTION_SYNC
            }
            // Guard against ForegroundServiceStartNotAllowedException if triggered from a restricted state.
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        } else {
            runCatching {
                context.stopService(Intent(context, TimerForegroundService::class.java))
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.cancel(TimerNotificationBuilder.ACTIVE_NOTIFICATION_ID)
        }
    }

    override fun postRecoveryNotification(result: BootRecoveryResult) {
        if (!result.shouldNotifyUser) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        notificationBuilder.ensureChannelsCreated()
        val notification = notificationBuilder.buildRecoveryNotification(result)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(TimerNotificationBuilder.RECOVERY_NOTIFICATION_ID, notification)
    }
}
