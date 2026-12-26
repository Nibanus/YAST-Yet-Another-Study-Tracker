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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Unarchive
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject

private val DAILY_GOAL_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    0 to "No goal",
    30 to "30m",
    60 to "1h",
    90 to "1h 30m",
    120 to "2h",
    180 to "3h",
    240 to "4h",
)

private val WEEKLY_GOAL_PRESETS_MIN: List<Pair<Int, String>> = listOf(
    0 to "No goal",
    180 to "3h",
    300 to "5h",
    420 to "7h",
    600 to "10h",
    840 to "14h",
    1200 to "20h",
)

/**
 * Full non-blurred modal bottom sheet for creating or editing a [Subject] with G2 continuous
 * squircle surfaces (`shapes.sheet`, `shapes.card`, `shapes.control`, `shapes.chip`) and live
 * active theme subject palette slots.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubjectEditorSheet(
    subject: Subject?,
    initialSlotIndex: Int,
    subTopics: List<SubTopic> = emptyList(),
    onDismiss: () -> Unit,
    onCreateSubject: (
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
        initialSubTopicNames: List<String>,
    ) -> Unit,
    onUpdateSubject: (
        subjectId: String,
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ) -> Unit = { _, _, _, _, _ -> },
    onArchiveSubject: (subjectId: String, archived: Boolean) -> Unit = { _, _ -> },
    onAddSubTopic: (subjectId: String, name: String) -> Unit = { _, _ -> },
    onRenameSubTopic: (subTopic: SubTopic, newName: String) -> Unit = { _, _ -> },
    onArchiveSubTopic: (subTopicId: String) -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isEditMode = subject != null
    var name by rememberSaveable(subject?.id) { mutableStateOf(subject?.name.orEmpty()) }
    var selectedSlot by rememberSaveable(subject?.id) {
        mutableIntStateOf(
            Math.floorMod(subject?.colorSlotIndex ?: initialSlotIndex, SUBJECT_COLOR_SLOT_COUNT),
        )
    }
    var dailyGoalMinutes by rememberSaveable(subject?.id) {
        mutableIntStateOf(((subject?.dailyGoalSec ?: 0) / 60).coerceAtLeast(0))
    }
    var weeklyGoalMinutes by rememberSaveable(subject?.id) {
        mutableIntStateOf(((subject?.weeklyGoalSec ?: 0) / 60).coerceAtLeast(0))
    }

    var newSubTopicDraft by rememberSaveable(subject?.id) { mutableStateOf("") }
    val pendingNewSubTopics = remember(subject?.id) { mutableStateListOf<String>() }
    var editingSubTopicId by remember { mutableStateOf<String?>(null) }
    var editingSubTopicName by remember { mutableStateOf("") }
    var showChapterScheduleSheet by rememberSaveable(subject?.id) { mutableStateOf(false) }
    val todayKey = rememberCurrentLogicalStudyDayKey()

    val selectedColor = StudyTrackerThemeTokens.subjectColorFor(selectedSlot)
    val canSubmit = name.trim().isNotEmpty()

    fun addSubTopicFromDraft() {
        val cleaned = newSubTopicDraft.trim()
        if (cleaned.isEmpty()) return
        haptic.subtleTap()
        if (subject != null) {
            onAddSubTopic(subject.id, cleaned)
        } else if (pendingNewSubTopics.none { it.equals(cleaned, ignoreCase = true) }) {
            pendingNewSubTopics += cleaned
        }
        newSubTopicDraft = ""
    }

    fun submit() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        haptic.subtleTap()
        if (subject != null) {
            onUpdateSubject(
                subject.id,
                trimmed,
                selectedSlot,
                dailyGoalMinutes,
                weeklyGoalMinutes,
            )
        } else {
            val extra = newSubTopicDraft.trim()
            val allInitialSubTopics = buildList {
                addAll(pendingNewSubTopics)
                if (extra.isNotEmpty() && none { it.equals(extra, ignoreCase = true) }) {
                    add(extra)
                }
            }
            onCreateSubject(
                trimmed,
                selectedSlot,
                dailyGoalMinutes,
                weeklyGoalMinutes,
                allInitialSubTopics,
            )
        }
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
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = if (isEditMode) "Edit Subject" else "New Subject",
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
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )

            // 12-slot OKLCH Color Swatches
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
                        .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                        .border(0.5.dp, palette.hairline, shapes.card)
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

            // Daily Goal Minutes
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Daily Goal",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (dailyGoalMinutes <= 0) {
                            "Off"
                        } else {
                            DurationFormatter.formatCompact(dailyGoalMinutes * 60_000L)
                        },
                        style = typography.bodyCompact,
                        color = if (dailyGoalMinutes > 0) selectedColor.onContainer else palette.inkSecondary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DAILY_GOAL_PRESETS_MIN.forEach { (minutes, label) ->
                        val isSelected = dailyGoalMinutes == minutes
                        GoalChoiceChip(
                            label = label,
                            isSelected = isSelected,
                            selectedContainer = selectedColor.container,
                            selectedBorder = selectedColor.accent,
                            selectedText = selectedColor.onContainer,
                            onClick = {
                                if (dailyGoalMinutes != minutes) {
                                    dailyGoalMinutes = minutes
                                    haptic.modeDetent()
                                }
                            },
                        )
                    }
                }
            }

            // Weekly Goal Hours & Minutes
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Weekly Goal",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SmallStepperButton(
                            enabled = weeklyGoalMinutes > 0,
                            contentDescription = "Decrease weekly goal by 30 minutes",
                            onClick = {
                                haptic.modeDetent()
                                weeklyGoalMinutes = (weeklyGoalMinutes - 30).coerceAtLeast(0)
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = null,
                                tint = if (weeklyGoalMinutes > 0) palette.inkPrimary else palette.inkTertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = if (weeklyGoalMinutes <= 0) {
                                "Off"
                            } else {
                                DurationFormatter.formatCompact(weeklyGoalMinutes * 60_000L)
                            },
                            style = typography.capsuleTimer,
                            color = if (weeklyGoalMinutes > 0) selectedColor.onContainer else palette.inkSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                        SmallStepperButton(
                            enabled = weeklyGoalMinutes < 6_000,
                            contentDescription = "Increase weekly goal by 30 minutes",
                            onClick = {
                                haptic.modeDetent()
                                weeklyGoalMinutes = (weeklyGoalMinutes + 30).coerceAtMost(6_000)
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WEEKLY_GOAL_PRESETS_MIN.forEach { (minutes, label) ->
                        val isSelected = weeklyGoalMinutes == minutes
                        GoalChoiceChip(
                            label = label,
                            isSelected = isSelected,
                            selectedContainer = selectedColor.container,
                            selectedBorder = selectedColor.accent,
                            selectedText = selectedColor.onContainer,
                            onClick = {
                                if (weeklyGoalMinutes != minutes) {
                                    weeklyGoalMinutes = minutes
                                    haptic.modeDetent()
                                }
                            },
                        )
                    }
                }
            }

            HairlineDivider()

            // Inline 1-level Sub-Topics Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Sub-Topics (optional)",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = "Break this subject into chapters or modules. Tap a subject row anytime to launch a scoped session.",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = newSubTopicDraft,
                        onValueChange = { if (it.length <= 48) newSubTopicDraft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                text = "e.g. Linear Algebra, Chapter 4",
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
                            cursorColor = selectedColor.accent,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { addSubTopicFromDraft() }),
                    )

                    val canAddSubTopic = newSubTopicDraft.trim().isNotEmpty()
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (canAddSubTopic) selectedColor.accent else palette.interactive)
                            .tactilePressScale(pressedScale = 0.92f, enabled = canAddSubTopic)
                            .semantics { contentDescription = "Add sub-topic" }
                            .clickable(enabled = canAddSubTopic, role = Role.Button) {
                                addSubTopicFromDraft()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = if (canAddSubTopic) {
                                if (palette.isDark) palette.pureOledBlack else palette.raised
                            } else {
                                palette.inkTertiary
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (subject != null) {
                    if (subTopics.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shapes.card)
                                .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                                .border(0.5.dp, palette.hairline, shapes.card)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            subTopics.forEachIndexed { idx, subTopic ->
                                val isEditingThis = editingSubTopicId == subTopic.id
                                if (isEditingThis) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = editingSubTopicName,
                                            onValueChange = { if (it.length <= 48) editingSubTopicName = it },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true,
                                            shape = shapes.control,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = selectedColor.accent,
                                                unfocusedBorderColor = palette.hairline,
                                                focusedTextColor = palette.inkPrimary,
                                                unfocusedTextColor = palette.inkPrimary,
                                            ),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(
                                                onDone = {
                                                    val trimmed = editingSubTopicName.trim()
                                                    if (trimmed.isNotEmpty()) {
                                                        haptic.subtleTap()
                                                        onRenameSubTopic(subTopic, trimmed)
                                                    }
                                                    editingSubTopicId = null
                                                },
                                            ),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button) {
                                                    val trimmed = editingSubTopicName.trim()
                                                    if (trimmed.isNotEmpty()) {
                                                        haptic.subtleTap()
                                                        onRenameSubTopic(subTopic, trimmed)
                                                    }
                                                    editingSubTopicId = null
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Save sub-topic name",
                                                tint = selectedColor.accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button) {
                                                    editingSubTopicId = null
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Cancel sub-topic rename",
                                                tint = palette.inkSecondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(selectedColor.accent.copy(alpha = 0.7f)),
                                        )
                                        Text(
                                            text = subTopic.name,
                                            style = typography.body,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button) {
                                                    haptic.subtleTap()
                                                    editingSubTopicId = subTopic.id
                                                    editingSubTopicName = subTopic.name
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Rename ${subTopic.name}",
                                                tint = palette.inkSecondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button) {
                                                    haptic.subtleTap()
                                                    onArchiveSubTopic(subTopic.id)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Archive,
                                                contentDescription = "Archive ${subTopic.name}",
                                                tint = palette.inkSecondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                if (idx < subTopics.lastIndex) {
                                    HairlineDivider(startIndent = 14.dp)
                                }
                            }
                        }
                    }
                } else if (pendingNewSubTopics.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pendingNewSubTopics.forEach { pendingName ->
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(shapes.chip)
                                    .background(selectedColor.container)
                                    .border(0.5.dp, selectedColor.accent.copy(alpha = 0.5f), shapes.chip)
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        pendingNewSubTopics.remove(pendingName)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = pendingName,
                                    style = typography.bodyCompact,
                                    color = selectedColor.onContainer,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove $pendingName",
                                    tint = selectedColor.onContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Deterministic Chapter / Unit Schedule Planner entry (for any saved subject)
            if (subject != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(shapes.control)
                        .background(selectedColor.container.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
                        .border(0.5.dp, selectedColor.accent.copy(alpha = 0.45f), shapes.control)
                        .tactilePressScale(pressedScale = 0.985f)
                        .semantics { contentDescription = "Plan Chapters or Units for ${subject.name}" }
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            showChapterScheduleSheet = true
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = selectedColor.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Plan Chapters / Units",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = "Spread numbered or custom chapters evenly across your study days.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Primary Submit CTA
            Button(
                onClick = ::submit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .tactilePressScale(enabled = canSubmit),
                shape = shapes.control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    disabledContainerColor = palette.interactive,
                    disabledContentColor = palette.inkTertiary,
                ),
            ) {
                Text(
                    text = if (isEditMode) "Save Subject" else "Create Subject",
                    style = typography.label,
                )
            }

            // Non-destructive Archive / Restore control when editing an existing subject
            if (subject != null) {
                HairlineDivider()
                val willArchive = !subject.isArchived
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(shapes.control)
                        .background(palette.interactive.copy(alpha = 0.45f))
                        .border(0.5.dp, palette.hairline, shapes.control)
                        .tactilePressScale(pressedScale = 0.985f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            onArchiveSubject(subject.id, willArchive)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (willArchive) Icons.Rounded.Archive else Icons.Rounded.Unarchive,
                        contentDescription = null,
                        tint = if (willArchive) palette.inkSecondary else palette.positive,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (willArchive) "Archive Subject" else "Restore Subject",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = if (willArchive) {
                                "Hides from Today while preserving all historical sessions and analytics."
                            } else {
                                "Returns this subject to your active Today timer list."
                            },
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showChapterScheduleSheet && subject != null) {
        ChapterScheduleSheet(
            subjects = listOf(subject),
            initialSubjectId = subject.id,
            todayKey = todayKey,
            initialSubTopics = subTopics,
            onDismiss = { showChapterScheduleSheet = false },
        )
    }
}

@Composable
private fun GoalChoiceChip(
    label: String,
    isSelected: Boolean,
    selectedContainer: Color,
    selectedBorder: Color,
    selectedText: Color,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .background(
                if (isSelected) selectedContainer else palette.interactive.copy(alpha = 0.55f),
            )
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) selectedBorder else palette.hairline,
                shape = shapes.control,
            )
            .tactilePressScale(pressedScale = 0.96f)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = typography.label,
            color = if (isSelected) selectedText else palette.inkSecondary,
        )
    }
}

@Composable
private fun SmallStepperButton(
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
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.interactive)
                .border(0.5.dp, palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}
