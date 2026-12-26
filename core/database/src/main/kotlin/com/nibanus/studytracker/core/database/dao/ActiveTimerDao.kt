package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.ActiveSessionPauseEntity
import com.nibanus.studytracker.core.database.entity.ActiveTimerStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ActiveTimerDao {

    @Query("SELECT * FROM active_timer_state WHERE id = 1 LIMIT 1")
    fun observeActiveTimer(): Flow<ActiveTimerStateEntity?>

    @Query("SELECT * FROM active_timer_state WHERE id = 1 LIMIT 1")
    suspend fun getActiveTimer(): ActiveTimerStateEntity?

    @Upsert
    suspend fun upsertActiveTimer(state: ActiveTimerStateEntity)

    @Query(
        """
        UPDATE active_timer_state
        SET last_checkpoint_utc_ms = :lastCheckpointUtcMs,
            last_checkpoint_elapsed_ms = :lastCheckpointElapsedMs,
            current_block_ms = :currentBlockMs,
            longest_block_ms = :longestBlockMs
        WHERE id = 1
        """,
    )
    suspend fun updateCheckpoint(
        lastCheckpointUtcMs: Long,
        lastCheckpointElapsedMs: Long,
        currentBlockMs: Long,
        longestBlockMs: Long,
    )

    @Query("UPDATE active_timer_state SET shutdown_detected_utc_ms = :shutdownUtcMs WHERE id = 1")
    suspend fun markShutdownDetected(shutdownUtcMs: Long)

    @Query("DELETE FROM active_timer_state")
    suspend fun clearActiveTimer()

    // Active session pause buffer

    @Query(
        """
        SELECT * FROM active_session_pauses
        WHERE session_id = :sessionId
        ORDER BY pause_start_utc_ms ASC
        """,
    )
    fun observeActivePauses(sessionId: String): Flow<List<ActiveSessionPauseEntity>>

    @Query(
        """
        SELECT * FROM active_session_pauses
        WHERE session_id = :sessionId
        ORDER BY pause_start_utc_ms ASC
        """,
    )
    suspend fun getActivePauses(sessionId: String): List<ActiveSessionPauseEntity>

    @Query(
        """
        SELECT * FROM active_session_pauses
        WHERE session_id = :sessionId AND pause_end_utc_ms IS NULL
        ORDER BY pause_start_utc_ms DESC
        LIMIT 1
        """,
    )
    suspend fun getOpenPause(sessionId: String): ActiveSessionPauseEntity?

    @Upsert
    suspend fun upsertActivePause(pause: ActiveSessionPauseEntity)

    @Query(
        """
        UPDATE active_session_pauses
        SET pause_end_utc_ms = :pauseEndUtcMs
        WHERE session_id = :sessionId AND pause_end_utc_ms IS NULL
        """,
    )
    suspend fun closeOpenPause(sessionId: String, pauseEndUtcMs: Long)

    @Query("DELETE FROM active_session_pauses WHERE session_id = :sessionId")
    suspend fun clearActivePausesForSession(sessionId: String)

    @Query("DELETE FROM active_session_pauses")
    suspend fun clearActivePauses()
}
