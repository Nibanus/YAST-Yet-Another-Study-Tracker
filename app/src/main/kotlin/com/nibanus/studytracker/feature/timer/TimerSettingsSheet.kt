package com.nibanus.studytracker.feature.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.TactilePillSlider
import com.nibanus.studytracker.core.designsystem.components.TactileRulerPicker
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.feature.planner.rememberIsBatteryUnrestricted
import kotlin.math.roundToInt

private val ICON_BADGE_SHAPE = RoundedCornerShape(9.dp)

private val FLOWTIME_DIVISOR_OPTIONS: List<Triple<Int, String, String>> = listOf(
    Triple(3, "÷3", "33%"),
    Triple(4, "÷4", "25%"),
    Triple(5, "÷5", "20%"),
    Triple(6, "÷6", "17%"),
)

private val COUNTDOWN_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    15 to "15m",
    30 to "30m",
    45 to "45m",
    60 to "1h",
    90 to "90m",
)

private val DAILY_GOAL_QUICK_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    0 to "Off",
    120 to "2h",
    240 to "4h",
    360 to "6h",
    480 to "8h",
)

private val WEEKLY_TARGET_DAYS_OPTIONS: List<Int> = (1..7).toList()

private val GRACE_DAYS_OPTIONS: List<Pair<Int, String>> = listOf(
    0 to "0 days",
    1 to "1 day",
    2 to "2 days",
)

private val WARNING_CUE_BEFORE_END_OPTIONS: List<Pair<Int, String>> = listOf(
    0 to "Off",
    30 to "30s",
    60 to "60s",
    120 to "2m",
)

private val OLED_DIM_TIMEOUT_OPTIONS: List<Pair<Int?, String>> = listOf(
    null to "Off",
    30 to "30s",
    60 to "60s",
    120 to "2m",
)

private enum class FocusedSettingEditor {
    FLOWTIME_BREAK,
    COUNTDOWN_DEFAULT,
    DAY_RESET,
    DAILY_GOAL,
    WEEKLY_CONSISTENCY,
    AUDIO_CHIMES,
    CALM_OLED_DIM,
}

/**
 * Full-screen, Apple iOS-calm Settings experience using progressive disclosure:
 * 4 serene inset-grouped tonal cards (`Timer`, `Goals & Rhythm`, `Focus & Audio`, `Reliability`)
 * where every drill-down row opens a focused single-purpose bottom sheet with generous breathing room.
 */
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
    onOpenCalendarImport: () -> Unit = {},
    onOpenBatteryReliability: () -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val isBatteryUnrestricted = rememberIsBatteryUnrestricted()

    var activeEditor by rememberSaveable { mutableStateOf<FocusedSettingEditor?>(null) }
    val listState = rememberLazyListState()
    val showCompactTopTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 }
    }

    val clampedDivisor = preferences.flowtimeBreakDivisor.coerceIn(
        TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR,
        TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR,
    )
    val clampedWeeklyTarget = preferences.weeklyTargetDays.coerceIn(
        TimerDefaults.MIN_WEEKLY_TARGET_DAYS,
        TimerDefaults.MAX_WEEKLY_TARGET_DAYS,
    )
    val clampedGraceDays = preferences.forgivingGraceDaysPerWeek.coerceIn(
        TimerDefaults.MIN_FORGIVING_GRACE_DAYS_PER_WEEK,
        TimerDefaults.MAX_FORGIVING_GRACE_DAYS_PER_WEEK,
    )
    val dailyGoalMinutes = ((preferences.dailyTotalGoalSec / 60) / 15 * 15).coerceIn(0, 720)

    val dailyGoalSummary = if (dailyGoalMinutes <= 0) {
        "Off"
    } else {
        DurationFormatter.formatCompact(dailyGoalMinutes * 60_000L)
    }

    val audioChimesSummary = when {
        !preferences.audioCuesEnabled -> "Off"
        preferences.warningCueBeforeEndSec <= 0 -> "On"
        preferences.warningCueBeforeEndSec >= 120 -> "2m warning"
        else -> "${preferences.warningCueBeforeEndSec}s warning"
    }

    val oledDimSummary = when {
        !preferences.oledDimEnabled -> "Off"
        preferences.oledDimTimeoutSec >= 120 -> "After 2m"
        else -> "After ${preferences.oledDimTimeoutSec}s"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.ground),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Serene Top Navigation Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 22.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .tactilePressScale(pressedScale = 0.92f)
                            .semantics { contentDescription = "Close settings" }
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Back",
                            ) {
                                haptic.subtleTap()
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    if (showCompactTopTitle) {
                        Text(
                            text = "Settings",
                            style = typography.title,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Spacious Inset-Grouped Settings List
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 22.dp,
                        end = 22.dp,
                        top = 4.dp,
                        bottom = 36.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    item(key = "settings_large_title") {
                        Text(
                            text = "Settings",
                            style = typography.headline.copy(
                                fontSize = 30.sp,
                                lineHeight = 36.sp,
                                letterSpacing = (-0.5).sp,
                            ),
                            color = palette.inkPrimary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }

                    // Group 1 — Timer
                    item(key = "group_timer") {
                        SettingsInsetGroup(title = "Timer") {
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.Coffee,
                                iconTint = palette.accent,
                                title = "Flowtime Break",
                                valueText = "1/$clampedDivisor of focus",
                                onClick = { activeEditor = FocusedSettingEditor.FLOWTIME_BREAK },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.HourglassBottom,
                                iconTint = palette.accent,
                                title = "Countdown Default",
                                valueText = "${preferences.countdownDefaultMin}m",
                                onClick = { activeEditor = FocusedSettingEditor.COUNTDOWN_DEFAULT },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.Schedule,
                                iconTint = palette.warning,
                                title = "Study Day Starts",
                                valueText = formatDayResetTime(preferences.dayResetMinutes),
                                onClick = { activeEditor = FocusedSettingEditor.DAY_RESET },
                            )
                        }
                    }

                    // Group 2 — Goals & Rhythm
                    item(key = "group_goals_rhythm") {
                        SettingsInsetGroup(title = "Goals & Rhythm") {
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.Flag,
                                iconTint = palette.positive,
                                title = "Daily Study Goal",
                                valueText = dailyGoalSummary,
                                onClick = { activeEditor = FocusedSettingEditor.DAILY_GOAL },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.DateRange,
                                iconTint = palette.accent,
                                title = "Weekly Consistency",
                                valueText = "${clampedWeeklyTarget}d · $clampedGraceDays grace",
                                onClick = { activeEditor = FocusedSettingEditor.WEEKLY_CONSISTENCY },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsToggleRow(
                                icon = Icons.Rounded.Bedtime,
                                iconTint = palette.positive,
                                title = "Rest Day Today",
                                checked = isRestDayToday,
                                onCheckedChange = { onToggleRestDay() },
                            )
                        }
                    }

                    // Group 3 — Focus & Audio
                    item(key = "group_focus_audio") {
                        SettingsInsetGroup(title = "Focus & Audio") {
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.NotificationsNone,
                                iconTint = palette.accent,
                                title = "Audio Chimes",
                                valueText = audioChimesSummary,
                                onClick = { activeEditor = FocusedSettingEditor.AUDIO_CHIMES },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.DarkMode,
                                iconTint = palette.warning,
                                title = "Calm OLED Dim",
                                valueText = oledDimSummary,
                                onClick = { activeEditor = FocusedSettingEditor.CALM_OLED_DIM },
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsToggleRow(
                                icon = Icons.Rounded.WbSunny,
                                iconTint = palette.warning,
                                title = "Keep Screen On",
                                checked = preferences.keepScreenOnInFocus,
                                onCheckedChange = onKeepScreenOnChange,
                            )
                        }
                    }

                    // Group 4 — System
                    item(key = "group_reliability") {
                        SettingsInsetGroup(title = "System") {
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.CalendarMonth,
                                iconTint = palette.accent,
                                title = "Import from Calendar",
                                valueText = "Google · .ics",
                                onClick = onOpenCalendarImport,
                            )
                            HairlineDivider(startIndent = 58.dp)
                            SettingsDrillDownRow(
                                icon = Icons.Rounded.BatteryChargingFull,
                                iconTint = if (isBatteryUnrestricted) palette.positive else palette.warning,
                                title = "Background Timer",
                                valueText = if (isBatteryUnrestricted) "Unrestricted" else "Check",
                                valueColor = if (isBatteryUnrestricted) palette.positive else palette.warning,
                                onClick = onOpenBatteryReliability,
                            )
                        }
                    }
                }
            }

            // Focused Single-Purpose Sub-Sheets (1 control per sheet, spacious breathing room)
            when (activeEditor) {
                FocusedSettingEditor.FLOWTIME_BREAK -> {
                    FlowtimeBreakEditorSheet(
                        clampedDivisor = clampedDivisor,
                        onSelectDivisor = onFlowtimeBreakDivisorChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.COUNTDOWN_DEFAULT -> {
                    CountdownDefaultEditorSheet(
                        countdownDefaultMin = preferences.countdownDefaultMin,
                        onCountdownDefaultMinChange = onCountdownDefaultMinChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.DAY_RESET -> {
                    StudyDayStartsEditorSheet(
                        dayResetMinutes = preferences.dayResetMinutes,
                        onDayResetMinutesChange = onDayResetMinutesChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.DAILY_GOAL -> {
                    DailyStudyGoalEditorSheet(
                        dailyGoalMinutes = dailyGoalMinutes,
                        onDailyGoalMinutesChange = { onDailyTotalGoalSecChange(it * 60) },
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.WEEKLY_CONSISTENCY -> {
                    WeeklyConsistencyEditorSheet(
                        clampedWeeklyTarget = clampedWeeklyTarget,
                        clampedGraceDays = clampedGraceDays,
                        onWeeklyTargetDaysChange = onWeeklyTargetDaysChange,
                        onForgivingGraceDaysChange = onForgivingGraceDaysChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.AUDIO_CHIMES -> {
                    AudioChimesEditorSheet(
                        audioCuesEnabled = preferences.audioCuesEnabled,
                        warningCueBeforeEndSec = preferences.warningCueBeforeEndSec,
                        onAudioCuesEnabledChange = onAudioCuesEnabledChange,
                        onWarningCueBeforeEndSecChange = onWarningCueBeforeEndSecChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                FocusedSettingEditor.CALM_OLED_DIM -> {
                    CalmOledDimEditorSheet(
                        preferences = preferences,
                        onOledDimTimeoutOptionChange = onOledDimTimeoutOptionChange,
                        onOledDimLuminanceChange = onOledDimLuminanceChange,
                        onOledDimNightAmberChange = onOledDimNightAmberChange,
                        onOledDimHideSecondsChange = onOledDimHideSecondsChange,
                        onDismiss = { activeEditor = null },
                    )
                }
                null -> Unit
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Apple Inset-Grouped Primitives
// -----------------------------------------------------------------------------

@Composable
private fun SettingsInsetGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = typography.label,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp, bottom = 10.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(palette.raised),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(ICON_BADGE_SHAPE)
            .background(tint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsDrillDownRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    valueText: String,
    onClick: () -> Unit,
    valueColor: Color = StudyTrackerThemeTokens.palette.inkSecondary,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $valueText"
            }
            .clickable(
                role = Role.Button,
                onClickLabel = "Configure $title",
            ) {
                haptic.subtleTap()
                onClick()
            }
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(icon = icon, tint = iconTint)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = typography.sectionLabel,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = valueText,
            style = typography.bodyCompact.copy(fontSize = 14.sp),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.inkTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Switch) {
                haptic.subtleTap()
                onCheckedChange(!checked)
            }
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(icon = icon, tint = iconTint)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = typography.sectionLabel,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        CalmSettingsSwitch(
            checked = checked,
            onCheckedChange = {
                haptic.subtleTap()
                onCheckedChange(it)
            },
        )
    }
}

@Composable
private fun SubSheetToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Switch) {
                haptic.subtleTap()
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = typography.sectionLabel,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CalmSettingsSwitch(
            checked = checked,
            onCheckedChange = {
                haptic.subtleTap()
                onCheckedChange(it)
            },
        )
    }
}

@Composable
private fun CalmSettingsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = palette.onAccent,
            checkedTrackColor = palette.accent,
            uncheckedThumbColor = palette.inkSecondary,
            uncheckedTrackColor = palette.interactive,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

// -----------------------------------------------------------------------------
// Focused Single-Purpose Sub-Sheets
// -----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FocusedSettingSheet(
    title: String,
    helperText: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = typography.headline,
                    color = palette.inkPrimary,
                )
                Text(
                    text = helperText,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            content()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(shapes.control)
                    .background(palette.accent)
                    .tactilePressScale(pressedScale = 0.98f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        onDismiss()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Done",
                    style = typography.label,
                    color = palette.onAccent,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun FlowtimeBreakEditorSheet(
    clampedDivisor: Int,
    onSelectDivisor: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    FocusedSettingSheet(
        title = "Flowtime Break",
        helperText = "Earn 1/$clampedDivisor of your uninterrupted focus time as a break.",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "1 / $clampedDivisor",
                style = typography.metric,
                color = palette.accent,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FLOWTIME_DIVISOR_OPTIONS.forEach { (divisor, ratioLabel, pctLabel) ->
                    val isSelected = clampedDivisor == divisor
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 66.dp)
                            .clip(shapes.control)
                            .background(
                                when {
                                    isSelected -> palette.accentContainer
                                    palette.isDark -> palette.ground.copy(alpha = 0.65f)
                                    else -> palette.ground
                                },
                            )
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.dp, palette.accent.copy(alpha = 0.65f), shapes.control)
                                } else {
                                    Modifier
                                },
                            )
                            .tactilePressScale(pressedScale = 0.95f)
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) {
                                haptic.modeDetent()
                                onSelectDivisor(divisor)
                            }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        Text(
                            text = ratioLabel,
                            style = typography.sectionLabel,
                            color = if (isSelected) palette.accent else palette.inkPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = pctLabel,
                            style = typography.caption,
                            color = if (isSelected) palette.accent else palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownDefaultEditorSheet(
    countdownDefaultMin: Int,
    onCountdownDefaultMinChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    FocusedSettingSheet(
        title = "Countdown Default",
        helperText = "Target duration when starting Countdown mode.",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = DurationFormatter.formatCompact(countdownDefaultMin * 60_000L),
                style = typography.metric,
                color = palette.inkPrimary,
            )

            SingleRowPresetSelector(
                presets = COUNTDOWN_PRESETS_MIN,
                selectedValue = countdownDefaultMin,
                onSelect = { minutes ->
                    haptic.modeDetent()
                    onCountdownDefaultMinChange(minutes)
                },
            )

            TactileRulerPicker(
                value = countdownDefaultMin,
                onValueChange = onCountdownDefaultMinChange,
                minValue = 5,
                maxValue = 240,
                step = 5,
                majorTickInterval = 6,
                tickSpacing = 14.dp,
                showHeaderReadout = false,
                labelFormatter = { "${it}m" },
                majorTickLabelFormatter = { m ->
                    if (m % 60 == 0) "${m / 60}h" else "${m}m"
                },
            )
        }
    }
}

@Composable
private fun StudyDayStartsEditorSheet(
    dayResetMinutes: Int,
    onDayResetMinutesChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    FocusedSettingSheet(
        title = "Study Day Starts",
        helperText = if (dayResetMinutes == 0) {
            "A new study day begins at midnight."
        } else {
            "Sessions before ${formatDayResetTime(dayResetMinutes)} count toward yesterday."
        },
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = formatDayResetTime(dayResetMinutes),
                style = typography.metric,
                color = palette.inkPrimary,
            )

            TactileRulerPicker(
                value = dayResetMinutes,
                onValueChange = onDayResetMinutesChange,
                minValue = TimerDefaults.MIN_DAY_RESET_MINUTES,
                maxValue = TimerDefaults.MAX_DAY_RESET_MINUTES,
                step = TimerDefaults.DAY_RESET_STEP_MINUTES,
                majorTickInterval = 2,
                tickSpacing = 20.dp,
                showHeaderReadout = false,
                labelFormatter = { formatDayResetTime(it) },
                majorTickLabelFormatter = { formatDayResetTime(it) },
            )
        }
    }
}

@Composable
private fun DailyStudyGoalEditorSheet(
    dailyGoalMinutes: Int,
    onDailyGoalMinutesChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    FocusedSettingSheet(
        title = "Daily Study Goal",
        helperText = "Target benchmark for your daily ring and progress bar.",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = if (dailyGoalMinutes <= 0) {
                    "Off"
                } else {
                    DurationFormatter.formatCompact(dailyGoalMinutes * 60_000L)
                },
                style = typography.metric,
                color = if (dailyGoalMinutes <= 0) palette.inkSecondary else palette.inkPrimary,
            )

            SingleRowPresetSelector(
                presets = DAILY_GOAL_QUICK_PRESETS_MIN,
                selectedValue = dailyGoalMinutes,
                onSelect = { minutes ->
                    haptic.modeDetent()
                    onDailyGoalMinutesChange(minutes)
                },
            )

            TactileRulerPicker(
                value = dailyGoalMinutes,
                onValueChange = onDailyGoalMinutesChange,
                minValue = 0,
                maxValue = 720,
                step = 15,
                majorTickInterval = 4,
                tickSpacing = 14.dp,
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

@Composable
private fun WeeklyConsistencyEditorSheet(
    clampedWeeklyTarget: Int,
    clampedGraceDays: Int,
    onWeeklyTargetDaysChange: (Int) -> Unit,
    onForgivingGraceDaysChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    FocusedSettingSheet(
        title = "Weekly Consistency",
        helperText = "Choose your weekly study target and guilt-free grace days.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Weekly target",
                        style = typography.label,
                        color = palette.inkSecondary,
                    )
                    Text(
                        text = "$clampedWeeklyTarget / 7 days",
                        style = typography.capsuleTimer,
                        color = palette.accent,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WEEKLY_TARGET_DAYS_OPTIONS.forEach { dayCount ->
                        val isSelected = clampedWeeklyTarget == dayCount
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(shapes.control)
                                .background(
                                    when {
                                        isSelected -> palette.accentContainer
                                        palette.isDark -> palette.ground.copy(alpha = 0.65f)
                                        else -> palette.ground
                                    },
                                )
                                .then(
                                    if (isSelected) {
                                        Modifier.border(1.dp, palette.accent.copy(alpha = 0.65f), shapes.control)
                                    } else {
                                        Modifier
                                    },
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

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Grace days per week",
                    style = typography.label,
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
    }
}

@Composable
private fun AudioChimesEditorSheet(
    audioCuesEnabled: Boolean,
    warningCueBeforeEndSec: Int,
    onAudioCuesEnabledChange: (Boolean) -> Unit,
    onWarningCueBeforeEndSecChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val selectedWarningIndex = when {
        warningCueBeforeEndSec <= 0 -> 0
        warningCueBeforeEndSec <= 45 -> 1
        warningCueBeforeEndSec <= 90 -> 2
        else -> 3
    }

    FocusedSettingSheet(
        title = "Audio Chimes",
        helperText = "Subtle singing bowl cues for countdown and break milestones.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(if (palette.isDark) palette.ground.copy(alpha = 0.65f) else palette.ground),
            ) {
                SubSheetToggleRow(
                    title = "Interval Chimes",
                    checked = audioCuesEnabled,
                    onCheckedChange = onAudioCuesEnabledChange,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Warning before end",
                    style = typography.label,
                    color = if (audioCuesEnabled) palette.inkSecondary else palette.inkTertiary,
                )
                SegmentedPillBar(
                    options = WARNING_CUE_BEFORE_END_OPTIONS.map { it.second },
                    selectedIndex = selectedWarningIndex,
                    enabled = audioCuesEnabled,
                    onOptionSelected = { index ->
                        onWarningCueBeforeEndSecChange(WARNING_CUE_BEFORE_END_OPTIONS[index].first)
                    },
                )
            }
        }
    }
}

@Composable
private fun CalmOledDimEditorSheet(
    preferences: UserPreferences,
    onOledDimTimeoutOptionChange: (Int?) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val selectedDimIndex = if (!preferences.oledDimEnabled) {
        0
    } else {
        when {
            preferences.oledDimTimeoutSec <= 45 -> 1
            preferences.oledDimTimeoutSec <= 90 -> 2
            else -> 3
        }
    }
    val luminance = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f)
    val previewTint = if (preferences.oledDimNightAmber) {
        Color(0xFFFFB266).copy(alpha = luminance)
    } else {
        Color(0xFFF5F7FA).copy(alpha = luminance)
    }

    FocusedSettingSheet(
        title = "Calm OLED Dim",
        helperText = "Burn-in-safe true-black display after inactivity while running.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Auto-dim timeout",
                    style = typography.label,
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

            TactilePillSlider(
                value = luminance,
                onValueChange = { raw ->
                    val snapped = (raw * 100f).roundToInt() / 100f
                    onOledDimLuminanceChange(snapped.coerceIn(0.15f, 0.45f))
                },
                label = "Clock Luminance",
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(if (palette.isDark) palette.ground.copy(alpha = 0.65f) else palette.ground),
            ) {
                SubSheetToggleRow(
                    title = "Night Amber Tint",
                    checked = preferences.oledDimNightAmber,
                    onCheckedChange = onOledDimNightAmberChange,
                )
                HairlineDivider(startIndent = 16.dp)
                SubSheetToggleRow(
                    title = "Hide Seconds",
                    checked = preferences.oledDimHideSeconds,
                    onCheckedChange = onOledDimHideSecondsChange,
                )
            }
        }
    }
}

@Composable
private fun SingleRowPresetSelector(
    presets: List<Pair<Int, String>>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { (value, label) ->
            val isSelected = selectedValue == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(shapes.chip)
                    .background(
                        when {
                            isSelected -> palette.accentContainer
                            palette.isDark -> palette.ground.copy(alpha = 0.65f)
                            else -> palette.ground
                        },
                    )
                    .then(
                        if (isSelected) {
                            Modifier.border(1.dp, palette.accent.copy(alpha = 0.65f), shapes.chip)
                        } else {
                            Modifier
                        },
                    )
                    .tactilePressScale(pressedScale = 0.95f)
                    .semantics { selected = isSelected }
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = typography.label,
                    color = if (isSelected) palette.accent else palette.inkSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

fun formatDayResetTime(dayResetMinutes: Int): String {
    val clamped = dayResetMinutes.coerceIn(0, 360)
    val hours = clamped / 60
    val mins = clamped % 60
    return "%02d:%02d".format(hours, mins)
}
