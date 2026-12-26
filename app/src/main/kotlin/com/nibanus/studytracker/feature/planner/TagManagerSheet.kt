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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.Tag

private val STARTER_TAG_SUGGESTIONS: List<String> = listOf(
    "lecture",
    "problem-set",
    "revision",
    "past-paper",
    "anki",
)

/**
 * Non-blurred modal bottom sheet for managing cross-cutting study session tags
 * (`#lecture`, `#past-paper`, `#revision`, etc.).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagManagerSheet(
    tags: List<Tag>,
    onDismiss: () -> Unit,
    onAddTag: (name: String, colorHex: String?) -> Unit,
    onRenameTag: (tag: Tag, newName: String) -> Unit,
    onDeleteTag: (tagId: String) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var newTagInput by rememberSaveable { mutableStateOf("") }
    var editingTagId by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf("") }

    fun submitNewTag() {
        val cleaned = newTagInput.trim().removePrefix("#").trim()
        if (cleaned.isEmpty()) return
        haptic.subtleTap()
        onAddTag(cleaned, null)
        newTagInput = ""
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Tags",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            Text(
                text = "Cross-cutting labels you can attach across any subject when starting or reviewing sessions.",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )

            // Inline Add Tag bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = newTagInput,
                    onValueChange = { if (it.length <= 32) newTagInput = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = "Add tag (e.g. past-paper)",
                            style = typography.body,
                            color = palette.inkTertiary,
                        )
                    },
                    prefix = {
                        Text(
                            text = "#",
                            style = typography.body,
                            color = palette.accent,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.hairline,
                        focusedTextColor = palette.inkPrimary,
                        unfocusedTextColor = palette.inkPrimary,
                        cursorColor = palette.accent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitNewTag() }),
                )

                val canAdd = newTagInput.trim().removePrefix("#").trim().isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (canAdd) palette.accent else palette.interactive)
                        .tactilePressScale(pressedScale = 0.92f, enabled = canAdd)
                        .semantics { contentDescription = "Add tag" }
                        .clickable(enabled = canAdd, role = Role.Button) { submitNewTag() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = if (canAdd) palette.onAccent else palette.inkTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            if (tags.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Quick presets",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        STARTER_TAG_SUGGESTIONS.forEach { preset ->
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.interactive.copy(alpha = 0.55f))
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
                                    .tactilePressScale(pressedScale = 0.96f)
                                    .clickable(role = Role.Button) {
                                        haptic.subtleTap()
                                        onAddTag(preset, null)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "+ #$preset",
                                    style = typography.label,
                                    color = palette.inkPrimary,
                                )
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    tags.forEachIndexed { index, tag ->
                        val isEditing = editingTagId == tag.id
                        if (isEditing) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = editingName,
                                    onValueChange = { if (it.length <= 32) editingName = it },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    prefix = {
                                        Text(
                                            text = "#",
                                            style = typography.body,
                                            color = palette.accent,
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = palette.accent,
                                        unfocusedBorderColor = palette.hairline,
                                        focusedTextColor = palette.inkPrimary,
                                        unfocusedTextColor = palette.inkPrimary,
                                        cursorColor = palette.accent,
                                    ),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            val cleaned = editingName.trim().removePrefix("#").trim()
                                            if (cleaned.isNotEmpty()) {
                                                haptic.subtleTap()
                                                onRenameTag(tag, cleaned)
                                            }
                                            editingTagId = null
                                        },
                                    ),
                                )

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            val cleaned = editingName.trim().removePrefix("#").trim()
                                            if (cleaned.isNotEmpty()) {
                                                haptic.subtleTap()
                                                onRenameTag(tag, cleaned)
                                            }
                                            editingTagId = null
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Save tag rename",
                                        tint = palette.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            editingTagId = null
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel rename",
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "#${tag.name}",
                                    style = typography.sectionLabel,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            haptic.subtleTap()
                                            editingTagId = tag.id
                                            editingName = tag.name
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename ${tag.name}",
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            haptic.subtleTap()
                                            onDeleteTag(tag.id)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${tag.name}",
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        if (index < tags.lastIndex) {
                            HairlineDivider()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
