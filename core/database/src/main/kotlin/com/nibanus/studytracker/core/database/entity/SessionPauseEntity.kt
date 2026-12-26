package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "session_pauses",
    foreignKeys = [
        ForeignKey(
            entity = StudySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            name = "idx_pauses_session",
            value = ["session_id", "pause_start_utc_ms"],
        ),
    ],
)
data class SessionPauseEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "pause_start_utc_ms")
    val pauseStartUtcMs: Long,
    @ColumnInfo(name = "pause_end_utc_ms")
    val pauseEndUtcMs: Long,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "reason", defaultValue = "'USER_MANUAL'")
    val reason: String = "USER_MANUAL",
)
