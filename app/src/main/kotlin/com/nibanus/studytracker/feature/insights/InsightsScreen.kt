package com.nibanus.studytracker.feature.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.VerticalHairlineDivider
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import com.nibanus.studytracker.feature.timer.PulsingSubjectDot
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val INSIGHTS_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

@Immutable
data class SubjectBreakdownItem(
    val subjectId: String,
    val subjectName: String,
    val colorSlotIndex: Int,
    val totalActiveMs: Long,
    val sessionCount: Int,
    val shareFraction: Float,
)

@Immutable
data class InsightsUiState(
    val todayKey: StudyDayKey,
    val totalActiveMs: Long = 0L,
    val totalSessions: Int = 0,
    val longestUninterruptedMs: Long = 0L,
    val deepWork25RatioPercent: Int = 0,
    val breakdown: List<SubjectBreakdownItem> = emptyList(),
    val isLoaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val repository: StudyTrackerRepository,
    private val clock: MonotonicClock,
) : ViewModel() {

    private val todayKeyFlow = observeCurrentStudyDayKey(repository.preferences, clock)

    private val todayDayAndRollupsFlow = todayKeyFlow.flatMapLatest { dayKey ->
        repository.observeDailyRollupsForDay(dayKey).map { rollups -> dayKey to rollups }
    }

    val uiState: StateFlow<InsightsUiState> = combine(
        todayDayAndRollupsFlow,
        repository.observeAllSubjects(),
    ) { (todayKey, rollups), subjects ->
        val subjectMap = subjects.associateBy { it.id }
        val totalMs = rollups.sumOf { it.totalActiveMs }
        val deep25Ms = rollups.sumOf { it.deepWorkMs25m }
        val totalSessions = rollups.sumOf { it.sessionCount }
        val longestMs = rollups.maxOfOrNull { it.longestUninterruptedMs } ?: 0L
        val deepRatio = if (totalMs > 0L) {
            ((deep25Ms.toDouble() / totalMs.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        val items = rollups
            .filter { it.totalActiveMs > 0L }
            .sortedByDescending { it.totalActiveMs }
            .map { rollup ->
                val subject = subjectMap[rollup.subjectId]
                SubjectBreakdownItem(
                    subjectId = rollup.subjectId,
                    subjectName = subject?.name ?: "Study Subject",
                    colorSlotIndex = subject?.colorSlotIndex ?: 0,
                    totalActiveMs = rollup.totalActiveMs,
                    sessionCount = rollup.sessionCount,
                    shareFraction = if (totalMs > 0L) {
                        (rollup.totalActiveMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    },
                )
            }

        InsightsUiState(
            todayKey = todayKey,
            totalActiveMs = totalMs,
            totalSessions = totalSessions,
            longestUninterruptedMs = longestMs,
            deepWork25RatioPercent = deepRatio,
            breakdown = items,
            isLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = InsightsUiState(
            todayKey = StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
            ),
        ),
    )
}

@Composable
fun InsightsScreen(
    uiState: InsightsUiState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing

    val formattedDate = remember(uiState.todayKey) {
        uiState.todayKey.toLocalDate().format(INSIGHTS_DATE_FORMAT)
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
        item(key = "insights_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "Insights",
                    style = typography.headline,
                    color = palette.inkPrimary,
                )
                Text(
                    text = formattedDate,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }

        // Deterministic Today KPI Strip (editorial typographic row, zero card-grid bloat)
        item(key = "insights_kpi_strip") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = DurationFormatter.formatCompact(uiState.totalActiveMs),
                    style = typography.metric,
                    color = palette.inkPrimary,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CompactKpiStat(
                        label = "Sessions",
                        value = "${uiState.totalSessions}",
                        modifier = Modifier.weight(1f),
                    )
                    VerticalHairlineDivider(topIndent = 6.dp, bottomIndent = 6.dp)
                    CompactKpiStat(
                        label = "Longest",
                        value = DurationFormatter.formatCompact(uiState.longestUninterruptedMs),
                        modifier = Modifier.weight(1f),
                    )
                    VerticalHairlineDivider(topIndent = 6.dp, bottomIndent = 6.dp)
                    CompactKpiStat(
                        label = "Deep >=25m",
                        value = "${uiState.deepWork25RatioPercent}%",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            HairlineDivider()
            Spacer(modifier = Modifier.height(20.dp))
        }

        item(key = "breakdown_header") {
            Text(
                text = "Subject Breakdown",
                style = typography.title,
                color = palette.inkPrimary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (uiState.isLoaded && uiState.breakdown.isEmpty()) {
            item(key = "breakdown_empty") {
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
                        text = "No study telemetry yet today",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Complete a session of at least 15 seconds on Today to populate deterministic rollups and focus-quality metrics here.",
                        style = typography.body,
                        color = palette.inkSecondary,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = uiState.breakdown,
                key = { _, item -> item.subjectId },
            ) { index, item ->
                SubjectBreakdownRow(item = item)
                if (index < uiState.breakdown.lastIndex) {
                    HairlineDivider(startIndent = 22.dp)
                }
            }
        }

        item(key = "insights_phase3_note") {
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Phase 3 expands Insights with Week, Month & Year interactive Canvas charts, Rolling 7d/30d Momentum, and D-Day daily pacing.",
                style = typography.bodyCompact,
                color = palette.inkTertiary,
            )
        }
    }
}

@Composable
private fun CompactKpiStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = typography.capsuleTimer,
            color = palette.inkPrimary,
            maxLines = 1,
        )
        Text(
            text = label,
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SubjectBreakdownRow(item: SubjectBreakdownItem) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val slot = subjectColorForSlot(item.colorSlotIndex, palette.isDark)
    val sharePct = (item.shareFraction * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PulsingSubjectDot(
                color = slot.accent,
                isPulsing = false,
                dotSize = 10.dp,
            )
            Text(
                text = item.subjectName,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = DurationFormatter.formatCompact(item.totalActiveMs),
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
            )
            Text(
                text = "$sharePct%",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp),
            ) {
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = palette.elevated,
                    size = size,
                    cornerRadius = corner,
                )
                val fillW = (size.width * item.shareFraction).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    color = slot.accent,
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = corner,
                )
            }

            val sessionWord = if (item.sessionCount == 1) "1 session" else "${item.sessionCount} sessions"
            Text(
                text = sessionWord,
                style = typography.caption,
                color = palette.inkTertiary,
            )
        }
    }
}
