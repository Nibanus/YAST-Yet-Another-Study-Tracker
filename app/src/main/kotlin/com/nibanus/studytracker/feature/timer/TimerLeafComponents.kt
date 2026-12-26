package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRing
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRingSize
import com.nibanus.studytracker.core.designsystem.components.LiveRollingTimerText
import com.nibanus.studytracker.core.designsystem.components.RollingTabularText
import com.nibanus.studytracker.core.designsystem.components.TabularFormattedText
import com.nibanus.studytracker.core.designsystem.components.TabularTimerText
import com.nibanus.studytracker.core.designsystem.components.formatElapsedMillis
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.ui.formatActiveTimerSpokenDescription
import com.nibanus.studytracker.ui.formatSpokenDuration
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Pure leaf monotonic tick state.
 *
 * Isolates all 1Hz (or 1/60Hz when [showSeconds] is `false`) timer updates strictly inside leaf
 * composables so parent screens (`TodayScreen`, `MainShell`, `FocusModeScreen`, `SubjectRow`)
 * NEVER recompose on timer ticks.
 */
@Composable
internal fun rememberBoundaryAlignedTickMs(
    isTicking: Boolean,
    showSeconds: Boolean,
    clock: MonotonicClock,
    key: Any,
    nextBoundaryDelayMs: (nowElapsedMs: Long) -> Long,
): State<Long> = produceState(
    initialValue = clock.elapsedRealtimeMs(),
    key1 = isTicking,
    key2 = showSeconds,
    key3 = key,
) {
    val initialNow = clock.elapsedRealtimeMs()
    value = initialNow
    if (!isTicking) return@produceState

    val minDelay = if (showSeconds) 50L else 250L
    val maxDelay = if (showSeconds) 1_000L else 60_000L
    while (true) {
        val waitMs = nextBoundaryDelayMs(value).coerceIn(minDelay, maxDelay)
        delay(waitMs)
        value = clock.elapsedRealtimeMs()
    }
}

internal fun countUpNextDelayMs(currentMs: Long, showSeconds: Boolean): Long {
    val step = if (showSeconds) 1_000L else 60_000L
    val remainder = currentMs.coerceAtLeast(0L) % step
    return (step - remainder) + if (showSeconds) 16L else 50L
}

internal fun countDownNextDelayMs(remainingMs: Long, showSeconds: Boolean): Long {
    val clamped = remainingMs.coerceAtLeast(0L)
    if (clamped == 0L) return if (showSeconds) 500L else 5_000L
    val step = if (showSeconds) 1_000L else 60_000L
    val remainder = ((clamped - 1L) % step) + 1L
    return remainder + if (showSeconds) 16L else 50L
}

internal fun isCountdownDisplayPhase(liveTimerState: LiveTimerState): Boolean =
    liveTimerState.isBreak ||
        ((liveTimerState.mode == TimerMode.POMODORO || liveTimerState.mode == TimerMode.COUNTDOWN) &&
            liveTimerState.targetDurationMs != null &&
            !liveTimerState.isOvertime)

internal fun formatLiveSessionClock(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
    showSeconds: Boolean,
    alwaysShowHoursForStopwatch: Boolean,
): String {
    if (!liveTimerState.isActive) {
        return formatElapsedMillis(
            elapsedMs = 0L,
            showSeconds = showSeconds,
            alwaysShowHours = alwaysShowHoursForStopwatch,
        )
    }

    if (liveTimerState.isOvertime && !liveTimerState.isBreak) {
        val overtimeMs = liveTimerState.computeOvertimeMs(nowElapsedMs)
        val formatted = formatElapsedMillis(
            elapsedMs = overtimeMs,
            showSeconds = showSeconds,
            alwaysShowHours = false,
        )
        return "+$formatted"
    }

    val isCountdownPhase = isCountdownDisplayPhase(liveTimerState)

    if (isCountdownPhase) {
        val remainingMs = liveTimerState.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
        val displayMs = if (showSeconds && remainingMs > 0L) {
            ((remainingMs + 999L) / 1_000L) * 1_000L
        } else {
            remainingMs
        }
        val showHours = (liveTimerState.targetDurationMs ?: 0L) >= 3_600_000L
        return formatElapsedMillis(
            elapsedMs = displayMs,
            showSeconds = showSeconds,
            alwaysShowHours = showHours,
        )
    }

    val elapsedMs = liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
    return formatElapsedMillis(
        elapsedMs = elapsedMs,
        showSeconds = showSeconds,
        alwaysShowHours = alwaysShowHoursForStopwatch,
    )
}

/**
 * Isolated leaf chronometer readout for the active study session (Living Chronometer Capsule
 * and Active Focus Mode). Handles Stopwatch, Pomodoro countdown/overtime/break, and Countdown.
 *
 * Intentionally omits `LiveRegionMode` so TalkBack never interrupts itself at 1Hz
 * (`03-design-system-ux.md` §7.1); instead exposes natural on-demand spoken semantics when focused.
 */
@Composable
fun LiveSessionClockText(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
    alwaysShowHoursForStopwatch: Boolean = true,
    textAlign: TextAlign? = null,
    useRollingDigits: Boolean = false,
    dimTrailingSeconds: Boolean = false,
    autoSizeMinFontSize: TextUnit? = null,
    includeSubjectInSemantics: Boolean = true,
) {
    val nowElapsedMsState = rememberBoundaryAlignedTickMs(
        isTicking = liveTimerState.isRunning,
        showSeconds = showSeconds,
        clock = clock,
        key = liveTimerState,
    ) { now ->
        when {
            liveTimerState.isOvertime && !liveTimerState.isBreak ->
                countUpNextDelayMs(liveTimerState.computeOvertimeMs(now), showSeconds)
            liveTimerState.isBreak || liveTimerState.targetDurationMs != null ->
                countDownNextDelayMs(liveTimerState.computeDisplayRemainingMs(now) ?: 0L, showSeconds)
            else ->
                countUpNextDelayMs(liveTimerState.computeContinuousSessionElapsedMs(now), showSeconds)
        }
    }

    val semanticsModifier = modifier.clearAndSetSemantics {
        contentDescription = formatActiveTimerSpokenDescription(
            liveTimerState = liveTimerState,
            nowElapsedMs = nowElapsedMsState.value,
            showSeconds = showSeconds,
            includeSubject = includeSubjectInSemantics,
        )
    }

    if (useRollingDigits) {
        val rollUp = !isCountdownDisplayPhase(liveTimerState)
        RollingTabularText(
            textProvider = {
                formatLiveSessionClock(
                    liveTimerState = liveTimerState,
                    nowElapsedMs = nowElapsedMsState.value,
                    showSeconds = showSeconds,
                    alwaysShowHoursForStopwatch = alwaysShowHoursForStopwatch,
                )
            },
            modifier = semanticsModifier,
            style = style,
            color = color,
            rollUpOnIncrease = rollUp,
            dimTrailingSeconds = dimTrailingSeconds && showSeconds,
            autoSizeMinFontSize = autoSizeMinFontSize,
        )
    } else {
        TabularFormattedText(
            textProvider = {
                formatLiveSessionClock(
                    liveTimerState = liveTimerState,
                    nowElapsedMs = nowElapsedMsState.value,
                    showSeconds = showSeconds,
                    alwaysShowHoursForStopwatch = alwaysShowHoursForStopwatch,
                )
            },
            modifier = semanticsModifier,
            style = style,
            color = color,
            textAlign = textAlign,
        )
    }
}

/**
 * Isolated leaf hero readout for Today's cumulative study total (`committedRollups + activeElapsed`).
 * Ticks strictly inside this leaf ONLY while a non-break study session is actively running.
 * Never sets `liveRegion` — exposes on-demand spoken semantics when tapped/focused.
 */
@Composable
fun LiveTodayTotalText(
    baseCommittedTodayMs: Long,
    todayKey: StudyDayKey,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.todayHeroTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
    useRollingDigits: Boolean = false,
    dimTrailingSeconds: Boolean = false,
    autoSizeMinFontSize: TextUnit? = null,
    accessibilityLabelPrefix: String? = "Today's study total",
) {
    val contributesToToday = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    val nowElapsedMsState = rememberBoundaryAlignedTickMs(
        isTicking = contributesToToday && liveTimerState.isRunning,
        showSeconds = showSeconds,
        clock = clock,
        key = liveTimerState to baseCommittedTodayMs,
    ) { now ->
        val total = baseCommittedTodayMs + liveTimerState.computeActiveElapsedMs(now)
        countUpNextDelayMs(total, showSeconds)
    }

    val elapsedProvider: () -> Long = {
        val liveDelta = if (contributesToToday) {
            liveTimerState.computeActiveElapsedMs(nowElapsedMsState.value)
        } else {
            0L
        }
        baseCommittedTodayMs + liveDelta
    }

    val semanticsModifier = modifier.clearAndSetSemantics {
        val spokenDuration = formatSpokenDuration(elapsedProvider(), includeSeconds = showSeconds)
        contentDescription = if (accessibilityLabelPrefix.isNullOrBlank()) {
            spokenDuration
        } else {
            "$accessibilityLabelPrefix, $spokenDuration"
        }
    }

    if (useRollingDigits) {
        LiveRollingTimerText(
            elapsedMsProvider = elapsedProvider,
            modifier = semanticsModifier,
            style = style,
            color = color,
            showSeconds = showSeconds,
            alwaysShowHours = true,
            rollUpOnIncrease = true,
            dimTrailingSeconds = dimTrailingSeconds && showSeconds,
            autoSizeMinFontSize = autoSizeMinFontSize,
        )
    } else {
        TabularTimerText(
            elapsedMsProvider = elapsedProvider,
            modifier = semanticsModifier,
            style = style,
            color = color,
            showSeconds = showSeconds,
            alwaysShowHours = true,
        )
    }
}

/**
 * Leaf-isolated `52.dp` [ConicalActivityRing] + goal readout for `TodayHeroSection`.
 * Updates live while a session is running without triggering any parent recomposition.
 * Caps inner ring label scaling cleanly so `1.3×–1.5×` font scale never clips inside the 52dp ring.
 */
@Composable
fun LiveTodayGoalRing(
    baseCommittedTodayMs: Long,
    todayKey: StudyDayKey,
    dailyGoalSec: Int,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
) {
    val goalMs = dailyGoalSec.toLong() * 1_000L
    if (goalMs <= 0L) return

    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val contributesToToday = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    val liveTotalMs by produceState(
        initialValue = baseCommittedTodayMs + if (contributesToToday) {
            liveTimerState.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        } else {
            0L
        },
        key1 = baseCommittedTodayMs,
        key2 = liveTimerState,
        key3 = todayKey,
    ) {
        fun computeTotal(): Long = baseCommittedTodayMs + if (contributesToToday) {
            liveTimerState.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        } else {
            0L
        }
        value = computeTotal()
        if (!contributesToToday || !liveTimerState.isRunning) return@produceState
        while (true) {
            delay(1_000L)
            value = computeTotal()
        }
    }

    val progress = (liveTotalMs.toFloat() / goalMs.toFloat()).coerceAtLeast(0f)
    val pct = (progress * 100f).roundToInt().coerceAtLeast(0)
    val ringAccent = if (progress >= 1f) palette.positive else palette.accent
    val clampedRingDensity = LocalDensity.current.let { d ->
        Density(density = d.density, fontScale = d.fontScale.coerceAtMost(1.15f))
    }

    Column(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "Daily goal: $pct percent complete, " +
                "${formatSpokenDuration(liveTotalMs, includeSeconds = false)} of " +
                formatSpokenDuration(goalMs, includeSeconds = false)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ConicalActivityRing(
            progress = progress,
            size = 52.dp,
            strokeWidth = 5.dp,
            startColor = ringAccent,
            animateOnEntry = true,
        ) {
            CompositionLocalProvider(LocalDensity provides clampedRingDensity) {
                Text(
                    text = if (pct >= 1000) "999%" else "$pct%",
                    style = typography.caption.copy(fontSize = 11.sp),
                    color = if (progress >= 1f) palette.positive else palette.inkPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            text = DurationFormatter.formatCompact(goalMs),
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Leaf-isolated live multi-segment subject progress bar for `TodayHeroSection`.
 * Smoothly grows the active subject's proportional segment in real time during active sessions
 * while keeping `TodayScreen` completely free of 1Hz recompositions.
 */
@Composable
fun LiveMultiSegmentProgressBar(
    subjects: List<SubjectTodayProgress>,
    todayCommittedTotalMs: Long,
    todayKey: StudyDayKey,
    goalMs: Long,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
) {
    val palette = StudyTrackerThemeTokens.palette
    val subjectPalette = StudyTrackerThemeTokens.subjectPalette
    val contributesToToday = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    val liveActiveDeltaMs by produceState(
        initialValue = if (contributesToToday) {
            liveTimerState.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        } else {
            0L
        },
        key1 = liveTimerState,
        key2 = todayKey,
    ) {
        value = if (contributesToToday) {
            liveTimerState.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        } else {
            0L
        }
        if (!contributesToToday || !liveTimerState.isRunning) return@produceState
        while (true) {
            delay(1_000L)
            value = liveTimerState.computeActiveElapsedMs(clock.elapsedRealtimeMs())
        }
    }

    val activeSubjectId = if (contributesToToday) liveTimerState.subjectId else null
    val activeSlotIndex = liveTimerState.subjectColorSlot
    val trackColor = palette.elevated

    fun resolveColor(slotIdx: Int): Color {
        val safeIdx = Math.floorMod(slotIdx, subjectPalette.size)
        return subjectPalette[safeIdx].accent
    }

    val segments: List<Pair<Long, Color>> = buildList {
        var matchedActive = false
        for (item in subjects) {
            val extra = if (item.subject.id == activeSubjectId) {
                matchedActive = true
                liveActiveDeltaMs
            } else {
                0L
            }
            val ms = item.todayActiveMs + extra
            if (ms > 0L) {
                add(ms to resolveColor(item.subject.colorSlotIndex))
            }
        }
        if (activeSubjectId != null && !matchedActive && liveActiveDeltaMs > 0L) {
            add(liveActiveDeltaMs to resolveColor(activeSlotIndex))
        }
    }

    val totalLiveMs = todayCommittedTotalMs + liveActiveDeltaMs
    val denominatorMs = maxOf(goalMs, totalLiveMs, 1L)
    val barSummary = if (segments.isEmpty()) {
        "Today's study progress bar: no study time recorded yet"
    } else {
        val subjectPhrase = if (segments.size == 1) "1 subject" else "${segments.size} subjects"
        val goalPhrase = if (goalMs > 0L) {
            val pct = ((totalLiveMs.toFloat() / goalMs.toFloat()) * 100f).roundToInt().coerceAtLeast(0)
            ", $pct percent of daily goal"
        } else {
            ""
        }
        "Today's study progress bar: ${formatSpokenDuration(totalLiveMs, includeSeconds = false)} across $subjectPhrase$goalPhrase"
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = barSummary },
    ) {
        val radiusPx = size.height / 2f
        drawStudySquircle(
            color = trackColor,
            size = size,
            topLeftCornerPx = radiusPx,
        )
        var currentX = 0f
        val gapPx = 2.dp.toPx()
        segments.forEachIndexed { idx, (ms, color) ->
            val rawWidth = (ms.toFloat() / denominatorMs.toFloat()) * size.width
            val drawWidth = (rawWidth - if (idx < segments.lastIndex) gapPx else 0f)
                .coerceIn(0f, (size.width - currentX).coerceAtLeast(0f))
            if (drawWidth > 0.75f) {
                drawStudySquircle(
                    color = color,
                    topLeft = Offset(currentX, 0f),
                    size = Size(drawWidth, size.height),
                    topLeftCornerPx = radiusPx,
                )
                currentX += drawWidth + gapPx
            }
        }
    }
}

/**
 * Isolated leaf duration readout for a single subject row on TodayScreen.
 * Starts a 1Hz tick coroutine ONLY when [isActiveSubject] is `true` and the timer is running.
 * Never sets `liveRegion`; speaks natural duration units on focus.
 */
@Composable
fun LiveSubjectDurationText(
    subjectId: String,
    baseTodayMs: Long,
    todayKey: StudyDayKey,
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkSecondary,
) {
    val isActiveSubject = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        liveTimerState.subjectId == subjectId &&
        (liveTimerState.studyDayKey == null || liveTimerState.studyDayKey == todayKey)

    if (!isActiveSubject) {
        TabularTimerText(
            elapsedMsProvider = { baseTodayMs },
            modifier = modifier.clearAndSetSemantics {
                contentDescription = formatSpokenDuration(baseTodayMs, includeSeconds = true)
            },
            style = style,
            color = color,
            showSeconds = true,
            alwaysShowHours = true,
        )
        return
    }

    val nowElapsedMsState = rememberBoundaryAlignedTickMs(
        isTicking = liveTimerState.isRunning,
        showSeconds = true,
        clock = clock,
        key = liveTimerState to baseTodayMs,
    ) { now ->
        val total = baseTodayMs + liveTimerState.computeActiveElapsedMs(now)
        countUpNextDelayMs(total, showSeconds = true)
    }

    val elapsedProvider: () -> Long = {
        baseTodayMs + liveTimerState.computeActiveElapsedMs(nowElapsedMsState.value)
    }
    TabularTimerText(
        elapsedMsProvider = elapsedProvider,
        modifier = modifier.clearAndSetSemantics {
            contentDescription = formatSpokenDuration(elapsedProvider(), includeSeconds = true)
        },
        style = style,
        color = color,
        showSeconds = true,
        alwaysShowHours = true,
    )
}

/**
 * Isolated leaf hairline progress indicator for Pomodoro focus, Pomodoro break, or Countdown.
 * Updates strictly inside this leaf at 2Hz (smooth yet ultra-low power) when active.
 */
@Composable
fun LiveTargetProgressBar(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    val hasTarget = liveTimerState.targetDurationMs != null && liveTimerState.targetDurationMs!! > 0L
    if (!hasTarget) return

    val progress by produceState(
        initialValue = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs()),
        key1 = liveTimerState,
    ) {
        value = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs())
        if (!liveTimerState.isRunning || liveTimerState.isOvertime) return@produceState
        while (true) {
            delay(500L)
            value = liveTimerState.computeProgressFraction(clock.elapsedRealtimeMs())
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = "${(progress * 100).roundToInt().coerceIn(0, 100)} percent complete"
            },
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = radius,
        )
        val fillWidth = (size.width * progress.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (fillWidth > 0f) {
            drawRoundRect(
                color = activeColor,
                size = Size(fillWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * Isolated flagship Chronometer Ring stage for the `CHRONOMETER_RING` timer face.
 * Combines 60 horology dial ticks (illuminating as the sweep passes them) with a conical
 * [ConicalActivityRing] featuring a glowing leading end-cap and `> 100%` overtime overlap lap.
 * Exposes a crisp on-demand TalkBack progress summary (zero 1Hz live-region spam).
 */
@Composable
fun LiveChronometerRingCanvas(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    accentColor: Color,
    tickColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    ringDiameter: Dp = ConicalActivityRingSize.FOCUS_STAGE.diameter,
) {
    val sweepProgress by produceState(
        initialValue = computeRingProgress(liveTimerState, clock.elapsedRealtimeMs()),
        key1 = liveTimerState,
    ) {
        value = computeRingProgress(liveTimerState, clock.elapsedRealtimeMs())
        if (!liveTimerState.isRunning) return@produceState
        while (true) {
            delay(250L)
            value = computeRingProgress(liveTimerState, clock.elapsedRealtimeMs())
        }
    }

    val ringEndColor = lerp(accentColor, Color.White, 0.28f)

    Box(
        modifier = modifier.semantics {
            contentDescription = buildChronometerRingDescription(
                liveTimerState = liveTimerState,
                sweepProgress = sweepProgress,
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        // Outer 60-tick horology bezel with active tick illumination.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val majorLen = 8.dp.toPx()
                    val minorLen = 4.dp.toPx()
                    val majorStroke = 1.6.dp.toPx()
                    val minorStroke = 1.dp.toPx()
                    val outerInset = 2.dp.toPx()
                    val angles = DoubleArray(60) { i -> (i * 6.0 - 90.0) * (PI / 180.0) }
                    val cosTable = FloatArray(60) { i -> cos(angles[i]).toFloat() }
                    val sinTable = FloatArray(60) { i -> sin(angles[i]).toFloat() }

                    onDrawBehind {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val outerR = (size.minDimension / 2f) - outerInset
                        val activeTickFraction = if (sweepProgress > 1f) {
                            (sweepProgress % 1f).let { if (it <= 0.001f) 1f else it }
                        } else {
                            sweepProgress.coerceIn(0f, 1f)
                        }
                        val illuminatedCount = (activeTickFraction * 60f).toInt()

                        for (i in 0 until 60) {
                            val isMajor = i % 5 == 0
                            val tickLen = if (isMajor) majorLen else minorLen
                            val innerR = outerR - tickLen
                            val isPassed = i <= illuminatedCount && sweepProgress > 0.002f
                            val color = when {
                                isPassed -> accentColor.copy(alpha = if (isMajor) 0.72f else 0.36f)
                                isMajor -> tickColor.copy(alpha = 0.28f)
                                else -> tickColor.copy(alpha = 0.12f)
                            }
                            drawLine(
                                color = color,
                                start = Offset(center.x + innerR * cosTable[i], center.y + innerR * sinTable[i]),
                                end = Offset(center.x + outerR * cosTable[i], center.y + outerR * sinTable[i]),
                                strokeWidth = if (isMajor) majorStroke else minorStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )

        // Conical sweep ring with glowing leading end-cap & > 100% overtime lap shadow.
        ConicalActivityRing(
            progress = sweepProgress,
            size = ringDiameter,
            strokeWidth = 7.dp,
            startColor = accentColor,
            endColor = ringEndColor,
            trackColor = trackColor,
            animateOnEntry = false,
        )
    }
}

private fun buildChronometerRingDescription(
    liveTimerState: LiveTimerState,
    sweepProgress: Float,
): String {
    val targetMs = liveTimerState.targetDurationMs
    return when {
        liveTimerState.isOvertime && !liveTimerState.isBreak ->
            "Chronometer progress ring: target reached, overtime active"
        targetMs != null && targetMs > 0L -> {
            val pct = (sweepProgress * 100f).roundToInt().coerceIn(0, 100)
            val label = if (liveTimerState.isBreak) "Break progress ring" else "Chronometer progress ring"
            "$label: $pct percent complete"
        }
        else -> {
            val minutes = (sweepProgress * 60f).roundToInt().coerceAtLeast(0)
            "Chronometer dial ring: $minutes minutes elapsed"
        }
    }
}

private fun computeRingProgress(state: LiveTimerState, nowElapsedMs: Long): Float {
    if (!state.isActive) return 0f
    val targetMs = state.targetDurationMs
    if (targetMs != null && targetMs > 0L) {
        return if (state.isOvertime && !state.isBreak) {
            val overtimeMs = state.computeOvertimeMs(nowElapsedMs)
            1f + ((overtimeMs % targetMs).toFloat() / targetMs.toFloat())
        } else {
            state.computeProgressFraction(nowElapsedMs)
        }
    }
    // Stopwatch mode: 60-minute continuous horology revolution (spirals into overlap lap > 1h!).
    val elapsedMs = state.computeContinuousSessionElapsedMs(nowElapsedMs)
    return (elapsedMs.toFloat() / 3_600_000f).coerceAtLeast(0f)
}

/**
 * Crisp circular OKLCH subject dot with an optional subtle breathing glow when actively running.
 * Automatically renders static when [isPulsing] is `false` or [LocalPrefersReducedMotion] is active.
 */
@Composable
fun PulsingSubjectDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 10.dp,
) {
    val reducedMotion = LocalPrefersReducedMotion.current
    val shouldAnimate = isPulsing && !reducedMotion

    if (!shouldAnimate) {
        Canvas(modifier = modifier.size(dotSize)) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "subjectDotPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "subjectDotPulseAlpha",
    )
    val haloScale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "subjectDotHaloScale",
    )

    Box(modifier = modifier.size(dotSize)) {
        Canvas(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = (1f - (haloScale - 1f) / 0.75f).coerceIn(0f, 0.38f)
                },
        ) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
        Canvas(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer { alpha = pulseAlpha },
        ) {
            drawCircle(color = color, radius = size.minDimension / 2f)
        }
    }
}

/**
 * Leaf-isolated Flowtime earned-break button (`"Take Break (Nm)"`).
 *
 * Updates strictly inside this leaf once elapsed study time reaches `>= 60s` so `FocusModeScreen`
 * never recomposes on per-second ticks.
 */
@Composable
fun LiveFlowtimeEarnedBreakButton(
    liveTimerState: LiveTimerState,
    breakDivisor: Int,
    clock: MonotonicClock,
    accent: Color,
    container: Color,
    onContainer: Color,
    onTakeBreak: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (liveTimerState.mode != TimerMode.FLOWMODORO || liveTimerState.isBreak || !liveTimerState.isActive) {
        return
    }

    val earnedMinutes by produceState(
        initialValue = computeEarnedBreakMinutesOrNull(
            liveTimerState = liveTimerState,
            nowElapsedMs = clock.elapsedRealtimeMs(),
            breakDivisor = breakDivisor,
        ),
        key1 = liveTimerState,
        key2 = breakDivisor,
    ) {
        fun readMinutes(): Long? = computeEarnedBreakMinutesOrNull(
            liveTimerState = liveTimerState,
            nowElapsedMs = clock.elapsedRealtimeMs(),
            breakDivisor = breakDivisor,
        )
        value = readMinutes()
        if (!liveTimerState.isRunning) return@produceState
        while (true) {
            val now = clock.elapsedRealtimeMs()
            val activeMs = liveTimerState.computeContinuousSessionElapsedMs(now)
            val waitMs = if (activeMs < TimerDefaults.MIN_FLOWTIME_EARNED_BREAK_MS) {
                (TimerDefaults.MIN_FLOWTIME_EARNED_BREAK_MS - activeMs + 50L).coerceIn(250L, 5_000L)
            } else {
                5_000L
            }
            delay(waitMs)
            value = readMinutes()
        }
    }

    val mins = earnedMinutes ?: return
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shapes.pill)
            .background(container)
            .border(0.5.dp, accent.copy(alpha = 0.50f), shapes.pill)
            .tactilePressScale(pressedScale = 0.95f)
            .semantics { contentDescription = "Take Flowtime earned break of $mins minutes" }
            .clickable(role = Role.Button, onClick = onTakeBreak)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Coffee,
            contentDescription = null,
            tint = onContainer,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Take Break (${mins}m)",
            style = typography.label,
            color = onContainer,
            maxLines = 1,
        )
    }
}

private fun computeEarnedBreakMinutesOrNull(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
    breakDivisor: Int,
): Long? {
    val activeMs = liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
    if (activeMs < TimerDefaults.MIN_FLOWTIME_EARNED_BREAK_MS) return null
    val earnedMs = liveTimerState.computeEarnedBreakMs(nowElapsedMs, breakDivisor)
    return (earnedMs / 60_000L).coerceAtLeast(1L)
}
