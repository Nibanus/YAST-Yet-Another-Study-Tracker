package com.nibanus.studytracker.core.database.session

import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.model.DayBoundarySplitter
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.PauseSpan
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UuidV7
import java.time.Instant
import java.time.ZoneId

/**
 * Deterministic plan produced by [SessionEditCalculator.planManualSession].
 */
data class ManualSessionPlan(
    val sessions: List<StudySessionEntity>,
    val sessionTags: List<SessionTagEntity>,
    val affectedDayKeys: Set<Int>,
)

/**
 * Deterministic plan produced by [SessionEditCalculator.planEditSession].
 */
data class EditSessionPlan(
    val primarySession: StudySessionEntity,
    val additionalSessions: List<StudySessionEntity>,
    val pausesBySessionId: Map<String, List<SessionPauseEntity>>,
    val tagsBySessionId: Map<String, List<SessionTagEntity>>,
    val affectedDayKeys: Set<Int>,
) {
    val allSessions: List<StudySessionEntity>
        get() = listOf(primarySession) + additionalSessions
}

/**
 * Deterministic plan produced by [SessionEditCalculator.planSplitSession].
 */
data class SplitSessionPlan(
    val firstSession: StudySessionEntity,
    val secondSession: StudySessionEntity,
    val firstPauses: List<SessionPauseEntity>,
    val secondPauses: List<SessionPauseEntity>,
    val secondTags: List<SessionTagEntity>,
    val affectedDayKeys: Set<Int>,
)

/**
 * Pure JVM deterministic calculator for manual session creation, editing/trimming, and splitting.
 *
 * Guarantees:
 * - Zero drift on pause clipping during trim (`editSession`).
 * - Exact millisecond conservation of `activeDurationMs + pausedDurationMs` across `splitSession`.
 * - Proper pause partitioning (splitting any pause straddling `splitUtcMs`).
 * - Exact union of old & new `studyDayKey`s for atomic `RollupRebuilder.rebuildDays(...)`.
 */
object SessionEditCalculator {

    fun planManualSession(
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
        startUtcMs: Long,
        endUtcMs: Long,
        note: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
        idGenerator: () -> String = UuidV7::generate,
        focusFeel: FocusFeel? = null,
    ): ManualSessionPlan {
        require(subjectId.isNotBlank()) { "subjectId must not be blank" }
        require(endUtcMs > startUtcMs) { "endUtcMs ($endUtcMs) must be greater than startUtcMs ($startUtcMs)" }
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        require(pauseGraceMs >= 0L) { "pauseGraceMs must be >= 0, got $pauseGraceMs" }

        val pieces = DayBoundarySplitter.split(
            startUtcMs = startUtcMs,
            endUtcMs = endUtcMs,
            pauses = emptyList(),
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
            pauseMergeGraceSec = (pauseGraceMs / 1_000L).toInt(),
            splitGroupIdProvider = idGenerator,
        )
        require(pieces.isNotEmpty()) { "Manual session produced zero active segments" }

        val cleanedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val distinctTagIds = tagIds.distinct()
        val sessions = ArrayList<StudySessionEntity>(pieces.size)
        val tags = ArrayList<SessionTagEntity>(pieces.size * distinctTagIds.size)

        for (piece in pieces) {
            val sessionId = idGenerator()
            sessions += StudySessionEntity(
                id = sessionId,
                subjectId = subjectId,
                subTopicId = subTopicId,
                todoId = null,
                timerMode = TimerMode.STOPWATCH.name,
                startUtcMs = piece.startUtcMs,
                endUtcMs = piece.endUtcMs,
                activeDurationMs = piece.activeDurationMs,
                overtimeMs = 0L,
                pausedDurationMs = 0L,
                pauseCount = 0,
                longestUninterruptedMs = piece.longestUninterruptedMs,
                studyDayKey = piece.studyDayKey.value,
                timezoneId = zoneId.id,
                utcOffsetMin = piece.utcOffsetMin,
                dayResetMinutes = dayResetMinutes,
                splitGroupId = piece.splitGroupId,
                isManualEntry = true,
                note = cleanedNote,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
                deletedAtMs = null,
                focusFeel = focusFeel?.code,
            )
            for (tagId in distinctTagIds) {
                tags += SessionTagEntity(sessionId = sessionId, tagId = tagId)
            }
        }

        return ManualSessionPlan(
            sessions = sessions,
            sessionTags = tags,
            affectedDayKeys = sessions.map { it.studyDayKey }.toSet(),
        )
    }

    fun planEditSession(
        existing: StudySessionEntity,
        existingPauses: List<SessionPauseEntity>,
        newSubjectId: String,
        newSubTopicId: String? = null,
        newTagIds: List<String> = emptyList(),
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
        idGenerator: () -> String = UuidV7::generate,
        newFocusFeel: FocusFeel? = null,
        updateFocusFeel: Boolean = false,
    ): EditSessionPlan {
        require(existing.deletedAtMs == null) { "Cannot edit a soft-deleted session (${existing.id})" }
        require(newSubjectId.isNotBlank()) { "newSubjectId must not be blank" }
        require(newEndUtcMs > newStartUtcMs) {
            "newEndUtcMs ($newEndUtcMs) must be greater than newStartUtcMs ($newStartUtcMs)"
        }
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        require(pauseGraceMs >= 0L) { "pauseGraceMs must be >= 0, got $pauseGraceMs" }

        val pauseSpans = existingPauses.map { p ->
            PauseSpan(
                startUtcMs = p.pauseStartUtcMs,
                endUtcMs = p.pauseEndUtcMs,
                reason = runCatching { PauseReason.valueOf(p.reason) }
                    .getOrDefault(PauseReason.USER_MANUAL),
            )
        }

        val inheritedSplitGroupId = if (newSubjectId == existing.subjectId) {
            existing.splitGroupId
        } else {
            null
        }

        val pieces = DayBoundarySplitter.split(
            startUtcMs = newStartUtcMs,
            endUtcMs = newEndUtcMs,
            pauses = pauseSpans,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
            pauseMergeGraceSec = (pauseGraceMs / 1_000L).toInt(),
            existingSplitGroupId = inheritedSplitGroupId,
            splitGroupIdProvider = idGenerator,
        )
        require(pieces.isNotEmpty()) { "Edited session must contain active study time" }

        // Allocate existing overtime conservatively from the final piece backwards.
        val overtimes = LongArray(pieces.size)
        var remainingOvertime = existing.overtimeMs.coerceAtLeast(0L)
        for (i in pieces.lastIndex downTo 0) {
            val alloc = minOf(remainingOvertime, pieces[i].activeDurationMs)
            overtimes[i] = alloc
            remainingOvertime -= alloc
        }

        val cleanedNote = newNote?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedFocusFeelCode = if (updateFocusFeel) newFocusFeel?.code else existing.focusFeel
        val distinctTagIds = newTagIds.distinct()
        val pausesBySessionId = LinkedHashMap<String, List<SessionPauseEntity>>(pieces.size)
        val tagsBySessionId = LinkedHashMap<String, List<SessionTagEntity>>(pieces.size)
        val builtSessions = ArrayList<StudySessionEntity>(pieces.size)

        pieces.forEachIndexed { index, piece ->
            val sessionId = if (index == 0) existing.id else idGenerator()
            val entity = StudySessionEntity(
                id = sessionId,
                subjectId = newSubjectId,
                subTopicId = newSubTopicId,
                todoId = existing.todoId,
                timerMode = existing.timerMode,
                startUtcMs = piece.startUtcMs,
                endUtcMs = piece.endUtcMs,
                activeDurationMs = piece.activeDurationMs,
                overtimeMs = overtimes[index],
                pausedDurationMs = piece.pausedDurationMs,
                pauseCount = piece.pauseCount,
                longestUninterruptedMs = piece.longestUninterruptedMs,
                studyDayKey = piece.studyDayKey.value,
                timezoneId = zoneId.id,
                utcOffsetMin = piece.utcOffsetMin,
                dayResetMinutes = dayResetMinutes,
                splitGroupId = piece.splitGroupId,
                isManualEntry = existing.isManualEntry,
                note = cleanedNote,
                createdAtMs = existing.createdAtMs,
                updatedAtMs = nowUtcMs,
                deletedAtMs = null,
                focusFeel = resolvedFocusFeelCode,
            )
            builtSessions += entity
            pausesBySessionId[sessionId] = piece.pauses.map { pause ->
                SessionPauseEntity(
                    id = idGenerator(),
                    sessionId = sessionId,
                    pauseStartUtcMs = pause.startUtcMs,
                    pauseEndUtcMs = pause.endUtcMs,
                    durationMs = pause.durationMs,
                    reason = pause.reason.name,
                )
            }
            tagsBySessionId[sessionId] = distinctTagIds.map { tagId ->
                SessionTagEntity(sessionId = sessionId, tagId = tagId)
            }
        }

        val affectedDays = buildSet {
            add(existing.studyDayKey)
            builtSessions.forEach { add(it.studyDayKey) }
        }

        return EditSessionPlan(
            primarySession = builtSessions.first(),
            additionalSessions = builtSessions.drop(1),
            pausesBySessionId = pausesBySessionId,
            tagsBySessionId = tagsBySessionId,
            affectedDayKeys = affectedDays,
        )
    }

    fun planSplitSession(
        existing: StudySessionEntity,
        existingPauses: List<SessionPauseEntity>,
        existingTagIds: List<String>,
        splitUtcMs: Long,
        secondHalfSubjectId: String? = null,
        zoneId: ZoneId,
        dayResetMinutes: Int = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        pauseGraceMs: Long = TimerDefaults.PAUSE_MERGE_GRACE_MS,
        nowUtcMs: Long = System.currentTimeMillis(),
        idGenerator: () -> String = UuidV7::generate,
    ): SplitSessionPlan {
        require(existing.deletedAtMs == null) { "Cannot split a soft-deleted session (${existing.id})" }
        require(splitUtcMs > existing.startUtcMs && splitUtcMs < existing.endUtcMs) {
            "splitUtcMs ($splitUtcMs) must lie strictly inside (${existing.startUtcMs}, ${existing.endUtcMs})"
        }
        StudyDayKey.requireValidDayResetMinutes(dayResetMinutes)
        require(pauseGraceMs >= 0L) { "pauseGraceMs must be >= 0, got $pauseGraceMs" }

        val resolvedSecondSubjectId = secondHalfSubjectId?.trim()?.takeIf { it.isNotEmpty() }
            ?: existing.subjectId
        val sameSubject = resolvedSecondSubjectId == existing.subjectId

        val rawPauseSpans = existingPauses.map { p ->
            PauseSpan(
                startUtcMs = p.pauseStartUtcMs,
                endUtcMs = p.pauseEndUtcMs,
                reason = runCatching { PauseReason.valueOf(p.reason) }
                    .getOrDefault(PauseReason.USER_MANUAL),
            )
        }
        val normalizedPauses = DayBoundarySplitter.normalizePauses(
            windowStartMs = existing.startUtcMs,
            windowEndMs = existing.endUtcMs,
            pauses = rawPauseSpans,
        )

        val firstTaggedPauses = mutableListOf<TaggedPause>()
        val secondTaggedPauses = mutableListOf<TaggedPause>()

        for (pause in normalizedPauses) {
            val isInterrupting = pause.durationMs > pauseGraceMs
            when {
                pause.endUtcMs <= splitUtcMs -> {
                    firstTaggedPauses += TaggedPause(pause, isInterrupting)
                }
                pause.startUtcMs >= splitUtcMs -> {
                    secondTaggedPauses += TaggedPause(pause, isInterrupting)
                }
                else -> {
                    // Pause straddles splitUtcMs -> partition losslessly into left & right halves.
                    firstTaggedPauses += TaggedPause(
                        span = PauseSpan(pause.startUtcMs, splitUtcMs, pause.reason),
                        isInterrupting = isInterrupting,
                    )
                    secondTaggedPauses += TaggedPause(
                        span = PauseSpan(splitUtcMs, pause.endUtcMs, pause.reason),
                        isInterrupting = isInterrupting,
                    )
                }
            }
        }

        val firstMetrics = computeHalfMetrics(
            startUtcMs = existing.startUtcMs,
            endUtcMs = splitUtcMs,
            pauses = firstTaggedPauses,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
        )
        val secondMetrics = computeHalfMetrics(
            startUtcMs = splitUtcMs,
            endUtcMs = existing.endUtcMs,
            pauses = secondTaggedPauses,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
        )

        require(firstMetrics.activeDurationMs > 0L && secondMetrics.activeDurationMs > 0L) {
            "Both halves of a split session must contain active study time " +
                "(first=${firstMetrics.activeDurationMs}ms, second=${secondMetrics.activeDurationMs}ms)"
        }

        val firstSplitGroupId: String?
        val secondSplitGroupId: String
        if (sameSubject) {
            val sharedGroupId = existing.splitGroupId ?: idGenerator()
            firstSplitGroupId = sharedGroupId
            secondSplitGroupId = sharedGroupId
        } else {
            firstSplitGroupId = existing.splitGroupId
            secondSplitGroupId = idGenerator()
        }

        val secondSessionId = idGenerator()
        val secondOvertimeMs = minOf(existing.overtimeMs.coerceAtLeast(0L), secondMetrics.activeDurationMs)
        val firstOvertimeMs = (existing.overtimeMs.coerceAtLeast(0L) - secondOvertimeMs)
            .coerceIn(0L, firstMetrics.activeDurationMs)

        val firstSession = existing.copy(
            startUtcMs = existing.startUtcMs,
            endUtcMs = splitUtcMs,
            activeDurationMs = firstMetrics.activeDurationMs,
            overtimeMs = firstOvertimeMs,
            pausedDurationMs = firstMetrics.pausedDurationMs,
            pauseCount = firstMetrics.pauseCount,
            longestUninterruptedMs = firstMetrics.longestUninterruptedMs,
            studyDayKey = firstMetrics.studyDayKey.value,
            timezoneId = zoneId.id,
            utcOffsetMin = firstMetrics.utcOffsetMin,
            dayResetMinutes = dayResetMinutes,
            splitGroupId = firstSplitGroupId,
            updatedAtMs = nowUtcMs,
        )

        val secondSession = StudySessionEntity(
            id = secondSessionId,
            subjectId = resolvedSecondSubjectId,
            subTopicId = if (sameSubject) existing.subTopicId else null,
            todoId = existing.todoId,
            timerMode = existing.timerMode,
            startUtcMs = splitUtcMs,
            endUtcMs = existing.endUtcMs,
            activeDurationMs = secondMetrics.activeDurationMs,
            overtimeMs = secondOvertimeMs,
            pausedDurationMs = secondMetrics.pausedDurationMs,
            pauseCount = secondMetrics.pauseCount,
            longestUninterruptedMs = secondMetrics.longestUninterruptedMs,
            studyDayKey = secondMetrics.studyDayKey.value,
            timezoneId = zoneId.id,
            utcOffsetMin = secondMetrics.utcOffsetMin,
            dayResetMinutes = dayResetMinutes,
            splitGroupId = secondSplitGroupId,
            isManualEntry = existing.isManualEntry,
            note = existing.note,
            createdAtMs = nowUtcMs,
            updatedAtMs = nowUtcMs,
            deletedAtMs = null,
            focusFeel = existing.focusFeel,
        )

        val firstPauseEntities = firstTaggedPauses.map { tp ->
            SessionPauseEntity(
                id = idGenerator(),
                sessionId = firstSession.id,
                pauseStartUtcMs = tp.span.startUtcMs,
                pauseEndUtcMs = tp.span.endUtcMs,
                durationMs = tp.span.durationMs,
                reason = tp.span.reason.name,
            )
        }
        val secondPauseEntities = secondTaggedPauses.map { tp ->
            SessionPauseEntity(
                id = idGenerator(),
                sessionId = secondSession.id,
                pauseStartUtcMs = tp.span.startUtcMs,
                pauseEndUtcMs = tp.span.endUtcMs,
                durationMs = tp.span.durationMs,
                reason = tp.span.reason.name,
            )
        }
        val secondTagEntities = existingTagIds.distinct().map { tagId ->
            SessionTagEntity(sessionId = secondSession.id, tagId = tagId)
        }

        val affectedDayKeys = setOf(
            existing.studyDayKey,
            firstSession.studyDayKey,
            secondSession.studyDayKey,
        )

        return SplitSessionPlan(
            firstSession = firstSession,
            secondSession = secondSession,
            firstPauses = firstPauseEntities,
            secondPauses = secondPauseEntities,
            secondTags = secondTagEntities,
            affectedDayKeys = affectedDayKeys,
        )
    }

    private data class TaggedPause(
        val span: PauseSpan,
        val isInterrupting: Boolean,
    )

    private data class HalfMetrics(
        val studyDayKey: StudyDayKey,
        val utcOffsetMin: Int,
        val activeDurationMs: Long,
        val pausedDurationMs: Long,
        val pauseCount: Int,
        val longestUninterruptedMs: Long,
    )

    private fun computeHalfMetrics(
        startUtcMs: Long,
        endUtcMs: Long,
        pauses: List<TaggedPause>,
        zoneId: ZoneId,
        dayResetMinutes: Int,
    ): HalfMetrics {
        val totalWindowMs = (endUtcMs - startUtcMs).coerceAtLeast(0L)
        val pausedDurationMs = pauses.sumOf { it.span.durationMs }
        val activeDurationMs = (totalWindowMs - pausedDurationMs).coerceAtLeast(0L)
        val interrupting = pauses.filter { it.isInterrupting }

        val rawActiveSpans = subtractIntervals(startUtcMs, endUtcMs, pauses.map { it.span })
        val envelopes = subtractIntervals(startUtcMs, endUtcMs, interrupting.map { it.span })

        var longestBlockMs = 0L
        for ((envStart, envEnd) in envelopes) {
            var blockNetMs = 0L
            for ((aStart, aEnd) in rawActiveSpans) {
                val s = maxOf(aStart, envStart)
                val e = minOf(aEnd, envEnd)
                if (e > s) blockNetMs += (e - s)
            }
            if (blockNetMs > longestBlockMs) {
                longestBlockMs = blockNetMs
            }
        }

        val studyDayKey = StudyDayKey.fromInstant(startUtcMs, zoneId, dayResetMinutes)
        val utcOffsetMin = zoneId.rules.getOffset(Instant.ofEpochMilli(startUtcMs)).totalSeconds / 60

        return HalfMetrics(
            studyDayKey = studyDayKey,
            utcOffsetMin = utcOffsetMin,
            activeDurationMs = activeDurationMs,
            pausedDurationMs = pausedDurationMs,
            pauseCount = interrupting.size,
            longestUninterruptedMs = longestBlockMs,
        )
    }

    private fun subtractIntervals(
        windowStartMs: Long,
        windowEndMs: Long,
        exclusions: List<PauseSpan>,
    ): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>(exclusions.size + 1)
        var cursor = windowStartMs
        for (ex in exclusions) {
            if (ex.startUtcMs > cursor) {
                out += cursor to ex.startUtcMs
            }
            if (ex.endUtcMs > cursor) {
                cursor = ex.endUtcMs
            }
        }
        if (cursor < windowEndMs) {
            out += cursor to windowEndMs
        }
        return out
    }
}
