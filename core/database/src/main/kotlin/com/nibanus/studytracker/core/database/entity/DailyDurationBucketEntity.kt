package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "daily_duration_buckets",
    primaryKeys = ["study_day_key", "subject_id", "bucket_idx"],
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
            name = "idx_duration_buckets_subject",
            value = ["subject_id", "study_day_key"],
        ),
    ],
)
data class DailyDurationBucketEntity(
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "bucket_idx")
    val bucketIdx: Int,
    @ColumnInfo(name = "block_count")
    val blockCount: Int,
    @ColumnInfo(name = "total_ms")
    val totalMs: Long,
)
