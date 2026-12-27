package com.nibanus.studytracker.feature.habits

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitCalculator
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitStats
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val PAST_DAY_BANNER_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

private data class StarterHabitPreset(
    val title: String,
    val icon: HabitIcon,
    val colorSlotIndex: Int,
    val targetDaysPerWeek: Int,
    val dailyTargetCount: Int,
)

private val STARTER_HABIT_PRESETS: List<StarterHabitPreset> = listOf(
    StarterHabitPreset(
        title = "Read 20 min",
        icon = HabitIcon.BOOK,
        colorSlotIndex = 0,
        targetDaysPerWeek = 5,
        dailyTargetCount = 1,
    ),
    StarterHabitPreset(
        title = "Drink 8 glasses",
        icon = HabitIcon.WATER,
        colorSlotIndex = 5,
        targetDaysPerWeek = 7,
        dailyTargetCount = 8,
    ),
    StarterHabitPreset(
        title = "Daily Walk",
        icon = HabitIcon.WALK,
        colorSlotIndex = 1,
        targetDaysPerWeek = 5,
        dailyTargetCount = 1,
    ),
)

/**
 * Formats the calm tabular subtitle for a habit card (e.g. `"4 / 5 this week · 86% · 12d"`).
 */
internal fun formatHabitCardSubtitle(stats: HabitStats): String {
    val pct = (stats.consistency30DayRatio * 100f).roundToInt().coerceIn(0, 100)
    val base = "${stats.completedDaysThisWeek} / ${stats.targetDaysPerWeek} this week · $pct%"
    return if (stats.forgivingStreakDays > 0) {
        "$base · ${stats.forgivingStreakDays}d"
    } else {
        base
    }
}

/**
 * Formats the quiet back-to-today banner label when viewing a past day in the 7-day strip.
 */
internal fun formatViewingPastDayLabel(selectedDayKey: StudyDayKey, todayKey: StudyDayKey): String {
    val yesterdayKey = todayKey.minusDays(1L)
    return if (selectedDayKey == yesterdayKey) {
        "Viewing yesterday · Back to Today"
    } else {
        val dateText = selectedDayKey.toLocalDate().format(PAST_DAY_BANNER_FORMAT)
        "Viewing $dateText · Back to Today"
    }
}

/**
 * Apple-Calm dedicated Habits tab (`Habits` screen).
 *
 * Intentionally omits any `.background(palette.ground)` fill because `RootBackgroundLayer`
 * already paints the shared ground/wallpaper once at root.
 */
@Composable
fun HabitsScreen(
    uiState: HabitsUiState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: HabitsViewModel = hiltViewModel(),
) {
    HabitsScreenContent(
        uiState = uiState,
        bottomContentPadding = bottomContentPadding,
        onSelectDay = viewModel::selectDay,
        onSelectToday = viewModel::selectToday,
        onToggleOrIncrementHabit = viewModel::toggleOrIncrementHabit,
        onSaveHabit = viewModel::saveHabit,
        onQuickAddStarterHabit = viewModel::quickAddStarterHabit,
        onSetHabitArchived = viewModel::setHabitArchived,
        onDeleteHabit = viewModel::deleteHabit,
        modifier = modifier,
    )
}

@Composable
internal fun HabitsScreenContent(
    uiState: HabitsUiState,
    bottomContentPadding: Dp,
    onSelectDay: (StudyDayKey) -> Unit,
    onSelectToday: () -> Unit,
    onToggleOrIncrementHabit: (String) -> Unit,
    onSaveHabit: (
        existingId: String?,
        title: String,
        icon: HabitIcon,
        colorSlotIndex: Int,
        targetDaysPerWeek: Int,
        dailyTargetCount: Int,
    ) -> Unit,
    onQuickAddStarterHabit: (
        title: String,
        icon: HabitIcon,
        colorSlotIndex: Int,
        targetDaysPerWeek: Int,
        dailyTargetCount: Int,
    ) -> Unit,
    onSetHabitArchived: (habitId: String, archived: Boolean) -> Unit,
    onDeleteHabit: (habitId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    var isEditorOpen by rememberSaveable { mutableStateOf(false) }
    var editingHabitId by rememberSaveable { mutableStateOf<String?>(null) }
    var isArchivedSheetOpen by rememberSaveable { mutableStateOf(false) }

    val editingHabit: Habit? = remember(editingHabitId, uiState.activeHabits, uiState.archivedHabits) {
        val id = editingHabitId ?: return@remember null
        uiState.activeHabits.firstOrNull { it.habit.id == id }?.habit
            ?: uiState.archivedHabits.firstOrNull { it.id == id }
    }

    val horizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalMargin,
            end = horizontalMargin,
            top = 20.dp,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 1. Serene Header + Interactive 7-Day Date Strip
        item(key = "habits_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Habits",
                        style = typography.headline,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (uiState.totalActiveCount > 0) {
                        val allDone = uiState.completedOnSelectedDayCount >= uiState.totalActiveCount
                        Row(
                            modifier = Modifier
                                .clip(shapes.pill)
                                .background(palette.raised, shapes.pill)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        color = if (allDone) palette.positive else palette.accent,
                                        shape = CircleShape,
                                    ),
                            )
                            Text(
                                text = "${uiState.completedOnSelectedDayCount} / ${uiState.totalActiveCount}",
                                style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
                                color = palette.inkPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    if (uiState.archivedHabits.isNotEmpty()) {
                        val archivedInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .tactilePressScale(interactionSource = archivedInteraction)
                                .clip(shapes.control)
                                .background(palette.raised, shapes.control)
                                .semantics {
                                    contentDescription = "Archived habits (${uiState.archivedHabits.size})"
                                }
                                .clickable(
                                    interactionSource = archivedInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptic.subtleTap()
                                    isArchivedSheetOpen = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    val addInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .tactilePressScale(interactionSource = addInteraction)
                            .clip(shapes.control)
                            .background(palette.accentContainer, shapes.control)
                            .semantics { contentDescription = "Add habit" }
                            .clickable(
                                interactionSource = addInteraction,
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptic.subtleTap()
                                editingHabitId = null
                                isEditorOpen = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Interactive 7-Day Date Strip
                if (uiState.stripDays.isNotEmpty()) {
                    SevenDayDateStrip(
                        days = uiState.stripDays,
                        onSelectDay = onSelectDay,
                    )
                }

                // Quiet Back-to-Today Pill when viewing a past day
                AnimatedVisibility(
                    visible = !uiState.isViewingToday,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 36.dp)
                                .tactilePressScale(interactionSource = backInteraction)
                                .clip(shapes.pill)
                                .background(palette.accentContainer, shapes.pill)
                                .clickable(
                                    interactionSource = backInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptic.modeDetent()
                                    onSelectToday()
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatViewingPastDayLabel(
                                    selectedDayKey = uiState.selectedDayKey,
                                    todayKey = uiState.todayKey,
                                ),
                                style = typography.bodyCompact,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 2. Calm Empty State + 3 One-Tap Starter Chips
        if (uiState.isLoaded && uiState.activeHabits.isEmpty()) {
            item(key = "habits_empty_state") {
                HabitsEmptyStateCard(
                    onCreateCustomHabit = {
                        editingHabitId = null
                        isEditorOpen = true
                    },
                    onQuickAddStarter = { preset ->
                        haptic.subtleTap()
                        onQuickAddStarterHabit(
                            preset.title,
                            preset.icon,
                            preset.colorSlotIndex,
                            preset.targetDaysPerWeek,
                            preset.dailyTargetCount,
                        )
                    },
                )
            }
        }

        // 3. Spacious HabitKit-Style Cards (pure palette.raised, 20.dp padding, zero outer border)
        items(
            items = uiState.activeHabits,
            key = { item -> item.habit.id },
        ) { item ->
            HabitCard(
                item = item,
                todayKey = uiState.todayKey,
                selectedDayKey = uiState.selectedDayKey,
                onCheckOffTap = {
                    val nextCount = HabitCalculator.nextCountOnTap(
                        currentCount = item.stats.countOnSelectedDay,
                        dailyTargetCount = item.habit.dailyTargetCount,
                    )
                    val reachedGoalNow = !item.stats.isCompletedOnSelectedDay &&
                        nextCount >= item.habit.dailyTargetCount
                    if (reachedGoalNow) {
                        haptic.goalReached()
                    } else {
                        haptic.subtleTap()
                    }
                    onToggleOrIncrementHabit(item.habit.id)
                },
                onCardClick = {
                    haptic.subtleTap()
                    editingHabitId = item.habit.id
                    isEditorOpen = true
                },
            )
        }

        item(key = "habits_bottom_spacer") {
            Spacer(modifier = Modifier.height(4.dp))
        }
    }

    if (isEditorOpen) {
        HabitEditorSheet(
            existingHabit = editingHabit,
            initialColorSlotIndex = uiState.nextSuggestedColorSlot,
            onDismiss = {
                isEditorOpen = false
                editingHabitId = null
            },
            onSave = onSaveHabit,
            onSetArchived = onSetHabitArchived,
            onDelete = onDeleteHabit,
        )
    }

    if (isArchivedSheetOpen) {
        ArchivedHabitsSheet(
            archivedHabits = uiState.archivedHabits,
            onDismiss = { isArchivedSheetOpen = false },
            onRestoreHabit = { habitId ->
                onSetHabitArchived(habitId, false)
            },
            onEditHabit = { habit ->
                editingHabitId = habit.id
                isEditorOpen = true
            },
        )
    }
}

@Composable
private fun SevenDayDateStrip(
    days: List<HabitStripDay>,
    onSelectDay: (StudyDayKey) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        days.forEach { day ->
            val interactionSource = remember { MutableInteractionSource() }
            val bgColor by animateColorAsState(
                targetValue = if (day.isSelected) palette.accentContainer else Color.Transparent,
                animationSpec = tween(150, easing = StudyTrackerMotion.DecelerateEasing),
                label = "dateStripBg",
            )
            val weekdayColor = when {
                day.isSelected -> palette.accent
                day.isToday -> palette.inkPrimary
                else -> palette.inkTertiary
            }
            val numberColor = when {
                day.isSelected -> palette.accent
                day.isToday -> palette.inkPrimary
                else -> palette.inkSecondary
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .tactilePressScale(pressedScale = 0.94f, interactionSource = interactionSource)
                    .clip(shapes.control)
                    .background(bgColor, shapes.control)
                    .semantics {
                        selected = day.isSelected
                        contentDescription = buildString {
                            append("${day.shortWeekday} ${day.dayOfMonth}")
                            if (day.isToday) append(", Today")
                            if (day.totalActiveHabits > 0) {
                                append(", ${day.completedCount} of ${day.totalActiveHabits} completed")
                            }
                        }
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                    ) {
                        if (!day.isSelected) {
                            haptic.subtleTap()
                            onSelectDay(day.dayKey)
                        }
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Text(
                    text = day.shortWeekday,
                    style = typography.caption,
                    color = weekdayColor,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = day.dayOfMonth.toString(),
                    style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
                    color = numberColor,
                    maxLines = 1,
                    softWrap = false,
                )

                val dotColor = when {
                    day.allCompleted -> palette.positive
                    day.hasAnyCompleted -> palette.accent.copy(alpha = 0.60f)
                    day.isRestDay -> palette.inkTertiary.copy(alpha = 0.45f)
                    else -> Color.Transparent
                }
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(dotColor, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun HabitCard(
    item: HabitCardItem,
    todayKey: StudyDayKey,
    selectedDayKey: StudyDayKey,
    onCheckOffTap: () -> Unit,
    onCardClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val slot = StudyTrackerThemeTokens.subjectColorFor(item.habit.colorSlotIndex)
    val cardInteraction = remember { MutableInteractionSource() }

    val subtitleText = remember(item.stats) {
        formatHabitCardSubtitle(item.stats)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                role = Role.Button,
                onClickLabel = "Edit ${item.habit.title}",
                onClick = onCardClick,
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Top row: 38.dp tinted icon badge + title/subtitle + 48.dp 1-tap tactile check-off circle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(shapes.chip)
                    .background(slot.container, shapes.chip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = item.habit.icon.toImageVector(),
                    contentDescription = null,
                    tint = slot.accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.habit.title,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HabitCheckOffButton(
                habit = item.habit,
                stats = item.stats,
                accentColor = slot.accent,
                containerColor = slot.container,
                onClick = onCheckOffTap,
            )
        }

        // Bottom body: 12-week OKLCH tile grid
        HabitHeatmapCanvas(
            cells = item.heatmapCells,
            todayKey = todayKey,
            selectedDayKey = selectedDayKey,
            accentColor = slot.accent,
        )
    }
}

@Composable
private fun HabitCheckOffButton(
    habit: Habit,
    stats: HabitStats,
    accentColor: Color,
    containerColor: Color,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val interactionSource = remember { MutableInteractionSource() }

    val isCompleted = stats.isCompletedOnSelectedDay
    val isMultiCount = habit.isMultiCount
    val progress = if (habit.dailyTargetCount > 0) {
        (stats.countOnSelectedDay.toFloat() / habit.dailyTargetCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val fillColor by animateColorAsState(
        targetValue = if (isCompleted) accentColor else containerColor.copy(alpha = if (palette.isDark) 0.55f else 0.70f),
        animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
        label = "habitCheckFill",
    )
    val onFillColor = if (palette.isDark) palette.ground else Color.White
    val ringTrackColor = accentColor.copy(alpha = if (palette.isDark) 0.24f else 0.22f)

    val actionDesc = if (isMultiCount) {
        "${habit.title}: ${stats.countOnSelectedDay} of ${habit.dailyTargetCount} completed. Tap to update."
    } else if (isCompleted) {
        "${habit.title} completed. Tap to uncheck."
    } else {
        "Mark ${habit.title} complete."
    }

    Box(
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(pressedScale = 0.90f, interactionSource = interactionSource)
            .clip(CircleShape)
            .semantics { contentDescription = actionDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(fillColor, CircleShape)
                .drawWithCache {
                    val strokePx = 2.25.dp.toPx()
                    val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                    val inset = strokePx / 2f
                    val arcSize = Size(
                        width = (size.width - strokePx).coerceAtLeast(1f),
                        height = (size.height - strokePx).coerceAtLeast(1f),
                    )
                    val topLeft = Offset(inset, inset)
                    onDrawBehind {
                        if (!isCompleted) {
                            drawArc(
                                color = ringTrackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke,
                            )
                            if (isMultiCount && progress > 0f) {
                                drawArc(
                                    color = accentColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * progress,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = stroke,
                                )
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isCompleted) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onFillColor,
                    modifier = Modifier.size(20.dp),
                )
            } else if (isMultiCount) {
                Text(
                    text = "${stats.countOnSelectedDay}/${habit.dailyTargetCount}",
                    style = typography.caption.copy(
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        letterSpacing = 0.sp,
                        fontFeatureSettings = "tnum, lnum",
                    ),
                    color = accentColor,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = accentColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsEmptyStateCard(
    onCreateCustomHabit: () -> Unit,
    onQuickAddStarter: (StarterHabitPreset) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GeometricEmptyState(
            headline = "Build quiet daily rhythm",
            supportingText = "Track daily or flexible weekly habits with calm 12-week grids and forgiving streaks.",
            motif = EmptyStateMotif.TASK_LEDGER,
            actionLabel = "Create Custom Habit",
            onActionClick = onCreateCustomHabit,
            modifier = Modifier.padding(top = 4.dp),
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Or start in one tap",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                STARTER_HABIT_PRESETS.forEach { preset ->
                    val slot = StudyTrackerThemeTokens.subjectColorFor(preset.colorSlotIndex)
                    val chipInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 40.dp)
                            .tactilePressScale(interactionSource = chipInteraction)
                            .clip(shapes.pill)
                            .background(slot.container, shapes.pill)
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Quick add ${preset.title}",
                            ) {
                                onQuickAddStarter(preset)
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = preset.icon.toImageVector(),
                            contentDescription = null,
                            tint = slot.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = preset.title,
                            style = typography.label,
                            color = palette.inkPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
