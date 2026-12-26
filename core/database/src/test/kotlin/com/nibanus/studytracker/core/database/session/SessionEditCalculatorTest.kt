package com.nibanus.studytracker.core.database.session

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.rollup.RollupCalculator
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertThrows
import org.junit.Test

class SessionEditCalculatorTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun ms(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        min: Int,
        sec: Int = 0,
    ): Long = ZonedDateTime.of(year, month, day, hour, min, sec, 0, utc).toInstant().toEpochMilli()

    private fun makeSession(
        id: String = "sess-1",
        subjectId: String = "subj-math",
        subTopicId: String? = "sub-calc",
        startUtcMs: Long,
        endUtcMs: Long,
        pausedDurationMs: Long = 0L,
        pauseCount: Int = 0,
        overtimeMs: Long = 0L,
        splitGroupId: String? = null,
        dayResetMinutes: Int = 0,
    ): StudySessionEntity {
        val activeMs = endUtcMs - startUtcMs - pausedDurationMs
        val dayKey = StudyDayKey.fromInstant(startUtcMs, utc, dayResetMinutes)
        val offsetMin = utc.rules.getOffset(Instant.ofEpochMilli(startUtcMs)).totalSeconds / 60
        return StudySessionEntity(
            id = id,
            subjectId = subjectId,
            subTopicId = subTopicId,
            timerMode = TimerMode.STOPWATCH.name,
            startUtcMs = startUtcMs,
            endUtcMs = endUtcMs,
            activeDurationMs = activeMs,
            overtimeMs = overtimeMs,
            pausedDurationMs = pausedDurationMs,
            pauseCount = pauseCount,
            longestUninterruptedMs = activeMs,
            studyDayKey = dayKey.value,
            timezoneId = utc.id,
            utcOffsetMin = offsetMin,
            dayResetMinutes = dayResetMinutes,
            splitGroupId = splitGroupId,
            isManualEntry = false,
            note = "Initial note",
            createdAtMs = startUtcMs,
            updatedAtMs = endUtcMs,
        )
    }

    @Test
    fun planManualSession_splitsAcrossMidnightAndAttachesTagsToEveryPiece() {
        var seq = 0
        val plan = SessionEditCalculator.planManualSession(
            subjectId = "subj-math",
            subTopicId = "sub-1",
            tagIds = listOf("tag-a", "tag-b", "tag-a"),
            startUtcMs = ms(2026, 12, 26, 23, 30),
            endUtcMs = ms(2026, 12, 27, 0, 45),
            note = "  Late night problem set  ",
            zoneId = utc,
            dayResetMinutes = 0,
            nowUtcMs = 999L,
            idGenerator = { "id-${++seq}" },
        )

        assertThat(plan.sessions).hasSize(2)
        assertThat(plan.affectedDayKeys).containsExactly(20261226, 20261227)

        val s1 = plan.sessions[0]
        val s2 = plan.sessions[1]
        assertThat(s1.studyDayKey).isEqualTo(20261226)
        assertThat(s1.activeDurationMs).isEqualTo(30 * 60_000L)
        assertThat(s2.studyDayKey).isEqualTo(20261227)
        assertThat(s2.activeDurationMs).isEqualTo(45 * 60_000L)
        assertThat(s1.splitGroupId).isNotNull()
        assertThat(s1.splitGroupId).isEqualTo(s2.splitGroupId)
        assertThat(s1.isManualEntry).isTrue()
        assertThat(s1.note).isEqualTo("Late night problem set")

        // Each created session receives distinct tag links
        assertThat(plan.sessionTags).hasSize(4)
        assertThat(plan.sessionTags.filter { it.sessionId == s1.id }.map { it.tagId })
            .containsExactly("tag-a", "tag-b")
        assertThat(plan.sessionTags.filter { it.sessionId == s2.id }.map { it.tagId })
            .containsExactly("tag-a", "tag-b")
    }

    @Test
    fun planManualSession_rejectsNonPositiveWindow() {
        assertThrows(IllegalArgumentException::class.java) {
            SessionEditCalculator.planManualSession(
                subjectId = "subj-math",
                startUtcMs = ms(2026, 12, 26, 10, 0),
                endUtcMs = ms(2026, 12, 26, 10, 0),
                zoneId = utc,
            )
        }
    }

    @Test
    fun planEditSession_clipsPausesOnTrimAndRecomputesActiveAndPausedDurations() {
        // Original session: 10:00 -> 11:00 with two pauses:
        // - Pause 1: 10:10 -> 10:20 (10m)
        // - Pause 2: 10:45 -> 10:55 (10m)
        // Trim session to 10:15 -> 10:50:
        // - Pause 1 clips to 10:15 -> 10:20 (5m)
        // - Pause 2 clips to 10:45 -> 10:50 (5m)
        // - New total window = 35m, paused = 10m, active = 25m, longest uninterrupted = 25m!
        val original = makeSession(
            id = "sess-trim",
            startUtcMs = ms(2026, 12, 26, 10, 0),
            endUtcMs = ms(2026, 12, 26, 11, 0),
            pausedDurationMs = 20 * 60_000L,
            pauseCount = 2,
        )
        val pauses = listOf(
            SessionPauseEntity("p1", "sess-trim", ms(2026, 12, 26, 10, 10), ms(2026, 12, 26, 10, 20), 10 * 60_000L),
            SessionPauseEntity("p2", "sess-trim", ms(2026, 12, 26, 10, 45), ms(2026, 12, 26, 10, 55), 10 * 60_000L),
        )

        var seq = 0
        val plan = SessionEditCalculator.planEditSession(
            existing = original,
            existingPauses = pauses,
            newSubjectId = "subj-math",
            newSubTopicId = "sub-calc",
            newTagIds = listOf("tag-rev"),
            newStartUtcMs = ms(2026, 12, 26, 10, 15),
            newEndUtcMs = ms(2026, 12, 26, 10, 50),
            newNote = "Trimmed",
            zoneId = utc,
            dayResetMinutes = 0,
            nowUtcMs = 5_000L,
            idGenerator = { "gen-${++seq}" },
        )

        assertThat(plan.additionalSessions).isEmpty()
        val updated = plan.primarySession
        assertThat(updated.id).isEqualTo("sess-trim")
        assertThat(updated.activeDurationMs).isEqualTo(25 * 60_000L)
        assertThat(updated.pausedDurationMs).isEqualTo(10 * 60_000L)
        assertThat(updated.pauseCount).isEqualTo(2)
        assertThat(updated.longestUninterruptedMs).isEqualTo(25 * 60_000L)

        val clippedPauses = plan.pausesBySessionId["sess-trim"]!!
        assertThat(clippedPauses).hasSize(2)
        assertThat(clippedPauses[0].pauseStartUtcMs).isEqualTo(ms(2026, 12, 26, 10, 15))
        assertThat(clippedPauses[0].pauseEndUtcMs).isEqualTo(ms(2026, 12, 26, 10, 20))
        assertThat(clippedPauses[0].durationMs).isEqualTo(5 * 60_000L)
        assertThat(clippedPauses[1].pauseStartUtcMs).isEqualTo(ms(2026, 12, 26, 10, 45))
        assertThat(clippedPauses[1].pauseEndUtcMs).isEqualTo(ms(2026, 12, 26, 10, 50))
        assertThat(clippedPauses[1].durationMs).isEqualTo(5 * 60_000L)
    }

    @Test
    fun planEditSession_editingAcrossMidnightReturnsUnionOfOldAndNewAffectedDays() {
        // Originally on 2026-12-26 (22:00..23:00), edited to 2026-12-27 00:30..01:30.
        // Affected days MUST be union {20261226, 20261227} so Dec 26 rollups are cleared & Dec 27 rebuilt!
        val original = makeSession(
            id = "sess-move",
            startUtcMs = ms(2026, 12, 26, 22, 0),
            endUtcMs = ms(2026, 12, 26, 23, 0),
        )

        val movedPlan = SessionEditCalculator.planEditSession(
            existing = original,
            existingPauses = emptyList(),
            newSubjectId = "subj-phys",
            newStartUtcMs = ms(2026, 12, 27, 0, 30),
            newEndUtcMs = ms(2026, 12, 27, 1, 30),
            zoneId = utc,
            dayResetMinutes = 0,
        )

        assertThat(movedPlan.primarySession.studyDayKey).isEqualTo(20261227)
        assertThat(movedPlan.primarySession.subjectId).isEqualTo("subj-phys")
        assertThat(movedPlan.affectedDayKeys).containsExactly(20261226, 20261227)

        // Also editing a Dec 25 session so it spans Dec 26 23:30 .. Dec 27 00:30 -> union {20261225, 20261226, 20261227}!
        val dec25Session = makeSession(
            id = "sess-25",
            startUtcMs = ms(2026, 12, 25, 14, 0),
            endUtcMs = ms(2026, 12, 25, 15, 0),
        )
        val crossMidnightPlan = SessionEditCalculator.planEditSession(
            existing = dec25Session,
            existingPauses = emptyList(),
            newSubjectId = "subj-math",
            newStartUtcMs = ms(2026, 12, 26, 23, 30),
            newEndUtcMs = ms(2026, 12, 27, 0, 30),
            zoneId = utc,
            dayResetMinutes = 0,
        )
        assertThat(crossMidnightPlan.allSessions).hasSize(2)
        assertThat(crossMidnightPlan.affectedDayKeys).containsExactly(20261225, 20261226, 20261227)
    }

    @Test
    fun planSplitSession_partitionsStraddlingPauseAndConservesActiveAndPausedDurationExactly() {
        // 10:00 -> 11:00 with:
        // - Pause 1: 10:10 -> 10:15 (5m, strictly in half 1)
        // - Pause 2: 10:25 -> 10:35 (10m, straddles split point 10:30 -> 5m in half 1 + 5m in half 2!)
        // - Pause 3: 10:45 -> 10:50 (5m, strictly in half 2)
        // Original totals: window = 60m, paused = 20m, active = 40m.
        // Split at 10:30:
        // - Half 1 (10:00..10:30): paused = 5m + 5m = 10m, active = 20m
        // - Half 2 (10:30..11:00): paused = 5m + 5m = 10m, active = 20m
        // Conservation: 20m + 20m = 40m active, 10m + 10m = 20m paused, total = 60m!
        val original = makeSession(
            id = "sess-split",
            subjectId = "subj-math",
            subTopicId = "sub-calc",
            startUtcMs = ms(2026, 12, 26, 10, 0),
            endUtcMs = ms(2026, 12, 26, 11, 0),
            pausedDurationMs = 20 * 60_000L,
            pauseCount = 3,
            overtimeMs = 5 * 60_000L,
            splitGroupId = "grp-existing",
        )
        val pauses = listOf(
            SessionPauseEntity("p1", "sess-split", ms(2026, 12, 26, 10, 10), ms(2026, 12, 26, 10, 15), 5 * 60_000L),
            SessionPauseEntity("p2", "sess-split", ms(2026, 12, 26, 10, 25), ms(2026, 12, 26, 10, 35), 10 * 60_000L),
            SessionPauseEntity("p3", "sess-split", ms(2026, 12, 26, 10, 45), ms(2026, 12, 26, 10, 50), 5 * 60_000L),
        )

        var seq = 0
        val sameSubjectPlan = SessionEditCalculator.planSplitSession(
            existing = original,
            existingPauses = pauses,
            existingTagIds = listOf("tag-1", "tag-2"),
            splitUtcMs = ms(2026, 12, 26, 10, 30),
            secondHalfSubjectId = null, // keep same subject
            zoneId = utc,
            dayResetMinutes = 0,
            nowUtcMs = 7_000L,
            idGenerator = { "gen-${++seq}" },
        )

        val h1 = sameSubjectPlan.firstSession
        val h2 = sameSubjectPlan.secondSession

        // Exact conservation invariants
        assertThat(h1.activeDurationMs + h2.activeDurationMs).isEqualTo(original.activeDurationMs)
        assertThat(h1.pausedDurationMs + h2.pausedDurationMs).isEqualTo(original.pausedDurationMs)
        assertThat(
            h1.activeDurationMs + h1.pausedDurationMs + h2.activeDurationMs + h2.pausedDurationMs,
        ).isEqualTo(original.endUtcMs - original.startUtcMs)
        assertThat(h1.overtimeMs + h2.overtimeMs).isEqualTo(original.overtimeMs)
        assertThat(h2.overtimeMs).isEqualTo(5 * 60_000L) // tail-anchored

        // Straddling pause cleanly split at 10:30
        assertThat(sameSubjectPlan.firstPauses).hasSize(2)
        assertThat(sameSubjectPlan.firstPauses.last().pauseEndUtcMs).isEqualTo(ms(2026, 12, 26, 10, 30))
        assertThat(sameSubjectPlan.secondPauses).hasSize(2)
        assertThat(sameSubjectPlan.secondPauses.first().pauseStartUtcMs).isEqualTo(ms(2026, 12, 26, 10, 30))

        // Same subject preserves shared splitGroupId & subTopicId and copies tags
        assertThat(h1.splitGroupId).isEqualTo("grp-existing")
        assertThat(h2.splitGroupId).isEqualTo("grp-existing")
        assertThat(h2.subTopicId).isEqualTo("sub-calc")
        assertThat(sameSubjectPlan.secondTags.map { it.tagId }).containsExactly("tag-1", "tag-2")

        // Verify RollupCalculator on the split pair produces exact same 40m active & 20m paused total!
        val rollups = RollupCalculator.computeForDays(
            targetDayKeys = sameSubjectPlan.affectedDayKeys,
            sessions = listOf(h1, h2),
            pausesBySessionId = mapOf(
                h1.id to sameSubjectPlan.firstPauses,
                h2.id to sameSubjectPlan.secondPauses,
            ),
        )
        val daily = rollups.dailySubjectRollups.single()
        assertThat(daily.totalActiveMs).isEqualTo(40 * 60_000L)
        assertThat(daily.totalPausedMs).isEqualTo(20 * 60_000L)
    }

    @Test
    fun planSplitSession_withDifferentSubjectAssignsFreshSplitGroupIdAndClearsSubTopic() {
        val original = makeSession(
            id = "sess-subj-split",
            subjectId = "subj-math",
            subTopicId = "sub-calc",
            startUtcMs = ms(2026, 12, 26, 10, 0),
            endUtcMs = ms(2026, 12, 26, 11, 0),
            splitGroupId = "grp-old",
        )

        var seq = 0
        val plan = SessionEditCalculator.planSplitSession(
            existing = original,
            existingPauses = emptyList(),
            existingTagIds = listOf("tag-1"),
            splitUtcMs = ms(2026, 12, 26, 10, 25),
            secondHalfSubjectId = "subj-cs",
            zoneId = utc,
            idGenerator = { "fresh-${++seq}" },
        )

        assertThat(plan.firstSession.subjectId).isEqualTo("subj-math")
        assertThat(plan.firstSession.splitGroupId).isEqualTo("grp-old")
        assertThat(plan.secondSession.subjectId).isEqualTo("subj-cs")
        assertThat(plan.secondSession.subTopicId).isNull()
        assertThat(plan.secondSession.splitGroupId).isNotNull()
        assertThat(plan.secondSession.splitGroupId).isNotEqualTo(plan.firstSession.splitGroupId)
        assertThat(plan.firstSession.activeDurationMs).isEqualTo(25 * 60_000L)
        assertThat(plan.secondSession.activeDurationMs).isEqualTo(35 * 60_000L)
    }

    @Test
    fun planSplitSession_rejectsSplitLeavingZeroActiveTimeOnEitherHalf() {
        // 10:00 -> 10:30 where 10:00 -> 10:10 is entirely paused; splitting at 10:05 leaves 0 active ms in half 1!
        val original = makeSession(
            id = "sess-paused-head",
            startUtcMs = ms(2026, 12, 26, 10, 0),
            endUtcMs = ms(2026, 12, 26, 10, 30),
            pausedDurationMs = 10 * 60_000L,
            pauseCount = 1,
        )
        val pauses = listOf(
            SessionPauseEntity("p1", "sess-paused-head", ms(2026, 12, 26, 10, 0), ms(2026, 12, 26, 10, 10), 10 * 60_000L),
        )

        assertThrows(IllegalArgumentException::class.java) {
            SessionEditCalculator.planSplitSession(
                existing = original,
                existingPauses = pauses,
                existingTagIds = emptyList(),
                splitUtcMs = ms(2026, 12, 26, 10, 5),
                zoneId = utc,
            )
        }
    }
}
