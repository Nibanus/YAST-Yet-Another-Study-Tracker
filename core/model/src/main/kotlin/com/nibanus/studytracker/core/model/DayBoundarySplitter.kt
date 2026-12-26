package com.nibanus.studytracker.core.model

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * Pause interval within a study session.
 */
@Serializable
data class PauseSpan(
    val startUtcMs: Long,
    val endUtcMs: Long,
    val reason: PauseReason = PauseReason.USER_MANUAL,
) {
    val durationMs: Long
        get() = (endUtcMs - startUtcMs).coerceAtLeast(0L)
}

/**
 * Continuous uninterrupted active block inside a logical study day.
 *
 * [durationMs] is the net active duration contributed by this block inside its logical day.
 * [continuousBlockDurationMs] is the full uninterrupted active duration including any adjacent
 * continuation across a day-reset boundary linked by `splitGroupId` (always `>= durationMs`).
 */
@Serializable
data class ActiveTimeSpan(
    val startUtcMs: Long,
    val endUtcMs: Long,
    val durationMs: Long,
    val continuousBlockDurationMs: Long = durationMs,
)

/**
 * Single logical-day session piece produced by [DayBoundarySplitter].
 */
@Serializable
data class SplitSessionPiece(
    val studyDayKey: StudyDayKey,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val activeDurationMs: Long,
    val pausedDurationMs: Long,
    /** Count of interrupting pauses strictly exceeding `pauseMergeGraceSec`. */
    val pauseCount: Int,
    /** Longest continuous uninterrupted block strictly within this day piece. */
    val longestUninterruptedMs: Long,
    /**
     * Longest uninterrupted block touching this day piece, preserving cross-boundary continuity
     * across [splitGroupId] so late-night sessions crossing reset are never penalized.
     */
    val effectiveLongestUninterruptedMs: Long,
    /** Shared group UUID when the session spanned multiple logical days (or inherited from input). */
    val splitGroupId: String?,
    /** Clipped pause spans belonging to this logical day piece (all pauses preserved for lossless history). */
    val pauses: List<PauseSpan>,
    /** Uninterrupted active blocks (merged across micro-pauses <= grace) inside this logical day piece. */
    val activeBlocks: List<ActiveTimeSpan>,
    /** Local UTC offset in minutes at [startUtcMs] in the recording timezone. */
    val utcOffsetMin: Int,
)

/**
 * Pure deterministic splitter dividing a study session (`[startUtcMs, endUtcMs)` minus [pauses])
 * across logical-day reset boundaries ([dayResetMinutes]) using DST-safe [ZoneId] rules.
 *
 * Guarantees:
 * - Zero millisecond loss or inflation across DST spring-forward (23h) and fall-back (25h) days.
 * - Overlapping or touching pauses are normalized deterministically before splitting.
 * - Micro-pauses with `duration <= pauseMergeGraceSec` merge adjacent active spans into a single
 *   uninterrupted focus block without inventing fake active time or fracturing deep work.
 * - Sessions crossing one or more day-reset boundaries receive a shared [splitGroupId], and each
 *   split block carries its full cross-boundary [ActiveTimeSpan.continuousBlockDurationMs].
 * - Logical days with zero active duration (e.g., paused continuously across midnight) are omitted.
 */
object DayBoundarySplitter {

    fun split(
        startUtcMs: Long,
        endUtcMs: Long,
        pauses: List<PauseSpan> = emptyList(),
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseMergeGraceSec: Int = TimerDefaults.PAUSE_MERGE_GRACE_SEC,
        existingSplitGroupId: String? = null,
        splitGroupIdProvider: () -> String = UuidV7::generate,
    ): List<SplitSessionPiece> {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        require(pauseMergeGraceSec >= 0) { "pauseMergeGraceSec must be >= 0, got $pauseMergeGraceSec" }
        if (endUtcMs <= startUtcMs) return emptyList()

        val graceMs = pauseMergeGraceSec.toLong() * 1_000L
        val normalizedPauses = normalizePauses(startUtcMs, endUtcMs, pauses)
        val rawActiveSpans = subtractIntervals(startUtcMs, endUtcMs, normalizedPauses)
        if (rawActiveSpans.isEmpty()) return emptyList()

        // Partition pauses into interrupting (> graceMs) vs micro-grace (<= graceMs) BEFORE clipping
        // at day boundaries, so a <=15s pause straddling midnight still merges uninterrupted blocks.
        val interruptingPauses = normalizedPauses.filter { it.durationMs > graceMs }
        val continuousEnvelopes = subtractIntervals(startUtcMs, endUtcMs, interruptingPauses)

        // Build global uninterrupted blocks with their full cross-boundary net active duration.
        val globalBlocks = continuousEnvelopes.mapNotNull { (envStart, envEnd) ->
            val innerActive = rawActiveSpans.mapNotNull { (aStart, aEnd) ->
                val s = maxOf(aStart, envStart)
                val e = minOf(aEnd, envEnd)
                if (e > s) s to e else null
            }
            if (innerActive.isEmpty()) {
                null
            } else {
                GlobalContinuousBlock(
                    startUtcMs = innerActive.first().first,
                    endUtcMs = innerActive.last().second,
                    totalActiveMs = innerActive.sumOf { it.second - it.first },
                    rawActiveSpans = innerActive,
                )
            }
        }

        // Enumerate all logical study days intersected by [startUtcMs, endUtcMs).
        val firstDay = StudyDayKey.fromInstant(startUtcMs, zoneId, dayResetMinutes)
        val lastDay = StudyDayKey.fromInstant(endUtcMs - 1L, zoneId, dayResetMinutes)

        val candidatePieces = mutableListOf<RawDayPiece>()
        var currentDay = firstDay
        while (currentDay <= lastDay) {
            val dayStartMs = currentDay.dayStartUtcMs(zoneId, dayResetMinutes)
            val dayEndMs = currentDay.dayEndUtcMs(zoneId, dayResetMinutes)
            val pieceWindowStart = maxOf(startUtcMs, dayStartMs)
            val pieceWindowEnd = minOf(endUtcMs, dayEndMs)

            if (pieceWindowEnd > pieceWindowStart) {
                // Clip uninterrupted blocks into this logical day while retaining full continuous duration.
                val dayBlocks = mutableListOf<ActiveTimeSpan>()
                var dayActiveMs = 0L
                for (block in globalBlocks) {
                    val clippedRaw = block.rawActiveSpans.mapNotNull { (aStart, aEnd) ->
                        val s = maxOf(aStart, pieceWindowStart)
                        val e = minOf(aEnd, pieceWindowEnd)
                        if (e > s) s to e else null
                    }
                    if (clippedRaw.isNotEmpty()) {
                        val netMs = clippedRaw.sumOf { it.second - it.first }
                        dayActiveMs += netMs
                        dayBlocks += ActiveTimeSpan(
                            startUtcMs = clippedRaw.first().first,
                            endUtcMs = clippedRaw.last().second,
                            durationMs = netMs,
                            continuousBlockDurationMs = block.totalActiveMs,
                        )
                    }
                }

                // Omit days that contain zero active study time (e.g., entirely paused across midnight).
                if (dayActiveMs > 0L) {
                    val clippedPauses = mutableListOf<PauseSpan>()
                    var dayPausedMs = 0L
                    var interruptingCount = 0
                    for (pause in normalizedPauses) {
                        val ps = maxOf(pause.startUtcMs, pieceWindowStart)
                        val pe = minOf(pause.endUtcMs, pieceWindowEnd)
                        if (pe > ps) {
                            val span = PauseSpan(ps, pe, pause.reason)
                            clippedPauses += span
                            dayPausedMs += span.durationMs
                            if (pause.durationMs > graceMs) {
                                interruptingCount += 1
                            }
                        }
                    }

                    val offsetSec = zoneId.rules.getOffset(Instant.ofEpochMilli(pieceWindowStart)).totalSeconds
                    candidatePieces += RawDayPiece(
                        studyDayKey = currentDay,
                        startUtcMs = pieceWindowStart,
                        endUtcMs = pieceWindowEnd,
                        activeDurationMs = dayActiveMs,
                        pausedDurationMs = dayPausedMs,
                        pauseCount = interruptingCount,
                        longestUninterruptedMs = dayBlocks.maxOf { it.durationMs },
                        effectiveLongestUninterruptedMs = dayBlocks.maxOf { it.continuousBlockDurationMs },
                        pauses = clippedPauses,
                        activeBlocks = dayBlocks,
                        utcOffsetMin = offsetSec / 60,
                    )
                }
            }

            currentDay = currentDay.plusDays(1)
        }

        if (candidatePieces.isEmpty()) return emptyList()

        val assignedSplitGroupId = when {
            existingSplitGroupId != null -> existingSplitGroupId
            candidatePieces.size > 1 -> splitGroupIdProvider()
            else -> null
        }

        return candidatePieces.map { raw ->
            SplitSessionPiece(
                studyDayKey = raw.studyDayKey,
                startUtcMs = raw.startUtcMs,
                endUtcMs = raw.endUtcMs,
                activeDurationMs = raw.activeDurationMs,
                pausedDurationMs = raw.pausedDurationMs,
                pauseCount = raw.pauseCount,
                longestUninterruptedMs = raw.longestUninterruptedMs,
                effectiveLongestUninterruptedMs = raw.effectiveLongestUninterruptedMs,
                splitGroupId = assignedSplitGroupId,
                pauses = raw.pauses,
                activeBlocks = raw.activeBlocks,
                utcOffsetMin = raw.utcOffsetMin,
            )
        }
    }

    /**
     * Clamps [pauses] to `[windowStartMs, windowEndMs]`, drops empty spans, sorts chronologically,
     * and merges overlapping or touching pauses into canonical disjoint intervals.
     */
    fun normalizePauses(
        windowStartMs: Long,
        windowEndMs: Long,
        pauses: List<PauseSpan>,
    ): List<PauseSpan> {
        if (pauses.isEmpty() || windowEndMs <= windowStartMs) return emptyList()
        val clamped = pauses.mapNotNull { pause ->
            val s = maxOf(pause.startUtcMs, windowStartMs)
            val e = minOf(pause.endUtcMs, windowEndMs)
            if (e > s) PauseSpan(s, e, pause.reason) else null
        }.sortedWith(compareBy<PauseSpan> { it.startUtcMs }.thenBy { it.endUtcMs })

        if (clamped.isEmpty()) return emptyList()

        val merged = ArrayList<PauseSpan>(clamped.size)
        var current = clamped[0]
        for (i in 1 until clamped.size) {
            val next = clamped[i]
            if (next.startUtcMs <= current.endUtcMs) {
                current = current.copy(endUtcMs = maxOf(current.endUtcMs, next.endUtcMs))
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    private fun subtractIntervals(
        windowStartMs: Long,
        windowEndMs: Long,
        sortedDisjointExclusions: List<PauseSpan>,
    ): List<Pair<Long, Long>> {
        if (windowEndMs <= windowStartMs) return emptyList()
        val result = ArrayList<Pair<Long, Long>>(sortedDisjointExclusions.size + 1)
        var cursor = windowStartMs
        for (exclusion in sortedDisjointExclusions) {
            if (exclusion.startUtcMs > cursor) {
                result += cursor to exclusion.startUtcMs
            }
            if (exclusion.endUtcMs > cursor) {
                cursor = exclusion.endUtcMs
            }
        }
        if (cursor < windowEndMs) {
            result += cursor to windowEndMs
        }
        return result
    }

    private data class GlobalContinuousBlock(
        val startUtcMs: Long,
        val endUtcMs: Long,
        val totalActiveMs: Long,
        val rawActiveSpans: List<Pair<Long, Long>>,
    )

    private data class RawDayPiece(
        val studyDayKey: StudyDayKey,
        val startUtcMs: Long,
        val endUtcMs: Long,
        val activeDurationMs: Long,
        val pausedDurationMs: Long,
        val pauseCount: Int,
        val longestUninterruptedMs: Long,
        val effectiveLongestUninterruptedMs: Long,
        val pauses: List<PauseSpan>,
        val activeBlocks: List<ActiveTimeSpan>,
        val utcOffsetMin: Int,
    )
}
