package com.nibanus.studytracker.core.model

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * Single ordered proportional slice inside one 10-minute cell of the YPT 24×6 color grid.
 *
 * [fraction] is the slice's proportional occupancy in `(0f..1f]`; slices within a single
 * [TenMinuteCell] are guaranteed to sum to `<= 1.0f`.
 * [startFraction] and [endFraction] give exact horizontal sub-span coordinates `[0f..1f]`
 * inside the 10-minute slot (e.g., `09:03..09:08` -> `0.3f..0.8f`).
 */
@Serializable
data class TenMinuteSlice(
    val subjectId: String,
    val sessionId: String,
    val fraction: Float,
    val durationMs: Long,
    val startFraction: Float = 0f,
    val endFraction: Float = fraction,
)

/**
 * One 10-minute cell in the 24×6 timetable grid (`logicalHourIndex` 0..23 × `slotIndex` 0..5).
 */
@Serializable
data class TenMinuteCell(
    val logicalHourIndex: Int,
    val slotIndex: Int,
    val wallClockHour: Int,
    val startMinuteOffset: Int,
    val slices: List<TenMinuteSlice> = emptyList(),
    val isDstGap: Boolean = false,
    val isDstRepeated: Boolean = false,
) {
    val isOccupied: Boolean
        get() = slices.isNotEmpty()

    val totalDurationMs: Long
        get() = slices.sumOf { it.durationMs }

    val totalFraction: Float
        get() = slices.fold(0f) { acc, slice -> acc + slice.fraction }.coerceAtMost(1.0f)
}

/**
 * One logical hour row (6 ten-minute cells) of the 24×6 timetable grid.
 */
@Serializable
data class TenMinuteGridRow(
    val logicalHourIndex: Int,
    val displayHourLabel: String,
    val wallClockHour: Int,
    val wallClockMinute: Int,
    val cells: List<TenMinuteCell>,
    val totalActiveMs: Long,
    val isDstGap: Boolean = false,
    val isDstRepeated: Boolean = false,
)

/**
 * Full 24×6 YPT-style proportional color grid anchored to [dayResetMinutes].
 */
@Serializable
data class TenMinuteGrid(
    val studyDayKey: StudyDayKey,
    val dayResetMinutes: Int,
    val dayDurationMinutes: Int,
    val rows: List<TenMinuteGridRow>,
    val totalActiveMs: Long,
) {
    fun cellAt(logicalHourIndex: Int, slotIndex: Int): TenMinuteCell =
        rows[logicalHourIndex].cells[slotIndex]
}

/**
 * Pause cutout positioned along the continuous logical-day timeline axis.
 */
@Serializable
data class PauseCutout(
    val pauseId: String,
    val pauseStartUtcMs: Long,
    val pauseEndUtcMs: Long,
    val startMinuteOfLogicalDay: Float,
    val endMinuteOfLogicalDay: Float,
    val durationMs: Long,
    val reason: PauseReason,
)

/**
 * Continuous timeline block for a session, normalized onto `[0f..dayDurationMinutes]`
 * (1440 normal, 1380 DST spring-forward, 1500 DST fall-back) with exact [pauseCutouts].
 */
@Serializable
data class TimelineBlock(
    val sessionId: String,
    val subjectId: String,
    val subTopicId: String? = null,
    val tagIds: List<String> = emptyList(),
    val timerMode: TimerMode = TimerMode.STOPWATCH,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val activeDurationMs: Long,
    val pausedDurationMs: Long,
    val startMinuteOfLogicalDay: Float,
    val endMinuteOfLogicalDay: Float,
    val pauseCutouts: List<PauseCutout> = emptyList(),
    val isManualEntry: Boolean = false,
    val note: String? = null,
    val isDstRepeatedPass: Boolean = false,
)

/**
 * Normalized continuous timeline layout for one logical study day.
 */
@Serializable
data class TimelineDayLayout(
    val studyDayKey: StudyDayKey,
    val dayResetMinutes: Int,
    val dayStartUtcMs: Long,
    val dayEndUtcMs: Long,
    val dayDurationMinutes: Int,
    val blocks: List<TimelineBlock>,
    val dstGapStartMinute: Int? = null,
    val dstRepeatedStartMinute: Int? = null,
)

/**
 * Pure JVM deterministic calculator producing:
 * 1. The **YPT 24×6 10-Minute Proportional Color Grid** (`computeTenMinuteGrid` /
 *    `computeTenMinuteGridFromSessions`), anchored at [dayResetMinutes] (`00:00`..`06:00`).
 * 2. Normalized continuous 24h timeline coordinates (`computeTimelineLayout` /
 *    `computeTimelineLayoutFromSegments`) with exact `pauseCutouts` and DST 23h/25h safety.
 */
object TimelineGridCalculator {

    private const val HOURS_PER_GRID = 24
    private const val SLOTS_PER_HOUR = 6
    private const val MINUTES_PER_SLOT = 10
    private const val MS_PER_MINUTE = 60_000L
    private const val TEN_MINUTES_MS = MINUTES_PER_SLOT * MS_PER_MINUTE

    private data class RawInterval(
        val subjectId: String,
        val sessionId: String,
        val startUtcMs: Long,
        val endUtcMs: Long,
    )

    private data class RawCellFragment(
        val subjectId: String,
        val sessionId: String,
        val offsetInSlotMs: Long,
        val durationMs: Long,
        val startUtcMs: Long,
    )

    /**
     * Computes the exact 24×6 10-minute proportional color grid from precomputed [activeSegments].
     */
    fun computeTenMinuteGrid(
        studyDayKey: StudyDayKey,
        activeSegments: List<ActiveSegment>,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): TenMinuteGrid {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        val rawIntervals = activeSegments.mapNotNull { seg ->
            if (seg.endUtcMs > seg.startUtcMs && seg.durationMs > 0L) {
                RawInterval(
                    subjectId = seg.subjectId,
                    sessionId = seg.sessionId,
                    startUtcMs = seg.startUtcMs,
                    endUtcMs = seg.endUtcMs,
                )
            } else {
                null
            }
        }
        return buildTenMinuteGrid(
            studyDayKey = studyDayKey,
            intervals = rawIntervals,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
        )
    }

    /**
     * Computes the exact 24×6 10-minute proportional color grid directly from [sessions] and their
     * pauses (subtracting all pauses so micro-breaks appear as crisp unfilled gaps inside each cell).
     */
    fun computeTenMinuteGridFromSessions(
        studyDayKey: StudyDayKey,
        sessions: List<SessionWithDetails>,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): TenMinuteGrid {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        val rawIntervals = mutableListOf<RawInterval>()
        for (details in sessions) {
            val session = details.session
            if (session.deletedAtMs != null || session.endUtcMs <= session.startUtcMs) continue
            val pauseSpans = details.pauses.map { p ->
                PauseSpan(p.pauseStartUtcMs, p.pauseEndUtcMs, p.reason)
            }
            val normalizedPauses = DayBoundarySplitter.normalizePauses(
                windowStartMs = session.startUtcMs,
                windowEndMs = session.endUtcMs,
                pauses = pauseSpans,
            )
            var cursor = session.startUtcMs
            for (pause in normalizedPauses) {
                if (pause.startUtcMs > cursor) {
                    rawIntervals += RawInterval(
                        subjectId = session.subjectId,
                        sessionId = session.id,
                        startUtcMs = cursor,
                        endUtcMs = pause.startUtcMs,
                    )
                }
                if (pause.endUtcMs > cursor) {
                    cursor = pause.endUtcMs
                }
            }
            if (cursor < session.endUtcMs) {
                rawIntervals += RawInterval(
                    subjectId = session.subjectId,
                    sessionId = session.id,
                    startUtcMs = cursor,
                    endUtcMs = session.endUtcMs,
                )
            }
        }
        return buildTenMinuteGrid(
            studyDayKey = studyDayKey,
            intervals = rawIntervals,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
        )
    }

    /**
     * Computes normalized continuous timeline coordinates (`[0f..dayDurationMinutes]`) with exact
     * [PauseCutout] intervals for all non-deleted [sessions] touching [studyDayKey].
     */
    fun computeTimelineLayout(
        studyDayKey: StudyDayKey,
        sessions: List<SessionWithDetails>,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): TimelineDayLayout {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        val dayStartUtcMs = studyDayKey.dayStartUtcMs(zoneId, dayResetMinutes)
        val dayEndUtcMs = studyDayKey.dayEndUtcMs(zoneId, dayResetMinutes)
        val dayDurationMinutes = ((dayEndUtcMs - dayStartUtcMs) / MS_PER_MINUTE).toInt().coerceAtLeast(1)
        val dstInfo = detectDstCharacteristics(dayStartUtcMs, dayEndUtcMs, zoneId)

        val blocks = sessions
            .filter { it.session.deletedAtMs == null && it.session.endUtcMs > it.session.startUtcMs }
            .sortedBy { it.session.startUtcMs }
            .mapNotNull { details ->
                val session = details.session
                val clippedStart = maxOf(session.startUtcMs, dayStartUtcMs)
                val clippedEnd = minOf(session.endUtcMs, dayEndUtcMs)
                if (clippedEnd <= clippedStart) return@mapNotNull null

                val startMin = ((clippedStart - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                    .coerceIn(0f, dayDurationMinutes.toFloat())
                val endMin = ((clippedEnd - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                    .coerceIn(startMin, dayDurationMinutes.toFloat())

                val cutouts = details.pauses
                    .sortedBy { it.pauseStartUtcMs }
                    .mapNotNull { pause ->
                        val ps = maxOf(pause.pauseStartUtcMs, clippedStart)
                        val pe = minOf(pause.pauseEndUtcMs, clippedEnd)
                        if (pe <= ps) return@mapNotNull null
                        val pStartMin = ((ps - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                            .coerceIn(startMin, endMin)
                        val pEndMin = ((pe - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                            .coerceIn(pStartMin, endMin)
                        PauseCutout(
                            pauseId = pause.id,
                            pauseStartUtcMs = ps,
                            pauseEndUtcMs = pe,
                            startMinuteOfLogicalDay = pStartMin,
                            endMinuteOfLogicalDay = pEndMin,
                            durationMs = pe - ps,
                            reason = pause.reason,
                        )
                    }

                val isSecondPass = isInDstSecondPass(clippedStart, zoneId)
                val pausedMs = cutouts.sumOf { it.durationMs }
                val activeMs = if (clippedStart == session.startUtcMs && clippedEnd == session.endUtcMs) {
                    session.activeDurationMs
                } else {
                    ((clippedEnd - clippedStart) - pausedMs).coerceAtLeast(0L)
                }

                TimelineBlock(
                    sessionId = session.id,
                    subjectId = session.subjectId,
                    subTopicId = session.subTopicId,
                    tagIds = details.tagIds,
                    timerMode = session.timerMode,
                    startUtcMs = clippedStart,
                    endUtcMs = clippedEnd,
                    activeDurationMs = activeMs,
                    pausedDurationMs = pausedMs,
                    startMinuteOfLogicalDay = startMin,
                    endMinuteOfLogicalDay = endMin,
                    pauseCutouts = cutouts,
                    isManualEntry = session.isManualEntry,
                    note = session.note,
                    isDstRepeatedPass = isSecondPass,
                )
            }

        return TimelineDayLayout(
            studyDayKey = studyDayKey,
            dayResetMinutes = dayResetMinutes,
            dayStartUtcMs = dayStartUtcMs,
            dayEndUtcMs = dayEndUtcMs,
            dayDurationMinutes = dayDurationMinutes,
            blocks = blocks,
            dstGapStartMinute = dstInfo.gapStartMinute,
            dstRepeatedStartMinute = dstInfo.repeatedStartMinute,
        )
    }

    /**
     * Convenience overload computing continuous timeline blocks directly from [activeSegments]
     * (without pause cutouts).
     */
    fun computeTimelineLayoutFromSegments(
        studyDayKey: StudyDayKey,
        activeSegments: List<ActiveSegment>,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    ): TimelineDayLayout {
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        val dayStartUtcMs = studyDayKey.dayStartUtcMs(zoneId, dayResetMinutes)
        val dayEndUtcMs = studyDayKey.dayEndUtcMs(zoneId, dayResetMinutes)
        val dayDurationMinutes = ((dayEndUtcMs - dayStartUtcMs) / MS_PER_MINUTE).toInt().coerceAtLeast(1)
        val dstInfo = detectDstCharacteristics(dayStartUtcMs, dayEndUtcMs, zoneId)

        val blocks = activeSegments
            .filter { it.endUtcMs > it.startUtcMs && it.durationMs > 0L }
            .sortedBy { it.startUtcMs }
            .mapNotNull { seg ->
                val clippedStart = maxOf(seg.startUtcMs, dayStartUtcMs)
                val clippedEnd = minOf(seg.endUtcMs, dayEndUtcMs)
                if (clippedEnd <= clippedStart) return@mapNotNull null

                val startMin = ((clippedStart - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                    .coerceIn(0f, dayDurationMinutes.toFloat())
                val endMin = ((clippedEnd - dayStartUtcMs).toDouble() / MS_PER_MINUTE.toDouble()).toFloat()
                    .coerceIn(startMin, dayDurationMinutes.toFloat())

                TimelineBlock(
                    sessionId = seg.sessionId,
                    subjectId = seg.subjectId,
                    startUtcMs = clippedStart,
                    endUtcMs = clippedEnd,
                    activeDurationMs = if (clippedStart == seg.startUtcMs && clippedEnd == seg.endUtcMs) {
                        seg.durationMs
                    } else {
                        clippedEnd - clippedStart
                    },
                    pausedDurationMs = 0L,
                    startMinuteOfLogicalDay = startMin,
                    endMinuteOfLogicalDay = endMin,
                    pauseCutouts = emptyList(),
                    isDstRepeatedPass = isInDstSecondPass(clippedStart, zoneId),
                )
            }

        return TimelineDayLayout(
            studyDayKey = studyDayKey,
            dayResetMinutes = dayResetMinutes,
            dayStartUtcMs = dayStartUtcMs,
            dayEndUtcMs = dayEndUtcMs,
            dayDurationMinutes = dayDurationMinutes,
            blocks = blocks,
            dstGapStartMinute = dstInfo.gapStartMinute,
            dstRepeatedStartMinute = dstInfo.repeatedStartMinute,
        )
    }

    /**
     * Formats an elapsed logical-day minute offset (`0..dayDurationMinutes`) into the local wall-clock
     * label (`"HH:mm"`) for continuous timeline axis ticks, cleanly reflecting DST jumps/repeats.
     */
    fun formatLogicalMinuteLabel(
        logicalMinute: Int,
        dayStartUtcMs: Long,
        zoneId: ZoneId,
    ): String {
        val instant = Instant.ofEpochMilli(dayStartUtcMs + logicalMinute.toLong() * MS_PER_MINUTE)
        val zdt = instant.atZone(zoneId)
        return "%02d:%02d".format(zdt.hour, zdt.minute)
    }

    private fun buildTenMinuteGrid(
        studyDayKey: StudyDayKey,
        intervals: List<RawInterval>,
        zoneId: ZoneId,
        dayResetMinutes: Int,
    ): TenMinuteGrid {
        val dayStartUtcMs = studyDayKey.dayStartUtcMs(zoneId, dayResetMinutes)
        val dayEndUtcMs = studyDayKey.dayEndUtcMs(zoneId, dayResetMinutes)
        val dayDurationMinutes = ((dayEndUtcMs - dayStartUtcMs) / MS_PER_MINUTE).toInt().coerceAtLeast(1)

        // 24 rows × 6 slots fragment buckets
        val cellFragments = Array(HOURS_PER_GRID) { Array(SLOTS_PER_HOUR) { mutableListOf<RawCellFragment>() } }
        var totalGridActiveMs = 0L

        for (interval in intervals.sortedBy { it.startUtcMs }) {
            val clippedStart = maxOf(interval.startUtcMs, dayStartUtcMs)
            val clippedEnd = minOf(interval.endUtcMs, dayEndUtcMs)
            if (clippedEnd <= clippedStart) continue

            var cursor = clippedStart
            while (cursor < clippedEnd) {
                val zdt = Instant.ofEpochMilli(cursor).atZone(zoneId)
                val localMinuteOfDay = zdt.hour * 60 + zdt.minute
                val shiftedMinute = (localMinuteOfDay - dayResetMinutes).mod(1_440)
                val logicalHour = shiftedMinute / 60
                val slotIndex = (shiftedMinute % 60) / MINUTES_PER_SLOT

                val minuteInSlot = shiftedMinute % MINUTES_PER_SLOT
                val msIntoSlot = minuteInSlot * MS_PER_MINUTE +
                    zdt.second * 1_000L +
                    (zdt.nano / 1_000_000L)
                val msRemainingInSlot = (TEN_MINUTES_MS - msIntoSlot).coerceAtLeast(1L)
                val sliceEnd = minOf(clippedEnd, cursor + msRemainingInSlot)
                val sliceDuration = sliceEnd - cursor

                if (sliceDuration > 0L) {
                    cellFragments[logicalHour][slotIndex] += RawCellFragment(
                        subjectId = interval.subjectId,
                        sessionId = interval.sessionId,
                        offsetInSlotMs = msIntoSlot,
                        durationMs = sliceDuration,
                        startUtcMs = cursor,
                    )
                    totalGridActiveMs += sliceDuration
                }
                cursor = sliceEnd
            }
        }

        val logicalDate = studyDayKey.toLocalDate()
        val baseResetMinute = dayResetMinutes % 60

        val rows = List(HOURS_PER_GRID) { logicalHourIndex ->
            val totalMinutesFromMidnight = dayResetMinutes + logicalHourIndex * 60
            val wallClockHour = (totalMinutesFromMidnight % 1_440) / 60
            val wallClockMinute = totalMinutesFromMidnight % 60

            val displayHourLabel = if (baseResetMinute == 0) {
                "%02d".format(wallClockHour)
            } else {
                "%02d:%02d".format(wallClockHour, wallClockMinute)
            }

            val cells = List(SLOTS_PER_HOUR) { slotIndex ->
                val cellWallMinutes = totalMinutesFromMidnight + slotIndex * MINUTES_PER_SLOT
                val cellDayOffset = (cellWallMinutes / 1_440).toLong()
                val cellWallHour = (cellWallMinutes % 1_440) / 60
                val cellStartMinuteOffset = cellWallMinutes % 60
                val cellWallDateTime = LocalDateTime.of(
                    logicalDate.plusDays(cellDayOffset),
                    java.time.LocalTime.of(cellWallHour, cellStartMinuteOffset),
                )
                val cellTransition = zoneId.rules.getTransition(cellWallDateTime)
                val cellIsDstGap = cellTransition != null && cellTransition.isGap
                val cellIsDstRepeated = zoneId.rules.getValidOffsets(cellWallDateTime).size > 1

                val rawList = cellFragments[logicalHourIndex][slotIndex]
                val slices = buildNormalizedSlices(rawList)
                TenMinuteCell(
                    logicalHourIndex = logicalHourIndex,
                    slotIndex = slotIndex,
                    wallClockHour = cellWallHour,
                    startMinuteOffset = cellStartMinuteOffset,
                    slices = slices,
                    isDstGap = cellIsDstGap,
                    isDstRepeated = cellIsDstRepeated,
                )
            }

            TenMinuteGridRow(
                logicalHourIndex = logicalHourIndex,
                displayHourLabel = displayHourLabel,
                wallClockHour = wallClockHour,
                wallClockMinute = wallClockMinute,
                cells = cells,
                totalActiveMs = cells.sumOf { it.totalDurationMs },
                isDstGap = cells.all { it.isDstGap },
                isDstRepeated = cells.any { it.isDstRepeated },
            )
        }

        return TenMinuteGrid(
            studyDayKey = studyDayKey,
            dayResetMinutes = dayResetMinutes,
            dayDurationMinutes = dayDurationMinutes,
            rows = rows,
            totalActiveMs = totalGridActiveMs,
        )
    }

    /**
     * Converts raw fragments in a 10-minute cell into ordered [TenMinuteSlice] items whose
     * fractions strictly sum to `<= 1.0f` (preserving exact sub-span positions when non-overlapping
     * and proportionally scaling when multiple sessions or DST repeated passes overlap in one cell).
     */
    private fun buildNormalizedSlices(rawFragments: List<RawCellFragment>): List<TenMinuteSlice> {
        if (rawFragments.isEmpty()) return emptyList()

        val sorted = rawFragments.sortedWith(
            compareBy<RawCellFragment> { it.startUtcMs }.thenBy { it.offsetInSlotMs },
        )

        // Coalesce contiguous fragments from the exact same (subjectId, sessionId) without gaps.
        val merged = ArrayList<RawCellFragment>(sorted.size)
        for (frag in sorted) {
            val prev = merged.lastOrNull()
            val prevEndOffset = prev?.let { it.offsetInSlotMs + it.durationMs }
            if (
                prev != null &&
                prev.subjectId == frag.subjectId &&
                prev.sessionId == frag.sessionId &&
                prevEndOffset == frag.offsetInSlotMs &&
                prev.startUtcMs + prev.durationMs == frag.startUtcMs
            ) {
                merged[merged.lastIndex] = prev.copy(durationMs = prev.durationMs + frag.durationMs)
            } else {
                merged += frag
            }
        }

        val totalMs = merged.sumOf { it.durationMs }
        val hasOverlap = totalMs > TEN_MINUTES_MS || hasTemporalOverlapInSlot(merged)

        if (!hasOverlap) {
            var runningFraction = 0f
            return merged.map { frag ->
                val rawFrac = (frag.durationMs.toDouble() / TEN_MINUTES_MS.toDouble()).toFloat()
                val clampedFrac = rawFrac.coerceAtMost((1.0f - runningFraction).coerceAtLeast(0f))
                val startFrac = (frag.offsetInSlotMs.toDouble() / TEN_MINUTES_MS.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
                val endFrac = (startFrac + clampedFrac).coerceAtMost(1f)
                runningFraction += clampedFrac
                TenMinuteSlice(
                    subjectId = frag.subjectId,
                    sessionId = frag.sessionId,
                    fraction = clampedFrac,
                    durationMs = frag.durationMs,
                    startFraction = startFrac,
                    endFraction = endFrac,
                )
            }
        }

        // Overlapping fragments (manual entry overlap or DST fall-back repeated hour):
        // pack proportionally so sum(fraction) <= 1.0f while preserving exact durationMs.
        val denominator = maxOf(totalMs, TEN_MINUTES_MS).toDouble()
        var runningFraction = 0f
        return merged.map { frag ->
            val rawFrac = (frag.durationMs.toDouble() / denominator).toFloat()
            val clampedFrac = rawFrac.coerceAtMost((1.0f - runningFraction).coerceAtLeast(0f))
            val startFrac = runningFraction.coerceIn(0f, 1f)
            val endFrac = (startFrac + clampedFrac).coerceAtMost(1f)
            runningFraction += clampedFrac
            TenMinuteSlice(
                subjectId = frag.subjectId,
                sessionId = frag.sessionId,
                fraction = clampedFrac,
                durationMs = frag.durationMs,
                startFraction = startFrac,
                endFraction = endFrac,
            )
        }
    }

    private fun hasTemporalOverlapInSlot(fragments: List<RawCellFragment>): Boolean {
        if (fragments.size <= 1) return false
        val bySlotOffset = fragments.sortedBy { it.offsetInSlotMs }
        var maxEnd = -1L
        for (frag in bySlotOffset) {
            if (frag.offsetInSlotMs < maxEnd) return true
            maxEnd = maxOf(maxEnd, frag.offsetInSlotMs + frag.durationMs)
        }
        return false
    }

    private data class DstDayInfo(
        val gapStartMinute: Int?,
        val repeatedStartMinute: Int?,
    )

    private fun detectDstCharacteristics(
        dayStartUtcMs: Long,
        dayEndUtcMs: Long,
        zoneId: ZoneId,
    ): DstDayInfo {
        val nextTransition = zoneId.rules.nextTransition(Instant.ofEpochMilli(dayStartUtcMs - 1L))
            ?: return DstDayInfo(null, null)
        val transitionMs = nextTransition.instant.toEpochMilli()
        if (transitionMs < dayStartUtcMs || transitionMs >= dayEndUtcMs) {
            return DstDayInfo(null, null)
        }
        val minuteOffset = ((transitionMs - dayStartUtcMs) / MS_PER_MINUTE).toInt()
        return if (nextTransition.isGap) {
            DstDayInfo(gapStartMinute = minuteOffset, repeatedStartMinute = null)
        } else {
            // For fall-back overlap, the repeated hour starts 1h before transitionMs (first pass)
            // and repeats starting at transitionMs (second pass).
            val repeatedDurationMin = (nextTransition.duration.abs().seconds / 60L).toInt()
            val firstPassStart = (minuteOffset - repeatedDurationMin).coerceAtLeast(0)
            DstDayInfo(gapStartMinute = null, repeatedStartMinute = firstPassStart)
        }
    }

    private fun isInDstSecondPass(instantUtcMs: Long, zoneId: ZoneId): Boolean {
        val instant = Instant.ofEpochMilli(instantUtcMs)
        val zdt = instant.atZone(zoneId)
        val validOffsets = zoneId.rules.getValidOffsets(zdt.toLocalDateTime())
        return validOffsets.size > 1 && zdt.offset == validOffsets.last()
    }
}
