package com.nibanus.studytracker.core.database.mapper

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import org.junit.Test

class DatabaseMappersTest {

    @Test
    fun activeTimerState_roundTripsOvertimeBreakAndTagIds() {
        val overtimeState = ActiveTimerState(
            sessionId = "sess-1",
            splitGroupId = "grp-1",
            subjectId = "subj-1",
            tagIds = listOf("tag-a", "tag-b"),
            timerMode = TimerMode.POMODORO,
            status = TimerStatus.OVERTIME,
            isBreak = false,
            isOvertime = true,
            sessionStartUtcMs = 1_000L,
            segmentStartUtcMs = 2_000L,
            segmentStartElapsedMs = 500L,
            accumulatedActiveMs = 1_500_000L,
            targetDurationMs = 1_500_000L,
            bootCount = 3,
            lastCheckpointUtcMs = 3_000L,
            lastCheckpointElapsedMs = 1_500L,
            timezoneId = "Asia/Seoul",
            dayResetMinutes = 0,
        )

        val restoredOvertime = overtimeState.toEntity().toModel()
        assertThat(restoredOvertime).isEqualTo(overtimeState)

        val breakState = overtimeState.copy(
            status = TimerStatus.RUNNING,
            isBreak = true,
            isOvertime = false,
            tagIds = emptyList(),
        )
        val breakEntity = breakState.toEntity()
        assertThat(breakEntity.status).isEqualTo("BREAK_RUNNING")
        assertThat(breakEntity.toModel()).isEqualTo(breakState)
    }
}
