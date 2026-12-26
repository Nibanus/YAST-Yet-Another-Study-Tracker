package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Starter Room entity aligned with docs/plan/02-architecture-android.md §4.2 (subjects table).
 * Additional v1.0 tables land in Phase 1.
 */
@Entity(
    tableName = "subjects",
    indices = [
        Index(
            name = "idx_subjects_active_order",
            value = ["is_archived", "sort_order"],
        ),
    ],
)
data class SubjectEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "color_slot_index", defaultValue = "0")
    val colorSlotIndex: Int = 0,
    @ColumnInfo(name = "color_hex")
    val colorHex: String,
    @ColumnInfo(name = "icon_key", defaultValue = "'book'")
    val iconKey: String = "book",
    @ColumnInfo(name = "daily_goal_sec", defaultValue = "0")
    val dailyGoalSec: Int = 0,
    @ColumnInfo(name = "weekly_goal_sec", defaultValue = "0")
    val weeklyGoalSec: Int = 0,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "is_archived", defaultValue = "0")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
)
