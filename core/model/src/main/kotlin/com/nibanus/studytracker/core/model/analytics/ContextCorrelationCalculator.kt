package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import kotlinx.serialization.Serializable

/**
 * Aggregated study volume and average session length for a single [FocusFeel] category.
 */
@Serializable
data class FeelStat(
    val feel: FocusFeel,
    val sessionCount: Int,
    val totalActiveMs: Long,
    val averageDurationMs: Long,
)

/**
 * Deterministic, zero-AI context correlation readout linking daily sleep & energy check-ins and
 * session [FocusFeel] tags with observed study output.
 *
 * Anti-noise guardrail: [highEnergyAvgMs]/[lowEnergyAvgMs] are populated strictly when at least
 * [ContextCorrelationCalculator.MIN_SAMPLE_DAYS] (`2`) sample days exist on BOTH sides; likewise
 * for [goodSleepAvgMs]/[shortSleepAvgMs].
 */
@Serializable
data class ContextCorrelationSummary(
    val highEnergyAvgMs: Long?,
    val lowEnergyAvgMs: Long?,
    val highEnergySampleDays: Int,
    val lowEnergySampleDays: Int,
    val hasEnergyInsight: Boolean,
    val energyDeltaPercent: Float?,
    val goodSleepAvgMs: Long?,
    val shortSleepAvgMs: Long?,
    val goodSleepSampleDays: Int,
    val shortSleepSampleDays: Int,
    val hasSleepInsight: Boolean,
    val sleepDeltaPercent: Float?,
    val feelBreakdown: List<FeelStat>,
    val totalTaggedSessions: Int,
)

/**
 * Pure-JVM deterministic calculator correlating [DailyCheckIn] sleep/energy logs and
 * [StudySession.focusFeel] ratings against daily study rollups.
 */
object ContextCorrelationCalculator {

    /** Minimum sample days required on EACH side before surfacing a comparative average. */
    const val MIN_SAMPLE_DAYS: Int = 2

    /** Energy levels `4..5` count as high-energy days; `1..2` count as low-energy days (`3` neutral). */
    const val HIGH_ENERGY_MIN: Int = 4
    const val LOW_ENERGY_MAX: Int = 2

    /** Sleep `>= 7.0h` (`70` tenths) counts as good sleep; `< 6.0h` (`< 60` tenths) counts as short sleep. */
    const val GOOD_SLEEP_MIN_TENTHS: Int = 70
    const val SHORT_SLEEP_MAX_EXCLUSIVE_TENTHS: Int = 60

    fun compute(
        rollups: List<DailySubjectRollup>,
        checkIns: List<DailyCheckIn>,
        sessions: List<StudySession>,
        subjectFilterId: String? = null,
    ): ContextCorrelationSummary {
        // Aggregate daily study totals from rollups (optionally scoped to a single subject).
        val dailyTotalMsByDay = HashMap<StudyDayKey, Long>()
        for (r in rollups) {
            if (subjectFilterId != null && r.subjectId != subjectFilterId) continue
            if (r.totalActiveMs <= 0L) continue
            dailyTotalMsByDay[r.studyDayKey] =
                (dailyTotalMsByDay[r.studyDayKey] ?: 0L) + r.totalActiveMs
        }

        // Deduplicate check-ins by studyDayKey keeping the most recently updated entry.
        val latestCheckInByDay = LinkedHashMap<StudyDayKey, DailyCheckIn>(checkIns.size)
        for (checkIn in checkIns) {
            val prev = latestCheckInByDay[checkIn.studyDayKey]
            if (prev == null || checkIn.updatedAtUtcMs >= prev.updatedAtUtcMs) {
                latestCheckInByDay[checkIn.studyDayKey] = checkIn
            }
        }

        var highEnergySumMs = 0L
        var highEnergyCount = 0
        var lowEnergySumMs = 0L
        var lowEnergyCount = 0

        var goodSleepSumMs = 0L
        var goodSleepCount = 0
        var shortSleepSumMs = 0L
        var shortSleepCount = 0

        for ((dayKey, checkIn) in latestCheckInByDay) {
            val dayActiveMs = dailyTotalMsByDay[dayKey] ?: 0L

            val energy = checkIn.energyLevel
            if (energy != null) {
                when {
                    energy in HIGH_ENERGY_MIN..DailyCheckIn.MAX_ENERGY_LEVEL -> {
                        highEnergySumMs += dayActiveMs
                        highEnergyCount += 1
                    }
                    energy in DailyCheckIn.MIN_ENERGY_LEVEL..LOW_ENERGY_MAX -> {
                        lowEnergySumMs += dayActiveMs
                        lowEnergyCount += 1
                    }
                }
            }

            val sleepTenths = checkIn.sleepHoursTenths
            if (sleepTenths != null && sleepTenths >= DailyCheckIn.MIN_SLEEP_TENTHS) {
                when {
                    sleepTenths >= GOOD_SLEEP_MIN_TENTHS -> {
                        goodSleepSumMs += dayActiveMs
                        goodSleepCount += 1
                    }
                    sleepTenths < SHORT_SLEEP_MAX_EXCLUSIVE_TENTHS -> {
                        shortSleepSumMs += dayActiveMs
                        shortSleepCount += 1
                    }
                }
            }
        }

        val hasEnergyInsight =
            highEnergyCount >= MIN_SAMPLE_DAYS && lowEnergyCount >= MIN_SAMPLE_DAYS
        val highEnergyAvgMs = if (hasEnergyInsight) highEnergySumMs / highEnergyCount else null
        val lowEnergyAvgMs = if (hasEnergyInsight) lowEnergySumMs / lowEnergyCount else null
        val energyDeltaPercent = if (hasEnergyInsight && lowEnergyAvgMs != null && lowEnergyAvgMs > 0L && highEnergyAvgMs != null) {
            (((highEnergyAvgMs - lowEnergyAvgMs).toDouble() / lowEnergyAvgMs.toDouble()) * 100.0).toFloat()
        } else {
            null
        }

        val hasSleepInsight =
            goodSleepCount >= MIN_SAMPLE_DAYS && shortSleepCount >= MIN_SAMPLE_DAYS
        val goodSleepAvgMs = if (hasSleepInsight) goodSleepSumMs / goodSleepCount else null
        val shortSleepAvgMs = if (hasSleepInsight) shortSleepSumMs / shortSleepCount else null
        val sleepDeltaPercent = if (hasSleepInsight && shortSleepAvgMs != null && shortSleepAvgMs > 0L && goodSleepAvgMs != null) {
            (((goodSleepAvgMs - shortSleepAvgMs).toDouble() / shortSleepAvgMs.toDouble()) * 100.0).toFloat()
        } else {
            null
        }

        // Session FocusFeel breakdown across non-deleted sessions.
        val feelCounts = IntArray(FocusFeel.entries.size)
        val feelSumsMs = LongArray(FocusFeel.entries.size)
        var totalTaggedSessions = 0

        for (session in sessions) {
            if (session.deletedAtMs != null) continue
            if (subjectFilterId != null && session.subjectId != subjectFilterId) continue
            val feel = session.focusFeel ?: continue
            val idx = feel.ordinal
            feelCounts[idx] += 1
            feelSumsMs[idx] += session.activeDurationMs.coerceAtLeast(0L)
            totalTaggedSessions += 1
        }

        val feelBreakdown = FocusFeel.entries.map { feel ->
            val count = feelCounts[feel.ordinal]
            val sum = feelSumsMs[feel.ordinal]
            FeelStat(
                feel = feel,
                sessionCount = count,
                totalActiveMs = sum,
                averageDurationMs = if (count > 0) sum / count else 0L,
            )
        }

        return ContextCorrelationSummary(
            highEnergyAvgMs = highEnergyAvgMs,
            lowEnergyAvgMs = lowEnergyAvgMs,
            highEnergySampleDays = highEnergyCount,
            lowEnergySampleDays = lowEnergyCount,
            hasEnergyInsight = hasEnergyInsight,
            energyDeltaPercent = energyDeltaPercent,
            goodSleepAvgMs = goodSleepAvgMs,
            shortSleepAvgMs = shortSleepAvgMs,
            goodSleepSampleDays = goodSleepCount,
            shortSleepSampleDays = shortSleepCount,
            hasSleepInsight = hasSleepInsight,
            sleepDeltaPercent = sleepDeltaPercent,
            feelBreakdown = feelBreakdown,
            totalTaggedSessions = totalTaggedSessions,
        )
    }
}
