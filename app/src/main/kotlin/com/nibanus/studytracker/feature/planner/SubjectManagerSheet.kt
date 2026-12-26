package com.nibanus.studytracker.feature.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag

/**
 * Pure stationary-space slot geometry helpers for jitter-free drag-to-reorder.
 * Every Y coordinate is computed strictly in the non-translated parent container's space.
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

/**
 * Resolves slot swaps and exact draw-phase `translationY` in stationary parent coordinates so
 * moving a row across neighbors produces zero visual jump and zero coordinate feedback.
 */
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
 * Non-blurred modal bottom sheet for organizing active subjects (smooth stationary-space
 * drag-to-reorder + accessible up/down steps with `reorderLift`/`reorderSwap`/`reorderDrop`
 * haptics), restoring archived subjects without losing history, and managing cross-cutting Tags.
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
    val haptic = LocalHapticEngine.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var orderedSubjects by remember { mutableStateOf(activeSubjects) }
    var draggingSubjectId by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val rowHeightsPx = remember { mutableStateMapOf<String, Float>() }

    LaunchedEffect(activeSubjects) {
        if (draggingSubjectId == null) {
            orderedSubjects = activeSubjects
        }
    }

    val latestActiveSubjects by rememberUpdatedState(activeSubjects)
    val latestOnReorder by rememberUpdatedState(onReorderSubjects)
    val latestHaptic by rememberUpdatedState(haptic)
    val latestLayoutDirection by rememberUpdatedState(layoutDirection)

    val defaultRowHeightPx = with(density) { 64.5.dp.toPx() }
    val handleStripWidthPx = with(density) { 56.dp.toPx() }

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
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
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
                    text = "Manage Subjects",
                    style = typography.headline,
                    color = palette.inkPrimary,
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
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

            // Active Subjects Reorder List — pointer tracking lives on this stationary parent
            // Column so child graphicsLayer translation never feeds back into pointer deltas
            // and swaps never cancel/restart the drag coroutine.
            if (orderedSubjects.isEmpty()) {
                Text(
                    text = "No active subjects yet.",
                    style = typography.body,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val currentList = orderedSubjects
                                if (currentList.size <= 1) return@awaitEachGesture

                                val inHandleStrip = if (latestLayoutDirection == LayoutDirection.Rtl) {
                                    down.position.x >= (size.width - handleStripWidthPx)
                                } else {
                                    down.position.x <= handleStripWidthPx
                                }
                                if (!inHandleStrip) return@awaitEachGesture

                                val initialHeights = currentList.map { rowHeightsPx[it.id] ?: defaultRowHeightPx }
                                val initialIdx = findSlotIndexAtY(down.position.y, initialHeights)
                                if (initialIdx !in currentList.indices) return@awaitEachGesture

                                val targetSubjectId = currentList[initialIdx].id
                                val initialSlotTop = computeSlotTopsPx(initialHeights)[initialIdx]
                                val grabOffsetFromSlotTop = down.position.y - initialSlotTop

                                val dragStart = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                                    change.consume()
                                } ?: return@awaitEachGesture

                                draggingSubjectId = targetSubjectId
                                latestHaptic.reorderLift()

                                fun applyPointerY(pointerY: Float) {
                                    val listNow = orderedSubjects
                                    val idxNow = listNow.indexOfFirst { it.id == targetSubjectId }
                                    if (idxNow == -1) return
                                    val heightsNow = listNow.map { rowHeightsPx[it.id] ?: defaultRowHeightPx }
                                    val result = resolveStationaryDragStep(
                                        currentIndex = idxNow,
                                        draggedVisualTopY = pointerY - grabOffsetFromSlotTop,
                                        rowHeightsPx = heightsNow,
                                    )
                                    if (result.newIndex != idxNow) {
                                        orderedSubjects = moveListItem(listNow, idxNow, result.newIndex)
                                        repeat(result.swapCount) { latestHaptic.reorderSwap() }
                                    }
                                    dragOffsetPx = result.clampedTranslationY
                                }

                                applyPointerY(dragStart.position.y)

                                val completed = try {
                                    verticalDrag(down.id) { change ->
                                        change.consume()
                                        applyPointerY(change.position.y)
                                    }
                                } finally {
                                    // Always clear drag overlay state even if coroutine cancels.
                                    draggingSubjectId = null
                                    dragOffsetPx = 0f
                                }

                                if (completed) {
                                    latestOnReorder(orderedSubjects.map { it.id })
                                    latestHaptic.reorderDrop()
                                } else {
                                    orderedSubjects = latestActiveSubjects
                                }
                            }
                        },
                ) {
                    orderedSubjects.forEachIndexed { index, subject ->
                        key(subject.id) {
                            val isDragging = draggingSubjectId == subject.id
                            val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                            val subTopicCount = subTopicsBySubject[subject.id]?.size ?: 0
                            val metaSummary = buildSubjectMetaSummary(subject, subTopicCount)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { measured ->
                                        if (measured.height > 0) {
                                            rowHeightsPx[subject.id] = measured.height.toFloat()
                                        }
                                    }
                                    .zIndex(if (isDragging) 2f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isDragging) dragOffsetPx else 0f
                                        scaleX = if (isDragging) 1.02f else 1f
                                        scaleY = if (isDragging) 1.02f else 1f
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 64.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isDragging) {
                                                palette.interactive
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .then(
                                            if (isDragging) {
                                                Modifier.border(
                                                    0.5.dp,
                                                    palette.specularTopEdge,
                                                    RoundedCornerShape(14.dp),
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    // Visual drag handle anchored inside the 56dp stationary handle strip
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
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

                                    // Accessible step Up / Down controls
                                    if (orderedSubjects.size > 1) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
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
                                                .size(40.dp)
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

                                if (index < orderedSubjects.lastIndex) {
                                    HairlineDivider(startIndent = 56.dp)
                                }
                            }
                        }
                    }
                }
            }

            // Cross-cutting Tags shortcut
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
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

            // Archived Subjects Section (only shown when archived subjects exist)
            if (archivedSubjects.isNotEmpty()) {
                HairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

                    archivedSubjects.forEachIndexed { idx, archived ->
                        val slot = subjectColorForSlot(archived.colorSlotIndex, palette.isDark)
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
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.interactive.copy(alpha = 0.65f))
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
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

            Spacer(modifier = Modifier.height(12.dp))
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
