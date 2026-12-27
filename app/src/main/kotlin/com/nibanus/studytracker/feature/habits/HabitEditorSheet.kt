package com.nibanus.studytracker.feature.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitIcon

private const val MAX_STEPPER_DAILY_TARGET: Int = 12

/**
 * Maps each [HabitIcon] to a crisp rounded Material vector icon.
 */
internal fun HabitIcon.toImageVector(): ImageVector = when (this) {
    HabitIcon.CHECK -> Icons.Rounded.TaskAlt
    HabitIcon.BOOK -> Icons.Rounded.MenuBook
    HabitIcon.WATER -> Icons.Rounded.WaterDrop
    HabitIcon.FITNESS -> Icons.Rounded.FitnessCenter
    HabitIcon.MEDITATE -> Icons.Rounded.SelfImprovement
    HabitIcon.SLEEP -> Icons.Rounded.Bedtime
    HabitIcon.CODE -> Icons.Rounded.Code
    HabitIcon.LANGUAGE -> Icons.Rounded.Translate
    HabitIcon.WALK -> Icons.Rounded.DirectionsWalk
    HabitIcon.JOURNAL -> Icons.Rounded.EditNote
}

/**
 * Spacious non-blurred [ModalBottomSheet] for creating or editing a recurring [Habit].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitEditorSheet(
    existingHabit: Habit?,
    initialColorSlotIndex: Int,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        title: String,
        icon: HabitIcon,
        colorSlotIndex: Int,
        targetDaysPerWeek: Int,
        dailyTargetCount: Int,
    ) -> Unit,
    onSetArchived: (habitId: String, archived: Boolean) -> Unit,
    onDelete: (habitId: String) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isEditMode = existingHabit != null
    var title by rememberSaveable(existingHabit?.id) {
        mutableStateOf(existingHabit?.title.orEmpty())
    }
    var selectedIconName by rememberSaveable(existingHabit?.id) {
        mutableStateOf((existingHabit?.icon ?: HabitIcon.CHECK).name)
    }
    val selectedIcon = HabitIcon.fromKey(selectedIconName)
    var selectedColorSlot by rememberSaveable(existingHabit?.id) {
        mutableIntStateOf(
            Math.floorMod(
                existingHabit?.colorSlotIndex ?: initialColorSlotIndex,
                SUBJECT_COLOR_SLOT_COUNT,
            ),
        )
    }
    var targetDaysPerWeek by rememberSaveable(existingHabit?.id) {
        mutableIntStateOf(
            (existingHabit?.targetDaysPerWeek ?: Habit.MAX_TARGET_DAYS_PER_WEEK)
                .coerceIn(Habit.MIN_TARGET_DAYS_PER_WEEK, Habit.MAX_TARGET_DAYS_PER_WEEK),
        )
    }
    val maxStepperCount = maxOf(MAX_STEPPER_DAILY_TARGET, existingHabit?.dailyTargetCount ?: 1)
    var dailyTargetCount by rememberSaveable(existingHabit?.id) {
        mutableIntStateOf(
            (existingHabit?.dailyTargetCount ?: Habit.MIN_DAILY_TARGET_COUNT)
                .coerceIn(Habit.MIN_DAILY_TARGET_COUNT, maxStepperCount),
        )
    }
    var showDeleteConfirm by rememberSaveable(existingHabit?.id) { mutableStateOf(false) }

    val selectedColor = StudyTrackerThemeTokens.subjectColorFor(selectedColorSlot)
    val canSubmit = title.trim().isNotEmpty()
    val containerSurface = if (palette.isDark) palette.raised else palette.ground

    fun submit() {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        haptic.subtleTap()
        onSave(
            existingHabit?.id,
            trimmed,
            selectedIcon,
            selectedColorSlot,
            targetDaysPerWeek,
            dailyTargetCount,
        )
        onDismiss()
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
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = if (isEditMode) "Edit Habit" else "New Habit",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 48) title = it },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "Habit name",
                        style = typography.bodyCompact,
                    )
                },
                placeholder = {
                    Text(
                        text = "e.g. Read 20 min, Drink 8 glasses",
                        style = typography.body,
                        color = palette.inkTertiary,
                    )
                },
                singleLine = true,
                shape = shapes.control,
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
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )

            // 10-Icon Picker Grid (2 rows × 5 columns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Icon",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = selectedIcon.label,
                        style = typography.bodyCompact,
                        color = selectedColor.onContainer,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(containerSurface, shapes.card)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val allIcons = HabitIcon.entries
                    for (rowIndex in 0 until 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            for (colIndex in 0 until 5) {
                                val icon = allIcons.getOrNull(rowIndex * 5 + colIndex) ?: continue
                                val isSelected = icon == selectedIcon
                                val interactionSource = remember { MutableInteractionSource() }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .tactilePressScale(
                                            pressedScale = 0.92f,
                                            interactionSource = interactionSource,
                                        )
                                        .clip(shapes.control)
                                        .background(
                                            color = if (isSelected) selectedColor.container else Color.Transparent,
                                            shape = shapes.control,
                                        )
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = "${icon.label} icon"
                                        }
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = null,
                                            role = Role.RadioButton,
                                        ) {
                                            haptic.subtleTap()
                                            selectedIconName = icon.name
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon.toImageVector(),
                                        contentDescription = null,
                                        tint = if (isSelected) selectedColor.accent else palette.inkSecondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 12-Slot OKLCH Color Swatches (2 rows × 6 columns)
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(containerSurface, shapes.card)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (rowIndex in 0 until 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            for (colIndex in 0 until 6) {
                                val slotIdx = rowIndex * 6 + colIndex
                                val slot = StudyTrackerThemeTokens.subjectColorFor(slotIdx)
                                val isSelected = slotIdx == selectedColorSlot
                                val interactionSource = remember { MutableInteractionSource() }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .tactilePressScale(
                                            pressedScale = 0.92f,
                                            interactionSource = interactionSource,
                                        )
                                        .clip(CircleShape)
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = "${slot.name} color"
                                        }
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = null,
                                            role = Role.RadioButton,
                                        ) {
                                            haptic.subtleTap()
                                            selectedColorSlot = slotIdx
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isSelected) 34.dp else 28.dp)
                                            .clip(CircleShape)
                                            .background(slot.accent, CircleShape)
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
                                                tint = if (palette.isDark) palette.ground else Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Weekly Target Selector (1..7 days/week)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Weekly target",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (targetDaysPerWeek == 7) {
                            "Every day"
                        } else {
                            "Flexible $targetDaysPerWeek times/week"
                        },
                        style = typography.bodyCompact,
                        color = selectedColor.onContainer,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(containerSurface, shapes.card)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (days in Habit.MIN_TARGET_DAYS_PER_WEEK..Habit.MAX_TARGET_DAYS_PER_WEEK) {
                        val isSelected = days == targetDaysPerWeek
                        val interactionSource = remember { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .tactilePressScale(
                                    pressedScale = 0.94f,
                                    interactionSource = interactionSource,
                                )
                                .clip(shapes.control)
                                .background(
                                    color = if (isSelected) selectedColor.accent else Color.Transparent,
                                    shape = shapes.control,
                                )
                                .semantics {
                                    selected = isSelected
                                    contentDescription = "$days days per week"
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.RadioButton,
                                ) {
                                    haptic.modeDetent()
                                    targetDaysPerWeek = days
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = days.toString(),
                                style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
                                color = if (isSelected) {
                                    if (palette.isDark) palette.ground else Color.White
                                } else {
                                    palette.inkSecondary
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Daily Target Count Stepper (1 = simple check-off, 2..12 = multi-count)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Daily check-offs",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (dailyTargetCount == 1) {
                            "Simple check-off"
                        } else {
                            "$dailyTargetCount times per day"
                        },
                        style = typography.bodyCompact,
                        color = selectedColor.onContainer,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(containerSurface, shapes.card)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepperCircleButton(
                        icon = Icons.Rounded.Remove,
                        contentDesc = "Decrease daily target",
                        enabled = dailyTargetCount > Habit.MIN_DAILY_TARGET_COUNT,
                        onClick = {
                            haptic.subtleTap()
                            dailyTargetCount = (dailyTargetCount - 1).coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
                        },
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = dailyTargetCount.toString(),
                            style = typography.metric,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = if (dailyTargetCount == 1) "1 tap to complete" else "taps per day",
                            style = typography.caption,
                            color = palette.inkSecondary,
                        )
                    }

                    StepperCircleButton(
                        icon = Icons.Rounded.Add,
                        contentDesc = "Increase daily target",
                        enabled = dailyTargetCount < maxStepperCount,
                        onClick = {
                            haptic.subtleTap()
                            dailyTargetCount = (dailyTargetCount + 1).coerceAtMost(maxStepperCount)
                        },
                    )
                }
            }

            // Primary Save Button
            Button(
                onClick = { submit() },
                enabled = canSubmit,
                shape = shapes.control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = selectedColor.accent,
                    contentColor = if (palette.isDark) palette.ground else Color.White,
                    disabledContainerColor = palette.interactive,
                    disabledContentColor = palette.inkTertiary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Text(
                    text = if (isEditMode) "Save Changes" else "Create Habit",
                    style = typography.label,
                )
            }

            // Archive / Restore & Delete Actions in Edit Mode
            if (existingHabit != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val archiveInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tactilePressScale(interactionSource = archiveInteraction)
                            .clip(shapes.control)
                            .background(containerSurface, shapes.control)
                            .clickable(
                                interactionSource = archiveInteraction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptic.subtleTap()
                                onSetArchived(existingHabit.id, !existingHabit.isArchived)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (existingHabit.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (existingHabit.isArchived) "Restore" else "Archive",
                            style = typography.label,
                            color = palette.inkPrimary,
                            maxLines = 1,
                        )
                    }

                    val deleteInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tactilePressScale(interactionSource = deleteInteraction)
                            .clip(shapes.control)
                            .background(palette.danger.copy(alpha = if (palette.isDark) 0.16f else 0.10f), shapes.control)
                            .clickable(
                                interactionSource = deleteInteraction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptic.subtleTap()
                                showDeleteConfirm = true
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Delete",
                            style = typography.label,
                            color = palette.danger,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showDeleteConfirm && existingHabit != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = if (palette.isDark) palette.elevated else palette.raised,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            shape = shapes.card,
            title = {
                Text(
                    text = "Delete habit?",
                    style = typography.title,
                )
            },
            text = {
                Text(
                    text = "Remove \"${existingHabit.title}\" from your habits? You can archive it instead if you want to keep its history.",
                    style = typography.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.subtleTap()
                        showDeleteConfirm = false
                        onDelete(existingHabit.id)
                        onDismiss()
                    },
                ) {
                    Text(
                        text = "Delete",
                        style = typography.label,
                        color = palette.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(
                        text = "Cancel",
                        style = typography.label,
                        color = palette.inkSecondary,
                    )
                }
            },
        )
    }
}

/**
 * Calm non-blurred sheet listing archived habits with 1-tap Restore or Edit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchivedHabitsSheet(
    archivedHabits: List<Habit>,
    onDismiss: () -> Unit,
    onRestoreHabit: (habitId: String) -> Unit,
    onEditHabit: (Habit) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rowSurface = if (palette.isDark) palette.raised else palette.ground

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
                .padding(horizontal = 22.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Archived Habits",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            if (archivedHabits.isEmpty()) {
                Text(
                    text = "No archived habits.",
                    style = typography.body,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                archivedHabits.forEach { habit ->
                    val slot = StudyTrackerThemeTokens.subjectColorFor(habit.colorSlotIndex)
                    val rowInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(rowSurface, shapes.card)
                            .clickable(
                                interactionSource = rowInteraction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptic.subtleTap()
                                onDismiss()
                                onEditHabit(habit)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(shapes.chip)
                                .background(slot.container, shapes.chip),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = habit.icon.toImageVector(),
                                contentDescription = null,
                                tint = slot.accent,
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = habit.title,
                                style = typography.sectionLabel,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${habit.targetDaysPerWeek} days/week" +
                                    if (habit.isMultiCount) " · ${habit.dailyTargetCount}/day" else "",
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                                maxLines = 1,
                            )
                        }

                        val restoreInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 38.dp)
                                .tactilePressScale(interactionSource = restoreInteraction)
                                .clip(shapes.pill)
                                .background(palette.accentContainer, shapes.pill)
                                .clickable(
                                    interactionSource = restoreInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptic.subtleTap()
                                    onRestoreHabit(habit.id)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Restore",
                                style = typography.label,
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StepperCircleButton(
    icon: ImageVector,
    contentDesc: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(enabled = enabled, interactionSource = interactionSource)
            .clip(shapes.control)
            .background(
                color = if (enabled) palette.elevated else Color.Transparent,
                shape = shapes.control,
            )
            .semantics { contentDescription = contentDesc }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) palette.inkPrimary else palette.inkTertiary.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }
}
