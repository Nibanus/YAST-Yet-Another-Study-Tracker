package com.nibanus.studytracker.core.database.rollup

import androidx.room.withTransaction
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.RollupDao
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.entity.RollupMetadataEntity
import com.nibanus.studytracker.core.model.TimerDefaults
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zero-drift atomic rollup rebuilder for all 5 analytics projection tables:
 * `active_segments`, `daily_subject_rollups`, `hourly_activity_rollups`,
 * `daily_duration_buckets`, and `rollup_metadata`.
 *
 * Instead of fragile incremental counters that drift on session edits/deletes, every mutation
 * atomically deletes and deterministically recomputes only the affected `study_day_key`(s)
 * (plus any sibling days sharing a `split_group_id` so cross-boundary uninterrupted-block
 * continuity stays 100% invariant).
 */
@Singleton
class RollupRebuilder @Inject constructor(
    private val database: StudyTrackerDatabase,
    private val studySessionDao: StudySessionDao,
    private val rollupDao: RollupDao,
) {

    /**
     * Atomically recomputes materialized rollups for [affectedDayKeys] (expanding automatically
     * to any sibling days linked via `split_group_id`).
     */
    suspend fun rebuildDays(
        affectedDayKeys: Set<Int>,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ) {
        if (affectedDayKeys.isEmpty()) return

        database.withTransaction {
            val splitGroupIds = studySessionDao.getSplitGroupIdsForDays(affectedDayKeys).toSet()
            val expandedDayKeys = if (splitGroupIds.isEmpty()) {
                affectedDayKeys
            } else {
                affectedDayKeys + studySessionDao.getStudyDayKeysForSplitGroups(splitGroupIds)
            }

            val daySessions = studySessionDao.getSessionsForDays(expandedDayKeys)
            val allSplitGroupIds = daySessions.mapNotNull { it.splitGroupId }.toSet() + splitGroupIds
            val siblingSessions = if (allSplitGroupIds.isEmpty()) {
                emptyList()
            } else {
                studySessionDao.getSessionsBySplitGroupIds(allSplitGroupIds)
            }

            val combinedSessions = (daySessions + siblingSessions).distinctBy { it.id }
            val sessionIds = combinedSessions.map { it.id }.toSet()
            val pausesBySessionId = if (sessionIds.isEmpty()) {
                emptyMap()
            } else {
                studySessionDao.getPausesForSessions(sessionIds).groupBy { it.sessionId }
            }

            val computed = RollupCalculator.computeForDays(
                targetDayKeys = expandedDayKeys,
                sessions = combinedSessions,
                pausesBySessionId = pausesBySessionId,
                dayResetMinutes = dayResetMinutes,
                pauseGraceMs = pauseGraceMs,
                nowUtcMs = nowUtcMs,
            )

            rollupDao.deleteActiveSegmentsForDays(expandedDayKeys)
            rollupDao.deleteDailyRollupsForDays(expandedDayKeys)
            rollupDao.deleteHourlyRollupsForDays(expandedDayKeys)
            rollupDao.deleteDurationBucketsForDays(expandedDayKeys)

            if (computed.activeSegments.isNotEmpty()) {
                rollupDao.insertActiveSegments(computed.activeSegments)
            }
            if (computed.dailySubjectRollups.isNotEmpty()) {
                rollupDao.upsertDailyRollups(computed.dailySubjectRollups)
            }
            if (computed.hourlyActivityRollups.isNotEmpty()) {
                rollupDao.upsertHourlyRollups(computed.hourlyActivityRollups)
            }
            if (computed.dailyDurationBuckets.isNotEmpty()) {
                rollupDao.upsertDurationBuckets(computed.dailyDurationBuckets)
            }

            rollupDao.upsertRollupMetadata(
                RollupMetadataEntity(
                    singletonId = RollupMetadataEntity.SINGLETON_ID,
                    rollupVersion = RollupMetadataEntity.CURRENT_ROLLUP_VERSION,
                    dayResetMinutes = dayResetMinutes,
                    pauseGraceMs = pauseGraceMs,
                    lastRebuiltUtcMs = nowUtcMs,
                ),
            )
        }
    }

    /**
     * Performs a complete atomic rebuild of all materialized rollup tables across every active
     * session in the database (used on historical day-reset re-bucketing or restore verification).
     */
    suspend fun rebuildAll(
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ) {
        database.withTransaction {
            val allSessions = studySessionDao.getAllActiveSessions()
            val targetDayKeys = allSessions.map { it.studyDayKey }.toSet()
            val sessionIds = allSessions.map { it.id }.toSet()

            // SQLite limits bind parameters (~999 per IN clause); chunk pause loads cleanly for 3+ yr DBs.
            val pausesBySessionId = if (sessionIds.isEmpty()) {
                emptyMap()
            } else {
                sessionIds.chunked(500)
                    .flatMap { chunk -> studySessionDao.getPausesForSessions(chunk.toSet()) }
                    .groupBy { it.sessionId }
            }

            val computed = RollupCalculator.computeForDays(
                targetDayKeys = targetDayKeys,
                sessions = allSessions,
                pausesBySessionId = pausesBySessionId,
                dayResetMinutes = dayResetMinutes,
                pauseGraceMs = pauseGraceMs,
                nowUtcMs = nowUtcMs,
            )

            rollupDao.clearAllActiveSegments()
            rollupDao.clearAllDailyRollups()
            rollupDao.clearAllHourlyRollups()
            rollupDao.clearAllDurationBuckets()

            if (computed.activeSegments.isNotEmpty()) {
                rollupDao.insertActiveSegments(computed.activeSegments)
            }
            if (computed.dailySubjectRollups.isNotEmpty()) {
                rollupDao.upsertDailyRollups(computed.dailySubjectRollups)
            }
            if (computed.hourlyActivityRollups.isNotEmpty()) {
                rollupDao.upsertHourlyRollups(computed.hourlyActivityRollups)
            }
            if (computed.dailyDurationBuckets.isNotEmpty()) {
                rollupDao.upsertDurationBuckets(computed.dailyDurationBuckets)
            }

            rollupDao.upsertRollupMetadata(
                RollupMetadataEntity(
                    singletonId = RollupMetadataEntity.SINGLETON_ID,
                    rollupVersion = RollupMetadataEntity.CURRENT_ROLLUP_VERSION,
                    dayResetMinutes = dayResetMinutes,
                    pauseGraceMs = pauseGraceMs,
                    lastRebuiltUtcMs = nowUtcMs,
                ),
            )
        }
    }
}
