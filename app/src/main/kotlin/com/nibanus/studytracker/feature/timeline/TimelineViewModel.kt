package com.nibanus.studytracker.feature.timeline

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TenMinuteGrid
import com.nibanus.studytracker.core.model.TimelineDayLayout
import com.nibanus.studytracker.core.model.TimelineGridCalculator
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Dual presentation modes for the 24-hour study timeline.
 */
enum class TimelineViewMode(val label: String) {
    CONTINUOUS("Timeline"),
    TEN_MINUTE_GRID("10-Min Grid"),
}

/**
 * Enriched session model prepared for the Timeline log list, continuous canvas, and editor sheet.
 */
@Immutable
data class TimelineSessionItem(
    val details: SessionWithDetails,
    val subjectName: String,
    val colorSlotIndex: Int,
    val subTopicName: String?,
    val tagNames: List<String>,
) {
    val session: StudySession
        get() = details.session
}

/**
 * Aggregated per-subject active study total for the selected logical day, powering the
 * 10-minute grid color legend strip.
 */
@Immutable
data class TimelineSubjectSummary(
    val subjectId: String,
    val name: String,
    val colorSlotIndex: Int,
    val activeMs: Long,
    val sessionCount: Int,
)

/**
 * Complete reactive UI state for the 24-Hour Timeline & Manual Session Editor screen.
 */
@Immutable
data class TimelineUiState(
    val todayKey: StudyDayKey,
    val selectedDayKey: StudyDayKey = todayKey,
    val viewMode: TimelineViewMode = TimelineViewMode.CONTINUOUS,
    val dayLayout: TimelineDayLayout,
    val tenMinuteGrid: TenMinuteGrid,
    val sessions: List<TimelineSessionItem> = emptyList(),
    val subjectSummaries: List<TimelineSubjectSummary> = emptyList(),
    val subjectsById: Map<String, Subject> = emptyMap(),
    val activeSubjects: List<Subject> = emptyList(),
    val allSubjects: List<Subject> = emptyList(),
    val activeSubTopics: List<SubTopic> = emptyList(),
    val activeTags: List<Tag> = emptyList(),
    val restDay: RestDay? = null,
    val totalActiveMs: Long = 0L,
    val totalPausedMs: Long = 0L,
    val sessionCount: Int = 0,
    val preferences: UserPreferences = UserPreferences(),
    val isLoaded: Boolean = false,
) {
    val isViewingToday: Boolean
        get() = selectedDayKey == todayKey

    val canNavigateNext: Boolean
        get() = selectedDayKey < todayKey

    val isRestDay: Boolean
        get() = restDay != null
}

/**
 * One-shot feedback events emitted by [TimelineViewModel] for Snackbar Undo and inline feedback.
 */
sealed interface TimelineUiEvent {
    data class UndoDeleteEvent(
        val sessionId: String,
        val subjectName: String,
    ) : TimelineUiEvent

    data class SessionRestoredEvent(
        val subjectName: String,
    ) : TimelineUiEvent

    data class SessionSavedEvent(
        val message: String,
    ) : TimelineUiEvent

    data class ActionErrorEvent(
        val message: String,
    ) : TimelineUiEvent
}

private data class TimelineDayObservation(
    val todayKey: StudyDayKey,
    val selectedDayKey: StudyDayKey,
    val sessionsWithDetails: List<SessionWithDetails>,
    val activeSegments: List<ActiveSegment>,
    val restDay: RestDay?,
    val preferences: UserPreferences,
)

private data class TimelineTaxonomySnapshot(
    val allSubjects: List<Subject>,
    val activeSubTopics: List<SubTopic>,
    val activeTags: List<Tag>,
    val viewMode: TimelineViewMode,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel internal constructor(
    private val repository: StudyTrackerRepository,
    val clock: MonotonicClock,
    private val computationDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @Inject
    constructor(
        repository: StudyTrackerRepository,
        clock: MonotonicClock,
    ) : this(
        repository = repository,
        clock = clock,
        computationDispatcher = Dispatchers.Default,
    )

    private val initialTodayKey: StudyDayKey = StudyDayKey.fromInstant(
        instantUtcMs = clock.currentWallUtcMs(),
        zoneId = clock.systemZoneId(),
        dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
    )

    @Volatile
    private var latestTodayKey: StudyDayKey = initialTodayKey

    /**
     * `null` means "follow today automatically" so midnight / day-reset rollovers advance seamlessly.
     * A non-null key represents a past logical day explicitly selected by the user.
     */
    private val selectedDayOverride = MutableStateFlow<StudyDayKey?>(null)
    private val viewModeState = MutableStateFlow(TimelineViewMode.CONTINUOUS)

    private val deletedSubjectNames = ConcurrentHashMap<String, String>()

    private val _events = MutableSharedFlow<TimelineUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TimelineUiEvent> = _events.asSharedFlow()

    private val todayKeyFlow = observeCurrentStudyDayKey(repository.preferences, clock)
        .onEach { todayKey -> latestTodayKey = todayKey }

    private val daySelectionFlow = combine(
        todayKeyFlow,
        selectedDayOverride,
    ) { todayKey, override ->
        val resolved = when {
            override == null -> todayKey
            override >= todayKey -> todayKey
            else -> override
        }
        todayKey to resolved
    }.distinctUntilChanged()

    private val dayObservationFlow = daySelectionFlow.flatMapLatest { (todayKey, selectedDayKey) ->
        combine(
            repository.observeSessionsWithDetailsForDay(selectedDayKey),
            repository.observeActiveSegmentsForDay(selectedDayKey),
            repository.observeRestDay(selectedDayKey),
            repository.preferences,
        ) { sessionsWithDetails, activeSegments, restDay, preferences ->
            TimelineDayObservation(
                todayKey = todayKey,
                selectedDayKey = selectedDayKey,
                sessionsWithDetails = sessionsWithDetails,
                activeSegments = activeSegments,
                restDay = restDay,
                preferences = preferences,
            )
        }
    }

    private val taxonomyAndModeFlow = combine(
        repository.observeAllSubjects(),
        repository.observeAllActiveSubTopics(),
        repository.observeActiveTags(),
        viewModeState,
    ) { allSubjects, activeSubTopics, activeTags, viewMode ->
        TimelineTaxonomySnapshot(
            allSubjects = allSubjects,
            activeSubTopics = activeSubTopics,
            activeTags = activeTags,
            viewMode = viewMode,
        )
    }

    val uiState: StateFlow<TimelineUiState> = combine(
        dayObservationFlow,
        taxonomyAndModeFlow,
    ) { dayObs, taxonomy ->
        buildUiState(dayObs, taxonomy)
    }
        .flowOn(computationDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = createEmptyInitialState(initialTodayKey),
        )

    private fun createEmptyInitialState(dayKey: StudyDayKey): TimelineUiState {
        val zoneId = clock.systemZoneId()
        val resetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES
        return TimelineUiState(
            todayKey = dayKey,
            selectedDayKey = dayKey,
            viewMode = TimelineViewMode.CONTINUOUS,
            dayLayout = TimelineGridCalculator.computeTimelineLayout(
                studyDayKey = dayKey,
                sessions = emptyList(),
                zoneId = zoneId,
                dayResetMinutes = resetMinutes,
            ),
            tenMinuteGrid = TimelineGridCalculator.computeTenMinuteGrid(
                studyDayKey = dayKey,
                activeSegments = emptyList(),
                zoneId = zoneId,
                dayResetMinutes = resetMinutes,
            ),
            isLoaded = false,
        )
    }

    private fun buildUiState(
        dayObs: TimelineDayObservation,
        taxonomy: TimelineTaxonomySnapshot,
    ): TimelineUiState {
        val zoneId = clock.systemZoneId()
        val dayResetMinutes = dayObs.preferences.dayResetMinutes

        val activeSessions = dayObs.sessionsWithDetails
            .filter { it.session.deletedAtMs == null }
            .sortedBy { it.session.startUtcMs }

        val dayLayout = TimelineGridCalculator.computeTimelineLayout(
            studyDayKey = dayObs.selectedDayKey,
            sessions = activeSessions,
            zoneId = zoneId,
            dayResetMinutes = dayResetMinutes,
        )

        val tenMinuteGrid = if (dayObs.activeSegments.isNotEmpty() || activeSessions.isEmpty()) {
            TimelineGridCalculator.computeTenMinuteGrid(
                studyDayKey = dayObs.selectedDayKey,
                activeSegments = dayObs.activeSegments,
                zoneId = zoneId,
                dayResetMinutes = dayResetMinutes,
            )
        } else {
            TimelineGridCalculator.computeTenMinuteGridFromSessions(
                studyDayKey = dayObs.selectedDayKey,
                sessions = activeSessions,
                zoneId = zoneId,
                dayResetMinutes = dayResetMinutes,
            )
        }

        val subjectsById = taxonomy.allSubjects.associateBy { it.id }
        val activeSubjects = taxonomy.allSubjects
            .filter { !it.isArchived && it.deletedAtMs == null }
            .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs })
        val subTopicsById = taxonomy.activeSubTopics.associateBy { it.id }
        val tagsById = taxonomy.activeTags.associateBy { it.id }

        val sessionItems = activeSessions
            .sortedByDescending { it.session.startUtcMs }
            .map { details ->
                val subject = subjectsById[details.session.subjectId]
                val subTopicName = details.session.subTopicId?.let { subTopicsById[it]?.name }
                val tagNames = details.tagIds.mapNotNull { tagsById[it]?.name }
                TimelineSessionItem(
                    details = details,
                    subjectName = subject?.name ?: "Study Session",
                    colorSlotIndex = subject?.colorSlotIndex ?: 0,
                    subTopicName = subTopicName,
                    tagNames = tagNames,
                )
            }

        val subjectSummaries = activeSessions
            .groupBy { it.session.subjectId }
            .map { (subjectId, list) ->
                val subject = subjectsById[subjectId]
                TimelineSubjectSummary(
                    subjectId = subjectId,
                    name = subject?.name ?: "Study Session",
                    colorSlotIndex = subject?.colorSlotIndex ?: 0,
                    activeMs = list.sumOf { it.session.activeDurationMs },
                    sessionCount = list.size,
                )
            }
            .sortedByDescending { it.activeMs }

        return TimelineUiState(
            todayKey = dayObs.todayKey,
            selectedDayKey = dayObs.selectedDayKey,
            viewMode = taxonomy.viewMode,
            dayLayout = dayLayout,
            tenMinuteGrid = tenMinuteGrid,
            sessions = sessionItems,
            subjectSummaries = subjectSummaries,
            subjectsById = subjectsById,
            activeSubjects = activeSubjects,
            allSubjects = taxonomy.allSubjects,
            activeSubTopics = taxonomy.activeSubTopics,
            activeTags = taxonomy.activeTags,
            restDay = dayObs.restDay,
            totalActiveMs = activeSessions.sumOf { it.session.activeDurationMs },
            totalPausedMs = activeSessions.sumOf { it.session.pausedDurationMs },
            sessionCount = activeSessions.size,
            preferences = dayObs.preferences,
            isLoaded = true,
        )
    }

    // -------------------------------------------------------------------------
    // Day Navigation & View Mode
    // -------------------------------------------------------------------------

    fun previousDay() {
        val current = currentSelectedDayKey()
        selectedDayOverride.value = current.minusDays(1)
    }

    fun nextDay() {
        val today = latestTodayKey
        val current = currentSelectedDayKey()
        if (current >= today) return
        val next = current.plusDays(1)
        selectedDayOverride.value = if (next >= today) null else next
    }

    fun jumpToToday() {
        selectedDayOverride.value = null
    }

    fun selectDay(dayKey: StudyDayKey) {
        val today = latestTodayKey
        selectedDayOverride.value = if (dayKey >= today) null else dayKey
    }

    fun setViewMode(mode: TimelineViewMode) {
        viewModeState.value = mode
    }

    fun toggleViewMode() {
        viewModeState.value = when (viewModeState.value) {
            TimelineViewMode.CONTINUOUS -> TimelineViewMode.TEN_MINUTE_GRID
            TimelineViewMode.TEN_MINUTE_GRID -> TimelineViewMode.CONTINUOUS
        }
    }

    private fun currentSelectedDayKey(): StudyDayKey {
        val today = latestTodayKey
        val override = selectedDayOverride.value
        return when {
            override == null -> today
            override >= today -> today
            else -> override
        }
    }

    // -------------------------------------------------------------------------
    // Manual Session Mutations (backed atomically by SessionEditorService)
    // -------------------------------------------------------------------------

    fun addManualSession(
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
        startUtcMs: Long,
        endUtcMs: Long,
        note: String? = null,
    ): Boolean {
        if (subjectId.isBlank()) {
            _events.tryEmit(TimelineUiEvent.ActionErrorEvent("Select a subject before logging a session"))
            return false
        }
        if (endUtcMs <= startUtcMs) {
            _events.tryEmit(TimelineUiEvent.ActionErrorEvent("End time must be after start time"))
            return false
        }

        val zoneId = clock.systemZoneId()
        viewModelScope.launch {
            runCatching {
                repository.addManualSession(
                    subjectId = subjectId,
                    subTopicId = subTopicId,
                    tagIds = tagIds,
                    startUtcMs = startUtcMs,
                    endUtcMs = endUtcMs,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    zoneId = zoneId,
                )
            }.onSuccess {
                val subjectName = uiState.value.subjectsById[subjectId]?.name ?: "Session"
                _events.tryEmit(TimelineUiEvent.SessionSavedEvent("Logged $subjectName"))
            }.onFailure { error ->
                _events.tryEmit(
                    TimelineUiEvent.ActionErrorEvent(error.message ?: "Unable to log manual session"),
                )
            }
        }
        return true
    }

    fun editSession(
        sessionId: String,
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
        startUtcMs: Long,
        endUtcMs: Long,
        note: String? = null,
    ): Boolean {
        if (sessionId.isBlank() || subjectId.isBlank()) {
            _events.tryEmit(TimelineUiEvent.ActionErrorEvent("Select a valid subject to save changes"))
            return false
        }
        if (endUtcMs <= startUtcMs) {
            _events.tryEmit(TimelineUiEvent.ActionErrorEvent("End time must be after start time"))
            return false
        }

        val zoneId = clock.systemZoneId()
        viewModelScope.launch {
            runCatching {
                repository.editSession(
                    sessionId = sessionId,
                    newSubjectId = subjectId,
                    newSubTopicId = subTopicId,
                    newTagIds = tagIds,
                    newStartUtcMs = startUtcMs,
                    newEndUtcMs = endUtcMs,
                    newNote = note?.trim()?.takeIf { it.isNotEmpty() },
                    zoneId = zoneId,
                )
            }.onSuccess {
                _events.tryEmit(TimelineUiEvent.SessionSavedEvent("Session updated"))
            }.onFailure { error ->
                _events.tryEmit(
                    TimelineUiEvent.ActionErrorEvent(error.message ?: "Unable to update session"),
                )
            }
        }
        return true
    }

    fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String? = null,
    ): Boolean {
        if (sessionId.isBlank()) {
            _events.tryEmit(TimelineUiEvent.ActionErrorEvent("Session unavailable for splitting"))
            return false
        }
        val knownSession = uiState.value.sessions.firstOrNull { it.session.id == sessionId }?.session
        if (knownSession != null && (splitUtcMs <= knownSession.startUtcMs || splitUtcMs >= knownSession.endUtcMs)) {
            _events.tryEmit(
                TimelineUiEvent.ActionErrorEvent("Split time must fall strictly inside the session"),
            )
            return false
        }

        val zoneId = clock.systemZoneId()
        viewModelScope.launch {
            runCatching {
                repository.splitSession(
                    sessionId = sessionId,
                    splitUtcMs = splitUtcMs,
                    secondHalfSubjectId = secondHalfSubjectId,
                    zoneId = zoneId,
                )
            }.onSuccess {
                _events.tryEmit(TimelineUiEvent.SessionSavedEvent("Session split into 2 parts"))
            }.onFailure { error ->
                _events.tryEmit(
                    TimelineUiEvent.ActionErrorEvent(error.message ?: "Unable to split session"),
                )
            }
        }
        return true
    }

    fun deleteSession(sessionId: String) {
        if (sessionId.isBlank()) return
        val cachedName = uiState.value.sessions
            .firstOrNull { it.session.id == sessionId }
            ?.subjectName

        viewModelScope.launch {
            val resolvedName = cachedName ?: run {
                val loaded = repository.getSessionWithDetails(sessionId)
                loaded?.session?.subjectId?.let { uiState.value.subjectsById[it]?.name } ?: "Study Session"
            }

            runCatching {
                repository.softDeleteSession(sessionId)
            }.onSuccess { deleted ->
                if (deleted) {
                    deletedSubjectNames[sessionId] = resolvedName
                    _events.tryEmit(
                        TimelineUiEvent.UndoDeleteEvent(
                            sessionId = sessionId,
                            subjectName = resolvedName,
                        ),
                    )
                }
            }.onFailure { error ->
                _events.tryEmit(
                    TimelineUiEvent.ActionErrorEvent(error.message ?: "Unable to delete session"),
                )
            }
        }
    }

    fun undoDeleteSession(sessionId: String) {
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            runCatching {
                repository.restoreDeletedSession(sessionId)
            }.onSuccess { restored ->
                if (restored) {
                    val subjectName = deletedSubjectNames.remove(sessionId) ?: "Study Session"
                    _events.tryEmit(TimelineUiEvent.SessionRestoredEvent(subjectName))
                }
            }.onFailure { error ->
                _events.tryEmit(
                    TimelineUiEvent.ActionErrorEvent(error.message ?: "Unable to restore session"),
                )
            }
        }
    }
}
