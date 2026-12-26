package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.TodoEntity
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    /**
     * Observes all non-deleted todos scheduled for [studyDayKey]:
     * - One-off todos (`recurrence_mask = 0`) with exact `study_day_key = :studyDayKey`
     * - Recurring todos (`recurrence_mask != 0`) whose 7-bit ISO weekday mask includes
     *   [weekdayBit] and whose optional start anchor `study_day_key` is `NULL` or `<= :studyDayKey`.
     *
     * Never duplicates rows because each primary key is returned at most once directly from `todos`.
     */
    @Query(
        """
        SELECT * FROM todos
        WHERE deleted_at_ms IS NULL
          AND (
            (recurrence_mask = 0 AND study_day_key = :studyDayKey)
            OR (
              recurrence_mask != 0
              AND (recurrence_mask & :weekdayBit) != 0
              AND (study_day_key IS NULL OR study_day_key <= :studyDayKey)
            )
          )
        ORDER BY is_completed ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeTodosForDay(studyDayKey: Int, weekdayBit: Int): Flow<List<TodoEntity>>

    /**
     * Convenience wrapper resolving the ISO weekday bitmask from [dayKey] automatically.
     */
    fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<TodoEntity>> =
        observeTodosForDay(
            studyDayKey = dayKey.value,
            weekdayBit = RecurrenceMask.bitForDay(dayKey),
        )

    /**
     * Observes strictly non-recurring, incomplete todos targeted to [yesterdayKey] for the
     * explicit *"Yesterday's Unfinished"* rollover tray (never silently cloned).
     */
    @Query(
        """
        SELECT * FROM todos
        WHERE deleted_at_ms IS NULL
          AND recurrence_mask = 0
          AND is_completed = 0
          AND study_day_key = :yesterdayKey
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeYesterdayUnfinishedTodos(yesterdayKey: Int): Flow<List<TodoEntity>>

    @Query(
        """
        SELECT * FROM todos
        WHERE study_day_key IS NULL AND recurrence_mask = 0 AND deleted_at_ms IS NULL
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

    @Query(
        """
        SELECT * FROM todos
        WHERE deleted_at_ms IS NULL
        ORDER BY study_day_key ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getAllActiveTodos(): List<TodoEntity>

    @Query("SELECT * FROM todos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TodoEntity?

    @Upsert
    suspend fun upsertTodo(todo: TodoEntity)

    @Query(
        """
        UPDATE todos
        SET is_completed = :isCompleted,
            completed_at_ms = :completedAtMs,
            updated_at_ms = :updatedAtMs
        WHERE id = :id
        """,
    )
    suspend fun setTodoCompleted(
        id: String,
        isCompleted: Boolean,
        completedAtMs: Long?,
        updatedAtMs: Long,
    )

    @Query(
        """
        UPDATE todos
        SET study_day_key = :targetDayKey,
            updated_at_ms = :updatedAtMs
        WHERE id IN (:ids)
          AND deleted_at_ms IS NULL
          AND recurrence_mask = 0
        """,
    )
    suspend fun updateTargetDayForIds(
        ids: List<String>,
        targetDayKey: Int,
        updatedAtMs: Long,
    )

    /**
     * Atomically rolls over one-off todos to [targetDayKey] by updating `study_day_key` in place.
     * Never clones rows and ignores recurring todos.
     */
    @Transaction
    suspend fun moveTodosToDay(
        ids: List<String>,
        targetDayKey: Int,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (ids.isEmpty()) return
        ids.chunked(500).forEach { chunk ->
            updateTargetDayForIds(
                ids = chunk,
                targetDayKey = targetDayKey,
                updatedAtMs = updatedAtMs,
            )
        }
    }

    @Query(
        """
        UPDATE todos
        SET deleted_at_ms = :deletedAtMs,
            updated_at_ms = :deletedAtMs
        WHERE id IN (:ids) AND deleted_at_ms IS NULL
        """,
    )
    suspend fun softDeleteByIds(ids: List<String>, deletedAtMs: Long)

    /**
     * Atomically soft-deletes dismissed unfinished todos.
     */
    @Transaction
    suspend fun dismissTodos(
        ids: List<String>,
        deletedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (ids.isEmpty()) return
        ids.chunked(500).forEach { chunk ->
            softDeleteByIds(ids = chunk, deletedAtMs = deletedAtMs)
        }
    }

    @Query("UPDATE todos SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun deleteTodo(id: String, deletedAtMs: Long = System.currentTimeMillis())
}
