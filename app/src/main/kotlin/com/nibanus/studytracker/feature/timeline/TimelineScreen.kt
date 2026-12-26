package com.nibanus.studytracker.feature.timeline

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.TenMinuteCell
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.timer.MonotonicClock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val TIMELINE_HEADER_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private val SESSION_CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private data class CellInspectorRequest(
    val cell: TenMinuteCell,
    val sessions: List<TimelineSessionItem>,
)

/**
 * 24-Hour Timeline & Manual Session Editor root screen.
 *
 * Preserves the exact public signature invoked by `MainShell.kt` (`uiState`, `bottomContentPadding`,
 * `modifier`) while binding cleanly to the activity-scoped [TimelineViewModel].
 */
@Composable
fun TimelineScreen(
    uiState: TimelineUiState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: TimelineViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticEngine.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel.events) {
        viewModel.events.collect { event ->
            when (event) {
                is TimelineUiEvent.UndoDeleteEvent -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = "Session deleted · ${event.subjectName}",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        haptic.subtleTap()
                        viewModel.undoDeleteSession(event.sessionId)
                    }
                }
                is TimelineUiEvent.SessionRestoredEvent -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = "Restored ${event.subjectName}",
                        duration = SnackbarDuration.Short,
                    )
                }
                is TimelineUiEvent.SessionSavedEvent -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short,
                    )
                }
                is TimelineUiEvent.ActionErrorEvent -> {
                    haptic.actionRejected()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short,
                    )
                }
            }
        }
    }

    TimelineScreenContent(
        uiState = uiState,
        clock = viewModel.clock,
        bottomContentPadding = bottomContentPadding,
        snackbarHostState = snackbarHostState,
        onPreviousDay = viewModel::previousDay,
        onNextDay = viewModel::nextDay,
        onJumpToToday = viewModel::jumpToToday,
        onSelectViewMode = viewModel::setViewMode,
        onAddManualSession = viewModel::addManualSession,
        onEditSession = viewModel::editSession,
        onSplitSession = viewModel::splitSession,
        onDeleteSession = viewModel::deleteSession,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimelineScreenContent(
    uiState: TimelineUiState,
    clock: MonotonicClock,
    bottomContentPadding: Dp,
    snackbarHostState: SnackbarHostState,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onJumpToToday: () -> Unit,
    onSelectViewMode: (TimelineViewMode) -> Unit,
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
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current

    val listState = rememberLazyListState()

    var editorMode by remember { mutableStateOf<SessionEditorMode?>(null) }
    var selectedGridCell by remember(uiState.selectedDayKey, uiState.viewMode) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    var cellInspectorRequest by remember { mutableStateOf<CellInspectorRequest?>(null) }

    // Smart Auto-Scroll on open / day switch in Continuous mode: lands directly on the user's
    // first study block (-45m) or (now - 2h) on Today instead of empty 00:00 night hours!
    LaunchedEffect(
        uiState.selectedDayKey,
        uiState.viewMode,
        uiState.isLoaded,
        uiState.dayLayout.blocks.isNotEmpty(),
    ) {
        if (!uiState.isLoaded || uiState.viewMode != TimelineViewMode.CONTINUOUS) return@LaunchedEffect
        if (uiState.dayLayout.blocks.isEmpty()) return@LaunchedEffect

        val targetMinute = computeSmartTimelineTargetMinute(
            dayLayout = uiState.dayLayout,
            isViewingToday = uiState.isViewingToday,
            nowUtcMs = clock.currentWallUtcMs(),
        )
        if (targetMinute > 15f) {
            val offsetPx = with(density) {
                val subHeaderApproxDp = 58f
                val targetDp = subHeaderApproxDp + TIMELINE_TOP_PADDING_DP +
                    (targetMinute / 60f) * DEFAULT_TIMELINE_HOUR_HEIGHT_DP
                targetDp.dp.toPx().roundToInt()
            }
            if (reducedMotion) {
                listState.scrollToItem(index = 2, scrollOffset = offsetPx)
            } else {
                listState.animateScrollToItem(index = 2, scrollOffset = offsetPx)
            }
        }
    }

    val sessionsById = remember(uiState.sessions) {
        uiState.sessions.associateBy { it.session.id }
    }

    val formattedDate = remember(uiState.selectedDayKey) {
        uiState.selectedDayKey.toLocalDate().format(TIMELINE_HEADER_DATE_FORMAT)
    }

    fun openSessionEditorById(sessionId: String) {
        val target = sessionsById[sessionId]?.details ?: return
        editorMode = SessionEditorMode.EditExisting(target)
    }

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenHorizontal.coerceAtLeast(20.dp),
                end = spacing.screenHorizontal.coerceAtLeast(20.dp),
                top = 16.dp,
                bottom = bottomContentPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // 1. Airy Header: Title + Rest Day badge + "+ Log", Date Stepper (with swipe nav), Daily Total (tnum)
            item(key = "timeline_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Timeline",
                                style = typography.headline,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (uiState.isRestDay) {
                                RestDayBadge()
                            }
                        }

                        // Compact "+ Log" button (>= 48.dp touch target)
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(vertical = 4.dp)
                                .clip(shapes.control)
                                .background(palette.accentContainer)
                                .border(0.5.dp, palette.accent.copy(alpha = 0.35f), shapes.control)
                                .tactilePressScale(pressedScale = 0.95f)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Log manual study session",
                                ) {
                                    haptic.subtleTap()
                                    editorMode = SessionEditorMode.AddManual
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Log",
                                style = typography.label,
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }

                    // < Date > Navigation Row + one-handed horizontal swipe + "Today" jump chip
                    val swipeThresholdPx = with(density) { 48.dp.toPx() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(uiState.canNavigateNext) {
                                var totalDragX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { totalDragX = 0f },
                                    onHorizontalDrag = { _, dragAmount ->
                                        totalDragX += dragAmount
                                    },
                                    onDragEnd = {
                                        when {
                                            totalDragX > swipeThresholdPx -> {
                                                haptic.subtleTap()
                                                onPreviousDay()
                                            }
                                            totalDragX < -swipeThresholdPx -> {
                                                if (uiState.canNavigateNext) {
                                                    haptic.subtleTap()
                                                    onNextDay()
                                                } else {
                                                    haptic.actionRejected()
                                                }
                                            }
                                        }
                                    },
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DayStepperIconButton(
                                icon = Icons.Rounded.ChevronLeft,
                                contentDescription = "Previous day",
                                enabled = true,
                                onClick = {
                                    haptic.subtleTap()
                                    onPreviousDay()
                                },
                            )

                            Text(
                                text = if (uiState.isViewingToday) "Today · $formattedDate" else formattedDate,
                                style = typography.title,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(horizontal = 6.dp),
                            )

                            DayStepperIconButton(
                                icon = Icons.Rounded.ChevronRight,
                                contentDescription = "Next day",
                                enabled = uiState.canNavigateNext,
                                onClick = {
                                    if (uiState.canNavigateNext) {
                                        haptic.subtleTap()
                                        onNextDay()
                                    } else {
                                        haptic.actionRejected()
                                    }
                                },
                            )
                        }

                        if (!uiState.isViewingToday) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(vertical = 6.dp)
                                    .clip(shapes.chip)
                                    .background(palette.elevated)
                                    .border(0.5.dp, palette.hairline, shapes.chip)
                                    .tactilePressScale(pressedScale = 0.95f)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Jump to today",
                                    ) {
                                        haptic.subtleTap()
                                        onJumpToToday()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Today",
                                    style = typography.label,
                                    color = palette.accent,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Editorial Daily Telemetry Strip (tnum total + session count + optional day-reset note)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = DurationFormatter.formatHhMmSs(uiState.totalActiveMs),
                            style = typography.metric,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val sessionLabel = when (uiState.sessionCount) {
                                0 -> "No sessions"
                                1 -> "1 session"
                                else -> "${uiState.sessionCount} sessions"
                            }
                            Text(
                                text = sessionLabel,
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                                maxLines = 1,
                            )
                            if (uiState.preferences.dayResetMinutes > 0) {
                                Text(
                                    text = "Resets ${formatMinutesAsClock(uiState.preferences.dayResetMinutes)}",
                                    style = typography.caption,
                                    color = palette.inkTertiary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Dual-Mode SegmentedPillBar (Timeline | 10-Min Grid)
            item(key = "timeline_mode_selector") {
                SegmentedPillBar(
                    options = TimelineViewMode.entries,
                    selectedOption = uiState.viewMode,
                    onOptionSelected = onSelectViewMode,
                    labelProvider = { it.label },
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }

            // 3. Active Visualization (Continuous 24h Canvas or 24×6 10-Minute Proportional Grid)
            item(key = "timeline_visualization") {
                val fadeDuration = if (reducedMotion) 120 else 180
                AnimatedContent(
                    targetState = uiState.viewMode,
                    transitionSpec = {
                        fadeIn(tween(fadeDuration, easing = StudyTrackerMotion.DecelerateEasing)) togetherWith
                            fadeOut(tween(fadeDuration - 30, easing = StudyTrackerMotion.DecelerateEasing))
                    },
                    label = "timelineViewModeCrossfade",
                ) { mode ->
                    when (mode) {
                        TimelineViewMode.CONTINUOUS -> ContinuousTimelineCanvas(
                            dayLayout = uiState.dayLayout,
                            isViewingToday = uiState.isViewingToday,
                            subjectsById = uiState.subjectsById,
                            activeSubTopics = uiState.activeSubTopics,
                            activeTags = uiState.activeTags,
                            clock = clock,
                            onBlockClick = { sessionId -> openSessionEditorById(sessionId) },
                            onAddManualSession = { editorMode = SessionEditorMode.AddManual },
                        )

                        TimelineViewMode.TEN_MINUTE_GRID -> TenMinuteGridView(
                            grid = uiState.tenMinuteGrid,
                            subjectsById = uiState.subjectsById,
                            subjectSummaries = uiState.subjectSummaries,
                            selectedCell = selectedGridCell,
                            onCellTapped = { cell ->
                                selectedGridCell = cell.logicalHourIndex to cell.slotIndex
                                val matching = cell.slices
                                    .map { it.sessionId }
                                    .distinct()
                                    .mapNotNull { sessionsById[it] }
                                when (matching.size) {
                                    0 -> Unit
                                    1 -> editorMode = SessionEditorMode.EditExisting(matching.first().details)
                                    else -> cellInspectorRequest = CellInspectorRequest(cell = cell, sessions = matching)
                                }
                            },
                            onAddManualSession = { editorMode = SessionEditorMode.AddManual },
                            isViewingToday = uiState.isViewingToday,
                            clock = clock,
                        )
                    }
                }
            }

            // 4. Clean Session Log List / Summary Footer inside grouped card
            if (uiState.sessions.isNotEmpty()) {
                item(key = "timeline_sessions_section") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Sessions",
                                style = typography.title,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "Tap to edit or split",
                                style = typography.caption,
                                color = palette.inkTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shapes.card)
                                .background(palette.raised)
                                .border(0.5.dp, palette.hairline, shapes.card)
                                .padding(vertical = 4.dp),
                        ) {
                            uiState.sessions.forEachIndexed { index, item ->
                                TimelineSessionRow(
                                    item = item,
                                    onClick = {
                                        haptic.subtleTap()
                                        editorMode = SessionEditorMode.EditExisting(item.details)
                                    },
                                )
                                if (index < uiState.sessions.lastIndex) {
                                    HairlineDivider(startIndent = 42.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Local SnackbarHost positioned cleanly above MainShell's Capsule & NavBar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottomContentPadding + 8.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = palette.interactive,
                contentColor = palette.inkPrimary,
                actionColor = palette.accent,
                shape = shapes.control,
            )
        }
    }

    // Multi-session 10-minute cell inspector sheet (non-blurred)
    val inspector = cellInspectorRequest
    if (inspector != null) {
        val inspectorSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val cellWindowTitle = remember(inspector.cell) {
            val startMin = inspector.cell.startMinuteOffset
            val endMin = (startMin + 10) % 60
            val endHour = if (startMin + 10 >= 60) (inspector.cell.wallClockHour + 1) % 24 else inspector.cell.wallClockHour
            "%02d:%02d – %02d:%02d".format(
                Locale.US,
                inspector.cell.wallClockHour,
                startMin,
                endHour,
                endMin,
            )
        }

        ModalBottomSheet(
            onDismissRequest = {
                cellInspectorRequest = null
                selectedGridCell = null
            },
            sheetState = inspectorSheetState,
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = cellWindowTitle,
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${inspector.sessions.size} sessions",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                        maxLines = 1,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.70f))
                        .border(0.5.dp, palette.hairline, shapes.card),
                ) {
                    inspector.sessions.forEachIndexed { idx, item ->
                        TimelineSessionRow(
                            item = item,
                            onClick = {
                                haptic.subtleTap()
                                cellInspectorRequest = null
                                editorMode = SessionEditorMode.EditExisting(item.details)
                            },
                        )
                        if (idx < inspector.sessions.lastIndex) {
                            HairlineDivider(startIndent = 38.dp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    // Add / Edit / Split Manual Session Editor Sheet (non-blurred)
    val activeEditorMode = editorMode
    if (activeEditorMode != null) {
        SessionEditorSheet(
            mode = activeEditorMode,
            selectedDayKey = uiState.selectedDayKey,
            dayResetMinutes = uiState.preferences.dayResetMinutes,
            zoneId = clock.systemZoneId(),
            nowUtcMs = clock.currentWallUtcMs(),
            subjects = uiState.activeSubjects,
            allSubjectsById = uiState.subjectsById,
            activeSubTopics = uiState.activeSubTopics,
            activeTags = uiState.activeTags,
            onDismiss = {
                editorMode = null
                selectedGridCell = null
            },
            onAddManualSession = onAddManualSession,
            onEditSession = onEditSession,
            onSplitSession = onSplitSession,
            onDeleteSession = onDeleteSession,
        )
    }
}

@Composable
private fun RestDayBadge() {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .clip(shapes.chip)
            .background(palette.positive.copy(alpha = if (palette.isDark) 0.16f else 0.12f))
            .border(0.5.dp, palette.positive.copy(alpha = 0.35f), shapes.chip)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Hotel,
            contentDescription = null,
            tint = palette.positive,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = "Rest Day",
            style = typography.caption,
            color = palette.positive,
        )
    }
}

@Composable
private fun DayStepperIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .tactilePressScale(pressedScale = 0.90f, enabled = enabled)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.elevated)
                .border(0.5.dp, palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) palette.inkPrimary else palette.inkTertiary.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TimelineSessionRow(
    item: TimelineSessionItem,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val slot = StudyTrackerThemeTokens.subjectColorFor(item.colorSlotIndex)
    val session = item.session

    val timeRangeText = remember(session.startUtcMs, session.endUtcMs, session.timezoneId) {
        val zone = runCatching { ZoneId.of(session.timezoneId) }.getOrElse { ZoneId.systemDefault() }
        val start = Instant.ofEpochMilli(session.startUtcMs).atZone(zone).format(SESSION_CLOCK_FORMAT)
        val end = Instant.ofEpochMilli(session.endUtcMs).atZone(zone).format(SESSION_CLOCK_FORMAT)
        "$start – $end"
    }

    val modeLabel = if (session.isManualEntry) {
        "Manual"
    } else {
        when (session.timerMode) {
            TimerMode.STOPWATCH -> "Stopwatch"
            TimerMode.POMODORO -> "Pomodoro"
            TimerMode.COUNTDOWN -> "Countdown"
            TimerMode.FLOWMODORO -> "Flowmodoro"
        }
    }

    val stackDurationBelow = LocalDensity.current.fontScale >= 1.4f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = "Edit or split ${item.subjectName} session",
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(slot.accent),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.subjectName,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = if (stackDurationBelow) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )

            val metaLine = buildString {
                append(timeRangeText)
                append(" · ")
                append(modeLabel)
                if (session.pauseCount > 0) {
                    append(" · ")
                    append(if (session.pauseCount == 1) "1 pause" else "${session.pauseCount} pauses")
                }
            }
            Text(
                text = metaLine,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = if (stackDurationBelow) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )

            val taxonomyLine = remember(item.subTopicName, item.tagNames, session.note) {
                listOfNotNull(
                    item.subTopicName,
                    item.tagNames.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" },
                    session.note?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
            }
            if (taxonomyLine.isNotEmpty()) {
                Text(
                    text = taxonomyLine,
                    style = typography.caption,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (stackDurationBelow) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = DurationFormatter.formatHhMmSs(session.activeDurationMs),
                        style = typography.capsuleTimer,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (session.overtimeMs > 0L) {
                        Text(
                            text = "+${DurationFormatter.formatCompact(session.overtimeMs)} OT",
                            style = typography.caption,
                            color = palette.warning,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (!stackDurationBelow) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = DurationFormatter.formatHhMmSs(session.activeDurationMs),
                    style = typography.capsuleTimer,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
                if (session.overtimeMs > 0L) {
                    Text(
                        text = "+${DurationFormatter.formatCompact(session.overtimeMs)} OT",
                        style = typography.caption,
                        color = palette.warning,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
