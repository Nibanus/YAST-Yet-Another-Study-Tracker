package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.HabitEntity
import com.nibanus.studytracker.core.database.entity.HabitLogEntity
import com.nibanus.studytracker.core.model.habit.HabitCalculator
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitDao {

    @Query(
        """
        SELECT * FROM habits
        WHERE is_archived = 0 AND deleted_at_ms IS NULL
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeActiveHabits(): Flow<List<HabitEntity>>

    @Query(
        """
        SELECT * FROM habits
        WHERE is_archived = 1 AND deleted_at_ms IS NULL
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeArchivedHabits(): Flow<List<HabitEntity>>

    @Query(
        """
        SELECT * FROM habits
        WHERE deleted_at_ms IS NULL
        ORDER BY is_archived ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getAllNonDeletedHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id AND deleted_at_ms IS NULL LIMIT 1")
    suspend fun getHabitById(id: String): HabitEntity?

    @Upsert
    suspend fun upsertHabit(habit: HabitEntity)

    @Query(
        """
        UPDATE habits
        SET is_archived = :isArchived,
            updated_at_ms = :updatedAtMs
        WHERE id = :id
        """,
    )
    suspend fun setArchived(
        id: String,
        isArchived: Boolean,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE habits
        SET deleted_at_ms = :deletedAtMs,
            updated_at_ms = :deletedAtMs
        WHERE id = :id
        """,
    )
    suspend fun softDeleteHabit(
        id: String,
        deletedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        SELECT * FROM habit_logs
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, habit_id ASC
        """,
    )
    fun observeLogsInRange(startDayKey: Int, endDayKey: Int): Flow<List<HabitLogEntity>>

    @Query(
        """
        SELECT * FROM habit_logs
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, habit_id ASC
        """,
    )
    suspend fun getLogsInRange(startDayKey: Int, endDayKey: Int): List<HabitLogEntity>

    @Query("SELECT * FROM habit_logs ORDER BY study_day_key ASC, habit_id ASC")
    suspend fun getAllLogs(): List<HabitLogEntity>

    @Query(
        """
        SELECT * FROM habit_logs
        WHERE habit_id = :habitId AND study_day_key = :studyDayKey
        LIMIT 1
        """,
    )
    suspend fun getLog(habitId: String, studyDayKey: Int): HabitLogEntity?

    @Upsert
    suspend fun upsertLog(log: HabitLogEntity)

    @Query("DELETE FROM habit_logs WHERE habit_id = :habitId AND study_day_key = :studyDayKey")
    suspend fun deleteLog(habitId: String, studyDayKey: Int)

    /**
     * Atomically toggles (boolean `dailyTargetCount == 1`) or increments (multi-count
     * `dailyTargetCount > 1`, wrapping back to `0` after reaching target) a habit's log for
     * [dayKey], preserving any attached note and returning the resulting count.
     */
    @Transaction
    suspend fun toggleOrIncrementHabitLog(
        habitId: String,
        dayKey: Int,
        dailyTargetCount: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val existing = getLog(habitId = habitId, studyDayKey = dayKey)
        val currentCount = existing?.completedCount ?: 0
        val nextCount = HabitCalculator.nextCountOnTap(
            currentCount = currentCount,
            dailyTargetCount = dailyTargetCount,
        )
        if (nextCount <= 0) {
            deleteLog(habitId = habitId, studyDayKey = dayKey)
        } else {
            upsertLog(
                HabitLogEntity(
                    habitId = habitId,
                    studyDayKey = dayKey,
                    completedCount = nextCount,
                    note = existing?.note,
                    updatedAtMs = nowMs,
                ),
            )
        }
        return nextCount
    }
}
