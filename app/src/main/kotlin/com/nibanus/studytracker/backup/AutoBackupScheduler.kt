package com.nibanus.studytracker.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.nibanus.studytracker.data.StudyTrackerRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Reactive WorkManager scheduler for automatic local SAF `.motbackup` archives.
 *
 * Observes `(autoBackupTreeUri, autoBackupFrequencyDays)` with `distinctUntilChanged()`:
 * - When enabled (`treeUri != null` and `frequencyDays > 0`), schedules or updates periodic
 *   local-only work (`1` day or `7` days) via [ExistingPeriodicWorkPolicy.UPDATE].
 * - When disabled, cancels unique work [UNIQUE_WORK_NAME] cleanly.
 */
@Singleton
class AutoBackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StudyTrackerRepository,
) {
    private val started = AtomicBoolean(false)

    /**
     * Starts observing auto-backup preferences on [scope]. Idempotent across repeated calls.
     */
    fun startObserving(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return

        scope.launch {
            repository.preferences
                .map { prefs ->
                    AutoBackupScheduleKey(
                        treeUri = prefs.autoBackupTreeUri?.takeIf { it.isNotBlank() },
                        frequencyDays = prefs.autoBackupFrequencyDays,
                    )
                }
                .distinctUntilChanged()
                .collect { key ->
                    applySchedule(key)
                }
        }
    }

    private fun applySchedule(key: AutoBackupScheduleKey) {
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        val intervalDays = resolveIntervalDays(
            treeUri = key.treeUri,
            frequencyDays = key.frequencyDays,
        )

        if (intervalDays == null) {
            runCatching { workManager.cancelUniqueWork(UNIQUE_WORK_NAME) }
            return
        }

        val constraints = Constraints.Builder()
            .setRequiresStorageNotLow(true)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            repeatInterval = intervalDays,
            repeatIntervalTimeUnit = TimeUnit.DAYS,
        )
            .setConstraints(constraints)
            .addTag(UNIQUE_WORK_NAME)
            .build()

        runCatching {
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }

    private data class AutoBackupScheduleKey(
        val treeUri: String?,
        val frequencyDays: Int,
    )

    companion object {
        const val UNIQUE_WORK_NAME: String = "yast_auto_local_backup"

        /**
         * Resolves the periodic interval in days (`1L` or `7L`, clamped `1..30`) when automatic
         * backups are enabled, or `null` when disabled.
         */
        fun resolveIntervalDays(
            treeUri: String?,
            frequencyDays: Int,
        ): Long? {
            if (treeUri.isNullOrBlank() || frequencyDays <= 0) return null
            return when {
                frequencyDays >= 7 -> 7L
                else -> 1L
            }
        }
    }
}
