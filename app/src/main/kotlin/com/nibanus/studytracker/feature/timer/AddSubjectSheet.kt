package com.nibanus.studytracker.feature.timer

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot

private val DAILY_GOAL_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    0 to "No goal",
    30 to "30m",
    60 to "1h",
    90 to "1h 30m",
    120 to "2h",
    180 to "3h",
    240 to "4h",
)

/**
 * Non-blurred modal bottom sheet for creating a new study subject with a curated 12-slot OKLCH
 * color swatch and optional daily study goal.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddSubjectSheet(
    initialSlotIndex: Int,
    onDismiss: () -> Unit,
    onCreateSubject: (name: String, colorSlotIndex: Int, dailyGoalMinutes: Int) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable { mutableStateOf("") }
    var selectedSlot by rememberSaveable {
        mutableIntStateOf(Math.floorMod(initialSlotIndex, SUBJECT_COLOR_SLOT_COUNT))
    }
    var dailyGoalMinutes by rememberSaveable { mutableIntStateOf(0) }

    val selectedColor = subjectColorForSlot(selectedSlot, palette.isDark)
    val canSubmit = name.trim().isNotEmpty()

    fun submit() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        haptic.subtleTap()
        onCreateSubject(trimmed, selectedSlot, dailyGoalMinutes)
        onDismiss()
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
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "New Subject",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 48) name = it },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "Subject name",
                        style = typography.bodyCompact,
                    )
                },
                placeholder = {
                    Text(
                        text = "e.g. Organic Chemistry, Linear Algebra",
                        style = typography.body,
                        color = palette.inkTertiary,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = selectedColor.accent,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = selectedColor.onContainer,
                    unfocusedLabelColor = palette.inkSecondary,
                    cursorColor = selectedColor.accent,
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Color",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = selectedColor.name,
                        style = typography.bodyCompact,
                        color = selectedColor.onContainer,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (rowIndex in 0 until 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            for (colIndex in 0 until 6) {
                                val slotIdx = rowIndex * 6 + colIndex
                                val slot = subjectColorForSlot(slotIdx, palette.isDark)
                                val isSelected = slotIdx == selectedSlot
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .tactilePressScale(pressedScale = 0.92f)
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = "${slot.name} color"
                                        }
                                        .clickable(role = Role.RadioButton) {
                                            if (selectedSlot != slotIdx) {
                                                selectedSlot = slotIdx
                                                haptic.modeDetent()
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isSelected) 36.dp else 30.dp)
                                            .clip(CircleShape)
                                            .background(slot.accent)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        width = 2.dp,
                                                        color = palette.inkPrimary,
                                                        shape = CircleShape,
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = if (palette.isDark) palette.pureOledBlack else palette.raised,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Daily Goal (optional)",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DAILY_GOAL_PRESETS_MIN.forEach { (minutes, label) ->
                        val isSelected = dailyGoalMinutes == minutes
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) selectedColor.container else palette.interactive.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) selectedColor.accent else palette.hairline,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .tactilePressScale(pressedScale = 0.96f)
                                .clickable(role = Role.RadioButton) {
                                    if (dailyGoalMinutes != minutes) {
                                        dailyGoalMinutes = minutes
                                        haptic.modeDetent()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = typography.label,
                                color = if (isSelected) selectedColor.onContainer else palette.inkSecondary,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = ::submit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .tactilePressScale(enabled = canSubmit),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    disabledContainerColor = palette.interactive,
                    disabledContentColor = palette.inkTertiary,
                ),
            ) {
                Text(
                    text = "Create Subject",
                    style = typography.label,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
