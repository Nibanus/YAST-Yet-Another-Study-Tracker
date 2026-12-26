package com.nibanus.studytracker.feature.planner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.timer.LiveTimerState

/**
 * Calm, zero-guilt pill shown on Today's top strip whenever the current study day is marked
 * as a humane Rest Day.
 */
@Composable
fun RestDayStatusPill(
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
            .background(palette.positive.copy(alpha = if (palette.isDark) 0.16f else 0.12f))
            .border(0.5.dp, palette.positive.copy(alpha = 0.45f), shapes.pill)
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { contentDescription = "Rest day active. Tap to clear rest day." }
            .clickable(
                role = Role.Button,
                onClickLabel = "Clear rest day",
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Bedtime,
            contentDescription = null,
            tint = palette.positive,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = "Rest Day",
            style = typography.caption,
            color = palette.positive,
            maxLines = 1,
        )
    }
}

/**
 * Explicit opt-in "Yesterday's Unfinished" rollover tray (zero silent cloning / duplication).
 *
 * Shows unfinished non-recurring todos from yesterday inside a G2 squircle inset container
 * with 1-tap atomic "Move to Today" (`moveTodosToDay`) and "Dismiss" (`dismissTodos`).
 */
@Composable
fun YesterdayUnfinishedTray(
    todos: List<Todo>,
    subjectsById: Map<String, Subject>,
    subTopicsById: Map<String, SubTopic>,
    onMoveAllToToday: () -> Unit,
    onDismissAll: () -> Unit,
    onMoveSingleToToday: (String) -> Unit,
    onDismissSingle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (todos.isEmpty()) return

    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    var expanded by rememberSaveable { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (expanded) "Collapse yesterday's unfinished tasks" else "Expand yesterday's unfinished tasks",
                ) {
                    haptic.subtleTap()
                    expanded = !expanded
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "Yesterday's Unfinished",
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .clip(shapes.pill)
                        .background(palette.warning.copy(alpha = if (palette.isDark) 0.18f else 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${todos.size}",
                        style = typography.caption,
                        color = palette.warning,
                    )
                }
            }

            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse unfinished tray" else "Expand unfinished tray",
                tint = palette.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (reducedMotion) fadeIn(tween(140)) else expandVertically() + fadeIn(),
            exit = if (reducedMotion) fadeOut(tween(120)) else shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                todos.forEachIndexed { index, todo ->
                    val subject = todo.subjectId?.let { subjectsById[it] }
                    val subTopic = todo.subTopicId?.let { subTopicsById[it] }
                    val dotColor = if (subject != null) {
                        StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex).accent
                    } else {
                        palette.inkTertiary
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = todo.title,
                                style = typography.body,
                                color = palette.inkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildList {
                                subject?.name?.let(::add)
                                subTopic?.name?.let(::add)
                            }.joinToString(separator = " · ")
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = typography.caption,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (todos.size > 1) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Move ${todo.title} to Today",
                                    ) {
                                        haptic.subtleTap()
                                        onMoveSingleToToday(todo.id)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Move ${todo.title} to Today",
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Dismiss ${todo.title}",
                                    ) {
                                        haptic.subtleTap()
                                        onDismissSingle(todo.id)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss ${todo.title}",
                                    tint = palette.inkTertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    if (index < todos.lastIndex) {
                        HairlineDivider(startIndent = 18.dp)
                    }
                }

                // Primary batch actions: atomic Move to Today + Dismiss
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(shapes.control)
                            .background(palette.accentContainer)
                            .border(0.5.dp, palette.accent.copy(alpha = 0.5f), shapes.control)
                            .tactilePressScale(pressedScale = 0.97f)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onMoveAllToToday()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (todos.size == 1) "Move to Today" else "Move All to Today",
                            style = typography.label,
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(shapes.control)
                            .background(palette.elevated)
                            .border(0.5.dp, palette.hairline, shapes.control)
                            .tactilePressScale(pressedScale = 0.97f)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onDismissAll()
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Dismiss",
                            style = typography.label,
                            color = palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Whisper-quiet single-row task entry shown on Today when both today's tasks and yesterday's
 * unfinished tasks are empty, keeping the home screen calm and uncrowded.
 */
@Composable
fun QuietAddTaskRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .background(palette.raised.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
            .border(0.5.dp, palette.hairline, shapes.control)
            .tactilePressScale(pressedScale = 0.985f)
            .semantics { contentDescription = "Add a task for today" }
            .clickable(
                role = Role.Button,
                onClickLabel = "Add a task for today",
            ) {
                haptic.subtleTap()
                onClick()
            }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = palette.inkSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Add a task for today",
            style = typography.bodyCompact,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Collapsible section header for Today's subject-linked tasks (zero eyebrow above heading).
 */
@Composable
fun TodayTodosHeader(
    totalCount: Int,
    completedCount: Int,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onAddTodoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(shapes.chip)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (isExpanded) "Collapse today's tasks" else "Expand today's tasks",
                ) {
                    haptic.subtleTap()
                    onToggleExpanded()
                }
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Today's Tasks",
                style = typography.title,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (totalCount > 0) {
                Text(
                    text = "$completedCount/$totalCount",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (isExpanded) "Collapse tasks" else "Expand tasks",
                tint = palette.inkTertiary,
                modifier = Modifier.size(18.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .tactilePressScale(pressedScale = 0.92f)
                .semantics { contentDescription = "Add task" }
                .clickable(role = Role.Button) {
                    haptic.subtleTap()
                    onAddTodoClick()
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
}

/**
 * Minimal hairline Todo row inside Today's grouped squircle container:
 * - `48.dp` accessible Checkbox with `subtleTap()` haptic
 * - Colored circular Subject dot (zero one-sided accent stripes)
 * - Optional Sub-Topic label & recurrence badge (`RecurrenceMask.labelSummary`)
 * - Trailing 1-tap Play button on incomplete subject-linked todos.
 */
@Composable
fun TodoChecklistRow(
    todo: Todo,
    subject: Subject?,
    subTopic: SubTopic?,
    liveTimerState: LiveTimerState,
    onToggleCompleted: (Boolean) -> Unit,
    onEditClick: () -> Unit,
    onStartTimerClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    val subjectSlot = subject?.let { StudyTrackerThemeTokens.subjectColorFor(it.colorSlotIndex) }
    val accentColor = subjectSlot?.accent ?: palette.accent
    val isActiveTodoSession = liveTimerState.isActive &&
        !liveTimerState.isBreak &&
        liveTimerState.todoId == todo.id
    val isRunningTodo = isActiveTodoSession && liveTimerState.isRunning

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .clip(shapes.control)
            .background(
                if (isActiveTodoSession && subjectSlot != null) {
                    subjectSlot.container.copy(alpha = if (palette.isDark) 0.35f else 0.45f)
                } else {
                    Color.Transparent
                },
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 48dp Checkbox hit target
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .tactilePressScale(pressedScale = 0.90f)
                .semantics {
                    toggleableState = ToggleableState(todo.isCompleted)
                    contentDescription = if (todo.isCompleted) {
                        "Mark ${todo.title} incomplete"
                    } else {
                        "Complete ${todo.title}"
                    }
                }
                .clickable(role = Role.Checkbox) {
                    haptic.subtleTap()
                    onToggleCompleted(!todo.isCompleted)
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (todo.isCompleted) accentColor else Color.Transparent)
                    .border(
                        width = if (todo.isCompleted) 0.dp else 1.5.dp,
                        color = if (todo.isCompleted) accentColor else palette.inkTertiary,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (todo.isCompleted) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (palette.isDark) palette.pureOledBlack else palette.raised,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        // Body: title + subject dot / sub-topic / recurrence badge (tapping edits todo)
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(shapes.chip)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Edit task ${todo.title}",
                ) {
                    haptic.subtleTap()
                    onEditClick()
                }
                .padding(vertical = 6.dp, horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = todo.title,
                style = typography.sectionLabel.copy(
                    textDecoration = if (todo.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = if (todo.isCompleted) palette.inkTertiary else palette.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val hasMeta = subject != null || subTopic != null || todo.isRecurring
            if (hasMeta) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (subject != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (todo.isCompleted) accentColor.copy(alpha = 0.45f) else accentColor,
                                ),
                        )
                        val subjectLabel = if (subTopic != null) {
                            "${subject.name} · ${subTopic.name}"
                        } else {
                            subject.name
                        }
                        Text(
                            text = subjectLabel,
                            style = typography.caption,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }

                    if (todo.isRecurring) {
                        Row(
                            modifier = Modifier
                                .clip(shapes.tile)
                                .background(palette.elevated)
                                .border(0.5.dp, palette.hairline, shapes.tile)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = RecurrenceMask.labelSummary(todo.recurrenceMask),
                                style = typography.caption,
                                color = palette.inkSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Trailing 1-tap Play button on incomplete subject-linked todos
        if (!todo.isCompleted && todo.subjectId != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .tactilePressScale(pressedScale = 0.90f)
                    .semantics {
                        contentDescription = if (isRunningTodo) {
                            "Pause timer for ${todo.title}"
                        } else {
                            "Start timer for ${todo.title}"
                        }
                    }
                    .clickable(role = Role.Button, onClick = onStartTimerClick),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isRunningTodo -> accentColor
                                isActiveTodoSession -> subjectSlot?.container ?: palette.accentContainer
                                else -> palette.elevated
                            },
                        )
                        .border(
                            width = 0.5.dp,
                            color = if (isActiveTodoSession) accentColor.copy(alpha = 0.6f) else palette.hairline,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isRunningTodo) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = when {
                            isRunningTodo -> if (palette.isDark) palette.pureOledBlack else palette.raised
                            isActiveTodoSession -> subjectSlot?.onContainer ?: palette.accent
                            else -> palette.inkPrimary
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}
