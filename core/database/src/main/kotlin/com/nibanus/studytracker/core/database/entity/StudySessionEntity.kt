package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "study_sessions",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SubTopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["sub_topic_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TodoEntity::class,
            parentColumns = ["id"],
            childColumns = ["todo_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(
            name = "idx_sessions_day_start",
            value = ["study_day_key", "start_utc_ms"],
        ),
        Index(
            name = "idx_sessions_subject_day",
            value = ["subject_id", "study_day_key"],
        ),
        Index(
            name = "idx_sessions_split_group",
            value = ["split_group_id"],
        ),
        Index(
            name = "idx_sessions_utc_range",
            value = ["start_utc_ms", "end_utc_ms"],
        ),
        Index(
            name = "idx_sessions_sub_topic",
            value = ["sub_topic_id"],
        ),
        Index(
            name = "idx_sessions_todo",
            value = ["todo_id"],
        ),
    ],
)
data class StudySessionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "sub_topic_id")
    val subTopicId: String? = null,
    @ColumnInfo(name = "todo_id")
    val todoId: String? = null,
    @ColumnInfo(name = "timer_mode")
    val timerMode: String,
    @ColumnInfo(name = "start_utc_ms")
    val startUtcMs: Long,
    @ColumnInfo(name = "end_utc_ms")
    val endUtcMs: Long,
    @ColumnInfo(name = "active_duration_ms")
    val activeDurationMs: Long,
    @ColumnInfo(name = "overtime_ms", defaultValue = "0")
    val overtimeMs: Long = 0L,
    @ColumnInfo(name = "paused_duration_ms", defaultValue = "0")
    val pausedDurationMs: Long = 0L,
    @ColumnInfo(name = "pause_count", defaultValue = "0")
    val pauseCount: Int = 0,
    @ColumnInfo(name = "longest_uninterrupted_ms")
    val longestUninterruptedMs: Long,
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "timezone_id")
    val timezoneId: String,
    @ColumnInfo(name = "utc_offset_min")
    val utcOffsetMin: Int,
    @ColumnInfo(name = "day_reset_minutes")
    val dayResetMinutes: Int,
    @ColumnInfo(name = "split_group_id")
    val splitGroupId: String? = null,
    @ColumnInfo(name = "is_manual_entry", defaultValue = "0")
    val isManualEntry: Boolean = false,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
    @ColumnInfo(name = "focus_feel")
    val focusFeel: Int? = null,
)
