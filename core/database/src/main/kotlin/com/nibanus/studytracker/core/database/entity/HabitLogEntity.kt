package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habit_id", "study_day_key"],
    indices = [
        Index(
            name = "index_habit_logs_day",
            value = ["study_day_key"],
        ),
    ],
)
data class HabitLogEntity(
    @ColumnInfo(name = "habit_id")
    val habitId: String,
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "completed_count", defaultValue = "1")
    val completedCount: Int = 1,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)
