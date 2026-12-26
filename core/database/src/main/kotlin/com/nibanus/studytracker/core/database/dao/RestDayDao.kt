package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.RestDayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RestDayDao {

    @Query("SELECT * FROM rest_days WHERE study_day_key = :studyDayKey LIMIT 1")
    fun observeRestDay(studyDayKey: Int): Flow<RestDayEntity?>

    @Query(
        """
        SELECT * FROM rest_days
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    fun observeRestDaysInRange(startDayKey: Int, endDayKey: Int): Flow<List<RestDayEntity>>

    @Query("SELECT * FROM rest_days WHERE study_day_key = :studyDayKey LIMIT 1")
    suspend fun getRestDay(studyDayKey: Int): RestDayEntity?

    @Query(
        """
        SELECT study_day_key FROM rest_days
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    suspend fun getRestDayKeysInRange(startDayKey: Int, endDayKey: Int): List<Int>

    @Query("SELECT * FROM rest_days ORDER BY study_day_key ASC")
    suspend fun getAllRestDays(): List<RestDayEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM rest_days WHERE study_day_key = :studyDayKey)")
    suspend fun isRestDay(studyDayKey: Int): Boolean

    @Upsert
    suspend fun upsert(restDay: RestDayEntity)

    @Query("DELETE FROM rest_days WHERE study_day_key = :studyDayKey")
    suspend fun delete(studyDayKey: Int)

    /**
     * Atomically toggles rest-day state for [studyDayKey].
     * Returns `true` if [studyDayKey] is now marked as a Rest Day, `false` if cleared.
     */
    @Transaction
    suspend fun toggleRestDay(
        studyDayKey: Int,
        note: String? = null,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): Boolean {
        return if (isRestDay(studyDayKey)) {
            delete(studyDayKey)
            false
        } else {
            upsert(
                RestDayEntity(
                    studyDayKey = studyDayKey,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    createdAtMs = nowUtcMs,
                ),
            )
            true
        }
    }
}
