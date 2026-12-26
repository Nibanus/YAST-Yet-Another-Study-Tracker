package com.nibanus.studytracker.core.database.rollup

import com.nibanus.studytracker.core.database.entity.ActiveSegmentEntity
import com.nibanus.studytracker.core.database.entity.DailyDurationBucketEntity
import com.nibanus.studytracker.core.database.entity.DailySubjectRollupEntity
import com.nibanus.studytracker.core.database.entity.HourlyActivityRollupEntity
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.model.DayBoundarySplitter
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.PauseSpan
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * Deterministic materialized rollup projection for a set of logical study days.
 */
data class ComputedRollups(
    val activeSegments: List<ActiveSegmentEntity>,
    val dailySubjectRollups: List<DailySubjectRollupEntity>,
    val hourlyActivityRollups: List<HourlyActivityRollupEntity>,
    val dailyDurationBuckets: List<DailyDurationBucketEntity>,
)

/**
 * Pure JVM deterministic rollup calculator powering [RollupRebuilder].
 *
 * Computes:
 * - `active_segments` (uninterrupted blocks merged across pauses `<= pauseGraceMs`)
 * - `daily_subject_rollups` (totals, deep work `>= 25m/45m`, `< 10m` micro-fragmentation, longest block)
 * - `hourly_activity_rollups` (wall-clock hour slices for the 24x7 Circadian Matrix, DST-safe)
 * - `daily_duration_buckets` (7-bin session-length histogram `0..6`)
 *
 * Cross-boundary continuity:
 * Sibling sessions sharing a non-null `split_group_id` are evaluated jointly so uninterrupted
 * focus blocks spanning a day-reset boundary (default `00:00` midnight or custom `04:00 AM`)
 * retain their true combined uninterrupted span for `is_deep_25`, `is_deep_45`,
 * `longest_uninterrupted_ms`, `micro_under_10_ms`, and duration bucket classification.
 */
object RollupCalculator {

    private const val MIN_10_MS: Long = 10L * 60_000L
    private const val MIN_20_MS: Long = 20L * 60_000L
    private const val MIN_30_MS: Long = 30L * 60_000L
    private const val MIN_45_MS: Long = 45L * 60_000L
    private const val MIN_60_MS: Long = 60L * 60_000L
    private const val MIN_90_MS: Long = 90L * 60_000L

    /**
     * Classifies an uninterrupted focus block duration into the canonical 7 histogram buckets:
     * `0: <10m`, `1: 10-20m`, `2: 20-30m`, `3: 30-45m`, `4: 45-60m`, `5: 60-90m`, `6: 90m+`.
     */
    fun classifyDurationBucket(durationMs: Long): Int = when {
        durationMs < MIN_10_MS -> 0
        durationMs < MIN_20_MS -> 1
        durationMs < MIN_30_MS -> 2
        durationMs < MIN_45_MS -> 3
        durationMs < MIN_60_MS -> 4
        durationMs < MIN_90_MS -> 5
        else -> 6
    }

    /**
     * Deterministically computes all 4 materialized rollup tables for [targetDayKeys].
     *
     * [sessions] MUST contain all non-deleted sessions on [targetDayKeys] AND should include any
     * non-deleted sibling sessions sharing a `split_group_id` with them so cross-boundary
     * continuity is exact even when rebuilding a single day.
     */
    fun computeForDays(
        targetDayKeys: Set<Int>,
        sessions: List<StudySessionEntity>,
        pausesBySessionId: Map<String, List<SessionPauseEntity>>,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): ComputedRollups {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        require(pauseGraceMs >= 0L) { "pauseGraceMs must be >= 0, got $pauseGraceMs" }

        if (targetDayKeys.isEmpty()) {
            return ComputedRollups(emptyList(), emptyList(), emptyList(), emptyList())
        }

        val liveSessions = sessions
            .filter { it.deletedAtMs == null && it.endUtcMs > it.startUtcMs && it.activeDurationMs > 0L }
            .sortedBy { it.startUtcMs }

        if (liveSessions.isEmpty()) {
            return ComputedRollups(emptyList(), emptyList(), emptyList(), emptyList())
        }

        // Precompute merged pauses per split_group_id so a pause clipped across midnight
        // (e.g., 10s + 10s = 20s > 15s grace) is evaluated by its true unclipped duration.
        val mergedGroupPausesByKey: Map<Pair<String, String>, List<PauseSpan>> =
            buildMergedSplitGroupPauses(liveSessions, pausesBySessionId)

        // Step 1: Decompose every live session (target + siblings) into uninterrupted blocks.
        val allSessionDecompositions = liveSessions.map { session ->
            decomposeSession(
                session = session,
                rawPauseEntities = pausesBySessionId[session.id].orEmpty(),
                mergedGroupPauses = session.splitGroupId?.let { gid ->
                    mergedGroupPausesByKey[gid to session.subjectId]
                },
                pauseGraceMs = pauseGraceMs,
            )
        }

        // Step 2: Chain cross-boundary uninterrupted blocks across sibling sessions sharing split_group_id.
        applySplitGroupContinuity(allSessionDecompositions, pauseGraceMs)

        // Step 3: Materialize all 4 rollup projections strictly for targetDayKeys.
        val segmentsOut = mutableListOf<ActiveSegmentEntity>()
        val dailyAcc = linkedMapOf<Pair<Int, String>, DailyAcc>()
        val hourlyAcc = linkedMapOf<Triple<Int, Int, String>, HourlyAcc>()
        val bucketAcc = linkedMapOf<Triple<Int, String, Int>, BucketAcc>()

        for (decomp in allSessionDecompositions) {
            val session = decomp.session
            if (session.studyDayKey !in targetDayKeys) continue
            if (decomp.blocks.isEmpty()) continue

            val dayKey = StudyDayKey(session.studyDayKey)
            val zoneId = decomp.zoneId
            val dayStartUtcMs = dayKey.dayStartUtcMs(zoneId, dayResetMinutes)
            val dayEndUtcMs = dayKey.dayEndUtcMs(zoneId, dayResetMinutes)
            val isoWeekday = dayKey.isoWeekday

            val dAcc = dailyAcc.getOrPut(session.studyDayKey to session.subjectId) {
                DailyAcc(
                    studyDayKey = session.studyDayKey,
                    subjectId = session.subjectId,
                    firstStartUtcMs = session.startUtcMs,
                    lastEndUtcMs = session.endUtcMs,
                )
            }
            dAcc.sessionCount += 1
            dAcc.totalPausedMs += session.pausedDurationMs.coerceAtLeast(0L)
            dAcc.pauseCount += decomp.effectivePauseCount
            dAcc.firstStartUtcMs = minOf(dAcc.firstStartUtcMs, session.startUtcMs)
            dAcc.lastEndUtcMs = maxOf(dAcc.lastEndUtcMs, session.endUtcMs)

            for (block in decomp.blocks) {
                val effectiveMs = block.effectiveDurationMs
                val isDeep25 = effectiveMs >= TimerDefaults.DEEP_WORK_THRESHOLD_25M_MS
                val isDeep45 = effectiveMs >= TimerDefaults.DEEP_WORK_THRESHOLD_45M_MS
                val isMicro10 = effectiveMs < TimerDefaults.MICRO_FRAGMENTATION_THRESHOLD_10M_MS

                val (startMin, endMin) = computeDayMinuteBounds(
                    startUtcMs = block.startUtcMs,
                    endUtcMs = block.endUtcMs,
                    durationMs = block.netActiveMs,
                    dayStartUtcMs = dayStartUtcMs,
                    dayEndUtcMs = dayEndUtcMs,
                    zoneId = zoneId,
                    dayResetMinutes = dayResetMinutes,
                )

                segmentsOut += ActiveSegmentEntity(
                    id = 0L,
                    sessionId = session.id,
                    subjectId = session.subjectId,
                    studyDayKey = session.studyDayKey,
                    startUtcMs = block.startUtcMs,
                    endUtcMs = block.endUtcMs,
                    durationMs = block.netActiveMs,
                    startMinuteOfDay = startMin,
                    endMinuteOfDay = endMin,
                    isDeep25 = isDeep25,
                    isDeep45 = isDeep45,
                )

                // Daily subject rollup accumulation
                dAcc.totalActiveMs += block.netActiveMs
                dAcc.segmentCount += 1
                dAcc.longestUninterruptedMs = maxOf(dAcc.longestUninterruptedMs, effectiveMs)
                if (isDeep25) dAcc.deepWorkMs25m += block.netActiveMs
                if (isDeep45) dAcc.deepWorkMs45m += block.netActiveMs
                if (isMicro10) dAcc.microUnder10Ms += block.netActiveMs

                // Duration histogram bucket accumulation (classified by effective uninterrupted span)
                val bucketIdx = classifyDurationBucket(effectiveMs)
                val bAcc = bucketAcc.getOrPut(Triple(session.studyDayKey, session.subjectId, bucketIdx)) {
                    BucketAcc(session.studyDayKey, session.subjectId, bucketIdx)
                }
                bAcc.blockCount += 1
                bAcc.totalMs += block.netActiveMs

                // Hourly wall-clock slicing (DST-safe across spring-forward and fall-back)
                for ((spanStart, spanEnd) in block.rawActiveSpans) {
                    sliceSpanAcrossWallHours(spanStart, spanEnd, zoneId) { hourOfDay, sliceMs ->
                        val hAcc = hourlyAcc.getOrPut(Triple(session.studyDayKey, hourOfDay, session.subjectId)) {
                            HourlyAcc(
                                studyDayKey = session.studyDayKey,
                                hourOfDay = hourOfDay,
                                isoWeekday = isoWeekday,
                                subjectId = session.subjectId,
                            )
                        }
                        hAcc.totalActiveMs += sliceMs
                        if (isDeep25) hAcc.deepWorkMs25m += sliceMs
                        hAcc.sessionIds.add(session.id)
                    }
                }
            }
        }

        val sortedSegments = segmentsOut.sortedWith(
            compareBy<ActiveSegmentEntity> { it.studyDayKey }
                .thenBy { it.startMinuteOfDay }
                .thenBy { it.startUtcMs },
        )

        val dailyEntities = dailyAcc.values
            .sortedWith(compareBy<DailyAcc> { it.studyDayKey }.thenBy { it.subjectId })
            .map { acc ->
                DailySubjectRollupEntity(
                    studyDayKey = acc.studyDayKey,
                    subjectId = acc.subjectId,
                    totalActiveMs = acc.totalActiveMs,
                    totalPausedMs = acc.totalPausedMs,
                    sessionCount = acc.sessionCount,
                    pauseCount = acc.pauseCount,
                    segmentCount = acc.segmentCount,
                    longestUninterruptedMs = acc.longestUninterruptedMs,
                    deepWorkMs25m = acc.deepWorkMs25m,
                    deepWorkMs45m = acc.deepWorkMs45m,
                    microUnder10Ms = acc.microUnder10Ms,
                    firstStartUtcMs = acc.firstStartUtcMs,
                    lastEndUtcMs = acc.lastEndUtcMs,
                    updatedAtMs = nowUtcMs,
                )
            }

        val hourlyEntities = hourlyAcc.values
            .sortedWith(
                compareBy<HourlyAcc> { it.studyDayKey }
                    .thenBy { it.hourOfDay }
                    .thenBy { it.subjectId },
            )
            .map { acc ->
                HourlyActivityRollupEntity(
                    studyDayKey = acc.studyDayKey,
                    hourOfDay = acc.hourOfDay,
                    isoWeekday = acc.isoWeekday,
                    subjectId = acc.subjectId,
                    totalActiveMs = acc.totalActiveMs,
                    deepWorkMs25m = acc.deepWorkMs25m,
                    sessionCount = acc.sessionIds.size,
                )
            }

        val bucketEntities = bucketAcc.values
            .sortedWith(
                compareBy<BucketAcc> { it.studyDayKey }
                    .thenBy { it.subjectId }
                    .thenBy { it.bucketIdx },
            )
            .map { acc ->
                DailyDurationBucketEntity(
                    studyDayKey = acc.studyDayKey,
                    subjectId = acc.subjectId,
                    bucketIdx = acc.bucketIdx,
                    blockCount = acc.blockCount,
                    totalMs = acc.totalMs,
                )
            }

        return ComputedRollups(
            activeSegments = sortedSegments,
            dailySubjectRollups = dailyEntities,
            hourlyActivityRollups = hourlyEntities,
            dailyDurationBuckets = bucketEntities,
        )
    }

    private fun buildMergedSplitGroupPauses(
        sessions: List<StudySessionEntity>,
        pausesBySessionId: Map<String, List<SessionPauseEntity>>,
    ): Map<Pair<String, String>, List<PauseSpan>> {
        val grouped = sessions
            .filter { it.splitGroupId != null }
            .groupBy { it.splitGroupId!! to it.subjectId }
        if (grouped.isEmpty()) return emptyMap()

        val result = HashMap<Pair<String, String>, List<PauseSpan>>(grouped.size)
        for ((key, groupSessions) in grouped) {
            val minStart = groupSessions.minOf { it.startUtcMs }
            val maxEnd = groupSessions.maxOf { it.endUtcMs }
            val allSpans = groupSessions.flatMap { s ->
                pausesBySessionId[s.id].orEmpty().map { p ->
                    PauseSpan(
                        startUtcMs = p.pauseStartUtcMs,
                        endUtcMs = p.pauseEndUtcMs,
                        reason = runCatching { PauseReason.valueOf(p.reason) }
                            .getOrDefault(PauseReason.USER_MANUAL),
                    )
                }
            }
            result[key] = DayBoundarySplitter.normalizePauses(minStart, maxEnd, allSpans)
        }
        return result
    }

    private fun decomposeSession(
        session: StudySessionEntity,
        rawPauseEntities: List<SessionPauseEntity>,
        mergedGroupPauses: List<PauseSpan>?,
        pauseGraceMs: Long,
    ): SessionDecomposition {
        val zoneId = resolveZoneId(session.timezoneId, session.utcOffsetMin)
        val pauseSpans = rawPauseEntities.map { p ->
            PauseSpan(
                startUtcMs = p.pauseStartUtcMs,
                endUtcMs = p.pauseEndUtcMs,
                reason = runCatching { PauseReason.valueOf(p.reason) }
                    .getOrDefault(PauseReason.USER_MANUAL),
            )
        }

        val normalizedPauses = DayBoundarySplitter.normalizePauses(
            windowStartMs = session.startUtcMs,
            windowEndMs = session.endUtcMs,
            pauses = pauseSpans,
        )

        // Manual entry fallback: if no pause rows were recorded yet activeDurationMs < wall span,
        // synthesize a single exact-duration active span so totals & hourly sums stay 100% invariant.
        if (normalizedPauses.isEmpty()) {
            val wallSpanMs = session.endUtcMs - session.startUtcMs
            val effectiveActiveMs = session.activeDurationMs.coerceIn(0L, wallSpanMs)
            if (effectiveActiveMs <= 0L) {
                return SessionDecomposition(session, zoneId, emptyList(), effectivePauseCount = 0)
            }
            val syntheticEnd = session.startUtcMs + effectiveActiveMs
            val block = MutableBlock(
                session = session,
                startUtcMs = session.startUtcMs,
                endUtcMs = syntheticEnd,
                netActiveMs = effectiveActiveMs,
                rawActiveSpans = listOf(session.startUtcMs to syntheticEnd),
                effectiveDurationMs = effectiveActiveMs,
            )
            return SessionDecomposition(
                session = session,
                zoneId = zoneId,
                blocks = listOf(block),
                effectivePauseCount = session.pauseCount.coerceAtLeast(0),
            )
        }

        fun isInterruptingPause(pause: PauseSpan): Boolean {
            if (pause.durationMs > pauseGraceMs) return true
            if (mergedGroupPauses == null) return false
            // Check if this pause is a clipped piece of a cross-boundary pause > pauseGraceMs.
            val enclosing = mergedGroupPauses.firstOrNull { merged ->
                pause.startUtcMs >= merged.startUtcMs && pause.endUtcMs <= merged.endUtcMs
            }
            return enclosing != null && enclosing.durationMs > pauseGraceMs
        }

        val interruptingPauses = normalizedPauses.filter(::isInterruptingPause)
        val rawActiveSpans = subtractSpans(session.startUtcMs, session.endUtcMs, normalizedPauses)
        val envelopes = subtractSpans(session.startUtcMs, session.endUtcMs, interruptingPauses)

        val blocks = envelopes.mapNotNull { (envStart, envEnd) ->
            val innerActive = rawActiveSpans.mapNotNull { (aStart, aEnd) ->
                val s = maxOf(aStart, envStart)
                val e = minOf(aEnd, envEnd)
                if (e > s) s to e else null
            }
            if (innerActive.isEmpty()) {
                null
            } else {
                val netMs = innerActive.sumOf { it.second - it.first }
                MutableBlock(
                    session = session,
                    startUtcMs = innerActive.first().first,
                    endUtcMs = innerActive.last().second,
                    netActiveMs = netMs,
                    rawActiveSpans = innerActive,
                    effectiveDurationMs = netMs,
                )
            }
        }

        return SessionDecomposition(
            session = session,
            zoneId = zoneId,
            blocks = blocks,
            effectivePauseCount = interruptingPauses.size,
        )
    }

    private fun applySplitGroupContinuity(
        decompositions: List<SessionDecomposition>,
        pauseGraceMs: Long,
    ) {
        val blocksBySplitGroup = decompositions
            .filter { it.session.splitGroupId != null && it.blocks.isNotEmpty() }
            .flatMap { it.blocks }
            .groupBy { it.session.splitGroupId!! to it.session.subjectId }

        for ((_, groupBlocks) in blocksBySplitGroup) {
            if (groupBlocks.size <= 1) continue
            val sorted = groupBlocks.sortedBy { it.startUtcMs }
            val currentChain = mutableListOf(sorted[0])

            fun flushChain() {
                if (currentChain.size > 1) {
                    val combinedMs = currentChain.sumOf { it.netActiveMs }
                    for (b in currentChain) {
                        b.effectiveDurationMs = combinedMs
                    }
                }
                currentChain.clear()
            }

            for (i in 1 until sorted.size) {
                val prev = currentChain.last()
                val next = sorted[i]
                val gapMs = next.startUtcMs - prev.endUtcMs
                val bridgesSiblingSessions = prev.session.id != next.session.id && gapMs <= pauseGraceMs
                if (bridgesSiblingSessions) {
                    currentChain += next
                } else {
                    flushChain()
                    currentChain += next
                }
            }
            flushChain()
        }
    }

    private fun subtractSpans(
        windowStart: Long,
        windowEnd: Long,
        sortedExclusions: List<PauseSpan>,
    ): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>(sortedExclusions.size + 1)
        var cursor = windowStart
        for (ex in sortedExclusions) {
            if (ex.startUtcMs > cursor) {
                out += cursor to ex.startUtcMs
            }
            if (ex.endUtcMs > cursor) {
                cursor = ex.endUtcMs
            }
        }
        if (cursor < windowEnd) {
            out += cursor to windowEnd
        }
        return out
    }

    private fun computeDayMinuteBounds(
        startUtcMs: Long,
        endUtcMs: Long,
        durationMs: Long,
        dayStartUtcMs: Long,
        dayEndUtcMs: Long,
        zoneId: ZoneId,
        dayResetMinutes: Int,
    ): Pair<Int, Int> {
        val startZoned = Instant.ofEpochMilli(startUtcMs).atZone(zoneId)
        val startMin = if (startUtcMs <= dayStartUtcMs) {
            0
        } else {
            (startZoned.hour * 60 + startZoned.minute - dayResetMinutes).mod(1_440)
        }.coerceIn(0, 1_439)

        val rawEndMin = if (endUtcMs >= dayEndUtcMs) {
            1_440
        } else {
            val endZoned = Instant.ofEpochMilli(endUtcMs).atZone(zoneId)
            val shiftedSec = (endZoned.hour * 3_600 + endZoned.minute * 60 + endZoned.second - dayResetMinutes * 60)
                .mod(86_400)
            val hasSubSecond = endZoned.nano > 0
            if (shiftedSec == 0 && !hasSubSecond && endUtcMs > dayStartUtcMs) {
                1_440
            } else {
                val ceilMinutes = (shiftedSec + (if (hasSubSecond) 1 else 0) + 59) / 60
                ceilMinutes.coerceIn(1, 1_440)
            }
        }

        // Guard against DST fall-back repeated wall hours where local endMinute <= startMinute.
        val endMin = if (rawEndMin <= startMin) {
            val durationMinCeil = ((durationMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            (startMin + durationMinCeil).coerceIn(startMin + 1, 1_440)
        } else {
            rawEndMin
        }

        return startMin to endMin
    }

    private inline fun sliceSpanAcrossWallHours(
        spanStartUtcMs: Long,
        spanEndUtcMs: Long,
        zoneId: ZoneId,
        onSlice: (hourOfDay: Int, sliceMs: Long) -> Unit,
    ) {
        var cursor = spanStartUtcMs
        while (cursor < spanEndUtcMs) {
            val zoned = Instant.ofEpochMilli(cursor).atZone(zoneId)
            val hourOfDay = zoned.hour
            val nextBoundary = zoned.truncatedTo(ChronoUnit.HOURS)
                .plusHours(1)
                .toInstant()
                .toEpochMilli()
            val sliceEnd = if (nextBoundary > cursor) minOf(spanEndUtcMs, nextBoundary) else spanEndUtcMs
            val sliceMs = sliceEnd - cursor
            if (sliceMs > 0L) {
                onSlice(hourOfDay, sliceMs)
            }
            cursor = sliceEnd
        }
    }

    private fun resolveZoneId(timezoneId: String, utcOffsetMin: Int): ZoneId =
        runCatching { ZoneId.of(timezoneId) }
            .getOrElse { ZoneOffset.ofTotalSeconds(utcOffsetMin * 60) }

    private class MutableBlock(
        val session: StudySessionEntity,
        val startUtcMs: Long,
        val endUtcMs: Long,
        val netActiveMs: Long,
        val rawActiveSpans: List<Pair<Long, Long>>,
        var effectiveDurationMs: Long,
    )

    private class SessionDecomposition(
        val session: StudySessionEntity,
        val zoneId: ZoneId,
        val blocks: List<MutableBlock>,
        val effectivePauseCount: Int,
    )

    private class DailyAcc(
        val studyDayKey: Int,
        val subjectId: String,
        var firstStartUtcMs: Long,
        var lastEndUtcMs: Long,
        var totalActiveMs: Long = 0L,
        var totalPausedMs: Long = 0L,
        var sessionCount: Int = 0,
        var pauseCount: Int = 0,
        var segmentCount: Int = 0,
        var longestUninterruptedMs: Long = 0L,
        var deepWorkMs25m: Long = 0L,
        var deepWorkMs45m: Long = 0L,
        var microUnder10Ms: Long = 0L,
    )

    private class HourlyAcc(
        val studyDayKey: Int,
        val hourOfDay: Int,
        val isoWeekday: Int,
        val subjectId: String,
        var totalActiveMs: Long = 0L,
        var deepWorkMs25m: Long = 0L,
        val sessionIds: MutableSet<String> = mutableSetOf(),
    )

    private class BucketAcc(
        val studyDayKey: Int,
        val subjectId: String,
        val bucketIdx: Int,
        var blockCount: Int = 0,
        var totalMs: Long = 0L,
    )
}
