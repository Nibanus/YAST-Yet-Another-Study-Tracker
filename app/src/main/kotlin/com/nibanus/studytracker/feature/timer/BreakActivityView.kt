package com.nibanus.studytracker.feature.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlinx.coroutines.delay

private enum class BreakStageTab(val label: String) {
    ZEN_2048("Zen 2048"),
    OFF_SCREEN_IDEAS("Off-Screen Ideas"),
}

private data class OffScreenBreakIdea(
    val title: String,
    val detail: String,
    val icon: ImageVector,
)

private val OFF_SCREEN_BREAK_IDEAS: List<OffScreenBreakIdea> = listOf(
    OffScreenBreakIdea(
        title = "20-20-20 eye rest",
        detail = "Look at something 20 feet away for 20 seconds to relax eye strain.",
        icon = Icons.Rounded.Visibility,
    ),
    OffScreenBreakIdea(
        title = "Drink water & roll shoulders",
        detail = "Take a few slow sips of water and release tension from your neck and shoulders.",
        icon = Icons.Rounded.LocalDrink,
    ),
    OffScreenBreakIdea(
        title = "Walk 2 minutes phone-free",
        detail = "Leave your phone on your desk and take a quiet loop around the room.",
        icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
    ),
    OffScreenBreakIdea(
        title = "Read 2 pages of a physical book",
        detail = "Rest your eyes from backlit displays with two calm pages on paper.",
        icon = Icons.Rounded.AutoStories,
    ),
    OffScreenBreakIdea(
        title = "Step outside for fresh air",
        detail = "Take five slow, steady breaths by an open window or doorway.",
        icon = Icons.Rounded.Air,
    ),
)

/**
 * Calm Time-Limited Break Stage rendered inside [FocusModeScreen] whenever
 * `liveTimerState.isBreak == true`.
 *
 * - Prominent live break countdown (`tnum`) + `"Back to Study"` and `"End Break"` buttons.
 * - Clean 2-tab switcher: **Zen 2048** (strictly time-locked to `remainingMs > 0`) and
 *   **Off-Screen Ideas** (tactile shuffle deck).
 */
@Composable
fun BreakActivityView(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    subjectAccent: Color,
    subjectContainer: Color,
    subjectOnContainer: Color,
    onBackToStudy: () -> Unit,
    onEndBreak: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    var selectedTab by rememberSaveable { mutableStateOf(BreakStageTab.ZEN_2048) }
    var ideaIndex by rememberSaveable { mutableIntStateOf(0) }

    // Single-flip state that transitions once when the break countdown hits 0ms (zero 1Hz recomposition).
    val isBreakExpired by produceState(
        initialValue = !liveTimerState.isBreak ||
            (liveTimerState.computeDisplayRemainingMs(clock.elapsedRealtimeMs()) ?: 0L) <= 0L,
        key1 = liveTimerState,
    ) {
        if (!liveTimerState.isBreak) {
            value = true
            return@produceState
        }
        val remaining = liveTimerState.computeDisplayRemainingMs(clock.elapsedRealtimeMs()) ?: 0L
        if (remaining <= 0L) {
            value = true
            return@produceState
        }
        value = false
        if (!liveTimerState.isRunning) return@produceState
        delay(remaining + 32L)
        val afterWait = liveTimerState.computeDisplayRemainingMs(clock.elapsedRealtimeMs()) ?: 0L
        value = afterWait <= 0L
    }

    val isTimeLocked = !liveTimerState.isBreak || isBreakExpired

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Break Status Badge + Live Countdown
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(shapes.pill)
                    .background(palette.positive.copy(alpha = 0.16f))
                    .border(0.5.dp, palette.positive.copy(alpha = 0.45f), shapes.pill)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (isTimeLocked) "Break Complete" else "Earned Break",
                    style = typography.caption,
                    color = palette.positive,
                )
            }

            LiveSessionClockText(
                liveTimerState = liveTimerState,
                clock = clock,
                style = typography.focusHeroTimer.copy(fontSize = 48.sp, lineHeight = 52.sp),
                color = if (isTimeLocked) palette.positive else palette.inkPrimary,
                showSeconds = true,
                textAlign = TextAlign.Center,
                useRollingDigits = false,
                includeSubjectInSemantics = true,
            )

            LiveTargetProgressBar(
                liveTimerState = liveTimerState,
                clock = clock,
                activeColor = palette.positive,
                trackColor = palette.hairline,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        }

        // Action Row: Back to Study + End Break
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(shapes.pill)
                    .background(subjectContainer)
                    .border(0.5.dp, subjectAccent.copy(alpha = 0.55f), shapes.pill)
                    .tactilePressScale(pressedScale = 0.96f)
                    .clickable(role = Role.Button) {
                        haptic.timerStart()
                        onBackToStudy()
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = subjectOnContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Back to Study",
                    style = typography.label,
                    color = subjectOnContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shapes.pill)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.pill)
                    .tactilePressScale(pressedScale = 0.96f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        onEndBreak()
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "End Break",
                    style = typography.label,
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
            }
        }

        // 2-Tab Break Activity Switcher
        SegmentedPillBar(
            options = BreakStageTab.entries,
            selectedOption = selectedTab,
            onOptionSelected = { selectedTab = it },
            labelProvider = { it.label },
        )

        // Selected Break Activity
        when (selectedTab) {
            BreakStageTab.ZEN_2048 -> {
                Break2048Board(
                    isTimeLocked = isTimeLocked,
                    subjectAccent = subjectAccent,
                    subjectContainer = subjectContainer,
                    subjectOnContainer = subjectOnContainer,
                    onReturnToStudy = {
                        haptic.timerStart()
                        onBackToStudy()
                    },
                )
            }

            BreakStageTab.OFF_SCREEN_IDEAS -> {
                OffScreenIdeasDeck(
                    currentIndex = ideaIndex % OFF_SCREEN_BREAK_IDEAS.size,
                    subjectAccent = subjectAccent,
                    onNextIdea = {
                        haptic.modeDetent()
                        ideaIndex = (ideaIndex + 1) % OFF_SCREEN_BREAK_IDEAS.size
                    },
                )
            }
        }
    }
}

@Composable
private fun OffScreenIdeasDeck(
    currentIndex: Int,
    subjectAccent: Color,
    onNextIdea: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val idea = OFF_SCREEN_BREAK_IDEAS[currentIndex]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(subjectAccent.copy(alpha = 0.16f))
                .border(0.5.dp, subjectAccent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = idea.icon,
                contentDescription = null,
                tint = subjectAccent,
                modifier = Modifier.size(26.dp),
            )
        }

        Text(
            text = idea.title,
            style = typography.title,
            color = palette.inkPrimary,
            textAlign = TextAlign.Center,
        )

        Text(
            text = idea.detail,
            style = typography.body,
            color = palette.inkSecondary,
            textAlign = TextAlign.Center,
        )

        // Subtle deck position dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OFF_SCREEN_BREAK_IDEAS.indices.forEach { idx ->
                Box(
                    modifier = Modifier
                        .size(if (idx == currentIndex) 8.dp else 5.dp)
                        .clip(CircleShape)
                        .background(
                            if (idx == currentIndex) subjectAccent else palette.hairline,
                        ),
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(shapes.pill)
                .background(palette.interactive)
                .border(0.5.dp, palette.hairline, shapes.pill)
                .tactilePressScale(pressedScale = 0.95f)
                .clickable(role = Role.Button, onClick = onNextIdea)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                tint = palette.inkPrimary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Another Idea",
                style = typography.label,
                color = palette.inkPrimary,
            )
        }
    }
}
