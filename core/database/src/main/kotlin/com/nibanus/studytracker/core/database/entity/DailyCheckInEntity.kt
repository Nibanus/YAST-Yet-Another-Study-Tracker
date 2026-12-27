package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_checkins")
data class DailyCheckInEntity(
    @PrimaryKey
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "energy_level")
    val energyLevel: Int? = null,
    @ColumnInfo(name = "sleep_hours_tenths")
    val sleepHoursTenths: Int? = null,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "bedtime_minutes")
    val bedtimeMinutes: Int? = null,
    @ColumnInfo(name = "wake_time_minutes")
    val wakeTimeMinutes: Int? = null,
)
