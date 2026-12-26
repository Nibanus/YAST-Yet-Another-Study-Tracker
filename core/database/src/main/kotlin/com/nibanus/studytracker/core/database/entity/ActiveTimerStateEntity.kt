package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "active_timer_state",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SubTopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["sub_topic_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TodoEntity::class,
            parentColumns = ["id"],
            childColumns = ["todo_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(
            name = "idx_active_timer_subject",
            value = ["subject_id"],
        ),
        Index(
            name = "idx_active_timer_sub_topic",
            value = ["sub_topic_id"],
        ),
        Index(
            name = "idx_active_timer_todo",
            value = ["todo_id"],
        ),
    ],
)
data class ActiveTimerStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "split_group_id")
    val splitGroupId: String? = null,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
    @ColumnInfo(name = "sub_topic_id")
    val subTopicId: String? = null,
    @ColumnInfo(name = "todo_id")
    val todoId: String? = null,
    @ColumnInfo(name = "tag_ids_json", defaultValue = "'[]'")
    val tagIdsJson: String = "[]",
    @ColumnInfo(name = "timer_mode")
    val timerMode: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "is_overtime", defaultValue = "0")
    val isOvertime: Boolean = false,
    @ColumnInfo(name = "session_start_utc_ms")
    val sessionStartUtcMs: Long,
    @ColumnInfo(name = "segment_start_utc_ms")
    val segmentStartUtcMs: Long,
    @ColumnInfo(name = "segment_start_elapsed_ms")
    val segmentStartElapsedMs: Long,
    @ColumnInfo(name = "accumulated_active_ms", defaultValue = "0")
    val accumulatedActiveMs: Long = 0L,
    @ColumnInfo(name = "accumulated_paused_ms", defaultValue = "0")
    val accumulatedPausedMs: Long = 0L,
    @ColumnInfo(name = "pause_count", defaultValue = "0")
    val pauseCount: Int = 0,
    @ColumnInfo(name = "current_block_ms", defaultValue = "0")
    val currentBlockMs: Long = 0L,
    @ColumnInfo(name = "longest_block_ms", defaultValue = "0")
    val longestBlockMs: Long = 0L,
    @ColumnInfo(name = "target_duration_ms")
    val targetDurationMs: Long? = null,
    @ColumnInfo(name = "pomodoro_cycle_index", defaultValue = "0")
    val pomodoroCycleIndex: Int = 0,
    @ColumnInfo(name = "boot_count")
    val bootCount: Int,
    @ColumnInfo(name = "last_checkpoint_utc_ms")
    val lastCheckpointUtcMs: Long,
    @ColumnInfo(name = "last_checkpoint_elapsed_ms")
    val lastCheckpointElapsedMs: Long,
    @ColumnInfo(name = "shutdown_detected_utc_ms")
    val shutdownDetectedUtcMs: Long? = null,
    @ColumnInfo(name = "timezone_id")
    val timezoneId: String,
    @ColumnInfo(name = "day_reset_minutes")
    val dayResetMinutes: Int,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
