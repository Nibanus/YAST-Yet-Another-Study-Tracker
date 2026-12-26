package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.DDayGoalEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalSubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DDayGoalDao {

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

    @Query("UPDATE dday_goals SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteGoal(id: String, deletedAtMs: Long)
}
