package com.nibanus.studytracker.core.database.session

import androidx.room.withTransaction
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.rollup.RollupRebuilder
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.TimerDefaults
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic transactional service for manual session Add / Edit / Trim / Split / Soft-Delete / Restore.
 *
 * Every mutation executes inside a single `database.withTransaction { ... }` block and immediately
 * invokes [RollupRebuilder.rebuildDays] on the exact affected `study_day_key` union so all 5
 * materialized analytics rollup tables remain 100% zero-drift invariant.
 */
@Singleton
class SessionEditorService @Inject constructor(
    private val database: StudyTrackerDatabase,
    private val studySessionDao: StudySessionDao,
    private val rollupRebuilder: RollupRebuilder,
) {

    /**
     * Adds a manual study session (splitting across day-reset boundaries if needed), attaches
     * [tagIds], atomically rebuilds affected rollups, and returns the created session IDs.
     */
    suspend fun addManualSession(
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
        startUtcMs: Long,
        endUtcMs: Long,
        note: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
        focusFeel: FocusFeel? = null,
    ): List<String> {
        val plan = SessionEditCalculator.planManualSession(
            subjectId = subjectId,
            subTopicId = subTopicId,
            tagIds = tagIds,
            startUtcMs = startUtcMs,
            endUtcMs = endUtcMs,
            note = note,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
            focusFeel = focusFeel,
        )

        database.withTransaction {
            studySessionDao.upsertSessions(plan.sessions)
            if (plan.sessionTags.isNotEmpty()) {
                studySessionDao.upsertSessionTags(plan.sessionTags)
            }
            rollupRebuilder.rebuildDays(
                affectedDayKeys = plan.affectedDayKeys,
                dayResetMinutes = dayResetMinutes,
                pauseGraceMs = pauseGraceMs,
                nowUtcMs = nowUtcMs,
            )
        }

        return plan.sessions.map { it.id }
    }

    /**
     * Edits/trims an existing study session: clips existing pauses to `[newStartUtcMs, newEndUtcMs]`,
     * recomputes active/paused durations and `studyDayKey`, updates tags, and rebuilds the exact
     * union of old, new, and former split-group sibling `study_day_key`s.
     *
     * Returns all resulting session IDs (always starting with [sessionId]).
     */
    suspend fun editSession(
        sessionId: String,
        newSubjectId: String,
        newSubTopicId: String? = null,
        newTagIds: List<String> = emptyList(),
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
        newFocusFeel: FocusFeel? = null,
        updateFocusFeel: Boolean = false,
    ): List<String> = database.withTransaction {
        val existingWithPauses = studySessionDao.getSessionWithPauses(sessionId)
            ?: throw IllegalArgumentException("Session not found: $sessionId")
        val existing = existingWithPauses.session

        // Capture any sibling days linked via old splitGroupId before overwriting the row.
        val formerSiblingDays = existing.splitGroupId?.let { gid ->
            studySessionDao.getStudyDayKeysForSplitGroups(setOf(gid)).toSet()
        }.orEmpty()

        val plan = SessionEditCalculator.planEditSession(
            existing = existing,
            existingPauses = existingWithPauses.pauses,
            newSubjectId = newSubjectId,
            newSubTopicId = newSubTopicId,
            newTagIds = newTagIds,
            newStartUtcMs = newStartUtcMs,
            newEndUtcMs = newEndUtcMs,
            newNote = newNote,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
            newFocusFeel = newFocusFeel,
            updateFocusFeel = updateFocusFeel,
        )

        studySessionDao.upsertSessions(plan.allSessions)
        for (session in plan.allSessions) {
            studySessionDao.deletePausesForSession(session.id)
            val clippedPauses = plan.pausesBySessionId[session.id].orEmpty()
            if (clippedPauses.isNotEmpty()) {
                studySessionDao.upsertPauses(clippedPauses)
            }
            studySessionDao.deleteTagsForSession(session.id)
            val tags = plan.tagsBySessionId[session.id].orEmpty()
            if (tags.isNotEmpty()) {
                studySessionDao.upsertSessionTags(tags)
            }
        }

        rollupRebuilder.rebuildDays(
            affectedDayKeys = plan.affectedDayKeys + formerSiblingDays,
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
        )

        plan.allSessions.map { it.id }
    }

    /**
     * Splits an existing session at [splitUtcMs] into two contiguous sessions, partitioning pauses
     * losslessly (including any pause straddling [splitUtcMs]), copying tags to the second half,
     * and rebuilding affected rollups atomically.
     *
     * Returns `(firstSessionId, secondSessionId)`.
     */
    suspend fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): Pair<String, String> = database.withTransaction {
        val existingDetails = studySessionDao.getSessionWithPausesAndTags(sessionId)
            ?: throw IllegalArgumentException("Session not found: $sessionId")
        val existing = existingDetails.session

        val formerSiblingDays = existing.splitGroupId?.let { gid ->
            studySessionDao.getStudyDayKeysForSplitGroups(setOf(gid)).toSet()
        }.orEmpty()

        val plan = SessionEditCalculator.planSplitSession(
            existing = existing,
            existingPauses = existingDetails.pauses,
            existingTagIds = existingDetails.tagIds,
            splitUtcMs = splitUtcMs,
            secondHalfSubjectId = secondHalfSubjectId,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
        )

        studySessionDao.upsertSessions(listOf(plan.firstSession, plan.secondSession))
        studySessionDao.deletePausesForSession(plan.firstSession.id)
        if (plan.firstPauses.isNotEmpty()) {
            studySessionDao.upsertPauses(plan.firstPauses)
        }
        if (plan.secondPauses.isNotEmpty()) {
            studySessionDao.upsertPauses(plan.secondPauses)
        }
        if (plan.secondTags.isNotEmpty()) {
            studySessionDao.upsertSessionTags(plan.secondTags)
        }

        rollupRebuilder.rebuildDays(
            affectedDayKeys = plan.affectedDayKeys + formerSiblingDays,
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
        )

        plan.firstSession.id to plan.secondSession.id
    }

    /**
     * Soft-deletes [sessionId] while preserving its pauses & tags for lossless Undo Snackbar restore,
     * and atomically rebuilds affected rollups. Returns `true` if the session was soft-deleted.
     */
    suspend fun softDeleteSession(
        sessionId: String,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): Boolean = database.withTransaction {
        val existing = studySessionDao.getById(sessionId) ?: return@withTransaction false
        if (existing.deletedAtMs != null) return@withTransaction false

        studySessionDao.softDeleteSession(id = sessionId, deletedAtMs = nowUtcMs)
        rollupRebuilder.rebuildDays(
            affectedDayKeys = setOf(existing.studyDayKey),
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
        )
        true
    }

    /**
     * Restores a soft-deleted session (e.g., from an Undo Snackbar) and atomically rebuilds
     * affected rollups. Returns `true` if the session was restored.
     */
    suspend fun restoreDeletedSession(
        sessionId: String,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): Boolean = database.withTransaction {
        val existing = studySessionDao.getById(sessionId) ?: return@withTransaction false
        if (existing.deletedAtMs == null) return@withTransaction false

        studySessionDao.restoreDeletedSession(id = sessionId, updatedAtMs = nowUtcMs)
        rollupRebuilder.rebuildDays(
            affectedDayKeys = setOf(existing.studyDayKey),
            dayResetMinutes = dayResetMinutes,
            pauseGraceMs = pauseGraceMs,
            nowUtcMs = nowUtcMs,
        )
        true
    }

    /**
     * Atomically updates [StudySessionEntity.focusFeel] on an active finalized session.
     * Returns `true` if a non-deleted session row was updated.
     */
    suspend fun updateSessionFocusFeel(
        sessionId: String,
        focusFeel: FocusFeel?,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): Boolean = database.withTransaction {
        studySessionDao.updateFocusFeel(
            id = sessionId,
            focusFeel = focusFeel?.code,
            updatedAtMs = nowUtcMs,
        ) > 0
    }
}
