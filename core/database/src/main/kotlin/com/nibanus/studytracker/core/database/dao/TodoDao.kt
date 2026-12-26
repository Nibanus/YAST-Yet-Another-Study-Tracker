package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.TodoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    @Query(
        """
        SELECT * FROM todos
        WHERE study_day_key = :studyDayKey AND deleted_at_ms IS NULL
        ORDER BY is_completed ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeTodosForDay(studyDayKey: Int): Flow<List<TodoEntity>>

    @Query(
        """
        SELECT * FROM todos
        WHERE study_day_key IS NULL AND deleted_at_ms IS NULL
        ORDER BY is_completed ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeBacklogTodos(): Flow<List<TodoEntity>>

    @Query(
        """
        SELECT * FROM todos
        WHERE deleted_at_ms IS NULL
        ORDER BY is_completed ASC, study_day_key ASC, sort_order ASC
        """,
    )
    fun observeAllActiveTodos(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TodoEntity?

    @Upsert
    suspend fun upsert(todo: TodoEntity)

    @Query(
        """
        UPDATE todos
        SET is_completed = :isCompleted,
            completed_at_ms = :completedAtMs,
            updated_at_ms = :updatedAtMs
        WHERE id = :id
        """,
    )
    suspend fun setCompleted(
        id: String,
        isCompleted: Boolean,
        completedAtMs: Long?,
        updatedAtMs: Long,
    )

    @Query("UPDATE todos SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDelete(id: String, deletedAtMs: Long)
}
