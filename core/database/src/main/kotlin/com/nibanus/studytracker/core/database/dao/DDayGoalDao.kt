package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.DDayGoalEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalSubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DDayGoalDao {

    @Transaction
    @Query(
        """
        SELECT * FROM dday_goals
        WHERE deleted_at_ms IS NULL
        ORDER BY is_pinned DESC, target_date_key ASC, sort_order ASC
        """,
    )
    fun observeActiveGoalsWithSubjects(): Flow<List<DDayGoalWithSubjects>>

    @Transaction
    @Query(
        """
        SELECT * FROM dday_goals
        WHERE deleted_at_ms IS NULL
        ORDER BY is_pinned DESC, target_date_key ASC, sort_order ASC
        """,
    )
    suspend fun getAllActiveGoalsWithSubjects(): List<DDayGoalWithSubjects>

    @Transaction
    @Query(
        """
        SELECT * FROM dday_goals
        WHERE is_pinned = 1 AND deleted_at_ms IS NULL
        ORDER BY target_date_key ASC, sort_order ASC
        LIMIT 1
        """,
    )
    fun observePinnedGoalWithSubjects(): Flow<DDayGoalWithSubjects?>

    @Query(
        """
        SELECT * FROM dday_goals
        WHERE deleted_at_ms IS NULL
        ORDER BY is_pinned DESC, target_date_key ASC, sort_order ASC
        """,
    )
    fun observeGoals(): Flow<List<DDayGoalEntity>>

    @Query(
        """
        SELECT * FROM dday_goals
        WHERE is_pinned = 1 AND deleted_at_ms IS NULL
        ORDER BY target_date_key ASC, sort_order ASC
        """,
    )
    fun observePinnedGoals(): Flow<List<DDayGoalEntity>>

    @Query("SELECT * FROM dday_goals WHERE id = :id AND deleted_at_ms IS NULL LIMIT 1")
    suspend fun getById(id: String): DDayGoalEntity?

    @Query("SELECT subject_id FROM dday_goal_subjects WHERE goal_id = :goalId")
    suspend fun getSubjectIdsForGoal(goalId: String): List<String>

    @Query("SELECT subject_id FROM dday_goal_subjects WHERE goal_id = :goalId")
    fun observeSubjectIdsForGoal(goalId: String): Flow<List<String>>

    @Upsert
    suspend fun upsertGoal(goal: DDayGoalEntity)

    @Upsert
    suspend fun upsertGoalSubjects(links: List<DDayGoalSubjectEntity>)

    @Query("DELETE FROM dday_goal_subjects WHERE goal_id = :goalId")
    suspend fun deleteGoalSubjects(goalId: String)

    @Query("UPDATE dday_goals SET is_pinned = 0, updated_at_ms = :updatedAtMs WHERE is_pinned = 1 AND deleted_at_ms IS NULL")
    suspend fun clearAllPinned(updatedAtMs: Long)

    @Query("UPDATE dday_goals SET is_pinned = :pinned, updated_at_ms = :updatedAtMs WHERE id = :goalId AND deleted_at_ms IS NULL")
    suspend fun updatePinnedFlag(goalId: String, pinned: Boolean, updatedAtMs: Long)

    @Transaction
    suspend fun upsertGoalWithSubjects(goal: DDayGoalEntity, subjectIds: Set<String>) {
        if (goal.isPinned) {
            clearAllPinned(updatedAtMs = goal.updatedAtMs)
        }
        upsertGoal(goal)
        deleteGoalSubjects(goal.id)
        if (subjectIds.isNotEmpty()) {
            upsertGoalSubjects(
                subjectIds.map { subjectId ->
                    DDayGoalSubjectEntity(goalId = goal.id, subjectId = subjectId)
                },
            )
        }
    }

    @Transaction
    suspend fun setPinnedGoal(
        goalId: String,
        pinned: Boolean,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (pinned) {
            clearAllPinned(updatedAtMs = updatedAtMs)
        }
        updatePinnedFlag(goalId = goalId, pinned = pinned, updatedAtMs = updatedAtMs)
    }

    @Query(
        """
        UPDATE dday_goals
        SET is_pinned = 0,
            deleted_at_ms = :deletedAtMs,
            updated_at_ms = :deletedAtMs
        WHERE id = :goalId
        """,
    )
    suspend fun softDeleteGoal(goalId: String, deletedAtMs: Long = System.currentTimeMillis())
}
