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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.analytics.ChapterSchedulePlanner
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Input mode inside [ChapterScheduleSheet]: numbered generator or custom line-by-line syllabus list.
 */
enum class ChapterInputMode(val label: String) {
    QUICK_GENERATE("Quick Generate"),
    CUSTOM_LIST("Custom List"),
}

internal val CHAPTER_PREFIX_PRESETS: List<String> = listOf(
    "Chapter",
    "Unit",
    "Lecture",
    "Module",
)

private val QUICK_RANGE_PRESETS: List<Pair<Int, String>> = listOf(
    8 to "1–8",
    12 to "1–12",
    16 to "1–16",
    20 to "1–20",
)

private val QUICK_TARGET_OFFSETS_DAYS: List<Pair<Long, String>> = listOf(
    7L to "+7d",
    14L to "+14d",
    30L to "+30d",
    60L to "+60d",
)

private val REST_WEEKDAY_CHIPS: List<Triple<Int, String, String>> = listOf(
    Triple(1, "M", "Skip Mondays"),
    Triple(2, "T", "Skip Tuesdays"),
    Triple(3, "W", "Skip Wednesdays"),
    Triple(4, "T", "Skip Thursdays"),
    Triple(5, "F", "Skip Fridays"),
    Triple(6, "S", "Skip Saturdays"),
    Triple(7, "S", "Skip Sundays"),
)

private val PREVIEW_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
private val FULL_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault())

private const val MAX_PREVIEW_COLLAPSED_ITEMS = 10
private const val MAX_GENERATED_RANGE_COUNT = 120

private enum class ChapterDatePickerTarget {
    START,
    END,
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ChapterPlannerEntryPoint {
    fun repository(): StudyTrackerRepository
    fun clock(): MonotonicClock
}

@Composable
internal fun rememberChapterPlannerEntryPoint(): ChapterPlannerEntryPoint? {
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    return remember(context, isInspection) {
        if (isInspection) {
            null
        } else {
            runCatching {
                EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    ChapterPlannerEntryPoint::class.java,
                )
            }.getOrNull()
        }
    }
}

/**
 * Resolves the user's logical today [StudyDayKey] from the app clock + day-reset preferences,
 * falling back cleanly to system [LocalDate.now] in previews or tests.
 */
@Composable
internal fun rememberCurrentLogicalStudyDayKey(): StudyDayKey {
    val entryPoint = rememberChapterPlannerEntryPoint()
    var resolvedDayKey by remember {
        mutableStateOf(
            if (entryPoint != null) {
                val clock = entryPoint.clock()
                StudyDayKey.fromInstant(
                    instantUtcMs = clock.currentWallUtcMs(),
                    zoneId = clock.systemZoneId(),
                )
            } else {
                StudyDayKey.fromLocalDate(LocalDate.now())
            },
        )
    }

    LaunchedEffect(entryPoint) {
        if (entryPoint != null) {
            val prefs = runCatching { entryPoint.repository().preferences.first() }.getOrNull()
            if (prefs != null) {
                val clock = entryPoint.clock()
                resolvedDayKey = StudyDayKey.fromInstant(
                    instantUtcMs = clock.currentWallUtcMs(),
                    zoneId = clock.systemZoneId(),
                    dayResetMinutes = prefs.dayResetMinutes,
                )
            }
        }
    }

    return resolvedDayKey
}

/**
 * Pure JVM helper splitting pasted or typed multiline text into clean non-blank chapter titles.
 */
internal fun parseCustomChapterLines(rawText: String): List<String> =
    rawText
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toList()

/**
 * Combines already-added custom list items with any uncommitted lines sitting in the multiline
 * draft box so users can either paste & tap "Add to Schedule" directly OR manage individual items.
 */
internal fun resolveEffectiveCustomChapters(
    committedItems: List<String>,
    draftText: String,
): List<String> {
    val draftLines = parseCustomChapterLines(draftText)
    if (committedItems.isEmpty()) return draftLines
    if (draftLines.isEmpty()) return committedItems
    return buildList(committedItems.size + draftLines.size) {
        addAll(committedItems)
        addAll(draftLines)
    }
}

/**
 * Resolves the ordered chapter titles for the selected [ChapterInputMode].
 */
internal fun resolveChapterTitles(
    mode: ChapterInputMode,
    prefix: String,
    rangeStart: Int,
    rangeEnd: Int,
    customLines: List<String>,
): List<String> = when (mode) {
    ChapterInputMode.QUICK_GENERATE -> {
        if (rangeEnd < rangeStart) {
            emptyList()
        } else {
            val safeStart = rangeStart.coerceAtLeast(1)
            val safeEnd = rangeEnd.coerceAtMost(safeStart + MAX_GENERATED_RANGE_COUNT - 1)
            ChapterSchedulePlanner.generateNumberedChapters(
                prefix = prefix,
                start = safeStart,
                end = safeEnd,
            )
        }
    }

    ChapterInputMode.CUSTOM_LIST -> customLines.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
}

/**
 * Deterministic preview computation connecting sheet inputs directly to [ChapterSchedulePlanner.plan].
 */
internal fun computeChapterSchedulePreview(
    subjectId: String,
    mode: ChapterInputMode,
    prefix: String,
    rangeStart: Int,
    rangeEnd: Int,
    customLines: List<String>,
    startDayKey: StudyDayKey,
    targetDayKey: StudyDayKey,
    restWeekdaysMask: Int,
    existingSubTopics: List<SubTopic>,
    restDayKeys: Set<StudyDayKey> = emptySet(),
): List<PlannedChapterItem> {
    if (subjectId.isBlank()) return emptyList()
    val titles = resolveChapterTitles(
        mode = mode,
        prefix = prefix,
        rangeStart = rangeStart,
        rangeEnd = rangeEnd,
        customLines = customLines,
    )
    if (titles.isEmpty()) return emptyList()
    val existingSubTopicIds = buildMap(existingSubTopics.size) {
        for (st in existingSubTopics) {
            if (!st.isArchived && st.deletedAtMs == null) {
                putIfAbsent(st.name, st.id)
            }
        }
    }
    return ChapterSchedulePlanner.plan(
        subjectId = subjectId,
        chapterTitles = titles,
        startDayKey = startDayKey,
        targetDayKey = targetDayKey,
        restWeekdaysMask = RecurrenceMask.normalize(restWeekdaysMask),
        existingSubTopicIds = existingSubTopicIds,
        restDayKeys = restDayKeys,
    )
}

/**
 * Concise deterministic summary line for the preview header (e.g. `"12 items · 12 study days"`
 * or `"12 items · 6 study days · up to 2/day"`).
 */
internal fun formatChapterScheduleSummary(plannedItems: List<PlannedChapterItem>): String {
    if (plannedItems.isEmpty()) return "Add chapters above to preview"
    val itemCount = plannedItems.size
    val perDayCounts = LinkedHashMap<StudyDayKey, Int>()
    for (item in plannedItems) {
        perDayCounts[item.scheduledDayKey] = (perDayCounts[item.scheduledDayKey] ?: 0) + 1
    }
    val dayCount = perDayCounts.size
    val maxPerDay = perDayCounts.values.maxOrNull() ?: 0
    val itemWord = if (itemCount == 1) "item" else "items"
    val dayWord = if (dayCount == 1) "study day" else "study days"
    return if (maxPerDay > 1) {
        "$itemCount $itemWord · $dayCount $dayWord · up to $maxPerDay/day"
    } else {
        "$itemCount $itemWord · $dayCount $dayWord"
    }
}

/**
 * Non-blurred modal bottom sheet for deterministic Chapter / Unit syllabus scheduling.
 *
 * Spreads numbered or custom chapter lists evenly across non-rest study days between
 * Start Day and Target End Day via [ChapterSchedulePlanner.plan], then commits deduplicated
 * sub-topics and scheduled todos in a single Room transaction via
 * `repository.scheduleChapterTodos(subjectId, plannedItems)`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChapterScheduleSheet(
    subjects: List<Subject>,
    initialSubjectId: String,
    todayKey: StudyDayKey,
    initialTargetDayKey: StudyDayKey? = null,
    initialSubTopics: List<SubTopic> = emptyList(),
    dDayTitle: String? = null,
    onDismiss: () -> Unit,
    onScheduled: ((List<Todo>) -> Unit)? = null,
    scheduleAction: (suspend (subjectId: String, plannedItems: List<PlannedChapterItem>) -> List<Todo>)? = null,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()
    val entryPoint = rememberChapterPlannerEntryPoint()

    val fallbackSubjectId = subjects.firstOrNull { it.id == initialSubjectId }?.id
        ?: subjects.firstOrNull()?.id.orEmpty()

    var selectedSubjectId by rememberSaveable(initialSubjectId) {
        mutableStateOf(fallbackSubjectId)
    }
    var inputMode by rememberSaveable { mutableStateOf(ChapterInputMode.QUICK_GENERATE) }
    var prefix by rememberSaveable { mutableStateOf("Chapter") }
    var rangeStart by rememberSaveable { mutableIntStateOf(1) }
    var rangeEnd by rememberSaveable { mutableIntStateOf(12) }

    val customChapters = remember { mutableStateListOf<String>() }
    var customDraftText by rememberSaveable { mutableStateOf("") }
    var editingCustomIndex by remember { mutableIntStateOf(-1) }
    var editingCustomText by remember { mutableStateOf("") }

    val defaultEndKey = remember(todayKey, initialTargetDayKey) {
        val candidate = initialTargetDayKey ?: todayKey.plusDays(13)
        if (candidate < todayKey) todayKey else candidate
    }
    var startDayKeyInt by rememberSaveable(todayKey.value) { mutableIntStateOf(todayKey.value) }
    var targetDayKeyInt by rememberSaveable(defaultEndKey.value) { mutableIntStateOf(defaultEndKey.value) }
    var restWeekdaysMask by rememberSaveable { mutableIntStateOf(RecurrenceMask.NONE) }

    var activeDatePicker by remember { mutableStateOf<ChapterDatePickerTarget?>(null) }
    var showAllPreviewItems by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val startDayKey = StudyDayKey(startDayKeyInt)
    val targetDayKey = StudyDayKey(targetDayKeyInt).let { if (it < startDayKey) startDayKey else it }

    // Observe existing sub-topics & ad-hoc rest days for accurate sub-topic linking and rest skipping.
    var observedSubTopics by remember(selectedSubjectId, initialSubTopics) {
        mutableStateOf(initialSubTopics.filter { it.subjectId == selectedSubjectId })
    }
    var observedRestDayKeys by remember { mutableStateOf<Set<StudyDayKey>>(emptySet()) }

    LaunchedEffect(entryPoint, selectedSubjectId) {
        if (entryPoint != null && selectedSubjectId.isNotBlank()) {
            runCatching {
                entryPoint.repository().observeSubTopicsForSubject(selectedSubjectId).collect { list ->
                    observedSubTopics = list
                }
            }
        }
    }

    LaunchedEffect(entryPoint, startDayKey, targetDayKey) {
        if (entryPoint != null) {
            runCatching {
                entryPoint.repository().observeRestDaysInRange(startDayKey, targetDayKey).collect { list ->
                    observedRestDayKeys = list.mapTo(HashSet(list.size)) { it.studyDayKey }
                }
            }
        }
    }

    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId }
    val selectedSlot = StudyTrackerThemeTokens.subjectColorFor(selectedSubject?.colorSlotIndex ?: 0)
    val effectiveCustomLines = remember(customChapters.toList(), customDraftText) {
        resolveEffectiveCustomChapters(customChapters.toList(), customDraftText)
    }

    val plannedItems = remember(
        selectedSubjectId,
        inputMode,
        prefix,
        rangeStart,
        rangeEnd,
        effectiveCustomLines,
        startDayKey,
        targetDayKey,
        restWeekdaysMask,
        observedSubTopics,
        observedRestDayKeys,
    ) {
        computeChapterSchedulePreview(
            subjectId = selectedSubjectId,
            mode = inputMode,
            prefix = prefix,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            customLines = effectiveCustomLines,
            startDayKey = startDayKey,
            targetDayKey = targetDayKey,
            restWeekdaysMask = restWeekdaysMask,
            existingSubTopics = observedSubTopics,
            restDayKeys = observedRestDayKeys,
        )
    }

    val summaryText = remember(plannedItems) { formatChapterScheduleSummary(plannedItems) }
    val canSubmit = selectedSubjectId.isNotBlank() && plannedItems.isNotEmpty() && !isSubmitting

    fun addDraftLinesToCustomList() {
        val parsed = parseCustomChapterLines(customDraftText)
        if (parsed.isEmpty()) return
        haptic.subtleTap()
        customChapters.addAll(parsed)
        customDraftText = ""
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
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
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Plan Chapters / Units",
                    style = typography.headline,
                    color = palette.inkPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(selectedSlot.accent),
                    )
                    val subtitle = buildString {
                        append(selectedSubject?.name ?: "Select Subject")
                        if (!dDayTitle.isNullOrBlank()) {
                            append(" · ")
                            append(dDayTitle)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Optional Subject Selector when opened from a multi-subject or all-subject D-Day Goal
            if (subjects.size > 1) {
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
                        subjects.forEach { subj ->
                            val isSelected = subj.id == selectedSubjectId
                            val slot = StudyTrackerThemeTokens.subjectColorFor(subj.colorSlotIndex)
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(shapes.control)
                                    .background(
                                        if (isSelected) slot.container else palette.interactive.copy(alpha = 0.50f),
                                    )
                                    .border(
                                        width = if (isSelected) 1.dp else 0.5.dp,
                                        color = if (isSelected) slot.accent else palette.hairline,
                                        shape = shapes.control,
                                    )
                                    .tactilePressScale(pressedScale = 0.96f)
                                    .semantics { selected = isSelected }
                                    .clickable(role = Role.RadioButton) {
                                        if (selectedSubjectId != subj.id) {
                                            selectedSubjectId = subj.id
                                            haptic.modeDetent()
                                        }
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
                                    text = subj.name,
                                    style = typography.label,
                                    color = if (isSelected) slot.onContainer else palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Input Mode Switcher: Quick Generate | Custom List
            SegmentedPillBar(
                options = ChapterInputMode.entries,
                selectedOption = inputMode,
                onOptionSelected = { mode ->
                    inputMode = mode
                    errorMessage = null
                },
                labelProvider = { it.label },
            )

            // Mode Content
            when (inputMode) {
                ChapterInputMode.QUICK_GENERATE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Label Prefix Presets + Custom Prefix Input
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Label Prefix",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CHAPTER_PREFIX_PRESETS.forEach { preset ->
                                    val isSelected = prefix.trim().equals(preset, ignoreCase = true)
                                    ChapterChoiceChip(
                                        label = preset,
                                        isSelected = isSelected,
                                        accentContainer = selectedSlot.container,
                                        accentBorder = selectedSlot.accent,
                                        accentText = selectedSlot.onContainer,
                                        onClick = {
                                            prefix = preset
                                            haptic.modeDetent()
                                        },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = prefix,
                                onValueChange = { if (it.length <= 28) prefix = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Custom prefix", style = typography.bodyCompact) },
                                placeholder = {
                                    Text(
                                        text = "Chapter, Unit, Week, Problem Set...",
                                        style = typography.body,
                                        color = palette.inkTertiary,
                                    )
                                },
                                singleLine = true,
                                shape = shapes.control,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = selectedSlot.accent,
                                    unfocusedBorderColor = palette.hairline,
                                    focusedTextColor = palette.inkPrimary,
                                    unfocusedTextColor = palette.inkPrimary,
                                    focusedLabelColor = selectedSlot.onContainer,
                                    unfocusedLabelColor = palette.inkSecondary,
                                    cursorColor = selectedSlot.accent,
                                ),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done,
                                ),
                            )
                        }

                        // Number Range Controls (Start .. End)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Range",
                                    style = typography.title,
                                    color = palette.inkPrimary,
                                )
                                val count = (rangeEnd - rangeStart + 1).coerceAtLeast(0)
                                Text(
                                    text = "$count ${if (count == 1) "item" else "items"}",
                                    style = typography.bodyCompact,
                                    color = selectedSlot.onContainer,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                NumberStepperBox(
                                    label = "From",
                                    value = rangeStart,
                                    canDecrement = rangeStart > 1,
                                    canIncrement = rangeStart < rangeEnd,
                                    onDecrement = {
                                        haptic.modeDetent()
                                        rangeStart = (rangeStart - 1).coerceAtLeast(1)
                                    },
                                    onIncrement = {
                                        haptic.modeDetent()
                                        rangeStart = (rangeStart + 1).coerceAtMost(rangeEnd)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                NumberStepperBox(
                                    label = "To",
                                    value = rangeEnd,
                                    canDecrement = rangeEnd > rangeStart,
                                    canIncrement = rangeEnd < rangeStart + MAX_GENERATED_RANGE_COUNT - 1,
                                    onDecrement = {
                                        haptic.modeDetent()
                                        rangeEnd = (rangeEnd - 1).coerceAtLeast(rangeStart)
                                    },
                                    onIncrement = {
                                        haptic.modeDetent()
                                        rangeEnd = (rangeEnd + 1)
                                            .coerceAtMost(rangeStart + MAX_GENERATED_RANGE_COUNT - 1)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                QUICK_RANGE_PRESETS.forEach { (presetEnd, label) ->
                                    val isSelected = rangeStart == 1 && rangeEnd == presetEnd
                                    ChapterChoiceChip(
                                        label = label,
                                        isSelected = isSelected,
                                        accentContainer = selectedSlot.container,
                                        accentBorder = selectedSlot.accent,
                                        accentText = selectedSlot.onContainer,
                                        onClick = {
                                            rangeStart = 1
                                            rangeEnd = presetEnd
                                            haptic.modeDetent()
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                ChapterInputMode.CUSTOM_LIST -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Chapter / Unit List",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = "Paste or type one chapter per line. Add to reorder/edit individually, or schedule directly.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )

                        OutlinedTextField(
                            value = customDraftText,
                            onValueChange = { if (it.length <= 4_000) customDraftText = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = {
                                Text(
                                    text = "Chapter 1: Foundations\nChapter 2: Kinematics\nChapter 3: Dynamics",
                                    style = typography.body,
                                    color = palette.inkTertiary,
                                )
                            },
                            minLines = 3,
                            maxLines = 6,
                            shape = shapes.control,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = selectedSlot.accent,
                                unfocusedBorderColor = palette.hairline,
                                focusedTextColor = palette.inkPrimary,
                                unfocusedTextColor = palette.inkPrimary,
                                cursorColor = selectedSlot.accent,
                            ),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                            ),
                        )

                        val pendingLineCount = remember(customDraftText) {
                            parseCustomChapterLines(customDraftText).size
                        }
                        if (pendingLineCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(shapes.chip)
                                        .background(selectedSlot.container)
                                        .border(0.5.dp, selectedSlot.accent, shapes.chip)
                                        .tactilePressScale(pressedScale = 0.96f)
                                        .clickable(role = Role.Button) { addDraftLinesToCustomList() }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = selectedSlot.onContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Add $pendingLineCount ${if (pendingLineCount == 1) "line" else "lines"} to list",
                                            style = typography.label,
                                            color = selectedSlot.onContainer,
                                        )
                                    }
                                }
                            }
                        }

                        if (customChapters.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shapes.card)
                                    .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                                    .border(0.5.dp, palette.hairline, shapes.card)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                customChapters.forEachIndexed { idx, chapterTitle ->
                                    val isEditingThis = editingCustomIndex == idx
                                    if (isEditingThis) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            OutlinedTextField(
                                                value = editingCustomText,
                                                onValueChange = { if (it.length <= 120) editingCustomText = it },
                                                modifier = Modifier.weight(1f),
                                                singleLine = true,
                                                shape = shapes.control,
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = selectedSlot.accent,
                                                    unfocusedBorderColor = palette.hairline,
                                                    focusedTextColor = palette.inkPrimary,
                                                    unfocusedTextColor = palette.inkPrimary,
                                                ),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(
                                                    onDone = {
                                                        val trimmed = editingCustomText.trim()
                                                        if (trimmed.isNotEmpty() && idx in customChapters.indices) {
                                                            customChapters[idx] = trimmed
                                                        }
                                                        editingCustomIndex = -1
                                                    },
                                                ),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .clickable(role = Role.Button) {
                                                        val trimmed = editingCustomText.trim()
                                                        if (trimmed.isNotEmpty() && idx in customChapters.indices) {
                                                            customChapters[idx] = trimmed
                                                        }
                                                        editingCustomIndex = -1
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Save chapter title",
                                                    tint = selectedSlot.accent,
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
                                            Text(
                                                text = "${idx + 1}.",
                                                style = typography.caption,
                                                color = palette.inkTertiary,
                                            )
                                            Text(
                                                text = chapterTitle,
                                                style = typography.body,
                                                color = palette.inkPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .clickable(role = Role.Button) {
                                                        haptic.subtleTap()
                                                        editingCustomIndex = idx
                                                        editingCustomText = chapterTitle
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = "Edit $chapterTitle",
                                                    tint = palette.inkSecondary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .clickable(role = Role.Button) {
                                                        haptic.subtleTap()
                                                        if (idx in customChapters.indices) {
                                                            customChapters.removeAt(idx)
                                                        }
                                                        if (editingCustomIndex == idx) {
                                                            editingCustomIndex = -1
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Remove $chapterTitle",
                                                    tint = palette.inkTertiary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (idx < customChapters.lastIndex) {
                                        HairlineDivider(startIndent = 16.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HairlineDivider()

            // Schedule Date Window (Start Day & Target End Day)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Study Window",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                DateSelectorRow(
                    label = "Start Day",
                    formattedDate = if (startDayKey == todayKey) {
                        "Today · ${startDayKey.toLocalDate().format(PREVIEW_DATE_FORMAT)}"
                    } else {
                        startDayKey.toLocalDate().format(FULL_DATE_FORMAT)
                    },
                    accentColor = selectedSlot.accent,
                    onClick = {
                        haptic.subtleTap()
                        activeDatePicker = ChapterDatePickerTarget.START
                    },
                )

                DateSelectorRow(
                    label = "Target End Day",
                    formattedDate = targetDayKey.toLocalDate().format(FULL_DATE_FORMAT),
                    accentColor = selectedSlot.accent,
                    onClick = {
                        haptic.subtleTap()
                        activeDatePicker = ChapterDatePickerTarget.END
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QUICK_TARGET_OFFSETS_DAYS.forEach { (daysOffset, label) ->
                        val candidate = startDayKey.plusDays(daysOffset)
                        val isSelected = targetDayKey == candidate
                        ChapterChoiceChip(
                            label = label,
                            isSelected = isSelected,
                            accentContainer = selectedSlot.container,
                            accentBorder = selectedSlot.accent,
                            accentText = selectedSlot.onContainer,
                            onClick = {
                                targetDayKeyInt = candidate.value
                                haptic.modeDetent()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Rest Weekdays Skip Selector (RecurrenceMask)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Skip Rest Weekdays",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (restWeekdaysMask == RecurrenceMask.NONE) {
                            "Study every day"
                        } else {
                            "Skip ${RecurrenceMask.labelSummary(restWeekdaysMask)}"
                        },
                        style = typography.bodyCompact,
                        color = if (restWeekdaysMask != RecurrenceMask.NONE) {
                            selectedSlot.onContainer
                        } else {
                            palette.inkSecondary
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    REST_WEEKDAY_CHIPS.forEach { (isoDay, shortLetter, desc) ->
                        val isSkipped = RecurrenceMask.isScheduledForIsoWeekday(restWeekdaysMask, isoDay)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSkipped) selectedSlot.accent else palette.interactive.copy(alpha = 0.55f),
                                )
                                .border(
                                    width = if (isSkipped) 0.dp else 0.5.dp,
                                    color = if (isSkipped) selectedSlot.accent else palette.hairline,
                                    shape = CircleShape,
                                )
                                .tactilePressScale(pressedScale = 0.92f)
                                .semantics {
                                    selected = isSkipped
                                    contentDescription = desc
                                }
                                .clickable(role = Role.Checkbox) {
                                    restWeekdaysMask = RecurrenceMask.toggleWeekday(restWeekdaysMask, isoDay)
                                    haptic.subtleTap()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = shortLetter,
                                style = typography.label,
                                color = if (isSkipped) {
                                    if (palette.isDark) palette.pureOledBlack else palette.raised
                                } else {
                                    palette.inkSecondary
                                },
                            )
                        }
                    }
                }
            }

            HairlineDivider()

            // Live Deterministic Preview List
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Schedule Preview",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = summaryText,
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (plannedItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                            .border(0.5.dp, palette.hairline, shapes.card)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Enter at least one chapter or unit to preview your deterministic study schedule.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                } else {
                    val visibleItems = if (showAllPreviewItems || plannedItems.size <= MAX_PREVIEW_COLLAPSED_ITEMS) {
                        plannedItems
                    } else {
                        plannedItems.take(MAX_PREVIEW_COLLAPSED_ITEMS)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                            .border(0.5.dp, palette.hairline, shapes.card)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        visibleItems.forEachIndexed { idx, item ->
                            val dateStr = remember(item.scheduledDayKey) {
                                item.scheduledDayKey.toLocalDate().format(PREVIEW_DATE_FORMAT)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 40.dp)
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(selectedSlot.accent.copy(alpha = 0.85f)),
                                )
                                Text(
                                    text = item.title,
                                    style = typography.body,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = dateStr,
                                    style = typography.caption.copy(fontFeatureSettings = "tnum, lnum"),
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            if (idx < visibleItems.lastIndex) {
                                HairlineDivider(startIndent = 16.dp)
                            }
                        }

                        if (plannedItems.size > MAX_PREVIEW_COLLAPSED_ITEMS) {
                            HairlineDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        showAllPreviewItems = !showAllPreviewItems
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (showAllPreviewItems) {
                                        "Show fewer"
                                    } else {
                                        "Show all ${plannedItems.size} scheduled items"
                                    },
                                    style = typography.label,
                                    color = palette.accent,
                                )
                            }
                        }
                    }
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = typography.bodyCompact,
                    color = palette.danger,
                )
            }

            // 1-tap Primary CTA: Add to Schedule
            Button(
                onClick = {
                    if (!canSubmit) return@Button
                    isSubmitting = true
                    errorMessage = null
                    coroutineScope.launch {
                        val action = scheduleAction ?: entryPoint?.repository()?.let { repo ->
                            { sid: String, items: List<PlannedChapterItem> ->
                                repo.scheduleChapterTodos(sid, items)
                            }
                        }
                        if (action == null) {
                            isSubmitting = false
                            onDismiss()
                            return@launch
                        }
                        runCatching {
                            action(selectedSubjectId, plannedItems)
                        }.onSuccess { createdTodos ->
                            haptic.goalReached()
                            onScheduled?.invoke(createdTodos)
                            isSubmitting = false
                            onDismiss()
                        }.onFailure { err ->
                            haptic.actionRejected()
                            errorMessage = err.message ?: "Unable to save chapter schedule"
                            isSubmitting = false
                        }
                    }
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
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSubmitting) {
                        "Scheduling..."
                    } else if (plannedItems.isNotEmpty()) {
                        "Add ${plannedItems.size} to Schedule"
                    } else {
                        "Add to Schedule"
                    },
                    style = typography.label,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    val currentPicker = activeDatePicker
    if (currentPicker != null) {
        val initialKey = if (currentPicker == ChapterDatePickerTarget.START) startDayKey else targetDayKey
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = studyDayKeyToUtcPickerMillis(initialKey),
        )
        DatePickerDialog(
            onDismissRequest = { activeDatePicker = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = utcPickerMillisToStudyDayKey(millis)
                            if (currentPicker == ChapterDatePickerTarget.START) {
                                startDayKeyInt = picked.value
                                if (targetDayKeyInt < picked.value) {
                                    targetDayKeyInt = picked.value
                                }
                            } else {
                                targetDayKeyInt = if (picked < startDayKey) startDayKey.value else picked.value
                            }
                            haptic.modeDetent()
                        }
                        activeDatePicker = null
                    },
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDatePicker = null }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun DateSelectorRow(
    label: String,
    formattedDate: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shapes.control)
            .background(palette.interactive.copy(alpha = 0.50f))
            .border(0.5.dp, palette.hairline, shapes.control)
            .tactilePressScale(pressedScale = 0.985f)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = typography.caption,
                    color = palette.inkSecondary,
                )
                Text(
                    text = formattedDate,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "Change",
            style = typography.label,
            color = palette.accent,
        )
    }
}

@Composable
private fun NumberStepperBox(
    label: String,
    value: Int,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shapes.control)
            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
            .border(0.5.dp, palette.hairline, shapes.control)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .tactilePressScale(pressedScale = 0.90f, enabled = canDecrement)
                .semantics { contentDescription = "Decrease $label" }
                .clickable(enabled = canDecrement, role = Role.Button, onClick = onDecrement),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = null,
                tint = if (canDecrement) palette.inkPrimary else palette.inkTertiary.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = typography.caption,
                color = palette.inkTertiary,
            )
            Text(
                text = value.toString(),
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
            )
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .tactilePressScale(pressedScale = 0.90f, enabled = canIncrement)
                .semantics { contentDescription = "Increase $label" }
                .clickable(enabled = canIncrement, role = Role.Button, onClick = onIncrement),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = if (canIncrement) palette.inkPrimary else palette.inkTertiary.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ChapterChoiceChip(
    label: String,
    isSelected: Boolean,
    accentContainer: androidx.compose.ui.graphics.Color,
    accentBorder: androidx.compose.ui.graphics.Color,
    accentText: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shapes.chip)
            .background(if (isSelected) accentContainer else palette.interactive.copy(alpha = 0.50f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) accentBorder else palette.hairline,
                shape = shapes.chip,
            )
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = typography.label,
            color = if (isSelected) accentText else palette.inkSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
