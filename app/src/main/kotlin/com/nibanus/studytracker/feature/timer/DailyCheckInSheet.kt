package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.TactileRulerPicker
import com.nibanus.studytracker.core.designsystem.components.TactileWheelTimePicker
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.StudyDayKey
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CHECKIN_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())

private val ENERGY_LEVEL_LABELS: List<Pair<Int, String>> = listOf(
    1 to "Low",
    2 to "Tired",
    3 to "Okay",
    4 to "Good",
    5 to "Peak",
)

private const val DEFAULT_SLEEP_TENTHS: Int = 75 // 7.5h
private const val MIN_SLEEP_PICKER_TENTHS: Int = 20 // 2.0h
private const val MAX_SLEEP_PICKER_TENTHS: Int = 120 // 12.0h
private const val SLEEP_PICKER_STEP_TENTHS: Int = 5 // 0.5h
private const val DEFAULT_BEDTIME_MINUTES: Int = 23 * 60 + 30 // 23:30
private const val DEFAULT_WAKE_MINUTES: Int = 7 * 60 + 30 // 07:30

private const val CLOCK_FIELD_BEDTIME = "BEDTIME"
private const val CLOCK_FIELD_WAKE = "WAKE"

/**
 * Formats tenths of an hour cleanly (e.g. `75` -> `"7.5h"`, `80` -> `"8.0h"`).
 */
fun formatSleepHoursTenths(sleepHoursTenths: Int): String {
    val clamped = sleepHoursTenths.coerceIn(
        DailyCheckIn.MIN_SLEEP_TENTHS,
        DailyCheckIn.MAX_SLEEP_TENTHS,
    )
    val whole = clamped / 10
    val tenth = clamped % 10
    return "$whole.${tenth}h"
}

/**
 * Formats the calm 1-line Daily Check-In pill label shown on TodayScreen.
 */
fun formatDailyCheckInPillText(checkIn: DailyCheckIn?): String {
    if (checkIn == null) return "Check in · Energy & sleep"
    val parts = ArrayList<String>(2)
    checkIn.energyLevel?.let { parts += "Energy $it/5" }
    checkIn.effectiveSleepHoursTenths?.let { parts += formatSleepHoursTenths(it) }
    return if (parts.isEmpty()) "Checked in" else parts.joinToString(" · ")
}

/**
 * Non-blurred, spacious modal bottom sheet for optional daily Energy, Sleep, Bedtime/Wake Time,
 * and journal note logging. Works cleanly for Today as well as any Monthly Chronicle day.
 * Strictly optional and never blocks starting a study timer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyCheckInSheet(
    todayKey: StudyDayKey,
    existingCheckIn: DailyCheckIn?,
    onDismiss: () -> Unit,
    onSave: (
        energyLevel: Int?,
        sleepHoursTenths: Int?,
        bedtimeMinutes: Int?,
        wakeTimeMinutes: Int?,
        note: String?,
    ) -> Unit,
    onClear: () -> Unit,
    contextSummary: String? = null,
    defaultIncludeSleep: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val stateKey = "${todayKey.value}_${existingCheckIn?.updatedAtUtcMs ?: 0L}"

    var selectedEnergy by rememberSaveable(stateKey) {
        mutableStateOf(existingCheckIn?.energyLevel)
    }
    var bedtimeMinutes by rememberSaveable(stateKey) {
        mutableStateOf(existingCheckIn?.bedtimeMinutes)
    }
    var wakeTimeMinutes by rememberSaveable(stateKey) {
        mutableStateOf(existingCheckIn?.wakeTimeMinutes)
    }
    var includeSleep by rememberSaveable(stateKey) {
        mutableStateOf(
            if (existingCheckIn != null) {
                existingCheckIn.effectiveSleepHoursTenths != null
            } else {
                defaultIncludeSleep
            },
        )
    }
    var sleepTenths by rememberSaveable(stateKey) {
        mutableIntStateOf(
            (existingCheckIn?.effectiveSleepHoursTenths ?: DEFAULT_SLEEP_TENTHS)
                .coerceIn(DailyCheckIn.MIN_SLEEP_TENTHS, DailyCheckIn.MAX_SLEEP_TENTHS),
        )
    }
    var expandedClockField by rememberSaveable(stateKey) {
        mutableStateOf<String?>(null)
    }
    var lastExpandedClockField by rememberSaveable(stateKey) {
        mutableStateOf(CLOCK_FIELD_BEDTIME)
    }
    var note by rememberSaveable(stateKey) {
        mutableStateOf(existingCheckIn?.note.orEmpty())
    }

    val formattedDate = remember(todayKey) {
        todayKey.toLocalDate().format(CHECKIN_DATE_FORMAT)
    }

    fun openClockField(field: String) {
        lastExpandedClockField = field
        expandedClockField = field
    }

    fun syncSleepFromClockIfBothSet(bed: Int?, wake: Int?) {
        if (bed != null && wake != null) {
            sleepTenths = DailyCheckIn.computeSleepTenthsFromClockMinutes(bed, wake)
                .coerceIn(DailyCheckIn.MIN_SLEEP_TENTHS, DailyCheckIn.MAX_SLEEP_TENTHS)
            includeSleep = true
        }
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
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header + optional calm Chronicle context summary pill
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Daily Check-In",
                            style = typography.headline,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = "$formattedDate · Optional personal context",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (existingCheckIn != null) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.chip)
                                .clickable(role = Role.Button) {
                                    haptic.subtleTap()
                                    onClear()
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear",
                                style = typography.label,
                                color = palette.danger,
                            )
                        }
                    }
                }

                if (!contextSummary.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(palette.ground.copy(alpha = 0.65f), shapes.chip)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = contextSummary,
                            style = typography.caption.copy(
                                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                            ),
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 1. Energy Level (5 tactile chips 1..5)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Energy Level",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = selectedEnergy?.let { "$it / 5" } ?: "Optional",
                        style = typography.bodyCompact,
                        color = if (selectedEnergy != null) palette.accent else palette.inkTertiary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ENERGY_LEVEL_LABELS.forEach { (level, label) ->
                        val isSelected = selectedEnergy == level
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .clip(shapes.control)
                                .background(
                                    if (isSelected) palette.accentContainer else palette.ground.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) palette.accent else palette.hairline,
                                    shape = shapes.control,
                                )
                                .tactilePressScale(pressedScale = 0.94f)
                                .semantics {
                                    selected = isSelected
                                    contentDescription = "Energy $level of 5, $label"
                                }
                                .clickable(role = Role.RadioButton) {
                                    haptic.modeDetent()
                                    selectedEnergy = if (isSelected) null else level
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = "$level",
                                style = typography.sectionLabel,
                                color = if (isSelected) palette.accent else palette.inkPrimary,
                                maxLines = 1,
                            )
                            Text(
                                text = label,
                                style = typography.caption,
                                color = if (isSelected) palette.accent else palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            HairlineDivider()

            // 2. Sleep Duration + Optional Bedtime & Wake Time inline wheel pickers
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Sleep Last Night",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = if (includeSleep) {
                                "Slide ruler or set bedtime & wake"
                            } else {
                                "Skipped for this day"
                            },
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (includeSleep) {
                            Text(
                                text = formatSleepHoursTenths(sleepTenths),
                                style = typography.capsuleTimer,
                                color = palette.accent,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.chip)
                                .background(palette.interactive.copy(alpha = 0.6f))
                                .border(0.5.dp, palette.hairline, shapes.chip)
                                .clickable(role = Role.Button) {
                                    haptic.subtleTap()
                                    includeSleep = !includeSleep
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (includeSleep) "Skip" else "Log Sleep",
                                style = typography.caption,
                                color = palette.inkSecondary,
                            )
                        }
                    }
                }

                // Side-by-side Bedtime & Wake tonal pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SleepClockPill(
                        label = "Bedtime",
                        minutesOfDay = bedtimeMinutes,
                        isExpanded = expandedClockField == CLOCK_FIELD_BEDTIME,
                        onSelect = {
                            haptic.subtleTap()
                            if (bedtimeMinutes == null) {
                                bedtimeMinutes = DEFAULT_BEDTIME_MINUTES
                                syncSleepFromClockIfBothSet(DEFAULT_BEDTIME_MINUTES, wakeTimeMinutes)
                                openClockField(CLOCK_FIELD_BEDTIME)
                            } else if (expandedClockField == CLOCK_FIELD_BEDTIME) {
                                expandedClockField = null
                            } else {
                                openClockField(CLOCK_FIELD_BEDTIME)
                            }
                        },
                        onClear = {
                            haptic.subtleTap()
                            bedtimeMinutes = null
                            if (expandedClockField == CLOCK_FIELD_BEDTIME) {
                                expandedClockField = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )

                    SleepClockPill(
                        label = "Wake",
                        minutesOfDay = wakeTimeMinutes,
                        isExpanded = expandedClockField == CLOCK_FIELD_WAKE,
                        onSelect = {
                            haptic.subtleTap()
                            if (wakeTimeMinutes == null) {
                                wakeTimeMinutes = DEFAULT_WAKE_MINUTES
                                syncSleepFromClockIfBothSet(bedtimeMinutes, DEFAULT_WAKE_MINUTES)
                                openClockField(CLOCK_FIELD_WAKE)
                            } else if (expandedClockField == CLOCK_FIELD_WAKE) {
                                expandedClockField = null
                            } else {
                                openClockField(CLOCK_FIELD_WAKE)
                            }
                        },
                        onClear = {
                            haptic.subtleTap()
                            wakeTimeMinutes = null
                            if (expandedClockField == CLOCK_FIELD_WAKE) {
                                expandedClockField = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Inline expandable TactileWheelTimePicker (zero nested modal dialogs)
                AnimatedVisibility(
                    visible = expandedClockField != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val activeField = expandedClockField ?: lastExpandedClockField
                    val activeMinutes = when (activeField) {
                        CLOCK_FIELD_BEDTIME -> bedtimeMinutes ?: DEFAULT_BEDTIME_MINUTES
                        CLOCK_FIELD_WAKE -> wakeTimeMinutes ?: DEFAULT_WAKE_MINUTES
                        else -> DEFAULT_BEDTIME_MINUTES
                    }
                    val activeTitle = if (activeField == CLOCK_FIELD_WAKE) "Wake time" else "Bedtime"

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.control)
                            .background(palette.ground.copy(alpha = 0.55f), shapes.control)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = activeTitle,
                                style = typography.caption,
                                color = palette.inkSecondary,
                            )
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(shapes.chip)
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        expandedClockField = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Done",
                                    style = typography.label,
                                    color = palette.accent,
                                )
                            }
                        }

                        key(activeField) {
                            TactileWheelTimePicker(
                                hour = (activeMinutes / 60).coerceIn(0, 23),
                                minute = (activeMinutes % 60).coerceIn(0, 59),
                                onTimeChanged = { newHour, newMinute ->
                                    if (expandedClockField != activeField) return@TactileWheelTimePicker
                                    val totalMin = (newHour * 60 + newMinute).coerceIn(
                                        DailyCheckIn.MIN_CLOCK_MINUTE,
                                        DailyCheckIn.MAX_CLOCK_MINUTE,
                                    )
                                    when (activeField) {
                                        CLOCK_FIELD_BEDTIME -> {
                                            bedtimeMinutes = totalMin
                                            syncSleepFromClockIfBothSet(totalMin, wakeTimeMinutes)
                                        }

                                        CLOCK_FIELD_WAKE -> {
                                            wakeTimeMinutes = totalMin
                                            syncSleepFromClockIfBothSet(bedtimeMinutes, totalMin)
                                        }
                                    }
                                },
                                visibleRowCount = 5,
                                rowHeight = 36.dp,
                            )
                        }
                    }
                }

                if (includeSleep) {
                    TactileRulerPicker(
                        value = sleepTenths,
                        onValueChange = { sleepTenths = it },
                        minValue = MIN_SLEEP_PICKER_TENTHS,
                        maxValue = MAX_SLEEP_PICKER_TENTHS,
                        step = SLEEP_PICKER_STEP_TENTHS,
                        majorTickInterval = 2,
                        tickSpacing = 18.dp,
                        showHeaderReadout = false,
                        labelFormatter = { formatSleepHoursTenths(it) },
                        majorTickLabelFormatter = { "${it / 10}h" },
                    )
                }
            }

            HairlineDivider()

            // 3. Optional 1-line note
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 160) note = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Note (optional)", style = typography.bodyCompact) },
                placeholder = {
                    Text(
                        text = "Rested, morning coffee, exam week...",
                        style = typography.bodyCompact,
                        color = palette.inkTertiary,
                    )
                },
                shape = shapes.control,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.inkSecondary,
                    cursorColor = palette.accent,
                ),
            )

            // 4. Primary Save CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(shapes.control)
                    .background(palette.accent)
                    .tactilePressScale(pressedScale = 0.98f)
                    .clickable(role = Role.Button) {
                        haptic.modeDetent()
                        onSave(
                            selectedEnergy,
                            if (includeSleep) sleepTenths else null,
                            bedtimeMinutes,
                            wakeTimeMinutes,
                            note.trim().takeIf { it.isNotEmpty() },
                        )
                        onDismiss()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Save Check-In",
                    style = typography.label,
                    color = palette.onAccent,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SleepClockPill(
    label: String,
    minutesOfDay: Int?,
    isExpanded: Boolean,
    onSelect: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val formattedTime = remember(minutesOfDay) {
        minutesOfDay?.let(DailyCheckIn::formatClockMinutes)
    }

    val backgroundColor = when {
        isExpanded -> palette.accentContainer
        minutesOfDay != null -> palette.ground.copy(alpha = 0.72f)
        else -> palette.ground.copy(alpha = 0.50f)
    }

    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shapes.control)
            .background(backgroundColor, shapes.control)
            .border(
                width = if (isExpanded) 1.dp else 0.5.dp,
                color = if (isExpanded) palette.accent else palette.hairline,
                shape = shapes.control,
            )
            .tactilePressScale(pressedScale = 0.97f)
            .semantics {
                selected = isExpanded
                contentDescription = if (formattedTime != null) {
                    "$label $formattedTime"
                } else {
                    "Set $label"
                }
            }
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(start = 12.dp, end = if (minutesOfDay != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = typography.caption,
                color = if (isExpanded) palette.accent else palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formattedTime ?: "Set time",
                style = typography.sectionLabel.copy(
                    fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                ),
                color = if (formattedTime != null) palette.inkPrimary else palette.inkTertiary,
                maxLines = 1,
                softWrap = false,
            )
        }

        if (minutesOfDay != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(shapes.chip)
                    .semantics { contentDescription = "Clear $label" }
                    .clickable(role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = palette.inkTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
