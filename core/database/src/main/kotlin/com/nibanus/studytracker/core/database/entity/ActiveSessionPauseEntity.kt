package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "active_session_pauses",
    indices = [
        Index(
            name = "idx_active_pauses_session",
            value = ["session_id", "pause_start_utc_ms"],
        ),
    ],
)
data class ActiveSessionPauseEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "pause_start_utc_ms")
    val pauseStartUtcMs: Long,
    @ColumnInfo(name = "pause_end_utc_ms")
    val pauseEndUtcMs: Long? = null,
    @ColumnInfo(name = "reason", defaultValue = "'USER_MANUAL'")
    val reason: String = "USER_MANUAL",
)
