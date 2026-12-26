package com.nibanus.studytracker.feature.timer

import androidx.compose.runtime.Composable
import com.nibanus.studytracker.feature.planner.SubjectEditorSheet

/**
 * Upgraded create-subject modal bottom sheet delegating directly to [SubjectEditorSheet]
 * (supports daily & weekly goals + inline 1-level sub-topics while preserving the Phase 1
 * call signature).
 */
@Composable
fun AddSubjectSheet(
    initialSlotIndex: Int,
    onDismiss: () -> Unit,
    onCreateSubject: (name: String, colorSlotIndex: Int, dailyGoalMinutes: Int) -> Unit,
) {
    SubjectEditorSheet(
        subject = null,
        initialSlotIndex = initialSlotIndex,
        subTopics = emptyList(),
        onDismiss = onDismiss,
        onCreateSubject = { name, colorSlotIndex, dailyGoalMinutes, _, _ ->
            onCreateSubject(name, colorSlotIndex, dailyGoalMinutes)
        },
    )
}
