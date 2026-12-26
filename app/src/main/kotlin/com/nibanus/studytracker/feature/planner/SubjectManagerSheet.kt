package com.nibanus.studytracker.feature.planner

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.respectingReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Pure stationary-space slot geometry helpers preserved for deterministic unit testing
 * (`PlannerUiHelpersTest`).
 */
internal fun computeSlotTopsPx(rowHeightsPx: List<Float>): FloatArray {
    val tops = FloatArray(rowHeightsPx.size)
    var y = 0f
    for (i in rowHeightsPx.indices) {
        tops[i] = y
        y += rowHeightsPx[i]
    }
    return tops
}

internal fun findSlotIndexAtY(
    pointerY: Float,
    rowHeightsPx: List<Float>,
): Int {
    if (rowHeightsPx.isEmpty()) return -1
    var top = 0f
    for (i in rowHeightsPx.indices) {
        val bottom = top + rowHeightsPx[i]
        if (pointerY >= top && pointerY < bottom) return i
        top = bottom
    }
    return -1
}

internal data class DragReorderStepResult(
    val newIndex: Int,
    val swapCount: Int,
    val clampedTranslationY: Float,
)

internal fun resolveStationaryDragStep(
    currentIndex: Int,
    draggedVisualTopY: Float,
    rowHeightsPx: List<Float>,
): DragReorderStepResult {
    if (currentIndex !in rowHeightsPx.indices) {
        return DragReorderStepResult(currentIndex, 0, 0f)
    }

    val workingHeights = rowHeightsPx.toMutableList()
    var idx = currentIndex
    var swaps = 0
    val draggedHeight = workingHeights[idx]
    val draggedCenterY = draggedVisualTopY + draggedHeight / 2f

    while (idx < workingHeights.lastIndex) {
        val tops = computeSlotTopsPx(workingHeights)
        val nextCenterY = tops[idx + 1] + workingHeights[idx + 1] / 2f
        if (draggedCenterY > nextCenterY) {
            val movedH = workingHeights.removeAt(idx)
            workingHeights.add(idx + 1, movedH)
            idx += 1
            swaps += 1
        } else {
            break
        }
    }

    while (idx > 0) {
        val tops = computeSlotTopsPx(workingHeights)
        val prevCenterY = tops[idx - 1] + workingHeights[idx - 1] / 2f
        if (draggedCenterY < prevCenterY) {
            val movedH = workingHeights.removeAt(idx)
            workingHeights.add(idx - 1, movedH)
            idx -= 1
            swaps += 1
        } else {
            break
        }
    }

    val finalTops = computeSlotTopsPx(workingHeights)
    val totalHeight = workingHeights.sum()
    val slotTop = finalTops[idx]
    val minVisualTop = 0f
    val maxVisualTop = (totalHeight - draggedHeight).coerceAtLeast(0f)
    val clampedTop = draggedVisualTopY.coerceIn(minVisualTop, maxVisualTop)

    return DragReorderStepResult(
        newIndex = idx,
        swapCount = swaps,
        clampedTranslationY = clampedTop - slotTop,
    )
}

/**
 * Non-blurred modal bottom sheet for organizing active subjects using
 * `sh.calvin.reorderable:reorderable:3.1.0` (`LazyColumn` + `rememberReorderableLazyListState`
 * + `Modifier.animateItem()`) for genuine spring-displaced neighbor animations, edge auto-scroll,
 * and `reorderLift`/`reorderSwap`/`reorderDrop` haptics (05-ui-ux-craft-upgrade.md §3 Hit #8).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectManagerSheet(
    activeSubjects: List<Subject>,
    archivedSubjects: List<Subject>,
    subTopicsBySubject: Map<String, List<SubTopic>>,
    tags: List<Tag>,
    onDismiss: () -> Unit,
    onReorderSubjects: (orderedIds: List<String>) -> Unit,
    onEditSubject: (Subject) -> Unit,
    onCreateSubjectClick: () -> Unit,
    onRestoreSubject: (subjectId: String) -> Unit,
    onOpenTagManager: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var orderedSubjects by remember { mutableStateOf(activeSubjects) }
    var isCurrentlyDragging by remember { mutableStateOf(false) }

    LaunchedEffect(activeSubjects) {
        if (!isCurrentlyDragging) {
            orderedSubjects = activeSubjects
        }
    }

    val latestOnReorder by rememberUpdatedState(onReorderSubjects)
    val latestHaptic by rememberUpdatedState(haptic)

    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val fromIdx = orderedSubjects.indexOfFirst { it.id == from.key }
        val toIdx = orderedSubjects.indexOfFirst { it.id == to.key }
        if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
            orderedSubjects = moveListItem(orderedSubjects, fromIdx, toIdx)
            latestHaptic.reorderSwap()
        }
    }

    val placementSpec = remember(reducedMotion) {
        StudyTrackerMotion.springDetent<IntOffset>().respectingReducedMotion(reducedMotion)
    }

    fun moveSubjectByStep(fromIndex: Int, toIndex: Int) {
        if (toIndex !in orderedSubjects.indices || fromIndex == toIndex) return
        haptic.reorderLift()
        val updated = moveListItem(orderedSubjects, fromIndex, toIndex)
        orderedSubjects = updated
        haptic.reorderSwap()
        onReorderSubjects(updated.map { it.id })
        haptic.reorderDrop()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = shapes.sheet,
    ) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "manager_header") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Manage Subjects",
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
                                    onCreateSubjectClick()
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

                    Text(
                        text = "Drag handles or use arrows to reorder subjects on Today. Tap Edit to configure goals, sub-topics, or archive.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
            }

            if (orderedSubjects.isEmpty()) {
                item(key = "manager_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                            .border(0.5.dp, palette.hairline, shapes.card),
                    ) {
                        GeometricEmptyState(
                            headline = "No active subjects yet",
                            supportingText = "Create your first subject to organize your study timer.",
                            motif = EmptyStateMotif.SUBJECT_STACK,
                            actionLabel = "Add Subject",
                            onActionClick = onCreateSubjectClick,
                            illustrationSize = 60.dp,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = orderedSubjects,
                    key = { _, subject -> subject.id },
                ) { index, subject ->
                    ReorderableItem(
                        state = reorderableLazyListState,
                        key = subject.id,
                    ) { isDragging ->
                        val liftScale by animateFloatAsState(
                            targetValue = if (isDragging && !reducedMotion) 1.025f else 1f,
                            animationSpec = StudyTrackerMotion.SpringPress.respectingReducedMotion(reducedMotion),
                            label = "reorderScale",
                        )
                        val liftElevation by animateDpAsState(
                            targetValue = if (isDragging) 10.dp else 0.dp,
                            animationSpec = StudyTrackerMotion.springDetent<androidx.compose.ui.unit.Dp>()
                                .respectingReducedMotion(reducedMotion),
                            label = "reorderElevation",
                        )
                        val slot = StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex)
                        val subTopicCount = subTopicsBySubject[subject.id]?.size ?: 0
                        val metaSummary = buildSubjectMetaSummary(subject, subTopicCount)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(placementSpec = placementSpec)
                                .zIndex(if (isDragging) 2f else 0f)
                                .graphicsLayer {
                                    scaleX = liftScale
                                    scaleY = liftScale
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .then(
                                        if (liftElevation > 0.dp) {
                                            Modifier.shadow(
                                                elevation = liftElevation,
                                                shape = shapes.control,
                                                clip = false,
                                                ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.35f else 0.14f),
                                                spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.40f else 0.18f),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clip(shapes.control)
                                    .background(
                                        if (isDragging) {
                                            palette.interactive
                                        } else {
                                            palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f)
                                        },
                                    )
                                    .border(
                                        width = if (isDragging) 1.dp else 0.5.dp,
                                        color = if (isDragging) palette.specularTopEdge else palette.hairline,
                                        shape = shapes.control,
                                    )
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                // Fluid spring drag handle powered by reorderable:3.1.0
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .draggableHandle(
                                            onDragStarted = {
                                                isCurrentlyDragging = true
                                                latestHaptic.reorderLift()
                                            },
                                            onDragStopped = {
                                                isCurrentlyDragging = false
                                                latestOnReorder(orderedSubjects.map { it.id })
                                                latestHaptic.reorderDrop()
                                            },
                                        )
                                        .semantics {
                                            contentDescription = "Drag to reorder ${subject.name}"
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = null,
                                        tint = if (isDragging) palette.accent else palette.inkTertiary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(slot.accent),
                                )

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(role = Role.Button) {
                                            haptic.subtleTap()
                                            onEditSubject(subject)
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = subject.name,
                                        style = typography.sectionLabel,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (metaSummary.isNotEmpty()) {
                                        Text(
                                            text = metaSummary,
                                            style = typography.caption,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // Accessible step Up / Down controls (48dp touch targets)
                                if (orderedSubjects.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                enabled = index > 0,
                                                role = Role.Button,
                                                onClickLabel = "Move ${subject.name} up",
                                            ) {
                                                moveSubjectByStep(index, index - 1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move ${subject.name} up",
                                            tint = if (index > 0) {
                                                palette.inkSecondary
                                            } else {
                                                palette.inkTertiary.copy(alpha = 0.4f)
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                enabled = index < orderedSubjects.lastIndex,
                                                role = Role.Button,
                                                onClickLabel = "Move ${subject.name} down",
                                            ) {
                                                moveSubjectByStep(index, index + 1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move ${subject.name} down",
                                            tint = if (index < orderedSubjects.lastIndex) {
                                                palette.inkSecondary
                                            } else {
                                                palette.inkTertiary.copy(alpha = 0.4f)
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            haptic.subtleTap()
                                            onEditSubject(subject)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit ${subject.name}",
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Cross-cutting Tags shortcut
            item(key = "manager_tags_shortcut") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(shapes.control)
                            .tactilePressScale(pressedScale = 0.985f)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onOpenTagManager()
                            }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Label,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Cross-Cutting Tags",
                                style = typography.sectionLabel,
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = if (tags.isEmpty()) {
                                    "Create reusable labels like #lecture or #past-paper"
                                } else {
                                    "${tags.size} active · ${tags.take(3).joinToString(" ") { "#${it.name}" }}"
                                },
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.inkTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Archived Subjects Section
            if (archivedSubjects.isNotEmpty()) {
                item(key = "manager_archived_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HairlineDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Archived Subjects",
                                style = typography.title,
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = "${archivedSubjects.size}",
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shapes.card)
                                .background(palette.ground.copy(alpha = if (palette.isDark) 0.45f else 0.55f))
                                .border(0.5.dp, palette.hairline, shapes.card)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            archivedSubjects.forEachIndexed { idx, archived ->
                                val slot = StudyTrackerThemeTokens.subjectColorFor(archived.colorSlotIndex)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(slot.accent.copy(alpha = 0.5f)),
                                    )
                                    Text(
                                        text = archived.name,
                                        style = typography.body,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(shapes.chip)
                                            .background(palette.interactive.copy(alpha = 0.65f))
                                            .border(0.5.dp, palette.hairline, shapes.chip)
                                            .tactilePressScale(pressedScale = 0.96f)
                                            .clickable(role = Role.Button) {
                                                haptic.subtleTap()
                                                onRestoreSubject(archived.id)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Unarchive,
                                                contentDescription = null,
                                                tint = palette.positive,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "Restore",
                                                style = typography.label,
                                                color = palette.inkPrimary,
                                            )
                                        }
                                    }
                                }
                                if (idx < archivedSubjects.lastIndex) {
                                    HairlineDivider(startIndent = 22.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildSubjectMetaSummary(subject: Subject, subTopicCount: Int): String =
    buildList {
        if (subject.dailyGoalSec > 0) {
            add("${DurationFormatter.formatCompact(subject.dailyGoalSec * 1_000L)}/day")
        }
        if (subject.weeklyGoalSec > 0) {
            add("${DurationFormatter.formatCompact(subject.weeklyGoalSec * 1_000L)}/wk")
        }
        if (subTopicCount > 0) {
            add(if (subTopicCount == 1) "1 sub-topic" else "$subTopicCount sub-topics")
        }
    }.joinToString(separator = " · ")
