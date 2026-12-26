package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.TactilePillSlider
import com.nibanus.studytracker.core.designsystem.components.TactileRulerPicker
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.feature.planner.rememberIsBatteryUnrestricted
import kotlin.math.roundToInt

private val OLED_DIM_TIMEOUT_OPTIONS: List<Pair<Int?, String>> = listOf(
    null to "Off",
    30 to "30s",
    60 to "60s",
    120 to "2m",
)

private val FLOWTIME_DIVISOR_OPTIONS: List<Pair<Int, String>> = listOf(
    3 to "÷3 (33%)",
    4 to "÷4 (25%)",
    5 to "÷5 (20%)",
    6 to "÷6 (17%)",
)

private val WARNING_CUE_BEFORE_END_OPTIONS: List<Pair<Int, String>> = listOf(
    0 to "Off",
    30 to "30s",
    60 to "60s",
    120 to "2m",
)

private val WEEKLY_TARGET_DAYS_OPTIONS: List<Int> = (1..7).toList()

private val GRACE_DAYS_OPTIONS: List<Pair<Int, String>> = listOf(
    0 to "0 days",
    1 to "1 day",
    2 to "2 days",
)

private enum class ExpandedRulerSetting {
    DAY_RESET,
    DAILY_GOAL,
    COUNTDOWN_DEFAULT,
}

private val DAILY_GOAL_QUICK_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    0 to "Off",
    120 to "2h",
    240 to "4h",
    360 to "6h",
    480 to "8h",
)

private val COUNTDOWN_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    15 to "15m",
    30 to "30m",
    45 to "45m",
    60 to "1h",
    90 to "1h 30m",
)

/**
 * Non-blurred modal bottom sheet for configuring study day boundary, daily goal,
 * Flowtime earned break ratio, Countdown default, Interval Audio Cues, Forgiving Consistency,
 * Calm OLED Dim behavior, Rest Day toggle, and OEM Battery Reliability.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimerSettingsSheet(
    preferences: UserPreferences,
    onDismiss: () -> Unit,
    onDayResetMinutesChange: (Int) -> Unit,
    onFlowtimeBreakDivisorChange: (Int) -> Unit,
    onCountdownDefaultMinChange: (Int) -> Unit,
    onAudioCuesEnabledChange: (Boolean) -> Unit,
    onWarningCueBeforeEndSecChange: (Int) -> Unit,
    onWeeklyTargetDaysChange: (Int) -> Unit,
    onForgivingGraceDaysChange: (Int) -> Unit,
    onOledDimTimeoutOptionChange: (Int?) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onDailyTotalGoalSecChange: (Int) -> Unit = {},
    isRestDayToday: Boolean = false,
    onToggleRestDay: () -> Unit = {},
    onOpenBatteryReliability: () -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isBatteryUnrestricted = rememberIsBatteryUnrestricted()

    var expandedRuler by rememberSaveable { mutableStateOf<ExpandedRulerSetting?>(null) }

    val selectedDimIndex = if (!preferences.oledDimEnabled) {
        0
    } else {
        when {
            preferences.oledDimTimeoutSec <= 45 -> 1
            preferences.oledDimTimeoutSec <= 90 -> 2
            else -> 3
        }
    }

    val clampedDivisor = preferences.flowtimeBreakDivisor.coerceIn(
        TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR,
        TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR,
    )

    val selectedWarningIndex = when {
        preferences.warningCueBeforeEndSec <= 0 -> 0
        preferences.warningCueBeforeEndSec <= 45 -> 1
        preferences.warningCueBeforeEndSec <= 90 -> 2
        else -> 3
    }

    val clampedWeeklyTarget = preferences.weeklyTargetDays.coerceIn(
        TimerDefaults.MIN_WEEKLY_TARGET_DAYS,
        TimerDefaults.MAX_WEEKLY_TARGET_DAYS,
    )
    val clampedGraceDays = preferences.forgivingGraceDaysPerWeek.coerceIn(
        TimerDefaults.MIN_FORGIVING_GRACE_DAYS_PER_WEEK,
        TimerDefaults.MAX_FORGIVING_GRACE_DAYS_PER_WEEK,
    )

    val dailyGoalMinutes = ((preferences.dailyTotalGoalSec / 60) / 15 * 15).coerceIn(0, 720)

    fun toggleRuler(setting: ExpandedRulerSetting) {
        haptic.subtleTap()
        expandedRuler = if (expandedRuler == setting) null else setting
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = shapes.sheet,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = "Timer Settings",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            // 1. Flowtime & Countdown
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Flowtime & Countdown",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Flowtime Earned Break Ratio",
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Earn 1/$clampedDivisor of your uninterrupted focus time as a guilt-free break",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    QuickPresetChipRow(
                        presets = FLOWTIME_DIVISOR_OPTIONS,
                        selectedValue = clampedDivisor,
                        onSelect = { divisor ->
                            haptic.modeDetent()
                            onFlowtimeBreakDivisorChange(divisor)
                        },
                    )
                }

                ExpandableRulerRow(
                    title = "Countdown Duration",
                    subtitle = "Target duration when starting Countdown mode",
                    valueText = DurationFormatter.formatCompact(preferences.countdownDefaultMin * 60_000L),
                    isExpanded = expandedRuler == ExpandedRulerSetting.COUNTDOWN_DEFAULT,
                    onToggleExpand = { toggleRuler(ExpandedRulerSetting.COUNTDOWN_DEFAULT) },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickPresetChipRow(
                            presets = COUNTDOWN_PRESETS_MIN,
                            selectedValue = preferences.countdownDefaultMin,
                            onSelect = { minutes ->
                                haptic.modeDetent()
                                onCountdownDefaultMinChange(minutes)
                            },
                        )
                        TactileRulerPicker(
                            value = preferences.countdownDefaultMin,
                            onValueChange = onCountdownDefaultMinChange,
                            minValue = 5,
                            maxValue = 240,
                            step = 5,
                            majorTickInterval = 6,
                            tickSpacing = 12.dp,
                            showHeaderReadout = false,
                            labelFormatter = { "${it}m" },
                            majorTickLabelFormatter = { m ->
                                if (m % 60 == 0) "${m / 60}h" else "${m}m"
                            },
                        )
                    }
                }
            }

            HairlineDivider()

            // 2. Interval Audio Cues
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Audio Cues",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                SettingsSwitchRow(
                    title = "Interval Audio Cues",
                    subtitle = "Play subtle real singing bowl and bell chimes on countdown & break milestones",
                    checked = preferences.audioCuesEnabled,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onAudioCuesEnabledChange(it)
                    },
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Warning Before End",
                        style = typography.sectionLabel,
                        color = if (preferences.audioCuesEnabled) palette.inkPrimary else palette.inkSecondary,
                    )
                    Text(
                        text = "Play a gentle warning chime shortly before a countdown or break ends",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    SegmentedPillBar(
                        options = WARNING_CUE_BEFORE_END_OPTIONS.map { it.second },
                        selectedIndex = selectedWarningIndex,
                        enabled = preferences.audioCuesEnabled,
                        onOptionSelected = { index ->
                            onWarningCueBeforeEndSecChange(WARNING_CUE_BEFORE_END_OPTIONS[index].first)
                        },
                    )
                }
            }

            HairlineDivider()

            // 3. Forgiving Consistency (Weekly Target Days 1-7 & Grace Days / Week 0-2)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Forgiving Consistency",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Weekly Target Days",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = "$clampedWeeklyTarget / 7 days",
                            style = typography.capsuleTimer,
                            color = palette.accent,
                        )
                    }
                    Text(
                        text = "Study days per week that represent 100% weekly consistency",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WEEKLY_TARGET_DAYS_OPTIONS.forEach { dayCount ->
                            val isSelected = clampedWeeklyTarget == dayCount
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(shapes.chip)
                                    .background(
                                        if (isSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.55f),
                                    )
                                    .border(
                                        width = if (isSelected) 1.dp else 0.5.dp,
                                        color = if (isSelected) palette.accent else palette.hairline,
                                        shape = shapes.chip,
                                    )
                                    .tactilePressScale(pressedScale = 0.94f)
                                    .semantics { selected = isSelected }
                                    .clickable(role = Role.RadioButton) {
                                        haptic.modeDetent()
                                        onWeeklyTargetDaysChange(dayCount)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$dayCount",
                                    style = typography.label,
                                    color = if (isSelected) palette.accent else palette.inkSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Grace Days / Week",
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Guilt-free off days allowed each week without breaking your streak",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    SegmentedPillBar(
                        options = GRACE_DAYS_OPTIONS.map { it.second },
                        selectedIndex = clampedGraceDays,
                        onOptionSelected = { index ->
                            onForgivingGraceDaysChange(GRACE_DAYS_OPTIONS[index].first)
                        },
                    )
                }
            }

            HairlineDivider()

            // 4. Study Day Boundary & Daily Study Goal
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Study Day & Goal",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                ExpandableRulerRow(
                    title = "Day-Reset Hour",
                    subtitle = if (preferences.dayResetMinutes == 0) {
                        "Midnight default (00:00)"
                    } else {
                        "Sessions before ${formatDayResetTime(preferences.dayResetMinutes)} count toward the previous day"
                    },
                    valueText = formatDayResetTime(preferences.dayResetMinutes),
                    isExpanded = expandedRuler == ExpandedRulerSetting.DAY_RESET,
                    onToggleExpand = { toggleRuler(ExpandedRulerSetting.DAY_RESET) },
                ) {
                    TactileRulerPicker(
                        value = preferences.dayResetMinutes,
                        onValueChange = { onDayResetMinutesChange(it) },
                        minValue = TimerDefaults.MIN_DAY_RESET_MINUTES,
                        maxValue = TimerDefaults.MAX_DAY_RESET_MINUTES,
                        step = TimerDefaults.DAY_RESET_STEP_MINUTES,
                        majorTickInterval = 2,
                        tickSpacing = 18.dp,
                        showHeaderReadout = false,
                        labelFormatter = { formatDayResetTime(it) },
                        majorTickLabelFormatter = { formatDayResetTime(it) },
                    )
                }

                ExpandableRulerRow(
                    title = "Daily Study Goal",
                    subtitle = "Target ring & progress bar benchmark on Today",
                    valueText = if (dailyGoalMinutes <= 0) {
                        "Off"
                    } else {
                        DurationFormatter.formatCompact(dailyGoalMinutes * 60_000L)
                    },
                    isExpanded = expandedRuler == ExpandedRulerSetting.DAILY_GOAL,
                    onToggleExpand = { toggleRuler(ExpandedRulerSetting.DAILY_GOAL) },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickPresetChipRow(
                            presets = DAILY_GOAL_QUICK_PRESETS_MIN,
                            selectedValue = dailyGoalMinutes,
                            onSelect = { minutes ->
                                haptic.modeDetent()
                                onDailyTotalGoalSecChange(minutes * 60)
                            },
                        )
                        TactileRulerPicker(
                            value = dailyGoalMinutes,
                            onValueChange = { onDailyTotalGoalSecChange(it * 60) },
                            minValue = 0,
                            maxValue = 720,
                            step = 15,
                            majorTickInterval = 4,
                            tickSpacing = 12.dp,
                            showHeaderReadout = false,
                            labelFormatter = { m ->
                                if (m <= 0) "Off" else DurationFormatter.formatCompact(m * 60_000L)
                            },
                            majorTickLabelFormatter = { m ->
                                if (m == 0) "0h" else "${m / 60}h"
                            },
                        )
                    }
                }
            }

            HairlineDivider()

            // 5. Calm OLED Dim & Focus Display
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Focus Mode & Calm OLED Dim",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Auto-Dim Timeout",
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Engages burn-in-safe #000000 OLED dim mode after inactivity while running",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    SegmentedPillBar(
                        options = OLED_DIM_TIMEOUT_OPTIONS.map { it.second },
                        selectedIndex = selectedDimIndex,
                        onOptionSelected = { index ->
                            onOledDimTimeoutOptionChange(OLED_DIM_TIMEOUT_OPTIONS[index].first)
                        },
                    )
                }

                val luminance = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f)
                val previewTint = if (preferences.oledDimNightAmber) {
                    Color(0xFFFFB266).copy(alpha = luminance)
                } else {
                    Color(0xFFF5F7FA).copy(alpha = luminance)
                }
                TactilePillSlider(
                    value = luminance,
                    onValueChange = { raw ->
                        val snapped = (raw * 100f).roundToInt() / 100f
                        onOledDimLuminanceChange(snapped.coerceIn(0.15f, 0.45f))
                    },
                    label = "Dim Clock Luminance",
                    valueText = "${(luminance * 100f).roundToInt()}%",
                    valueRange = 0.15f..0.45f,
                    steps = 29,
                    leadingPreview = {
                        Box(
                            modifier = Modifier
                                .clip(shapes.tile)
                                .background(palette.pureOledBlack)
                                .border(0.5.dp, Color.White.copy(alpha = 0.18f), shapes.tile)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "12:45",
                                style = typography.caption,
                                color = previewTint,
                            )
                        }
                    },
                )

                SettingsSwitchRow(
                    title = "Night Amber Tint",
                    subtitle = "Warm low-blue amber numerals in Calm OLED Dim mode",
                    checked = preferences.oledDimNightAmber,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onOledDimNightAmberChange(it)
                    },
                )

                SettingsSwitchRow(
                    title = "Hide Seconds in Dim Mode",
                    subtitle = "Displays HH:MM with 1/60Hz redraws for maximum OLED battery life",
                    checked = preferences.oledDimHideSeconds,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onOledDimHideSecondsChange(it)
                    },
                )

                SettingsSwitchRow(
                    title = "Keep Screen On in Focus Mode",
                    subtitle = "Prevents screen sleep while an active timer is running on desk",
                    checked = preferences.keepScreenOnInFocus,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onKeepScreenOnChange(it)
                    },
                )
            }

            HairlineDivider()

            // 6. Humane Rest Day & Background Reliability
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Rest Day & Reliability",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                SettingsSwitchRow(
                    title = "Mark Today as Rest Day",
                    subtitle = "Counts today as intentional recovery so consistency metrics stay humane",
                    checked = isRestDayToday,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onToggleRestDay()
                    },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(shapes.control)
                        .tactilePressScale(pressedScale = 0.985f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            onOpenBatteryReliability()
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (isBatteryUnrestricted) palette.positive else palette.warning,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Background Timer Reliability",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = if (isBatteryUnrestricted) {
                                "Unrestricted — Optimal"
                            } else {
                                "Optimized — Review 2-step OEM battery check"
                            },
                            style = typography.bodyCompact,
                            color = if (isBatteryUnrestricted) palette.positive else palette.warning,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = palette.inkTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ExpandableRulerRow(
    title: String,
    subtitle: String,
    valueText: String,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    rulerContent: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val reducedMotion = LocalPrefersReducedMotion.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.control)
            .background(
                if (isExpanded) {
                    palette.ground.copy(alpha = if (palette.isDark) 0.50f else 0.60f)
                } else {
                    Color.Transparent
                },
            )
            .then(
                if (isExpanded) {
                    Modifier.border(0.5.dp, palette.hairline, shapes.control)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = if (isExpanded) 12.dp else 0.dp, vertical = if (isExpanded) 10.dp else 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(shapes.chip)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (isExpanded) "Collapse $title picker" else "Expand $title picker",
                    onClick = onToggleExpand,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .clip(shapes.chip)
                    .background(if (isExpanded) palette.accentContainer else palette.interactive)
                    .border(
                        width = 0.5.dp,
                        color = if (isExpanded) palette.accent.copy(alpha = 0.5f) else palette.hairline,
                        shape = shapes.chip,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = valueText,
                    style = typography.capsuleTimer,
                    color = if (isExpanded) palette.accent else palette.inkPrimary,
                    maxLines = 1,
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = if (isExpanded) palette.accent else palette.inkSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = if (reducedMotion) fadeIn(tween(140)) else expandVertically() + fadeIn(),
            exit = if (reducedMotion) fadeOut(tween(120)) else shrinkVertically() + fadeOut(),
        ) {
            rulerContent()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickPresetChipRow(
    presets: List<Pair<Int, String>>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        presets.forEach { (value, label) ->
            val isSelected = selectedValue == value
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shapes.chip)
                    .background(if (isSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.55f))
                    .border(
                        width = if (isSelected) 1.dp else 0.5.dp,
                        color = if (isSelected) palette.accent else palette.hairline,
                        shape = shapes.chip,
                    )
                    .tactilePressScale(pressedScale = 0.95f)
                    .semantics { selected = isSelected }
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = typography.caption,
                    color = if (isSelected) palette.accent else palette.inkSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
            )
            Text(
                text = subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkSecondary,
                uncheckedTrackColor = palette.interactive,
                uncheckedBorderColor = palette.hairline,
            ),
        )
    }
}

fun formatDayResetTime(dayResetMinutes: Int): String {
    val clamped = dayResetMinutes.coerceIn(0, 360)
    val hours = clamped / 60
    val mins = clamped % 60
    return "%02d:%02d".format(hours, mins)
}
