package com.nibanus.studytracker.core.timer

import androidx.room.withTransaction
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.ActiveTimerDao
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.entity.ActiveSessionPauseEntity
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.database.rollup.RollupRebuilder
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.UserPreferences
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Production Room WAL implementation of [TimerPersistencePort].
 * Every multi-table mutation executes atomically inside `database.withTransaction`.
 */
@Singleton
class RoomTimerPersistencePort @Inject constructor(
    private val database: StudyTrackerDatabase,
    private val activeTimerDao: ActiveTimerDao,
    private val studySessionDao: StudySessionDao,
    private val subjectDao: SubjectDao,
    private val rollupRebuilder: RollupRebuilder,
    private val userPreferencesRepository: UserPreferencesRepository,
) : TimerPersistencePort {

    override suspend fun getUserPreferences(): UserPreferences =
        userPreferencesRepository.preferences.first()

    override suspend fun setLastStudiedSubjectId(subjectId: String?) {
        userPreferencesRepository.setLastStudiedSubjectId(subjectId)
    }

    override suspend fun getSubject(subjectId: String): Subject? =
        subjectDao.getById(subjectId)?.toModel()

    override suspend fun loadActiveTimer(): ActiveTimerSnapshot? = database.withTransaction {
        val stateEntity = activeTimerDao.getActiveTimer() ?: return@withTransaction null
        val state = stateEntity.toModel()
        val pauseEntities = activeTimerDao.getActivePauses(state.sessionId)
        val pauses = pauseEntities.map { entity ->
            ActivePauseRecord(
                id = entity.id,
                sessionId = entity.sessionId,
                pauseStartUtcMs = entity.pauseStartUtcMs,
                pauseEndUtcMs = entity.pauseEndUtcMs,
                reason = runCatching { PauseReason.valueOf(entity.reason) }
                    .getOrDefault(PauseReason.USER_MANUAL),
            )
        }
        ActiveTimerSnapshot(state = state, pauses = pauses)
    }

    override suspend fun saveActiveTimer(
        state: ActiveTimerState,
        pauses: List<ActivePauseRecord>,
    ) {
        database.withTransaction {
            replaceActiveTimerInTx(ActiveTimerSnapshot(state = state, pauses = pauses))
        }
    }

    override suspend fun updateActiveCheckpoint(
        lastCheckpointUtcMs: Long,
        lastCheckpointElapsedMs: Long,
        currentBlockMs: Long,
        longestBlockMs: Long,
    ) {
        activeTimerDao.updateCheckpoint(
            lastCheckpointUtcMs = lastCheckpointUtcMs,
            lastCheckpointElapsedMs = lastCheckpointElapsedMs,
            currentBlockMs = currentBlockMs,
            longestBlockMs = longestBlockMs,
        )
    }

    override suspend fun markShutdownDetected(shutdownUtcMs: Long) {
        activeTimerDao.markShutdownDetected(shutdownUtcMs)
    }

    override suspend fun clearActiveTimer() {
        database.withTransaction {
            activeTimerDao.clearActiveTimer()
            activeTimerDao.clearActivePauses()
        }
    }

    override suspend fun commitFinalizedSessions(
        sessions: List<StudySession>,
        pauses: List<SessionPause>,
        tagIdsBySessionId: Map<String, List<String>>,
        affectedDayKeys: Set<Int>,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
        clearActiveTimer: Boolean,
        nextActiveTimer: ActiveTimerSnapshot?,
    ) {
        database.withTransaction {
            if (sessions.isNotEmpty()) {
                studySessionDao.upsertSessions(sessions.map { it.toEntity() })
            }
            if (pauses.isNotEmpty()) {
                studySessionDao.upsertPauses(pauses.map { it.toEntity() })
            }
            val tagEntities = tagIdsBySessionId.flatMap { (sessionId, tagIds) ->
                tagIds.distinct().map { tagId -> SessionTagEntity(sessionId = sessionId, tagId = tagId) }
            }
            if (tagEntities.isNotEmpty()) {
                studySessionDao.upsertSessionTags(tagEntities)
            }

            when {
                nextActiveTimer != null -> replaceActiveTimerInTx(nextActiveTimer)
                clearActiveTimer -> {
                    activeTimerDao.clearActiveTimer()
                    activeTimerDao.clearActivePauses()
                }
            }

            if (affectedDayKeys.isNotEmpty()) {
                rollupRebuilder.rebuildDays(
                    affectedDayKeys = affectedDayKeys,
                    dayResetMinutes = dayResetMinutes,
                    pauseGraceMs = pauseGraceMs,
                    nowUtcMs = nowUtcMs,
                )
            }
        }
    }

    override suspend fun rollbackSessionsAndRestoreActive(
        sessionIdsToRollback: List<String>,
        affectedDayKeys: Set<Int>,
        restoredActiveTimer: ActiveTimerSnapshot,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
    ) {
        database.withTransaction {
            for (sessionId in sessionIdsToRollback) {
                studySessionDao.softDeleteSession(id = sessionId, deletedAtMs = nowUtcMs)
                studySessionDao.deletePausesForSession(sessionId)
                studySessionDao.deleteTagsForSession(sessionId)
            }

            replaceActiveTimerInTx(restoredActiveTimer)

            if (affectedDayKeys.isNotEmpty()) {
                rollupRebuilder.rebuildDays(
                    affectedDayKeys = affectedDayKeys,
                    dayResetMinutes = dayResetMinutes,
                    pauseGraceMs = pauseGraceMs,
                    nowUtcMs = nowUtcMs,
                )
            }
        }
    }

    private suspend fun replaceActiveTimerInTx(snapshot: ActiveTimerSnapshot) {
        activeTimerDao.upsertActiveTimer(snapshot.state.toEntity())
        activeTimerDao.clearActivePauses()
        for (pause in snapshot.pauses) {
            activeTimerDao.upsertActivePause(
                ActiveSessionPauseEntity(
                    id = pause.id,
                    sessionId = pause.sessionId,
                    pauseStartUtcMs = pause.pauseStartUtcMs,
                    pauseEndUtcMs = pause.pauseEndUtcMs,
                    reason = pause.reason.name,
                ),
            )
        }
    }
}
