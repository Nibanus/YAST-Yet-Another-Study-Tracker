package com.nibanus.studytracker.feature.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import com.nibanus.studytracker.feature.timer.PulsingSubjectDot
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val TIMELINE_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private val SESSION_CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

@Immutable
data class TimelineSessionRowModel(
    val session: StudySession,
    val subjectName: String,
    val colorSlotIndex: Int,
)

@Immutable
data class TimelineUiState(
    val todayKey: StudyDayKey,
    val sessions: List<TimelineSessionRowModel> = emptyList(),
    val totalActiveMs: Long = 0L,
    val isLoaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val repository: StudyTrackerRepository,
    private val clock: MonotonicClock,
) : ViewModel() {

    private val todayKeyFlow = observeCurrentStudyDayKey(repository.preferences, clock)

    private val todayDayAndSessionsFlow = todayKeyFlow.flatMapLatest { dayKey ->
        repository.observeSessionsForDay(dayKey).map { sessions -> dayKey to sessions }
    }

    val uiState: StateFlow<TimelineUiState> = combine(
        todayDayAndSessionsFlow,
        repository.observeAllSubjects(),
    ) { (todayKey, sessions), subjects ->
        val subjectMap = subjects.associateBy { it.id }
        val rows = sessions
            .sortedByDescending { it.startUtcMs }
            .map { session ->
                val subject = subjectMap[session.subjectId]
                TimelineSessionRowModel(
                    session = session,
                    subjectName = subject?.name ?: "Study Session",
                    colorSlotIndex = subject?.colorSlotIndex ?: 0,
                )
            }
        TimelineUiState(
            todayKey = todayKey,
            sessions = rows,
            totalActiveMs = sessions.sumOf { it.activeDurationMs },
            isLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TimelineUiState(
            todayKey = StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
            ),
        ),
    )
}

@Composable
fun TimelineScreen(
    uiState: TimelineUiState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing

    val formattedDate = remember(uiState.todayKey) {
        uiState.todayKey.toLocalDate().format(TIMELINE_DATE_FORMAT)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.ground),
        contentPadding = PaddingValues(
            start = spacing.screenHorizontal,
            end = spacing.screenHorizontal,
            top = 12.dp,
            bottom = bottomContentPadding,
        ),
    ) {
        item(key = "timeline_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "Timeline",
                        style = typography.headline,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = formattedDate,
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }

                Text(
                    text = if (uiState.sessions.isEmpty()) {
                        "No saved sessions recorded today"
                    } else {
                        val countLabel = if (uiState.sessions.size == 1) "1 session" else "${uiState.sessions.size} sessions"
                        "$countLabel · ${DurationFormatter.formatCompact(uiState.totalActiveMs)} recorded"
                    },
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }

        if (uiState.isLoaded && uiState.sessions.isEmpty()) {
            item(key = "timeline_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.raised)
                        .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Today's log is clear",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Start and stop a study session on Today to see exact start–end timestamps, duration, and pause counts appear here immediately.",
                        style = typography.body,
                        color = palette.inkSecondary,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = uiState.sessions,
                key = { _, row -> row.session.id },
            ) { index, row ->
                TimelineSessionRow(row = row)
                if (index < uiState.sessions.lastIndex) {
                    HairlineDivider(startIndent = 24.dp)
                }
            }
        }

        item(key = "timeline_phase2_note") {
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Phase 2 expands Timeline with zoomable 24-hour continuous blocks, the 10-minute YPT color grid, inline session editing, and daily todos.",
                style = typography.bodyCompact,
                color = palette.inkTertiary,
            )
        }
    }
}

@Composable
private fun TimelineSessionRow(row: TimelineSessionRowModel) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val slot = subjectColorForSlot(row.colorSlotIndex, palette.isDark)

    val timeRangeText = remember(row.session.startUtcMs, row.session.endUtcMs, row.session.timezoneId) {
        val zone = runCatching { ZoneId.of(row.session.timezoneId) }.getOrElse { ZoneId.systemDefault() }
        val start = Instant.ofEpochMilli(row.session.startUtcMs).atZone(zone).format(SESSION_CLOCK_FORMAT)
        val end = Instant.ofEpochMilli(row.session.endUtcMs).atZone(zone).format(SESSION_CLOCK_FORMAT)
        "$start – $end"
    }

    val modeLabel = when (row.session.timerMode) {
        TimerMode.STOPWATCH -> "Stopwatch"
        TimerMode.POMODORO -> "Pomodoro"
        TimerMode.COUNTDOWN -> "Countdown"
        TimerMode.FLOWMODORO -> "Flowmodoro"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PulsingSubjectDot(
            color = slot.accent,
            isPulsing = false,
            dotSize = 10.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = row.subjectName,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaLine = buildString {
                append(timeRangeText)
                append(" · ")
                append(modeLabel)
                if (row.session.pauseCount > 0) {
                    val pLabel = if (row.session.pauseCount == 1) "1 pause" else "${row.session.pauseCount} pauses"
                    append(" · ")
                    append(pLabel)
                }
            }
            Text(
                text = metaLine,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = DurationFormatter.formatHhMmSs(row.session.activeDurationMs),
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
            )
            if (row.session.overtimeMs > 0L) {
                Text(
                    text = "+${DurationFormatter.formatCompact(row.session.overtimeMs)} OT",
                    style = typography.caption,
                    color = palette.warning,
                )
            }
        }
    }
}
