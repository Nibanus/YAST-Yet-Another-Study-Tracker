package com.nibanus.studytracker.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.ActiveSegmentEntity
import com.nibanus.studytracker.core.database.entity.DailyDurationBucketEntity
import com.nibanus.studytracker.core.database.entity.DailySubjectRollupEntity
import com.nibanus.studytracker.core.database.entity.HourlyActivityRollupEntity
import com.nibanus.studytracker.core.database.entity.RollupMetadataEntity
import kotlinx.coroutines.flow.Flow

/**
 * Lightweight aggregate projection of total active study duration per logical study day.
 */
data class DailyTotalRow(
    @ColumnInfo(name = "study_day_key")
    val studyDayKey: Int,
    @ColumnInfo(name = "total_active_ms")
    val totalActiveMs: Long,
)

@Dao
interface RollupDao {

    // Reads

    @Query(
        """
        SELECT * FROM daily_subject_rollups
        WHERE study_day_key = :studyDayKey
        ORDER BY total_active_ms DESC
        """,
    )
    fun observeDailyRollupsForDay(studyDayKey: Int): Flow<List<DailySubjectRollupEntity>>

    @Query(
        """
        SELECT COALESCE(SUM(total_active_ms), 0)
        FROM daily_subject_rollups
        WHERE study_day_key = :studyDayKey
        """,
    )
    fun observeDailyTotalActiveMs(studyDayKey: Int): Flow<Long>

    @Query(
        """
        SELECT * FROM daily_subject_rollups
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, total_active_ms DESC
        """,
    )
    fun observeDailyRollupsInRange(startDayKey: Int, endDayKey: Int): Flow<List<DailySubjectRollupEntity>>

    @Query(
        """
        SELECT * FROM daily_subject_rollups
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    suspend fun getDailyRollupsInRange(startDayKey: Int, endDayKey: Int): List<DailySubjectRollupEntity>

    @Query(
        """
        SELECT study_day_key, COALESCE(SUM(total_active_ms), 0) AS total_active_ms
        FROM daily_subject_rollups
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        GROUP BY study_day_key
        ORDER BY study_day_key ASC
        """,
    )
    fun observeDailyTotalsInRange(startDayKey: Int, endDayKey: Int): Flow<List<DailyTotalRow>>

    @Query(
        """
        SELECT study_day_key, COALESCE(SUM(total_active_ms), 0) AS total_active_ms
        FROM daily_subject_rollups
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        GROUP BY study_day_key
        ORDER BY study_day_key ASC
        """,
    )
    suspend fun getDailyTotalsInRange(startDayKey: Int, endDayKey: Int): List<DailyTotalRow>

    @Query(
        """
        SELECT * FROM daily_subject_rollups
        ORDER BY study_day_key ASC, total_active_ms DESC
        """,
    )
    suspend fun getAllDailyRollups(): List<DailySubjectRollupEntity>

    @Query("SELECT MIN(study_day_key) FROM daily_subject_rollups")
    suspend fun getEarliestStudyDayKey(): Int?

    @Query(
        """
        SELECT * FROM daily_subject_rollups
        WHERE subject_id = :subjectId AND study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC
        """,
    )
    fun observeDailyRollupsForSubjectInRange(
        subjectId: String,
        startDayKey: Int,
        endDayKey: Int,
    ): Flow<List<DailySubjectRollupEntity>>

    @Query(
        """
        SELECT * FROM active_segments
        WHERE study_day_key = :studyDayKey
        ORDER BY start_minute_of_day ASC, start_utc_ms ASC
        """,
    )
    fun observeActiveSegmentsForDay(studyDayKey: Int): Flow<List<ActiveSegmentEntity>>

    @Query(
        """
        SELECT * FROM active_segments
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, start_minute_of_day ASC, start_utc_ms ASC
        """,
    )
    fun observeActiveSegmentsInRange(
        startDayKey: Int,
        endDayKey: Int,
    ): Flow<List<ActiveSegmentEntity>>

    @Query(
        """
        SELECT * FROM active_segments
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, start_minute_of_day ASC, start_utc_ms ASC
        """,
    )
    suspend fun getActiveSegmentsInRange(
        startDayKey: Int,
        endDayKey: Int,
    ): List<ActiveSegmentEntity>

    @Query(
        """
        SELECT duration_ms FROM active_segments
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
          AND (:subjectId IS NULL OR subject_id = :subjectId)
        ORDER BY duration_ms ASC
        """,
    )
    suspend fun getActiveSegmentDurationsInRange(
        startDayKey: Int,
        endDayKey: Int,
        subjectId: String? = null,
    ): List<Long>

    @Query(
        """
        SELECT * FROM hourly_activity_rollups
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, hour_of_day ASC
        """,
    )
    fun observeHourlyRollupsInRange(startDayKey: Int, endDayKey: Int): Flow<List<HourlyActivityRollupEntity>>

    @Query(
        """
        SELECT * FROM daily_duration_buckets
        WHERE study_day_key BETWEEN :startDayKey AND :endDayKey
        ORDER BY study_day_key ASC, bucket_idx ASC
        """,
    )
    fun observeDurationBucketsInRange(startDayKey: Int, endDayKey: Int): Flow<List<DailyDurationBucketEntity>>

    @Query("SELECT * FROM rollup_metadata WHERE singleton_id = 1 LIMIT 1")
    suspend fun getRollupMetadata(): RollupMetadataEntity?

    @Query("SELECT * FROM rollup_metadata WHERE singleton_id = 1 LIMIT 1")
    fun observeRollupMetadata(): Flow<RollupMetadataEntity?>

    // Atomic replacement writes (invoked inside RollupRebuilder transaction)

    @Query("DELETE FROM active_segments WHERE study_day_key IN (:studyDayKeys)")
    suspend fun deleteActiveSegmentsForDays(studyDayKeys: Set<Int>)

    @Query("DELETE FROM daily_subject_rollups WHERE study_day_key IN (:studyDayKeys)")
    suspend fun deleteDailyRollupsForDays(studyDayKeys: Set<Int>)

    @Query("DELETE FROM hourly_activity_rollups WHERE study_day_key IN (:studyDayKeys)")
    suspend fun deleteHourlyRollupsForDays(studyDayKeys: Set<Int>)

    @Query("DELETE FROM daily_duration_buckets WHERE study_day_key IN (:studyDayKeys)")
    suspend fun deleteDurationBucketsForDays(studyDayKeys: Set<Int>)

    @Query("DELETE FROM active_segments")
    suspend fun clearAllActiveSegments()

    @Query("DELETE FROM daily_subject_rollups")
    suspend fun clearAllDailyRollups()

    @Query("DELETE FROM hourly_activity_rollups")
    suspend fun clearAllHourlyRollups()

    @Query("DELETE FROM daily_duration_buckets")
    suspend fun clearAllDurationBuckets()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActiveSegments(segments: List<ActiveSegmentEntity>)

    @Upsert
    suspend fun upsertDailyRollups(rollups: List<DailySubjectRollupEntity>)

    @Upsert
    suspend fun upsertHourlyRollups(rollups: List<HourlyActivityRollupEntity>)

    @Upsert
    suspend fun upsertDurationBuckets(buckets: List<DailyDurationBucketEntity>)

    @Upsert
    suspend fun upsertRollupMetadata(metadata: RollupMetadataEntity)
}
