package com.nibanus.studytracker.core.database.planner

import androidx.room.withTransaction
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.dao.TodoDao
import com.nibanus.studytracker.core.database.entity.SubTopicEntity
import com.nibanus.studytracker.core.database.entity.TodoEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic transactional Room service persisting [PlannedChapterItem] syllabi as deduplicated
 * [SubTopicEntity] + [TodoEntity] rows inside a single SQLite WAL transaction.
 */
@Singleton
class ChapterScheduleService @Inject constructor(
    private val database: StudyTrackerDatabase,
    private val subjectDao: SubjectDao,
    private val todoDao: TodoDao,
) {
    /**
     * Atomically creates missing sub-topics and one-off scheduled todos for [subjectId] from
     * [plannedItems], deduplicating cleanly against existing active sub-topics and todos so
     * re-scheduling the same chapter plan is 100% idempotent.
     */
    suspend fun scheduleChapterTodos(
        subjectId: String,
        plannedItems: List<PlannedChapterItem>,
        nowUtcMs: Long = System.currentTimeMillis(),
    ): List<Todo> {
        if (subjectId.isBlank() || plannedItems.isEmpty()) return emptyList()
        return database.withTransaction {
            val existingSubTopics = subjectDao.getSubTopicsForSubject(subjectId)
            val subTopicIdByNormalizedName = LinkedHashMap<String, String>(existingSubTopics.size)
            val existingSubTopicIds = HashSet<String>(existingSubTopics.size)
            var nextSubTopicOrder = (existingSubTopics.maxOfOrNull { it.sortOrder } ?: -1) + 1
            for (st in existingSubTopics) {
                existingSubTopicIds += st.id
                subTopicIdByNormalizedName.putIfAbsent(st.name.trim().lowercase(Locale.ROOT), st.id)
            }

            val existingTodos = todoDao.getAllActiveTodos()
                .filter { it.subjectId == subjectId && it.recurrenceMask == RecurrenceMask.NONE }
            val existingTodoByDayAndTitle = LinkedHashMap<Pair<Int?, String>, TodoEntity>(existingTodos.size)
            for (todo in existingTodos) {
                val key = todo.studyDayKey to todo.title.trim().lowercase(Locale.ROOT)
                existingTodoByDayAndTitle.putIfAbsent(key, todo)
            }

            val result = ArrayList<Todo>(plannedItems.size)
            for (item in plannedItems) {
                val cleanTitle = item.title.trim()
                if (cleanTitle.isEmpty()) continue
                val normalized = cleanTitle.lowercase(Locale.ROOT)

                val resolvedSubTopicId = when {
                    item.subTopicId != null && item.subTopicId in existingSubTopicIds -> item.subTopicId
                    subTopicIdByNormalizedName.containsKey(normalized) ->
                        subTopicIdByNormalizedName.getValue(normalized)
                    else -> {
                        val newSubTopicId = UuidV7.generate()
                        subjectDao.upsertSubTopic(
                            SubTopicEntity(
                                id = newSubTopicId,
                                subjectId = subjectId,
                                name = cleanTitle,
                                sortOrder = nextSubTopicOrder++,
                                isArchived = false,
                                createdAtMs = nowUtcMs,
                                updatedAtMs = nowUtcMs,
                                deletedAtMs = null,
                            ),
                        )
                        existingSubTopicIds += newSubTopicId
                        subTopicIdByNormalizedName[normalized] = newSubTopicId
                        newSubTopicId
                    }
                }

                val todoKey = item.scheduledDayKey.value to normalized
                val existingTodo = existingTodoByDayAndTitle[todoKey]
                if (existingTodo != null) {
                    result += existingTodo.toModel()
                } else {
                    val createdEntity = TodoEntity(
                        id = UuidV7.generate(),
                        subjectId = subjectId,
                        subTopicId = resolvedSubTopicId,
                        title = cleanTitle,
                        notes = null,
                        studyDayKey = item.scheduledDayKey.value,
                        recurrenceMask = RecurrenceMask.NONE,
                        isCompleted = false,
                        completedAtMs = null,
                        priority = 1,
                        estimatedMin = null,
                        sortOrder = item.orderIndex,
                        createdAtMs = nowUtcMs,
                        updatedAtMs = nowUtcMs,
                        deletedAtMs = null,
                    )
                    todoDao.upsertTodo(createdEntity)
                    existingTodoByDayAndTitle[todoKey] = createdEntity
                    result += createdEntity.toModel()
                }
            }
            result
        }
    }
}
