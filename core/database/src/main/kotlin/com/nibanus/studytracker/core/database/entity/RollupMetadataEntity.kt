package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "rollup_metadata")
data class RollupMetadataEntity(
    @PrimaryKey
    @ColumnInfo(name = "singleton_id")
    val singletonId: Int = SINGLETON_ID,
    @ColumnInfo(name = "rollup_version")
    val rollupVersion: Int,
    @ColumnInfo(name = "day_reset_minutes")
    val dayResetMinutes: Int,
    @ColumnInfo(name = "pause_grace_ms", defaultValue = "15000")
    val pauseGraceMs: Long = 15_000L,
    @ColumnInfo(name = "last_rebuilt_utc_ms")
    val lastRebuiltUtcMs: Long,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
        const val CURRENT_ROLLUP_VERSION: Int = 1
    }
}
