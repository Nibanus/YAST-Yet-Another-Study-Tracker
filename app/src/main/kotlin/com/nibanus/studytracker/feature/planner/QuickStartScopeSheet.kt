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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
 * Optional quick Sub-Topic & Tag session launcher opened when tapping or long-pressing a subject
 * row body, keeping 1-tap default Play instant (<1s) while letting power users scope a timed
 * session cleanly to a Sub-Topic and cross-cutting Tags.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickStartScopeSheet(
    subject: Subject,
    todayActiveMs: Long,
    subTopics: List<SubTopic>,
    tags: List<Tag>,
    isSwitchingFromOtherSubject: Boolean,
    onDismiss: () -> Unit,
    onStartScopedSession: (subjectId: String, subTopicId: String?, tagIds: List<String>) -> Unit,
    onQuickAddSubTopic: (subjectId: String, name: String) -> Unit,
    onEditSubject: (Subject) -> Unit,
    onOpenTagManager: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
    var selectedSubTopicId by rememberSaveable(subject.id) { mutableStateOf<String?>(null) }
    val selectedTagIds = remember(subject.id) { mutableStateListOf<String>() }
    var showInlineSubTopicInput by rememberSaveable(subject.id) { mutableStateOf(false) }
    var newSubTopicName by rememberSaveable(subject.id) { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header: subject dot + name + today total + Edit Subject action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(slot.accent),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = subject.name,
                        style = typography.headline,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        add("Today ${DurationFormatter.formatCompact(todayActiveMs)}")
                        if (subject.dailyGoalSec > 0) {
                            add("Daily ${DurationFormatter.formatCompact(subject.dailyGoalSec * 1_000L)}")
                        }
                        if (subject.weeklyGoalSec > 0) {
                            add("Weekly ${DurationFormatter.formatCompact(subject.weeklyGoalSec * 1_000L)}")
                        }
                    }.joinToString(separator = " · ")
                    Text(
                        text = meta,
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .tactilePressScale(pressedScale = 0.92f)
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
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HairlineDivider()

            // Sub-topic picker
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Sub-Topic",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (showInlineSubTopicInput) "Hide" else "+ New",
                        style = typography.label,
                        color = slot.onContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                showInlineSubTopicInput = !showInlineSubTopicInput
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                if (showInlineSubTopicInput) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newSubTopicName,
                            onValueChange = { if (it.length <= 48) newSubTopicName = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    text = "Chapter or module name",
                                    style = typography.body,
                                    color = palette.inkTertiary,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = slot.accent,
                                unfocusedBorderColor = palette.hairline,
                                focusedTextColor = palette.inkPrimary,
                                unfocusedTextColor = palette.inkPrimary,
                                cursorColor = slot.accent,
                            ),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val cleaned = newSubTopicName.trim()
                                    if (cleaned.isNotEmpty()) {
                                        haptic.subtleTap()
                                        onQuickAddSubTopic(subject.id, cleaned)
                                        newSubTopicName = ""
                                        showInlineSubTopicInput = false
                                    }
                                },
                            ),
                        )
                        val canAdd = newSubTopicName.trim().isNotEmpty()
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (canAdd) slot.accent else palette.interactive)
                                .clickable(enabled = canAdd, role = Role.Button) {
                                    val cleaned = newSubTopicName.trim()
                                    if (cleaned.isNotEmpty()) {
                                        haptic.subtleTap()
                                        onQuickAddSubTopic(subject.id, cleaned)
                                        newSubTopicName = ""
                                        showInlineSubTopicInput = false
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Save sub-topic",
                                tint = if (canAdd) {
                                    if (palette.isDark) palette.pureOledBlack else palette.raised
                                } else {
                                    palette.inkTertiary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScopeChip(
                        label = "General",
                        isSelected = selectedSubTopicId == null,
                        selectedContainer = slot.container,
                        selectedBorder = slot.accent,
                        selectedText = slot.onContainer,
                        onClick = {
                            if (selectedSubTopicId != null) {
                                selectedSubTopicId = null
                                haptic.modeDetent()
                            }
                        },
                    )
                    subTopics.forEach { subTopic ->
                        val isSelected = selectedSubTopicId == subTopic.id
                        ScopeChip(
                            label = subTopic.name,
                            isSelected = isSelected,
                            selectedContainer = slot.container,
                            selectedBorder = slot.accent,
                            selectedText = slot.onContainer,
                            onClick = {
                                selectedSubTopicId = if (isSelected) null else subTopic.id
                                haptic.modeDetent()
                            },
                        )
                    }
                }
            }

            // Cross-cutting tags picker
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Tags",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (tags.isEmpty()) "+ Create tags" else "Manage",
                        style = typography.label,
                        color = palette.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onOpenTagManager()
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                if (tags.isEmpty()) {
                    Text(
                        text = "No tags yet. Add tags like #lecture or #past-paper to filter sessions in Insights.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { tag ->
                            val isSelected = tag.id in selectedTagIds
                            ScopeChip(
                                label = "#${tag.name}",
                                isSelected = isSelected,
                                selectedContainer = palette.accentContainer,
                                selectedBorder = palette.accent,
                                selectedText = palette.accent,
                                onClick = {
                                    if (isSelected) {
                                        selectedTagIds.remove(tag.id)
                                    } else {
                                        selectedTagIds.add(tag.id)
                                    }
                                    haptic.subtleTap()
                                },
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onStartScopedSession(subject.id, selectedSubTopicId, selectedTagIds.toList())
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .tactilePressScale(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = slot.accent,
                    contentColor = if (palette.isDark) palette.pureOledBlack else palette.raised,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isSwitchingFromOtherSubject) "Switch to Session" else "Start Session",
                    style = typography.label,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ScopeChip(
    label: String,
    isSelected: Boolean,
    selectedContainer: androidx.compose.ui.graphics.Color,
    selectedBorder: androidx.compose.ui.graphics.Color,
    selectedText: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) selectedContainer else palette.interactive.copy(alpha = 0.55f))
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) selectedBorder else palette.hairline,
                shape = RoundedCornerShape(14.dp),
            )
            .tactilePressScale(pressedScale = 0.96f)
            .semantics { selected = isSelected }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = typography.label,
            color = if (isSelected) selectedText else palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
