package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.RestDayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RestDayDao {

    @Query(
        """
        SELECT * FROM rest_days
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    fun observeRestDaysInRange(startDayKey: Int, endDayKey: Int): Flow<List<RestDayEntity>>

    @Query(
        """
        SELECT study_day_key FROM rest_days
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    suspend fun getRestDayKeysInRange(startDayKey: Int, endDayKey: Int): List<Int>

    @Query("SELECT EXISTS(SELECT 1 FROM rest_days WHERE study_day_key = :studyDayKey)")
    suspend fun isRestDay(studyDayKey: Int): Boolean

    @Upsert
    suspend fun upsert(restDay: RestDayEntity)

    @Query("DELETE FROM rest_days WHERE study_day_key = :studyDayKey")
    suspend fun delete(studyDayKey: Int)
}
