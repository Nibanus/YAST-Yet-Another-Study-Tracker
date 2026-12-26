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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.feature.timer.TodayViewModel
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DDAY_TARGET_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

private val QUICK_DAY_OFFSETS: List<Pair<Long, String>> = listOf(
    7L to "+7d",
    14L to "+14d",
    30L to "+30d",
    90L to "+90d",
)

private val TARGET_HOURS_PRESETS: List<Pair<Double?, String>> = listOf(
    null to "No target",
    50.0 to "50h",
    100.0 to "100h",
    200.0 to "200h",
    300.0 to "300h",
)

/**
 * Pure UTC calendar conversion helpers for Material 3 `DatePicker` <-> [StudyDayKey].
 * Always anchors at UTC midnight so device timezone offsets never shift the selected date.
 */
fun studyDayKeyToUtcPickerMillis(dayKey: StudyDayKey): Long =
    dayKey.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun utcPickerMillisToStudyDayKey(utcMillis: Long): StudyDayKey =
    StudyDayKey.fromLocalDate(Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate())

/**
 * Compact pinned D-Day Countdown Pill rendered in Today's top strip
 * (`D-42 · Bar Exam`, `D-Day · Bar Exam`, or `D+3 · Bar Exam`).
 */
@Composable
fun PinnedDDayPill(
    goal: DDayGoal,
    todayKey: StudyDayKey,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val countdown = remember(goal.targetDayKey, todayKey) {
        goal.formatCountdownLabel(todayKey)
    }
    val accentDotColor = remember(goal.colorHex, palette.isDark) {
        resolveHexColorOrDefault(goal.colorHex, palette.accent)
    }

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .clip(shapes.pill)
            .background(palette.raised)
            .border(0.5.dp, palette.hairline, shapes.pill)
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { contentDescription = "Pinned D-Day: $countdown, ${goal.title}" }
            .clickable(
                role = Role.Button,
                onClickLabel = "Manage D-Day goals",
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentDotColor),
        )
        Text(
            text = countdown,
            style = typography.caption,
            color = palette.inkPrimary,
            maxLines = 1,
        )
        Text(
            text = "·",
            style = typography.caption,
            color = palette.inkTertiary,
        )
        Text(
            text = goal.title,
            style = typography.caption,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/**
 * Quiet "+ D-Day" trigger pill available for optional compact headers.
 */
@Composable
fun AddDDayPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .clip(shapes.pill)
            .background(palette.elevated)
            .border(0.5.dp, palette.hairline, shapes.pill)
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { contentDescription = "Add D-Day goal" }
            .clickable(
                role = Role.Button,
                onClickLabel = "Add D-Day goal",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = "D-Day",
            style = typography.caption,
            color = palette.inkSecondary,
            maxLines = 1,
        )
    }
}

/**
 * Non-blurred modal bottom sheet for managing D-Day Goals with G2 squircle grouping and
 * editorial [GeometricEmptyState].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DDayGoalsSheet(
    todayKey: StudyDayKey,
    goals: List<DDayGoal>,
    activeSubjects: List<Subject>,
    openDirectlyToNew: Boolean = false,
    onDismiss: () -> Unit,
    onSaveGoal: (
        goalId: String?,
        title: String,
        targetDayKey: StudyDayKey,
        targetTotalHours: Double?,
        linkedSubjectIds: Set<String>,
        isPinned: Boolean,
        colorHex: String,
    ) -> Unit,
    onSetPinned: (goalId: String, pinned: Boolean) -> Unit,
    onDeleteGoal: (goalId: String) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isEditing by rememberSaveable { mutableStateOf(openDirectlyToNew && goals.isEmpty()) }
    var editingGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    var planningChaptersForGoalId by rememberSaveable { mutableStateOf<String?>(null) }

    val editingGoal = remember(editingGoalId, goals) {
        editingGoalId?.let { id -> goals.firstOrNull { it.id == id } }
    }
    val planningGoal = remember(planningChaptersForGoalId, goals) {
        planningChaptersForGoalId?.let { id -> goals.firstOrNull { it.id == id } }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = shapes.sheet,
    ) {
        if (isEditing) {
            DDayGoalEditorContent(
                todayKey = todayKey,
                existingGoal = editingGoal,
                hasAnyPinnedGoal = goals.any { it.isPinned },
                activeSubjects = activeSubjects,
                onCancel = {
                    if (goals.isEmpty()) {
                        onDismiss()
                    } else {
                        isEditing = false
                        editingGoalId = null
                    }
                },
                onSave = { id, title, targetDayKey, targetHours, subjectIds, isPinned, colorHex ->
                    onSaveGoal(id, title, targetDayKey, targetHours, subjectIds, isPinned, colorHex)
                    isEditing = false
                    editingGoalId = null
                },
                onDelete = { id ->
                    onDeleteGoal(id)
                    isEditing = false
                    editingGoalId = null
                },
                onPlanChaptersClick = if (editingGoal != null && activeSubjects.isNotEmpty()) {
                    { planningChaptersForGoalId = editingGoal.id }
                } else {
                    null
                },
            )
        } else {
            val subjectsById = remember(activeSubjects) { activeSubjects.associateBy { it.id } }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "D-Day Goals",
                        style = typography.headline,
                        color = palette.inkPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(shapes.pill)
                            .background(palette.accentContainer)
                            .tactilePressScale(pressedScale = 0.94f)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                editingGoalId = null
                                isEditing = true
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "New",
                                style = typography.label,
                                color = palette.accent,
                            )
                        }
                    }
                }

                if (goals.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                            .border(0.5.dp, palette.hairline, shapes.card),
                    ) {
                        GeometricEmptyState(
                            headline = "No D-Day goals yet",
                            supportingText = "Track exam dates, milestones, and cumulative hour targets. Pin one to Today and your Home Screen widget.",
                            motif = EmptyStateMotif.CHRONOMETER_DIAL,
                            actionLabel = "Create D-Day",
                            onActionClick = {
                                editingGoalId = null
                                isEditing = true
                            },
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                            .border(0.5.dp, palette.hairline, shapes.card)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        goals.forEachIndexed { index, goal ->
                            val countdown = goal.formatCountdownLabel(todayKey)
                            val dateFormatted = remember(goal.targetDayKey) {
                                goal.targetDayKey.toLocalDate().format(DDAY_TARGET_DATE_FORMAT)
                            }
                            val goalColor = resolveHexColorOrDefault(goal.colorHex, palette.accent)
                            val linkedNames = remember(goal.linkedSubjectIds, subjectsById) {
                                if (goal.linkedSubjectIds.isEmpty()) {
                                    "All subjects"
                                } else {
                                    goal.linkedSubjectIds
                                        .mapNotNull { subjectsById[it]?.name }
                                        .joinToString(", ")
                                        .ifEmpty { "${goal.linkedSubjectIds.size} subjects" }
                                }
                            }

                            val hasLinkedSubjectsForPlanner = activeSubjects.isNotEmpty() && (
                                goal.linkedSubjectIds.isEmpty() ||
                                    goal.linkedSubjectIds.any { it in subjectsById }
                                )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(shapes.chip)
                                            .background(goalColor.copy(alpha = if (palette.isDark) 0.18f else 0.12f))
                                            .border(0.5.dp, goalColor.copy(alpha = 0.45f), shapes.chip)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = countdown,
                                            style = typography.capsuleTimer,
                                            color = goalColor,
                                        )
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable(role = Role.Button) {
                                                haptic.subtleTap()
                                                editingGoalId = goal.id
                                                isEditing = true
                                            },
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = goal.title,
                                            style = typography.sectionLabel,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val subLine = buildList {
                                            add(dateFormatted)
                                            goal.targetTotalHours?.let { hrs ->
                                                val formattedHrs = if (hrs % 1.0 == 0.0) "${hrs.toInt()}h" else "${hrs}h"
                                                add("$formattedHrs target")
                                            }
                                            add(linkedNames)
                                        }.joinToString(separator = " · ")
                                        Text(
                                            text = subLine,
                                            style = typography.caption,
                                            color = palette.inkSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .tactilePressScale(pressedScale = 0.90f)
                                            .semantics {
                                                contentDescription = if (goal.isPinned) {
                                                    "Unpin ${goal.title}"
                                                } else {
                                                    "Pin ${goal.title} to Today"
                                                }
                                            }
                                            .clickable(role = Role.Button) {
                                                haptic.modeDetent()
                                                onSetPinned(goal.id, !goal.isPinned)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PushPin,
                                            contentDescription = null,
                                            tint = if (goal.isPinned) palette.accent else palette.inkTertiary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                haptic.subtleTap()
                                                editingGoalId = goal.id
                                                isEditing = true
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit ${goal.title}",
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }

                                if (hasLinkedSubjectsForPlanner) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp)
                                            .clip(shapes.chip)
                                            .background(palette.elevated)
                                            .border(0.5.dp, palette.hairline, shapes.chip)
                                            .tactilePressScale(pressedScale = 0.985f)
                                            .semantics {
                                                contentDescription = "Plan Chapters or Units for ${goal.title}"
                                            }
                                            .clickable(role = Role.Button) {
                                                haptic.subtleTap()
                                                planningChaptersForGoalId = goal.id
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CalendarMonth,
                                            contentDescription = null,
                                            tint = goalColor,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Plan Chapters / Units",
                                            style = typography.label,
                                            color = palette.inkPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = palette.inkTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }

                            if (index < goals.lastIndex) {
                                HairlineDivider()
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (planningGoal != null && activeSubjects.isNotEmpty()) {
        val scopedSubjects = remember(planningGoal.linkedSubjectIds, activeSubjects) {
            if (planningGoal.linkedSubjectIds.isEmpty()) {
                activeSubjects
            } else {
                activeSubjects.filter { it.id in planningGoal.linkedSubjectIds }.ifEmpty { activeSubjects }
            }
        }
        ChapterScheduleSheet(
            subjects = scopedSubjects,
            initialSubjectId = scopedSubjects.first().id,
            todayKey = todayKey,
            initialTargetDayKey = planningGoal.targetDayKey,
            dDayTitle = "${planningGoal.title} · ${planningGoal.formatCountdownLabel(todayKey)}",
            onDismiss = { planningChaptersForGoalId = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DDayGoalEditorContent(
    todayKey: StudyDayKey,
    existingGoal: DDayGoal?,
    hasAnyPinnedGoal: Boolean,
    activeSubjects: List<Subject>,
    onCancel: () -> Unit,
    onSave: (
        goalId: String?,
        title: String,
        targetDayKey: StudyDayKey,
        targetTotalHours: Double?,
        linkedSubjectIds: Set<String>,
        isPinned: Boolean,
        colorHex: String,
    ) -> Unit,
    onDelete: (String) -> Unit,
    onPlanChaptersClick: (() -> Unit)? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    var title by rememberSaveable(existingGoal?.id) { mutableStateOf(existingGoal?.title.orEmpty()) }
    var targetDayKeyInt by rememberSaveable(existingGoal?.id) {
        mutableIntStateOf((existingGoal?.targetDayKey ?: todayKey.plusDays(30)).value)
    }
    var targetHoursText by rememberSaveable(existingGoal?.id) {
        mutableStateOf(
            existingGoal?.targetTotalHours?.let { hrs ->
                if (hrs % 1.0 == 0.0) hrs.toInt().toString() else hrs.toString()
            }.orEmpty(),
        )
    }
    var isPinned by rememberSaveable(existingGoal?.id) {
        mutableStateOf(existingGoal?.isPinned ?: !hasAnyPinnedGoal)
    }
    var selectedColorSlot by rememberSaveable(existingGoal?.id) {
        val initialIndex = existingGoal?.colorHex?.let { hex ->
            TodayViewModel.SUBJECT_SLOT_HEX_CODES.indexOfFirst { it.equals(hex, ignoreCase = true) }
        }?.takeIf { it >= 0 } ?: 0
        mutableIntStateOf(initialIndex)
    }
    val selectedSubjectIds = remember(existingGoal?.id) {
        mutableStateListOf<String>().apply {
            existingGoal?.linkedSubjectIds?.let(::addAll)
        }
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val targetDayKey = StudyDayKey(targetDayKeyInt)
    val previewCountdown = remember(targetDayKey, todayKey) {
        DDayGoal(
            id = "preview",
            title = title,
            targetDayKey = targetDayKey,
            startDayKey = todayKey,
            createdAtUtcMs = 0L,
            updatedAtUtcMs = 0L,
        ).formatCountdownLabel(todayKey)
    }
    val formattedTargetDate = remember(targetDayKey) {
        targetDayKey.toLocalDate().format(DDAY_TARGET_DATE_FORMAT)
    }
    val selectedSlotColor = StudyTrackerThemeTokens.subjectColorFor(selectedColorSlot)
    val parsedTargetHours = targetHoursText.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
    val canSubmit = title.trim().isNotEmpty()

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
                text = if (existingGoal != null) "Edit D-Day" else "New D-Day",
                style = typography.headline,
                color = palette.inkPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (existingGoal != null) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onDelete(existingGoal.id)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete D-Day",
                            tint = palette.danger,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                TextButton(onClick = onCancel) {
                    Text(
                        text = "Back",
                        style = typography.label,
                        color = palette.inkSecondary,
                    )
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { if (it.length <= 48) title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Goal title", style = typography.bodyCompact) },
            placeholder = {
                Text(
                    text = "e.g. Bar Exam, Finals, MCAT",
                    style = typography.body,
                    color = palette.inkTertiary,
                )
            },
            singleLine = true,
            shape = shapes.control,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = selectedSlotColor.accent,
                unfocusedBorderColor = palette.hairline,
                focusedTextColor = palette.inkPrimary,
                unfocusedTextColor = palette.inkPrimary,
                focusedLabelColor = selectedSlotColor.onContainer,
                unfocusedLabelColor = palette.inkSecondary,
                cursorColor = selectedSlotColor.accent,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
        )

        // Target Date Selector
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Target Date",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = previewCountdown,
                    style = typography.capsuleTimer,
                    color = selectedSlotColor.onContainer,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(shapes.control)
                    .background(palette.interactive.copy(alpha = 0.55f))
                    .border(0.5.dp, palette.hairline, shapes.control)
                    .tactilePressScale(pressedScale = 0.985f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        showDatePicker = true
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = null,
                        tint = selectedSlotColor.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = formattedTargetDate,
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                }
                Text(
                    text = "Change",
                    style = typography.label,
                    color = palette.accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QUICK_DAY_OFFSETS.forEach { (days, label) ->
                    val candidate = todayKey.plusDays(days)
                    val isSelected = targetDayKey == candidate
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(shapes.chip)
                            .background(
                                if (isSelected) selectedSlotColor.container else palette.interactive.copy(alpha = 0.45f),
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) selectedSlotColor.accent else palette.hairline,
                                shape = shapes.chip,
                            )
                            .tactilePressScale(pressedScale = 0.96f)
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) {
                                targetDayKeyInt = candidate.value
                                haptic.modeDetent()
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = typography.caption,
                            color = if (isSelected) selectedSlotColor.onContainer else palette.inkSecondary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Optional Cumulative Target Hours
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Target Total Hours (optional)",
                style = typography.title,
                color = palette.inkPrimary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TARGET_HOURS_PRESETS.forEach { (hours, label) ->
                    val isSelected = (hours == null && parsedTargetHours == null) ||
                        (hours != null && parsedTargetHours == hours)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(shapes.chip)
                            .background(
                                if (isSelected) selectedSlotColor.container else palette.interactive.copy(alpha = 0.55f),
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) selectedSlotColor.accent else palette.hairline,
                                shape = shapes.chip,
                            )
                            .tactilePressScale(pressedScale = 0.96f)
                            .clickable(role = Role.RadioButton) {
                                targetHoursText = hours?.toInt()?.toString().orEmpty()
                                haptic.modeDetent()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = typography.label,
                            color = if (isSelected) selectedSlotColor.onContainer else palette.inkSecondary,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = targetHoursText,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '.' }.take(6)
                    targetHoursText = filtered
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = "Custom hours (e.g. 250)",
                        style = typography.body,
                        color = palette.inkTertiary,
                    )
                },
                suffix = {
                    Text(
                        text = "hours",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                },
                singleLine = true,
                shape = shapes.control,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = selectedSlotColor.accent,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    cursorColor = selectedSlotColor.accent,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
            )
        }

        // Multi-Subject Linking (`dday_goal_subjects`)
        if (activeSubjects.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Linked Subjects",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = "Leave as All Subjects to count every session, or select specific subjects for this exam.",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val allSelected = selectedSubjectIds.isEmpty()
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(shapes.control)
                            .background(
                                if (allSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.55f),
                            )
                            .border(
                                width = if (allSelected) 1.dp else 0.5.dp,
                                color = if (allSelected) palette.accent else palette.hairline,
                                shape = shapes.control,
                            )
                            .tactilePressScale(pressedScale = 0.96f)
                            .clickable(role = Role.Checkbox) {
                                selectedSubjectIds.clear()
                                haptic.modeDetent()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "All Subjects",
                            style = typography.label,
                            color = if (allSelected) palette.accent else palette.inkSecondary,
                        )
                    }

                    activeSubjects.forEach { subject ->
                        val slot = StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex)
                        val isLinked = subject.id in selectedSubjectIds
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.control)
                                .background(
                                    if (isLinked) slot.container else palette.interactive.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = if (isLinked) 1.dp else 0.5.dp,
                                    color = if (isLinked) slot.accent else palette.hairline,
                                    shape = shapes.control,
                                )
                                .tactilePressScale(pressedScale = 0.96f)
                                .semantics { selected = isLinked }
                                .clickable(role = Role.Checkbox) {
                                    if (isLinked) {
                                        selectedSubjectIds.remove(subject.id)
                                    } else {
                                        selectedSubjectIds.add(subject.id)
                                    }
                                    haptic.subtleTap()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(slot.accent),
                            )
                            Text(
                                text = subject.name,
                                style = typography.label,
                                color = if (isLinked) slot.onContainer else palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Accent color picker
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Badge Color",
                style = typography.title,
                color = palette.inkPrimary,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                    .border(0.5.dp, palette.hairline, shapes.card)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (row in 0 until 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        for (col in 0 until 6) {
                            val idx = (row * 6 + col) % SUBJECT_COLOR_SLOT_COUNT
                            val slot = StudyTrackerThemeTokens.subjectColorFor(idx)
                            val isSelected = selectedColorSlot == idx
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.RadioButton) {
                                        if (selectedColorSlot != idx) {
                                            selectedColorSlot = idx
                                            haptic.modeDetent()
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(if (isSelected) 32.dp else 26.dp)
                                        .clip(CircleShape)
                                        .background(slot.accent)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.dp, palette.inkPrimary, CircleShape)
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

        HairlineDivider()

        // Pin to Today toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Switch) {
                    haptic.subtleTap()
                    isPinned = !isPinned
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Pin to Today & Widgets",
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                )
                Text(
                    text = "Displays the compact countdown pill in Today's header",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
            Switch(
                checked = isPinned,
                onCheckedChange = {
                    haptic.subtleTap()
                    isPinned = it
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.accent,
                    uncheckedThumbColor = palette.inkSecondary,
                    uncheckedTrackColor = palette.interactive,
                    uncheckedBorderColor = palette.hairline,
                ),
            )
        }

        if (onPlanChaptersClick != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(shapes.control)
                    .background(selectedSlotColor.container.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
                    .border(0.5.dp, selectedSlotColor.accent.copy(alpha = 0.45f), shapes.control)
                    .tactilePressScale(pressedScale = 0.985f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        onPlanChaptersClick()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = selectedSlotColor.accent,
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
                        text = "Auto-fill target date ($formattedTargetDate) and schedule chapters.",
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

        Button(
            onClick = {
                val cleaned = title.trim()
                if (cleaned.isEmpty()) return@Button
                haptic.subtleTap()
                val hex = TodayViewModel.SUBJECT_SLOT_HEX_CODES[
                    Math.floorMod(selectedColorSlot, SUBJECT_COLOR_SLOT_COUNT),
                ]
                onSave(
                    existingGoal?.id,
                    cleaned,
                    targetDayKey,
                    parsedTargetHours,
                    selectedSubjectIds.toSet(),
                    isPinned,
                    hex,
                )
            },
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
            Icon(
                imageVector = Icons.Rounded.Flag,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (existingGoal != null) "Save D-Day Goal" else "Create D-Day Goal",
                style = typography.label,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = studyDayKeyToUtcPickerMillis(targetDayKey),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            targetDayKeyInt = utcPickerMillisToStudyDayKey(millis).value
                            haptic.modeDetent()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private fun resolveHexColorOrDefault(hex: String, fallback: Color): Color = runCatching {
    val cleaned = hex.trim().removePrefix("#")
    val parsed = cleaned.toLong(16)
    when (cleaned.length) {
        6 -> Color((0xFF000000L or parsed).toInt())
        8 -> Color(parsed.toInt())
        else -> fallback
    }
}.getOrDefault(fallback)
