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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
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

/**
 * Non-blurred modal bottom sheet for configuring study day boundary, Pomodoro cadence,
 * Countdown default, Calm OLED Dim behavior, ad-hoc Rest Day toggle, and OEM Battery Reliability.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerSettingsSheet(
    preferences: UserPreferences,
    onDismiss: () -> Unit,
    onDayResetMinutesChange: (Int) -> Unit,
    onPomodoroFocusMinChange: (Int) -> Unit,
    onPomodoroBreakMinChange: (Int) -> Unit,
    onPomodoroAutoOvertimeChange: (Boolean) -> Unit,
    onCountdownDefaultMinChange: (Int) -> Unit,
    onOledDimTimeoutOptionChange: (Int?) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    isRestDayToday: Boolean = false,
    onToggleRestDay: () -> Unit = {},
    onOpenBatteryReliability: () -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isBatteryUnrestricted = rememberIsBatteryUnrestricted()

    val selectedDimIndex = if (!preferences.oledDimEnabled) {
        0
    } else {
        when {
            preferences.oledDimTimeoutSec <= 45 -> 1
            preferences.oledDimTimeoutSec <= 90 -> 2
            else -> 3
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Timer Settings",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            // 1. Day-Reset Boundary (00:00 - 06:00 in 30m steps)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Study Day Boundary",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                SettingsStepperRow(
                    title = "Day-Reset Hour",
                    subtitle = if (preferences.dayResetMinutes == 0) {
                        "Midnight default (00:00)"
                    } else {
                        "Sessions before ${formatDayResetTime(preferences.dayResetMinutes)} count toward the previous day"
                    },
                    valueText = formatDayResetTime(preferences.dayResetMinutes),
                    canDecrement = preferences.dayResetMinutes > TimerDefaults.MIN_DAY_RESET_MINUTES,
                    canIncrement = preferences.dayResetMinutes < TimerDefaults.MAX_DAY_RESET_MINUTES,
                    onDecrement = {
                        haptic.modeDetent()
                        onDayResetMinutesChange(
                            (preferences.dayResetMinutes - TimerDefaults.DAY_RESET_STEP_MINUTES)
                                .coerceAtLeast(TimerDefaults.MIN_DAY_RESET_MINUTES),
                        )
                    },
                    onIncrement = {
                        haptic.modeDetent()
                        onDayResetMinutesChange(
                            (preferences.dayResetMinutes + TimerDefaults.DAY_RESET_STEP_MINUTES)
                                .coerceAtMost(TimerDefaults.MAX_DAY_RESET_MINUTES),
                        )
                    },
                )
            }

            HairlineDivider()

            // 2. Pomodoro & Countdown
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Pomodoro & Countdown",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                SettingsStepperRow(
                    title = "Pomodoro Focus",
                    subtitle = "Focus block target duration",
                    valueText = "${preferences.pomodoroFocusMin}m",
                    canDecrement = preferences.pomodoroFocusMin > 5,
                    canIncrement = preferences.pomodoroFocusMin < 120,
                    onDecrement = {
                        haptic.modeDetent()
                        onPomodoroFocusMinChange((preferences.pomodoroFocusMin - 5).coerceAtLeast(5))
                    },
                    onIncrement = {
                        haptic.modeDetent()
                        onPomodoroFocusMinChange((preferences.pomodoroFocusMin + 5).coerceAtMost(120))
                    },
                )

                SettingsStepperRow(
                    title = "Pomodoro Break",
                    subtitle = "Rest countdown between focus blocks",
                    valueText = "${preferences.pomodoroBreakMin}m",
                    canDecrement = preferences.pomodoroBreakMin > 1,
                    canIncrement = preferences.pomodoroBreakMin < 30,
                    onDecrement = {
                        haptic.modeDetent()
                        val step = if (preferences.pomodoroBreakMin > 5) 5 else 1
                        onPomodoroBreakMinChange((preferences.pomodoroBreakMin - step).coerceAtLeast(1))
                    },
                    onIncrement = {
                        haptic.modeDetent()
                        val step = if (preferences.pomodoroBreakMin >= 5) 5 else 1
                        onPomodoroBreakMinChange((preferences.pomodoroBreakMin + step).coerceAtMost(30))
                    },
                )

                SettingsSwitchRow(
                    title = "Pomodoro Auto-Overtime",
                    subtitle = "Keep counting study flow past target until you start a break",
                    checked = preferences.pomodoroAutoOvertime,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onPomodoroAutoOvertimeChange(it)
                    },
                )

                SettingsStepperRow(
                    title = "Countdown Default",
                    subtitle = "Target duration when starting Countdown mode",
                    valueText = "${preferences.countdownDefaultMin}m",
                    canDecrement = preferences.countdownDefaultMin > 5,
                    canIncrement = preferences.countdownDefaultMin < 240,
                    onDecrement = {
                        haptic.modeDetent()
                        onCountdownDefaultMinChange((preferences.countdownDefaultMin - 5).coerceAtLeast(5))
                    },
                    onIncrement = {
                        haptic.modeDetent()
                        onCountdownDefaultMinChange((preferences.countdownDefaultMin + 5).coerceAtMost(240))
                    },
                )
            }

            HairlineDivider()

            // 3. Calm OLED Dim & Focus Display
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

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val luminance = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f)
                    val previewTint = if (preferences.oledDimNightAmber) {
                        Color(0xFFFFB266).copy(alpha = luminance)
                    } else {
                        Color(0xFFF5F7FA).copy(alpha = luminance)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Dim Clock Luminance",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.pureOledBlack)
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "12:45",
                                    style = typography.caption,
                                    color = previewTint,
                                )
                            }
                            Text(
                                text = "${(luminance * 100f).roundToInt()}%",
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                            )
                        }
                    }

                    Slider(
                        value = luminance,
                        onValueChange = { raw ->
                            val snapped = (raw * 100f).roundToInt() / 100f
                            onOledDimLuminanceChange(snapped.coerceIn(0.15f, 0.45f))
                        },
                        valueRange = 0.15f..0.45f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.interactive,
                        ),
                    )
                }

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

            // 4. Humane Rest Day & Background Reliability (OEM Battery Check)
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
                        .clip(RoundedCornerShape(14.dp))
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
private fun SettingsStepperRow(
    title: String,
    subtitle: String,
    valueText: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier.fillMaxWidth(),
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StepperIconButton(
                enabled = canDecrement,
                contentDescription = "Decrease $title",
                onClick = onDecrement,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = null,
                    tint = if (canDecrement) palette.inkPrimary else palette.inkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }

            Text(
                text = valueText,
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            StepperIconButton(
                enabled = canIncrement,
                contentDescription = "Increase $title",
                onClick = onIncrement,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (canIncrement) palette.inkPrimary else palette.inkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun StepperIconButton(
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    Box(
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(pressedScale = 0.92f, enabled = enabled)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.interactive)
                .border(0.5.dp, palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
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
