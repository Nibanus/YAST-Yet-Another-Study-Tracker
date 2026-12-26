package com.nibanus.studytracker.core.timer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.core.timer.TimerServiceController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles graceful shutdown heartbeats (`ACTION_SHUTDOWN`) and post-reboot session recovery
 * (`ACTION_BOOT_COMPLETED`, `ACTION_LOCKED_BOOT_COMPLETED`) asynchronously via [goAsync].
 *
 * Android 15/16 FGS compliance rule:
 * - NEVER calls `startForegroundService()` from `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED`.
 * - Safely reconciles `active_timer_state` in Room WAL and posts a standard recovery notification
 *   via `NotificationManager` if a study session was recovered.
 */
@AndroidEntryPoint
class BootRecoveryReceiver : BroadcastReceiver() {

    @Inject
    lateinit var timerEngine: TimerEngine

    @Inject
    lateinit var serviceController: TimerServiceController

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        // Direct Boot guard: credential-encrypted Room DB is unavailable until user unlocks.
        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            val userManager = context.getSystemService(UserManager::class.java)
            if (userManager?.isUserUnlocked != true) {
                return
            }
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_SHUTDOWN -> {
                        timerEngine.onDeviceShutdown()
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    -> {
                        val recovered = timerEngine.recoverOnStartupOrBoot()
                        if (recovered != null && recovered.shouldNotifyUser) {
                            serviceController.postRecoveryNotification(recovered)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val SUPPORTED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_SHUTDOWN,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
        )
    }
}
