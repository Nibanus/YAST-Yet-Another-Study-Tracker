package com.nibanus.studytracker.feature.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.TactileWheelTimePicker
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.ui.formatSpokenDuration
import com.nibanus.studytracker.core.model.DayBoundarySplitter
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.PauseSpan
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

private const val MS_PER_MINUTE = 60_000L

private val EDITOR_CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private val EDITOR_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

/**
 * Target action for [SessionEditorSheet].
 */
@Immutable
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

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface SessionEditorRepositoryEntryPoint {
    fun repository(): StudyTrackerRepository
}

/**
 * Pure toggle helper for the optional 3-pill [FocusFeel] selector: tapping the active pill
 * clears the feel back to `null`.
 */
internal fun toggleFocusFeelSelection(current: FocusFeel?, tapped: FocusFeel): FocusFeel? =
    if (current == tapped) null else tapped

/**
 * Non-blurred elevated [ModalBottomSheet] supporting all 3 session-editing workflows
 * (05-ui-ux-craft-upgrade.md §3 Hit #7):
 * 1. **Add Manual Session** — inline expandable 3D [TactileWheelTimePicker] replacing modal
 *    `AlertDialog(TimePicker)` while preserving exact DST-safe [mapWallClockToLogicalMinute].
 * 2. **Edit / Trim Session** — live `tnum` duration & delta readout, pause summary, delete w/ Undo.
 * 3. **Split Session** — visual proportional Canvas session bar displaying actual hatched pause
 *    cutouts integrated directly into the split scrubber.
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
    onUpdateFocusFeel: (suspend (sessionId: String, focusFeel: FocusFeel?) -> Unit)? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val stackTimeBoundaries = LocalDensity.current.fontScale >= 1.3f
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val repository = remember(context, isInspection) {
        if (isInspection) {
            null
        } else {
            runCatching {
                EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    SessionEditorRepositoryEntryPoint::class.java,
                ).repository()
            }.getOrNull()
        }
    }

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

    val selectableSubjects = remember(subjects, existingSession?.subjectId, allSubjectsById) {
        val base = subjects.toMutableList()
        val existingSubjectId = existingSession?.subjectId
        if (existingSubjectId != null && base.none { it.id == existingSubjectId }) {
            allSubjectsById[existingSubjectId]?.let { base.add(0, it) }
        }
        base
    }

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
    var selectedFocusFeel by rememberSaveable(existingSession?.id) {
        mutableStateOf(existingSession?.focusFeel)
    }
    var note by rememberSaveable { mutableStateOf(existingSession?.note.orEmpty()) }
    var isSaving by remember { mutableStateOf(false) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    var activeTimePickerField by remember { mutableStateOf<ActiveTimePickerField?>(null) }

    // Split mode state
    val initialSplitUtcMs = remember(existingSession) {
        if (existingSession != null) {
            val mid = existingSession.startUtcMs + (existingSession.endUtcMs - existingSession.startUtcMs) / 2L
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
            // Sheet Title + Day Label
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = if (existingSession == null) "Log Manual Session" else "Session Details",
                    style = typography.headline,
                    color = palette.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formattedDayLabel,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
            }

            // Edit / Split mode switcher for existing sessions
            if (existingSession != null) {
                SegmentedPillBar(
                    options = ExistingSessionTab.entries,
                    selectedOption = activeTab,
                    onOptionSelected = { tab ->
                        activeTab = tab
                        activeTimePickerField = null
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
                                    val slot = StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex)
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

                    // 2. Optional Sub-Topic Selector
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

                    // 3. Cross-cutting Tags Selector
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

                    // 4. Start & End Time Pickers + Inline Expandable 3D Wheel Time Picker
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Time Range",
                                style = typography.title,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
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
                                    maxLines = 1,
                                )
                                if (existingSession != null && editValidationError == null) {
                                    val deltaMs = previewActiveMs - existingSession.activeDurationMs
                                    if (deltaMs != 0L) {
                                        val deltaColor = if (deltaMs > 0L) palette.positive else palette.warning
                                        Text(
                                            text = "(${DurationFormatter.formatSignedDelta(deltaMs)})",
                                            style = typography.bodyCompact,
                                            color = deltaColor,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        val startClockLabel = formatLogicalBoundaryClock(
                            logicalMin = startLogicalMin,
                            selectedDayKey = selectedDayKey,
                            dayDurationMinutes = dayDurationMinutes,
                            dayStartUtcMs = dayStartUtcMs,
                            dayResetMinutes = dayResetMinutes,
                            zoneId = zoneId,
                        )
                        val endClockLabel = formatLogicalBoundaryClock(
                            logicalMin = endLogicalMin,
                            selectedDayKey = selectedDayKey,
                            dayDurationMinutes = dayDurationMinutes,
                            dayStartUtcMs = dayStartUtcMs,
                            dayResetMinutes = dayResetMinutes,
                            zoneId = zoneId,
                        )

                        if (stackTimeBoundaries) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TimeBoundaryControl(
                                    label = "Start",
                                    clockText = startClockLabel,
                                    isPickerOpen = activeTimePickerField == ActiveTimePickerField.START,
                                    onTapClock = {
                                        haptic.subtleTap()
                                        activeTimePickerField = if (activeTimePickerField == ActiveTimePickerField.START) {
                                            null
                                        } else {
                                            ActiveTimePickerField.START
                                        }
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
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                TimeBoundaryControl(
                                    label = "End",
                                    clockText = endClockLabel,
                                    isPickerOpen = activeTimePickerField == ActiveTimePickerField.END,
                                    onTapClock = {
                                        haptic.subtleTap()
                                        activeTimePickerField = if (activeTimePickerField == ActiveTimePickerField.END) {
                                            null
                                        } else {
                                            ActiveTimePickerField.END
                                        }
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
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TimeBoundaryControl(
                                    label = "Start",
                                    clockText = startClockLabel,
                                    isPickerOpen = activeTimePickerField == ActiveTimePickerField.START,
                                    onTapClock = {
                                        haptic.subtleTap()
                                        activeTimePickerField = if (activeTimePickerField == ActiveTimePickerField.START) {
                                            null
                                        } else {
                                            ActiveTimePickerField.START
                                        }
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
                                    clockText = endClockLabel,
                                    isPickerOpen = activeTimePickerField == ActiveTimePickerField.END,
                                    onTapClock = {
                                        haptic.subtleTap()
                                        activeTimePickerField = if (activeTimePickerField == ActiveTimePickerField.END) {
                                            null
                                        } else {
                                            ActiveTimePickerField.END
                                        }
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
                        }

                        // Inline 3D Cylindrical Wheel Time Picker (replaces stock AlertDialog)
                        AnimatedVisibility(
                            visible = activeTimePickerField != null,
                            enter = if (reducedMotion) fadeIn(tween(140)) else expandVertically() + fadeIn(),
                            exit = if (reducedMotion) fadeOut(tween(120)) else shrinkVertically() + fadeOut(),
                        ) {
                            val activeField = activeTimePickerField
                            if (activeField != null) {
                                val isEndField = activeField == ActiveTimePickerField.END
                                val currentLogicalMin = if (isEndField) {
                                    endLogicalMin.coerceAtMost(dayDurationMinutes - 1)
                                } else {
                                    startLogicalMin
                                }
                                val currentWallZdt = Instant
                                    .ofEpochMilli(dayStartUtcMs + currentLogicalMin.toLong() * MS_PER_MINUTE)
                                    .atZone(zoneId)

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shapes.card)
                                        .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
                                        .border(0.5.dp, palette.hairline, shapes.card)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (isEndField) "End Time" else "Start Time",
                                            style = typography.label,
                                            color = palette.accent,
                                        )
                                        Text(
                                            text = "Done",
                                            style = typography.label,
                                            color = palette.inkSecondary,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(shapes.chip)
                                                .clickable(
                                                    role = Role.Button,
                                                    onClickLabel = "Close time wheel picker",
                                                ) {
                                                    haptic.subtleTap()
                                                    activeTimePickerField = null
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                        )
                                    }

                                    key(activeField) {
                                        TactileWheelTimePicker(
                                            hour = currentWallZdt.hour,
                                            minute = currentWallZdt.minute,
                                            onTimeChanged = { newHour, newMinute ->
                                                val mappedLogicalMin = mapWallClockToLogicalMinute(
                                                    hour = newHour,
                                                    minute = newMinute,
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
                                            },
                                        )
                                    }
                                }
                            }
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

                    // 5. Optional Focus Feel Selector (Deep | Steady | Scattered — tap active to clear)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Focus Feel",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = selectedFocusFeel?.let { "${it.label} · tap to clear" } ?: "Optional",
                                style = typography.caption,
                                color = when (selectedFocusFeel) {
                                    FocusFeel.DEEP -> palette.positive
                                    FocusFeel.STEADY -> palette.accent
                                    FocusFeel.SCATTERED -> palette.warning
                                    null -> palette.inkTertiary
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FocusFeel.entries.forEach { feel ->
                                val isSelected = selectedFocusFeel == feel
                                val feelTint = when (feel) {
                                    FocusFeel.DEEP -> palette.positive
                                    FocusFeel.STEADY -> palette.accent
                                    FocusFeel.SCATTERED -> palette.warning
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(shapes.chip)
                                        .background(
                                            if (isSelected) {
                                                feelTint.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
                                            } else {
                                                palette.interactive.copy(alpha = 0.48f)
                                            },
                                        )
                                        .border(
                                            width = if (isSelected) 1.dp else 0.5.dp,
                                            color = if (isSelected) feelTint else palette.hairline,
                                            shape = shapes.chip,
                                        )
                                        .tactilePressScale(pressedScale = 0.96f)
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = if (isSelected) {
                                                "${feel.label} focus feel selected, tap to clear"
                                            } else {
                                                "Mark session feel as ${feel.label}"
                                            }
                                        }
                                        .clickable(role = Role.Checkbox) {
                                            val next = toggleFocusFeelSelection(selectedFocusFeel, feel)
                                            selectedFocusFeel = next
                                            haptic.modeDetent()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = feel.label,
                                        style = typography.label,
                                        color = if (isSelected) feelTint else palette.inkSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // 6. Note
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
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                    )

                    // 7. Primary Save + Optional Delete
                    Button(
                        onClick = {
                            if (isSaving) return@Button
                            if (editValidationError != null) {
                                haptic.actionRejected()
                                validationMessage = editValidationError
                                return@Button
                            }
                            haptic.subtleTap()
                            val trimmedNote = note.trim().takeIf { it.isNotEmpty() }
                            if (existingSession == null) {
                                if (selectedFocusFeel != null && repository != null) {
                                    isSaving = true
                                    coroutineScope.launch {
                                        runCatching {
                                            val createdIds = repository.addManualSession(
                                                subjectId = selectedSubjectId,
                                                subTopicId = selectedSubTopicId,
                                                tagIds = selectedTagIds,
                                                startUtcMs = computedStartUtcMs,
                                                endUtcMs = computedEndUtcMs,
                                                note = trimmedNote,
                                                zoneId = zoneId,
                                            )
                                            for (createdId in createdIds) {
                                                if (onUpdateFocusFeel != null) {
                                                    onUpdateFocusFeel(createdId, selectedFocusFeel)
                                                } else {
                                                    repository.updateSessionFocusFeel(createdId, selectedFocusFeel)
                                                }
                                            }
                                        }.onSuccess {
                                            isSaving = false
                                            onDismiss()
                                        }.onFailure { err ->
                                            isSaving = false
                                            haptic.actionRejected()
                                            validationMessage = err.message ?: "Unable to log manual session"
                                        }
                                    }
                                } else {
                                    val dispatched = onAddManualSession(
                                        selectedSubjectId,
                                        selectedSubTopicId,
                                        selectedTagIds,
                                        computedStartUtcMs,
                                        computedEndUtcMs,
                                        trimmedNote,
                                    )
                                    if (dispatched) onDismiss()
                                }
                            } else if (selectedFocusFeel != existingSession.focusFeel && (onUpdateFocusFeel != null || repository != null)) {
                                // Persist updated focusFeel before onEditSession so SessionEditCalculator
                                // reads and preserves the new feel atomically across all split pieces.
                                isSaving = true
                                coroutineScope.launch {
                                    runCatching {
                                        if (onUpdateFocusFeel != null) {
                                            onUpdateFocusFeel(existingSession.id, selectedFocusFeel)
                                        } else {
                                            repository?.updateSessionFocusFeel(existingSession.id, selectedFocusFeel)
                                        }
                                    }
                                    val dispatched = onEditSession(
                                        existingSession.id,
                                        selectedSubjectId,
                                        selectedSubTopicId,
                                        selectedTagIds,
                                        computedStartUtcMs,
                                        computedEndUtcMs,
                                        trimmedNote,
                                    )
                                    isSaving = false
                                    if (dispatched) onDismiss()
                                }
                            } else {
                                val dispatched = onEditSession(
                                    existingSession.id,
                                    selectedSubjectId,
                                    selectedSubTopicId,
                                    selectedTagIds,
                                    computedStartUtcMs,
                                    computedEndUtcMs,
                                    trimmedNote,
                                )
                                if (dispatched) onDismiss()
                            }
                        },
                        enabled = editValidationError == null && !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tactilePressScale(enabled = editValidationError == null && !isSaving),
                        shape = shapes.control,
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
                            shape = shapes.control,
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
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val stackTimeBoundaries = LocalDensity.current.fontScale >= 1.3f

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

    val visualFraction = ((clampedSplitMs - session.startUtcMs).toFloat() / totalSpanMs.toFloat())
        .coerceIn(0.02f, 0.98f)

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
    val firstSlot = StudyTrackerThemeTokens.subjectColorFor(firstSubject?.colorSlotIndex ?: 0)
    val secondSlot = StudyTrackerThemeTokens.subjectColorFor(secondSubject?.colorSlotIndex ?: 0)

    val normalizedPauseFractions = remember(existingDetails.pauses, session.startUtcMs, session.endUtcMs) {
        val spans = existingDetails.pauses.map { PauseSpan(it.pauseStartUtcMs, it.pauseEndUtcMs, it.reason) }
        DayBoundarySplitter.normalizePauses(session.startUtcMs, session.endUtcMs, spans).map { pause ->
            val pStart = ((pause.startUtcMs - session.startUtcMs).toFloat() / totalSpanMs.toFloat()).coerceIn(0f, 1f)
            val pEnd = ((pause.endUtcMs - session.startUtcMs).toFloat() / totalSpanMs.toFloat()).coerceIn(pStart, 1f)
            pStart to pEnd
        }
    }

    val latestSplitUtcMs by rememberUpdatedState(splitUtcMs)
    val latestOnSplitChange by rememberUpdatedState(onSplitUtcMsChange)

    fun applyScrubFraction(rawFraction: Float) {
        val clampedFrac = rawFraction.coerceIn(0f, 1f)
        val rawMs = session.startUtcMs + (totalSpanMs.toDouble() * clampedFrac).roundToLong()
        val snappedMs = if (totalSpanMs >= 4 * MS_PER_MINUTE) {
            (((rawMs + MS_PER_MINUTE / 2L) / MS_PER_MINUTE) * MS_PER_MINUTE)
                .coerceIn(minSplitMs, maxSplitMs)
        } else {
            rawMs.coerceIn(minSplitMs, maxSplitMs)
        }
        if (snappedMs != latestSplitUtcMs) {
            haptic.scrubTick()
            latestOnSplitChange(snappedMs)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Live Split Timestamp Hero + Visual Pause-Cutout Proportional Scrubber + Nudge Buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.70f))
                .border(0.5.dp, palette.hairline, shapes.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Split At",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    if (normalizedPauseFractions.isNotEmpty()) {
                        Text(
                            text = "Hatched bands mark recorded pauses",
                            style = typography.caption,
                            color = palette.inkTertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = splitClock,
                    style = typography.metric,
                    color = palette.accent,
                    maxLines = 1,
                )
            }

            // Visual proportional session scrubber displaying Part 1, Part 2 & hatched pause cutouts
            val pauseFillColor = palette.ground.copy(alpha = if (palette.isDark) 0.88f else 0.90f)
            val pauseHatchColor = palette.inkTertiary.copy(alpha = 0.50f)
            val needleColor = palette.inkPrimary
            val thumbBorderColor = palette.accent
            val part1Spoken = formatSpokenDuration(splitPreview?.firstActiveMs ?: 0L, includeSeconds = false)
            val part2Spoken = formatSpokenDuration(splitPreview?.secondActiveMs ?: 0L, includeSeconds = false)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics {
                        contentDescription = "Split point scrubber at $splitClock. Part 1 $part1Spoken, Part 2 $part2Spoken."
                    }
                    .pointerInput(canSplitSpan, minSplitMs, maxSplitMs) {
                        if (!canSplitSpan || maxSplitMs <= minSplitMs) return@pointerInput
                        detectTapGestures { offset ->
                            if (size.width > 0) {
                                applyScrubFraction(offset.x / size.width.toFloat())
                            }
                        }
                    }
                    .pointerInput(canSplitSpan, minSplitMs, maxSplitMs) {
                        if (!canSplitSpan || maxSplitMs <= minSplitMs) return@pointerInput
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            if (size.width > 0) {
                                applyScrubFraction(change.position.x / size.width.toFloat())
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    val barHeight = 28.dp.toPx()
                    val barTop = (size.height - barHeight) / 2f
                    val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    val barRect = Rect(0f, barTop, size.width, barTop + barHeight)
                    val barPath = Path().apply {
                        addRoundRect(RoundRect(rect = barRect, cornerRadius = corner))
                    }
                    val splitX = (size.width * visualFraction).coerceIn(0f, size.width)

                    clipPath(barPath) {
                        // Part 1 span
                        if (splitX > 0f) {
                            drawRect(
                                color = firstSlot.accent.copy(alpha = if (palette.isDark) 0.78f else 0.82f),
                                topLeft = Offset(0f, barTop),
                                size = Size(splitX, barHeight),
                            )
                        }
                        // Part 2 span
                        if (splitX < size.width) {
                            drawRect(
                                color = secondSlot.accent.copy(alpha = if (palette.isDark) 0.42f else 0.36f),
                                topLeft = Offset(splitX, barTop),
                                size = Size(size.width - splitX, barHeight),
                            )
                        }

                        // Visual hatched pause cutouts so user avoids dropping split inside pauses
                        val hatchStep = 5.dp.toPx()
                        val hatchStroke = 0.9.dp.toPx()
                        for ((pStart, pEnd) in normalizedPauseFractions) {
                            val left = (pStart * size.width).coerceIn(0f, size.width)
                            val width = ((pEnd - pStart) * size.width).coerceAtLeast(3.dp.toPx())
                            val pRect = Rect(left, barTop, (left + width).coerceAtMost(size.width), barTop + barHeight)
                            drawRect(
                                color = pauseFillColor,
                                topLeft = pRect.topLeft,
                                size = pRect.size,
                            )
                            val pPath = Path().apply { addRect(pRect) }
                            clipPath(pPath) {
                                var hx = pRect.left - pRect.height
                                while (hx < pRect.right) {
                                    drawLine(
                                        color = pauseHatchColor,
                                        start = Offset(hx, pRect.bottom),
                                        end = Offset(hx + pRect.height, pRect.top),
                                        strokeWidth = hatchStroke,
                                    )
                                    hx += hatchStep
                                }
                            }
                        }
                    }

                    // Hairline outline on bar
                    drawRoundRect(
                        color = palette.hairline,
                        topLeft = barRect.topLeft,
                        size = barRect.size,
                        cornerRadius = corner,
                        style = Stroke(width = 0.75.dp.toPx()),
                    )

                    // Vertical split needle + tactile thumb cap
                    drawLine(
                        color = needleColor,
                        start = Offset(splitX, 4.dp.toPx()),
                        end = Offset(splitX, size.height - 4.dp.toPx()),
                        strokeWidth = 2.5.dp.toPx(),
                    )
                    drawCircle(
                        color = palette.raised,
                        radius = 8.dp.toPx(),
                        center = Offset(splitX, size.height / 2f),
                    )
                    drawCircle(
                        color = thumbBorderColor,
                        radius = 8.dp.toPx(),
                        center = Offset(splitX, size.height / 2f),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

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
                            .heightIn(min = 48.dp)
                            .clip(shapes.chip)
                            .background(palette.interactive.copy(alpha = 0.65f))
                            .border(0.5.dp, palette.hairline, shapes.chip)
                            .tactilePressScale(pressedScale = 0.95f)
                            .semantics {
                                contentDescription = "Move split point $label"
                            }
                            .clickable(
                                enabled = canSplitSpan,
                                role = Role.Button,
                                onClickLabel = "Move split point $label",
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
                            maxLines = 1,
                            softWrap = false,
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
                    val slot = StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex)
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
            shape = shapes.control,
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
    isPickerOpen: Boolean,
    onTapClock: () -> Unit,
    onStepMinutes: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = modifier
            .clip(shapes.control)
            .background(palette.ground.copy(alpha = if (palette.isDark) 0.50f else 0.65f))
            .border(
                width = if (isPickerOpen) 1.dp else 0.5.dp,
                color = if (isPickerOpen) palette.accent else palette.hairline,
                shape = shapes.control,
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(shapes.chip)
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
                    color = if (isPickerOpen) palette.accent else palette.inkSecondary,
                )
                Text(
                    text = clockText,
                    style = typography.focusSecondaryTimer,
                    color = palette.inkPrimary,
                )
            }
            Icon(
                imageVector = if (isPickerOpen) Icons.Rounded.ExpandLess else Icons.Rounded.Schedule,
                contentDescription = "Pick $label time",
                tint = if (isPickerOpen) palette.accent else palette.inkSecondary,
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
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 44.dp)
                        .clip(shapes.tile)
                        .background(palette.interactive.copy(alpha = 0.60f))
                        .tactilePressScale(pressedScale = 0.93f)
                        .semantics {
                            contentDescription = "Adjust $label time by $text minutes"
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Adjust $label time by $text minutes",
                        ) { onStepMinutes(step) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        softWrap = false,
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
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .background(if (isSelected) selectedContainer else palette.interactive.copy(alpha = 0.50f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) selectedBorder else palette.hairline,
                shape = shapes.control,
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
    val shapes = StudyTrackerThemeTokens.shapes

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shapes.chip)
            .background(if (isSelected) palette.accentContainer else palette.interactive.copy(alpha = 0.45f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.hairline,
                shape = shapes.chip,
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
 * Maps a wall-clock `(hour, minute)` chosen in the inline wheel onto the exact logical minute offset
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
