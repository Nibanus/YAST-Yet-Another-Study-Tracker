package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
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

    @Query(
        """
        SELECT * FROM subjects
        WHERE deleted_at_ms IS NULL
        ORDER BY is_archived ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getAllSubjects(): List<SubjectEntity>

    @Query(
        """
        SELECT * FROM sub_topics
        WHERE deleted_at_ms IS NULL
        ORDER BY subject_id ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getAllSubTopics(): List<SubTopicEntity>

    @Query(
        """
        SELECT * FROM tags
        WHERE deleted_at_ms IS NULL
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getAllTags(): List<TagEntity>

    @Query("SELECT * FROM session_tags ORDER BY session_id ASC, tag_id ASC")
    suspend fun getAllSessionTags(): List<SessionTagEntity>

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

    @Transaction
    suspend fun reorderSubjects(orderedIds: List<String>, updatedAtMs: Long = System.currentTimeMillis()) {
        orderedIds.forEachIndexed { index, subjectId ->
            updateSortOrder(id = subjectId, sortOrder = index, updatedAtMs = updatedAtMs)
        }
    }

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

    @Query(
        """
        SELECT * FROM sub_topics
        WHERE subject_id = :subjectId AND deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    suspend fun getSubTopicsForSubject(subjectId: String): List<SubTopicEntity>

    @Query(
        """
        SELECT * FROM sub_topics
        WHERE deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY subject_id ASC, sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeAllActiveSubTopics(): Flow<List<SubTopicEntity>>

    @Query("SELECT * FROM sub_topics WHERE id = :id LIMIT 1")
    suspend fun getSubTopicById(id: String): SubTopicEntity?

    @Upsert
    suspend fun upsertSubTopic(subTopic: SubTopicEntity)

    @Query("UPDATE sub_topics SET is_archived = :isArchived, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun setSubTopicArchived(id: String, isArchived: Boolean, updatedAtMs: Long)

    suspend fun archiveSubTopic(id: String, updatedAtMs: Long = System.currentTimeMillis()) {
        setSubTopicArchived(id = id, isArchived = true, updatedAtMs = updatedAtMs)
    }

    @Query("UPDATE sub_topics SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteSubTopic(id: String, deletedAtMs: Long)

    // Cross-cutting tags & session tag associations

    @Query(
        """
        SELECT * FROM tags
        WHERE deleted_at_ms IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, created_at_ms ASC
        """,
    )
    fun observeActiveTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE id = :id LIMIT 1")
    suspend fun getTagById(id: String): TagEntity?

    @Upsert
    suspend fun upsertTag(tag: TagEntity)

    @Query("UPDATE tags SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs WHERE id = :id")
    suspend fun softDeleteTag(id: String, deletedAtMs: Long)

    @Query("DELETE FROM session_tags WHERE tag_id = :tagId")
    suspend fun deleteSessionTagsForTag(tagId: String)

    @Transaction
    suspend fun deleteTag(id: String, deletedAtMs: Long = System.currentTimeMillis()) {
        deleteSessionTagsForTag(id)
        softDeleteTag(id = id, deletedAtMs = deletedAtMs)
    }

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN session_tags st ON t.id = st.tag_id
        WHERE st.session_id = :sessionId AND t.deleted_at_ms IS NULL
        ORDER BY t.sort_order ASC, t.created_at_ms ASC
        """,
    )
    fun observeTagsForSession(sessionId: String): Flow<List<TagEntity>>

    @Upsert
    suspend fun upsertSessionTags(tags: List<SessionTagEntity>)

    @Query("DELETE FROM session_tags WHERE session_id = :sessionId")
    suspend fun deleteSessionTagsForSession(sessionId: String)

    @Transaction
    suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) {
        deleteSessionTagsForSession(sessionId)
        val distinct = tagIds.distinct()
        if (distinct.isNotEmpty()) {
            upsertSessionTags(
                distinct.map { tagId -> SessionTagEntity(sessionId = sessionId, tagId = tagId) },
            )
        }
    }
}
