package com.nibanus.studytracker.core.model.analytics

import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerDefaults
import kotlinx.serialization.Serializable

/**
 * Single tile inside the FocusPomo-inspired Living Session Mosaic.
 *
 * [visualWeight] is guaranteed in `1..3` (`1` = compact, `2` = medium, `3` = deep/extended).
 */
@Serializable
data class SessionMosaicTile(
    val sessionId: String,
    val subjectId: String,
    val durationMs: Long,
    val focusFeel: FocusFeel? = null,
    val studyDayKey: StudyDayKey,
    val visualWeight: Int,
    val startUtcMs: Long = 0L,
)

/**
 * Deterministic builder producing ordered [SessionMosaicTile] lists with relative visual weights
 * (`1..3`) for recent finalized study sessions.
 */
object SessionMosaicCalculator {

    const val DEFAULT_MAX_TILES: Int = 60
    const val MIN_VISUAL_WEIGHT: Int = 1
    const val MAX_VISUAL_WEIGHT: Int = 3

    /**
     * Builds up to [maxTiles] ordered recent [SessionMosaicTile]s from [sessions].
     *
     * - Ignores soft-deleted sessions and non-positive durations.
     * - Orders most-recent sessions first by `(startUtcMs DESC, id DESC)` (or chronological when
     *   [newestFirst] is `false`).
     * - Assigns relative [SessionMosaicTile.visualWeight] in `1..3` across the selected window
     *   (falling back cleanly to absolute focus-duration tiers when all sessions share one length).
     */
    fun buildTiles(
        sessions: List<StudySession>,
        maxTiles: Int = DEFAULT_MAX_TILES,
        subjectFilterId: String? = null,
        newestFirst: Boolean = true,
    ): List<SessionMosaicTile> {
        if (maxTiles <= 0 || sessions.isEmpty()) return emptyList()

        val eligible = sessions
            .asSequence()
            .filter { it.deletedAtMs == null && it.activeDurationMs > 0L }
            .filter { subjectFilterId == null || it.subjectId == subjectFilterId }
            .sortedWith(
                compareByDescending<StudySession> { it.startUtcMs }
                    .thenByDescending { it.id },
            )
            .take(maxTiles)
            .toList()

        if (eligible.isEmpty()) return emptyList()

        var minDurationMs = Long.MAX_VALUE
        var maxDurationMs = Long.MIN_VALUE
        for (s in eligible) {
            if (s.activeDurationMs < minDurationMs) minDurationMs = s.activeDurationMs
            if (s.activeDurationMs > maxDurationMs) maxDurationMs = s.activeDurationMs
        }

        val ordered = if (newestFirst) eligible else eligible.asReversed()
        val span = maxDurationMs - minDurationMs

        return ordered.map { session ->
            val weight = computeWeight(
                durationMs = session.activeDurationMs,
                minDurationMs = minDurationMs,
                spanMs = span,
            )
            SessionMosaicTile(
                sessionId = session.id,
                subjectId = session.subjectId,
                durationMs = session.activeDurationMs,
                focusFeel = session.focusFeel,
                studyDayKey = session.studyDayKey,
                visualWeight = weight,
                startUtcMs = session.startUtcMs,
            )
        }
    }

    private fun computeWeight(
        durationMs: Long,
        minDurationMs: Long,
        spanMs: Long,
    ): Int {
        if (spanMs <= 0L) {
            return when {
                durationMs >= TimerDefaults.DEEP_WORK_THRESHOLD_45M_MS -> 3
                durationMs >= TimerDefaults.DEEP_WORK_THRESHOLD_25M_MS -> 2
                else -> 1
            }
        }
        val ratio = (durationMs - minDurationMs).toDouble() / spanMs.toDouble()
        return when {
            ratio < (1.0 / 3.0) -> 1
            ratio < (2.0 / 3.0) -> 2
            else -> 3
        }
    }
}
