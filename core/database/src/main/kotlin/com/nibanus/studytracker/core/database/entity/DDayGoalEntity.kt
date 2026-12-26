package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "dday_goals",
    indices = [
        Index(
            name = "idx_dday_pinned_date",
            value = ["is_pinned", "target_date_key"],
            orders = [Index.Order.DESC, Index.Order.ASC],
        ),
    ],
)
data class DDayGoalEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "start_date_key")
    val startDateKey: Int,
    @ColumnInfo(name = "target_date_key")
    val targetDateKey: Int,
    @ColumnInfo(name = "target_total_sec")
    val targetTotalSec: Int? = null,
    @ColumnInfo(name = "planned_rest_weekdays_mask", defaultValue = "0")
    val plannedRestWeekdaysMask: Int = 0,
    @ColumnInfo(name = "pace_window_days", defaultValue = "14")
    val paceWindowDays: Int = 14,
    @ColumnInfo(name = "color_hex")
    val colorHex: String,
    @ColumnInfo(name = "is_pinned", defaultValue = "0")
    val isPinned: Boolean = false,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
)
