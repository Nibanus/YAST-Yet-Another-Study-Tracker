package com.nibanus.studytracker.core.timer

import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.UserPreferences

/**
 * In-flight pause interval buffered for the active session prior to finalization.
 */
data class ActivePauseRecord(
    val id: String,
    val sessionId: String,
    val pauseStartUtcMs: Long,
    val pauseEndUtcMs: Long?,
    val reason: PauseReason = PauseReason.USER_MANUAL,
)

/**
 * Combined durable checkpoint of the active timer singleton and its buffered pause records.
 */
data class ActiveTimerSnapshot(
    val state: ActiveTimerState,
    val pauses: List<ActivePauseRecord>,
)

/**
 * Persistence boundary abstracting Room WAL DAOs, [com.nibanus.studytracker.core.database.rollup.RollupRebuilder],
 * and [com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository] so [TimerEngine]
 * is 100% deterministic in pure JVM unit tests while committing atomically to SQLite WAL in production.
 */
interface TimerPersistencePort {

    suspend fun getUserPreferences(): UserPreferences

    suspend fun setLastStudiedSubjectId(subjectId: String?)

    suspend fun getSubject(subjectId: String): Subject?

    suspend fun loadActiveTimer(): ActiveTimerSnapshot?

    suspend fun saveActiveTimer(state: ActiveTimerState, pauses: List<ActivePauseRecord>)

    suspend fun updateActiveCheckpoint(
        lastCheckpointUtcMs: Long,
        lastCheckpointElapsedMs: Long,
        currentBlockMs: Long,
        longestBlockMs: Long,
    )

    suspend fun markShutdownDetected(shutdownUtcMs: Long)

    suspend fun clearActiveTimer()

    /**
     * Atomically commits finalized [sessions], their [pauses] and [tagIdsBySessionId], updates or
     * clears `active_timer_state`, and rebuilds materialized rollups for [affectedDayKeys].
     */
    suspend fun commitFinalizedSessions(
        sessions: List<StudySession>,
        pauses: List<SessionPause>,
        tagIdsBySessionId: Map<String, List<String>>,
        affectedDayKeys: Set<Int>,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
        clearActiveTimer: Boolean = true,
        nextActiveTimer: ActiveTimerSnapshot? = null,
    )

    /**
     * Atomically rolls back sessions committed during a subject switch (soft-deleting them and
     * rebuilding [affectedDayKeys]) while restoring [restoredActiveTimer] as the live checkpoint.
     */
    suspend fun rollbackSessionsAndRestoreActive(
        sessionIdsToRollback: List<String>,
        affectedDayKeys: Set<Int>,
        restoredActiveTimer: ActiveTimerSnapshot,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
    )
}
