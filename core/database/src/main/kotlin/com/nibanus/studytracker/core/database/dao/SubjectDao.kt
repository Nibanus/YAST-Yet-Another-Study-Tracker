package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query(
        """
        SELECT * FROM subjects
        WHERE deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeActiveSubjects(): Flow<List<SubjectEntity>>

    @Upsert
    suspend fun upsert(subject: SubjectEntity)
}
