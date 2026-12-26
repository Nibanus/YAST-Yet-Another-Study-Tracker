package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.CustomSoundEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomSoundDao {

    @Query("SELECT * FROM custom_sounds ORDER BY created_at_ms DESC, id ASC")
    fun observeAllCustomSounds(): Flow<List<CustomSoundEntity>>

    @Query("SELECT * FROM custom_sounds ORDER BY created_at_ms DESC, id ASC")
    suspend fun getAllCustomSounds(): List<CustomSoundEntity>

    @Query("SELECT * FROM custom_sounds WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomSoundEntity?

    @Upsert
    suspend fun upsert(sound: CustomSoundEntity)

    @Query("DELETE FROM custom_sounds WHERE id = :id")
    suspend fun delete(id: String)
}
