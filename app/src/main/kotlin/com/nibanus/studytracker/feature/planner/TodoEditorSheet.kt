package com.nibanus.studytracker.feature.planner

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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Todo

private val ISO_WEEKDAY_CHIPS: List<Triple<Int, String, String>> = listOf(
    Triple(1, "M", "Monday"),
    Triple(2, "T", "Tuesday"),
    Triple(3, "W", "Wednesday"),
    Triple(4, "T", "Thursday"),
    Triple(5, "F", "Friday"),
    Triple(6, "S", "Saturday"),
    Triple(7, "S", "Sunday"),
)

private val RECURRENCE_PRESETS: List<Pair<Int, String>> = listOf(
    RecurrenceMask.NONE to "One-off",
    RecurrenceMask.WEEKDAYS to "Weekdays",
    RecurrenceMask.EVERY_DAY to "Every day",
)

/**
 * Non-blurred modal bottom sheet for creating, editing, or deleting a subject-linked [Todo]
 * with optional sub-topic picker, weekday recurrence chips (`RecurrenceMask`), and notes.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TodoEditorSheet(
    todo: Todo?,
    activeSubjects: List<Subject>,
    subTopicsBySubject: Map<String, List<SubTopic>>,
    onDismiss: () -> Unit,
    onSaveTodo: (
        todoId: String?,
        title: String,
        subjectId: String?,
        subTopicId: String?,
        recurrenceMask: Int,
        notes: String?,
    ) -> Unit,
    onDeleteTodo: (todoId: String) -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isEditMode = todo != null
    var title by rememberSaveable(todo?.id) { mutableStateOf(todo?.title.orEmpty()) }
    var selectedSubjectId by rememberSaveable(todo?.id) {
        mutableStateOf(
            todo?.subjectId ?: activeSubjects.firstOrNull()?.id,
        )
    }
    var selectedSubTopicId by rememberSaveable(todo?.id) {
        mutableStateOf(todo?.subTopicId)
    }
    var recurrenceMask by rememberSaveable(todo?.id) {
        mutableIntStateOf(todo?.recurrenceMask ?: RecurrenceMask.NONE)
    }
    var notes by rememberSaveable(todo?.id) { mutableStateOf(todo?.notes.orEmpty()) }

    val selectedSubject = activeSubjects.firstOrNull { it.id == selectedSubjectId }
    val selectedSlot = selectedSubject?.let { subjectColorForSlot(it.colorSlotIndex, palette.isDark) }
    val accentColor = selectedSlot?.accent ?: palette.accent
    val subTopicsForSelected = selectedSubjectId?.let { subTopicsBySubject[it] }.orEmpty()

    val canSubmit = title.trim().isNotEmpty()

    fun submit() {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return
        haptic.subtleTap()
        val validSubTopicId = selectedSubTopicId?.takeIf { id ->
            subTopicsForSelected.any { it.id == id }
        }
        onSaveTodo(
            todo?.id,
            cleaned,
            selectedSubjectId,
            validSubTopicId,
            RecurrenceMask.normalize(recurrenceMask),
            notes.trim().takeIf { it.isNotEmpty() },
        )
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
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isEditMode) "Edit Task" else "New Task",
                    style = typography.headline,
                    color = palette.inkPrimary,
                )

                if (todo != null) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .tactilePressScale(pressedScale = 0.92f)
                            .semantics { contentDescription = "Delete task" }
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onDeleteTodo(todo.id)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 120) title = it },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "Task",
                        style = typography.bodyCompact,
                    )
                },
                placeholder = {
                    Text(
                        text = "e.g. Finish Problem Set 4",
                        style = typography.body,
                        color = palette.inkTertiary,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentColor,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = selectedSlot?.onContainer ?: palette.accent,
                    unfocusedLabelColor = palette.inkSecondary,
                    cursorColor = accentColor,
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )

            // Subject Picker
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Subject",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubjectPickerChip(
                        label = "No subject",
                        dotColor = null,
                        isSelected = selectedSubjectId == null,
                        selectedContainer = palette.accentContainer,
                        selectedBorder = palette.accent,
                        selectedText = palette.accent,
                        onClick = {
                            if (selectedSubjectId != null) {
                                selectedSubjectId = null
                                selectedSubTopicId = null
                                haptic.modeDetent()
                            }
                        },
                    )

                    activeSubjects.forEach { subject ->
                        val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                        val isSelected = selectedSubjectId == subject.id
                        SubjectPickerChip(
                            label = subject.name,
                            dotColor = slot.accent,
                            isSelected = isSelected,
                            selectedContainer = slot.container,
                            selectedBorder = slot.accent,
                            selectedText = slot.onContainer,
                            onClick = {
                                if (selectedSubjectId != subject.id) {
                                    selectedSubjectId = subject.id
                                    selectedSubTopicId = null
                                    haptic.modeDetent()
                                }
                            },
                        )
                    }
                }
            }

            // Optional Sub-Topic Picker (shown when chosen subject has sub-topics)
            if (subTopicsForSelected.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sub-Topic (optional)",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SubjectPickerChip(
                            label = "General",
                            dotColor = null,
                            isSelected = selectedSubTopicId == null,
                            selectedContainer = selectedSlot?.container ?: palette.accentContainer,
                            selectedBorder = accentColor,
                            selectedText = selectedSlot?.onContainer ?: palette.accent,
                            onClick = {
                                if (selectedSubTopicId != null) {
                                    selectedSubTopicId = null
                                    haptic.modeDetent()
                                }
                            },
                        )
                        subTopicsForSelected.forEach { subTopic ->
                            val isSelected = selectedSubTopicId == subTopic.id
                            SubjectPickerChip(
                                label = subTopic.name,
                                dotColor = null,
                                isSelected = isSelected,
                                selectedContainer = selectedSlot?.container ?: palette.accentContainer,
                                selectedBorder = accentColor,
                                selectedText = selectedSlot?.onContainer ?: palette.accent,
                                onClick = {
                                    selectedSubTopicId = if (isSelected) null else subTopic.id
                                    haptic.modeDetent()
                                },
                            )
                        }
                    }
                }
            }

            HairlineDivider()

            // Weekday Recurrence Selector (Mon–Sun via RecurrenceMask)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Repeat",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (recurrenceMask == RecurrenceMask.NONE) {
                            "One-off (Today)"
                        } else {
                            RecurrenceMask.labelSummary(recurrenceMask)
                        },
                        style = typography.bodyCompact,
                        color = if (recurrenceMask != RecurrenceMask.NONE) palette.accent else palette.inkSecondary,
                    )
                }

                // Quick presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RECURRENCE_PRESETS.forEach { (presetMask, label) ->
                        val isSelected = RecurrenceMask.normalize(recurrenceMask) == presetMask
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) palette.accent else palette.hairline,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .tactilePressScale(pressedScale = 0.96f)
                                .semantics { selected = isSelected }
                                .clickable(role = Role.RadioButton) {
                                    if (recurrenceMask != presetMask) {
                                        recurrenceMask = presetMask
                                        haptic.modeDetent()
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = typography.label,
                                color = if (isSelected) palette.accent else palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 7 ISO weekday chips (Mon..Sun)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ISO_WEEKDAY_CHIPS.forEach { (isoDay, shortLetter, fullName) ->
                        val isEnabled = RecurrenceMask.isScheduledForIsoWeekday(recurrenceMask, isoDay)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (isEnabled) accentColor else palette.interactive.copy(alpha = 0.55f))
                                .border(
                                    width = if (isEnabled) 0.dp else 0.5.dp,
                                    color = if (isEnabled) accentColor else palette.hairline,
                                    shape = CircleShape,
                                )
                                .tactilePressScale(pressedScale = 0.92f)
                                .semantics {
                                    selected = isEnabled
                                    contentDescription = fullName
                                }
                                .clickable(role = Role.Checkbox) {
                                    recurrenceMask = RecurrenceMask.toggleWeekday(recurrenceMask, isoDay)
                                    haptic.subtleTap()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = shortLetter,
                                style = typography.label,
                                color = if (isEnabled) {
                                    if (palette.isDark) palette.pureOledBlack else palette.raised
                                } else {
                                    palette.inkSecondary
                                },
                            )
                        }
                    }
                }
            }

            // Optional Notes
            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 240) notes = it },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "Notes (optional)",
                        style = typography.bodyCompact,
                    )
                },
                placeholder = {
                    Text(
                        text = "Pages, problem numbers, or reminders",
                        style = typography.body,
                        color = palette.inkTertiary,
                    )
                },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentColor,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = selectedSlot?.onContainer ?: palette.accent,
                    unfocusedLabelColor = palette.inkSecondary,
                    cursorColor = accentColor,
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                ),
            )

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
                    text = if (isEditMode) "Save Task" else "Add Task",
                    style = typography.label,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SubjectPickerChip(
    label: String,
    dotColor: androidx.compose.ui.graphics.Color?,
    isSelected: Boolean,
    selectedContainer: androidx.compose.ui.graphics.Color,
    selectedBorder: androidx.compose.ui.graphics.Color,
    selectedText: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) selectedContainer else palette.interactive.copy(alpha = 0.55f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) selectedBorder else palette.hairline,
                shape = RoundedCornerShape(14.dp),
            )
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = label,
            style = typography.label,
            color = if (isSelected) selectedText else palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
