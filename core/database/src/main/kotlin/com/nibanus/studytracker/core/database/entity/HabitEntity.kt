package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "color_slot_index", defaultValue = "0")
    val colorSlotIndex: Int = 0,
    @ColumnInfo(name = "icon_key", defaultValue = "'CHECK'")
    val iconKey: String = "CHECK",
    @ColumnInfo(name = "target_days_per_week", defaultValue = "7")
    val targetDaysPerWeek: Int = 7,
    @ColumnInfo(name = "schedule_mask", defaultValue = "127")
    val scheduleMask: Int = 127,
    @ColumnInfo(name = "daily_target_count", defaultValue = "1")
    val dailyTargetCount: Int = 1,
    @ColumnInfo(name = "is_archived", defaultValue = "0")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
)
