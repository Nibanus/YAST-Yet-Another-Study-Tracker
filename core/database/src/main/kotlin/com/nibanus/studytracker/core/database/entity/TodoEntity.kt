package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "todos",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = SubTopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["sub_topic_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(
            name = "idx_todos_day_done",
            value = ["study_day_key", "is_completed", "sort_order"],
        ),
        Index(
            name = "idx_todos_subject",
            value = ["subject_id"],
        ),
        Index(
            name = "idx_todos_sub_topic",
            value = ["sub_topic_id"],
        ),
    ],
)
data class TodoEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "subject_id")
    val subjectId: String? = null,
    @ColumnInfo(name = "sub_topic_id")
    val subTopicId: String? = null,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int? = null,
    @ColumnInfo(name = "recurrence_mask", defaultValue = "0")
    val recurrenceMask: Int = 0,
    @ColumnInfo(name = "is_completed", defaultValue = "0")
    val isCompleted: Boolean = false,
    @ColumnInfo(name = "completed_at_ms")
    val completedAtMs: Long? = null,
    @ColumnInfo(name = "priority", defaultValue = "1")
    val priority: Int = 1,
    @ColumnInfo(name = "estimated_min")
    val estimatedMin: Int? = null,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
)
