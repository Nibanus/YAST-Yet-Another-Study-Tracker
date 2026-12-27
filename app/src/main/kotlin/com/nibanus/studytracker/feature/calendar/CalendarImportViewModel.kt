package com.nibanus.studytracker.feature.calendar

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.calendar.CalendarDeviceSource
import com.nibanus.studytracker.calendar.CalendarUrlSource
import com.nibanus.studytracker.calendar.readStreamBounded
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.calendar.CalendarDateWindow
import com.nibanus.studytracker.core.model.calendar.CalendarImportCandidate
import com.nibanus.studytracker.core.model.calendar.CalendarImportPlanner
import com.nibanus.studytracker.core.model.calendar.CalendarImportResult
import com.nibanus.studytracker.core.model.calendar.CalendarImportTarget
import com.nibanus.studytracker.core.model.calendar.DeviceCalendarAccount
import com.nibanus.studytracker.core.model.calendar.IcsCalendarParser
import com.nibanus.studytracker.core.model.calendar.ParsedCalendarEvent
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.widget.StudyTrackerWidgetUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Wizard step inside the full-screen Apple-calm Calendar Import flow.
 */
enum class CalendarImportStep {
    SOURCE,
    PREVIEW,
    COMPLETE,
}

/**
 * Filter chips on the Preview step so users can focus on specific destination types.
 */
enum class PreviewFilter(val label: String) {
    ALL("All"),
    SESSIONS("Sessions"),
    TODOS("Todos"),
    D_DAYS("D-Days"),
}

/**
 * Complete immutable UI state driving [CalendarImportScreen].
 */
@Immutable
data class CalendarImportUiState(
    val step: CalendarImportStep = CalendarImportStep.SOURCE,
    val dateWindow: CalendarDateWindow = CalendarDateWindow.PAST_30_TO_NEXT_30,
    val hasCalendarPermission: Boolean = false,
    val deviceCalendars: List<DeviceCalendarAccount> = emptyList(),
    val selectedCalendarIds: Set<Long> = emptySet(),
    val icalUrlInput: String = "",
    val hasSavedIcalUrl: Boolean = false,
    val subjects: List<Subject> = emptyList(),
    val defaultSubjectId: String? = null,
    val sourceLabel: String = "",
    val candidates: List<CalendarImportCandidate> = emptyList(),
    val previewFilter: PreviewFilter = PreviewFilter.ALL,
    val isLoading: Boolean = false,
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val importResult: CalendarImportResult? = null,
) {
    val selectedCount: Int
        get() = candidates.count { it.isSelected }

    val selectedSessionCount: Int
        get() = candidates.count { it.isSelected && it.target == CalendarImportTarget.STUDY_SESSION }

    val selectedTodoCount: Int
        get() = candidates.count { it.isSelected && it.target == CalendarImportTarget.TODO }

    val selectedDDayCount: Int
        get() = candidates.count { it.isSelected && it.target == CalendarImportTarget.D_DAY_GOAL }

    val duplicateCount: Int
        get() = candidates.count { it.isDuplicate }

    val filteredCandidates: List<CalendarImportCandidate>
        get() = when (previewFilter) {
            PreviewFilter.ALL -> candidates
            PreviewFilter.SESSIONS -> candidates.filter { it.target == CalendarImportTarget.STUDY_SESSION }
            PreviewFilter.TODOS -> candidates.filter { it.target == CalendarImportTarget.TODO }
            PreviewFilter.D_DAYS -> candidates.filter { it.target == CalendarImportTarget.D_DAY_GOAL }
        }
}

private data class ExistingImportSnapshot(
    val sessions: List<StudySession>,
    val todos: List<Todo>,
    val dDays: List<DDayGoal>,
    val dayResetMinutes: Int,
    val zoneId: ZoneId,
)

/**
 * Pure-JVM testable ViewModel orchestrating Phone Calendar, HTTPS iCal URL, and `.ics`/`.zip`
 * imports with deterministic classification, subject matching, duplicate detection, and atomic
 * Room persistence + Glance widget refresh.
 */
@HiltViewModel
class CalendarImportViewModel internal constructor(
    private val repository: StudyTrackerRepository,
    private val deviceSource: CalendarDeviceSource,
    private val urlSource: CalendarUrlSource,
    private val clock: MonotonicClock,
    private val refreshWidgets: suspend () -> Unit,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    @Inject
    constructor(
        repository: StudyTrackerRepository,
        deviceSource: CalendarDeviceSource,
        urlSource: CalendarUrlSource,
        clock: MonotonicClock,
        widgetUpdater: StudyTrackerWidgetUpdater,
    ) : this(
        repository = repository,
        deviceSource = deviceSource,
        urlSource = urlSource,
        clock = clock,
        refreshWidgets = { runCatching { widgetUpdater.updateAllWidgets() } },
        ioDispatcher = Dispatchers.IO,
    )

    private val _uiState = MutableStateFlow(
        CalendarImportUiState(
            hasCalendarPermission = deviceSource.hasCalendarPermission(),
        ),
    )
    val uiState: StateFlow<CalendarImportUiState> = _uiState.asStateFlow()

    private var latestPreferences: UserPreferences = UserPreferences()
    private var hasUserEditedIcalUrl: Boolean = false
    private var existingSnapshot: ExistingImportSnapshot? = null
    private val explicitNameMatchedKeys = HashSet<String>()
    private val manuallyAssignedSubjectKeys = HashSet<String>()

    init {
        viewModelScope.launch {
            repository.observeActiveSubjects().collect { subjects ->
                val sorted = subjects
                    .filter { !it.isArchived && it.deletedAtMs == null }
                    .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs })
                _uiState.update { state ->
                    val resolvedDefault = resolveDefaultSubjectId(
                        currentDefaultId = state.defaultSubjectId,
                        lastStudiedSubjectId = latestPreferences.lastStudiedSubjectId,
                        subjects = sorted,
                    )
                    state.copy(
                        subjects = sorted,
                        defaultSubjectId = resolvedDefault,
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                latestPreferences = prefs
                val savedUrl = prefs.calendarIcalFeedUrl?.trim().orEmpty()
                _uiState.update { state ->
                    val nextInput = if (!hasUserEditedIcalUrl && state.icalUrlInput.isBlank() && savedUrl.isNotEmpty()) {
                        savedUrl
                    } else {
                        state.icalUrlInput
                    }
                    val nextDefault = resolveDefaultSubjectId(
                        currentDefaultId = state.defaultSubjectId,
                        lastStudiedSubjectId = prefs.lastStudiedSubjectId,
                        subjects = state.subjects,
                    )
                    state.copy(
                        icalUrlInput = nextInput,
                        hasSavedIcalUrl = savedUrl.isNotEmpty(),
                        defaultSubjectId = nextDefault,
                    )
                }
            }
        }

        if (_uiState.value.hasCalendarPermission) {
            refreshCalendarPermissionAndLoad()
        }
    }

    /**
     * Called when [CalendarImportScreen] becomes visible so reopening after a prior completed
     * import starts cleanly on [CalendarImportStep.SOURCE] and picks up any updated permission state.
     */
    fun onScreenOpened() {
        val current = _uiState.value
        if (current.step == CalendarImportStep.COMPLETE) {
            resetForAnotherImport()
        }
        val granted = deviceSource.hasCalendarPermission()
        _uiState.update { it.copy(hasCalendarPermission = granted) }
        if (granted && _uiState.value.deviceCalendars.isEmpty() && !_uiState.value.isLoading) {
            refreshCalendarPermissionAndLoad()
        }
    }

    /**
     * Re-checks `READ_CALENDAR` permission and loads the device's synced calendars on [ioDispatcher].
     */
    fun refreshCalendarPermissionAndLoad() {
        val granted = deviceSource.hasCalendarPermission()
        _uiState.update { it.copy(hasCalendarPermission = granted, errorMessage = null) }
        if (!granted) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = withContext(ioDispatcher) { deviceSource.loadCalendars() }
            result.fold(
                onSuccess = { calendars ->
                    _uiState.update { state ->
                        val validExisting = state.selectedCalendarIds.filter { id ->
                            calendars.any { it.id == id }
                        }.toSet()
                        val defaultSelection = when {
                            validExisting.isNotEmpty() -> validExisting
                            calendars.any { it.isPrimary } -> calendars.filter { it.isPrimary }.map { it.id }.toSet()
                            else -> calendars.map { it.id }.toSet()
                        }
                        state.copy(
                            hasCalendarPermission = true,
                            deviceCalendars = calendars,
                            selectedCalendarIds = defaultSelection,
                            isLoading = false,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            hasCalendarPermission = deviceSource.hasCalendarPermission(),
                            isLoading = false,
                            errorMessage = error.message?.takeIf { it.isNotBlank() }
                                ?: "Could not load calendars from this device.",
                        )
                    }
                },
            )
        }
    }

    fun toggleDeviceCalendar(calendarId: Long) {
        _uiState.update { state ->
            val updated = if (calendarId in state.selectedCalendarIds) {
                state.selectedCalendarIds - calendarId
            } else {
                state.selectedCalendarIds + calendarId
            }
            state.copy(selectedCalendarIds = updated, errorMessage = null)
        }
    }

    fun selectDateWindow(window: CalendarDateWindow) {
        _uiState.update { it.copy(dateWindow = window, errorMessage = null) }
    }

    fun onIcalUrlInputChange(value: String) {
        hasUserEditedIcalUrl = true
        _uiState.update { it.copy(icalUrlInput = value, errorMessage = null) }
    }

    fun clearSavedIcalUrl() {
        hasUserEditedIcalUrl = true
        viewModelScope.launch {
            withContext(ioDispatcher) {
                repository.setCalendarIcalFeedUrl(null)
            }
            _uiState.update {
                it.copy(
                    icalUrlInput = "",
                    hasSavedIcalUrl = false,
                    errorMessage = null,
                )
            }
        }
    }

    /**
     * Loads expanded events from selected local Android calendars and advances to [CalendarImportStep.PREVIEW].
     */
    fun loadFromDeviceCalendars() {
        val current = _uiState.value
        if (current.isLoading || current.isImporting) return
        if (!deviceSource.hasCalendarPermission()) {
            _uiState.update {
                it.copy(
                    hasCalendarPermission = false,
                    errorMessage = "Grant Calendar access first to preview phone calendars.",
                )
            }
            return
        }
        val selectedIds = current.selectedCalendarIds
        if (selectedIds.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one calendar to preview.") }
            return
        }

        val selectedNames = current.deviceCalendars
            .filter { it.id in selectedIds }
            .map { it.displayName }
        val sourceLabel = when (selectedNames.size) {
            1 -> selectedNames.first()
            0 -> "Phone Calendar"
            else -> "Phone Calendar (${selectedNames.size} calendars)"
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val nowUtcMs = clock.currentWallUtcMs()
            val zoneId = clock.systemZoneId()
            val (windowStartUtcMs, windowEndUtcMs) = current.dateWindow.resolveBoundsUtcMs(nowUtcMs, zoneId)

            val eventsResult = withContext(ioDispatcher) {
                deviceSource.loadEvents(
                    calendarIds = selectedIds,
                    windowStartUtcMs = windowStartUtcMs,
                    windowEndUtcMs = windowEndUtcMs,
                )
            }

            eventsResult.fold(
                onSuccess = { events ->
                    preparePreviewFromEvents(
                        events = events,
                        sourceLabel = sourceLabel,
                        emptyMessage = "No events found in ${current.dateWindow.label}. Try a wider date window.",
                        windowStartUtcMs = windowStartUtcMs,
                        windowEndUtcMs = windowEndUtcMs,
                        nowUtcMs = nowUtcMs,
                        zoneId = zoneId,
                    )
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Failed to read events from phone calendar.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Fetches an HTTPS iCal feed, parses `.ics` / `.zip` bytes, optionally persists the normalized
     * URL on success, and advances to [CalendarImportStep.PREVIEW].
     */
    fun loadFromIcalUrl(saveUrlOnSuccess: Boolean = true) {
        val current = _uiState.value
        if (current.isLoading || current.isImporting) return

        val rawUrl = current.icalUrlInput.trim()
        val normalizedUrl = IcsCalendarParser.validateAndNormalizeIcalUrl(rawUrl).getOrElse { error ->
            _uiState.update {
                it.copy(
                    errorMessage = error.message?.takeIf { msg -> msg.isNotBlank() }
                        ?: "Enter a valid https:// or webcal:// calendar link.",
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val nowUtcMs = clock.currentWallUtcMs()
            val zoneId = clock.systemZoneId()
            val (windowStartUtcMs, windowEndUtcMs) = current.dateWindow.resolveBoundsUtcMs(nowUtcMs, zoneId)

            val parseOutcome = withContext(ioDispatcher) {
                val bytes = urlSource.fetch(normalizedUrl).getOrElse { error ->
                    return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(error)
                }
                val docs = IcsCalendarParser.extractIcsDocumentsFromBytes(
                    bytes = bytes,
                    fileNameHint = "calendar.ics",
                ).getOrElse { error ->
                    return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(error)
                }
                val events = parseDocumentsInWindow(
                    documents = docs,
                    windowStartUtcMs = windowStartUtcMs,
                    windowEndUtcMs = windowEndUtcMs,
                    zoneId = zoneId,
                )
                if (saveUrlOnSuccess) {
                    repository.setCalendarIcalFeedUrl(normalizedUrl)
                }
                val resolvedName = events.firstOrNull()?.calendarName?.takeIf { name ->
                    events.all { it.calendarName == name }
                } ?: "iCal Feed"
                Result.success(events to resolvedName)
            }

            parseOutcome.fold(
                onSuccess = { (events, label) ->
                    _uiState.update { state ->
                        state.copy(
                            icalUrlInput = normalizedUrl,
                            hasSavedIcalUrl = saveUrlOnSuccess || state.hasSavedIcalUrl,
                        )
                    }
                    preparePreviewFromEvents(
                        events = events,
                        sourceLabel = label,
                        emptyMessage = "No events found in ${current.dateWindow.label} for this calendar link. Try a wider date window.",
                        windowStartUtcMs = windowStartUtcMs,
                        windowEndUtcMs = windowEndUtcMs,
                        nowUtcMs = nowUtcMs,
                        zoneId = zoneId,
                    )
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Could not load calendar link.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Reads a user-picked `.ics` or Google Calendar `.zip` stream strictly on [ioDispatcher] with
     * the hard 15 MB [IcsCalendarParser.MAX_ICAL_BYTES] ceiling, parses events, and advances to
     * [CalendarImportStep.PREVIEW].
     */
    fun loadFromIcsStream(
        fileName: String?,
        streamProvider: () -> InputStream?,
    ) {
        val current = _uiState.value
        if (current.isLoading || current.isImporting) return

        val cleanFileName = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: "calendar.ics"

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val nowUtcMs = clock.currentWallUtcMs()
            val zoneId = clock.systemZoneId()
            val (windowStartUtcMs, windowEndUtcMs) = current.dateWindow.resolveBoundsUtcMs(nowUtcMs, zoneId)

            val parseOutcome = withContext(ioDispatcher) {
                val stream = try {
                    streamProvider()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(
                        IllegalStateException("Could not open selected file.", e),
                    )
                } ?: return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(
                    IllegalStateException("Selected calendar file could not be opened."),
                )

                val bytes = readStreamBounded(
                    inputStream = stream,
                    maxBytes = IcsCalendarParser.MAX_ICAL_BYTES,
                ).getOrElse { error ->
                    return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(error)
                }

                val docs = IcsCalendarParser.extractIcsDocumentsFromBytes(
                    bytes = bytes,
                    fileNameHint = cleanFileName,
                ).getOrElse { error ->
                    return@withContext Result.failure<Pair<List<ParsedCalendarEvent>, String>>(error)
                }

                val events = parseDocumentsInWindow(
                    documents = docs,
                    windowStartUtcMs = windowStartUtcMs,
                    windowEndUtcMs = windowEndUtcMs,
                    zoneId = zoneId,
                )
                val label = if (docs.size > 1) {
                    "$cleanFileName (${docs.size} calendars)"
                } else {
                    events.firstOrNull()?.calendarName?.takeIf { it.isNotBlank() } ?: cleanFileName
                }
                Result.success(events to label)
            }

            parseOutcome.fold(
                onSuccess = { (events, label) ->
                    preparePreviewFromEvents(
                        events = events,
                        sourceLabel = label,
                        emptyMessage = "No events found in ${current.dateWindow.label} inside $cleanFileName. Try a wider date window.",
                        windowStartUtcMs = windowStartUtcMs,
                        windowEndUtcMs = windowEndUtcMs,
                        nowUtcMs = nowUtcMs,
                        zoneId = zoneId,
                    )
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Could not parse calendar file.",
                        )
                    }
                },
            )
        }
    }

    fun setPreviewFilter(filter: PreviewFilter) {
        _uiState.update { it.copy(previewFilter = filter) }
    }

    /**
     * Updates the default fallback subject and reassigns selected [CalendarImportTarget.STUDY_SESSION]
     * candidates that were inheriting the previous default (or had no subject), while preserving
     * explicitly title/calendar-matched or manually pinned subjects.
     */
    fun setDefaultSubject(subjectId: String) {
        _uiState.update { state ->
            if (state.subjects.none { it.id == subjectId }) return@update state
            val previousDefaultId = state.defaultSubjectId
            val updatedCandidates = state.candidates.map { candidate ->
                val isEligibleSession = candidate.target == CalendarImportTarget.STUDY_SESSION &&
                    candidate.isSelected &&
                    candidate.key !in manuallyAssignedSubjectKeys &&
                    candidate.key !in explicitNameMatchedKeys &&
                    (candidate.matchedSubjectId == null || candidate.matchedSubjectId == previousDefaultId)
                if (isEligibleSession) {
                    candidate.copy(matchedSubjectId = subjectId)
                } else {
                    candidate
                }
            }
            state.copy(
                defaultSubjectId = subjectId,
                candidates = updatedCandidates,
                errorMessage = null,
            )
        }
    }

    fun toggleCandidateSelection(key: String) {
        _uiState.update { state ->
            state.copy(
                candidates = state.candidates.map { candidate ->
                    if (candidate.key == key) {
                        candidate.copy(isSelected = !candidate.isSelected)
                    } else {
                        candidate
                    }
                },
                errorMessage = null,
            )
        }
    }

    fun cycleCandidateTarget(key: String) {
        val candidate = _uiState.value.candidates.firstOrNull { it.key == key } ?: return
        val canBeSession = isImportableAsStudySession(candidate.event)
        val nextTarget = if (!canBeSession) {
            when (candidate.target) {
                CalendarImportTarget.TODO -> CalendarImportTarget.D_DAY_GOAL
                CalendarImportTarget.D_DAY_GOAL,
                CalendarImportTarget.STUDY_SESSION,
                -> CalendarImportTarget.TODO
            }
        } else {
            when (candidate.target) {
                CalendarImportTarget.STUDY_SESSION -> CalendarImportTarget.TODO
                CalendarImportTarget.TODO -> CalendarImportTarget.D_DAY_GOAL
                CalendarImportTarget.D_DAY_GOAL -> CalendarImportTarget.STUDY_SESSION
            }
        }
        setCandidateTarget(key = key, target = nextTarget)
    }

    fun setCandidateTarget(key: String, target: CalendarImportTarget) {
        val snapshot = existingSnapshot
        _uiState.update { state ->
            val fallbackSubjectId = state.defaultSubjectId ?: state.subjects.firstOrNull()?.id
            val updated = state.candidates.map { candidate ->
                if (candidate.key != key) {
                    candidate
                } else {
                    val duplicateReason = snapshot?.let { snap ->
                        CalendarImportPlanner.findDuplicateReason(
                            event = candidate.event,
                            target = target,
                            existingSessions = snap.sessions,
                            existingTodos = snap.todos,
                            existingDDays = snap.dDays,
                            dayResetMinutes = snap.dayResetMinutes,
                            zoneId = snap.zoneId,
                        )
                    }
                    val nextSubjectId = if (target == CalendarImportTarget.STUDY_SESSION && candidate.matchedSubjectId == null) {
                        fallbackSubjectId
                    } else {
                        candidate.matchedSubjectId
                    }
                    val wasDuplicate = candidate.isDuplicate
                    val nowDuplicate = duplicateReason != null
                    val nextSelected = when {
                        wasDuplicate && !nowDuplicate -> true
                        else -> candidate.isSelected
                    }
                    candidate.copy(
                        target = target,
                        matchedSubjectId = nextSubjectId,
                        isDuplicate = nowDuplicate,
                        duplicateReason = duplicateReason,
                        isSelected = nextSelected,
                    )
                }
            }
            state.copy(candidates = updated, errorMessage = null)
        }
    }

    fun setCandidateSubject(key: String, subjectId: String?) {
        manuallyAssignedSubjectKeys.add(key)
        _uiState.update { state ->
            state.copy(
                candidates = state.candidates.map { candidate ->
                    if (candidate.key == key) {
                        candidate.copy(matchedSubjectId = subjectId)
                    } else {
                        candidate
                    }
                },
                errorMessage = null,
            )
        }
    }

    fun selectAllNew() {
        _uiState.update { state ->
            state.copy(
                candidates = state.candidates.map { candidate ->
                    candidate.copy(isSelected = !candidate.isDuplicate)
                },
                errorMessage = null,
            )
        }
    }

    fun deselectAll() {
        _uiState.update { state ->
            state.copy(
                candidates = state.candidates.map { candidate ->
                    candidate.copy(isSelected = false)
                },
                errorMessage = null,
            )
        }
    }

    fun backToSource() {
        _uiState.update {
            it.copy(
                step = CalendarImportStep.SOURCE,
                errorMessage = null,
            )
        }
    }

    fun resetForAnotherImport() {
        existingSnapshot = null
        explicitNameMatchedKeys.clear()
        manuallyAssignedSubjectKeys.clear()
        _uiState.update {
            it.copy(
                step = CalendarImportStep.SOURCE,
                sourceLabel = "",
                candidates = emptyList(),
                previewFilter = PreviewFilter.ALL,
                isLoading = false,
                isImporting = false,
                errorMessage = null,
                importResult = null,
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /**
     * Persists every selected preview candidate into Room on [ioDispatcher] (`addManualSession`,
     * `upsertTodo`, `upsertDDayGoal`), refreshes Glance widgets, and transitions to
     * [CalendarImportStep.COMPLETE].
     */
    fun executeImport() {
        val state = _uiState.value
        if (state.isImporting || state.isLoading) return

        val selected = state.candidates.filter { it.isSelected }
        if (selected.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one item to import.") }
            return
        }

        val fallbackSubjectId = state.defaultSubjectId ?: state.subjects.firstOrNull()?.id
        val hasSelectedSessionWithoutSubject = selected.any { candidate ->
            candidate.target == CalendarImportTarget.STUDY_SESSION &&
                (candidate.matchedSubjectId ?: fallbackSubjectId) == null
        }
        if (hasSelectedSessionWithoutSubject) {
            _uiState.update {
                it.copy(
                    errorMessage = "Create a subject on Today first to import study sessions.",
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, errorMessage = null) }

            val importResult = withContext(ioDispatcher) {
                val nowUtcMs = clock.currentWallUtcMs()
                val zoneId = clock.systemZoneId()
                val prefs = repository.preferences.first()
                val dayResetMinutes = prefs.dayResetMinutes
                val todayKey = StudyDayKey.fromInstant(nowUtcMs, zoneId, dayResetMinutes)
                val subjectsById = state.subjects.associateBy { it.id }

                var importedSessions = 0
                var importedTodos = 0
                var importedDDays = 0
                var failedCount = 0
                val skippedDuplicates = state.candidates.count { it.isDuplicate && !it.isSelected }

                for (candidate in selected) {
                    val event = candidate.event
                    try {
                        when (candidate.target) {
                            CalendarImportTarget.STUDY_SESSION -> {
                                val resolvedSubjectId = candidate.matchedSubjectId ?: fallbackSubjectId
                                if (resolvedSubjectId.isNullOrBlank() || !isImportableAsStudySession(event)) {
                                    failedCount += 1
                                } else {
                                    repository.addManualSession(
                                        subjectId = resolvedSubjectId,
                                        startUtcMs = event.startUtcMs,
                                        endUtcMs = event.endUtcMs,
                                        note = CalendarImportPlanner.formatImportedSessionNote(event),
                                        zoneId = zoneId,
                                    )
                                    importedSessions += 1
                                }
                            }

                            CalendarImportTarget.TODO -> {
                                val targetDayKey = CalendarImportPlanner.resolveEventDayKey(
                                    event = event,
                                    zoneId = zoneId,
                                    dayResetMinutes = dayResetMinutes,
                                )
                                val todo = Todo(
                                    id = UuidV7.generate(),
                                    subjectId = candidate.matchedSubjectId,
                                    title = event.title.trim().ifEmpty { "Calendar Task" }.take(MAX_TODO_TITLE_CHARS),
                                    targetDayKey = targetDayKey,
                                    notes = buildTodoNotes(event, zoneId),
                                    estimatedMin = computeEstimatedMinutes(event),
                                    createdAtUtcMs = nowUtcMs,
                                    updatedAtUtcMs = nowUtcMs,
                                )
                                repository.upsertTodo(todo)
                                importedTodos += 1
                            }

                            CalendarImportTarget.D_DAY_GOAL -> {
                                val targetDayKey = CalendarImportPlanner.resolveEventDayKey(
                                    event = event,
                                    zoneId = zoneId,
                                    dayResetMinutes = dayResetMinutes,
                                )
                                val startDayKey = if (todayKey <= targetDayKey) todayKey else targetDayKey
                                val colorHex = candidate.matchedSubjectId
                                    ?.let { subjectsById[it]?.colorHex }
                                    ?: DEFAULT_DDAY_COLOR_HEX
                                val goal = DDayGoal(
                                    id = UuidV7.generate(),
                                    title = event.title.trim().ifEmpty { "Calendar Milestone" }.take(MAX_DDAY_TITLE_CHARS),
                                    targetDayKey = targetDayKey,
                                    startDayKey = startDayKey,
                                    linkedSubjectIds = setOfNotNull(candidate.matchedSubjectId),
                                    colorHex = colorHex,
                                    createdAtUtcMs = nowUtcMs,
                                    updatedAtUtcMs = nowUtcMs,
                                )
                                repository.upsertDDayGoal(goal)
                                importedDDays += 1
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failedCount += 1
                    }
                }

                runCatching { refreshWidgets() }

                CalendarImportResult(
                    importedSessions = importedSessions,
                    importedTodos = importedTodos,
                    importedDDays = importedDDays,
                    skippedDuplicates = skippedDuplicates,
                    failedCount = failedCount,
                )
            }

            _uiState.update {
                it.copy(
                    step = CalendarImportStep.COMPLETE,
                    isImporting = false,
                    importResult = importResult,
                    errorMessage = null,
                )
            }
        }
    }

    private suspend fun preparePreviewFromEvents(
        events: List<ParsedCalendarEvent>,
        sourceLabel: String,
        emptyMessage: String,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
        nowUtcMs: Long,
        zoneId: ZoneId,
    ) {
        if (events.isEmpty()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = emptyMessage,
                )
            }
            return
        }

        val currentState = _uiState.value
        val activeSubjects = if (currentState.subjects.isNotEmpty()) {
            currentState.subjects
        } else {
            withContext(ioDispatcher) {
                repository.observeActiveSubjects().first()
                    .filter { !it.isArchived && it.deletedAtMs == null }
                    .sortedWith(compareBy<Subject> { it.sortOrder }.thenBy { it.createdAtMs })
            }
        }

        val (snapshot, candidates, resolvedDefaultSubjectId) = withContext(ioDispatcher) {
            val prefs = repository.preferences.first()
            val dayResetMinutes = prefs.dayResetMinutes
            val queryStartKey = StudyDayKey.fromInstant(
                (windowStartUtcMs - MILLIS_PER_DAY).coerceAtLeast(0L),
                zoneId,
                dayResetMinutes,
            )
            val queryEndKey = StudyDayKey.fromInstant(
                windowEndUtcMs + MILLIS_PER_DAY,
                zoneId,
                dayResetMinutes,
            )

            val existingSessions = repository.getSessionsInRange(queryStartKey, queryEndKey)
            val existingTodos = repository.getAllActiveTodos()
            val existingDDays = repository.observeActiveDDayGoals().first()

            val snap = ExistingImportSnapshot(
                sessions = existingSessions,
                todos = existingTodos,
                dDays = existingDDays,
                dayResetMinutes = dayResetMinutes,
                zoneId = zoneId,
            )

            val defaultSubject = resolveDefaultSubjectId(
                currentDefaultId = currentState.defaultSubjectId,
                lastStudiedSubjectId = prefs.lastStudiedSubjectId,
                subjects = activeSubjects,
            )

            val built = CalendarImportPlanner.buildCandidates(
                events = events,
                subjects = activeSubjects,
                existingSessions = existingSessions,
                existingTodos = existingTodos,
                existingDDays = existingDDays,
                nowUtcMs = nowUtcMs,
                dayResetMinutes = dayResetMinutes,
                zoneId = zoneId,
                defaultSubjectId = defaultSubject,
            )
            Triple(snap, built, defaultSubject)
        }

        existingSnapshot = snapshot
        manuallyAssignedSubjectKeys.clear()
        explicitNameMatchedKeys.clear()
        val subjectsById = activeSubjects.associateBy { it.id }
        for (candidate in candidates) {
            val matchedSubject = candidate.matchedSubjectId?.let { subjectsById[it] }
            if (matchedSubject != null && hasExplicitSubjectNameMatch(candidate.event, matchedSubject)) {
                explicitNameMatchedKeys.add(candidate.key)
            }
        }

        _uiState.update { state ->
            state.copy(
                step = CalendarImportStep.PREVIEW,
                subjects = activeSubjects,
                defaultSubjectId = resolvedDefaultSubjectId,
                sourceLabel = sourceLabel,
                candidates = candidates,
                previewFilter = PreviewFilter.ALL,
                isLoading = false,
                errorMessage = null,
                importResult = null,
            )
        }
    }

    private fun parseDocumentsInWindow(
        documents: List<Pair<String, String>>,
        windowStartUtcMs: Long,
        windowEndUtcMs: Long,
        zoneId: ZoneId,
    ): List<ParsedCalendarEvent> {
        val merged = ArrayList<ParsedCalendarEvent>()
        for ((entryName, icsText) in documents) {
            val fallbackCalName = entryName
                .substringAfterLast('/')
                .removeSuffix(".ics")
                .removeSuffix(".ICS")
                .trim()
                .takeIf { it.isNotEmpty() && !it.equals("calendar", ignoreCase = true) }

            val parsed = IcsCalendarParser.parseIcs(
                icsText = icsText,
                windowStartUtcMs = windowStartUtcMs,
                windowEndUtcMs = windowEndUtcMs,
                fallbackZoneId = zoneId,
                fallbackCalendarName = fallbackCalName,
            )
            merged.addAll(parsed)
        }

        return merged
            .sortedWith(
                compareBy<ParsedCalendarEvent> { it.startUtcMs }
                    .thenBy { it.endUtcMs }
                    .thenBy { it.uid },
            )
            .take(IcsCalendarParser.MAX_TOTAL_EVENTS)
    }

    private fun resolveDefaultSubjectId(
        currentDefaultId: String?,
        lastStudiedSubjectId: String?,
        subjects: List<Subject>,
    ): String? {
        if (subjects.isEmpty()) return null
        if (currentDefaultId != null && subjects.any { it.id == currentDefaultId }) {
            return currentDefaultId
        }
        if (lastStudiedSubjectId != null && subjects.any { it.id == lastStudiedSubjectId }) {
            return lastStudiedSubjectId
        }
        return subjects.first().id
    }

    private fun hasExplicitSubjectNameMatch(
        event: ParsedCalendarEvent,
        subject: Subject,
    ): Boolean {
        val cleanSubject = Normalizer.normalize(subject.name.trim(), Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
        if (cleanSubject.isEmpty()) return false

        val normalizedTitle = Normalizer.normalize(event.title, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
        if (normalizedTitle.contains(cleanSubject)) return true

        val normalizedCalendar = event.calendarName
            ?.let { Normalizer.normalize(it, Normalizer.Form.NFC).lowercase(Locale.ROOT) }
        return !normalizedCalendar.isNullOrBlank() && normalizedCalendar.contains(cleanSubject)
    }

    private fun computeEstimatedMinutes(event: ParsedCalendarEvent): Int? {
        if (event.isAllDay || event.durationMs < 60_000L) return null
        return (event.durationMs / 60_000L).toInt().coerceIn(1, 1_440)
    }

    private fun buildTodoNotes(event: ParsedCalendarEvent, zoneId: ZoneId): String? {
        val parts = ArrayList<String>(3)
        if (!event.isAllDay && event.endUtcMs > event.startUtcMs) {
            val startText = Instant.ofEpochMilli(event.startUtcMs).atZone(zoneId).format(TODO_TIME_FORMATTER)
            val endText = Instant.ofEpochMilli(event.endUtcMs).atZone(zoneId).format(TODO_TIME_FORMATTER)
            parts.add("$startText–$endText")
        }
        event.location
            ?.trim()
            ?.replace(WHITESPACE_REGEX, " ")
            ?.takeIf { it.isNotEmpty() }
            ?.let { loc -> parts.add("@ ${loc.take(60)}") }
        event.description
            ?.trim()
            ?.replace(WHITESPACE_REGEX, " ")
            ?.takeIf { it.isNotEmpty() && !it.equals(event.title.trim(), ignoreCase = true) }
            ?.let { desc -> parts.add(desc.take(160)) }

        return parts.joinToString(" · ").takeIf { it.isNotBlank() }?.take(280)
    }

    companion object {
        private const val MILLIS_PER_DAY: Long = 86_400_000L
        private const val MAX_IMPORT_SESSION_DURATION_MS: Long = 16L * 3_600_000L
        private const val MAX_TODO_TITLE_CHARS: Int = 120
        private const val MAX_DDAY_TITLE_CHARS: Int = 80
        private const val DEFAULT_DDAY_COLOR_HEX: String = "#6BA3FF"
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TODO_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.US)

        /**
         * Guards against importing all-day events, zero/negative-duration events, or excessive
         * multi-day blocks (`> 16h`) as fake study sessions.
         */
        internal fun isImportableAsStudySession(event: ParsedCalendarEvent): Boolean =
            !event.isAllDay &&
                event.endUtcMs > event.startUtcMs &&
                event.durationMs <= MAX_IMPORT_SESSION_DURATION_MS
    }
}
