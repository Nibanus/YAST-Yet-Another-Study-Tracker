package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "active_segments",
    foreignKeys = [
        ForeignKey(
            entity = StudySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            name = "idx_segments_day_timeline",
            value = ["study_day_key", "start_minute_of_day", "subject_id"],
        ),
        Index(
            name = "idx_segments_day_duration",
            value = ["study_day_key", "duration_ms"],
        ),
        Index(
            name = "idx_segments_session",
            value = ["session_id"],
        ),
        Index(
            name = "idx_segments_subject",
            value = ["subject_id"],
        ),
    ],
)
data class ActiveSegmentEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "start_utc_ms")
    val startUtcMs: Long,
    @ColumnInfo(name = "end_utc_ms")
    val endUtcMs: Long,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "start_minute_of_day")
    val startMinuteOfDay: Int,
    @ColumnInfo(name = "end_minute_of_day")
    val endMinuteOfDay: Int,
    @ColumnInfo(name = "is_deep_25")
    val isDeep25: Boolean,
    @ColumnInfo(name = "is_deep_45")
    val isDeep45: Boolean,
)
