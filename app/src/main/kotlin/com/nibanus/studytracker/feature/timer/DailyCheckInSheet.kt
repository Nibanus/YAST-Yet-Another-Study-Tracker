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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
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
private const val MIN_SLEEP_PICKER_TENTHS: Int = 40 // 4.0h
private const val MAX_SLEEP_PICKER_TENTHS: Int = 110 // 11.0h
private const val SLEEP_PICKER_STEP_TENTHS: Int = 5 // 0.5h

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
    checkIn.sleepHoursTenths?.let { parts += formatSleepHoursTenths(it) }
    return if (parts.isEmpty()) "Checked in" else parts.joinToString(" · ")
}

/**
 * Non-blurred, spacious modal bottom sheet for optional daily Energy & Sleep context logging.
 * Strictly optional and never blocks starting a study timer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyCheckInSheet(
    todayKey: StudyDayKey,
    existingCheckIn: DailyCheckIn?,
    onDismiss: () -> Unit,
    onSave: (energyLevel: Int?, sleepHoursTenths: Int?, note: String?) -> Unit,
    onClear: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedEnergy by rememberSaveable(existingCheckIn?.studyDayKey?.value) {
        mutableStateOf(existingCheckIn?.energyLevel)
    }
    var includeSleep by rememberSaveable(existingCheckIn?.studyDayKey?.value) {
        mutableStateOf(existingCheckIn == null || existingCheckIn.sleepHoursTenths != null)
    }
    var sleepTenths by rememberSaveable(existingCheckIn?.studyDayKey?.value) {
        mutableIntStateOf(
            (existingCheckIn?.sleepHoursTenths ?: DEFAULT_SLEEP_TENTHS)
                .coerceIn(MIN_SLEEP_PICKER_TENTHS, MAX_SLEEP_PICKER_TENTHS),
        )
    }
    var note by rememberSaveable(existingCheckIn?.studyDayKey?.value) {
        mutableStateOf(existingCheckIn?.note.orEmpty())
    }

    val formattedDate = remember(todayKey) {
        todayKey.toLocalDate().format(CHECKIN_DATE_FORMAT)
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
            // Header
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

            // 2. Sleep Duration (TactileRulerPicker 4.0h..11.0h in 0.5h steps)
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
                            text = "Sleep Last Night",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = if (includeSleep) {
                                "Slide ruler in 0.5h increments"
                            } else {
                                "Skipped for today"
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
