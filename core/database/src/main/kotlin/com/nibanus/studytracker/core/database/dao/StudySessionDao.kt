package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StudySessionDao {

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE study_day_key = :studyDayKey AND deleted_at_ms IS NULL
        ORDER BY start_utc_ms ASC
        """,
    )
    fun observeSessionsForDay(studyDayKey: Int): Flow<List<StudySessionEntity>>

    @Transaction
    @Query(
        """
        SELECT * FROM study_sessions
        WHERE study_day_key = :studyDayKey AND deleted_at_ms IS NULL
        ORDER BY start_utc_ms ASC
        """,
    )
    fun observeSessionsWithPausesAndTagsForDay(studyDayKey: Int): Flow<List<StudySessionWithPausesAndTags>>

    @Transaction
    @Query("SELECT * FROM study_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionWithPauses(sessionId: String): StudySessionWithPauses?

    @Transaction
    @Query("SELECT * FROM study_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionWithPausesAndTags(sessionId: String): StudySessionWithPausesAndTags?

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey AND deleted_at_ms IS NULL
        ORDER BY study_day_key ASC, start_utc_ms ASC
        """,
    )
    fun observeSessionsInRange(startDayKey: Int, endDayKey: Int): Flow<List<StudySessionEntity>>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey AND deleted_at_ms IS NULL
        ORDER BY study_day_key ASC, start_utc_ms ASC
        """,
    )
    suspend fun getSessionsInRange(startDayKey: Int, endDayKey: Int): List<StudySessionEntity>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE deleted_at_ms IS NULL
        ORDER BY start_utc_ms DESC, id DESC
        LIMIT :limit
        """,
    )
    fun observeRecentSessions(limit: Int): Flow<List<StudySessionEntity>>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE study_day_key IN (:studyDayKeys) AND deleted_at_ms IS NULL
        ORDER BY start_utc_ms ASC
        """,
    )
    suspend fun getSessionsForDays(studyDayKeys: Set<Int>): List<StudySessionEntity>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE deleted_at_ms IS NULL
        ORDER BY start_utc_ms ASC
        """,
    )
    suspend fun getAllActiveSessions(): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StudySessionEntity?

    @Query(
        """
        SELECT DISTINCT split_group_id FROM study_sessions
        WHERE study_day_key IN (:studyDayKeys) AND split_group_id IS NOT NULL
        """,
    )
    suspend fun getSplitGroupIdsForDays(studyDayKeys: Set<Int>): List<String>

    @Query(
        """
        SELECT DISTINCT study_day_key FROM study_sessions
        WHERE split_group_id IN (:splitGroupIds)
        """,
    )
    suspend fun getStudyDayKeysForSplitGroups(splitGroupIds: Set<String>): List<Int>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE split_group_id IN (:splitGroupIds) AND deleted_at_ms IS NULL
        ORDER BY start_utc_ms ASC
        """,
    )
    suspend fun getSessionsBySplitGroupIds(splitGroupIds: Set<String>): List<StudySessionEntity>

    @Upsert
    suspend fun upsertSession(session: StudySessionEntity)

    @Upsert
    suspend fun upsertSessions(sessions: List<StudySessionEntity>)

    @Query("UPDATE study_sessions SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteSession(id: String, deletedAtMs: Long)

    @Query("UPDATE study_sessions SET deleted_at_ms = NULL, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun restoreDeletedSession(id: String, updatedAtMs: Long)

    @Query("UPDATE study_sessions SET focus_feel = :focusFeel, updated_at_ms = :updatedAtMs WHERE id = :id AND deleted_at_ms IS NULL")
    suspend fun updateFocusFeel(id: String, focusFeel: Int?, updatedAtMs: Long): Int

    // Session pauses

    @Query(
        """
        SELECT * FROM session_pauses
        WHERE session_id = :sessionId
        ORDER BY pause_start_utc_ms ASC
        """,
    )
    suspend fun getPausesForSession(sessionId: String): List<SessionPauseEntity>

    @Query(
        """
        SELECT * FROM session_pauses
        WHERE session_id IN (:sessionIds)
        ORDER BY session_id ASC, pause_start_utc_ms ASC
        """,
    )
    suspend fun getPausesForSessions(sessionIds: Set<String>): List<SessionPauseEntity>

    @Query("SELECT * FROM session_pauses ORDER BY session_id ASC, pause_start_utc_ms ASC")
    suspend fun getAllPauses(): List<SessionPauseEntity>

    @Upsert
    suspend fun upsertPauses(pauses: List<SessionPauseEntity>)

    @Query("DELETE FROM session_pauses WHERE session_id = :sessionId")
    suspend fun deletePausesForSession(sessionId: String)

    // Session tags

    @Query("SELECT tag_id FROM session_tags WHERE session_id = :sessionId")
    suspend fun getTagIdsForSession(sessionId: String): List<String>

    @Upsert
    suspend fun upsertSessionTags(tags: List<SessionTagEntity>)

    @Query("DELETE FROM session_tags WHERE session_id = :sessionId")
    suspend fun deleteTagsForSession(sessionId: String)
}
