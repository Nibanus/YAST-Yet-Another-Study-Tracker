package com.nibanus.studytracker.feature.timer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.StopSessionResult
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.core.timer.UndoSwitchToken
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import com.nibanus.studytracker.feature.planner.TodayPlannerActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Immutable UI projection for [TodayScreen].
 * Contains ONLY discrete database/preference state — NEVER 1Hz elapsed tick values.
 */
@Immutable
data class TodayUiState(
    val todayKey: StudyDayKey,
    val preferences: UserPreferences = UserPreferences(),
    val selectedMode: TimerMode = TimerMode.STOPWATCH,
    val subjectProgressList: List<SubjectTodayProgress> = emptyList(),
    val todayCommittedTotalMs: Long = 0L,
    val archivedSubjects: List<Subject> = emptyList(),
    val subTopicsBySubject: Map<String, List<SubTopic>> = emptyMap(),
    val tags: List<Tag> = emptyList(),
    val todayTodos: List<Todo> = emptyList(),
    val yesterdayUnfinishedTodos: List<Todo> = emptyList(),
    val activeDDayGoals: List<DDayGoal> = emptyList(),
    val pinnedDDayGoal: DDayGoal? = null,
    val todayRestDay: RestDay? = null,
    val isLoaded: Boolean = false,
) {
    val isRestDay: Boolean
        get() = todayRestDay != null
}

/**
 * Discrete one-shot user-facing events emitted by [TodayViewModel] for Undo snackbars & feedback.
 */
sealed interface TodayUiEvent {
    data class SubjectSwitched(
        val previousSubjectName: String,
        val newSubjectName: String,
        val undoToken: UndoSwitchToken,
    ) : TodayUiEvent

    data class SwitchUndone(
        val restoredSubjectName: String,
    ) : TodayUiEvent

    data class SessionSaved(
        val subjectName: String,
        val totalActiveMs: Long,
    ) : TodayUiEvent

    data class SessionDiscarded(
        val minDiscardSec: Int,
    ) : TodayUiEvent

    data class SubjectAdded(
        val subjectName: String,
    ) : TodayUiEvent
}

private data class DayScopedTodayData(
    val todayKey: StudyDayKey,
    val rollups: List<DailySubjectRollup>,
    val todayTodos: List<Todo>,
    val yesterdayUnfinishedTodos: List<Todo>,
    val todayRestDay: RestDay?,
)

private data class TaxonomyData(
    val activeSubjects: List<Subject>,
    val archivedSubjects: List<Subject>,
    val subTopicsBySubject: Map<String, List<SubTopic>>,
    val activeTags: List<Tag>,
)

private data class GoalsData(
    val activeGoals: List<DDayGoal>,
    val pinnedGoal: DDayGoal?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: StudyTrackerRepository,
    private val timerEngine: TimerEngine,
    val clock: MonotonicClock,
) : ViewModel(), TodayPlannerActions {

    /** Discrete active timer transitions ONLY — never 1Hz ticks. */
    val liveTimerState: StateFlow<LiveTimerState> = timerEngine.liveState

    private val _selectedMode = MutableStateFlow(TimerMode.STOPWATCH)

    private val _events = MutableSharedFlow<TodayUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TodayUiEvent> = _events.asSharedFlow()

    private val currentStudyDayKeyFlow = combine(
        observeCurrentStudyDayKey(repository.preferences, clock),
        timerEngine.liveState,
    ) { wallDayKey, live ->
        live.studyDayKey ?: wallDayKey
    }.distinctUntilChanged()

    private val dayScopedDataFlow = currentStudyDayKeyFlow.flatMapLatest { dayKey ->
        combine(
            repository.observeDailyRollupsForDay(dayKey),
            repository.observeTodosForDay(dayKey),
            repository.observeYesterdayUnfinishedTodos(dayKey.minusDays(1)),
            repository.observeRestDay(dayKey),
        ) { rollups, todayTodos, yesterdayUnfinished, restDay ->
            DayScopedTodayData(
                todayKey = dayKey,
                rollups = rollups,
                todayTodos = todayTodos,
                yesterdayUnfinishedTodos = yesterdayUnfinished,
                todayRestDay = restDay,
            )
        }
    }

    private val taxonomyDataFlow = combine(
        repository.observeActiveSubjects(),
        repository.observeAllSubjects(),
        repository.observeAllActiveSubTopics(),
        repository.observeActiveTags(),
    ) { activeSubjects, allSubjects, allSubTopics, tags ->
        val archived = allSubjects
            .filter { it.isArchived && it.deletedAtMs == null }
            .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        val subTopicsBySubject = allSubTopics
            .filter { !it.isArchived && it.deletedAtMs == null }
            .groupBy { it.subjectId }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
            }
        val activeTags = tags
            .filter { !it.isArchived && it.deletedAtMs == null }
            .sortedWith(compareBy({ it.sortOrder }, { it.createdAtMs }))
        TaxonomyData(
            activeSubjects = activeSubjects,
            archivedSubjects = archived,
            subTopicsBySubject = subTopicsBySubject,
            activeTags = activeTags,
        )
    }

    private val goalsDataFlow = combine(
        repository.observeActiveDDayGoals(),
        repository.observePinnedDDayGoal(),
    ) { activeGoals, pinnedGoal ->
        GoalsData(
            activeGoals = activeGoals,
            pinnedGoal = pinnedGoal,
        )
    }

    val uiState: StateFlow<TodayUiState> = combine(
        dayScopedDataFlow,
        taxonomyDataFlow,
        goalsDataFlow,
        repository.preferences,
        _selectedMode,
    ) { dayData, taxonomy, goals, prefs, selectedMode ->
        val rollupBySubject = dayData.rollups.associateBy { it.subjectId }
        val progressList = taxonomy.activeSubjects.map { subject ->
            val rollup = rollupBySubject[subject.id]
            SubjectTodayProgress(
                subject = subject,
                studyDayKey = dayData.todayKey,
                todayActiveMs = rollup?.totalActiveMs ?: 0L,
                todaySessionCount = rollup?.sessionCount ?: 0,
                longestUninterruptedMs = rollup?.longestUninterruptedMs ?: 0L,
                isActiveNow = false, // Active highlighting binds directly to liveTimerState in UI
            )
        }
        val committedTotalMs = dayData.rollups.sumOf { it.totalActiveMs }
        TodayUiState(
            todayKey = dayData.todayKey,
            preferences = prefs,
            selectedMode = selectedMode,
            subjectProgressList = progressList,
            todayCommittedTotalMs = committedTotalMs,
            archivedSubjects = taxonomy.archivedSubjects,
            subTopicsBySubject = taxonomy.subTopicsBySubject,
            tags = taxonomy.activeTags,
            todayTodos = dayData.todayTodos,
            yesterdayUnfinishedTodos = dayData.yesterdayUnfinishedTodos,
            activeDDayGoals = goals.activeGoals,
            pinnedDDayGoal = goals.pinnedGoal,
            todayRestDay = dayData.todayRestDay,
            isLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TodayUiState(
            todayKey = StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
            ),
        ),
    )

    fun selectMode(mode: TimerMode) {
        if (mode == TimerMode.FLOWMODORO) return // v1.5
        _selectedMode.value = mode
    }

    /**
     * 1-tap play/pause/switch for a subject row:
     * - Same active subject running -> pause
     * - Same active subject paused -> resume
     * - Different active study subject -> atomic [TimerEngine.switchSubject] + emit Undo Snackbar event
     * - Idle or on Pomodoro break -> start fresh session in the currently selected [TimerMode]
     */
    fun onSubjectPlayPause(subjectId: String) {
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            val mode = _selectedMode.value

            when {
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    if (current.isRunning) {
                        timerEngine.pause()
                    } else {
                        timerEngine.resume()
                    }
                }
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    val result = timerEngine.switchSubject(
                        newSubjectId = subjectId,
                        mode = mode,
                    )
                    val token = result.undoToken
                    if (token != null) {
                        _events.emit(
                            TodayUiEvent.SubjectSwitched(
                                previousSubjectName = token.previousSubjectName,
                                newSubjectName = result.newState.subjectName,
                                undoToken = token,
                            ),
                        )
                    }
                }
                else -> {
                    timerEngine.start(
                        subjectId = subjectId,
                        mode = mode,
                    )
                }
            }
        }
    }

    fun toggleActivePauseResume() {
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            when {
                current.isRunning -> timerEngine.pause()
                current.isPaused -> timerEngine.resume()
            }
        }
    }

    fun stopActiveTimer(discardOverride: Boolean = false) {
        viewModelScope.launch {
            val activeSubjectName = timerEngine.liveState.value.subjectName
            val minDiscard = uiState.value.preferences.minSessionDiscardSec
            when (val result = timerEngine.stop(discardOverride = discardOverride)) {
                is StopSessionResult.Saved -> {
                    _events.emit(
                        TodayUiEvent.SessionSaved(
                            subjectName = activeSubjectName,
                            totalActiveMs = result.totalActiveMs,
                        ),
                    )
                }
                is StopSessionResult.Discarded -> {
                    _events.emit(TodayUiEvent.SessionDiscarded(minDiscardSec = minDiscard))
                }
                is StopSessionResult.BreakEnded,
                StopSessionResult.AlreadyIdle,
                -> Unit
            }
        }
    }

    fun startPomodoroBreak() {
        viewModelScope.launch {
            timerEngine.startBreak()
        }
    }

    fun finishPomodoroBreak(startNextFocus: Boolean) {
        viewModelScope.launch {
            timerEngine.finishBreak(startNextFocus = startNextFocus)
        }
    }

    fun undoSubjectSwitch(token: UndoSwitchToken) {
        viewModelScope.launch {
            val restored = timerEngine.undoSwitch(token)
            if (restored) {
                _events.emit(TodayUiEvent.SwitchUndone(restoredSubjectName = token.previousSubjectName))
            }
        }
    }

    /**
     * Exact 3-parameter Phase 1 signature preserved for `MainShell.kt` (`todayViewModel::addSubject`).
     */
    fun addSubject(
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int = 0,
    ) {
        createSubject(
            name = name,
            colorSlotIndex = colorSlotIndex,
            dailyGoalMinutes = dailyGoalMinutes,
            weeklyGoalMinutes = 0,
            initialSubTopicNames = emptyList(),
        )
    }

    // -------------------------------------------------------------------------
    // Phase 2 Taxonomy, Planner, D-Day & Rest Day Actions (TodayPlannerActions)
    // -------------------------------------------------------------------------

    override fun createSubject(
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
        initialSubTopicNames: List<String>,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val normalizedSlot = Math.floorMod(colorSlotIndex, TimerDefaults.SUBJECT_COLOR_SLOT_COUNT)
            val nowUtcMs = clock.currentWallUtcMs()
            val nextSort = repository.nextSubjectSortOrder()
            val newSubject = Subject(
                id = UuidV7.generate(),
                name = trimmed,
                colorSlotIndex = normalizedSlot,
                colorHex = SUBJECT_SLOT_HEX_CODES[normalizedSlot],
                iconKey = "book",
                dailyGoalSec = dailyGoalMinutes.coerceAtLeast(0) * 60,
                weeklyGoalSec = weeklyGoalMinutes.coerceAtLeast(0) * 60,
                sortOrder = nextSort,
                isArchived = false,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
            )
            repository.upsertSubject(newSubject)

            val distinctSubTopics = initialSubTopicNames
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            distinctSubTopics.forEachIndexed { idx, subName ->
                repository.upsertSubTopic(
                    SubTopic(
                        id = UuidV7.generate(),
                        subjectId = newSubject.id,
                        name = subName,
                        sortOrder = idx,
                        isArchived = false,
                        createdAtMs = nowUtcMs,
                        updatedAtMs = nowUtcMs,
                    ),
                )
            }

            _events.emit(TodayUiEvent.SubjectAdded(subjectName = trimmed))
        }
    }

    override fun updateSubject(
        subjectId: String,
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val existing = findSubject(subjectId) ?: return@launch
            val normalizedSlot = Math.floorMod(colorSlotIndex, TimerDefaults.SUBJECT_COLOR_SLOT_COUNT)
            val nowUtcMs = clock.currentWallUtcMs()
            repository.upsertSubject(
                existing.copy(
                    name = trimmed,
                    colorSlotIndex = normalizedSlot,
                    colorHex = SUBJECT_SLOT_HEX_CODES[normalizedSlot],
                    dailyGoalSec = dailyGoalMinutes.coerceAtLeast(0) * 60,
                    weeklyGoalSec = weeklyGoalMinutes.coerceAtLeast(0) * 60,
                    updatedAtMs = nowUtcMs,
                ),
            )
        }
    }

    override fun archiveSubject(subjectId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.archiveSubject(subjectId = subjectId, archived = archived)
        }
    }

    override fun reorderSubjects(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        viewModelScope.launch {
            repository.reorderSubjects(orderedIds)
        }
    }

    override fun addSubTopic(subjectId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val existing = repository.observeSubTopicsForSubject(subjectId).first()
            val nextSort = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val nowUtcMs = clock.currentWallUtcMs()
            repository.upsertSubTopic(
                SubTopic(
                    id = UuidV7.generate(),
                    subjectId = subjectId,
                    name = trimmed,
                    sortOrder = nextSort,
                    isArchived = false,
                    createdAtMs = nowUtcMs,
                    updatedAtMs = nowUtcMs,
                ),
            )
        }
    }

    override fun renameSubTopic(subTopic: SubTopic, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            repository.upsertSubTopic(
                subTopic.copy(
                    name = trimmed,
                    updatedAtMs = clock.currentWallUtcMs(),
                ),
            )
        }
    }

    override fun archiveSubTopic(subTopicId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.archiveSubTopic(subTopicId = subTopicId, archived = archived)
        }
    }

    override fun addTag(name: String, colorHex: String?) {
        val cleaned = name.trim().removePrefix("#").trim()
        if (cleaned.isEmpty()) return

        viewModelScope.launch {
            val existing = repository.observeActiveTags().first()
            if (existing.any { it.name.equals(cleaned, ignoreCase = true) }) return@launch
            val nextSort = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val nowUtcMs = clock.currentWallUtcMs()
            repository.upsertTag(
                Tag(
                    id = UuidV7.generate(),
                    name = cleaned,
                    colorHex = colorHex,
                    sortOrder = nextSort,
                    isArchived = false,
                    createdAtMs = nowUtcMs,
                    updatedAtMs = nowUtcMs,
                ),
            )
        }
    }

    override fun renameTag(tag: Tag, newName: String) {
        val cleaned = newName.trim().removePrefix("#").trim()
        if (cleaned.isEmpty()) return

        viewModelScope.launch {
            repository.upsertTag(
                tag.copy(
                    name = cleaned,
                    updatedAtMs = clock.currentWallUtcMs(),
                ),
            )
        }
    }

    override fun deleteTag(tagId: String) {
        viewModelScope.launch {
            repository.deleteTag(tagId)
        }
    }

    override fun startScopedSession(
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
    ) {
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            val mode = _selectedMode.value
            val distinctTags = tagIds.distinct()

            when {
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    val result = timerEngine.switchSubject(
                        newSubjectId = subjectId,
                        mode = mode,
                        subTopicId = subTopicId,
                        tagIds = distinctTags,
                    )
                    val token = result.undoToken
                    if (token != null) {
                        _events.emit(
                            TodayUiEvent.SubjectSwitched(
                                previousSubjectName = token.previousSubjectName,
                                newSubjectName = result.newState.subjectName,
                                undoToken = token,
                            ),
                        )
                    }
                }
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    val sameScope = current.subTopicId == subTopicId &&
                        current.todoId == null &&
                        distinctTags.isEmpty()
                    if (sameScope) {
                        if (current.isPaused) {
                            timerEngine.resume()
                        }
                    } else {
                        timerEngine.stop(discardOverride = false)
                        timerEngine.start(
                            subjectId = subjectId,
                            mode = mode,
                            subTopicId = subTopicId,
                            tagIds = distinctTags,
                        )
                    }
                }
                else -> {
                    timerEngine.start(
                        subjectId = subjectId,
                        mode = mode,
                        subTopicId = subTopicId,
                        tagIds = distinctTags,
                    )
                }
            }
        }
    }

    override fun saveTodo(
        todoId: String?,
        title: String,
        subjectId: String?,
        subTopicId: String?,
        recurrenceMask: Int,
        notes: String?,
        targetDayKey: StudyDayKey?,
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            val normalizedMask = RecurrenceMask.normalize(recurrenceMask)
            val nowUtcMs = clock.currentWallUtcMs()
            val cleanedNotes = notes?.trim()?.takeIf { it.isNotEmpty() }

            val existing = todoId?.let { id ->
                uiState.value.todayTodos.firstOrNull { it.id == id }
                    ?: repository.observeTodosForDay(todayKey).first().firstOrNull { it.id == id }
            }

            val todoToSave = if (existing != null) {
                existing.copy(
                    title = trimmed,
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    recurrenceMask = normalizedMask,
                    notes = cleanedNotes,
                    targetDayKey = targetDayKey ?: existing.targetDayKey ?: todayKey,
                    updatedAtUtcMs = nowUtcMs,
                )
            } else {
                val currentTodos = repository.observeTodosForDay(todayKey).first()
                val nextSort = (currentTodos.maxOfOrNull { it.sortOrder } ?: -1) + 1
                Todo(
                    id = UuidV7.generate(),
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    title = trimmed,
                    targetDayKey = targetDayKey ?: todayKey,
                    isCompleted = false,
                    completedAtUtcMs = null,
                    recurrenceMask = normalizedMask,
                    sortOrder = nextSort,
                    createdAtUtcMs = nowUtcMs,
                    updatedAtUtcMs = nowUtcMs,
                    notes = cleanedNotes,
                )
            }

            repository.upsertTodo(todoToSave)
        }
    }

    override fun toggleTodoCompleted(todoId: String, completed: Boolean) {
        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            repository.setTodoCompleted(
                todoId = todoId,
                completed = completed,
                forDayKey = todayKey,
            )
        }
    }

    override fun deleteTodo(todoId: String) {
        viewModelScope.launch {
            repository.deleteTodo(todoId)
        }
    }

    override fun startTimerForTodo(todo: Todo) {
        val subjectId = todo.subjectId ?: return
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            val mode = _selectedMode.value

            when {
                current.isActive && !current.isBreak && current.todoId == todo.id -> {
                    if (current.isRunning) {
                        timerEngine.pause()
                    } else {
                        timerEngine.resume()
                    }
                }
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    val result = timerEngine.switchSubject(
                        newSubjectId = subjectId,
                        mode = mode,
                        subTopicId = todo.subTopicId,
                        todoId = todo.id,
                    )
                    val token = result.undoToken
                    if (token != null) {
                        _events.emit(
                            TodayUiEvent.SubjectSwitched(
                                previousSubjectName = token.previousSubjectName,
                                newSubjectName = result.newState.subjectName,
                                undoToken = token,
                            ),
                        )
                    }
                }
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    // Same subject is active without this todo -> stop & re-launch cleanly scoped to todo
                    timerEngine.stop(discardOverride = false)
                    timerEngine.start(
                        subjectId = subjectId,
                        mode = mode,
                        subTopicId = todo.subTopicId,
                        todoId = todo.id,
                    )
                }
                else -> {
                    timerEngine.start(
                        subjectId = subjectId,
                        mode = mode,
                        subTopicId = todo.subTopicId,
                        todoId = todo.id,
                    )
                }
            }
        }
    }

    override fun moveYesterdayTodosToToday(todoIds: List<String>?) {
        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            val ids = todoIds ?: uiState.value.yesterdayUnfinishedTodos
                .map { it.id }
                .ifEmpty {
                    repository.observeYesterdayUnfinishedTodos(todayKey.minusDays(1))
                        .first()
                        .map { it.id }
                }
            if (ids.isEmpty()) return@launch
            repository.moveTodosToDay(todoIds = ids, targetDayKey = todayKey)
        }
    }

    override fun dismissYesterdayTodos(todoIds: List<String>?) {
        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            val ids = todoIds ?: uiState.value.yesterdayUnfinishedTodos
                .map { it.id }
                .ifEmpty {
                    repository.observeYesterdayUnfinishedTodos(todayKey.minusDays(1))
                        .first()
                        .map { it.id }
                }
            if (ids.isEmpty()) return@launch
            repository.dismissTodos(todoIds = ids)
        }
    }

    override fun saveDDayGoal(
        goalId: String?,
        title: String,
        targetDayKey: StudyDayKey,
        targetTotalHours: Double?,
        linkedSubjectIds: Set<String>,
        isPinned: Boolean,
        colorHex: String,
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            val nowUtcMs = clock.currentWallUtcMs()
            val existing = goalId?.let { id ->
                uiState.value.activeDDayGoals.firstOrNull { it.id == id }
                    ?: repository.observeActiveDDayGoals().first().firstOrNull { it.id == id }
            }
            val cleanedHours = targetTotalHours?.takeIf { it > 0.0 }

            val goal = if (existing != null) {
                existing.copy(
                    title = trimmed,
                    targetDayKey = targetDayKey,
                    targetTotalHours = cleanedHours,
                    linkedSubjectIds = linkedSubjectIds,
                    isPinned = isPinned,
                    colorHex = colorHex,
                    updatedAtUtcMs = nowUtcMs,
                )
            } else {
                val allGoals = repository.observeActiveDDayGoals().first()
                val nextSort = (allGoals.maxOfOrNull { it.sortOrder } ?: -1) + 1
                DDayGoal(
                    id = UuidV7.generate(),
                    title = trimmed,
                    targetDayKey = targetDayKey,
                    startDayKey = todayKey,
                    targetTotalHours = cleanedHours,
                    linkedSubjectIds = linkedSubjectIds,
                    isPinned = isPinned,
                    isCompleted = false,
                    createdAtUtcMs = nowUtcMs,
                    updatedAtUtcMs = nowUtcMs,
                    colorHex = colorHex,
                    sortOrder = nextSort,
                )
            }
            repository.upsertDDayGoal(goal)
        }
    }

    override fun setPinnedDDayGoal(goalId: String, pinned: Boolean) {
        viewModelScope.launch {
            repository.setPinnedDDayGoal(goalId = goalId, pinned = pinned)
        }
    }

    override fun deleteDDayGoal(goalId: String) {
        viewModelScope.launch {
            repository.deleteDDayGoal(goalId = goalId)
        }
    }

    override fun toggleTodayRestDay(note: String?) {
        viewModelScope.launch {
            val todayKey = resolveCurrentTodayKey()
            repository.toggleRestDay(dayKey = todayKey, note = note)
        }
    }

    private suspend fun findSubject(subjectId: String): Subject? =
        uiState.value.subjectProgressList.firstOrNull { it.subject.id == subjectId }?.subject
            ?: uiState.value.archivedSubjects.firstOrNull { it.id == subjectId }
            ?: repository.observeAllSubjects().first().firstOrNull { it.id == subjectId }

    private suspend fun resolveCurrentTodayKey(): StudyDayKey {
        timerEngine.liveState.value.studyDayKey?.let { return it }
        if (uiState.value.isLoaded) return uiState.value.todayKey
        val prefs = repository.preferences.first()
        return StudyDayKey.fromInstant(
            instantUtcMs = clock.currentWallUtcMs(),
            zoneId = clock.systemZoneId(),
            dayResetMinutes = prefs.dayResetMinutes,
        )
    }

    // Timer & Display settings mutators (TimerSettingsSheet)

    fun setDayResetMinutes(minutes: Int) {
        viewModelScope.launch {
            val snapped = minutes.coerceIn(
                TimerDefaults.MIN_DAY_RESET_MINUTES,
                TimerDefaults.MAX_DAY_RESET_MINUTES,
            )
            repository.setDayResetMinutes(snapped)
            timerEngine.onSystemTimeOrTimezoneChanged()
        }
    }

    fun setPomodoroFocusMin(minutes: Int) {
        viewModelScope.launch { repository.setPomodoroFocusMin(minutes) }
    }

    fun setPomodoroBreakMin(minutes: Int) {
        viewModelScope.launch { repository.setPomodoroBreakMin(minutes) }
    }

    fun setPomodoroAutoOvertime(enabled: Boolean) {
        viewModelScope.launch { repository.setPomodoroAutoOvertime(enabled) }
    }

    fun setCountdownDefaultMin(minutes: Int) {
        viewModelScope.launch { repository.setCountdownDefaultMin(minutes) }
    }

    fun setDailyTotalGoalSec(seconds: Int) {
        viewModelScope.launch { repository.setDailyTotalGoalSec(seconds.coerceIn(0, 86_400)) }
    }

    fun setActiveTimerFace(faceId: com.nibanus.studytracker.core.model.TimerFaceId) {
        viewModelScope.launch { repository.setActiveTimerFace(faceId) }
    }

    fun setOledDimTimeoutOption(timeoutSec: Int?) {
        viewModelScope.launch {
            if (timeoutSec == null) {
                repository.setOledDimEnabled(false)
            } else {
                repository.setOledDimEnabled(true)
                repository.setOledDimTimeoutSec(timeoutSec)
            }
        }
    }

    fun setOledDimLuminance(luminance: Float) {
        viewModelScope.launch {
            repository.setOledDimLuminance(luminance.coerceIn(0.15f, 0.45f))
        }
    }

    fun setOledDimNightAmber(enabled: Boolean) {
        viewModelScope.launch { repository.setOledDimNightAmber(enabled) }
    }

    fun setOledDimHideSeconds(hide: Boolean) {
        viewModelScope.launch { repository.setOledDimHideSeconds(hide) }
    }

    fun setKeepScreenOnInFocus(enabled: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOnInFocus(enabled) }
    }

    companion object {
        /** Curated 12-slot OKLCH hex codes matching `DarkSubjectPalette` for pure-JVM safety. */
        val SUBJECT_SLOT_HEX_CODES: List<String> = listOf(
            "#6BA3FF", // 0 Cobalt
            "#4FD1A5", // 1 Emerald
            "#F4B860", // 2 Amber
            "#F28482", // 3 Coral
            "#A992FA", // 4 Violet
            "#56C2D6", // 5 Teal
            "#E88BB5", // 6 Rose
            "#92C97D", // 7 Sage
            "#E69B75", // 8 Terracotta
            "#8393F5", // 9 Indigo
            "#D9C066", // 10 Ochre
            "#94A3B8", // 11 Slate
        )
    }
}
