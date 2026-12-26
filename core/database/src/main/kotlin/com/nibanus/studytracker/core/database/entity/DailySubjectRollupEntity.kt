package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "daily_subject_rollups",
    primaryKeys = ["study_day_key", "subject_id"],
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            name = "idx_rollup_subject_day",
            value = ["subject_id", "study_day_key"],
        ),
    ],
)
data class DailySubjectRollupEntity(
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "total_active_ms")
    val totalActiveMs: Long,
    @ColumnInfo(name = "total_paused_ms")
    val totalPausedMs: Long,
    @ColumnInfo(name = "session_count")
    val sessionCount: Int,
    @ColumnInfo(name = "pause_count")
    val pauseCount: Int,
    @ColumnInfo(name = "segment_count")
    val segmentCount: Int,
    @ColumnInfo(name = "longest_uninterrupted_ms")
    val longestUninterruptedMs: Long,
    @ColumnInfo(name = "deep_work_ms_25m")
    val deepWorkMs25m: Long,
    @ColumnInfo(name = "deep_work_ms_45m")
    val deepWorkMs45m: Long,
    @ColumnInfo(name = "micro_under_10_ms")
    val microUnder10Ms: Long,
    @ColumnInfo(name = "first_start_utc_ms")
    val firstStartUtcMs: Long,
    @ColumnInfo(name = "last_end_utc_ms")
    val lastEndUtcMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)
