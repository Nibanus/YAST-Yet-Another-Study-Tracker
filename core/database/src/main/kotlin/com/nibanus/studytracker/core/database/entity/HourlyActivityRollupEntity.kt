package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "hourly_activity_rollups",
    primaryKeys = ["study_day_key", "hour_of_day", "subject_id"],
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
            name = "idx_hourly_weekday_hour",
            value = ["study_day_key", "iso_weekday", "hour_of_day", "total_active_ms", "deep_work_ms_25m"],
        ),
        Index(
            name = "idx_hourly_subject",
            value = ["subject_id"],
        ),
    ],
)
data class HourlyActivityRollupEntity(
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "hour_of_day")
    val hourOfDay: Int,
    @ColumnInfo(name = "iso_weekday")
    val isoWeekday: Int,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "total_active_ms")
    val totalActiveMs: Long,
    @ColumnInfo(name = "deep_work_ms_25m")
    val deepWorkMs25m: Long,
    @ColumnInfo(name = "session_count")
    val sessionCount: Int,
)
