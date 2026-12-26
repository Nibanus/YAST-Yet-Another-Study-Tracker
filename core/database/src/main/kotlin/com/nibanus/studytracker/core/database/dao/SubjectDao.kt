package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.SubTopicEntity
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import com.nibanus.studytracker.core.database.entity.TagEntity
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

    @Query(
        """
        SELECT * FROM subjects
        WHERE deleted_at_ms IS NULL
        ORDER BY is_archived ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeAllSubjects(): Flow<List<SubjectEntity>>

    @Query(
        """
        SELECT * FROM subjects
        WHERE deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getActiveSubjects(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SubjectEntity?

    @Query("SELECT * FROM subjects WHERE id = :id AND deleted_at_ms IS NULL LIMIT 1")
    fun observeById(id: String): Flow<SubjectEntity?>

    @Query("SELECT COUNT(*) FROM subjects WHERE deleted_at_ms IS NULL")
    suspend fun countNonDeleted(): Int

    @Query("SELECT COUNT(*) FROM subjects")
    suspend fun countAll(): Int

    @Upsert
    suspend fun upsert(subject: SubjectEntity)

    @Upsert
    suspend fun upsertAll(subjects: List<SubjectEntity>)

    @Query("UPDATE subjects SET sort_order = :sortOrder, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int, updatedAtMs: Long)

    @Query("UPDATE subjects SET is_archived = :isArchived, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun setArchived(id: String, isArchived: Boolean, updatedAtMs: Long)

    @Query("UPDATE subjects SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDelete(id: String, deletedAtMs: Long)

    // Sub-topics (1-level children of subjects)

    @Query(
        """
        SELECT * FROM sub_topics
        WHERE subject_id = :subjectId AND deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopicEntity>>

    @Upsert
    suspend fun upsertSubTopic(subTopic: SubTopicEntity)

    @Query("UPDATE sub_topics SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteSubTopic(id: String, deletedAtMs: Long)

    // Cross-cutting tags

    @Query(
        """
        SELECT * FROM tags
        WHERE deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeActiveTags(): Flow<List<TagEntity>>

    @Upsert
    suspend fun upsertTag(tag: TagEntity)

    @Query("UPDATE tags SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteTag(id: String, deletedAtMs: Long)
}
