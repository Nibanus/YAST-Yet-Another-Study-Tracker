package com.nibanus.studytracker.core.model.analytics

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerMode
import org.junit.Test

class SessionMosaicCalculatorTest {

    private fun session(
        id: String,
        subjectId: String,
        startUtcMs: Long,
        durationMs: Long,
        feel: FocusFeel? = null,
        dayKey: StudyDayKey = StudyDayKey(20261226),
        deletedAtMs: Long? = null,
    ): StudySession = StudySession(
        id = id,
        subjectId = subjectId,
        timerMode = TimerMode.FLOWMODORO,
        startUtcMs = startUtcMs,
        endUtcMs = startUtcMs + durationMs,
        activeDurationMs = durationMs,
        longestUninterruptedMs = durationMs,
        studyDayKey = dayKey,
        timezoneId = "UTC",
        utcOffsetMin = 0,
        createdAtMs = startUtcMs,
        updatedAtMs = startUtcMs,
        deletedAtMs = deletedAtMs,
        focusFeel = feel,
    )

    @Test
    fun buildTiles_ordersMostRecentFirstAssignsRelativeWeights1To3AndFiltersDeleted() {
        val sessions = listOf(
            session("s_old", "math", 1_000L, 10 * 60_000L, FocusFeel.SCATTERED),
            session("s_mid", "cs", 2_000L, 35 * 60_000L, FocusFeel.STEADY),
            session("s_new", "math", 3_000L, 70 * 60_000L, FocusFeel.DEEP),
            session("s_deleted", "math", 4_000L, 90 * 60_000L, FocusFeel.DEEP, deletedAtMs = 5_000L),
            session("s_zero", "math", 5_000L, 0L, null),
        )

        val tiles = SessionMosaicCalculator.buildTiles(sessions)
        assertThat(tiles.map { it.sessionId }).containsExactly("s_new", "s_mid", "s_old").inOrder()
        assertThat(tiles[0].visualWeight).isEqualTo(3)
        assertThat(tiles[0].focusFeel).isEqualTo(FocusFeel.DEEP)
        assertThat(tiles[1].visualWeight).isEqualTo(2)
        assertThat(tiles[1].focusFeel).isEqualTo(FocusFeel.STEADY)
        assertThat(tiles[2].visualWeight).isEqualTo(1)
        assertThat(tiles[2].focusFeel).isEqualTo(FocusFeel.SCATTERED)
    }

    @Test
    fun buildTiles_respectsMaxTilesSubjectFilterAndUniformDurationFallback() {
        val uniformShort = listOf(session("u1", "math", 1_000L, 15 * 60_000L))
        val uniformMed = listOf(session("u2", "math", 1_000L, 30 * 60_000L))
        val uniformLong = listOf(session("u3", "math", 1_000L, 60 * 60_000L))

        assertThat(SessionMosaicCalculator.buildTiles(uniformShort).single().visualWeight).isEqualTo(1)
        assertThat(SessionMosaicCalculator.buildTiles(uniformMed).single().visualWeight).isEqualTo(2)
        assertThat(SessionMosaicCalculator.buildTiles(uniformLong).single().visualWeight).isEqualTo(3)

        val many = (1..10).map { i ->
            session("id_$i", if (i % 2 == 0) "cs" else "math", i * 1_000L, i * 5 * 60_000L)
        }
        val filtered = SessionMosaicCalculator.buildTiles(
            sessions = many,
            maxTiles = 3,
            subjectFilterId = "cs",
            newestFirst = false,
        )
        assertThat(filtered.map { it.sessionId }).containsExactly("id_6", "id_8", "id_10").inOrder()
        assertThat(filtered.all { it.visualWeight in 1..3 }).isTrue()
    }
}
