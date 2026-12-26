package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.DailyCheckInEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyCheckInDao {

    @Query("SELECT * FROM daily_checkins WHERE study_day_key = :studyDayKey LIMIT 1")
    fun observeCheckIn(studyDayKey: Int): Flow<DailyCheckInEntity?>

    @Query(
        """
        SELECT * FROM daily_checkins
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    fun observeCheckInsInRange(startDayKey: Int, endDayKey: Int): Flow<List<DailyCheckInEntity>>

    @Query("SELECT * FROM daily_checkins WHERE study_day_key = :studyDayKey LIMIT 1")
    suspend fun getCheckIn(studyDayKey: Int): DailyCheckInEntity?

    @Query(
        """
        SELECT * FROM daily_checkins
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    suspend fun getCheckInsInRange(startDayKey: Int, endDayKey: Int): List<DailyCheckInEntity>

    @Query("SELECT * FROM daily_checkins ORDER BY study_day_key ASC")
    suspend fun getAllCheckIns(): List<DailyCheckInEntity>

    @Upsert
    suspend fun upsert(checkIn: DailyCheckInEntity)

    @Query("DELETE FROM daily_checkins WHERE study_day_key = :studyDayKey")
    suspend fun delete(studyDayKey: Int)
}
