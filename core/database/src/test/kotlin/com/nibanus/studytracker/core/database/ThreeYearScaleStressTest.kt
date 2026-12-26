package com.nibanus.studytracker.core.database

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.export.BackupManifestV1
import com.nibanus.studytracker.core.database.export.BackupSourceFormat
import com.nibanus.studytracker.core.database.export.DataPortabilityCodec
import com.nibanus.studytracker.core.database.export.ExportSessionV1
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.export.StudyTrackerExportV1
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.rollup.RollupCalculator
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.analytics.AnalyticsCalculator
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.analytics.ContributionHeatmap
import com.nibanus.studytracker.core.model.analytics.DDayPaceReadout
import com.nibanus.studytracker.core.model.analytics.FocusQualityMetrics
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.core.model.analytics.MomentumMetrics
import com.nibanus.studytracker.core.model.analytics.PeriodBreakdown
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.system.measureNanoTime
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Phase 4 3-Year Scale Stress Test Suite (`1,095` days, `11,000+` sessions across 8 subjects,
 * `25,000+` active segments, pauses, rest days, D-Day goals, and custom themes).
 *
 * Enforces:
 * 1. `RollupCalculator` incremental affected-day recomputation (`< 5 ms` target; `< 25 ms` CI gate).
 * 2. `AnalyticsCalculator` full 3-year breakdown + 112d & 365d heatmaps + Focus Quality +
 *    Rolling 7d/30d Momentum + D-Day Pace (`< 50 ms` hard SLA).
 * 3. `DataPortabilityCodec` RFC 4180 CSV (`11,000+` rows), streaming JSON round-trip, and
 *    `.motbackup` ZIP + `BackupManifestV1` SHA-256 verification with zero data loss.
 */
class ThreeYearScaleStressTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // -------------------------------------------------------------------------
    // 1. RollupCalculator Incremental Affected-Day Recomputation Benchmark
    // -------------------------------------------------------------------------

    @Test
    fun rollupCalculator_incrementalSingleDayAndCrossMidnightPair_completesWithinBudgetAndConservesMs() {
        val data = sharedThreeYearDataset

        // Single typical study day (11 sessions, ~27 active segments)
        val singleDayKey = data.sampleActiveDayKey
        val singleDaySessions = data.sessionsByDayKey[singleDayKey]!!
        val singleDayPauses = singleDaySessions.associate { it.id to data.pausesBySessionId[it.id].orEmpty() }

        // Cross-midnight 2-day pair sharing a splitGroupId
        val splitDay1 = data.crossMidnightDayPair.first
        val splitDay2 = data.crossMidnightDayPair.second
        val pairSessions = data.sessionsByDayKey[splitDay1].orEmpty() +
            data.sessionsByDayKey[splitDay2].orEmpty()
        val pairPauses = pairSessions.associate { it.id to data.pausesBySessionId[it.id].orEmpty() }

        // JIT warm-up
        repeat(10) {
            RollupCalculator.computeForDays(
                targetDayKeys = setOf(singleDayKey),
                sessions = singleDaySessions,
                pausesBySessionId = singleDayPauses,
                nowUtcMs = data.nowUtcMs,
            )
            RollupCalculator.computeForDays(
                targetDayKeys = setOf(splitDay1, splitDay2),
                sessions = pairSessions,
                pausesBySessionId = pairPauses,
                nowUtcMs = data.nowUtcMs,
            )
        }

        // Measure median over 9 runs for stable desktop/CI timing
        val singleDaySamplesMs = DoubleArray(9)
        var lastSingle = RollupCalculator.computeForDays(setOf(singleDayKey), singleDaySessions, singleDayPauses)
        for (i in singleDaySamplesMs.indices) {
            val ns = measureNanoTime {
                lastSingle = RollupCalculator.computeForDays(
                    targetDayKeys = setOf(singleDayKey),
                    sessions = singleDaySessions,
                    pausesBySessionId = singleDayPauses,
                    nowUtcMs = data.nowUtcMs,
                )
            }
            singleDaySamplesMs[i] = ns / 1_000_000.0
        }
        singleDaySamplesMs.sort()
        val singleMedianMs = singleDaySamplesMs[singleDaySamplesMs.size / 2]

        val pairSamplesMs = DoubleArray(9)
        var lastPair = RollupCalculator.computeForDays(setOf(splitDay1, splitDay2), pairSessions, pairPauses)
        for (i in pairSamplesMs.indices) {
            val ns = measureNanoTime {
                lastPair = RollupCalculator.computeForDays(
                    targetDayKeys = setOf(splitDay1, splitDay2),
                    sessions = pairSessions,
                    pausesBySessionId = pairPauses,
                    nowUtcMs = data.nowUtcMs,
                )
            }
            pairSamplesMs[i] = ns / 1_000_000.0
        }
        pairSamplesMs.sort()
        val pairMedianMs = pairSamplesMs[pairSamplesMs.size / 2]

        // Strict conservation invariants across all 4 materialized rollup projections
        val expectedSingleMs = singleDaySessions.sumOf { it.activeDurationMs }
        assertThat(lastSingle.dailySubjectRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedSingleMs)
        assertThat(lastSingle.hourlyActivityRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedSingleMs)
        assertThat(lastSingle.dailyDurationBuckets.sumOf { it.totalMs }).isEqualTo(expectedSingleMs)
        assertThat(lastSingle.activeSegments.sumOf { it.durationMs }).isEqualTo(expectedSingleMs)

        val expectedPairMs = pairSessions.sumOf { it.activeDurationMs }
        assertThat(lastPair.dailySubjectRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedPairMs)
        assertThat(lastPair.hourlyActivityRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedPairMs)
        assertThat(lastPair.dailyDurationBuckets.sumOf { it.totalMs }).isEqualTo(expectedPairMs)
        assertThat(lastPair.activeSegments.sumOf { it.durationMs }).isEqualTo(expectedPairMs)

        // Verify cross-midnight splitGroupId continuity (5m + 45m = 50m deep work, NOT micro <10m!)
        val splitDay1SubjectRollup = lastPair.dailySubjectRollups.first {
            it.studyDayKey == splitDay1 && it.subjectId == data.crossMidnightSubjectId
        }
        assertThat(splitDay1SubjectRollup.longestUninterruptedMs).isAtLeast(50 * 60_000L)

        println(
            "RollupCalculator incremental stress PASS: singleDay=${"%.3f".format(singleMedianMs)} ms " +
                "(${singleDaySessions.size} sessions, ${lastSingle.activeSegments.size} segments), " +
                "crossMidnight2Day=${"%.3f".format(pairMedianMs)} ms " +
                "(${pairSessions.size} sessions, ${lastPair.activeSegments.size} segments)",
        )

        assertThat(singleMedianMs).isLessThan(25.0)
        assertThat(pairMedianMs).isLessThan(25.0)
    }

    // -------------------------------------------------------------------------
    // 2. Full 3-Year AnalyticsCalculator Pass (< 50 ms Hard SLA)
    // -------------------------------------------------------------------------

    @Test
    fun analyticsCalculator_fullThreeYearPass_11000Sessions_25000Segments_completesUnder50Ms() {
        val data = sharedThreeYearDataset

        assertThat(data.totalDays).isEqualTo(1_095)
        assertThat(data.subjects).hasSize(8)
        assertThat(data.sessionEntities.size).isAtLeast(11_000)
        assertThat(data.allActiveSegments.size).isAtLeast(25_000)
        assertThat(data.restDays).isNotEmpty()
        assertThat(data.dDayGoals).isNotEmpty()
        assertThat(data.customThemes).isNotEmpty()

        val anchorKey = data.endDayKey
        val yearRange2026 = AnalyticsCalculator.dateRangeForPeriod(anchorKey, AnalyticsPeriod.YEAR)
        val priorYearRange2025 = AnalyticsCalculator.priorDateRange(yearRange2026)
        val monthRange = AnalyticsCalculator.dateRangeForPeriod(anchorKey, AnalyticsPeriod.MONTH)
        val weekRange = AnalyticsCalculator.dateRangeForPeriod(anchorKey, AnalyticsPeriod.WEEK)
        val dayRange = AnalyticsCalculator.dateRangeForPeriod(anchorKey, AnalyticsPeriod.DAY)

        val heatmap112Start = anchorKey.minusDays(111)
        val heatmap365Start = anchorKey.minusDays(364)
        val pinnedGoal = data.dDayGoals.first { it.isPinned }

        // Pre-sorted segment durations matching SQLite Q5 index order
        val sortedSegmentDurations = LongArray(data.allActiveSegments.size) {
            data.allActiveSegments[it].durationMs
        }.apply { sort() }

        val rollups2025 = data.allDailyRollups.filter {
            it.studyDayKey.value in priorYearRange2025.startDayKey.value..priorYearRange2025.endDayKey.value
        }
        val anchorHourly = data.allHourlyRollups.filter { it.studyDayKey == anchorKey }

        // JIT warm-up
        repeat(5) {
            AnalyticsCalculator.computePeriodBreakdown(yearRange2026, data.allDailyRollups, data.subjectsById, rollups2025)
            AnalyticsCalculator.computePeriodBreakdown(monthRange, data.allDailyRollups, data.subjectsById)
            AnalyticsCalculator.computePeriodBreakdown(weekRange, data.allDailyRollups, data.subjectsById)
            AnalyticsCalculator.computePeriodBreakdown(dayRange, data.allDailyRollups, data.subjectsById, hourlyRollupsForDay = anchorHourly)
            AnalyticsCalculator.computeContributionHeatmap(heatmap112Start, anchorKey, data.allDailyRollups, HeatmapMode.GOAL_RELATIVE, restDayKeys = data.restDayKeySet)
            AnalyticsCalculator.computeContributionHeatmap(heatmap365Start, anchorKey, data.allDailyRollups, HeatmapMode.ADAPTIVE_QUARTILE, restDayKeys = data.restDayKeySet)
            AnalyticsCalculator.computeFocusQuality(data.allDailyRollups, sortedSegmentDurations)
            AnalyticsCalculator.computeMomentum(anchorKey, data.allDailyRollups, restDayKeys = data.restDayKeySet)
            AnalyticsCalculator.computeDDayPaceReadout(pinnedGoal, anchorKey, data.allDailyRollups)
        }

        var yearBreakdown: PeriodBreakdown? = null
        var monthBreakdown: PeriodBreakdown? = null
        var weekBreakdown: PeriodBreakdown? = null
        var dayBreakdown: PeriodBreakdown? = null
        var heatmap112: ContributionHeatmap? = null
        var heatmap365: ContributionHeatmap? = null
        var focusQuality: FocusQualityMetrics? = null
        var momentum: MomentumMetrics? = null
        var dDayPace: DDayPaceReadout? = null

        val elapsedNs = measureNanoTime {
            yearBreakdown = AnalyticsCalculator.computePeriodBreakdown(
                range = yearRange2026,
                rollups = data.allDailyRollups,
                subjectsById = data.subjectsById,
                priorRollups = rollups2025,
                restDayKeys = data.restDayKeySet,
            )
            monthBreakdown = AnalyticsCalculator.computePeriodBreakdown(
                range = monthRange,
                rollups = data.allDailyRollups,
                subjectsById = data.subjectsById,
                restDayKeys = data.restDayKeySet,
            )
            weekBreakdown = AnalyticsCalculator.computePeriodBreakdown(
                range = weekRange,
                rollups = data.allDailyRollups,
                subjectsById = data.subjectsById,
                restDayKeys = data.restDayKeySet,
            )
            dayBreakdown = AnalyticsCalculator.computePeriodBreakdown(
                range = dayRange,
                rollups = data.allDailyRollups,
                subjectsById = data.subjectsById,
                hourlyRollupsForDay = anchorHourly,
                restDayKeys = data.restDayKeySet,
            )
            heatmap112 = AnalyticsCalculator.computeContributionHeatmap(
                startDayKey = heatmap112Start,
                endDayKey = anchorKey,
                rollups = data.allDailyRollups,
                mode = HeatmapMode.GOAL_RELATIVE,
                dailyGoalMs = 4 * 3_600_000L,
                restDayKeys = data.restDayKeySet,
            )
            heatmap365 = AnalyticsCalculator.computeContributionHeatmap(
                startDayKey = heatmap365Start,
                endDayKey = anchorKey,
                rollups = data.allDailyRollups,
                mode = HeatmapMode.ADAPTIVE_QUARTILE,
                restDayKeys = data.restDayKeySet,
            )
            focusQuality = AnalyticsCalculator.computeFocusQuality(
                rollups = data.allDailyRollups,
                segmentDurationsMs = sortedSegmentDurations,
            )
            momentum = AnalyticsCalculator.computeMomentum(
                anchorDayKey = anchorKey,
                rollups = data.allDailyRollups,
                restDayKeys = data.restDayKeySet,
                dailyGoalMs = 4 * 3_600_000L,
                trendWindowDays = 30,
            )
            dDayPace = AnalyticsCalculator.computeDDayPaceReadout(
                goal = pinnedGoal,
                todayKey = anchorKey,
                rollups = data.allDailyRollups,
            )
        }

        val elapsedMs = elapsedNs / 1_000_000.0
        println(
            "AnalyticsCalculator 3-year stress PASS: ${"%.2f".format(elapsedMs)} ms " +
                "(${data.totalDays}d, ${data.sessionEntities.size} sessions, " +
                "${data.allActiveSegments.size} segments, ${data.allDailyRollups.size} daily rollups)",
        )

        // Exact mathematical invariants
        val yearResult = checkNotNull(yearBreakdown)
        val monthResult = checkNotNull(monthBreakdown)
        val weekResult = checkNotNull(weekBreakdown)
        val dayResult = checkNotNull(dayBreakdown)
        val heatmap112Result = checkNotNull(heatmap112)
        val heatmap365Result = checkNotNull(heatmap365)
        val focusResult = checkNotNull(focusQuality)
        val momentumResult = checkNotNull(momentum)
        val paceResult = checkNotNull(dDayPace)

        assertThat(yearResult.subjectBreakdown).hasSize(8)
        assertThat(yearResult.subjectBreakdown.sumOf { it.sharePercent }).isEqualTo(100)
        assertThat(yearResult.subjectBreakdown.sumOf { it.shareTenthsPercent }).isEqualTo(1_000)
        assertThat(yearResult.series).hasSize(12)
        assertThat(monthResult.series).hasSize(31) // Dec 2026
        assertThat(weekResult.series).hasSize(7)
        assertThat(dayResult.series).hasSize(24)

        assertThat(heatmap112Result.cells).hasSize(112)
        assertThat(heatmap365Result.cells).hasSize(365)
        assertThat(heatmap365Result.quartileThresholdsMs).hasSize(3)

        assertThat(focusResult.totalSessions).isEqualTo(data.sessionEntities.size)
        assertThat(focusResult.totalSegments).isEqualTo(data.allActiveSegments.size)
        assertThat(focusResult.totalActiveMs).isEqualTo(data.totalActiveMs)
        assertThat(focusResult.medianBlockMs).isGreaterThan(0L)
        assertThat(focusResult.p90BlockMs).isAtLeast(focusResult.medianBlockMs)
        assertThat(focusResult.pausesPerHour).isNotNull()

        assertThat(momentumResult.trendPoints).hasSize(30)
        assertThat(momentumResult.longestStreakDays).isGreaterThan(100)

        assertThat(paceResult.completedHours).isGreaterThan(0.0)
        assertThat(paceResult.daysLeft).isEqualTo(45)

        assertThat(elapsedMs).isLessThan(50.0)
    }

    // -------------------------------------------------------------------------
    // 3. DataPortabilityCodec Full-Scale CSV + JSON + .motbackup SHA-256 Check
    // -------------------------------------------------------------------------

    @Test
    fun dataPortabilityCodec_threeYearScaleCsvJsonAndMotBackupSha256_zeroDataLoss() {
        val data = sharedThreeYearDataset
        val expectedSessionCount = data.sessionModels.size
        val expectedActiveSeconds = data.sessionModels.sumOf { it.activeDurationMs / 1_000L }

        // A. RFC 4180 Sessions CSV & Daily Summary CSV
        val sessionsCsvOut = ByteArrayOutputStream(2 * 1024 * 1024)
        val csvWriteNs = measureNanoTime {
            val stats = DataPortabilityCodec.writeSessionsCsv(
                sessions = data.sessionModels,
                subjectsById = data.subjectsById,
                subTopicsById = data.subTopicsById,
                tagsById = data.tagsById,
                tagIdsBySessionId = data.tagIdsBySessionId,
                outputStream = sessionsCsvOut,
            )
            assertThat(stats.rowCount).isEqualTo(expectedSessionCount)
            assertThat(stats.bytesWritten).isGreaterThan(1_000_000L)
        }
        val csvBytes = sessionsCsvOut.toByteArray()
        // Strictly BOM-free UTF-8
        assertThat(csvBytes[0]).isNotEqualTo(0xEF.toByte())

        val parsedRows = parseRfc4180Csv(String(csvBytes, StandardCharsets.UTF_8))
        assertThat(parsedRows.first()).isEqualTo(DataPortabilityCodec.SESSIONS_CSV_HEADER.split(','))
        val dataRows = parsedRows.drop(1)
        assertThat(dataRows).hasSize(expectedSessionCount)

        // active_seconds is column index 9 in SESSIONS_CSV_HEADER (17 columns incl. focus_feel)
        val expectedColumnCount = DataPortabilityCodec.SESSIONS_CSV_HEADER.split(',').size
        val csvActiveSecondsSum = dataRows.sumOf { row ->
            assertThat(row).hasSize(expectedColumnCount)
            row[9].toLong()
        }
        assertThat(csvActiveSecondsSum).isEqualTo(expectedActiveSeconds)

        // Daily summary CSV
        val dailyCsvOut = ByteArrayOutputStream(512 * 1024)
        val dailyStats = DataPortabilityCodec.writeDailySummaryCsv(
            rollups = data.allDailyRollups,
            subjectsById = data.subjectsById,
            outputStream = dailyCsvOut,
        )
        assertThat(dailyStats.rowCount).isEqualTo(data.allDailyRollups.size)
        val dailyRows = parseRfc4180Csv(String(dailyCsvOut.toByteArray(), StandardCharsets.UTF_8)).drop(1)
        assertThat(dailyRows).hasSize(data.allDailyRollups.size)
        assertThat(dailyRows.sumOf { it[4].toLong() }).isEqualTo(expectedActiveSeconds)

        // B. Streaming JSON Export Round-Trip (StudyTrackerExportV1)
        val exportPayload = StudyTrackerExportV1(
            exportedAtUtcMs = data.nowUtcMs,
            exportedAtIsoUtc = "2026-12-26T23:59:59Z",
            dayResetMinutes = 0,
            dailyTotalGoalSec = 14_400,
            pauseMergeGraceSec = 15,
            subjects = data.subjects,
            subTopics = data.subTopics,
            tags = data.tags,
            sessions = data.sessionModels.map { session ->
                ExportSessionV1(
                    session = session,
                    pauses = data.pausesBySessionId[session.id].orEmpty().map { it.toModel() },
                    tagIds = data.tagIdsBySessionId[session.id].orEmpty(),
                )
            },
            todos = data.todos,
            dDayGoals = data.dDayGoals,
            restDays = data.restDays,
            customThemes = data.customThemes,
        )

        val jsonOut = ByteArrayOutputStream(8 * 1024 * 1024)
        var decodedExport: StudyTrackerExportV1? = null
        val jsonRoundTripNs = measureNanoTime {
            val stats = DataPortabilityCodec.writeFullJson(exportPayload, jsonOut)
            assertThat(stats.rowCount).isEqualTo(expectedSessionCount)
            decodedExport = DataPortabilityCodec.readFullJson(ByteArrayInputStream(jsonOut.toByteArray()))
        }

        val decoded = decodedExport!!
        assertThat(decoded.appName).isEqualTo(StudyTrackerExportV1.APP_NAME)
        assertThat(decoded.subjects).isEqualTo(data.subjects)
        assertThat(decoded.subTopics).isEqualTo(data.subTopics)
        assertThat(decoded.tags).isEqualTo(data.tags)
        assertThat(decoded.restDays).isEqualTo(data.restDays)
        assertThat(decoded.dDayGoals).isEqualTo(data.dDayGoals)
        assertThat(decoded.customThemes).isEqualTo(data.customThemes)
        assertThat(decoded.sessions).hasSize(expectedSessionCount)
        assertThat(decoded.sessions.sumOf { it.session.activeDurationMs }).isEqualTo(data.totalActiveMs)
        assertThat(decoded.sessions.sumOf { it.session.activeDurationMs / 1_000L }).isEqualTo(expectedActiveSeconds)
        assertThat(decoded.sessions.sumOf { it.pauses.size }).isEqualTo(data.totalPauseRows)

        // C. .motbackup ZIP + BackupManifestV1 SHA-256 Verification (2 MB synthetic SQLite snapshot)
        val sqliteSnapshot = tempFolder.newFile("three_year_snapshot.sqlite")
        val payloadSize = 2 * 1024 * 1024
        val rng = Random(99)
        val syntheticDbBytes = ByteArray(payloadSize).also { bytes ->
            rng.nextBytes(bytes)
            DataPortabilityCodec.SQLITE_MAGIC_HEADER.copyInto(bytes, destinationOffset = 0)
        }
        sqliteSnapshot.writeBytes(syntheticDbBytes)

        val expectedSha256 = DataPortabilityCodec.computeSha256Hex(sqliteSnapshot)
        val manifest = BackupManifestV1(
            sha256 = expectedSha256,
            sessionCount = expectedSessionCount,
            subjectCount = data.subjects.size,
            customThemeCount = data.customThemes.size,
            exportedAtUtcMs = data.nowUtcMs,
        )

        val backupZip = tempFolder.newFile("yast_3yr.motbackup")
        val stageOk = tempFolder.newFolder("stage_3yr_ok")
        val backupRoundTripNs = measureNanoTime {
            FileOutputStream(backupZip).use { out ->
                val zipStats = DataPortabilityCodec.writeMotBackupZip(sqliteSnapshot, manifest, out)
                assertThat(zipStats.rowCount).isEqualTo(expectedSessionCount)
            }
            val extraction = DataPortabilityCodec.extractAndVerifyBackup(backupZip, stageOk)
            assertThat(extraction).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Ready::class.java)
            val ready = extraction as DataPortabilityCodec.StagedBackupExtraction.Ready
            assertThat(ready.sourceFormat).isEqualTo(BackupSourceFormat.MOTBACKUP_ZIP)
            assertThat(ready.manifest).isEqualTo(manifest)
            assertThat(DataPortabilityCodec.computeSha256Hex(ready.stagedSqliteFile)).isEqualTo(expectedSha256)
            assertThat(ready.stagedSqliteFile.length()).isEqualTo(payloadSize.toLong())
        }

        // Single-bit tampering detection -> CHECKSUM_MISMATCH
        val tamperedDb = tempFolder.newFile("tampered.sqlite")
        val tamperedBytes = syntheticDbBytes.copyOf().also { it[payloadSize / 2] = (it[payloadSize / 2].toInt() xor 0x01).toByte() }
        tamperedDb.writeBytes(tamperedBytes)
        val tamperedZip = tempFolder.newFile("tampered_3yr.motbackup")
        FileOutputStream(tamperedZip).use { out ->
            DataPortabilityCodec.writeMotBackupZip(tamperedDb, manifest, out)
        }
        val stageTampered = tempFolder.newFolder("stage_3yr_tampered")
        val tamperedResult = DataPortabilityCodec.extractAndVerifyBackup(tamperedZip, stageTampered)
        assertThat(tamperedResult).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((tamperedResult as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.CHECKSUM_MISMATCH)

        println(
            "DataPortabilityCodec 3-year stress PASS: " +
                "csvWrite=${"%.1f".format(csvWriteNs / 1_000_000.0)} ms ($expectedSessionCount rows, ${csvBytes.size / 1024} KB), " +
                "jsonRoundTrip=${"%.1f".format(jsonRoundTripNs / 1_000_000.0)} ms (${jsonOut.size() / 1024} KB), " +
                "motBackupZip+Sha256=${"%.1f".format(backupRoundTripNs / 1_000_000.0)} ms, " +
                "totalActiveSec=$expectedActiveSeconds",
        )
    }

    // -------------------------------------------------------------------------
    // RFC 4180 Compliant CSV Parser for Round-Trip Verification
    // -------------------------------------------------------------------------

    private fun parseRfc4180Csv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i += 1
                    }
                } else {
                    field.append(ch)
                    i += 1
                }
            } else {
                when (ch) {
                    '"' -> {
                        inQuotes = true
                        i += 1
                    }
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        i += 1
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        i += if (i + 1 < len && text[i + 1] == '\n') 2 else 1
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        i += 1
                    }
                    else -> {
                        field.append(ch)
                        i += 1
                    }
                }
            }
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    // -------------------------------------------------------------------------
    // Deterministic 3-Year Synthetic Dataset Builder (1,095 days / 11,000+ sessions)
    // -------------------------------------------------------------------------

    private data class ThreeYearDataset(
        val totalDays: Int,
        val startDayKey: StudyDayKey,
        val endDayKey: StudyDayKey,
        val nowUtcMs: Long,
        val subjects: List<Subject>,
        val subjectsById: Map<String, Subject>,
        val subTopics: List<SubTopic>,
        val subTopicsById: Map<String, SubTopic>,
        val tags: List<Tag>,
        val tagsById: Map<String, Tag>,
        val sessionEntities: List<StudySessionEntity>,
        val sessionModels: List<StudySession>,
        val sessionsByDayKey: Map<Int, List<StudySessionEntity>>,
        val pausesBySessionId: Map<String, List<SessionPauseEntity>>,
        val tagIdsBySessionId: Map<String, List<String>>,
        val totalPauseRows: Int,
        val totalActiveMs: Long,
        val allActiveSegments: List<ActiveSegment>,
        val allDailyRollups: List<DailySubjectRollup>,
        val allHourlyRollups: List<HourlyActivityRollup>,
        val restDays: List<RestDay>,
        val restDayKeySet: Set<StudyDayKey>,
        val dDayGoals: List<DDayGoal>,
        val todos: List<Todo>,
        val customThemes: List<ThemeSpecV1>,
        val sampleActiveDayKey: Int,
        val crossMidnightDayPair: Pair<Int, Int>,
        val crossMidnightSubjectId: String,
    )

    companion object {
        private val sharedThreeYearDataset: ThreeYearDataset by lazy { buildThreeYearDataset() }

        private fun buildThreeYearDataset(): ThreeYearDataset {
            val rng = Random(20261226)
            val totalDays = 1_095 // 3 full years
            val endDate = LocalDate.of(2026, 12, 26)
            val startDate = endDate.minusDays((totalDays - 1).toLong())
            val startDayKey = StudyDayKey.fromLocalDate(startDate)
            val endDayKey = StudyDayKey.fromLocalDate(endDate)
            val nowUtcMs = endDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() - 1_000L

            val subjectNames = listOf(
                "Mathematics, \"Calculus\"", // Tests RFC 4180 comma & quote escaping!
                "Organic Chemistry",
                "Algorithms & DS",
                "Classical Physics",
                "World Literature",
                "Macroeconomics",
                "Linear Algebra",
                "Systems Architecture",
            )
            val subjects = subjectNames.mapIndexed { idx, name ->
                Subject(
                    id = "subj_$idx",
                    name = name,
                    colorSlotIndex = idx,
                    colorHex = StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS[idx],
                    dailyGoalSec = 3_600,
                    weeklyGoalSec = 7 * 3_600,
                    sortOrder = idx,
                    createdAtMs = 1_000L + idx,
                    updatedAtMs = 1_000L + idx,
                )
            }
            val subjectsById = subjects.associateBy { it.id }

            val subTopics = subjects.flatMap { subj ->
                (0..1).map { t ->
                    SubTopic(
                        id = "${subj.id}_st_$t",
                        subjectId = subj.id,
                        name = "Unit ${t + 1}",
                        sortOrder = t,
                        createdAtMs = 1_000L,
                        updatedAtMs = 1_000L,
                    )
                }
            }
            val subTopicsById = subTopics.associateBy { it.id }

            val tags = listOf("DeepFocus", "ExamPrep", "ProblemSet", "Review").mapIndexed { idx, name ->
                Tag(
                    id = "tag_$idx",
                    name = name,
                    sortOrder = idx,
                    createdAtMs = 1_000L,
                    updatedAtMs = 1_000L,
                )
            }
            val tagsById = tags.associateBy { it.id }

            val sessionEntities = ArrayList<StudySessionEntity>(11_500)
            val pausesBySessionId = HashMap<String, List<SessionPauseEntity>>(11_500)
            val tagIdsBySessionId = HashMap<String, List<String>>(11_500)
            val restDays = mutableListOf<RestDay>()

            val crossMidnightOffset = 500
            val crossMidnightDay1Key = StudyDayKey.fromLocalDate(startDate.plusDays(crossMidnightOffset.toLong())).value
            val crossMidnightDay2Key = StudyDayKey.fromLocalDate(startDate.plusDays((crossMidnightOffset + 1).toLong())).value
            val crossMidnightSubjectId = subjects[0].id
            var sampleActiveDayKey = endDayKey.value
            var totalPauseRows = 0
            var sessionCounter = 0

            for (d in 0 until totalDays) {
                val date = startDate.plusDays(d.toLong())
                val dayKey = StudyDayKey.fromLocalDate(date)
                val dayStartUtc = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

                // 1 rest day every 14 days (never on cross-midnight benchmark days or anchor endDate)
                val isRestDay = (d % 14 == 6) &&
                    d != crossMidnightOffset &&
                    d != crossMidnightOffset + 1 &&
                    d != totalDays - 1
                if (isRestDay) {
                    restDays += RestDay(
                        studyDayKey = dayKey,
                        note = "Planned recovery day",
                        createdAtUtcMs = dayStartUtc,
                    )
                    continue
                }
                if (d == totalDays - 10) {
                    sampleActiveDayKey = dayKey.value
                }

                // 11 non-overlapping sessions per active day (~1,017 active days * 11 = ~11,187 sessions)
                // Each session has 1–2 interrupting pauses -> ~28,000+ active segments!
                var cursorUtc = dayStartUtc + 7L * 3_600_000L // Start at 07:00 UTC
                for (k in 0 until 11) {
                    val sid = subjects[(d + k) % subjects.size].id
                    val sessionId = "sess_${sessionCounter++}"
                    val subTopicId = "${sid}_st_${k % 2}"

                    val block1Min = 8 + rng.nextInt(18)  // 8–25m
                    val block2Min = 10 + rng.nextInt(20) // 10–29m
                    val hasThirdBlock = (k % 2 == 0)
                    val block3Min = if (hasThirdBlock) 8 + rng.nextInt(14) else 0

                    val block1Ms = block1Min * 60_000L
                    val block2Ms = block2Min * 60_000L
                    val block3Ms = block3Min * 60_000L

                    val pause1Ms = 60_000L // 60s > 15s -> interrupting split
                    val gracePauseMs = if (k % 3 == 0) 10_000L else 0L // 10s <= 15s -> merged
                    val pause2Ms = if (hasThirdBlock) 90_000L else 0L

                    val startUtc = cursorUtc
                    var pCursor = startUtc
                    val sessionPauses = mutableListOf<SessionPauseEntity>()

                    pCursor += block1Ms
                    sessionPauses += SessionPauseEntity(
                        id = "${sessionId}_p1",
                        sessionId = sessionId,
                        pauseStartUtcMs = pCursor,
                        pauseEndUtcMs = pCursor + pause1Ms,
                        durationMs = pause1Ms,
                        reason = PauseReason.USER_MANUAL.name,
                    )
                    pCursor += pause1Ms

                    if (gracePauseMs > 0L) {
                        val half = block2Ms / 2L
                        pCursor += half
                        sessionPauses += SessionPauseEntity(
                            id = "${sessionId}_pg",
                            sessionId = sessionId,
                            pauseStartUtcMs = pCursor,
                            pauseEndUtcMs = pCursor + gracePauseMs,
                            durationMs = gracePauseMs,
                            reason = PauseReason.USER_MANUAL.name,
                        )
                        pCursor += gracePauseMs + (block2Ms - half)
                    } else {
                        pCursor += block2Ms
                    }

                    if (hasThirdBlock) {
                        sessionPauses += SessionPauseEntity(
                            id = "${sessionId}_p2",
                            sessionId = sessionId,
                            pauseStartUtcMs = pCursor,
                            pauseEndUtcMs = pCursor + pause2Ms,
                            durationMs = pause2Ms,
                            reason = PauseReason.PHONE_CALL.name,
                        )
                        pCursor += pause2Ms + block3Ms
                    }

                    val endUtc = pCursor
                    val activeMs = block1Ms + block2Ms + block3Ms
                    val pausedMs = pause1Ms + gracePauseMs + pause2Ms
                    val interruptingCount = if (hasThirdBlock) 2 else 1
                    val longestMs = maxOf(block1Ms, block2Ms, block3Ms)

                    // Exercise special RFC 4180 characters (quotes, commas, newlines) in notes
                    val note = when (sessionCounter % 50) {
                        0 -> "Solved \"hard\" set,\nreviewed proof"
                        1 -> "Topic A, Topic B"
                        else -> null
                    }

                    sessionEntities += StudySessionEntity(
                        id = sessionId,
                        subjectId = sid,
                        subTopicId = subTopicId,
                        timerMode = if (k % 3 == 0) TimerMode.POMODORO.name else TimerMode.STOPWATCH.name,
                        startUtcMs = startUtc,
                        endUtcMs = endUtc,
                        activeDurationMs = activeMs,
                        overtimeMs = if (k % 3 == 0) 60_000L else 0L,
                        pausedDurationMs = pausedMs,
                        pauseCount = interruptingCount,
                        longestUninterruptedMs = longestMs,
                        studyDayKey = dayKey.value,
                        timezoneId = "UTC",
                        utcOffsetMin = 0,
                        dayResetMinutes = 0,
                        splitGroupId = null,
                        isManualEntry = false,
                        note = note,
                        createdAtMs = startUtc,
                        updatedAtMs = endUtc,
                        deletedAtMs = null,
                    )
                    pausesBySessionId[sessionId] = sessionPauses
                    totalPauseRows += sessionPauses.size
                    tagIdsBySessionId[sessionId] = listOf(tags[k % tags.size].id)

                    cursorUtc = endUtc + 5 * 60_000L // 5m gap between sessions
                }

                // Inject a dedicated cross-midnight uninterrupted 50m session (5m + 45m) sharing splitGroupId
                if (d == crossMidnightOffset) {
                    val midnightUtc = dayStartUtc + 86_400_000L
                    val splitId1 = "sess_split_day1"
                    val splitId2 = "sess_split_day2"
                    sessionEntities += StudySessionEntity(
                        id = splitId1,
                        subjectId = crossMidnightSubjectId,
                        timerMode = TimerMode.STOPWATCH.name,
                        startUtcMs = midnightUtc - 5 * 60_000L,
                        endUtcMs = midnightUtc,
                        activeDurationMs = 5 * 60_000L,
                        pausedDurationMs = 0L,
                        pauseCount = 0,
                        longestUninterruptedMs = 5 * 60_000L,
                        studyDayKey = crossMidnightDay1Key,
                        timezoneId = "UTC",
                        utcOffsetMin = 0,
                        dayResetMinutes = 0,
                        splitGroupId = "grp_midnight_stress",
                        createdAtMs = midnightUtc - 5 * 60_000L,
                        updatedAtMs = midnightUtc,
                    )
                    sessionEntities += StudySessionEntity(
                        id = splitId2,
                        subjectId = crossMidnightSubjectId,
                        timerMode = TimerMode.STOPWATCH.name,
                        startUtcMs = midnightUtc,
                        endUtcMs = midnightUtc + 45 * 60_000L,
                        activeDurationMs = 45 * 60_000L,
                        pausedDurationMs = 0L,
                        pauseCount = 0,
                        longestUninterruptedMs = 45 * 60_000L,
                        studyDayKey = crossMidnightDay2Key,
                        timezoneId = "UTC",
                        utcOffsetMin = 0,
                        dayResetMinutes = 0,
                        splitGroupId = "grp_midnight_stress",
                        createdAtMs = midnightUtc,
                        updatedAtMs = midnightUtc + 45 * 60_000L,
                    )
                }
            }

            // Compute genuine RollupCalculator projections across all 1,095 days!
            val sessionsByDayKey = sessionEntities.groupBy { it.studyDayKey }
            val allDayKeys = sessionsByDayKey.keys
            val computedAll = RollupCalculator.computeForDays(
                targetDayKeys = allDayKeys,
                sessions = sessionEntities,
                pausesBySessionId = pausesBySessionId,
                dayResetMinutes = 0,
                nowUtcMs = nowUtcMs,
            )

            val allActiveSegments = computedAll.activeSegments.map { it.toModel() }
            val allDailyRollups = computedAll.dailySubjectRollups.map { it.toModel() }
            val allHourlyRollups = computedAll.hourlyActivityRollups.map { it.toModel() }
            val sessionModels = sessionEntities.map { it.toModel() }

            val dDayGoals = listOf(
                DDayGoal(
                    id = "goal_finals",
                    title = "Graduate Comprehensive Exam",
                    startDayKey = endDayKey.minusDays(180),
                    targetDayKey = endDayKey.plusDays(45),
                    targetTotalHours = 900.0,
                    linkedSubjectIds = setOf("subj_0", "subj_1", "subj_2", "subj_3"),
                    isPinned = true,
                    plannedRestWeekdaysMask = RecurrenceMask.NONE,
                    createdAtUtcMs = 1_000L,
                    updatedAtUtcMs = 1_000L,
                ),
                DDayGoal(
                    id = "goal_paper",
                    title = "Thesis Submission",
                    startDayKey = endDayKey.minusDays(90),
                    targetDayKey = endDayKey.plusDays(90),
                    targetTotalHours = 400.0,
                    linkedSubjectIds = setOf("subj_4", "subj_5"),
                    isPinned = false,
                    createdAtUtcMs = 2_000L,
                    updatedAtUtcMs = 2_000L,
                ),
            )

            val todos = listOf(
                Todo(
                    id = "todo_1",
                    subjectId = "subj_0",
                    title = "Review Fourier transforms",
                    targetDayKey = endDayKey,
                    createdAtUtcMs = 1_000L,
                    updatedAtUtcMs = 1_000L,
                ),
            )

            val customThemes = listOf(
                StarterThemes.ObsidianStudio.copy(
                    id = "custom_obsidian_amber",
                    name = "Obsidian Amber",
                    accentHex = "#F4B860",
                    isBuiltIn = false,
                ),
                StarterThemes.NordicFrost.copy(
                    id = "custom_glacier_pure",
                    name = "Pure Glacier",
                    oledTrueBlack = true,
                    isBuiltIn = false,
                ),
            )

            return ThreeYearDataset(
                totalDays = totalDays,
                startDayKey = startDayKey,
                endDayKey = endDayKey,
                nowUtcMs = nowUtcMs,
                subjects = subjects,
                subjectsById = subjectsById,
                subTopics = subTopics,
                subTopicsById = subTopicsById,
                tags = tags,
                tagsById = tagsById,
                sessionEntities = sessionEntities,
                sessionModels = sessionModels,
                sessionsByDayKey = sessionsByDayKey,
                pausesBySessionId = pausesBySessionId,
                tagIdsBySessionId = tagIdsBySessionId,
                totalPauseRows = totalPauseRows,
                totalActiveMs = sessionEntities.sumOf { it.activeDurationMs },
                allActiveSegments = allActiveSegments,
                allDailyRollups = allDailyRollups,
                allHourlyRollups = allHourlyRollups,
                restDays = restDays,
                restDayKeySet = restDays.map { it.studyDayKey }.toSet(),
                dDayGoals = dDayGoals,
                todos = todos,
                customThemes = customThemes,
                sampleActiveDayKey = sampleActiveDayKey,
                crossMidnightDayPair = crossMidnightDay1Key to crossMidnightDay2Key,
                crossMidnightSubjectId = crossMidnightSubjectId,
            )
        }
    }
}
