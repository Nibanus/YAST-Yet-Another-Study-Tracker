package com.nibanus.studytracker.feature.timeline

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DayBoundarySplitter
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.PauseSpan
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

private const val MS_PER_MINUTE = 60_000L

private val EDITOR_CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private val EDITOR_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

/**
 * Target action for [SessionEditorSheet].
 */
sealed interface SessionEditorMode {
    data object AddManual : SessionEditorMode
    data class EditExisting(val details: SessionWithDetails) : SessionEditorMode
}

private enum class ExistingSessionTab(val label: String) {
    EDIT("Edit / Trim"),
    SPLIT("Split"),
}

private enum class ActiveTimePickerField {
    START,
    END,
}

/**
 * Non-blurred elevated [ModalBottomSheet] supporting all 3 session-editing workflows:
 * 1. **Add Manual Session** (subject, sub-topic, tags, start/end pickers, note)
 * 2. **Edit / Trim Session** (live `tnum` duration & delta readout, pause summary, delete w/ Undo)
 * 3. **Split Session** (interactive split-point slider, live `HH:MM` timestamp, Part 1/Part 2
 *    active-duration preview, optional second-half subject switcher)
 *
 * Strictly adheres to the zero-blur modal sheet budget (solid `elevated` / `raised` surface).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionEditorSheet(
    mode: SessionEditorMode,
    selectedDayKey: StudyDayKey,
    dayResetMinutes: Int,
    zoneId: ZoneId,
    nowUtcMs: Long,
    subjects: List<Subject>,
    allSubjectsById: Map<String, Subject>,
    activeSubTopics: List<SubTopic>,
    activeTags: List<Tag>,
    onDismiss: () -> Unit,
    onAddManualSession: (
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
        startUtcMs: Long,
        endUtcMs: Long,
        note: String?,
    ) -> Boolean,
    onEditSession: (
        sessionId: String,
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
        startUtcMs: Long,
        endUtcMs: Long,
        note: String?,
    ) -> Boolean,
    onSplitSession: (
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String?,
    ) -> Boolean,
    onDeleteSession: (sessionId: String) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val dayStartUtcMs = remember(selectedDayKey, zoneId, dayResetMinutes) {
        selectedDayKey.dayStartUtcMs(zoneId, dayResetMinutes)
    }
    val dayEndUtcMs = remember(selectedDayKey, zoneId, dayResetMinutes) {
        selectedDayKey.dayEndUtcMs(zoneId, dayResetMinutes)
    }
    val dayDurationMinutes = remember(dayStartUtcMs, dayEndUtcMs) {
        ((dayEndUtcMs - dayStartUtcMs) / MS_PER_MINUTE).toInt().coerceAtLeast(60)
    }

    val existingDetails = (mode as? SessionEditorMode.EditExisting)?.details
    val existingSession = existingDetails?.session

    // Include archived subject in picker if the session being edited belonged to an archived subject.
    val selectableSubjects = remember(subjects, existingSession?.subjectId, allSubjectsById) {
        val base = subjects.toMutableList()
        val existingSubjectId = existingSession?.subjectId
        if (existingSubjectId != null && base.none { it.id == existingSubjectId }) {
            allSubjectsById[existingSubjectId]?.let { base.add(0, it) }
        }
        base
    }

    // Default range for manual entry: last 45m up to current minute on today, or 09:00–10:00 on past days.
    val (initialStartMin, initialEndMin) = remember(mode, dayStartUtcMs, dayDurationMinutes, nowUtcMs) {
        if (existingSession != null) {
            val sMin = (((existingSession.startUtcMs - dayStartUtcMs).toDouble() / MS_PER_MINUTE).toInt())
                .coerceIn(0, dayDurationMinutes - 1)
            val eMin = (((existingSession.endUtcMs - dayStartUtcMs).toDouble() / MS_PER_MINUTE).toInt())
                .coerceIn((sMin + 1).coerceAtMost(dayDurationMinutes), dayDurationMinutes)
            sMin to eMin
        } else {
            val nowMin = ((nowUtcMs - dayStartUtcMs) / MS_PER_MINUTE).toInt()
            if (nowMin in 60..dayDurationMinutes) {
                val endM = nowMin.coerceAtMost(dayDurationMinutes)
                val startM = (endM - 45).coerceAtLeast(0)
                startM to endM
            } else {
                val nineAmOffset = mapWallClockToLogicalMinute(
                    hour = 9,
                    minute = 0,
                    selectedDayKey = selectedDayKey,
                    dayStartUtcMs = dayStartUtcMs,
                    dayDurationMinutes = dayDurationMinutes,
                    dayResetMinutes = dayResetMinutes,
                    zoneId = zoneId,
                    isEndField = false,
                    startLogicalMin = 0,
                )
                val startM = nineAmOffset.coerceIn(0, (dayDurationMinutes - 60).coerceAtLeast(0))
                startM to (startM + 60).coerceAtMost(dayDurationMinutes)
            }
        }
    }

    var activeTab by rememberSaveable { mutableStateOf(ExistingSessionTab.EDIT) }
    var selectedSubjectId by rememberSaveable {
        mutableStateOf(existingSession?.subjectId ?: selectableSubjects.firstOrNull()?.id.orEmpty())
    }
    var selectedSubTopicId by rememberSaveable {
        mutableStateOf(existingSession?.subTopicId)
    }
    var selectedTagIds by rememberSaveable {
        mutableStateOf(existingDetails?.tagIds.orEmpty())
    }
    var startLogicalMin by rememberSaveable { mutableIntStateOf(initialStartMin) }
    var endLogicalMin by rememberSaveable { mutableIntStateOf(initialEndMin) }
    var hasEditedTimes by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf(existingSession?.note.orEmpty()) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    var activeTimePickerField by remember { mutableStateOf<ActiveTimePickerField?>(null) }

    // Split mode state
    val initialSplitUtcMs = remember(existingSession) {
        if (existingSession != null) {
            val mid = existingSession.startUtcMs + (existingSession.endUtcMs - existingSession.startUtcMs) / 2L
            // Snap to nearest minute when session >= 4 minutes for clean UX.
            if (existingSession.endUtcMs - existingSession.startUtcMs >= 4 * MS_PER_MINUTE) {
                val snapped = ((mid + MS_PER_MINUTE / 2L) / MS_PER_MINUTE) * MS_PER_MINUTE
                snapped.coerceIn(existingSession.startUtcMs + MS_PER_MINUTE, existingSession.endUtcMs - MS_PER_MINUTE)
            } else {
                mid
            }
        } else {
            0L
        }
    }
    var splitUtcMs by rememberSaveable { mutableLongStateOf(initialSplitUtcMs) }
    var secondHalfSubjectId by rememberSaveable {
        mutableStateOf(existingSession?.subjectId ?: selectableSubjects.firstOrNull()?.id.orEmpty())
    }

    // Clear sub-topic selection if subject switches to one that doesn't own it.
    val subjectSubTopics = remember(activeSubTopics, selectedSubjectId) {
        activeSubTopics.filter { it.subjectId == selectedSubjectId && !it.isArchived }
    }
    LaunchedEffect(selectedSubjectId, subjectSubTopics) {
        if (selectedSubTopicId != null && subjectSubTopics.none { it.id == selectedSubTopicId }) {
            selectedSubTopicId = null
        }
    }

    val computedStartUtcMs = if (existingSession != null && !hasEditedTimes) {
        existingSession.startUtcMs
    } else {
        dayStartUtcMs + startLogicalMin.toLong() * MS_PER_MINUTE
    }
    val computedEndUtcMs = if (existingSession != null && !hasEditedTimes) {
        existingSession.endUtcMs
    } else {
        dayStartUtcMs + endLogicalMin.toLong() * MS_PER_MINUTE
    }

    val previewActiveMs = remember(computedStartUtcMs, computedEndUtcMs, existingDetails?.pauses) {
        if (computedEndUtcMs <= computedStartUtcMs) {
            0L
        } else if (existingDetails == null || existingDetails.pauses.isEmpty()) {
            computedEndUtcMs - computedStartUtcMs
        } else {
            computeActiveMsWithinWindow(
                windowStartMs = computedStartUtcMs,
                windowEndMs = computedEndUtcMs,
                pauses = existingDetails.pauses,
            )
        }
    }

    val editValidationError = remember(selectedSubjectId, computedStartUtcMs, computedEndUtcMs, previewActiveMs) {
        when {
            selectedSubjectId.isBlank() -> "Create or select a subject first"
            computedEndUtcMs <= computedStartUtcMs -> "End time must be after start time"
            previewActiveMs <= 0L -> "Selected time range contains no active study time outside pauses"
            else -> null
        }
    }

    val splitPreview = remember(existingDetails, splitUtcMs) {
        if (existingDetails == null) {
            null
        } else {
            val session = existingDetails.session
            computeSplitPreview(
                startUtcMs = session.startUtcMs,
                endUtcMs = session.endUtcMs,
                splitUtcMs = splitUtcMs,
                pauses = existingDetails.pauses,
            )
        }
    }

    val formattedDayLabel = remember(selectedDayKey) {
        selectedDayKey.toLocalDate().format(EDITOR_DATE_FORMAT)
    }

    // Material 3 TimePicker dialog for exact minute selection on Start or End
    if (activeTimePickerField != null) {
        val currentLogicalMin = if (activeTimePickerField == ActiveTimePickerField.START) {
            startLogicalMin
        } else {
            endLogicalMin.coerceAtMost(dayDurationMinutes - 1)
        }
        val currentWallZdt = remember(currentLogicalMin, dayStartUtcMs, zoneId) {
            Instant.ofEpochMilli(dayStartUtcMs + currentLogicalMin.toLong() * MS_PER_MINUTE).atZone(zoneId)
        }
        val timePickerState = rememberTimePickerState(
            initialHour = currentWallZdt.hour,
            initialMinute = currentWallZdt.minute,
            is24Hour = true,
        )

        AlertDialog(
            onDismissRequest = { activeTimePickerField = null },
            containerColor = if (palette.isDark) palette.elevated else palette.raised,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkPrimary,
            title = {
                Text(
                    text = if (activeTimePickerField == ActiveTimePickerField.START) {
                        "Select Start Time"
                    } else {
                        "Select End Time"
                    },
                    style = typography.title,
                    color = palette.inkPrimary,
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TimePicker(
                        state = timePickerState,
                        colors = TimePickerDefaults.colors(
                            clockDialColor = palette.interactive,
                            selectorColor = palette.accent,
                            containerColor = if (palette.isDark) palette.elevated else palette.raised,
                            timeSelectorSelectedContainerColor = palette.accentContainer,
                            timeSelectorUnselectedContainerColor = palette.interactive,
                            timeSelectorSelectedContentColor = palette.accent,
                            timeSelectorUnselectedContentColor = palette.inkPrimary,
                            clockDialSelectedContentColor = palette.onAccent,
                            clockDialUnselectedContentColor = palette.inkPrimary,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.subtleTap()
                        val isEndField = activeTimePickerField == ActiveTimePickerField.END
                        val mappedLogicalMin = mapWallClockToLogicalMinute(
                            hour = timePickerState.hour,
                            minute = timePickerState.minute,
                            selectedDayKey = selectedDayKey,
                            dayStartUtcMs = dayStartUtcMs,
                            dayDurationMinutes = dayDurationMinutes,
                            dayResetMinutes = dayResetMinutes,
                            zoneId = zoneId,
                            isEndField = isEndField,
                            startLogicalMin = startLogicalMin,
                        )
                        if (isEndField) {
                            endLogicalMin = mappedLogicalMin
                        } else {
                            startLogicalMin = mappedLogicalMin
                        }
                        hasEditedTimes = true
                        validationMessage = null
                        activeTimePickerField = null
                    },
                ) {
                    Text(
                        text = "Apply",
                        style = typography.label,
                        color = palette.accent,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTimePickerField = null }) {
                    Text(
                        text = "Cancel",
                        style = typography.label,
                        color = palette.inkSecondary,
                    )
                }
            },
        )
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
            // Sheet Title + Day Label
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = if (existingSession == null) "Log Manual Session" else "Session Details",
                    style = typography.headline,
                    color = palette.inkPrimary,
                )
                Text(
                    text = formattedDayLabel,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }

            // Edit / Split mode switcher for existing sessions
            if (existingSession != null) {
                SegmentedPillBar(
                    options = ExistingSessionTab.entries,
                    selectedOption = activeTab,
                    onOptionSelected = { tab ->
                        activeTab = tab
                        validationMessage = null
                    },
                    labelProvider = { it.label },
                )
            }

            if (existingSession != null && activeTab == ExistingSessionTab.SPLIT) {
                SplitSessionContent(
                    existingDetails = existingDetails,
                    splitUtcMs = splitUtcMs,
                    splitPreview = splitPreview,
                    secondHalfSubjectId = secondHalfSubjectId,
                    selectableSubjects = selectableSubjects,
                    allSubjectsById = allSubjectsById,
                    zoneId = zoneId,
                    validationMessage = validationMessage,
                    onSplitUtcMsChange = { next ->
                        splitUtcMs = next
                        validationMessage = null
                    },
                    onSecondHalfSubjectChange = { secondHalfSubjectId = it },
                    onConfirmSplit = {
                        val preview = splitPreview
                        if (preview == null || !preview.isValid) {
                            haptic.actionRejected()
                            validationMessage = preview?.errorMessage
                                ?: "Split point must leave active time in both halves"
                        } else {
                            haptic.subtleTap()
                            val dispatched = onSplitSession(
                                existingSession.id,
                                splitUtcMs,
                                secondHalfSubjectId.takeIf { it.isNotBlank() },
                            )
                            if (dispatched) onDismiss()
                        }
                    },
                )
            } else {
                // ADD or EDIT / TRIM form
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    // 1. Subject Selector
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Subject",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        if (selectableSubjects.isEmpty()) {
                            Text(
                                text = "Add a subject on Today first to log sessions.",
                                style = typography.bodyCompact,
                                color = palette.warning,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                selectableSubjects.forEach { subject ->
                                    val isSelected = subject.id == selectedSubjectId
                                    val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                                    SubjectChoiceChip(
                                        name = subject.name,
                                        dotColor = slot.accent,
                                        selectedContainer = slot.container,
                                        selectedBorder = slot.accent,
                                        selectedTextColor = slot.onContainer,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (selectedSubjectId != subject.id) {
                                                selectedSubjectId = subject.id
                                                validationMessage = null
                                                haptic.modeDetent()
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 2. Optional Sub-Topic Selector (only when the chosen subject has sub-topics)
                    if (subjectSubTopics.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Sub-Topic",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChoiceChip(
                                    label = "None",
                                    isSelected = selectedSubTopicId == null,
                                    onClick = {
                                        if (selectedSubTopicId != null) {
                                            selectedSubTopicId = null
                                            haptic.subtleTap()
                                        }
                                    },
                                )
                                subjectSubTopics.forEach { subTopic ->
                                    val isSelected = selectedSubTopicId == subTopic.id
                                    FilterChoiceChip(
                                        label = subTopic.name,
                                        isSelected = isSelected,
                                        onClick = {
                                            selectedSubTopicId = if (isSelected) null else subTopic.id
                                            haptic.subtleTap()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 3. Cross-cutting Tags Selector (only when active tags exist)
                    if (activeTags.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Tags",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                activeTags.forEach { tag ->
                                    val isSelected = tag.id in selectedTagIds
                                    FilterChoiceChip(
                                        label = "#${tag.name}",
                                        isSelected = isSelected,
                                        onClick = {
                                            selectedTagIds = if (isSelected) {
                                                selectedTagIds - tag.id
                                            } else {
                                                selectedTagIds + tag.id
                                            }
                                            haptic.subtleTap()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 4. Start & End Time Pickers + Live Tabular Duration & Delta Readout
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Time Range",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (previewActiveMs > 0L) {
                                        DurationFormatter.formatCompact(previewActiveMs)
                                    } else {
                                        "Invalid"
                                    },
                                    style = typography.capsuleTimer,
                                    color = if (editValidationError == null) palette.inkPrimary else palette.danger,
                                )
                                if (existingSession != null && editValidationError == null) {
                                    val deltaMs = previewActiveMs - existingSession.activeDurationMs
                                    if (deltaMs != 0L) {
                                        val deltaColor = if (deltaMs > 0L) palette.positive else palette.warning
                                        Text(
                                            text = "(${DurationFormatter.formatSignedDelta(deltaMs)})",
                                            style = typography.bodyCompact,
                                            color = deltaColor,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TimeBoundaryControl(
                                label = "Start",
                                clockText = formatLogicalBoundaryClock(
                                    logicalMin = startLogicalMin,
                                    selectedDayKey = selectedDayKey,
                                    dayDurationMinutes = dayDurationMinutes,
                                    dayStartUtcMs = dayStartUtcMs,
                                    dayResetMinutes = dayResetMinutes,
                                    zoneId = zoneId,
                                ),
                                onTapClock = {
                                    haptic.subtleTap()
                                    activeTimePickerField = ActiveTimePickerField.START
                                },
                                onStepMinutes = { delta ->
                                    val next = (startLogicalMin + delta).coerceIn(0, dayDurationMinutes - 1)
                                    if (next != startLogicalMin) {
                                        startLogicalMin = next
                                        hasEditedTimes = true
                                        validationMessage = null
                                        haptic.scrubTick()
                                    } else {
                                        haptic.actionRejected()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )

                            TimeBoundaryControl(
                                label = "End",
                                clockText = formatLogicalBoundaryClock(
                                    logicalMin = endLogicalMin,
                                    selectedDayKey = selectedDayKey,
                                    dayDurationMinutes = dayDurationMinutes,
                                    dayStartUtcMs = dayStartUtcMs,
                                    dayResetMinutes = dayResetMinutes,
                                    zoneId = zoneId,
                                ),
                                onTapClock = {
                                    haptic.subtleTap()
                                    activeTimePickerField = ActiveTimePickerField.END
                                },
                                onStepMinutes = { delta ->
                                    val next = (endLogicalMin + delta).coerceIn(1, dayDurationMinutes)
                                    if (next != endLogicalMin) {
                                        endLogicalMin = next
                                        hasEditedTimes = true
                                        validationMessage = null
                                        haptic.scrubTick()
                                    } else {
                                        haptic.actionRejected()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (existingDetails != null && existingDetails.pauses.isNotEmpty()) {
                            val totalPaused = existingDetails.pauses.sumOf { it.durationMs }
                            val pauseWord = if (existingDetails.pauses.size == 1) "pause" else "pauses"
                            Text(
                                text = "${existingDetails.pauses.size} recorded $pauseWord (${DurationFormatter.formatCompact(totalPaused)} paused) — trimming clips pauses automatically.",
                                style = typography.caption,
                                color = palette.inkSecondary,
                            )
                        }

                        val shownError = validationMessage ?: editValidationError
                        if (shownError != null) {
                            Text(
                                text = shownError,
                                style = typography.bodyCompact,
                                color = palette.danger,
                            )
                        }
                    }

                    // 5. Note
                    OutlinedTextField(
                        value = note,
                        onValueChange = { if (it.length <= 240) note = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                text = "Note (optional)",
                                style = typography.bodyCompact,
                            )
                        },
                        placeholder = {
                            Text(
                                text = "Chapters covered, problem set, focus notes...",
                                style = typography.body,
                                color = palette.inkTertiary,
                            )
                        },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.hairline,
                            focusedTextColor = palette.inkPrimary,
                            unfocusedTextColor = palette.inkPrimary,
                            focusedLabelColor = palette.accent,
                            unfocusedLabelColor = palette.inkSecondary,
                            cursorColor = palette.accent,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                    )

                    // 6. Primary Save + Optional Delete
                    Button(
                        onClick = {
                            if (editValidationError != null) {
                                haptic.actionRejected()
                                validationMessage = editValidationError
                                return@Button
                            }
                            haptic.subtleTap()
                            val dispatched = if (existingSession == null) {
                                onAddManualSession(
                                    selectedSubjectId,
                                    selectedSubTopicId,
                                    selectedTagIds,
                                    computedStartUtcMs,
                                    computedEndUtcMs,
                                    note.trim().takeIf { it.isNotEmpty() },
                                )
                            } else {
                                onEditSession(
                                    existingSession.id,
                                    selectedSubjectId,
                                    selectedSubTopicId,
                                    selectedTagIds,
                                    computedStartUtcMs,
                                    computedEndUtcMs,
                                    note.trim().takeIf { it.isNotEmpty() },
                                )
                            }
                            if (dispatched) onDismiss()
                        },
                        enabled = editValidationError == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tactilePressScale(enabled = editValidationError == null),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                            disabledContainerColor = palette.interactive,
                            disabledContentColor = palette.inkTertiary,
                        ),
                    ) {
                        Text(
                            text = if (existingSession == null) "Log Session" else "Save Changes",
                            style = typography.label,
                        )
                    }

                    if (existingSession != null) {
                        OutlinedButton(
                            onClick = {
                                haptic.subtleTap()
                                onDeleteSession(existingSession.id)
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .tactilePressScale(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = palette.danger.copy(alpha = 0.45f),
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = palette.danger,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Delete Session",
                                style = typography.label,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitSessionContent(
    existingDetails: SessionWithDetails,
    splitUtcMs: Long,
    splitPreview: SplitPreviewResult?,
    secondHalfSubjectId: String,
    selectableSubjects: List<Subject>,
    allSubjectsById: Map<String, Subject>,
    zoneId: ZoneId,
    validationMessage: String?,
    onSplitUtcMsChange: (Long) -> Unit,
    onSecondHalfSubjectChange: (String) -> Unit,
    onConfirmSplit: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current

    val session = existingDetails.session
    val totalSpanMs = (session.endUtcMs - session.startUtcMs).coerceAtLeast(1L)
    val canSplitSpan = totalSpanMs >= 2_000L

    val minSplitMs = if (totalSpanMs >= 2 * MS_PER_MINUTE) {
        session.startUtcMs + MS_PER_MINUTE
    } else {
        session.startUtcMs + 1_000L
    }
    val maxSplitMs = if (totalSpanMs >= 2 * MS_PER_MINUTE) {
        session.endUtcMs - MS_PER_MINUTE
    } else {
        session.endUtcMs - 1_000L
    }
    val clampedSplitMs = splitUtcMs.coerceIn(minSplitMs.coerceAtMost(maxSplitMs), maxOf(minSplitMs, maxSplitMs))

    val sliderFraction = if (maxSplitMs > minSplitMs) {
        ((clampedSplitMs - minSplitMs).toFloat() / (maxSplitMs - minSplitMs).toFloat()).coerceIn(0f, 1f)
    } else {
        0.5f
    }

    val startClock = remember(session.startUtcMs, zoneId) {
        Instant.ofEpochMilli(session.startUtcMs).atZone(zoneId).format(EDITOR_CLOCK_FORMAT)
    }
    val splitClock = remember(clampedSplitMs, zoneId) {
        Instant.ofEpochMilli(clampedSplitMs).atZone(zoneId).format(EDITOR_CLOCK_FORMAT)
    }
    val endClock = remember(session.endUtcMs, zoneId) {
        Instant.ofEpochMilli(session.endUtcMs).atZone(zoneId).format(EDITOR_CLOCK_FORMAT)
    }

    val firstSubject = allSubjectsById[session.subjectId]
    val secondSubject = allSubjectsById[secondHalfSubjectId] ?: firstSubject
    val firstSlot = subjectColorForSlot(firstSubject?.colorSlotIndex ?: 0, palette.isDark)
    val secondSlot = subjectColorForSlot(secondSubject?.colorSlotIndex ?: 0, palette.isDark)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Live Split Timestamp Hero + Nudge Buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.70f))
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Split At",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
                Text(
                    text = splitClock,
                    style = typography.metric,
                    color = palette.accent,
                )
            }

            Slider(
                value = sliderFraction,
                enabled = canSplitSpan && maxSplitMs > minSplitMs,
                onValueChange = { fraction ->
                    val rawMs = minSplitMs + ((maxSplitMs - minSplitMs).toDouble() * fraction).roundToLong()
                    val snappedMs = if (totalSpanMs >= 4 * MS_PER_MINUTE) {
                        (((rawMs + MS_PER_MINUTE / 2L) / MS_PER_MINUTE) * MS_PER_MINUTE)
                            .coerceIn(minSplitMs, maxSplitMs)
                    } else {
                        rawMs.coerceIn(minSplitMs, maxSplitMs)
                    }
                    if (snappedMs != splitUtcMs) {
                        haptic.scrubTick()
                        onSplitUtcMsChange(snappedMs)
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = palette.accent,
                    activeTrackColor = firstSlot.accent,
                    inactiveTrackColor = secondSlot.accent.copy(alpha = 0.45f),
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = startClock, style = typography.caption, color = palette.inkTertiary)
                Text(text = endClock, style = typography.caption, color = palette.inkTertiary)
            }

            // Quick precision nudge controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(-5 to "-5m", -1 to "-1m", 1 to "+1m", 5 to "+5m").forEach { (deltaMin, label) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.interactive.copy(alpha = 0.65f))
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                            .tactilePressScale(pressedScale = 0.95f)
                            .clickable(
                                enabled = canSplitSpan,
                                role = Role.Button,
                            ) {
                                val target = (clampedSplitMs + deltaMin * MS_PER_MINUTE)
                                    .coerceIn(minSplitMs, maxSplitMs)
                                if (target != clampedSplitMs) {
                                    haptic.scrubTick()
                                    onSplitUtcMsChange(target)
                                } else {
                                    haptic.actionRejected()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = typography.caption,
                            color = palette.inkPrimary,
                        )
                    }
                }
            }

            HairlineDivider()

            // Live Part 1 / Part 2 preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(firstSlot.accent),
                        )
                        Text(
                            text = "Part 1",
                            style = typography.caption,
                            color = palette.inkSecondary,
                        )
                    }
                    Text(
                        text = DurationFormatter.formatCompact(splitPreview?.firstActiveMs ?: 0L),
                        style = typography.capsuleTimer,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "$startClock – $splitClock",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(secondSlot.accent),
                        )
                        Text(
                            text = "Part 2",
                            style = typography.caption,
                            color = palette.inkSecondary,
                        )
                    }
                    Text(
                        text = DurationFormatter.formatCompact(splitPreview?.secondActiveMs ?: 0L),
                        style = typography.capsuleTimer,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "$splitClock – $endClock",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }
            }
        }

        // Optional different subject for Part 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Part 2 Subject",
                style = typography.title,
                color = palette.inkPrimary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selectableSubjects.forEach { subject ->
                    val isSelected = subject.id == secondHalfSubjectId
                    val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                    SubjectChoiceChip(
                        name = subject.name,
                        dotColor = slot.accent,
                        selectedContainer = slot.container,
                        selectedBorder = slot.accent,
                        selectedTextColor = slot.onContainer,
                        isSelected = isSelected,
                        onClick = {
                            if (secondHalfSubjectId != subject.id) {
                                onSecondHalfSubjectChange(subject.id)
                                haptic.modeDetent()
                            }
                        },
                    )
                }
            }
        }

        val errorText = validationMessage ?: splitPreview?.errorMessage
        if (errorText != null) {
            Text(
                text = errorText,
                style = typography.bodyCompact,
                color = palette.danger,
            )
        }

        val splitEnabled = canSplitSpan && splitPreview?.isValid == true
        Button(
            onClick = onConfirmSplit,
            enabled = splitEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .tactilePressScale(enabled = splitEnabled),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.interactive,
                disabledContentColor = palette.inkTertiary,
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.CallSplit,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = "Split Session",
                style = typography.label,
            )
        }
    }
}

@Composable
private fun TimeBoundaryControl(
    label: String,
    clockText: String,
    onTapClock: () -> Unit,
    onStepMinutes: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.ground.copy(alpha = if (palette.isDark) 0.50f else 0.65f))
            .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .tactilePressScale(pressedScale = 0.96f)
                .clickable(role = Role.Button, onClick = onTapClock)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = typography.caption,
                    color = palette.inkSecondary,
                )
                Text(
                    text = clockText,
                    style = typography.focusSecondaryTimer,
                    color = palette.inkPrimary,
                )
            }
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = "Pick $label time",
                tint = palette.inkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(-15 to "-15", -5 to "-5", 5 to "+5", 15 to "+15").forEach { (step, text) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.interactive.copy(alpha = 0.60f))
                        .tactilePressScale(pressedScale = 0.93f)
                        .clickable(role = Role.Button) { onStepMinutes(step) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        style = typography.caption,
                        color = palette.inkSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectChoiceChip(
    name: String,
    dotColor: Color,
    selectedContainer: Color,
    selectedBorder: Color,
    selectedTextColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) selectedContainer else palette.interactive.copy(alpha = 0.50f))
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
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = name,
            style = typography.label,
            color = if (isSelected) selectedTextColor else palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FilterChoiceChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.45f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.hairline,
                shape = RoundedCornerShape(12.dp),
            )
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { selected = isSelected }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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

private data class SplitPreviewResult(
    val firstActiveMs: Long,
    val secondActiveMs: Long,
    val isValid: Boolean,
    val errorMessage: String?,
)

private fun computeActiveMsWithinWindow(
    windowStartMs: Long,
    windowEndMs: Long,
    pauses: List<SessionPause>,
): Long {
    if (windowEndMs <= windowStartMs) return 0L
    val spans = pauses.map { PauseSpan(it.pauseStartUtcMs, it.pauseEndUtcMs, it.reason) }
    val normalized = DayBoundarySplitter.normalizePauses(windowStartMs, windowEndMs, spans)
    val pausedMs = normalized.sumOf { it.durationMs }
    return ((windowEndMs - windowStartMs) - pausedMs).coerceAtLeast(0L)
}

private fun computeSplitPreview(
    startUtcMs: Long,
    endUtcMs: Long,
    splitUtcMs: Long,
    pauses: List<SessionPause>,
): SplitPreviewResult {
    if (endUtcMs - startUtcMs < 2_000L) {
        return SplitPreviewResult(
            firstActiveMs = 0L,
            secondActiveMs = 0L,
            isValid = false,
            errorMessage = "Session is too short to split",
        )
    }
    if (splitUtcMs <= startUtcMs || splitUtcMs >= endUtcMs) {
        return SplitPreviewResult(
            firstActiveMs = 0L,
            secondActiveMs = 0L,
            isValid = false,
            errorMessage = "Split time must lie strictly between start and end",
        )
    }
    val firstActive = computeActiveMsWithinWindow(startUtcMs, splitUtcMs, pauses)
    val secondActive = computeActiveMsWithinWindow(splitUtcMs, endUtcMs, pauses)
    val valid = firstActive > 0L && secondActive > 0L
    val error = if (valid) null else "Both split halves must include active study time outside pauses"
    return SplitPreviewResult(
        firstActiveMs = firstActive,
        secondActiveMs = secondActive,
        isValid = valid,
        errorMessage = error,
    )
}

/**
 * Maps a wall-clock `(hour, minute)` chosen in the TimePicker onto the exact logical minute offset
 * `[0..dayDurationMinutes]` of [selectedDayKey] in [zoneId], preserving wall-clock fidelity across
 * DST spring-forward (23h), DST fall-back (25h), and custom `dayResetMinutes > 0` boundaries.
 */
internal fun mapWallClockToLogicalMinute(
    hour: Int,
    minute: Int,
    selectedDayKey: StudyDayKey,
    dayStartUtcMs: Long,
    dayDurationMinutes: Int,
    dayResetMinutes: Int,
    zoneId: ZoneId,
    isEndField: Boolean,
    startLogicalMin: Int,
): Int {
    val wallMinuteOfDay = hour * 60 + minute
    val isExactResetAsEnd = isEndField && wallMinuteOfDay == dayResetMinutes && startLogicalMin > 0
    val dayOffset = if (wallMinuteOfDay < dayResetMinutes || isExactResetAsEnd) 1L else 0L
    val targetUtcMs = selectedDayKey.toLocalDate()
        .plusDays(dayOffset)
        .atTime(hour, minute)
        .atZone(zoneId)
        .toInstant()
        .toEpochMilli()
    return ((targetUtcMs - dayStartUtcMs) / MS_PER_MINUTE)
        .toInt()
        .coerceIn(0, dayDurationMinutes)
}

internal fun formatLogicalBoundaryClock(
    logicalMin: Int,
    selectedDayKey: StudyDayKey,
    dayDurationMinutes: Int,
    dayStartUtcMs: Long,
    dayResetMinutes: Int,
    zoneId: ZoneId,
): String {
    val clampedMin = logicalMin.coerceIn(0, dayDurationMinutes)
    if (clampedMin >= dayDurationMinutes && dayResetMinutes == 0) {
        return "24:00"
    }
    val zdt = Instant.ofEpochMilli(dayStartUtcMs + clampedMin.toLong() * MS_PER_MINUTE).atZone(zoneId)
    val clock = "%02d:%02d".format(Locale.US, zdt.hour, zdt.minute)
    return if (dayResetMinutes > 0 && zdt.toLocalDate().isAfter(selectedDayKey.toLocalDate())) {
        "$clock +1"
    } else {
        clock
    }
}
