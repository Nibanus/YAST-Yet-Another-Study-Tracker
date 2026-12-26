package com.nibanus.studytracker.feature.planner

import androidx.compose.runtime.Stable
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.Todo

/**
 * Clean planner action contract implemented by `TodayViewModel`, allowing `TodayScreen`
 * to keep its exact Phase 1 public signature unchanged while wiring all Phase 2 taxonomy,
 * todo, D-Day, and rest-day actions reactively.
 */
@Stable
interface TodayPlannerActions {
    fun createSubject(
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int = 0,
        weeklyGoalMinutes: Int = 0,
        initialSubTopicNames: List<String> = emptyList(),
    )

    fun updateSubject(
        subjectId: String,
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    )

    fun archiveSubject(subjectId: String, archived: Boolean)

    fun reorderSubjects(orderedIds: List<String>)

    fun addSubTopic(subjectId: String, name: String)

    fun renameSubTopic(subTopic: SubTopic, newName: String)

    fun archiveSubTopic(subTopicId: String, archived: Boolean = true)

    fun addTag(name: String, colorHex: String? = null)

    fun renameTag(tag: Tag, newName: String)

    fun deleteTag(tagId: String)

    fun startScopedSession(
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
    )

    fun saveTodo(
        todoId: String? = null,
        title: String,
        subjectId: String?,
        subTopicId: String?,
        recurrenceMask: Int,
        notes: String?,
        targetDayKey: StudyDayKey? = null,
    )

    fun toggleTodoCompleted(todoId: String, completed: Boolean)

    fun deleteTodo(todoId: String)

    fun startTimerForTodo(todo: Todo)

    fun moveYesterdayTodosToToday(todoIds: List<String>? = null)

    fun dismissYesterdayTodos(todoIds: List<String>? = null)

    fun saveDDayGoal(
        goalId: String? = null,
        title: String,
        targetDayKey: StudyDayKey,
        targetTotalHours: Double?,
        linkedSubjectIds: Set<String>,
        isPinned: Boolean,
        colorHex: String,
    )

    fun setPinnedDDayGoal(goalId: String, pinned: Boolean)

    fun deleteDDayGoal(goalId: String)

    fun toggleTodayRestDay(note: String? = null)
}

/**
 * Preview-safe no-op implementation of [TodayPlannerActions].
 */
object NoOpTodayPlannerActions : TodayPlannerActions {
    override fun createSubject(
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
        initialSubTopicNames: List<String>,
    ) = Unit

    override fun updateSubject(
        subjectId: String,
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ) = Unit

    override fun archiveSubject(subjectId: String, archived: Boolean) = Unit
    override fun reorderSubjects(orderedIds: List<String>) = Unit
    override fun addSubTopic(subjectId: String, name: String) = Unit
    override fun renameSubTopic(subTopic: SubTopic, newName: String) = Unit
    override fun archiveSubTopic(subTopicId: String, archived: Boolean) = Unit
    override fun addTag(name: String, colorHex: String?) = Unit
    override fun renameTag(tag: Tag, newName: String) = Unit
    override fun deleteTag(tagId: String) = Unit
    override fun startScopedSession(subjectId: String, subTopicId: String?, tagIds: List<String>) = Unit
    override fun saveTodo(
        todoId: String?,
        title: String,
        subjectId: String?,
        subTopicId: String?,
        recurrenceMask: Int,
        notes: String?,
        targetDayKey: StudyDayKey?,
    ) = Unit

    override fun toggleTodoCompleted(todoId: String, completed: Boolean) = Unit
    override fun deleteTodo(todoId: String) = Unit
    override fun startTimerForTodo(todo: Todo) = Unit
    override fun moveYesterdayTodosToToday(todoIds: List<String>?) = Unit
    override fun dismissYesterdayTodos(todoIds: List<String>?) = Unit
    override fun saveDDayGoal(
        goalId: String?,
        title: String,
        targetDayKey: StudyDayKey,
        targetTotalHours: Double?,
        linkedSubjectIds: Set<String>,
        isPinned: Boolean,
        colorHex: String,
    ) = Unit

    override fun setPinnedDDayGoal(goalId: String, pinned: Boolean) = Unit
    override fun deleteDDayGoal(goalId: String) = Unit
    override fun toggleTodayRestDay(note: String?) = Unit
}

/**
 * Pure list-reorder helper used by subject reordering and tested directly on JVM.
 * Returns a new list with the element at [fromIndex] moved to [toIndex], or the original
 * list unchanged if indices are identical or out of bounds.
 */
fun <T> moveListItem(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex) return items
    if (fromIndex !in items.indices || toIndex !in items.indices) return items
    val mutable = items.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(toIndex, moved)
    return mutable
}
